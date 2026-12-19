package app.spielraum.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.min

/** How the "month" of the Spielraum is cut. */
enum class CycleMode(val label: String) {
    /** from one main-income booking to the day before the next */
    SALARY("Salary to salary"),
    CALENDAR("Calendar month"),
    /** from a fixed day of the month to the day before it next month */
    DAY("Fixed start day"),
}

data class Cycle(val start: LocalDate, val end: LocalDate, val mode: CycleMode, val salary: RecItem? = null) {
    val days: Int get() = ChronoUnit.DAYS.between(start, end).toInt() + 1
}

object Cycles {
    /** smallest monthly income that is taken as the main income automatically */
    const val MIN_SALARY = 100_000L

    /** the item chosen by the user, else the largest confirmed monthly income of at least 1 000 € */
    fun mainIncome(recs: List<RecItem>, mainId: String?): RecItem? {
        if (mainId != null) recs.firstOrNull { it.id == mainId && it.sign > 0 && it.status != RecStatus.REJECTED }?.let { return it }
        return recs.filter { it.sign > 0 && it.status == RecStatus.CONFIRMED && it.period == Period.MONTHLY && it.effAmount >= MIN_SALARY }
            .maxByOrNull { it.effAmount }
    }

    fun calendar(today: LocalDate) = Cycle(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()), CycleMode.CALENDAR)

    fun fixedDay(today: LocalDate, day: Int): Cycle {
        fun startIn(ym: YearMonth) = ym.atDay(min(day.coerceIn(1, 31), ym.lengthOfMonth()))
        var ym = YearMonth.from(today)
        var s = startIn(ym)
        if (s.isAfter(today)) { ym = ym.minusMonths(1); s = startIn(ym) }
        return Cycle(s, startIn(ym.plusMonths(1)).minusDays(1), CycleMode.DAY)
    }

    /**
     * Starts at the latest main-income booking; if the next one is already due (late, or not in the
     * data yet) the new cycle starts at its expected date and the income counts as still expected.
     */
    fun salary(today: LocalDate, main: RecItem, txs: List<Tx>): Cycle {
        val booked = txs.filter { !it.date.isAfter(today) && Recurring.matches(it, main) }.maxOfOrNull { it.date }
        val last = listOfNotNull(booked, main.lastDate.takeIf { !it.isAfter(today) }).maxOrNull() ?: return calendar(today)
        var k = 0
        while (!main.period.step(last, k + 1).isAfter(today)) k++
        return Cycle(main.period.step(last, k), main.period.step(last, k + 1).minusDays(1), CycleMode.SALARY, main)
    }

    fun current(today: LocalDate, mode: CycleMode, day: Int, recs: List<RecItem>, txs: List<Tx>, mainId: String?): Cycle = when (mode) {
        CycleMode.CALENDAR -> calendar(today)
        CycleMode.DAY -> fixedDay(today, day)
        CycleMode.SALARY -> mainIncome(recs, mainId)?.let { salary(today, it, txs) } ?: calendar(today)
    }
}

/** One bank the data comes from (all Revolut accounts are one source, a Volksbank's accounts another). */
data class Source(val id: String, val name: String, val accounts: List<Account>, val asOf: LocalDate?)

object Sources {
    fun id(a: Account): String = when {
        a.id.startsWith("revolut:") -> "revolut"
        a.id.startsWith(TradeRepublic.PREFIX) -> "traderepublic"
        a.iban.length >= 12 && a.iban.startsWith("DE") -> "blz:" + a.iban.substring(4, 12) // German bank code
        else -> a.id
    }

    /** [Source.asOf]: newest booking, imported balance date or import day of any of its accounts */
    fun all(accounts: List<Account>, txs: List<Tx>): List<Source> {
        val newest = HashMap<String, LocalDate>()
        // bookings added by hand do not make a bank's data fresh
        for (t in txs) { if (t.id.startsWith(Manual.PREFIX)) continue; val d = newest[t.account]; if (d == null || t.date.isAfter(d)) newest[t.account] = t.date }
        return accounts.filter { it.id != Manual.CASH }.groupBy { id(it) }.map { (sid, accs) ->
            val asOf = accs.flatMap { listOfNotNull(newest[it.id], if (it.manualBalance) null else it.balanceDate, it.lastImport) }.maxOrNull()
            val name = accs.map { it.bank }.firstOrNull { it.isNotBlank() } ?: if (sid == "revolut") "Revolut" else accs.joinToString { it.name }
            Source(sid, name, accs, asOf)
        }.sortedBy { it.name }
    }

    /** account id → its source's date */
    fun asOfByAccount(sources: List<Source>): Map<String, LocalDate> =
        sources.flatMap { s -> s.accounts.mapNotNull { a -> s.asOf?.let { a.id to it } } }.toMap()
}

/** Past cycles and what was spent in them (budget history). */
object History {
    /** the cycle before [c] ([day]: the fixed start day setting) */
    fun previous(c: Cycle, txs: List<Tx>, day: Int): Cycle {
        val start = when (c.mode) {
            CycleMode.CALENDAR -> c.start.minusMonths(1).withDayOfMonth(1)
            CycleMode.DAY -> Cycles.fixedDay(c.start.minusDays(1), day).start
            CycleMode.SALARY -> {
                val sal = c.salary!!
                txs.filter { Recurring.matches(it, sal) && it.date.isBefore(c.start.minusDays(14)) }.maxOfOrNull { it.date }
                    ?.takeIf { it.isAfter(c.start.minusDays(50)) } ?: sal.period.step(c.start, -1)
            }
        }
        return Cycle(start, c.start.minusDays(1), c.mode, c.salary)
    }

    /** [n] previous cycles, oldest first */
    fun cycles(current: Cycle, txs: List<Tx>, day: Int, n: Int): List<Cycle> {
        val out = ArrayList<Cycle>()
        var c = current
        repeat(n) { c = previous(c, txs, day); out.add(0, c) }
        return out
    }

    /** spending of [cat] in [c] (positive cents): fixed costs (bookings of recurring payments) and variable spending */
    data class Spent(val fixed: Long, val variable: Long) { val total: Long get() = fixed + variable }

    /**
     * what was spent in [cat] in [c]: bookings of recurring payments (confirmed or to review) are the
     * fixed part, the rest is variable (the budget's part). Excluded bookings are left out; [amountOf]
     * gives the part of a booking that counts (money expected back).
     */
    fun split(c: Cycle, cat: String, txs: List<Tx>, recs: List<RecItem>, counted: Set<String>, category: (Tx) -> String,
              treat: (Tx) -> Treat, amountOf: (Tx) -> Long = { it.amount }): Spent {
        val fixed = recs.filter { it.status != RecStatus.REJECTED }
        var f = 0L; var v = 0L
        for (t in txs) {
            if (t.account !in counted || t.date.isBefore(c.start) || t.date.isAfter(c.end) || category(t) != cat || treat(t) != Treat.COUNT) continue
            if (fixed.any { Recurring.matches(t, it) }) f -= amountOf(t) else v -= amountOf(t)
        }
        return Spent(f, v)
    }

    /** variable spending of [cat] in [c] (positive cents): no recurring payments, transfers or excluded bookings */
    fun spent(c: Cycle, cat: String, txs: List<Tx>, recs: List<RecItem>, counted: Set<String>, category: (Tx) -> String, treat: (Tx) -> Treat): Long =
        split(c, cat, txs, recs, counted, category, treat).variable
}
