package app.spielraum.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max

/**
 * Something expected on a date: a planned payment, expected income, or money expected back for a
 * booking ([origin], a refund: full or partial). A planned payment counts like a fixed cost until a
 * matching booking appears. With [saveUp] the amount is set aside bit by bit from [start] to [date];
 * the booking itself is then paid from those savings and stays out of the Spielraum.
 *
 * A refund keeps the expected part of its outlay out of the Spielraum; the money that comes back
 * for it stays out too. Closed with less than expected, the shortfall counts in the cycle it was closed.
 */
data class Planned(
    val id: String,
    val name: String,
    /** signed cents: negative = payment, positive = income / money back */
    val amount: Long,
    val date: LocalDate,
    /** saving starts here (the day it was planned) */
    val start: LocalDate,
    val saveUp: Boolean = false,
    /** optional text the booking must contain (shop name) */
    val hint: String = "",
    val category: String = Categories.OTHER,
    /** marked as done by the user (no matching booking needed) */
    val done: Boolean = false,
    /** bookings the user said are not this plan */
    val skip: Set<String> = emptySet(),
    /** refund: id of the booking the money comes back for ("" = a plain plan) */
    val origin: String = "",
    /** bookings matched by hand (several: e.g. friends paying back one by one) */
    val matched: List<String> = emptyList(),
    /** closed by the user with less than expected */
    val closed: LocalDate? = null,
    /** account it is expected on ("" = any counted account); only bookings there match */
    val account: String = "",
    /** expected income that is put aside on arrival (a gift): never raises the Spielraum, becomes a reserve when booked */
    val setAside: Boolean = false,
) {
    val isRefund: Boolean get() = origin.isNotEmpty()
    val totalDays: Long get() = max(1L, ChronoUnit.DAYS.between(start, date) + 1)

    /** what should be set aside by [day] (positive cents) */
    fun savedBy(day: LocalDate): Long {
        if (!saveUp || day.isBefore(start)) return 0
        val d = minOf(ChronoUnit.DAYS.between(start, day) + 1, totalDays)
        return abs(amount) * d / totalDays
    }

    /** the share set aside within [from]..[to] (positive cents) */
    fun savingIn(from: LocalDate, to: LocalDate): Long =
        if (!saveUp) 0 else max(0L, savedBy(to) - savedBy(from.minusDays(1)))
}

enum class PlanStatus(val label: String) {
    OPEN("open"), OVERDUE("overdue"), PARTLY("partly received"), DONE("done"), MATCHED("matched"), CLOSED("closed short")
}

data class PlanState(val plan: Planned, val txs: List<Tx>) {
    /** first matching booking (plain plans have one) */
    val tx: Tx? get() = txs.firstOrNull()
    /** sum of the matched bookings (signed) */
    val received: Long get() = txs.sumOf { it.amount }
    /** matched by hand, but less than 95 % of the amount so far */
    val partial: Boolean get() = plan.matched.isNotEmpty() && abs(received) * 100 < abs(plan.amount) * 95
    val open: Boolean get() = !plan.done && plan.closed == null && (txs.isEmpty() || partial)
    /** what is still expected (signed), 0 when not open */
    val remaining: Long get() = if (open) plan.amount - received else 0
    /** refund closed short: what did not come back (positive) */
    val shortfall: Long get() = if (plan.isRefund && plan.closed != null && !plan.done) max(0L, plan.amount - received) else 0
    fun status(today: LocalDate): PlanStatus = when {
        plan.closed != null && !plan.done -> PlanStatus.CLOSED
        plan.done -> PlanStatus.DONE
        partial -> PlanStatus.PARTLY
        txs.isNotEmpty() -> PlanStatus.MATCHED
        plan.date.isBefore(today) -> PlanStatus.OVERDUE
        else -> PlanStatus.OPEN
    }
}

object Plans {
    /**
     * booking that fulfils a plan: same direction, amount within ±15 % (at least 5 €), from three weeks
     * before its date to 30 days after (not before it was planned), name hint if given. Money back for
     * a booking: after that booking, up to 60 days after the expected date.
     */
    fun fits(p: Planned, t: Tx, origin: Tx? = null): Boolean {
        if (t.id in p.skip || t.id == p.origin || (t.amount < 0) != (p.amount < 0)) return false
        if (p.account.isNotEmpty() && t.account != p.account) return false
        if (abs(abs(t.amount) - abs(p.amount)) > max(500L, abs(p.amount) * 15 / 100)) return false
        if (p.isRefund) {
            if (t.date.isBefore(origin?.date ?: p.start) || t.date.isAfter(p.date.plusDays(60))) return false
        } else if (t.date.isBefore(maxOf(p.start.minusDays(7), p.date.minusDays(21))) || t.date.isAfter(p.date.plusDays(30))) return false
        return hintFits(p, t)
    }

