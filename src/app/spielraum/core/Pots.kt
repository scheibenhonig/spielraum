package app.spielraum.core

import java.time.LocalDate

/**
 * Pots ("Töpfe"), the same rules and stored format as the web app (pwa/src/core/pots.ts): money saved up
 * for something, out of the Spielraum. A pot has a name, a goal (amount), optionally a date, and its own
 * category: bookings in it are paid from the pot (not from the Spielraum).
 *
 * - Deposits count in the Spielraum every cycle. With a date: what is still missing of the goal, spread
 *   over the cycles up to the date (whole euros, the last one exact); changeable per cycle ([dep]). Without
 *   a date: the fixed [monthly] amount until the goal is reached. Finished cycles keep their deposit.
 * - Up to its date a pot may advance money (go below zero), never more than its goal; after the date (and
 *   without a goal) it pays only what is in it. Beyond that: "more than in the pot", in the Spielraum.
 * - [adds]: money put in once (from a booking: kept out of the income; else out of the Spielraum);
 *   [outs]: taken out into the Spielraum; [initial]: opening balance of a migration (no effect now).
 * - A balancing pot ([from] = a budget category) advances that budget's overrun in its first cycle and is
 *   paid back by the next cycles; it follows the overrun down, never above [cap]; it closes by itself.
 *   A deficit pot ([from] = "") makes up a past deficit: no relief now.
 * Stored as settings `pot:<id>` = JSON.
 */
data class Pot(
    val id: String, val name: String, val cat: String,
    val goal: Long?, val date: LocalDate?, val monthly: Long?,
    val created: LocalDate, val closed: LocalDate?, val initial: Long,
    val dep: Map<LocalDate, Long> = emptyMap(),
    val adds: List<PotAdd> = emptyList(),
    val outs: List<PotOut> = emptyList(),
    val advance: Long? = null, val from: String? = null, val cap: Long? = null,
)
data class PotAdd(val date: LocalDate, val amount: Long, val tx: String)
data class PotOut(val date: LocalDate, val amount: Long)

data class PotRow(
    val start: LocalDate, val end: LocalDate,
    val deposit: Long, val fixed: Boolean, val adds: Long, val outs: Long,
    /** spent in the pot's category (positive) */ val spent: Long,
    /** the part beyond what the pot could pay: counts in the Spielraum */ val overflow: Long,
    /** put in so far, after this cycle */ val funded: Long,
    /** in the pot at the end of the cycle (below zero: advanced) */ val balance: Long,
)

data class PotEffect(val deposits: Long, val overflow: Long, val aside: Map<String, Long>, val release: Long)

object Pots {
    const val PREFIX = "pot:"
    fun key(id: String) = PREFIX + id

