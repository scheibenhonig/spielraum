package app.spielraum.app

import android.content.Context
import app.spielraum.core.Categories
import java.util.Locale

/**
 * Translations: the English text in the code is the key; German comes from De.kt (same texts as the web app).
 * L("{0} bookings", n) fills values; in German texts {1:a|b} picks a for an empty value 1, else b (plural endings).
 * The language follows the phone unless one is chosen (⋮ → Language / Sprache).
 */
object I18n {
    @Volatile var de = false
        private set
    /** for month names */
    val locale: Locale get() = if (de) Locale.GERMAN else Locale.ENGLISH
    @Volatile private var map: Map<String, String> = emptyMap()
    private var rules: List<Pair<Regex, String>> = emptyList()
    private const val PREFS = "settings"
    const val AUTO = "auto"

    fun pref(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lang", AUTO) ?: AUTO
    fun setPref(ctx: Context, v: String) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lang", v).apply(); init(ctx) }
    fun phoneIsGerman(): Boolean = Locale.getDefault().language == "de"

    fun init(ctx: Context) {
        val p = pref(ctx)
        de = if (p == AUTO) phoneIsGerman() else p == "de"
        if (de && map.isEmpty()) { map = De.texts(); rules = De.rules() }
        Categories.tr = { tr(it) }
    }

    /** a text made by the core (labels, reasons, messages with values) */
    fun tr(s: String): String {
        if (!de) return s
        map[s]?.let { return it }
        for ((re, rep) in rules) if (re.containsMatchIn(s)) return re.replace(s, rep)
        return s
    }

    fun text(key: String): String = if (de) map[key] ?: tr(key) else key

    private val ph = Regex("""\{(\d+)(?::([^}|]*)(?:\|([^}]*))?)?\}""")
    fun fill(s: String, args: Array<out Any?>): String = ph.replace(s) { m ->
        val i = m.groupValues[1].toInt()
        if (i >= args.size) return@replace m.value
        val v = args[i]
        if (m.groups[2] == null) return@replace v?.toString() ?: "null"
        val set = v != null && v != "" && v != false
        val a = m.groupValues[2]; val b = m.groups[3]?.value
        if (b == null) (if (set) a else "") else (if (set) b else a)
    }
}

/** the text [key] in the current language, with its values */
fun L(key: String, vararg args: Any?): String = I18n.fill(I18n.text(key), args)
