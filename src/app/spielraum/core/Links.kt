package app.spielraum.core

import java.net.URLDecoder
import java.time.LocalDate

/**
 * Links that add entries, e.g. produced by an AI assistant:
 *   spielraum://plan?name=Bike&amount=-1000&date=2027-04-01&saveup=1&hint=Rose&category=Leisure
 *   spielraum://booking?date=2026-10-18&amount=-23.50&name=Bakery&category=Groceries&account=cash
 * They only add (after the user confirms); they never change or delete anything.
 */
object Links {
    const val SCHEME = "spielraum"

    sealed class Action {
        abstract val summary: String
        data class Plan(val plan: Planned, override val summary: String) : Action()
        data class Booking(val tx: Tx, override val summary: String) : Action()
    }

    data class Result(val actions: List<Action>, val errors: List<String>, val warnings: List<String>)

    /** the format, for the help page and to give to an AI assistant */
    val FORMAT = """
Spielraum links add entries after you confirm them. One link per entry; several links in one text are fine.

Planned payment or expected income:
spielraum://plan?name=Bike&amount=-1000&date=2027-04-01
  name     what it is (required)
  amount   in euros, negative = payment, positive = income or money back (required)
  date     when it is due, YYYY-MM-DD (required)
  saveup   1 = save up for it until the date (payments only)
  hint     a word the booking will contain (shop name), for matching
  category a category name, e.g. Groceries, Shopping, Travel
  account  the account's name or IBAN it is expected on (optional)

Booking that is not in a bank export yet (e.g. cash):
spielraum://booking?date=2026-10-18&amount=-23.50&name=Bakery&category=Groceries
  date, amount, name as above; note (optional text); account=cash (default) or the account's name

Write spaces as %20 or +. Amounts may use a comma or a dot for cents.
""".trim()

    val FORMAT_DE = """
Spielraum-Links legen Einträge an, nachdem du sie bestätigt hast. Ein Link pro Eintrag; mehrere Links in einem Text sind kein Problem. Die Feldnamen bleiben englisch.

Geplante Zahlung oder erwartete Einnahme:
spielraum://plan?name=Fahrrad&amount=-1000&date=2027-04-01
  name     was es ist (Pflicht)
  amount   in Euro, negativ = Zahlung, positiv = Einnahme oder Rückzahlung (Pflicht)
  date     wann es fällig ist, JJJJ-MM-TT (Pflicht)
  saveup   1 = bis zum Datum ansparen (nur bei Zahlungen)
  hint     ein Wort, das in der Buchung stehen wird (z. B. Name des Ladens), zum Zuordnen
  category ein Kategoriename, z. B. Lebensmittel, Einkaufen, Reisen
  account  Name oder IBAN des Kontos, auf dem es erwartet wird (optional)

Buchung, die noch in keinem Bankexport steht (z. B. bar bezahlt):
spielraum://booking?date=2026-10-18&amount=-23.50&name=Bäckerei&category=Auswärts%20essen
  date, amount, name wie oben; note (optionaler Text); account=bar (Standard) oder der Name des Kontos

Leerzeichen als %20 oder + schreiben. Beträge dürfen Komma oder Punkt für die Cent haben.
""".trim()

    /** German field names and kinds are accepted too (the documented format stays English) */
    private val FIELD_ALIAS = mapOf("betrag" to "amount", "datum" to "date", "kategorie" to "category", "konto" to "account", "ansparen" to "saveup", "hinweis" to "hint", "notiz" to "note")
    private val YES = setOf("1", "true", "yes", "ja")

    private val linkRe = Regex("""spielraum://[^\s<>"'`)\]]+""", RegexOption.IGNORE_CASE)

    fun find(text: String): List<String> = linkRe.findAll(text).map { it.value.trimEnd('.', ',', ';', '!', '?') }.toList()

    fun hasLinks(text: String?): Boolean = text != null && linkRe.containsMatchIn(text)

