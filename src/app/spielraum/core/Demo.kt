package app.spielraum.core

import java.time.LocalDate

/**
 * Demo data: the same bank exports the tests use (a Volksbank CSV and a Revolut CSV), relative to a
 * date, plus a small setup (budgets, plans, money expected back, a cash booking). Deterministic for a
 * given date, so a problem seen in the demo profile can be reproduced from [VERSION] and the date.
 */
object Demo {
    const val VERSION = 1

    /** names of the recurring payments the demo confirms */
    val CONFIRM = listOf("Hausverwaltung", "ACME", "Disney", "Telekom", "Spotify")

    private fun day(m: LocalDate, d: Int): LocalDate = m.withDayOfMonth(minOf(d, m.lengthOfMonth()))

    private fun money(c: Long) = "%.2f".format(java.util.Locale.ROOT, c / 100.0).replace('.', ',')

    /**
     * Volksbank (Atruvia) CSV, newest first, Windows-1252 like older exports: six months before
     * [today] up to [today]. [extras]: the demo's one-off bookings (rental car, dinner with friends).
     */
    fun volksbankCsv(today: LocalDate, extras: Boolean = false): ByteArray {
        data class R(val d: LocalDate, val name: String, val iban: String, val text: String, val purpose: String, val amount: Long, val cat: String = "", val cred: String = "", val mandate: String = "")
        val rows = ArrayList<R>()
        val from = today.minusMonths(6).withDayOfMonth(1)
        var m = from
        while (!m.isAfter(today)) {
            rows.add(R(m.withDayOfMonth(1), "Hausverwaltung Berger GmbH", "DE00123456789012345678", "Dauerauftrag", "Miete Wohnung 2 OG", -78000))
            if (m.withDayOfMonth(28) <= today) rows.add(R(m.withDayOfMonth(28), "ACME Software GmbH", "DE00234567890123456789", "Lohn/Gehalt", "GEHALT ${m.monthValue}/${m.year}", 285000))
            rows.add(R(day(m, 12), "PayPal Europe S.a.r.l. et Cie S.C.A", "LU89751000135104200E", "Basislastschrift",
                "PP.4711.PP . Disney Plus, Ihr Einkauf bei Disney Plus", -899, "", "LU96ZZZ0000000000000000058", "DEMO-MANDATE-001"))
            rows.add(R(m.withDayOfMonth(3), "Telekom Deutschland GmbH", "DE00345678901234567890", "Basislastschrift", "Kd-Nr 5678 Rechnung", if (m.monthValue == from.plusMonths(4).monthValue) -4795 else -4495, "", "DE00ZZZ00000012345", "TK-1"))
            for (w in listOf(2, 9, 16, 23)) {
                val d = m.withDayOfMonth(w)
                if (d <= today) rows.add(R(d, "REWE Markt GmbH-Zw", "", "Kartenzahlung", "REWE SAGT DANKE 1234", -(2400L + (w * 617 + m.monthValue * 811) % 5200), "Lebensmittel / Getränke"))
            }
            rows.add(R(m.withDayOfMonth(3), "Revolut Bank UAB", "LT123250000000000000", "Überweisung", "Top-up Revolut", -15000))
            m = m.plusMonths(1)
        }
        rows.add(R(from.plusMonths(1).withDayOfMonth(20), "Allianz Versicherungs-AG", "DE00456789012345678901", "Basislastschrift", "Kfz-Versicherung ${from.year}", -41230))
        rows.add(R(from.plusMonths(3).withDayOfMonth(9), "Saturn", "", "Kartenzahlung", "Saturn Fil 21", -11499))
        rows.add(R(from.plusMonths(5).withDayOfMonth(9), "Saturn", "", "Kartenzahlung", "Saturn Fil 21", -11499)) // twice, two months apart: no suggestion
        if (extras) {
            rows.add(R(today.minusDays(12), "Zalando Payments GmbH", "DE00567890123456789012", "Lastschrift", "Bestellung 4711 Retoure", -8990))
            rows.add(R(today.minusDays(9), "Gasthaus Zur Linde", "", "Kartenzahlung", "Geburtstagsessen", -9600))
            rows.add(R(today.minusDays(7), "Anna Beispiel", "DE00678901234567890123", "Gutschrift", "Wero Geburtstagsessen", 3200))
        }
        val sorted = rows.filter { !it.d.isAfter(today) }.sortedByDescending { it.d }
        var bal = 412055L
        val balances = HashMap<R, Long>()
        for (r in sorted) { balances[r] = bal; bal -= r.amount }
        val sb = StringBuilder()
        sb.append("Bezeichnung Auftragskonto;IBAN Auftragskonto;BIC Auftragskonto;Bankname Auftragskonto;Buchungstag;Valutadatum;Name Zahlungsbeteiligter;IBAN Zahlungsbeteiligter;BIC (SWIFT-Code) Zahlungsbeteiligter;Buchungstext;Verwendungszweck;Betrag;Waehrung;Saldo nach Buchung;Bemerkung;Kategorie;Steuerrelevant;Glaeubiger ID;Mandatsreferenz\r\n")
        for (r in sorted) {
            val d = "%02d.%02d.%04d".format(r.d.dayOfMonth, r.d.monthValue, r.d.year)
            sb.append("Girokonto;DE44500105175407324931;GENODEF1XXX;Volksbank Testtal eG;$d;$d;${r.name};${r.iban};;${r.text};\"${r.purpose}\";${money(r.amount)};EUR;${money(balances[r]!!)};;${r.cat};;${r.cred};${r.mandate}\r\n")
        }
        return sb.toString().toByteArray(charset("windows-1252"))
    }