    private fun q(s: String) = buildString {
        append('"')
        for (c in s) when (c) { '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\t' -> append("\\t"); else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c) }
        append('"')
    }
    private fun n(v: Long?) = v?.toString() ?: "null"
    private fun d(v: LocalDate?) = v?.let { q(it.toString()) } ?: "null"

    /** the JSON of a pot (same keys and order as the web app) */
    fun value(p: Pot): String = buildString {
        append("{\"name\":").append(q(p.name)).append(",\"cat\":").append(q(p.cat))
        append(",\"goal\":").append(n(p.goal)).append(",\"date\":").append(d(p.date)).append(",\"monthly\":").append(n(p.monthly))
        append(",\"created\":").append(q(p.created.toString())).append(",\"closed\":").append(d(p.closed)).append(",\"initial\":").append(p.initial)
        append(",\"dep\":{").append(p.dep.entries.sortedBy { it.key }.joinToString(",") { q(it.key.toString()) + ":" + it.value }).append('}')
        append(",\"adds\":[").append(p.adds.joinToString(",") { "{\"date\":${q(it.date.toString())},\"amount\":${it.amount},\"tx\":${q(it.tx)}}" }).append(']')
        append(",\"outs\":[").append(p.outs.joinToString(",") { "{\"date\":${q(it.date.toString())},\"amount\":${it.amount}}" }).append(']')
        if (p.from != null) append(",\"advance\":").append(p.advance ?: 0).append(",\"from\":").append(q(p.from)).append(",\"cap\":").append(p.cap ?: p.advance ?: 0)
        append('}')
    }

    private fun date(x: Any?): LocalDate? = (x as? String)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    private fun num(x: Any?): Long? = (x as? Number)?.let { Math.round(it.toDouble()) }

    fun parse(settings: Map<String, String>): List<Pot> = settings.filter { it.key.startsWith(PREFIX) }.mapNotNull { (k, v) ->
        try {
            val o = Json.parse(v) as? Map<*, *> ?: return@mapNotNull null
            val name = o["name"] as? String ?: return@mapNotNull null
            val cat = o["cat"] as? String ?: return@mapNotNull null
            val created = date(o["created"]) ?: return@mapNotNull null
            val dep = (o["dep"] as? Map<*, *>)?.mapNotNull { (dk, dv) -> val dd = date(dk); val a = num(dv); if (dd != null && a != null) dd to a else null }?.toMap() ?: emptyMap()
            val adds = (o["adds"] as? List<*>)?.mapNotNull { a -> (a as? Map<*, *>)?.let { m -> val dd = date(m["date"]); val am = num(m["amount"]); if (dd != null && am != null) PotAdd(dd, am, (m["tx"] as? String) ?: "") else null } } ?: emptyList()
            val outs = (o["outs"] as? List<*>)?.mapNotNull { a -> (a as? Map<*, *>)?.let { m -> val dd = date(m["date"]); val am = num(m["amount"]); if (dd != null && am != null) PotOut(dd, am) else null } } ?: emptyList()
            val from = o["from"] as? String
            Pot(k.removePrefix(PREFIX), name, cat, num(o["goal"]), date(o["date"]), num(o["monthly"]), created, date(o["closed"]), num(o["initial"]) ?: 0,
                dep, adds, outs, if (from != null) num(o["advance"]) ?: 0 else null, from, if (from != null) num(o["cap"]) ?: num(o["advance"]) ?: 0 else null)
        } catch (_: Exception) { null }
    }.sortedWith(compareBy<Pot>({ it.closed != null }, { it.date ?: LocalDate.MAX }, { it.name }, { it.id }))

    /** cycles from the running one (starting [cycleStart]) to the one holding [date]: 0 = this one (monthly cycles) */
    fun cyclesUntil(cycleStart: LocalDate, date: LocalDate): Int {
        var k = 0
        while (k < 240 && !cycleStart.plusMonths((k + 1).toLong()).isAfter(date)) k++
        return k
    }

    private fun euros(c: Long) = (c + 99) / 100 * 100

    /** the automatic deposit of a cycle starting [start], with [funded] put in so far (before this cycle) */
    fun autoDeposit(p: Pot, funded: Long, start: LocalDate): Long {
        if (p.closed != null && start.isAfter(p.closed)) return 0
        if (p.date == null) return if (p.goal != null) maxOf(0, minOf(p.monthly ?: 0, p.goal - funded)) else p.monthly ?: 0
        if (p.goal == null || p.date.isBefore(start)) return 0
        val missing = maxOf(0, p.goal - funded)
        val n = cyclesUntil(start, p.date) + 1
        // whole euros per cycle, the last one exactly what is left (never more than is missing)
        return if (n <= 1) missing else minOf(missing, euros((missing + n - 1) / n))
    }

    /** the pot cycle by cycle (oldest first) from the cycle it was created in up to the running one */
    fun timeline(p: Pot, cycles: List<Pair<LocalDate, LocalDate>>, spentIn: (LocalDate, LocalDate) -> Long): List<PotRow> {
        val mine = cycles.filter { (s, e) -> !e.isBefore(p.created) && (p.closed == null || !s.isAfter(p.closed)) }
        var funded = p.initial
        var covered = 0L
        return mine.mapIndexed { i, (s, e) ->
            fun inC(d: LocalDate) = !d.isBefore(s) && !d.isAfter(e)
            val fixed = p.dep.containsKey(s)
            val deposit = p.dep[s] ?: autoDeposit(p, funded, s)
            val adds = p.adds.filter { inC(it.date) }.sumOf { it.amount }
            val outs = p.outs.filter { inC(it.date) }.sumOf { it.amount }
            funded += deposit + adds - outs
            // a balancing / deficit pot paid its amount in its first cycle
            val spent = spentIn(s, e) + if (i == 0 && p.advance != null) p.advance else 0
            val canAdvance = p.goal != null && p.date != null && !p.date.isBefore(s)
            val limit = if (canAdvance) maxOf(p.goal!!, funded) else funded
            val pay = maxOf(0, minOf(spent, limit - covered))
            covered += pay
            PotRow(s, e, deposit, fixed, adds, outs, spent, maxOf(0, spent - pay), funded, funded - covered)
        }
    }

    /** what the pots do to the running cycle's Spielraum */
    /** what [p] gives back into the Spielraum of the cycle: money taken out, or the overrun a balancing pot pays */
    fun releaseIn(p: Pot, start: LocalDate, end: LocalDate): Long {
        fun inC(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
        // a balancing pot relieves the cycle of its overrun (a deficit pot, from "", does not)
        var r = if (p.advance != null && p.advance > 0 && !p.from.isNullOrEmpty() && inC(p.created)) p.advance else 0L
        for (o in p.outs) if (inC(o.date)) r += o.amount
        return r
    }

    fun effect(pots: List<Pot>, rows: Map<String, List<PotRow>>, start: LocalDate, end: LocalDate): PotEffect {
        var deposits = 0L; var overflow = 0L; var release = 0L
        val aside = HashMap<String, Long>()
        fun inC(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
        for (p in pots) {
            rows[p.id]?.firstOrNull { it.start == start }?.let { deposits += it.deposit; overflow += it.overflow }
            release += releaseIn(p, start, end)
            for (a in p.adds) if (inC(a.date)) { if (a.tx.isNotEmpty()) aside[a.tx] = (aside[a.tx] ?: 0) + a.amount else deposits += a.amount }
        }
        return PotEffect(deposits, overflow, aside, release)
    }

    /** look ahead: the pot at the end of each coming cycle up to its date */
    fun ahead(p: Pot, funded0: Long, balance0: Long, cycleStart: LocalDate, upTo: Int = 24): List<Triple<LocalDate, Long, Boolean>> {
        if (p.date == null || p.goal == null || p.date.isBefore(cycleStart)) return emptyList()
        val n = minOf(upTo, cyclesUntil(cycleStart, p.date))
        var funded = funded0; var bal = balance0
        return (1..n).map { k ->
            val start = cycleStart.plusMonths(k.toLong())
            val d = autoDeposit(p, funded, start)
            funded += d; bal += d
            Triple(start, bal, k == n)
        }
    }

    fun monthsToGoal(goal: Long, funded: Long, monthly: Long): Int? = when {
        funded >= goal -> 0
        monthly <= 0 -> null
        else -> ((goal - funded + monthly - 1) / monthly).toInt()
    }

    fun perCycleFor(goal: Long, cycleStart: LocalDate, date: LocalDate): Long {
        val n = cyclesUntil(cycleStart, date) + 1
        return if (n <= 1) goal else euros((goal + n - 1) / n)
    }

    /** a balancing or deficit pot is done when it is paid back (it closes by itself) */
    fun balancingDone(p: Pot, rows: List<PotRow>): Boolean = p.from != null &&
        (p.advance == 0L || (rows.size > 1 && rows.last().funded >= (p.goal ?: 0) && rows.last().balance >= 0))

    /** what regular pots took out of the Spielraum in cycle [start] for the year result */
    fun spendingIn(pots: List<Pot>, rows: Map<String, List<PotRow>>, start: LocalDate): Long =
        pots.filter { it.from == null }.sumOf { p -> rows[p.id]?.firstOrNull { it.start == start }?.let { it.deposit + it.adds - it.outs + it.overflow } ?: 0 }
}
