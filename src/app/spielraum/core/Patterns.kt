package app.spielraum.core

/**
 * A category rule on the booking text: a regular expression matched (ignoring case) against
 * counterparty, purpose and booking type, as written and with umlauts spelled out (ae, oe, ue).
 * [sign]: 0 = any direction, -1 = payments only, 1 = incoming only.
 */
data class PatternRule(val id: String, val pattern: String, val category: String, val sign: Int = 0) {
    private val re: Regex? = try { Regex(pattern, RegexOption.IGNORE_CASE) } catch (_: Exception) { null }

    fun matches(t: Tx): Boolean {
        val r = re ?: return false
        if (sign != 0 && (t.amount < 0) != (sign < 0)) return false
        val raw = t.counterparty + " " + t.purpose + " " + t.bookingText
        return r.containsMatchIn(raw) || r.containsMatchIn(Text.fold(raw))
    }
}

object Patterns {
    /** null if [p] is a valid pattern, else the error */
    fun error(p: String): String? = if (p.isBlank()) "empty" else try { Regex(p); null } catch (e: Exception) { e.message?.lineSequence()?.firstOrNull() ?: "invalid" }

    private val stop = setOf("sepa", "lastschrift", "basislastschrift", "folgelastschrift", "erstlastschrift", "eref", "mref", "cred", "svwz",
        "abwa", "abwe", "kref", "iban", "kundennr", "kundennummer", "rechnung", "rechnungsnr", "vertrag", "vertragsnr", "datum", "abbuchung",
        "zahlung", "ihre", "fuer", "monat", "referenz", "mandat", "mandatsref", "kartenzahlung", "girocard", "dauerauftrag", "ueberweisung",
        "gutschrift", "einzug", "nummer", "gmbh", "sagt", "danke", "beitrag", "beitraege", "zeitraum", "januar", "februar", "maerz", "april",
        "juni", "juli", "august", "september", "oktober", "november", "dezember", "vielen", "dank", "ende", "end", "fuer", "ihren", "einkauf")

    /** significant words of a text (letters only, at least 4) */
    fun words(s: String): List<String> = Text.fold(s).split(Regex("[^a-z]+")).filter { it.length >= 4 && it !in stop }.distinct()

    /**
     * A pattern for "bookings like this one": the counterparty's name, plus a word of the purpose that
     * this booking shares with some, but not all, other bookings of the counterparty (the kind of
     * booking, e.g. "kfz" vs. "hausrat" at one insurer).
     */
    fun suggest(t: Tx, txs: List<Tx>): String {
        val g = Keys.group(t)
        val name = g.split(' ').filter { it.isNotBlank() }.joinToString(".*") { w -> w.replace(Regex("[^a-z0-9]")) { "\\" + it.value } }
        val same = txs.filter { it.id != t.id && Keys.group(it) == g }.map { words(it.purpose).toSet() }
        val mine = words(t.purpose)
        val pick = mine.firstOrNull { w -> same.any { w in it } && !same.all { w in it } }
            ?: mine.firstOrNull { w -> same.isNotEmpty() && same.none { w in it } && t.purpose.length < 120 }
        return listOfNotNull(name.ifEmpty { null }, pick).joinToString(".*")
    }
}
