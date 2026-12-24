package app.spielraum.core

data class Category(val id: String, val name: String, val icon: String, val keywords: List<String>)

/**
 * Automatic categories from keywords in counterparty, purpose, booking text and the bank's own
 * category (Volksbank exports one). Keywords of up to 4 letters must be whole words, longer ones
 * must start a word. The first matching category wins, so the order matters.
 */
object Categories {
    const val TRANSFER = "transfer"
    const val INCOME = "income"
    const val OTHER = "other"
    const val REIMBURSEMENT = "reimbursement"
    const val TAX_REFUND = "taxrefund"

    /** categories that are money in, not spending (left out of spending lists and budgets) */
    val notSpending = setOf(TRANSFER, INCOME, REIMBURSEMENT, TAX_REFUND)

    private val builtIn = listOf(
        Category(TRANSFER, "Own transfers", "⇄", listOf("umbuchung", "uebertrag", "eigenes konto", "eigene konten", "revolut", "top-up", "topup", "aufladung")),
        // incoming money from the tax office; not in the Spielraum by default (see Treatment)
        Category(TAX_REFUND, "Tax refunds", "🏛", listOf("finanzamt", "steuererstattung", "einkommensteuer", "erstattung est", "kirchensteuer")),
        Category(INCOME, "Income", "💶", listOf("gehalt", "lohn", "bezuege", "salary", "payroll", "kindergeld", "familienkasse", "rente ", "rentenzahlung", "arbeitsagentur", "elterngeld", "bafoeg")),
        // money back from friends etc.: incoming Wero payments (Volksbank shows "Wero" in the purpose), refunds
        Category(REIMBURSEMENT, "Reimbursements", "↩", listOf("wero", "erstattung", "rueckerstattung", "auslagenerstattung", "auslagen", "refund")),
        Category("savings", "Savings & investing", "🏦", listOf("sparplan", "trade republic", "scalable", "depot", "tagesgeld", "festgeld", "bausparkasse", "wertpapier", "etf", "comdirect", "consorsbank", "ing-diba", "smartbroker")),
        Category("housing", "Housing", "🏠", listOf("miete", "kaltmiete", "warmmiete", "hausverwaltung", "wohnungsbau", "wohnungsgenossenschaft", "nebenkosten", "hausgeld", "grundsteuer", "vonovia", "immobilien")),
        Category("utilities", "Energy, phone & internet", "💡", listOf("stadtwerke", "strom", "erdgas", "gasversorgung", "e.on", "eon", "vattenfall", "enbw", "rwe", "yello", "lichtblick", "tibber", "ostrom", "telekom", "vodafone", "o2", "telefonica", "1&1", "1und1", "congstar", "freenet", "fraenk", "rundfunk", "beitragsservice", "ard zdf", "mobilfunk", "glasfaser", "kabel deutschland", "pyur", "netcologne", "m-net")),
        Category("insurance", "Insurance", "🛡", listOf("versicherung", "allianz", "huk", "huk-coburg", "ergo", "axa", "debeka", "devk", "r+v", "generali", "signal iduna", "krankenkasse", "aok", "barmer", "dak", "techniker", "haftpflicht", "hanse merkur", "hansemerkur", "check24 versicherung", "wgv", "lvm", "provinzial")),
        Category("subscriptions", "Subscriptions", "🔁", listOf("netflix", "spotify", "disney", "apple.com", "apple services", "itunes", "google play", "youtube", "amazon prime", "prime video", "audible", "dazn", "sky deutschland", "wow tv", "chatgpt", "openai", "anthropic", "claude.ai", "microsoft", "adobe", "dropbox", "icloud", "patreon", "github", "kindle unlimited", "deezer", "tidal", "zeit online", "spiegel", "abo", "abonnement", "mitgliedsbeitrag")),
        Category("groceries", "Groceries & drugstore", "🛒", listOf("rewe", "edeka", "aldi", "lidl", "penny", "netto", "kaufland", "norma", "tegut", "globus", "denns", "alnatura", "bio company", "biomarkt", "lebensmittel", "supermarkt", "dm drogerie", "dm-drogerie", "dm fil", "rossmann", "mueller", "budni", "getraenke", "hit markt", "marktkauf", "famila", "combi", "nahkauf", "picnic", "flink", "knuspr")),
        Category("dining", "Eating out", "🍽", listOf("restaurant", "cafe", "bistro", "baeckerei", "backerei", "backhaus", "baecker", "mcdonald", "burger king", "burger", "lieferando", "wolt", "uber eats", "starbucks", "pizza", "pizzeria", "imbiss", "doener", "kebab", "gastronomie", "kantine", "mensa", "subway", "kfc", "vapiano", "sushi", "bar ", "brauhaus", "biergarten")),
        Category("transport", "Transport", "🚆", listOf("deutsche bahn", "db vertrieb", "db fernverkehr", "db regio", "bahn.de", "bvg", "mvg", "hvv", "vbb", "rmv", "kvb", "vrs", "vvs", "uber", "bolt", "free now", "freenow", "flixbus", "flixtrain", "tier mobility", "lime", "voi", "deutschlandticket", "nahverkehr", "verkehrsbetriebe", "verkehrsverbund", "share now", "miles mobility", "sixt share", "nextbike", "call a bike")),
        Category("car", "Car & fuel", "⛽", listOf("aral", "shell", "esso", "jet", "totalenergies", "tankstelle", "star tankstelle", "agip", "adac", "kfz", "parkhaus", "parken", "parkster", "easypark", "apcoa", "werkstatt", "autohaus", "atu", "tesla", "ionity", "ladestrom", "enbw mobility")),
        Category("health", "Health", "💊", listOf("apotheke", "arzt", "aerzte", "praxis", "zahnarzt", "klinik", "krankenhaus", "physio", "optik", "fielmann", "apollo optik", "doc morris", "docmorris", "shop apotheke")),
        Category("shopping", "Shopping", "🛍", listOf("amazon", "amzn", "zalando", "otto gmbh", "otto.de", "ebay", "ikea", "mediamarkt", "media markt", "saturn", "h&m", "primark", "decathlon", "galaxus", "temu", "shein", "zara", "about you", "tk maxx", "tchibo", "obi", "hornbach", "bauhaus", "toom", "douglas", "thalia", "kleinanzeigen", "conrad", "cyberport", "notebooksbilliger", "action")),
        Category("leisure", "Leisure", "🎟", listOf("kino", "cinema", "cinemaxx", "fitness", "mcfit", "urban sports", "fitx", "gym", "sportverein", "museum", "theater", "eventim", "steam", "playstation", "nintendo", "xbox", "konzert", "schwimmbad", "therme", "bowling", "zoo")),
        Category("travel", "Travel", "✈", listOf("hotel", "airbnb", "booking.com", "lufthansa", "ryanair", "eurowings", "easyjet", "condor", "expedia", "hostel", "ferienwohnung", "flughafen", "airport", "trainline")),
        Category("cash", "Cash", "💵", listOf("bargeld", "geldautomat", "atm", "cash withdrawal", "bargeldauszahlung", "auszahlung gaa", "gaa")),
        Category("fees", "Fees & taxes", "🧾", listOf("entgelt", "kontofuehrung", "gebuehr", "gebuehren", "abschluss", "finanzamt", "steuer", "kfz-steuer", "zinsen", "sollzins", "kartenpreis", "jahresgebuehr")),
        Category("donations", "Gifts & donations", "🎁", listOf("spende", "unicef", "wikimedia", "greenpeace", "wwf", "aerzte ohne grenzen", "caritas", "diakonie")),
        Category(OTHER, "Other", "•", emptyList()),
    )
    /** categories created by the user (no keywords; used through rules and per-booking choices) */
    @Volatile var custom: List<Category> = emptyList()
        set(v) { field = v; all = builtIn.dropLast(1) + v + builtIn.last(); byId = all.associateBy { it.id } }

