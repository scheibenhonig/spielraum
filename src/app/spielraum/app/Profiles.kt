package app.spielraum.app

import android.content.Context
import app.spielraum.core.Demo
import app.spielraum.core.Importers
import app.spielraum.core.Manual
import app.spielraum.core.Pot
import app.spielraum.core.Pots
import app.spielraum.core.RecStatus
import java.time.LocalDate

/**
 * Profiles: separate databases, e.g. your own data and a demo with the test data. The first
 * profile keeps the original database file, so existing data needs no migration.
 */
object Profiles {
    data class Profile(val id: String, val name: String, val demo: Boolean, val demoDate: String = "") {
        val dbName: String get() = if (id == MAIN) "spielraum.db" else "profile-$id.db"
        /** for the log: the kind, never the content */
        val logLine: String get() = if (demo) "demo profile (demo v${Demo.VERSION}, data for $demoDate)" else "own profile"
    }

    const val MAIN = "main"
    private const val PREFS = "profiles"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(ctx: Context): List<Profile> {
        val stored = (prefs(ctx).getString("list", "") ?: "").lines().filter { it.isNotBlank() }.mapNotNull { l ->
            val p = l.split('\t')
            if (p.size < 3) null else Profile(p[0], p[1], p[2] == "1", p.getOrElse(3) { "" })
        }
        return if (stored.any { it.id == MAIN }) stored else listOf(Profile(MAIN, "My data", false)) + stored
    }

    private fun save(ctx: Context, list: List<Profile>) {
        prefs(ctx).edit().putString("list", list.joinToString("\n") { "${it.id}\t${it.name.replace('\t', ' ')}\t${if (it.demo) 1 else 0}\t${it.demoDate}" }).apply()
    }

    fun active(ctx: Context): Profile {
        val id = prefs(ctx).getString("active", MAIN)
        return list(ctx).firstOrNull { it.id == id } ?: list(ctx).first()
    }

    fun setActive(ctx: Context, id: String) { prefs(ctx).edit().putString("active", id).apply() }

    fun add(ctx: Context, name: String, demo: Boolean, demoDate: String = ""): Profile {
        val p = Profile("p" + System.currentTimeMillis().toString(36), name, demo, demoDate)
        save(ctx, list(ctx) + p)
        return p
    }

    fun update(ctx: Context, p: Profile) { save(ctx, list(ctx).map { if (it.id == p.id) p else it }) }

    /** removes a profile and its database (not the main one) */
    fun remove(ctx: Context, id: String) {
        if (id == MAIN) return
        val p = list(ctx).firstOrNull { it.id == id } ?: return
        ctx.deleteDatabase(p.dbName)
        save(ctx, list(ctx).filter { it.id != id })
    }

    /** fills [store] (empty) with the demo data for [today] */
    fun seedDemo(store: Store, today: LocalDate) {
        store.wipe()
        for ((name, bytes) in Demo.files(today)) store.addImport(Importers.read(bytes, name))
        val setup = Demo.setup(today, store.load().txs)
        for ((c, v) in setup.budgets) store.setBudget(c, v)
        // the names of plans and the cash booking in the app's language (ids and amounts stay the same)
        for (p in setup.plans) store.savePlan(p.copy(name = De.demoName(p.name)))
        if (setup.manual.isNotEmpty()) store.saveAccount(Manual.cashAccount())
        for (t in setup.manual) store.addManualTx(t.copy(counterparty = De.demoName(t.counterparty)))
        // a realistic overrun to try "make it up later": a winter coat in a 90 € shopping budget
        store.saveAccount(Manual.cashAccount())
        store.addManualTx(Manual.booking(Manual.CASH, today.minusDays(4), -17900, De.demoName("Winter coat"), "", "shopping").copy(id = Manual.PREFIX + "demo-coat"))
        // pots: a holiday with a date (part saved already) and an emergency fund without a date
        for ((id, name, p) in listOf(
            Triple("c_demo_holiday", De.demoName("Holiday"), { i: String, n: String -> Pot(i, n, i, 180000, today.plusMonths(7), null, today, null, 60000) }),
            Triple("c_demo_emergency", De.demoName("Emergency fund"), { i: String, n: String -> Pot(i, n, i, 300000, null, 10000, today, null, 120000) }))) {
            store.setSetting("cat:$id", "💰|$name"); store.setSetting(Pots.key(id), Pots.value(p(id, name)))
        }
        store.setSetting("demo_confirm", "1")
    }

    /** after the first computation of a fresh demo: confirm its usual recurring payments */
    fun confirmDemo(store: Store, recs: List<app.spielraum.core.RecItem>): Boolean {
        if (store.settings()["demo_confirm"] != "1") return false
        for (r in recs) if (Demo.CONFIRM.any { r.name.startsWith(it) }) store.setRec(r.id, RecStatus.CONFIRMED, null)
        store.setSetting("demo_confirm", null)
        return true
    }
}
