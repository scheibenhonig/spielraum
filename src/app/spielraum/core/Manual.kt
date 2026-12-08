package app.spielraum.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Bookings entered by hand (cash, or something the bank export does not contain yet). Their ids
 * start with [PREFIX]. They count like imported bookings; the balance of their account includes
 * those dated after the imported balance.
 */
object Manual {
    const val PREFIX = "man:"
    const val CASH = "manual:cash"

    fun isManual(t: Tx) = t.id.startsWith(PREFIX)

    fun cashAccount() = Account(CASH, "Cash", currency = "EUR", include = true)

    /**
     * accounts with their balance plus the manual bookings after it up to [today] (the cash account:
     * all of them); a booking dated later is not money yet (see [toPlan])
     */
    fun effectiveAccounts(accounts: List<Account>, txs: List<Tx>, today: LocalDate = LocalDate.MAX): List<Account> {
        val manual = txs.filter { isManual(it) && !it.date.isAfter(today) }
        if (manual.isEmpty()) return accounts
        return accounts.map { a ->
            val add = manual.filter { it.account == a.id && (a.balanceDate == null || it.date.isAfter(a.balanceDate)) }.sumOf { it.amount }
            if (add == 0L) a else a.copy(balance = (a.balance ?: 0) + add)
        }
    }

    /**
     * Manual bookings that an import now contains: same account, amount within 1 €, date within 3 days,
     * same counterparty (or the manual one's name in the imported booking). Manual id → imported booking.
     */
    fun duplicates(manual: List<Tx>, imported: List<Tx>): Map<String, Tx> {
        val out = HashMap<String, Tx>()
        val used = HashSet<String>()
        for (m in manual.filter { isManual(it) }) {
            val name = Text.fold(Keys.display(m)).split(' ').firstOrNull { it.length >= 3 }
            val hit = imported.filter { t ->
                !isManual(t) && t.id !in used && t.account == m.account && abs(t.amount - m.amount) <= 100 &&
                    abs(ChronoUnit.DAYS.between(t.date, m.date)) <= 3 &&
                    (Keys.group(t) == Keys.group(m) || (name != null && Text.fold(Keys.display(t) + " " + t.purpose).contains(name)))
            }.minByOrNull { abs(ChronoUnit.DAYS.between(it.date, m.date)) } ?: continue
            used.add(hit.id); out[m.id] = hit
        }
        return out
    }

    fun newId(): String = PREFIX + System.currentTimeMillis()

    /**
     * A manual booking dated in the future is an expected one: a planned payment / expected income on
     * its date and account, matched to the real booking when it arrives.
     */
    fun toPlan(t: Tx, today: LocalDate, category: String): Planned =
        Planned("p" + t.id.removePrefix(PREFIX), Keys.display(t), t.amount, t.date, today, hint = "", category = category,
            account = if (t.account == CASH) "" else t.account)

    fun booking(account: String, date: LocalDate, amount: Long, counterparty: String, purpose: String, category: String?): Tx =
        Tx(newId(), account, date, amount, "EUR", counterparty, purpose = purpose, bookingText = "added by hand",
            sortKey = date.toEpochDay() * 100000 + 86399, categoryOverride = category)
}