    /** built-in categories, then the user's, "Other" last */
    @Volatile var all: List<Category> = builtIn
        private set
    @Volatile var byId: Map<String, Category> = builtIn.associateBy { it.id }
        private set

    /** set by the UI to translate the built-in names */
    @Volatile var tr: (String) -> String = { it }

    /** the name without its icon */
    fun plain(id: String): String = byId[id]?.let { tr(it.name) } ?: id
    fun name(id: String): String = byId[id]?.let { "${it.icon} ${tr(it.name)}" } ?: id

    /** a new id for a user category named [name] */
    fun newId(name: String): String = "c_" + Text.squash(name, 24).ifEmpty { "cat" } + "_" + (System.currentTimeMillis() % 100000)

    private class Kw(val word: String, val whole: Boolean)
    private val compiled = builtIn.map { c -> c.id to c.keywords.map { Kw(Text.fold(it), it.trimEnd().length <= 4) } }

    private fun isWordChar(c: Char) = c.isLetterOrDigit()

    private fun hit(text: String, k: Kw): Boolean {
        val w = k.word
        var i = text.indexOf(w)
        while (i >= 0) {
            val startOk = i == 0 || !isWordChar(text[i - 1]) || !isWordChar(w[0])
            val end = i + w.length
            val endOk = !k.whole || end >= text.length || !isWordChar(text[end]) || !isWordChar(w.last())
            if (startOk && endOk) return true
            i = text.indexOf(w, i + 1)
        }
        return false
    }

