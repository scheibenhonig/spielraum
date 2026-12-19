package app.spielraum.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A cycle's result: income against spending (transfers, money put aside and money expected back are left out). */
data class CycleNet(val cycle: Cycle, val income: Long, val spending: Long, val running: Boolean) {
    val net: Long get() = income - spending
}

/** Paying the deficit back over the next cycles, like a carry-over of the whole deficit. Setting "deficit:<id>" (JSON). */
data class DeficitPlan(val id: String, val name: String, /** total to pay back (positive) */ val amount: Long, /** start of the first cycle that pays */ val from: LocalDate, val cycles: Int)

data class SavingIdea(val category: String, val avg: Long, val budget: Long?, val cutPct: Int, val saves: Long)

object Deficit {
    const val PREFIX = "deficit:"

    /** income and spending of a forecast of a finished (or running) cycle */
    fun netOf(fc: Forecast, running: Boolean) = CycleNet(fc.cycle, fc.moneyIn, -(fc.fixedPaid + fc.variableSpent + fc.plannedPaid), running)

    /**
     * The results of the cycles since [from] (oldest first): complete cycles of which the data is complete,
     * then the running one. [compute] runs the forecast for a cycle with "today" = [LocalDate] (its end for past cycles).
     */
    fun cycleNets(current: Cycle, txs: List<Tx>, day: Int, from: LocalDate, dataEnd: LocalDate?, compute: (LocalDate, Cycle) -> Forecast,
                  /** what pots took out of a cycle (deposits etc., positive): saving counts as spending, paying from a pot not */ potsIn: (Cycle) -> Long = { 0 }): List<CycleNet> {
        val first = txs.minOfOrNull { it.date } ?: return emptyList()
        val firstMonth = first.withDayOfMonth(1)
        val out = ArrayList<CycleNet>()
        for (c in History.cycles(current, txs, day, 24)) {
            if (c.end.isBefore(from) || c.start.isBefore(firstMonth) || (dataEnd != null && c.end.isAfter(dataEnd))) continue
            out.add(netOf(compute(c.end, c), false).let { it.copy(spending = it.spending + potsIn(c)) })
        }
        out.add(netOf(compute(current.end, current), true).let { it.copy(spending = it.spending + potsIn(current)) })
        return out
    }

    /** cumulative result of the complete cycles (the running one excluded) */
    fun cumulative(nets: List<CycleNet>): Long = nets.filter { !it.running }.sumOf { it.net }

    /** sum of the deficit cycles only (positive) */
    fun deficitMonths(nets: List<CycleNet>): Long = nets.filter { !it.running && it.net < 0 }.sumOf { -it.net }

    fun value(p: DeficitPlan): String = "{\"name\":${Reserves.quote(p.name)},\"amount\":${p.amount},\"from\":${Reserves.quote(p.from.toString())},\"cycles\":${p.cycles}}"

    fun parse(settings: Map<String, String>): List<DeficitPlan> = settings.filter { it.key.startsWith(PREFIX) }.mapNotNull { (k, v) ->
        try {
            val o = Json.parse(v) as? Map<*, *> ?: return@mapNotNull null
            val amount = (o["amount"] as? Double)?.toLong() ?: return@mapNotNull null
            if (amount <= 0) return@mapNotNull null
            DeficitPlan(k.removePrefix(PREFIX), (o["name"] as? String) ?: "Deficit", amount, LocalDate.parse(o["from"] as String),
                Math.round((o["cycles"] as? Double) ?: 1.0).toInt().coerceIn(1, 24))
        } catch (_: Exception) { null }
    }.sortedBy { it.from }

    private fun entry(p: DeficitPlan) = CarryEntry("", p.from, p.amount, p.cycles)

    private fun index(p: DeficitPlan, startsNewestFirst: List<LocalDate>): Int =
        startsNewestFirst.indexOfFirst { abs(ChronoUnit.DAYS.between(it, p.from)) <= 7 }

    /** the repayment due in the current cycle (negative); [startsNewestFirst]: starts of [current, previous, …] */
    fun repaymentNow(plans: List<DeficitPlan>, startsNewestFirst: List<LocalDate>): Long {
        var sum = 0L
        for (p in plans) { val j = index(p, startsNewestFirst); if (j >= 0) sum -= Carry.share(entry(p), j + 1) }
        return sum
    }

    /** how much of a plan is paid back so far */
    fun repaidSoFar(p: DeficitPlan, startsNewestFirst: List<LocalDate>): Long {
        val j = index(p, startsNewestFirst)
        if (j < 0) return 0
        return (1..minOf(j + 1, p.cycles)).sumOf { Carry.share(entry(p), it) }
    }

    /** the biggest variable categories with what a cut of [pct] % would bring per month */
    fun savingIdeas(avg: Map<String, Long>, budgets: Map<String, Long>, fixedCats: Set<String>, pct: Int = 10, n: Int = 6): List<SavingIdea> =
        avg.entries.filter { it.value >= 3000 && it.key !in fixedCats }.sortedByDescending { it.value }.take(n)
            .map { (c, v) -> SavingIdea(c, v, budgets[c], pct, Math.round(v * pct / 100.0)) }
}
