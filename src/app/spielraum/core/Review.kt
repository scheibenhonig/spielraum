package app.spielraum.core

import kotlin.math.abs

/**
 * Categorising "Other" with an AI assistant: [export] writes the open counterparties (largest first)
 * with short, cleaned examples and the expected JSON answer; [parse] reads the answer back. Only
 * short ids travel back and forth; no IBANs, no account names.
 */
object Review {
    data class Item(val id: String, val key: String, val name: String, val txs: List<Tx>)

    data class Answer(
        /** group key → category id (existing or new) */
        val assignments: Map<String, String>,
        val newCategories: List<Category>,
        val problems: List<String>,
    )

    fun id(key: String): String = Text.sha1("review|$key").take(8)

    /** "Other" bookings grouped by counterparty, largest total first */
    fun items(txs: List<Tx>, category: (Tx) -> String): List<Item> =
        txs.filter { category(it) == Categories.OTHER }.groupBy { Keys.group(it) }.entries
            .sortedByDescending { e -> e.value.sumOf { abs(it.amount) } }
            .map { (k, l) -> Item(id(k), k, Keys.display(l.first()), l) }

    private val noise = Regex("""(?i)\b(EREF|MREF|CRED|KREF|SVWZ|ABWA|ABWE|IBAN|BIC)\s*[:+]\s*\S+|\b[A-Z]{2}\d{2}[A-Z0-9]{10,30}\b|\b\d{6,}\b|\b[0-9a-f]{16,}\b""")

    /** purpose without references, IBANs and long numbers */
    fun clean(s: String): String = s.replace(noise, " ").replace(Regex("\\s+"), " ").trim()

    const val MAX_ITEMS = 150
    const val MAX_CHARS = 40_000

    /** the text to share and how many items it contains */
    private val PROMPT_EN = """Please categorise my bank bookings (from my budgeting app "Spielraum").

Each item below is one counterparty with its bookings. Assign each item to ONE category from the list. Use the category ids exactly as given. If no category fits well and several items would share a new one, you may create a new category. Leave out items you are unsure about.

Answer ONLY with JSON in exactly this format (no other text):
{
  "new_categories": [ {"id": "hobby", "name": "Hobby", "icon": "🎨"} ],
  "assignments": [ {"id": "<item id>", "category": "<category id>"} ]
}

Categories (id: name):
"""
    private val PROMPT_DE = """Bitte ordne meine Kontobuchungen Kategorien zu (aus meiner Budget-App „Spielraum“).

Jeder Eintrag unten ist ein Empfänger oder Absender mit seinen Buchungen. Ordne jeden Eintrag GENAU EINER Kategorie aus der Liste zu. Verwende die Kategorie-IDs genau so, wie sie dastehen. Passt keine Kategorie gut und würden sich mehrere Einträge eine neue teilen, darfst du eine neue Kategorie anlegen. Lass Einträge weg, bei denen du unsicher bist.

Antworte NUR mit JSON in genau diesem Format (kein anderer Text, Schlüssel auf Englisch lassen):
{
  "new_categories": [ {"id": "hobby", "name": "Hobby", "icon": "🎨"} ],
  "assignments": [ {"id": "<Eintrags-ID>", "category": "<Kategorie-ID>"} ]
}

Kategorien (ID: Name):
"""

    /** the text to share and how many items it contains; [de] = German prompt and category names */
    fun export(items: List<Item>, cats: List<Category>, de: Boolean = false): Pair<String, Int> {
        val sb = StringBuilder(if (de) PROMPT_DE else PROMPT_EN)
        for (c in cats) if (c.id != Categories.OTHER) sb.append("- ${c.id}: ${if (de) Categories.tr(c.name) else c.name}\n")
        sb.append(if (de) "\nEinträge (ID | Empfänger/Absender | Buchungen | Beispiele für Verwendungszweck und Betrag):\n" else "\nItems (id | counterparty | bookings | examples of purpose and amount):\n")
        var n = 0
        for (it in items) {
            if (n >= MAX_ITEMS || sb.length > MAX_CHARS) break
            val total = it.txs.sumOf { t -> t.amount }
            val ex = it.txs.take(2).joinToString(" / ") { t ->
                val p = clean(t.purpose).take(70)
                (if (p.isBlank()) clean(t.bookingText).take(30) else p) + " (" + "%.2f".format(java.util.Locale.ROOT, t.amount / 100.0) + " EUR)"
            }
            sb.append("${it.id} | ${clean(it.name).take(50)} | ${it.txs.size}x, ${if (de) "gesamt" else "total"} ${"%.2f".format(java.util.Locale.ROOT, total / 100.0)} EUR | $ex\n")
            n++
        }
        if (n < items.size) sb.append(if (de) "\n(${items.size - n} kleinere Einträge fehlen noch; sie kommen beim nächsten Mal.)\n" else "\n(${items.size - n} smaller items left out; they can be sent next time.)\n")
        return sb.toString() to n
    }

    /** reads an answer; [items] by id, [known] category ids that exist already */
    fun parse(text: String, items: Map<String, Item>, known: Set<String>): Answer {
        val raw = Json.extractObject(text) ?: throw Json.Error("No JSON object found in the text.")
        val root = Json.parse(raw) as? Map<*, *> ?: throw Json.Error("The JSON is not an object.")
        val problems = ArrayList<String>()
        val newCats = ArrayList<Category>()
        val idMap = HashMap<String, String>() // id in the answer → id in the app
        fun list(vararg keys: String): List<*> = keys.firstNotNullOfOrNull { root[it] as? List<*> }.orEmpty()
        fun str(m: Map<*, *>, vararg keys: String): String = keys.firstNotNullOfOrNull { m[it] as? String }?.trim().orEmpty()
        for (c in list("new_categories", "neue_kategorien")) {
            val m = c as? Map<*, *> ?: continue
            val cid = (m["id"] as? String)?.trim().orEmpty()
            val name = str(m, "name")
            if (cid.isEmpty() || name.isEmpty()) { problems.add("new category without id or name"); continue }
            val existing = Categories.all.firstOrNull { it.id == cid || it.name.equals(name, ignoreCase = true) || Categories.tr(it.name).equals(name, ignoreCase = true) }
            if (existing != null) { idMap[cid] = existing.id; continue }
            val nc = Category(Categories.newId(name) + newCats.size, name, str(m, "icon", "symbol").take(4).ifEmpty { "🏷" }, emptyList())
            newCats.add(nc); idMap[cid] = nc.id
        }
        val out = LinkedHashMap<String, String>()
        for (a in list("assignments", "zuordnungen")) {
            val m = a as? Map<*, *> ?: continue
            val iid = (m["id"] as? String)?.trim().orEmpty()
            val cat = str(m, "category", "kategorie")
            val item = items[iid]
            val target = idMap[cat] ?: cat.takeIf { it in known && it != Categories.OTHER }
            when {
                item == null -> problems.add("unknown item $iid")
                target == null -> problems.add("unknown category “$cat” for ${item.name}")
                else -> out[item.key] = target
            }
        }
        return Answer(out, newCats, problems)
    }
}
