package app.spielraum.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max

enum class DueState(val counted: Boolean) {
    /** booked in this cycle */
    PAID(false),
    /** expected later, or overdue because the export does not reach its date yet: counted */
    OPEN(true),
    /**
     * the export covers the date but no booking is there: still counted until a booking appears or
     * the user confirms it was skipped (or sets an end date)
     */
    NOT_FOUND(true),
    /** the user confirmed this date was skipped: not counted */
    SKIPPED(false),
    /** before a balance typed in by hand: assumed to be in that balance, not counted */
    ASSUMED(false),
}

/** which line of the Spielraum a booking of the cycle is in */
enum class Bucket(val label: String) {
    MONEY_IN("Income received"), FIXED_PAID("Fixed costs paid"), BUDGET("Spending in budgets"), VARIABLE("Other variable spending"),
    TRANSFER("Transfers"), PLANNED_PAID("Planned, paid"), EXCLUDED("Not in the Spielraum"),
}

data class Due(val item: RecItem, val date: LocalDate, val state: DueState, val amount: Long, val tx: Tx? = null)

/**
 * A budget covers everything of its category, recurring payments included. [fixedOpen]: the
 * category's recurring payments still due this cycle (positive), already in "fixed costs still due".
 */
data class BudgetLine(val category: String, val limit: Long, val spent: Long, val fixedOpen: Long,
                      /** carried from previous cycles: < 0 an overrun to make up, > 0 a leftover */
                      val carry: Long = 0) {
    /** the budget of this cycle: the set amount plus what is carried */
    val effLimit: Long get() = limit + carry
    /** money still set aside for this budget (without the fixed costs still due, counted separately) */
    val reserve: Long get() = max(0L, effLimit - spent - fixedOpen)
}

/**
 * The Spielraum of the current cycle: what can still be spent so that the cycle ends with the
 * balance it started with ("not poorer than at the start"). It comes from the cycle's income, not
 * from the balance:
 *
 *   Spielraum = money in + income still expected + fixed costs paid + fixed costs still due
 *               + variable spending so far + transfers − budget reserve
 *             = end balance − start balance
 *
 * Liquidity is separate: start balance + bookings of the cycle = balance today; the projection
 * from there gives the lowest point and the end balance.
 */
