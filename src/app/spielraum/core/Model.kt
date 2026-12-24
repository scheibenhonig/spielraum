package app.spielraum.core

import java.time.LocalDate

/** One booked transaction. [amount] in cents, negative = money going out. */
data class Tx(
    val id: String,
    val account: String,
    val date: LocalDate,
    val amount: Long,
    val currency: String = "EUR",
    val counterparty: String = "",
    val iban: String = "",
    val purpose: String = "",
    val bookingText: String = "",
    val creditorId: String = "",
    val mandateRef: String = "",
    val bankCategory: String = "",
    /** account balance right after this booking, if the export has it */
    val balanceAfter: Long? = null,
    /** order inside one export: higher = later (same-day bookings) */
    val sortKey: Long = 0,
    /** category chosen by the user for this one transaction (null = automatic) */
    val categoryOverride: String? = null,
    /** Spielraum treatment chosen for this one transaction (null = rule / category / default) */
    val flag: Treat? = null,
)

data class Account(
    val id: String,
    val name: String,
    val iban: String = "",
    val currency: String = "EUR",
    val balance: Long? = null,
    val balanceDate: LocalDate? = null,
    /** counted in the Spielraum (balance, due payments, budgets) */
    val include: Boolean = true,
    /** balance typed in by the user (an import with a newer date replaces it) */
    val manualBalance: Boolean = false,
    /** bank name from the export (groups accounts into one data source) */
    val bank: String = "",
    /** last day an export containing this account was imported */
    val lastImport: LocalDate? = null,
)

data class ImportResult(
    val format: String,
    val accounts: List<Account>,
    val txs: List<Tx>,
    /** rows that were not taken (pending, declined, reverted …) */
    val skipped: Int = 0,
)

class ImportError(msg: String) : Exception(msg)

enum class RecStatus { SUGGESTED, CONFIRMED, REJECTED }

/**
 * A recurring payment or income: transactions with the same counterparty [key] and direction
 * ([sign]), optionally narrowed to an amount [cluster] (cents, absolute) when one counterparty has
 * several series (e.g. a subscription among other purchases at the same shop).
 */
data class RecItem(
    val id: String,
    val key: String,
    val sign: Int,
    val cluster: Long?,
    val name: String,
    val period: Period,
    /** latest amount, signed cents */
    val amount: Long,
    val lastDate: LocalDate,
    val category: String,
    val account: String,
    val count: Int,
    /** false: the next payment should already be in the data but is not (ended?) */
    val active: Boolean,
    val status: RecStatus = RecStatus.SUGGESTED,
    /** amount set by the user (signed cents), replaces [amount] in the forecast */
    val userAmount: Long? = null,
    /** last day a payment is expected (set by the user), null = open-ended */
    val endDate: LocalDate? = null,
    /** amount tolerance of a split part (cents; keeps it apart from its siblings), null = default */
    val tol: Long? = null,
    /** the name from the bookings, when the user gave it a name of their own (setting recname:<id>); never stored */
    val nameAuto: String? = null,
) {
    /** "key|sign": the group this item belongs to (used to mark a group as split) */
    val group: String get() = "$key|$sign"

    /** the counterparty and direction, without a mandate part */
    val baseGroup: String get() = key.substringBefore(Recurring.MANDATE) + "|" + sign

    /** how the group is cut: by mandate and/or by amount */
    val shape: Pair<Boolean, Boolean> get() = (Recurring.MANDATE in key) to (cluster != null)

    fun endsBefore(d: LocalDate): Boolean = endDate != null && d.isAfter(endDate)

    val effAmount: Long get() = userAmount ?: amount

    /** next expected date after [lastDate] */
    val nextDate: LocalDate get() = period.step(lastDate, 1)

    /** average per month, signed cents */
    val monthly: Long get() = Math.round(effAmount * 30.44 / period.approxDays)
}

enum class Period(
    val label: String,
    val months: Int,
    val days: Int,
    /** interval (days) between two payments that still counts as this period */
    val min: Int,
    val max: Int,
    /** occurrences needed before a suggestion */
    val minCount: Int,
    /** days around an expected date in which a booking counts as that payment */
    val slack: Int,
) {
    WEEKLY("weekly", 0, 7, 6, 8, 4, 2),
    BIWEEKLY("every 2 weeks", 0, 14, 12, 16, 4, 4),
    MONTHLY("monthly", 1, 0, 25, 36, 3, 8),
    BIMONTHLY("every 2 months", 2, 0, 55, 68, 3, 12),
    QUARTERLY("quarterly", 3, 0, 82, 100, 3, 15),
    HALFYEARLY("every 6 months", 6, 0, 170, 195, 2, 20),
    YEARLY("yearly", 12, 0, 350, 380, 2, 25);

    val approxDays: Double get() = if (months > 0) months * 30.44 else days.toDouble()

    /** [k]-th date after [anchor] (k may be negative); months keep the anchor's day where possible */
    fun step(anchor: LocalDate, k: Int): LocalDate =
        if (months > 0) anchor.plusMonths(months.toLong() * k) else anchor.plusDays(days.toLong() * k)
}