    /** Revolut statement CSV: six months before [today] up to [today], with a pending payment and an ATM fee */
    fun revolutCsv(today: LocalDate): ByteArray {
        val sb = StringBuilder("Type,Product,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance\n")
        var bal = 0L
        fun row(type: String, d: LocalDate, desc: String, amount: Long, fee: Long = 0, state: String = "COMPLETED", cur: String = "EUR") {
            if (d.isAfter(today)) return
            if (state == "COMPLETED") bal += amount - fee
            sb.append("$type,Current,$d 10:00:00,${if (state == "COMPLETED") "$d 10:00:05" else ""},$desc,${amount / 100.0},${fee / 100.0},$cur,$state,${if (state == "COMPLETED") "${bal / 100.0}" else ""}\n")
        }
        var m = today.minusMonths(6).withDayOfMonth(1)
        while (!m.isAfter(today)) {
            row("TOPUP", m.withDayOfMonth(3), "Top-Up by *7712", 15000)
            row("CARD_PAYMENT", m.withDayOfMonth(7), "Spotify", -1199)
            if (m.monthValue % 2 == 0) row("CARD_PAYMENT", m.withDayOfMonth(12), "Lidl", -2680)
            row("CARD_PAYMENT", m.withDayOfMonth(13), "Café Glück", -520)
            m = m.plusMonths(1)
        }
        val now = today.withDayOfMonth(1)
        row("CARD_PAYMENT", now.withDayOfMonth(14), "Amazon", -4200, state = "PENDING")
        row("ATM", now.withDayOfMonth(16), "Cash at Sparkasse", -4000, fee = 200)
        return sb.toString().toByteArray()
    }

    /** the demo's bank exports (file name → bytes) */
    fun files(today: LocalDate): List<Pair<String, ByteArray>> =
        listOf("demo-volksbank.csv" to volksbankCsv(today, extras = true), "demo-revolut.csv" to revolutCsv(today))

    data class Setup(val budgets: Map<String, Long>, val plans: List<Planned>, val manual: List<Tx>)

    /** budgets, plans and money expected back, for the imported demo bookings [txs] */
    fun setup(today: LocalDate, txs: List<Tx>): Setup {
        val plans = ArrayList<Planned>()
        plans.add(Planned("demo-bike", "Bike", -85000, today.plusMonths(6), today.minusDays(20), saveUp = true, category = "leisure"))
        plans.add(Planned("demo-sofa", "Sofa", -39000, today.plusDays(9), today.minusDays(3), hint = "ikea", category = "shopping"))
        txs.firstOrNull { it.counterparty.startsWith("Zalando") }?.let { t ->
            plans.add(Planned("demo-return", "Return: Zalando", 8990, today.plusDays(10), t.date, origin = t.id, hint = "zalando", category = "shopping"))
        }
        val dinner = txs.firstOrNull { it.counterparty.startsWith("Gasthaus") }
        val anna = txs.firstOrNull { it.counterparty == "Anna Beispiel" }
        if (dinner != null) plans.add(Planned("demo-dinner", "Birthday dinner: friends pay back", 6400, dinner.date.plusDays(14), dinner.date,
            origin = dinner.id, category = "dining", matched = listOfNotNull(anna?.id)))
        val cash = Manual.booking(Manual.CASH, today.minusDays(2), -850, "Flea market", "", "shopping").copy(id = Manual.PREFIX + "demo-cash")
        return Setup(mapOf("groceries" to 38000L, "dining" to 7000L, "shopping" to 9000L), plans, listOf(cash))
    }
}