    /** category from the transaction alone (no user rules) */
    fun auto(t: Tx, ownIbans: Set<String>): String {
        if (t.iban.isNotBlank() && t.iban in ownIbans) return TRANSFER
        if (t.account.startsWith("revolut:")) when (t.bookingText.uppercase()) {
            "TOPUP", "EXCHANGE" -> return TRANSFER
            "TRANSFER" -> if (Text.fold(t.counterparty).let { d -> listOf("pocket", "vault", "savings", "sparen", "to eur").any { d.contains(it) } }) return TRANSFER
            "ATM" -> return "cash"
            "FEE" -> return "fees"
        }
        if (t.account.startsWith(TradeRepublic.PREFIX)) {
            val ty = t.bookingText.uppercase()
            // buying and selling securities moves money into / out of the depot: an own transfer, not spending or income
            if (ty in setOf("BUY", "SELL", "SAVINGS_PLAN", "BENEFITS_SAVEBACK")) return TRANSFER
            if (ty in setOf("DIVIDEND", "DISTRIBUTION", "INTEREST_PAYMENT") && t.amount > 0) return INCOME
            if (ty in setOf("TAX_OPTIMIZATION", "EARNINGS", "PRE_DETERMINED_TAX_BASE")) return if (t.amount > 0) TAX_REFUND else "fees"
            if (ty.endsWith("_FEE")) return "fees"
            if (ty.contains("ATM")) return "cash"
        }
        val text = Text.fold(listOf(t.counterparty, t.purpose, t.bookingText, t.bankCategory).joinToString("  "))
        for ((id, kws) in compiled) {
            if ((id == INCOME || id == REIMBURSEMENT || id == TAX_REFUND) && t.amount <= 0) continue
            if (kws.any { hit(text, it) }) return id
        }
        return if (t.amount > 0) INCOME else OTHER
    }
}

/** Effective category: user's per-transaction choice, then the user's rule for the counterparty, then keywords. */
class Categorizer(private val rules: Map<String, String>, private val ownIbans: Set<String>, val patterns: List<PatternRule> = emptyList()) {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun of(t: Tx): String = t.categoryOverride ?: cache.getOrPut(t.id) {
        patterns.firstOrNull { it.matches(t) }?.category ?: rules[Keys.group(t)] ?: Categories.auto(t, ownIbans)
    }

    /** the text rule that sets the category of [t], if any (and no per-booking choice) */
    fun pattern(t: Tx): PatternRule? = if (t.categoryOverride != null) null else patterns.firstOrNull { it.matches(t) }
}

/** Counterparty names and grouping keys (PayPal & co.: the shop from the purpose text). */
object Keys {
    private val providers = listOf("paypal", "klarna", "sumup", "stripe", "adyen", "mollie", "unzer", "computop", "payone", "concardis", "nexi", "sofort")
    private val noise = setOf("gmbh", "ag", "se", "kg", "co", "ltd", "limited", "inc", "bv", "sarl", "sa", "ug", "mbh", "ek", "eg", "eu",
        "de", "com", "www", "sagt", "danke", "und", "fil", "filiale", "zw", "the", "to", "von", "an", "bei", "sepa", "lastschrift")
    private val purchase = Regex("(?i)(?:ihr einkauf bei|einkauf bei|purchase at|zahlung an)\\s+([^,/]+)")
    private val ppRef = Regex("(?i)PP\\.\\d+\\.PP\\s*\\.?\\s*([^,/]+)")
    private val split = Regex("[^a-z0-9&+]+")
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun display(t: Tx): String {
        val cp = t.counterparty.trim()
        if (cp.isEmpty() || Text.fold(cp).let { f -> providers.any { f.contains(it) } }) {
            (purchase.find(t.purpose) ?: ppRef.find(t.purpose))?.groupValues?.get(1)?.trim()?.take(40)
                ?.takeIf { it.length >= 2 }?.let { return it }
        }
        if (cp.isNotEmpty()) return cp
        return t.bookingText.ifBlank { t.purpose.take(40) }.ifBlank { "?" }
    }

    /** normalised counterparty: first two significant words ("REWE Markt GmbH Fil. 123" → "rewe markt") */
    fun group(t: Tx): String = cache.getOrPut(t.id) {
        val d = display(t)
        val words = Text.fold(d).split(split).filter { it.length >= 2 && it !in noise && it.none { c -> c.isDigit() } }
        words.take(2).joinToString(" ").ifEmpty { Text.squash(d, 20) }
    }
}