data class Forecast(
    val today: LocalDate,
    val cycle: Cycle,
    val balance: Long,
    val accounts: List<Account>,
    val sources: List<Source>,
    val dues: List<Due>,
    val openOut: Long,
    val openIn: Long,
    val budgets: List<BudgetLine>,
    /** bookings of this cycle in the counted accounts, split up (signed cents) */
    val moneyIn: Long,
    val fixedPaid: Long,
    val variableSpent: Long,
    val transfers: Long,
    /** bookings (or parts) of this cycle that are not in the Spielraum (ignored, money expected back); still in the balance */
    val excluded: Long,
    /** money still expected back for bookings (refunds, all dates; positive) */
    val refundsOpen: Long,
    /** refunds closed in this cycle with less than expected: what did not come back (negative) */
    val refundShortfall: Long,
    /** booking id → the part of it that counts, where that differs from its amount (refunds) */
    val countedPart: Map<String, Long>,
    /** planned payments (no save-up): booked in this cycle / still due in it (signed) */
    val plannedPaid: Long,
    val plannedOpen: Long,
    /** save-up purchases still due in this cycle (signed; paid from savings, not from the Spielraum) */
    val plannedOpenSaveUp: Long,
    /** money set aside in this cycle for save-up plans (positive) */
    val savings: Long,
    val plans: List<PlanState>,
    /** booking id → its line, for the bookings of this cycle in the counted accounts */
    val buckets: Map<String, Bucket>,
    /** spending per category this cycle (positive cents), recurring payments included; no transfers or income; refunds reduce it */
    val spendByCategory: Map<String, Long>,
    val fixedMonthlyOut: Long,
    val fixedMonthlyIn: Long,
    /** lowest projected balance until the cycle's end, and its day */
    val lowBalance: Long,
    val lowDate: LocalDate,
    /** money of this cycle's bookings put aside in a reserve, kept out of the Spielraum (positive) */
    val setAside: Long = 0,
    /** money still expected that is put aside on arrival: not income of the Spielraum */
    val plannedOpenAside: Long = 0,
    /** released from reserves into this cycle (positive) */
    val reserveReleased: Long = 0,
    /** repayment of the year's deficit due in this cycle (negative) */
    val deficitRepay: Long = 0,
    /** deposits into pots in this cycle (positive): out of the Spielraum */
    val potDeposits: Long = 0,
    /** spent beyond what pots could pay in this cycle (positive): in the Spielraum */
    val potOverflow: Long = 0,
    /** the part of [variableSpent] in categories with a budget (bucket BUDGET; the rest is bucket VARIABLE) */
    val budgetSpent: Long = 0,
) {
    val start: LocalDate get() = cycle.start
    val end: LocalDate get() = cycle.end
    /** balance before the first booking of this cycle */
    val startBalance: Long get() = balance - moneyIn - fixedPaid - variableSpent - transfers - excluded - plannedPaid
    /** balance + income still expected − fixed costs still due */
    val available: Long get() = balance + openIn + openOut
    val budgetReserve: Long get() = budgets.sumOf { it.reserve }
    /** projected balance at the cycle's end: fixed costs, plans, expected income and budgets, nothing else spent */
    val endBalance: Long get() = available + plannedOpen + plannedOpenSaveUp + plannedOpenAside - budgetReserve
    /** Spielraum: what can still be spent freely until the cycle's end without ending below the start balance */
    /** carried overruns made up in this cycle (negative) and leftovers carried into it (positive) */
    val budgetOverruns: Long get() = budgets.filter { it.carry < 0 }.sumOf { it.carry }
    val budgetLeftover: Long get() = budgets.filter { it.carry > 0 }.sumOf { it.carry }
    val free: Long get() = moneyIn + openIn + fixedPaid + openOut + variableSpent + transfers + plannedPaid + plannedOpen - budgetReserve - savings + refundShortfall +
        budgetOverruns + budgetLeftover + reserveReleased + deficitRepay - potDeposits - potOverflow
    /** income of the cycle, received and still expected */
    val income: Long get() = moneyIn + openIn
    /** fixed costs of the cycle, paid and still due (negative) */
    val fixedCosts: Long get() = fixedPaid + openOut
    val daysLeft: Int get() = max(1, ChronoUnit.DAYS.between(today, end).toInt() + 1)
    val perDay: Long get() = if (free > 0) free / daysLeft else 0
    /** oldest data date of the counted sources */
    val asOf: LocalDate? get() = sources.filter { s -> s.accounts.any { a -> accounts.any { it.id == a.id } } }.mapNotNull { it.asOf }.minOrNull()
}

