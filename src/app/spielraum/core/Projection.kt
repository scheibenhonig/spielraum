package app.spielraum.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max

/**
 * Liquidity projection for the next months: today's balance, confirmed recurring payments and
 * income on their expected days (until their end date), and the budgets spread evenly over the
 * days. Within the current cycle only what is left of the budgets is spent.
 */
object Projection {
    data class Point(val date: LocalDate, val balance: Long)

    data class Result(val points: List<Point>, val low: Point, val monthlyBudgets: Long) {
        /** balance on the last day of each month */
        val monthEnds: List<Point> get() = points.groupBy { YearMonth.from(it.date) }.map { it.value.last() }
    }

    /** [skip]: categories left out (the wealth forecast skips transfers: the money stays in the wealth) */
    fun compute(fc: Forecast, recs: List<RecItem>, txs: List<Tx>, budgets: Map<String, Long>, days: Int = 183, skip: (String) -> Boolean = { false }): Result {
        val today = fc.today
        val last = today.plusDays(days.toLong() - 1)
        val counted = fc.accounts.map { it.id }.toSet()
        val delta = HashMap<LocalDate, Long>()
        fun add(d: LocalDate, v: Long) { delta[d] = (delta[d] ?: 0) + v }
        // the current cycle: exactly the open items of the forecast (overdue ones today)
        for (d in fc.dues) if (d.state.counted && !skip(d.item.category)) add(if (d.date.isBefore(today)) today else d.date, d.amount)
        // later: every confirmed item on its expected days
        for (r in recs) {
            if (r.status != RecStatus.CONFIRMED || r.account !in counted || skip(r.category)) continue
            val anchor = txs.filter { Recurring.matches(it, r) }.maxOfOrNull { it.date }
                ?.takeIf { it.isAfter(r.lastDate) } ?: r.lastDate
            var k = 1
            while (true) {
                val d = r.period.step(anchor, k++)
                if (d.isAfter(last) || r.endsBefore(d)) break
                if (!d.isAfter(fc.end)) continue
                add(d, r.effAmount)
            }
        }
        // planned payments not booked yet (overdue ones today)
        for (ps in fc.plans) if (ps.open && !ps.plan.date.isAfter(last) && (ps.plan.account.isEmpty() || ps.plan.account in counted)) {
            // money expected back: only when its date is still ahead (overdue refunds are uncertain)
            if (ps.plan.isRefund) { if (!ps.plan.date.isBefore(today)) add(ps.plan.date, ps.remaining) }
            else add(if (ps.plan.date.isBefore(today)) today else ps.plan.date, ps.remaining)
        }
        // budgets include their category's recurring payments, which are already on their days above
        val monthly = budgets.entries.sumOf { (c, v) -> max(0L, v - Budgets.recurringMonthly(c, recs, today)) }
        val cycleDays = max(1, ChronoUnit.DAYS.between(today, fc.end).toInt() + 1)
        val reserve = fc.budgetReserve
        val perDayLater = monthly * 12.0 / 365.0
        val points = ArrayList<Point>(days)
        var bal = fc.balance
        var acc = 0.0
        var low = Point(today, bal)
        for (i in 0 until days) {
            val d = today.plusDays(i.toLong())
            bal += delta[d] ?: 0
            if (i < cycleDays) bal -= reserve * (i + 1) / cycleDays - reserve * i / cycleDays
            else { acc += perDayLater; val whole = acc.toLong(); bal -= whole; acc -= whole }
            points.add(Point(d, bal))
            if (bal < low.balance) low = Point(d, bal)
        }
        return Result(points, low, monthly)
    }
}

/** Balance over the whole cycle: the real one up to yesterday, the projection from today. */
object CycleLiquidity {
    fun series(fc: Forecast, recs: List<RecItem>, txs: List<Tx>, budgets: Map<String, Long>): List<Projection.Point> {
        val counted = fc.accounts.map { it.id }.toSet()
        val byDay = txs.filter { it.account in counted && !it.date.isBefore(fc.start) && it.date.isBefore(fc.today) }
            .groupBy { it.date }.mapValues { e -> e.value.sumOf { it.amount } }
        val out = ArrayList<Projection.Point>()
        var bal = fc.startBalance
        var d = fc.start
        while (d.isBefore(fc.today)) { bal += byDay[d] ?: 0; out.add(Projection.Point(d, bal)); d = d.plusDays(1) }
        out.addAll(Projection.compute(fc, recs, txs, budgets, fc.daysLeft).points)
        return out
    }
}

object Budgets {
    /**
     * Budget suggestion per category: the average spending of the last [months] complete calendar
     * months (recurring payments included, like the budget itself), rounded up to 10 €. Only for
     * categories with at least 10 € a month of variable spending: a category of recurring payments
     * only (rent, insurance) gets none, and "Other" never.
     */
    fun suggest(today: LocalDate, txs: List<Tx>, recs: List<RecItem>, counted: Set<String>, category: (Tx) -> String, months: Int = 3,
                treat: (Tx) -> Treat = { Treat.COUNT }, amountOf: (Tx) -> Long = { it.amount }): Map<String, Long> {
        val variable = average(today, txs, recs, counted, category, months, treat, amountOf, withRecurring = false)
        return average(today, txs, recs, counted, category, months, treat, amountOf)
            .filterKeys { it != Categories.OTHER && (variable[it] ?: 0) >= 1000 }
            .mapValues { (_, v) -> ((v + 999) / 1000) * 1000 }
    }

    /**
     * average spending per month and category (cents), last [months] complete calendar months; with
     * [withRecurring] false only bookings that belong to no recurring payment (confirmed or to review)
     */
    fun average(today: LocalDate, txs: List<Tx>, recs: List<RecItem>, counted: Set<String>, category: (Tx) -> String, months: Int = 3,
                treat: (Tx) -> Treat = { Treat.COUNT }, amountOf: (Tx) -> Long = { it.amount }, withRecurring: Boolean = true): Map<String, Long> {
        val to = YearMonth.from(today).minusMonths(1)
        val from = to.minusMonths(months.toLong() - 1)
        val fixed = recs.filter { it.status != RecStatus.REJECTED }
        val sums = HashMap<String, Long>()
        for (t in txs) {
            if (t.account !in counted || treat(t) != Treat.COUNT) continue
            val ym = YearMonth.from(t.date)
            if (ym.isBefore(from) || ym.isAfter(to)) continue
            val c = category(t)
            if (c in Categories.notSpending) continue
            if (!withRecurring && fixed.any { Recurring.matches(t, it) }) continue
            sums[c] = (sums[c] ?: 0) - amountOf(t)
        }
        return sums.mapValues { (_, v) -> v / months }.filterValues { it > 0 }
    }

    /** confirmed recurring payments of [cat] per month (positive cents): a budget below this cannot be kept */
    fun recurringMonthly(cat: String, recs: List<RecItem>, today: LocalDate): Long =
        -recs.filter { it.status == RecStatus.CONFIRMED && it.sign < 0 && it.category == cat && it.active && !it.endsBefore(today) }.sumOf { it.monthly }
}