    /** category id for a name or id (case-insensitive, with or without the icon); null if unknown */
    fun category(raw: String): String? {
        val q = Text.fold(raw.trim())
        if (q.isEmpty()) return null
        return Categories.all.firstOrNull { Text.fold(it.id) == q || Text.fold(it.name) == q || Text.fold("${it.icon} ${it.name}") == q }?.id
            ?: Categories.all.firstOrNull { Text.fold(Categories.tr(it.name)) == q || Text.fold("${it.icon} ${Categories.tr(it.name)}") == q }?.id
            ?: Categories.all.firstOrNull { Text.fold(it.name).startsWith(q) || Text.fold(Categories.tr(it.name)).startsWith(q) }?.id
    }

    fun parse(text: String, today: LocalDate, accounts: List<Account> = emptyList(), idBase: Long = System.currentTimeMillis()): Result {
        val actions = ArrayList<Action>(); val errors = ArrayList<String>(); val warnings = ArrayList<String>()
        find(text).forEachIndexed { i, link ->
            try {
                val rest = link.substring(SCHEME.length + 3)
                val kind = Text.fold(rest.substringBefore('?').trim('/'))
                val q = rest.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
                    Text.fold(it.substringBefore('=')).let { k -> FIELD_ALIAS[k] ?: k } to URLDecoder.decode(it.substringAfter('='), "UTF-8").trim()
                }
                fun need(k: String) = q[k]?.takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("“$k” is missing")
                val name = need("name")
                val amount = Text.cents(need("amount"))?.takeIf { it != 0L } ?: throw IllegalArgumentException("amount “${q["amount"]}” is not a number")
                val date = Text.date(need("date")) ?: throw IllegalArgumentException("date “${q["date"]}” is not a date")
                val cat = q["category"]?.takeIf { it.isNotEmpty() }?.let { c ->
                    category(c) ?: run { warnings.add("$name: category “$c” is unknown, using Other"); Categories.OTHER }
                }
                when (kind) {
                    "plan", "expect", "expected", "geplant", "erwartet" -> {
                        val save = q["saveup"]?.let { Text.fold(it) in YES } == true && amount < 0
                        val accRaw = q["account"]?.takeIf { it.isNotEmpty() }
                        val acc = accRaw?.let { a -> accounts.firstOrNull { Text.fold(it.name) == Text.fold(a) || it.id == a || it.iban == a.replace(" ", "") }?.id
                            ?: run { warnings.add("$name: account “$a” not found, any account"); "" } } ?: ""
                        val p = Planned("p${idBase}_$i", name, amount, date, minOf(today, date), save, q["hint"] ?: "", cat ?: Categories.OTHER, account = acc)
                        actions.add(Action.Plan(p, "${if (amount < 0) "Plan" else "Expected"}: $name ${Text.euro(amount)} on $date" + (if (save) " (save up)" else "")))
                    }
                    "booking", "buchung" -> {
                        val accRaw = q["account"]?.takeIf { it.isNotEmpty() }
                        val acc = if (accRaw == null || Text.fold(accRaw) in setOf("cash", "bar", "bargeld")) Manual.CASH else
                            accounts.firstOrNull { Text.fold(it.name) == Text.fold(accRaw) || it.id == accRaw || it.iban == accRaw.replace(" ", "") }?.id
                                ?: run { warnings.add("$name: account “$accRaw” not found, using Cash"); Manual.CASH }
                        val t = Manual.booking(acc, date, amount, name, q["note"] ?: "", cat).copy(id = Manual.PREFIX + idBase + "_" + i)
                        actions.add(Action.Booking(t, "Booking: $name ${Text.euro(amount)} on $date" + (if (acc == Manual.CASH) " (cash)" else "")))
                    }
                    else -> throw IllegalArgumentException("unknown kind “$kind” (plan or booking)")
                }
            } catch (e: Exception) {
                errors.add("Link ${i + 1}: ${e.message}")
            }
        }
        return Result(actions, errors, warnings)
    }
}