object Forecaster {
    fun compute(
        today: LocalDate,
        cycle: Cycle,
        accounts: List<Account>,
        txs: List<Tx>,
        recs: List<RecItem>,
        budgets: Map<String, Long>,
        category: (Tx) -> String,
        treat: (Tx) -> Treat = { Treat.COUNT },
        plans: List<Planned> = emptyList(),
        /** recurring id → dates the user confirmed as skipped */
        skipped: Map<String, Set<LocalDate>> = emptyMap(),
        /** category → budget carried from previous cycles (signed, see [Carry]) */
        carries: Map<String, Long> = emptyMap(),
        /** booking id → part of it put aside in a reserve (positive): kept out of the Spielraum */
        aside: Map<String, Long> = emptyMap(),
        /** released from reserves into this cycle (positive) */
        release: Long = 0,
        /** deficit repayment due in this cycle (negative) */
        repay: Long = 0,
        /** deposits into pots this cycle (positive) and spending beyond what pots could pay (positive) */
        potDeposits: Long = 0,
        potOverflow: Long = 0,
    ): Forecast {
        val start = cycle.start
        val end = cycle.end
        val counted = accounts.filter { it.include && it.currency == "EUR" }
        val countedIds = counted.map { it.id }.toSet()
        val sources = Sources.all(accounts, txs)
        val asOf = Sources.asOfByAccount(sources)
        fun dataEnd(acc: String): LocalDate = asOf[acc] ?: LocalDate.MIN
        fun inCycle(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)

        val dues = ArrayList<Due>()
        for (r in recs) {
            if (r.status != RecStatus.CONFIRMED || r.account !in countedIds) continue
            val matching = txs.filter { Recurring.matches(it, r) && treat(it) == Treat.COUNT }
            for (t in matching) if (inCycle(t.date)) dues.add(Due(r, t.date, DueState.PAID, t.amount, t))
            val anchor = matching.maxOfOrNull { it.date }?.takeIf { it.isAfter(r.lastDate) } ?: r.lastDate
            // a manual balance is "now": everything expected up to its day is assumed to be in it
            val acc = accounts.firstOrNull { it.id == r.account }
            val manualDate = if (acc?.manualBalance == true) acc.balanceDate else null
            var k = 1
            while (true) {
                val d = r.period.step(anchor, k++)
                if (d.isAfter(end) || r.endsBefore(d)) break
                if (d.isBefore(start)) continue
                val state = when {
                    skipped[r.id]?.contains(d) == true -> DueState.SKIPPED
                    manualDate != null && !d.isAfter(manualDate) -> DueState.ASSUMED
                    d.plusDays(r.period.slack.toLong()).isBefore(dataEnd(r.account)) -> DueState.NOT_FOUND
                    else -> DueState.OPEN
                }
                dues.add(Due(r, d, state, r.effAmount))
            }
        }
        dues.sortBy { it.date }
        val open = dues.filter { it.state.counted }
        val paidIds = dues.mapNotNull { it.tx?.id }.toSet()

        val fixedRecs = recs.filter { it.status == RecStatus.CONFIRMED }
        val planStates = if (plans.isEmpty()) emptyList() else
            Plans.match(plans, txs.filter { t -> t.account in countedIds && fixedRecs.none { Recurring.matches(t, it) } }, txs)
        val planTx = HashMap<String, Planned>()
        for (ps in planStates) if (!ps.plan.isRefund) for (t in ps.txs) planTx[t.id] = ps.plan
        val part = Plans.countedAmounts(planStates, txs.associateBy { it.id })
        // a plan on an account that is not counted stays out
        val planCounted = { ps: PlanState -> ps.plan.account.isEmpty() || ps.plan.account in countedIds }
        val openPlans = planStates.filter { !it.plan.isRefund && it.open && !it.plan.date.isAfter(end) && !it.plan.date.isBefore(start) && planCounted(it) }
        val openRefunds = planStates.filter { it.plan.isRefund && it.open }
        val cycleTxs = txs.filter { it.account in countedIds && inCycle(it.date) }
        var setAsideSum = 0L; var moneyIn = 0L; var fixedPaid = 0L; var variable = 0L; var budgetSpent = 0L; var transfers = 0L; var excluded = 0L; var plannedPaid = 0L
        val spend = HashMap<String, Long>()
        val buckets = HashMap<String, Bucket>()
        for (t in cycleTxs) {
            val plan = planTx[t.id]
            if (treat(t) != Treat.COUNT || plan?.saveUp == true) { excluded += t.amount; buckets[t.id] = Bucket.EXCLUDED; continue }
            if (plan != null) { plannedPaid += t.amount; buckets[t.id] = Bucket.PLANNED_PAID; continue }
            // money expected back: only the part that does not come back counts, the money back not at all
            var a = part[t.id] ?: t.amount
            if (a != t.amount) excluded += t.amount - a
            // money put aside in a reserve: stays in the balance, out of the Spielraum
            val asideNow = if (a > 0) minOf(aside[t.id] ?: 0L, a) else 0L
            if (asideNow > 0) { a -= asideNow; excluded += asideNow; setAsideSum += asideNow }
            if (a == 0L) { buckets[t.id] = Bucket.EXCLUDED; continue }
            val c = category(t)
            when {
                c == Categories.TRANSFER -> { transfers += a; buckets[t.id] = Bucket.TRANSFER }
                a > 0 -> { moneyIn += a; buckets[t.id] = Bucket.MONEY_IN }
                t.id in paidIds -> { fixedPaid += a; buckets[t.id] = Bucket.FIXED_PAID }
                c in budgets -> { variable += a; budgetSpent += a; buckets[t.id] = Bucket.BUDGET }
                else -> { variable += a; buckets[t.id] = Bucket.VARIABLE }
            }
            // budgets cover all spending of their category (recurring payments too); refunds reduce them
            if (c !in Categories.notSpending) spend[c] = (spend[c] ?: 0) - a
        }
        val budgetLines = budgets.entries.sortedBy { Categories.all.indexOfFirst { c -> c.id == it.key } }.map { (c, limit) ->
            BudgetLine(c, limit, spend[c] ?: 0, -open.filter { it.amount < 0 && it.item.category == c }.sumOf { it.amount }, carries[c] ?: 0)
        }
        val balance = counted.sumOf { it.balance ?: 0 }

        // liquidity: walk the days to the cycle's end; open items on their day (overdue ones today),
        // budget reserves spread evenly over the remaining days
        val days = max(1, ChronoUnit.DAYS.between(today, end).toInt() + 1)
        val reserve = budgetLines.sumOf { it.reserve }
        val byDay = (open.map { (if (it.date.isBefore(today)) today else it.date) to it.amount } +
            openPlans.map { (if (it.plan.date.isBefore(today)) today else it.plan.date) to it.remaining } +
            openRefunds.filter { !it.plan.date.isBefore(today) && !it.plan.date.isAfter(end) }.map { it.plan.date to it.remaining })
            .groupBy({ it.first }, { it.second })
        var bal = balance; var low = balance; var lowDate = today
        for (i in 0 until days) {
            val d = today.plusDays(i.toLong())
            bal += byDay[d]?.sum() ?: 0
            bal -= reserve * (i + 1) / days - reserve * i / days
            if (bal < low) { low = bal; lowDate = d }
        }

        val confirmed = recs.filter { it.status == RecStatus.CONFIRMED && it.active && it.account in countedIds && !it.endsBefore(today) }
        return Forecast(
            today = today, cycle = cycle, balance = balance, accounts = counted, sources = sources, dues = dues,
            openOut = open.filter { it.amount < 0 }.sumOf { it.amount },
            openIn = open.filter { it.amount > 0 }.sumOf { it.amount },
            budgets = budgetLines,
            moneyIn = moneyIn, fixedPaid = fixedPaid, variableSpent = variable, budgetSpent = budgetSpent, transfers = transfers, excluded = excluded,
            plannedPaid = plannedPaid,
            plannedOpen = openPlans.filter { !it.plan.saveUp && !(it.plan.setAside && it.plan.amount > 0) }.sumOf { it.remaining },
            plannedOpenAside = openPlans.filter { it.plan.setAside && it.plan.amount > 0 }.sumOf { it.remaining },
            setAside = setAsideSum, reserveReleased = release, deficitRepay = repay, potDeposits = potDeposits, potOverflow = potOverflow,
            plannedOpenSaveUp = openPlans.filter { it.plan.saveUp }.sumOf { it.remaining },
            savings = planStates.filter { it.open && it.plan.saveUp && it.plan.amount < 0 && planCounted(it) }.sumOf { it.plan.savingIn(start, end) },
            plans = planStates,
            buckets = buckets,
            refundsOpen = openRefunds.sumOf { it.remaining },
            refundShortfall = -planStates.filter { it.plan.closed?.let { d -> inCycle(d) } == true }.sumOf { it.shortfall },
            countedPart = part.filter { (id, v) -> txs.any { it.id == id && it.amount != v } },
            spendByCategory = spend.filterValues { it != 0L },
            fixedMonthlyOut = confirmed.filter { it.sign < 0 }.sumOf { it.monthly },
            fixedMonthlyIn = confirmed.filter { it.sign > 0 }.sumOf { it.monthly },
            lowBalance = low, lowDate = lowDate,
        )
    }
}