    private fun hintFits(p: Planned, t: Tx): Boolean {
        if (p.hint.isBlank()) return true
        val h = Text.fold(p.hint.trim())
        return Text.fold(Keys.display(t) + " " + t.counterparty + " " + t.purpose).contains(h)
    }

    /**
     * Bookings matched by hand first; then each open plan gets the fitting booking closest to its date.
     * A booking serves one plan only. [txs]: candidate bookings for the automatic match (not those of
     * confirmed recurring payments); [all]: every booking, to find the ones matched by hand.
     */
    fun match(plans: List<Planned>, txs: List<Tx>, all: List<Tx> = txs): List<PlanState> {
        val byId = all.associateBy { it.id } + txs.associateBy { it.id }
        val used = HashSet<String>()
        for (p in plans) { used.addAll(p.matched); if (p.origin.isNotEmpty()) used.add(p.origin) }
        val out = HashMap<String, List<Tx>>()
        for (p in plans) if (p.matched.isNotEmpty()) out[p.id] = p.matched.mapNotNull { byId[it] }
        for (p in plans.filter { !it.done && it.closed == null && it.matched.isEmpty() }.sortedBy { it.date }) {
            val origin = byId[p.origin]
            val t = txs.filter { it.id !in used && fits(p, it, origin) }
                .minByOrNull { abs(ChronoUnit.DAYS.between(it.date, p.date)) }
            if (t != null) { used.add(t.id); out[p.id] = listOf(t) }
        }
        return plans.map { PlanState(it, out[it.id] ?: emptyList()) }
    }

    /**
     * suggestions to match by hand: same direction, amount within 5 % of what is still expected, from
     * 60 days before to 90 days after the date, not used by another plan; closest amount first
     */
    fun candidates(ps: PlanState, txs: List<Tx>, used: Set<String>): List<Tx> {
        val p = ps.plan
        val want = abs(if (ps.open && ps.remaining != 0L) ps.remaining else p.amount)
        return txs.filter { t ->
            t.id !in used && t.id != p.origin && t.id !in p.matched && (t.amount < 0) == (p.amount < 0) &&
                (p.account.isEmpty() || t.account == p.account) &&
                abs(abs(t.amount) - want) * 100 <= want * 5 &&
                !t.date.isBefore(p.date.minusDays(60)) && !t.date.isAfter(p.date.plusDays(90))
        }.sortedWith(compareBy({ abs(abs(it.amount) - want) }, { abs(ChronoUnit.DAYS.between(it.date, p.date)) }))
    }

    /**
     * How much of each booking counts (signed): an outlay with money expected back counts only the
     * part that does not come back; money that came back for it counts nothing. Others: not in the map.
     */
    fun countedAmounts(states: List<PlanState>, byId: Map<String, Tx>): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (ps in states) {
            val p = ps.plan
            if (!p.isRefund) continue
            val o = byId[p.origin] ?: continue
            out[o.id] = (out[o.id] ?: o.amount) + p.amount
            for (t in ps.txs) out[t.id] = 0
        }
        return out
    }

    /**
     * The old "reimbursable" treatment as refunds: each reimbursable outlay expects its full amount
     * back; each reimbursable booking that came in goes to the oldest outlay still open.
     */
    fun fromReimbursable(txs: List<Tx>, isReimbursable: (Tx) -> Boolean, name: (Tx) -> String, category: (Tx) -> String): List<Planned> {
        val flagged = txs.filter(isReimbursable).sortedBy { it.date }
        val plans = flagged.filter { it.amount < 0 }.map {
            Planned("rf:" + it.id, name(it), -it.amount, it.date.plusDays(30), it.date, origin = it.id, category = category(it))
        }.toMutableList()
        val left = plans.associate { it.id to it.amount }.toMutableMap()
        for (t in flagged.filter { it.amount > 0 }) {
            val i = plans.indexOfFirst { (left[it.id] ?: 0) > 0 && !it.start.isAfter(t.date) }
            if (i < 0) continue
            plans[i] = plans[i].copy(matched = plans[i].matched + t.id)
            left[plans[i].id] = left[plans[i].id]!! - t.amount
        }
        return plans
    }
}
