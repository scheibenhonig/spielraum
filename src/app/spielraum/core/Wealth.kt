package app.spielraum.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How quickly an asset can be turned into money on the giro account. */
enum class AssetKind(val label: String, val hint: String) {
    CASH("Available today", "cash or call money you can withdraw on the day"),
    SECURITIES("Within days", "stocks, ETFs, funds — selling takes a few days"),
    LONG_TERM("Long-term", "fixed-term deposits, pension, building savings …"),
}

/**
 * Money outside the imported bank accounts (Scalable, Quirion …), kept by hand: the value as of a
 * day. Never part of the Spielraum, only of the wealth & liquidity overview.
 */
data class Asset(val id: String, val name: String, val kind: AssetKind, val value: Long, val asOf: LocalDate, val note: String = "")

data class AssetValue(val assetId: String, val date: LocalDate, val value: Long)

data class WealthSummary(
    /** balances of the accounts counted in the Spielraum */
    val counted: Long,
    /** balances of imported EUR accounts that are not counted (e.g. a savings pocket) */
    val otherAccounts: Long,
    val byKind: Map<AssetKind, Long>,
    /** assets not updated for [Wealth.STALE_DAYS] days */
    val stale: List<Asset>,
) {
    val availableToday: Long get() = counted + otherAccounts + (byKind[AssetKind.CASH] ?: 0)
    val withinDays: Long get() = byKind[AssetKind.SECURITIES] ?: 0
    val longTerm: Long get() = byKind[AssetKind.LONG_TERM] ?: 0
    val total: Long get() = availableToday + withinDays + longTerm
}

object Wealth {
    const val STALE_DAYS = 30L

    fun summary(accounts: List<Account>, assets: List<Asset>, today: LocalDate): WealthSummary {
        val eur = accounts.filter { it.currency == "EUR" }
        return WealthSummary(
            counted = eur.filter { it.include }.sumOf { it.balance ?: 0 },
            otherAccounts = eur.filter { !it.include }.sumOf { it.balance ?: 0 },
            byKind = assets.groupBy { it.kind }.mapValues { e -> e.value.sumOf { it.value } },
            stale = assets.filter { ChronoUnit.DAYS.between(it.asOf, today) > STALE_DAYS },
        )
    }

    /** total of the assets over time: on each day a value was entered, the latest value of every asset */
    fun history(values: List<AssetValue>): List<Pair<LocalDate, Long>> {
        val byAsset = values.groupBy { it.assetId }.mapValues { e -> e.value.sortedBy { it.date } }
        return values.map { it.date }.distinct().sorted().map { d ->
            d to byAsset.values.sumOf { l -> l.lastOrNull { !it.date.isAfter(d) }?.value ?: 0 }
        }
    }

    /**
     * Total wealth over the whole time of the data: the euro accounts, worked back from today's balance with their
     * bookings, plus the investments with their entered values (before the first one: that one, so entering a value
     * does not look like a gain). One point every [step] days and today. Same as wealthTimeline in the web app.
     */
    fun timeline(accounts: List<Account>, txs: List<Tx>, assets: List<Asset>, values: List<AssetValue>, today: LocalDate, step: Long = 7): List<Pair<LocalDate, Long>> {
        val accs = accounts.filter { it.currency == "EUR" && it.balance != null }
        val ids = accs.map { it.id }.toSet()
        val now = accs.sumOf { it.balance ?: 0 }
        val mine = txs.filter { it.account in ids && !it.date.isAfter(today) }.sortedByDescending { it.date }
        if (mine.isEmpty()) return emptyList()
        val hist = assets.map { a -> (values.filter { it.assetId == a.id } + AssetValue(a.id, a.asOf, a.value)).sortedBy { it.date } }
        fun assetsAt(d: LocalDate) = hist.sumOf { l -> (l.lastOrNull { !it.date.isAfter(d) } ?: l.first()).value }
        val first = mine.last().date
        val days = generateSequence(today) { it.minusDays(step) }.takeWhile { !it.isBefore(first) }.toMutableList()
        if (days.last() != first) days.add(first)
        // walk back from today: the balance at the end of day d is today's minus everything booked after d
        var i = 0; var after = 0L
        return days.map { d ->
            while (i < mine.size && mine[i].date.isAfter(d)) after += mine[i++].amount
            d to now - after + assetsAt(d)
        }.reversed()
    }
}
