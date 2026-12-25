package app.spielraum.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.spielraum.app.Ui.ACCENT
import app.spielraum.app.Ui.BG
import app.spielraum.app.Ui.CARD
import app.spielraum.app.Ui.GREEN
import app.spielraum.app.Ui.RED
import app.spielraum.app.Ui.SUB
import app.spielraum.app.Ui.TEXT
import app.spielraum.app.Ui.amountColor
import app.spielraum.app.Ui.button
import app.spielraum.app.Ui.card
import app.spielraum.app.Ui.chip
import app.spielraum.app.Ui.clickable
import app.spielraum.app.Ui.date
import app.spielraum.app.Ui.day
import app.spielraum.app.Ui.divider
import app.spielraum.app.Ui.dp
import app.spielraum.app.Ui.hbox
import app.spielraum.app.Ui.lp
import app.spielraum.app.Ui.money
import app.spielraum.app.Ui.progress
import app.spielraum.app.Ui.row
import app.spielraum.app.Ui.section
import app.spielraum.app.Ui.text
import app.spielraum.app.Ui.vbox
import app.spielraum.core.Account
import app.spielraum.core.Asset
import app.spielraum.core.AssetKind
import app.spielraum.core.Wealth
import app.spielraum.core.Reminders
import app.spielraum.core.TradeRepublic
import app.spielraum.core.Sync
import app.spielraum.core.SyncConfig
import app.spielraum.core.SyncError
import app.spielraum.core.SyncLocal
import app.spielraum.core.SyncOutcome
import app.spielraum.core.Categories
import app.spielraum.core.Categorizer
import app.spielraum.core.Cycle
import app.spielraum.core.CycleMode
import app.spielraum.core.Cycles
import app.spielraum.core.Due
import app.spielraum.core.DueState
import app.spielraum.core.Manual
import app.spielraum.core.Period
import app.spielraum.core.Forecast
import app.spielraum.core.Forecaster
import app.spielraum.core.ImportError
import app.spielraum.core.Importers
import app.spielraum.core.Keys
import app.spielraum.core.History
import app.spielraum.core.Review
import app.spielraum.core.Bucket
import app.spielraum.core.CycleLiquidity
import app.spielraum.core.PatternRule
import app.spielraum.core.Patterns
import app.spielraum.core.PlanState
import app.spielraum.core.Carry
import app.spielraum.core.CarryMode
import app.spielraum.core.PlanStatus
import app.spielraum.core.Planned
import app.spielraum.core.Plans
import app.spielraum.core.Links
import app.spielraum.core.Lock
import app.spielraum.core.Search
import app.spielraum.core.BudgetLine
import app.spielraum.core.Budgets
import app.spielraum.core.Projection
import app.spielraum.core.RecItem
import app.spielraum.core.RecStatus
import app.spielraum.core.Reserve
import app.spielraum.core.Reserves
import app.spielraum.core.Deficit
import app.spielraum.core.DeficitPlan
import app.spielraum.core.CycleNet
import app.spielraum.core.Recurring
import app.spielraum.core.Pot
import app.spielraum.core.PotAdd
import app.spielraum.core.PotOut
import app.spielraum.core.PotRow
import app.spielraum.core.Pots
import app.spielraum.core.DataFormat
import app.spielraum.core.SecureZip
import app.spielraum.core.Sources
import app.spielraum.core.Text
import app.spielraum.core.Treat
import app.spielraum.core.Treatment
import app.spielraum.core.Tx
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Setting keys (table "setting"). */
object Keys2 {
    const val CYCLE_MODE = "cycle_mode"
    const val CYCLE_DAY = "cycle_day"
    const val MAIN_INCOME = "main_income"
    const val REC_GROUP = "rec_group"
    const val BACKUP_PW = "backup_pw"
    const val LAST_AUTO_BACKUP = "last_auto_backup"
}

/** an account's name for display: the cash account keeps its stored English name "Cash" unless renamed */
fun accountLabel(a: Account): String = if (a.id == Manual.CASH && a.name == "Cash") L("Cash") else a.name

/** a profile's name for display: the main profile is stored as "My data" unless renamed */
fun profileName(p: Profiles.Profile): String = if (p.id == Profiles.MAIN && p.name == "My data") L("My data") else p.name

/** Everything computed from the database for one screen state. */
class State(val data: Data, val settings: Map<String, String>, val cat: Categorizer, val recs: List<RecItem>, val fc: Forecast,
            /** average spending per month and category, recurring payments included (last 3 complete months) */
            val avg: Map<String, Long>,
            /** how bookings enter the Spielraum */
            val treat: Treatment,
            /** accounts with manual bookings after their imported balance */
            val accounts: List<Account>,
            /** budgets of the previous cycle with a result to decide on (carry-over off for them) */
            val carryPending: List<app.spielraum.core.CarryResult> = emptyList(),
            /** money put aside, plans to pay a deficit back, starts of the previous cycles (newest first) */
            val reserves: List<Reserve> = emptyList(), val deficitPlans: List<DeficitPlan> = emptyList(), val prevStarts: List<LocalDate> = emptyList(),
            /** pots and their cycles, oldest first (the last one is the running cycle) */
            val pots: List<Pot> = emptyList(), val potRows: Map<String, List<PotRow>> = emptyMap()) {
    val txs: List<Tx> = data.txs.sortedWith(compareByDescending<Tx> { it.date }.thenByDescending { it.sortKey })
    val accountName: Map<String, String> = mapOf(Manual.CASH to L("Cash")) + data.accounts.associate { it.id to accountLabel(it) }
    /** booking id → the plan it fulfils, or the refund it is money back for, or the refund expected for it (outlay) */
    val planOf: Map<String, PlanState> by lazy {
        val m = HashMap<String, PlanState>()
        for (ps in fc.plans) { for (t in ps.txs) m[t.id] = ps; if (ps.plan.isRefund) m[ps.plan.origin] = ps }
        m
    }
    val cycle: Cycle get() = fc.cycle
    val mode: CycleMode get() = modeOf(settings)
    val mainIncomeId: String? get() = cycle.salary?.id

    companion object {
        fun modeOf(settings: Map<String, String>): CycleMode =
            try { CycleMode.valueOf(settings[Keys2.CYCLE_MODE] ?: "SALARY") } catch (_: Exception) { CycleMode.SALARY }

        /** [round]: a change needs another pass; the state must settle (see pwa/test/settle.test.ts) */
        fun compute(store: Store, round: Int = 0): State {
            if (round >= 12) throw IllegalStateException("state did not settle")
            val data0 = store.load()
            val settings = store.settings()
            val today = LocalDate.now()
            Categories.custom = settings.filter { it.key.startsWith("cat:") }.map { (k, v) ->
                app.spielraum.core.Category(k.removePrefix("cat:"), v.substringAfter('|'), v.substringBefore('|'), emptyList())
            }.sortedBy { it.name.lowercase() }
            val own = data0.accounts.map { it.iban }.filter { it.isNotBlank() }.toSet()
            val cat = Categorizer(data0.rules, own, settings.filter { it.key.startsWith("prule:") }.mapNotNull { (k, v) ->
                val parts = v.split('\t', limit = 3)
                if (parts.size < 3) null else PatternRule(k.removePrefix("prule:"), parts[2], parts[0], parts[1].toIntOrNull() ?: 0)
            }.sortedBy { it.id })
            // pots (core/Pots.kt): bookings in a pot's category are paid from the pot, not from the Spielraum
            val pots = Pots.parse(settings)
            val asOf = Sources.asOfByAccount(Sources.all(data0.accounts, data0.txs))
            Recurring.links = settings.filter { it.key.startsWith("rlink:") }.mapKeys { it.key.removePrefix("rlink:") }
            Recurring.profiles = emptyMap()
            val split = settings.filter { it.key.startsWith("split:") }.map { it.key.removePrefix("split:") }.toSet()
            val treat = Treatment(
                settings.filter { it.key.startsWith("treat:") }.mapNotNull { (k, v) -> runCatching { k.removePrefix("treat:") to Treat.valueOf(v) }.getOrNull() }.toMap(),
                settings.filter { it.key.startsWith("cattreat:") }.mapNotNull { (k, v) -> runCatching { k.removePrefix("cattreat:") to Treat.valueOf(v) }.getOrNull() }.toMap() +
                    pots.associate { it.cat to Treat.IGNORE },
                cat::of)
            if (settings["migrated_reimbursable"] == null) {
                // 1.1: "reimbursable" became money expected back for a booking
                val plans = Plans.fromReimbursable(data0.txs, { treat.of(it) == Treat.REIMBURSABLE }, { Keys.display(it) }, cat::of)
                for (pl in plans) if (data0.plans.none { it.id == pl.id }) store.savePlan(pl)
                for (t in data0.txs) if (t.flag == Treat.REIMBURSABLE) store.setTxFlag(t.id, null)
                for ((k, v) in settings) if (v == Treat.REIMBURSABLE.name) {
                    if (k.startsWith("treat:") && k.endsWith("|1")) store.setSetting(k, Treat.IGNORE.name) else store.setSetting(k, null)
                }
                store.setSetting("migrated_reimbursable", "1")
                if (plans.isNotEmpty()) AppLog.i("migrated ${plans.size} reimbursable bookings to refunds")
                return compute(store, round + 1)
            }
            // a booking added by hand with a date in the future is an expected one (1.4 counted it at once)
            val future = data0.txs.filter { Manual.isManual(it) && it.date.isAfter(today) }
            if (future.isNotEmpty()) {
                for (t in future) { store.savePlan(Manual.toPlan(t, today, t.categoryOverride ?: cat.of(t))); store.deleteTx(t.id) }
                AppLog.i("${future.size} future manual bookings became expected entries")
                return compute(store, round + 1)
            }
            val detected = Recurring.detect(data0.txs.filter { treat.of(it) == Treat.COUNT }, cat::of, dataEnd = { a -> asOf[a] ?: today }, split = split)
            // which bookings really belong to each item: usual amount, one per period, a shared word
            val merged = Recurring.applyProfiles(Recurring.merge(data0.recs, detected, data0.txs), data0.txs)
            store.saveRecs(merged)
            if (Profiles.confirmDemo(store, merged)) return compute(store, round + 1)
            // a category chosen on a recurring payment applies to all its bookings
            val (catTxs, recs0) = Recurring.withCategories(data0.txs, merged,
                settings.filter { it.key.startsWith("reccat:") }.mapKeys { it.key.removePrefix("reccat:") })
            // a name of the user's own for a recurring payment (the detected one stays in the database)
            val recs = recs0.map { r -> settings["recname:" + r.id]?.takeIf { it.isNotEmpty() }?.let { r.copy(name = it, nameAuto = r.name) } ?: r }
            val data1 = if (catTxs === data0.txs) data0 else data0.copy(txs = catTxs)
            // plans put aside on arrival: a setting carries the flag (the table has no column)
            val data = if (data1.plans.any { settings["plan_aside:" + it.id] == "1" }) data1.copy(plans = data1.plans.map { if (settings["plan_aside:" + it.id] == "1") it.copy(setAside = true) else it }) else data1
            val cycle = Cycles.current(today, modeOf(settings), settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1, recs, data.txs, settings[Keys2.MAIN_INCOME])
            val accounts = Manual.effectiveAccounts(data.accounts, data.txs, today)
            val skipped = settings.filter { it.key.startsWith("skip:") }.mapKeys { it.key.removePrefix("skip:") }
                .mapValues { (_, v) -> v.split(',').mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet() }
            val day = settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1
            val prevCycles = History.cycles(cycle, data.txs, day, 4).reversed()  // newest first
            // 1.11: "save up" plans, pot budgets, carry-overs, deficit plans and money set aside become pots
            // (the same migrations as the web app; the flags travel with a backup or sync)
            run {
                val prevStart = prevCycles.firstOrNull()?.start ?: cycle.start
                var changed = false
                val used = HashSet<String>()
                fun newId(name: String): String { var id = Categories.newId(name); var k = 2; while (!used.add(id) || settings.containsKey(Pots.key(id))) id = Categories.newId(name) + "_" + k++; return id }
                fun plain(c: String) = Categories.byId[c]?.let { Categories.tr(it.name) } ?: c
                fun newPot(p: Pot, catName: String?) {
                    if (catName != null) store.setSetting("cat:" + p.cat, "💰|" + catName)
                    store.setSetting(Pots.key(p.id), Pots.value(p)); changed = true
                }
                if (settings["migrated_pots2"] == null) {
                    for (k in settings.keys) if (k.startsWith("potgoal:")) store.setSetting(k, null)
                    for (p in data0.plans.filter { it.saveUp && it.amount < 0 && !it.done && it.closed == null && it.origin.isEmpty() }) {
                        val id = newId(p.name)
                        newPot(Pot(id, p.name, id, abs(p.amount), p.date, null, p.start, null, p.savedBy(cycle.start.minusDays(1))), p.name)
                        for (t in p.matched) store.setTxCategory(t, id)
                        store.deletePlan(p.id)
                    }
                    val before = Carry.applied(Carry.parse(settings), prevCycles.map { it.start })
                    for ((c, limit) in data0.budgets) {
                        if (Carry.mode(settings, c) != CarryMode.BOTH) continue
                        newPot(Pot("b_$c", plain(c), c, null, null, limit, cycle.start, null, before[c] ?: 0), null)
                        store.setBudget(c, null); store.setSetting(Carry.PER_CATEGORY + c, null)
                    }
                    store.setSetting("migrated_pots2", "1")
                }
                if (settings["migrated_pots3"] == null) {
                    val into = Carry.applied(Carry.parse(settings), prevCycles.map { it.start })
                    for ((c, v) in into) {
                        // a budget that became a pot (migrated_pots2) already holds what was carried into it
                        if (v == 0L || c !in data0.budgets || Carry.mode(settings, c) == CarryMode.BOTH || settings.containsKey(Pots.key("b_$c"))) continue
                        if (v > 0) {
                            // a carried leftover stays put aside: a full pot
                            val name = "Rest " + plain(c); val id = newId(name)
                            newPot(Pot(id, name, id, v, null, null, cycle.start, null, v), name)
                            continue
                        }
                        val name = "Ausgleich " + plain(c); val id = newId(name)
                        newPot(Pot(id, name, id, -v, cycle.end, null, prevStart, null, 0, mapOf(prevStart to 0L), advance = -v, from = c, cap = -v), name)
                    }
                    for (k in settings.keys) if (k.startsWith(Carry.PREFIX) || k.startsWith(Carry.PER_CATEGORY) || k == Carry.MODE || k == Carry.SPREAD) store.setSetting(k, null)
                    store.setSetting("migrated_pots3", "1")
                }
                if (settings["migrated_pots4"] == null) {
                    // paying a deficit back is a pot too: it owes the deficit (no relief now) and its deposits pay it back
                    val starts = listOf(cycle.start) + prevCycles.map { it.start }
                    for (d in Deficit.parse(settings)) {
                        val left = d.amount - Deficit.repaidSoFar(d, starts.drop(1))
                        val k = starts.indexOfFirst { abs(ChronoUnit.DAYS.between(it, d.from)) <= 7 }
                        val cyclesLeft = maxOf(1, d.cycles - (if (k < 0) 0 else k))
                        if (left > 0) {
                            val id = newId("Defizit")
                            newPot(Pot(id, d.name, id, left, cycle.end.plusMonths((cyclesLeft - 1).toLong()), null, cycle.start, null, 0, advance = left, from = "", cap = left), d.name)
                        }
                        store.setSetting(Deficit.PREFIX + d.id, null)
                    }
                    store.setSetting("migrated_pots4", "1")
                }
                // the stored data is in this version's format now (a newer app may raise it; see core/DataFormat.kt)
                if (DataFormat.of(settings) < DataFormat.VERSION) { store.setSetting(DataFormat.KEY, DataFormat.VERSION.toString()); changed = true }
                for (r in Reserves.parse(settings)) {
                    val name = r.name.ifEmpty { "Zurückgelegt" }; val id = newId(r.name.ifEmpty { "Topf" })
                    newPot(Pot(id, name, id, r.amount, null, null, r.date, null, 0, adds = listOf(PotAdd(r.date, r.amount, r.tx)),
                        outs = r.releases.map { PotOut(it.first, it.second) }), name)
                    store.setSetting(Reserves.key(r.id), null)
                }
                if (changed) return compute(store, round + 1)
            }
            // pots, cycle by cycle since the oldest one; finished cycles keep their deposit
            val allCycles = History.cycles(cycle, data0.txs, day, 36) + cycle
            val counted = accounts.filter { it.include }.map { it.id }.toSet()
            val potRows = HashMap<String, List<PotRow>>()
            // all pots in one pass (one pass per pot did not settle with many older pots, e.g. after a restore)
            var potsChanged = false
            for (p in pots) {
                val rows = Pots.timeline(p, allCycles.map { it.start to it.end }) { s0, e0 ->
                    -data0.txs.filter { it.account in counted && !it.date.isBefore(s0) && !it.date.isAfter(e0) && cat.of(it) == p.cat }.sumOf { it.amount }
                }
                if (p.closed == null && Pots.balancingDone(p, rows)) {
                    val rest = rows.lastOrNull()?.balance ?: 0
                    store.setSetting(Pots.key(p.id), Pots.value(p.copy(closed = today, outs = if (rest > 0) p.outs + PotOut(today, rest) else p.outs)))
                    potsChanged = true; continue
                }
                val keep = rows.filter { it.start != cycle.start && !it.fixed }
                if (keep.isNotEmpty()) {
                    store.setSetting(Pots.key(p.id), Pots.value(p.copy(dep = p.dep + keep.associate { it.start to it.deposit })))
                    potsChanged = true; continue
                }
                potRows[p.id] = rows
            }
            if (potsChanged) return compute(store, round + 1)
            val potFx = Pots.effect(pots, potRows, cycle.start, cycle.end)
            val reserves = Reserves.parse(settings)
            val deficitPlans = Deficit.parse(settings)
            val startsAll = History.cycles(cycle, data.txs, day, 12).reversed().map { it.start }
            val repay = Deficit.repaymentNow(deficitPlans, listOf(cycle.start) + startsAll)
            val release = Reserves.releasedIn(reserves, cycle.start, cycle.end)
            val aside = HashMap(Reserves.asideByTx(reserves)).also { m -> for ((k, v) in potFx.aside) m[k] = (m[k] ?: 0) + v }
            val fc = Forecaster.compute(today, cycle, accounts, data.txs, recs, data.budgets, cat::of, treat::of, data.plans, skipped, emptyMap(),
                aside, release + potFx.release, repay, potFx.deposits, potFx.overflow)
            // a balancing pot follows the overrun of its budget in its cycle when a booking is corrected (sums of a
            // cycle are never final), but only down: never above what the user confirmed. Several pots of one budget
            // and cycle share the overrun in the order they were made. Same numbers as the budget page.
            for (ps in pots.filter { !it.from.isNullOrEmpty() && it.closed == null }.groupBy { it.from + "|" + it.created }.values) {
                val p0 = ps[0]
                val c = allCycles.firstOrNull { !it.start.isAfter(p0.created) && !p0.created.isAfter(it.end) } ?: continue
                val limit = data.budgets[p0.from!!] ?: 0
                val spentC = if (c.start == cycle.start) fc.spendByCategory[p0.from] ?: 0
                    else History.split(c, p0.from, data.txs, recs, counted, cat::of, treat::of) { fc.countedPart[it.id] ?: it.amount }.total
                var left = maxOf(0, spentC - limit)
                for (p in ps) {
                    val take = minOf(p.cap ?: p.advance ?: 0, left); left -= take
                    if (take != (p.advance ?: 0)) { store.setSetting(Pots.key(p.id), Pots.value(p.copy(advance = take, goal = take))); return compute(store, round + 1) }
                }
            }
            // expected income put aside on arrival: when its booking is there, the reserve is made (once; it becomes a pot)
            var made = false
            for (ps in fc.plans) {
                if (!ps.plan.setAside || ps.plan.amount <= 0) continue
                for (t in ps.txs) {
                    if (t.amount <= 0 || reserves.any { it.tx == t.id } || pots.any { p -> p.adds.any { it.tx == t.id } }) continue
                    val r = Reserve("a" + Math.abs((ps.plan.id + t.id).hashCode()).toString(36), ps.plan.name, t.amount, t.date, t.id, ps.plan.id)
                    store.setSetting(Reserves.key(r.id), Reserves.value(r)); made = true
                }
            }
            if (made) return compute(store, round + 1)
            val avg = Budgets.average(today, data.txs, recs, fc.accounts.map { it.id }.toSet(), cat::of, treat = treat::of, amountOf = { fc.countedPart[it.id] ?: it.amount })
            return State(data, settings, cat, recs, fc, avg, treat, accounts, emptyList(), reserves, deficitPlans, startsAll, pots, potRows)
        }
    }
}

class MainActivity : Activity() {
    @Volatile private lateinit var store: Store
    /** links that arrived before the data was loaded */
    private var pendingLinks: String? = null
    /** query of the search field on the current page */
    private var pageQuery = ""
    /** Transactions: planned & expected instead of bookings: 0 off, 1 open, 2 matched / done, 3 all */
    private var txPlans = 0
    private lateinit var titleView: TextView
    private var st: State? = null
    private var tab = 0
    private lateinit var content: FrameLayout
    private val tabViews = ArrayList<TextView>()
    private var showRejected = false
    private var showEnded = false
    /** recurring payment page: bookings selected to take out / move (null = not selecting) */
    private var recSel: MutableSet<String>? = null
    /** Recurring tab filter "Due this cycle": 0 off, -1 payments, 1 income, 2 both */
    private var recDue = 0
    private lateinit var addBtn: TextView
    /** 0 newest first, 1 oldest first, 2 amount low → high, 3 amount high → low, 4 name A–Z, 5 name Z–A */
    private var txSort = 0
    private var txQuery = ""
    private var txCat: String? = null
    /** date filter of the transactions tab (inclusive) and its label */
    private var txRange: Pair<LocalDate, LocalDate>? = null
    private var txRangeLabel = ""
    /** 0 = all, 1 = incoming, -1 = outgoing */
    private var txDir = 0
    /** 0 = all, 1 = counted in the Spielraum, 2 = not counted, 3 = money back (expected or received) */
    private var txTreat = 0
    /** one line of the overview: exactly the bookings behind that number (this cycle) */
    private var txBucket: Bucket? = null
    private val scrollPos = IntArray(5)
    private lateinit var nav: LinearLayout
    private lateinit var topBar: LinearLayout

    /** full-screen pages above the tabs (back closes them) */
    private sealed class Page {
        data class Booking(val id: String) : Page()
        data class Rec(val id: String) : Page()
        object Liquidity : Page()
        object Review : Page()
        data class Plan(val id: String) : Page()
        data class Budget(val cat: String) : Page()
        data class BudgetAdd(val cat: String) : Page()
        data class RecAdd(val id: String) : Page()
        object Wealth : Page()
        object PickBooking : Page()
        data class LinkRec(val txId: String) : Page()
        data class PlanMatch(val id: String) : Page()
        object CarryReview : Page()
        data class Pot(val id: String) : Page()
        data class PotAdd(val id: String) : Page()
        object Reserve : Page()
        object DeficitPage : Page()
        object Viz : Page()
        object Help : Page()
        data class HelpTopic(val id: String) : Page()
    }
    private val pages = ArrayList<Page>()
    private fun open(p: Page) { pages.add(p); pageQuery = ""; recSel = null; render() }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        AppLog.init(this)
        Ui.init(this)
        I18n.init(this)
        store = Store(this, Profiles.active(this).dbName)
        tab = saved?.getInt("tab") ?: 0
        window.statusBarColor = BG
        window.navigationBarColor = CARD
        @Suppress("DEPRECATION")
        if (!Ui.night) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        root = shell()
        setContentView(root)
        reload()
        @Suppress("DEPRECATION")
        if (saved == null) whenUnlocked(INTENT, intent)
        else saved.getParcelableArrayList<Intent>("waiting")?.forEachIndexed { i, w -> whenUnlocked(saved.getIntArray("waitingFor")!![i], w) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        whenUnlocked(INTENT, intent)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", tab)
        // still waiting for the PIN: must survive a new activity (e.g. a change to dark mode)
        out.putParcelableArrayList("waiting", ArrayList(afterUnlock.map { it.second }))
        out.putIntArray("waitingFor", afterUnlock.map { it.first }.toIntArray())
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (pages.isNotEmpty()) { pages.removeAt(pages.size - 1); render() }
        else if (tab != 0) { tab = 0; render() } else @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onStart() {
        super.onStart()
        AppLock.toForeground()
        updateLock()
    }

    override fun onStop() {
        super.onStop()
        AppLock.toBackground()
    }

    override fun onDestroy() {
        if (isFinishing) AppLock.closed()
        closeLockScreen()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (lockScreen != null && lockAutoBio) { lockAutoBio = false; lockBio() }
        // a new day changes "today" in the forecast
        if (st != null && st!!.fc.today != LocalDate.now()) reload()
        if (st != null) syncNow()
        // while the app is in the foreground: look on the server every 2 minutes (another device's change)
        syncHandler.removeCallbacks(syncPoll); syncHandler.postDelayed(syncPoll, 120_000)
    }

    override fun onPause() {
        super.onPause()
        syncHandler.removeCallbacks(syncPoll)
        // a change waiting to be synced goes now, before the app is in the background
        if (syncPending) syncNow()
    }

    // ---------------------------------------------------------------- shell

    private fun shell(): View {
        val root = vbox().apply { setBackgroundColor(BG) }
        val bar = hbox().apply { setPadding(dp(16), dp(8), dp(4), dp(4)) }
        topBar = bar
        titleView = text(L("Spielraum"), 22f, TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        clickable(titleView) { if (Profiles.list(this).size > 1) profilesDialog() }
        bar.addView(titleView, lp(0, weight = 1f))
        addBtn = button("＋", filled = false) { addForTab() }.apply { setPadding(dp(14), dp(6), dp(14), dp(6)) }
        bar.addView(addBtn)
        val imp = text("⤓", 22f, ACCENT, true).apply { setPadding(dp(14), dp(2), dp(4), dp(2)) }
        clickable(imp) { pickFiles(REQ_IMPORT) }
        bar.addView(imp)
        val more = text("⋮", 24f, TEXT).apply { setPadding(dp(14), dp(4), dp(12), dp(4)) }
        clickable(more) { moreSheet() }
        bar.addView(more)
        root.addView(bar)
        content = FrameLayout(this)
        root.addView(content, lp(h = 0, weight = 1f))
        nav = hbox().apply { setBackgroundColor(CARD); setPadding(0, dp(4), 0, dp(4)) }
        listOf("◎" to L("Overview"), "↻" to L("Recurring"), "◔" to L("Budgets"), "≡" to L("Transactions"), "💰" to L("Pots")).forEachIndexed { i, (icon, label) ->
            val t = text("$icon\n$label", 12f, SUB).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(6)); maxLines = 2 }
            clickable(t) { pages.clear(); tab = i; render() }
            tabViews.add(t)
            nav.addView(t, lp(0, weight = 1f))
        }
        root.addView(nav)
        return root
    }

    /** the top bar's add button: what it adds depends on the tab */
    private fun addForTab() {
        val s = st ?: return
        when (tab) {
            0 -> planForm(null)
            1 -> addRecurringDialog(s)
            2 -> addBudget(s)
            4 -> potWizard(s, null)
            else -> manualBookingForm(s)
        }
    }

    // ---------------------------------------------------------------- ⋮ as a grouped sheet, help centre, ⓘ

    private fun deleteAllData() {
        AlertDialog.Builder(this).setTitle(L("Delete all data?"))
            .setMessage(L("All imported transactions, accounts, budgets, plans and decisions are deleted from this phone. Settings and the backup password stay."))
            .setPositiveButton(L("Delete")) { _, _ -> write { store.wipe(); AppLog.i("all data deleted") } }
            .setNegativeButton(L("Cancel"), null).show()
    }

    private class MoreItem(val icon: String, val label: String, val danger: Boolean = false, val run: () -> Unit)

    private fun moreSheet() {
        val groups: List<Pair<String, List<MoreItem>>> = listOf(
            L("Money") to listOf(
                MoreItem("📉", L("Result this year & deficit")) { open(Page.DeficitPage) },
                MoreItem("🏦", L("Accounts & balances")) { accountsDialog() }),
            L("Settings") to listOf(
                MoreItem("🌐", "Language / Sprache") { languageDialog() },
                MoreItem("🗓", L("Cycle (what a “month” is)")) { cycleDialog() },
                MoreItem("🔔", L("Reminders…")) { remindersDialog() },
                MoreItem("🔑", L("PIN lock…")) { lockDialog() },
                MoreItem("🏷", L("Categories & text rules")) { categoriesDialog() },
                MoreItem("👤", L("Profiles (e.g. demo data)…")) { profilesDialog() }),
            L("Data") to listOf(
                MoreItem("⤓", L("Import transactions")) { pickFiles(REQ_IMPORT) },
                MoreItem("💾", L("Back up data")) { backupDialog() },
                MoreItem("↺", L("Restore backup")) { pickFiles(REQ_RESTORE) },
                MoreItem("⇅", L("Sync between devices (WebDAV)…")) { syncDialog() },
                MoreItem("📄", L("Share log")) { AppLog.share(this) }),
            L("Help") to listOf(
                MoreItem("ⓘ", L("Help topics")) { open(Page.Help) },
                MoreItem("✨", L("What’s new")) { showNews(all = true) },
                MoreItem("🤖", L("Links for AI assistants")) { linksHelp() },
                MoreItem("📱", L("About")) { about() }),
            "" to listOf(MoreItem("🗑", L("Delete all data"), danger = true) { deleteAllData() }),
        )
        val box = vbox().apply { setPadding(dp(16), dp(4), dp(16), dp(8)) }
        lateinit var dlg: AlertDialog
        for ((g, items) in groups) {
            if (g.isNotEmpty()) box.addView(text(g.uppercase(), 12f, SUB, true).apply { letterSpacing = 0.06f; setPadding(dp(8), dp(10), dp(8), dp(4)) })
            else box.addView(View(this), lp(h = dp(10)))
            val c = vbox().apply { background = Ui.round(BG, dp(14).toFloat()) }
            items.forEachIndexed { i, it ->
                if (i > 0) c.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, lp(h = dp(1)))
                val r = hbox().apply { setPadding(dp(12), dp(11), dp(12), dp(11)) }
                r.addView(text(it.icon, 17f, TEXT).apply { gravity = Gravity.CENTER }, lp(dp(28)))
                r.addView(text(it.label, 15f, if (it.danger) RED else TEXT).apply { setPadding(dp(10), 0, 0, 0) }, lp(0, weight = 1f))
                clickable(r) { dlg.dismiss(); it.run() }
                c.addView(r)
            }
            box.addView(c)
        }
        val sv = ScrollView(this).apply { addView(box) }
        dlg = AlertDialog.Builder(this).setTitle(L("More")).setView(sv).setNegativeButton(L("Close"), null).create()
        dlg.window?.setGravity(Gravity.BOTTOM)
        dlg.show()
    }

    private fun helpTopics(): List<HelpTexts.Topic> = if (I18n.de) HelpTexts.DE else HelpTexts.EN
    private fun helpTopic(id: String) = helpTopics().first { it.id == id }
    private fun helpBody(t: HelpTexts.Topic) = when (t.body) { "EXPLAIN" -> EXPLAIN; "HELP" -> HELP; else -> t.body }

    private fun helpGo(id: String): Pair<String, () -> Unit>? = when (id) {
        "spielraum" -> L("Go to the overview") to { goTab(0) }
        "import" -> L("Import a file") to { pickFiles(REQ_IMPORT) }
        "recurring" -> L("Go to recurring payments") to { goTab(1) }
        "budgets" -> L("Go to budgets") to { goTab(2) }
        "plan" -> L("Plan a payment") to { planForm(null) }
        "reserve" -> L("Result this year & deficit") to { pages.clear(); open(Page.DeficitPage) }
        "transactions" -> L("Go to transactions") to { goTab(3) }
        "data" -> L("Back up data") to { backupDialog() }
        "links" -> L("Links for AI assistants") to { linksHelp() }
        else -> null
    }
    private fun goTab(i: Int) { pages.clear(); tab = i; render() }

    private fun iconBox(icon: String) = text(icon, 17f, ACCENT).apply {
        gravity = Gravity.CENTER; background = Ui.round(Ui.CHIP, dp(10).toFloat())
        layoutParams = lp(dp(36), dp(36))
    }

    private fun helpPage() {
        val col = page(L("Help"))
        col.addView(text(L("Short answers to the most common questions. The ⓘ next to a section opens the matching topic."), 14f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(8)) })
        val c = card().apply { setPadding(0, dp(2), 0, dp(2)) }
        helpTopics().forEachIndexed { i, t ->
            if (i > 0) c.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, lp(h = dp(1)))
            val r = hbox().apply { setPadding(dp(14), dp(12), dp(14), dp(12)) }
            r.addView(iconBox(t.icon))
            val l = vbox().apply { setPadding(dp(12), 0, dp(8), 0) }
            l.addView(text(t.title, 15f, TEXT, true)); l.addView(text(t.lead, 13f, SUB))
            r.addView(l, lp(0, weight = 1f))
            r.addView(text("›", 20f, SUB))
            clickable(r) { open(Page.HelpTopic(t.id)) }
            c.addView(r)
        }
        col.addView(c)
    }

    private fun helpTopicPage(id: String) {
        val t = helpTopic(id)
        val col = page(t.title)
        val lead = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Ui.round(Ui.CHIP, dp(16).toFloat()) }
        lead.addView(iconBox(t.icon)); lead.addView(text(t.lead, 15.5f, TEXT).apply { setPadding(dp(12), 0, 0, 0) }, lp(0, weight = 1f))
        col.addView(lead)
        val body = card()
        for (block in helpBody(t).split(Regex("\\n\\s*\\n"))) {
            for (line in block.split("\n")) {
                if (line.startsWith("• ")) body.addView(hbox().apply {
                    gravity = Gravity.TOP; setPadding(0, dp(3), 0, dp(3))
                    addView(text("•", 15f, TEXT).apply { setPadding(dp(4), 0, dp(10), 0) })
                    addView(text(line.removePrefix("• "), 15f, TEXT).apply { setLineSpacing(0f, 1.15f) }, lp(0, weight = 1f))
                }) else body.addView(text(line, 15f, TEXT).apply { setLineSpacing(0f, 1.15f); setPadding(0, dp(1), 0, dp(1)) })
            }
            body.addView(View(this), lp(h = dp(8)))
        }
        col.addView(body)
        helpGo(id)?.let { (label, run) -> col.addView(button(label) { run() }, lp().apply { setMargins(dp(12), dp(8), dp(12), 0) }) }
        @Suppress("DEPRECATION")
        col.addView(button(L("All help topics"), filled = false) { onBackPressed() }, lp().apply { setMargins(dp(12), dp(8), dp(12), 0) })
    }

    // ---------------------------------------------------------------- the Spielraum as blocks (same as the web app)

    private class VizSeg(val label: String, val amount: Long, val color: Int, val hollow: Boolean = false)

    private fun vizPage(s: State) {
        val fc = s.fc
        val night = Ui.night
        val v0 = if (night) 0xFF6B7380.toInt() else 0xFF9AA3AE.toInt()
        val v1 = if (night) 0xFF3987E5.toInt() else 0xFF2A78D6.toInt()
        val v2 = if (night) 0xFFD95926.toInt() else 0xFFEB6834.toInt()
        val v3 = if (night) 0xFF9085E9.toInt() else 0xFF6250D6.toInt()
        val v4 = if (night) 0xFFD55181.toInt() else 0xFFE87BA4.toInt()
        val v5 = if (night) 0xFF0CA30C.toInt() else 0xFF008300.toInt()
        val v6 = if (night) 0xFFC98500.toInt() else 0xFFEDA100.toInt()
        fun pos(v: Long) = maxOf(0L, v)
        val income = pos(fc.moneyIn) + pos(fc.openIn)
        val parts = listOf(
            VizSeg(L("Fixed costs paid"), pos(-fc.fixedPaid), v1),
            VizSeg(L("Fixed costs still due"), pos(-fc.openOut), v1, true),
            VizSeg(L("Spending in budgets"), pos(-fc.budgetSpent), v4),
            VizSeg(L("Still free in budgets"), pos(fc.budgetReserve), v4, true),
            VizSeg(if (fc.budgets.isNotEmpty()) L("Other variable spending") else L("Variable spending so far"), pos(-(fc.variableSpent - fc.budgetSpent)), v2),
            VizSeg(L("Planned, paid"), pos(-fc.plannedPaid), v3),
            VizSeg(L("Planned & saving up"), pos(-fc.plannedOpen) + pos(fc.savings), v3, true),
            VizSeg(L("Deposits into pots"), pos(fc.potDeposits) + pos(fc.potOverflow), v6))
        val known = parts.sumOf { it.amount } + pos(fc.free)
        val segs = (parts + VizSeg(L("Other (transfers)"), pos(income - known), v0) + VizSeg(L("Spielraum"), pos(fc.free), v5) +
            (if (fc.free < 0) listOf(VizSeg(L("More than came in"), -fc.free, RED, true)) else emptyList())).filter { it.amount > 0 }
        val total = segs.sumOf { it.amount }
        val unit = listOf(10000L, 20000L, 50000L, 100000L).firstOrNull { total / it <= 80 } ?: 200000L
        // blocks per segment by the largest remainder
        val exact = segs.map { it.amount.toDouble() / unit }
        val n = exact.map { Math.floor(it).toInt() }.toMutableList()
        val target = Math.round(exact.sum()).toInt()
        for ((_, i) in exact.mapIndexed { i, e -> (e - Math.floor(e)) to i }.sortedByDescending { it.first }) { if (n.sum() >= target) break; n[i]++ }

        val col = page(L("Where your money goes"))
        val c = card()
        val head = hbox().apply { gravity = Gravity.BOTTOM }
        val left = vbox()
        left.addView(text(L("Spielraum"), 14f, SUB))
        left.addView(text(money(pos(fc.free)), 26f, TEXT, true))
        left.addView(text(L("of {0} income", money(income)), 13f, SUB))
        head.addView(left, lp(0, weight = 1f))
        head.addView(text(L("= {0}", "%,d €".format(java.util.Locale.GERMANY, unit / 100)), 13f, SUB))
        c.addView(head)
        val blocks = BlocksView(this)
        blocks.cells = segs.flatMapIndexed { k, seg -> List(n[k]) { Triple(seg.color, seg.hollow, k) } }
        blocks.contentDescription = L("Blocks for the income of this cycle, coloured by where the money goes. The list below has the amounts.")
        c.addView(blocks, lp().apply { setMargins(0, dp(10), 0, 0) })
        c.addView(text(L("Filled = already paid or received · outlined = still to come. Tap a colour to highlight it."), 12.5f, SUB).apply { setPadding(0, dp(10), 0, 0) })
        col.addView(c)
        col.addView(sectionHelp(L("Amounts"), "spielraum"))
        val legend = card()
        val rows = ArrayList<View>()
        fun pick(k: Int) {
            blocks.highlight = if (blocks.highlight == k) -1 else k
            rows.forEachIndexed { i, r -> r.alpha = if (blocks.highlight >= 0 && blocks.highlight != i) 0.4f else 1f }
        }
        segs.forEachIndexed { k, seg ->
            if (k > 0) legend.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, lp(h = dp(1)))
            val r = hbox().apply { setPadding(0, dp(9), 0, dp(9)) }
            r.addView(View(this).apply {
                background = if (seg.hollow) Ui.round(android.graphics.Color.TRANSPARENT, dp(4).toFloat(), dp(2), seg.color) else Ui.round(seg.color, dp(4).toFloat())
            }, lp(dp(16), dp(16)))
            r.addView(text(seg.label, 15f, TEXT).apply { setPadding(dp(12), 0, dp(8), 0) }, lp(0, weight = 1f))
            r.addView(text(L("{0} ×", n[k]), 13f, SUB).apply { setPadding(0, 0, dp(10), 0) })
            r.addView(text(money(seg.amount), 15f, TEXT, seg.label == L("Spielraum")))
            clickable(r) { pick(k) }
            rows.add(r); legend.addView(r)
        }
        blocks.onTapSegment = { pick(it) }
        col.addView(legend)
        col.addView(text(L("How the Spielraum is calculated") + " ›", 14f, ACCENT).apply {
            setPadding(dp(16), dp(8), dp(16), dp(8)); clickable(this) { open(Page.HelpTopic("spielraum")) }
        })
    }

    /** section title with an ⓘ that shows the topic's short answer ("More …" opens the topic) */
    private fun sectionHelp(title: String, id: String): LinearLayout = hbox().apply {
        val sec = section(title)
        addView(sec)
        val dot = text("ⓘ", 16f, ACCENT).apply { setPadding(dp(4), dp(14), dp(12), dp(2)) }
        clickable(dot) {
            val t = helpTopic(id)
            AlertDialog.Builder(this@MainActivity).setTitle(t.title).setMessage(t.lead)
                .setPositiveButton(L("More …")) { _, _ -> open(Page.HelpTopic(id)) }
                .setNegativeButton(L("Close"), null).show()
        }
        addView(dot)
    }

    /** language: the phone's, or chosen (kept in the app's settings); the screen is rebuilt */
    private fun languageDialog() {
        val cur = I18n.pref(this)
        val opts = listOf(I18n.AUTO, "de", "en")
        val labels = listOf(L("Automatic (phone: {0})", if (I18n.phoneIsGerman()) "Deutsch" else "English"), "Deutsch", "English")
            .mapIndexed { i, l -> (if (opts[i] == cur) "● " else "○ ") + l }
        AlertDialog.Builder(this).setTitle(L("Language")).setItems(labels.toTypedArray()) { _, i ->
            if (opts[i] != cur) { I18n.setPref(this, opts[i]); recreate() }
        }.show()
    }

    private fun about() {
        val v = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "?" }
        Ui.message(this, L("Spielraum {0}", v),
            L("Tracks your fixed costs and shows how much you can still spend in this cycle.\n\n") +
                L("All data stays on this phone (app storage, deleted when the app is uninstalled). The app uses the internet only for the sync with your own server, if you turn it on (⋮ → Sync). ") +
                L("Data comes only from bank exports you import (Volksbank CSV, Revolut CSV, Trade Republic CSV, CAMT XML).\n\n") +
                L("Backups: ⋮ → Back up data (password-protected ZIP in Download/Spielraum).\n\nFor problems: ⋮ → Share log, and send the file."))
    }

    // ---------------------------------------------------------------- profiles, links

    private fun profilesDialog() {
        val list = Profiles.list(this)
        val act = Profiles.active(this)
        val labels = list.map { (if (it.id == act.id) "● " else "○ ") + profileName(it) + (if (it.demo && !it.name.contains("demo", ignoreCase = true)) L("  (demo)") else "") } +
            listOf(L("＋ New empty profile…"), L("＋ Demo profile (test data)"))
        AlertDialog.Builder(this).setTitle(L("Profiles"))
            .setItems(labels.toTypedArray()) { _, i ->
                when {
                    i < list.size -> profileOptions(list[i], list[i].id == act.id)
                    i == list.size -> askText(L("New profile"), L("Name, e.g. Household"), "") { n -> switchProfile(Profiles.add(this, n, false)) }
                    else -> createDemo()
                }
            }
            .setNegativeButton(L("Help")) { _, _ ->
                Ui.message(this, L("Profiles"), L("Each profile has its own data (bookings, decisions, budgets, plans, backup password). ") +
                    L("The demo profile is filled with test data relative to the day it was made; “Reset demo data” makes it current again. ") +
                    L("Use it to try things out, or to describe a problem so it can be reproduced. Your own data is never touched."))
            }.show()
    }

    private fun profileOptions(p: Profiles.Profile, active: Boolean) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        if (!active) acts.add(L("Switch to {0}", profileName(p)) to { switchProfile(p) })
        acts.add(L("Rename…") to { askText(L("Rename"), L("Name"), profileName(p)) { n -> Profiles.update(this, p.copy(name = n)); render() } })
        if (p.demo) acts.add(L("Reset demo data to today") to { resetDemo(p) })
        if (p.id != Profiles.MAIN) acts.add(L("Delete…") to {
            AlertDialog.Builder(this).setTitle(L("Delete the profile {0}?", profileName(p)))
                .setMessage(L("All its data is deleted from this phone."))
                .setPositiveButton(L("Delete")) { _, _ ->
                    val main = Profiles.list(this).first { it.id == Profiles.MAIN }
                    if (active) switchProfile(main) { Profiles.remove(this, p.id) } else { Profiles.remove(this, p.id); render() }
                    AppLog.i("profile deleted")
                }.setNegativeButton(L("Cancel"), null).show()
            Unit
        })
        AlertDialog.Builder(this).setTitle(profileName(p)).setItems(acts.map { it.first }.toTypedArray()) { _, i -> acts[i].second() }.show()
    }

    private fun askText(title: String, hint: String, value: String, onOk: (String) -> Unit) {
        val e = EditText(this).apply { this.hint = hint; setText(value); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(e) }
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("OK") { _, _ -> e.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onOk) }
            .setNegativeButton(L("Cancel"), null).show()
    }

    /** opens [p]'s database; [then] runs on the background thread after the old one is closed */
    private fun switchProfile(p: Profiles.Profile, then: (() -> Unit)? = null) {
        st = null; pages.clear(); tab = 0; recDue = 0; scrollPos.fill(0)
        txCat = null; txDir = 0; txTreat = 0; txBucket = null; txRange = null; txQuery = ""; txPlans = 0
        render()
        Ui.bg.execute {
            store.close()
            Profiles.setActive(this, p.id)
            store = Store(this, p.dbName)
            then?.invoke()
            AppLog.i("profile switched: ${p.logLine}")
            reload()
        }
    }

    private fun createDemo() {
        val today = LocalDate.now()
        val existing = Profiles.list(this).firstOrNull { it.demo }
        if (existing != null) {
            AlertDialog.Builder(this).setTitle(L("Demo profile"))
                .setMessage(L("There is a demo profile already. Switch to it and reset its data to today?"))
                .setPositiveButton(L("Reset and open")) { _, _ -> resetDemo(existing) }
                .setNegativeButton(L("Cancel"), null).show()
            return
        }
        val p = Profiles.add(this, L("Demo"), true, today.toString())
        Toast.makeText(this, L("Creating demo data …"), Toast.LENGTH_SHORT).show()
        switchProfile(p) { Profiles.seedDemo(store, today); AppLog.i("demo data created") }
    }

    private fun resetDemo(p: Profiles.Profile) {
        val today = LocalDate.now()
        val np = p.copy(demoDate = today.toString())
        Profiles.update(this, np)
        switchProfile(np) {
            store.close()
            deleteDatabase(np.dbName)
            store = Store(this, np.dbName)
            Profiles.seedDemo(store, today)
            AppLog.i("demo data reset")
        }
    }

    private fun linksHelp() {
        AlertDialog.Builder(this).setTitle(L("Links for AI assistants"))
            .setMessage((if (I18n.de) Links.FORMAT_DE else Links.FORMAT) + L("\n\nOpen such a link on this phone, or share / copy the text with the links to Spielraum. ") +
                L("You always see what will be added first."))
            .setPositiveButton(L("Copy format")) { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText(L("Spielraum links"), if (I18n.de) Links.FORMAT_DE else Links.FORMAT))
                Toast.makeText(this, L("Copied"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(L("Close"), null).show()
    }

    /** entries from spielraum:// links: shown first, added only after "Add" */
    private fun confirmLinks(text: String) {
        val s = st ?: run { pendingLinks = text; return }
        val r = Links.parse(text, LocalDate.now(), s.data.accounts)
        AppLog.i("links: ${r.actions.size} entries, ${r.errors.size} errors")
        val msg = StringBuilder()
        for (a in r.actions) msg.append("• ").append(I18n.tr(a.summary)).append('\n')
        if (r.warnings.isNotEmpty()) msg.append('\n').append(r.warnings.joinToString("\n") { I18n.tr(it) })
        if (r.errors.isNotEmpty()) msg.append(L("\n\nNot added:\n")).append(r.errors.joinToString("\n") { I18n.tr(it) })
        if (r.actions.isEmpty()) { Ui.message(this, L("Spielraum link"), L("Nothing to add.\n\n") + msg.toString().trim()); return }
        val profiles = Profiles.list(this)
        AlertDialog.Builder(this)
            .setTitle(if (profiles.size > 1) L("Add to “{0}”?", profileName(Profiles.active(this))) else L("Add from the link?"))
            .setMessage(msg.toString().trim())
            .setPositiveButton(if (r.actions.size == 1) L("Add") else L("Add all {0}", r.actions.size)) { _, _ ->
                write {
                    for (a in r.actions) when (a) {
                        is Links.Action.Plan -> store.savePlan(a.plan)
                        is Links.Action.Booking -> {
                            if (a.tx.account == Manual.CASH && store.load().accounts.none { it.id == Manual.CASH }) store.saveAccount(Manual.cashAccount())
                            store.addManualTx(a.tx)
                        }
                    }
                    AppLog.i("links: ${r.actions.size} entries added")
                }
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    // ---------------------------------------------------------------- state

    private fun reload(then: ((State) -> Unit)? = null) {
        Ui.bg.execute {
            try {
                val s = AppLog.timed("compute") { State.compute(store) }
                AppLog.i("state: ${s.data.txs.size} tx, ${s.data.accounts.size} accounts, ${s.recs.size} recurring (" +
                    "${s.recs.count { it.status == RecStatus.CONFIRMED }} confirmed), ${s.data.budgets.size} budgets, " +
                    "cycle ${s.cycle.mode} ${s.cycle.start}..${s.cycle.end}, ${Profiles.active(this).logLine}")
                runOnUiThread {
                    initNews(s.data.txs.isNotEmpty() || s.data.accounts.isNotEmpty())
                    st = s; render(); then?.invoke(s)
                    pendingLinks?.let { pendingLinks = null; confirmLinks(it) }
                    scheduleSync()
                }
            } catch (e: Throwable) {
                AppLog.e("compute failed", e)
                runOnUiThread { computeFailed(e) }
            }
        }
    }

    /** the data could not be computed: a newer version may have fixed it (the data stays); or reload */
    private fun computeFailed(e: Throwable) {
        AlertDialog.Builder(this).setTitle(L("Something went wrong"))
            .setMessage(I18n.tr(e.message ?: e.toString()) + "\n\n" + L("Your data stays as it is. A newer version of Spielraum may fix this: look for one, or reload. If it happens again, please make a backup (⋮ → Back up data) and report the message."))
            .setPositiveButton(L("Look for a new version")) { _, _ ->
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/scheibenhonig/spielraum/releases/latest"))) } catch (_: Exception) { }
            }
            .setNeutralButton(L("Reload")) { _, _ -> reload() }
            .setNegativeButton(L("Close"), null).show()
    }

    /** database change in the background, then recompute */
    private fun write(block: () -> Unit) {
        Ui.bg.execute {
            try { block() } catch (e: Throwable) {
                AppLog.e("write failed", e)
                runOnUiThread { Ui.error(this, L("Could not save"), e) }
            }
            reload()
        }
    }

    private fun render() {
        tabViews.forEachIndexed { i, t -> t.setTextColor(if (i == tab) ACCENT else SUB) }
        val profiles = Profiles.list(this)
        titleView.text = if (profiles.size > 1) L("Spielraum · {0}", profileName(Profiles.active(this))) else L("Spielraum")
        addBtn.text = when (tab) { 0 -> L("＋ Plan"); 1 -> L("＋ Recurring"); 2 -> L("＋ Budget"); 4 -> L("＋ Pot"); else -> L("＋ Booking") }
        (content.getChildAt(0) as? ScrollView)?.let { sv -> (sv.tag as? Int)?.let { scrollPos[it] = sv.scrollY } }
        content.removeAllViews()
        val s = st ?: run { content.addView(text(L("Loading …"), 15f, SUB).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }); return }
        nav.visibility = if (pages.isEmpty()) View.VISIBLE else View.GONE
        topBar.visibility = nav.visibility
        if (pages.isNotEmpty()) {
            when (val p = pages.last()) {
                is Page.Booking -> s.data.txs.firstOrNull { it.id == p.id }?.let { bookingPage(s, it) } ?: run { pages.removeAt(pages.size - 1); render() }
                is Page.Rec -> s.recs.firstOrNull { it.id == p.id }?.let { recPage(s, it) } ?: run { pages.removeAt(pages.size - 1); render() }
                Page.Liquidity -> liquidityPage(s)
                Page.Review -> reviewPage(s)
                is Page.Budget -> budgetPage(s, p.cat)
                is Page.BudgetAdd -> budgetAddPage(s, p.cat)
                Page.Wealth -> wealthPage(s)
                Page.PickBooking -> pickBookingPage(s)
                is Page.RecAdd -> s.recs.firstOrNull { it.id == p.id }?.let { recAddPage(s, it) } ?: run { pages.removeAt(pages.size - 1); render() }
                is Page.Plan -> s.fc.plans.firstOrNull { it.plan.id == p.id }?.let { planPage(s, it) } ?: run { pages.removeAt(pages.size - 1); render() }
                Page.CarryReview -> carryReviewPage(s)
                is Page.Pot -> potPage(s, p.id)
                is Page.PotAdd -> potAddPage(s, p.id)
                Page.Reserve -> reservePage(s)
                Page.DeficitPage -> deficitPage(s)
                Page.Viz -> vizPage(s)
                Page.Help -> helpPage()
                is Page.HelpTopic -> helpTopicPage(p.id)
                is Page.PlanMatch -> s.fc.plans.firstOrNull { it.plan.id == p.id }?.let { planMatchPage(s, it) } ?: run { pages.removeAt(pages.size - 1); render() }
                is Page.LinkRec -> s.data.txs.firstOrNull { it.id == p.txId }?.let { linkRecPage(s, it) } ?: run { pages.removeAt(pages.size - 1); render() }
            }
            return
        }
        when (tab) {
            0 -> overview(s)
            1 -> recurringTab(s)
            2 -> budgetsTab(s)
            4 -> potsTab(s)
            else -> transactionsTab(s)
        }
    }

    private fun scroll(): LinearLayout {
        val sv = ScrollView(this).apply { tag = if (pages.isEmpty()) tab else null; isFillViewport = true }
        val col = vbox().apply { setPadding(0, dp(4), 0, dp(24)) }
        sv.addView(col)
        content.addView(sv)
        val y = if (pages.isEmpty()) scrollPos[tab] else 0
        if (y > 0) sv.post { sv.scrollTo(0, y) }
        return col
    }

    private fun cycleText(c: Cycle) = "${day(c.start)} – ${day(c.end)}"

    private fun showTx(cat: String?, from: LocalDate, to: LocalDate, label: String) {
        txCat = cat; txRange = from to to; txRangeLabel = label; txQuery = ""; txDir = 0; txTreat = 0; txBucket = null; pages.clear(); tab = 3; render()
    }

    /** the bookings behind one line of the overview */
    /** overview: only the budgets over their limit (the others are fine) */
    private fun budgetsOver(bs: List<BudgetLine>): String = bs.filter { it.spent > it.effLimit }
        .joinToString(" · ") { L("⚠ {0} {1} over", Categories.plain(it.category), money(it.spent - it.effLimit)) }.ifEmpty { L("no budget over its limit") }

    /** overview: the budgets with money left, most first (these add up to the line) */
    private fun budgetsFree(bs: List<BudgetLine>): String {
        val left = bs.filter { it.reserve > 0 }.sortedByDescending { it.reserve }
        if (left.isEmpty()) return L("all budgets used up")
        return left.take(5).joinToString(" · ") { "${Categories.plain(it.category)} ${money(it.reserve)}" } + (if (left.size > 5) L(" + {0} more", left.size - 5) else "")
    }

    private fun showBucket(b: Bucket) {
        val c = st?.cycle ?: return
        showTx(null, c.start, c.end, L("This cycle"))
        txBucket = b; render()
    }

    /** Transactions with planned & expected entries instead of bookings (1 open, 2 matched / done, 3 all) */
    private fun showPlans(v: Int) {
        txCat = null; txRange = null; txQuery = ""; txDir = 0; txBucket = null; txTreat = 0; txPlans = v; pages.clear(); tab = 3; render()
    }

    private fun planIcon(p: Planned) = when { p.isRefund -> "↺ "; p.saveUp -> "🐷 "; else -> "📅 " }

    private fun showTreat(v: Int) {
        txCat = null; txRange = null; txQuery = ""; txDir = 0; txBucket = null; txTreat = v; pages.clear(); tab = 3; render()
    }

    // ---------------------------------------------------------------- overview

    private fun overview(s: State) {
        val col = scroll()
        val fc = s.fc
        if (s.data.txs.isEmpty()) {
            val c = card()
            c.addView(text(L("Welcome to Spielraum"), 20f, TEXT, true))
            c.addView(text(L("\nImport an export of your account transactions (Volksbank CSV, Revolut CSV, Trade Republic CSV or CAMT XML). ") +
                L("Spielraum finds your recurring payments, you confirm them, and it shows how much you can still spend in this cycle.\n\n") +
                L("Tip: export 6–12 months so recurring payments can be recognised.\n"), 15f, SUB))
            c.addView(button(L("Import bank export")) { pickFiles(REQ_IMPORT) }, lp())
            c.addView(View(this), lp(h = dp(8)))
            c.addView(button(L("How to export from my bank"), filled = false) { open(Page.HelpTopic("import")) }, lp())
            c.addView(View(this), lp(h = dp(8)))
            c.addView(button(L("Restore a backup"), filled = false) { pickFiles(REQ_RESTORE) }, lp())
            c.addView(View(this), lp(h = dp(8)))
            c.addView(button(L("Sync from your server (WebDAV)"), filled = false) { syncDialog() }, lp())
            c.addView(View(this), lp(h = dp(8)))
            c.addView(button(L("Try with demo data"), filled = false) { createDemo() }, lp())
            c.addView(text(L("The demo opens as a separate profile; your own data stays apart (⋮ → Profiles)."), 12.5f, SUB).apply { setPadding(0, dp(6), 0, 0) })
            col.addView(c)
            return
        }
        todoStrip(col, s)
        val cyc = fc.cycle
        val cycleLabel = when (cyc.mode) {
            CycleMode.SALARY -> L("salary to salary ({0})", cyc.salary?.name)
            CycleMode.CALENDAR -> if (s.mode == CycleMode.SALARY) L("calendar month (no main income yet)") else L("calendar month")
            CycleMode.DAY -> L("from day {0}", cyc.start.dayOfMonth)
        }

        // --- the Spielraum
        val hero = card().apply { gravity = Gravity.CENTER_HORIZONTAL }
        hero.addView(text(L("Spielraum until {0}", day(fc.end)), 14f, SUB))
        hero.addView(RingView(this).apply { free = fc.free; income = fc.income; subtitle = L("of {0} income", money(fc.income)) },
            lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(10), 0, dp(10)) })
        hero.addView(text(if (fc.free > 0) L("≈ {0} per day for {1} day{2}", money(fc.perDay), fc.daysLeft, if (fc.daysLeft == 1) "" else "s")
            else L("This cycle costs more than it brings in"), 15f, if (fc.free > 0) TEXT else RED, true))
        hero.addView(text(L("What you can still spend and end the cycle no poorer than you started it."), 12.5f, SUB).apply { setPadding(0, dp(6), 0, 0); gravity = Gravity.CENTER })
        clickable(hero) { open(Page.Viz) }
        col.addView(hero)

        // --- how it is calculated
        col.addView(sectionHelp(L("How it is calculated · {0}", cycleText(cyc)), "spielraum"))
        val calc = card()
        /** [onValue]: the number is a target of its own (shown with ›) */
        fun line(label: String, v: Long, sub: String?, onValue: (() -> Unit)? = null, onClick: (() -> Unit)?) {
            val r = row(label, money(v, true) + (if (onValue != null) " ›" else ""), if (v == 0L) SUB else amountColor(v), sub = sub)
            if (onClick != null) clickable(r, onClick)
            if (onValue != null) r.getChildAt(1).let { n -> n.setPadding(dp(10), dp(8), 0, dp(8)); clickable(n, onValue) }
            calc.addView(r)
        }
        line(L("Income received"), fc.moneyIn, L("salary, refunds, other money in")) { showBucket(Bucket.MONEY_IN) }
        line(L("Income still expected"), fc.openIn, L("confirmed recurring income")) { recDue = 1; tab = 1; render() }
        line(L("Fixed costs paid"), fc.fixedPaid, null) { showBucket(Bucket.FIXED_PAID) }
        line(L("Fixed costs still due"), fc.openOut, null) { recDue = -1; tab = 1; render() }
        val other = fc.variableSpent - fc.budgetSpent
        if (fc.budgets.isEmpty()) line(L("Variable spending so far"), other, null, { showBucket(Bucket.VARIABLE) }) { showBucket(Bucket.VARIABLE) }
        else {
            line(L("Spending in budgets"), fc.budgetSpent, budgetsOver(fc.budgets), { showBucket(Bucket.BUDGET) }) { goTab(2) }
            line(L("Still free in budgets"), -fc.budgetReserve, budgetsFree(fc.budgets)) { goTab(2) }
            line(L("Other variable spending"), other, L("spending in categories without a budget"), { showBucket(Bucket.VARIABLE) }) { showBucket(Bucket.VARIABLE) }
        }
        if (fc.plannedPaid != 0L) line(L("Planned, paid"), fc.plannedPaid, null) { showBucket(Bucket.PLANNED_PAID) }
        if (fc.plannedOpen != 0L) line(L("Planned, still due"), fc.plannedOpen, null, onClick = null)
        if (fc.savings != 0L) line(L("Saving up"), -fc.savings, L("share of this cycle for planned purchases"), onClick = null)
        if (fc.transfers != 0L) line(L("Transfers to other accounts"), fc.transfers, L("accounts not counted, e.g. savings")) { showBucket(Bucket.TRANSFER) }
        if (fc.refundShortfall != 0L) line(L("Money back that did not come"), fc.refundShortfall, L("refunds closed with less than expected")) { showPlans(2) }
        if (fc.budgetOverruns != 0L) line(L("Budget overruns"), fc.budgetOverruns, L("made up from earlier cycles: {0}", fc.budgets.filter { it.carry < 0 }.joinToString { Categories.name(it.category) })) { tab = 2; render() }
        if (fc.budgetLeftover != 0L) line(L("Budget leftover"), fc.budgetLeftover, L("carried from earlier cycles: {0}", fc.budgets.filter { it.carry > 0 }.joinToString { Categories.name(it.category) })) { tab = 2; render() }
        if (fc.potDeposits != 0L) line(L("Deposits into pots"), -fc.potDeposits, s.pots.mapNotNull { p -> val d = s.potRows[p.id]?.firstOrNull { it.start == fc.cycle.start }?.deposit ?: 0
            if (d > 0) "${p.name} ${money(d)}" else null }.joinToString(" · ")) { pages.clear(); tab = 4; render() }
        if (fc.potOverflow != 0L) line(L("More than in the pot"), -fc.potOverflow, L("spent beyond what {0} could pay", s.pots.filter { (s.potRows[it.id]?.lastOrNull()?.overflow ?: 0) > 0 }.joinToString { it.name })) { pages.clear(); tab = 4; render() }
        if (fc.reserveReleased != 0L) line(L("From pots"), fc.reserveReleased, s.pots.mapNotNull { p -> val r = Pots.releaseIn(p, fc.cycle.start, fc.cycle.end)
            if (r > 0) "${p.name} ${money(r)}" else null }.joinToString(" · ")) { pages.clear(); tab = 4; render() }
        calc.addView(divider())
        calc.addView(row(L("Spielraum"), money(fc.free, true), if (fc.free < 0) RED else TEXT, bold = true))
        if (fc.excluded != 0L) calc.addView(text(L("Not in the Spielraum: {0} (tax refunds, money expected back, paid from pots) — still in the balance.", money(fc.excluded, true)),
            12.5f, SUB).also { t -> clickable(t) { showBucket(Bucket.EXCLUDED) } })
        calc.addView(text(L("Cycle: {0}", cycleLabel), 12.5f, SUB).also { t -> clickable(t) { cycleDialog() } })
        col.addView(calc)

        // --- liquidity
        col.addView(section(L("Liquidity")))
        val liq = card()
        val series = CycleLiquidity.series(fc, s.recs, s.data.txs, s.data.budgets)
        if (series.size >= 2) {
            liq.addView(LineChart(this).apply {
                points = series.map { it.date to it.balance }
                color = if (series.any { it.balance < 0 }) RED else ACCENT
                dots = false; zeroLine = true; heightDp = 130; today = fc.today
                markers = planMarkers(s, fc.end)
            })
            liq.addView(View(this), lp(h = dp(6)))
        }
        liq.addView(row(L("Balance at cycle start"), money(fc.startBalance), amountColor(fc.startBalance).takeIf { fc.startBalance < 0 } ?: TEXT,
            sub = L("on {0}, before its bookings", day(cyc.start))))
        liq.addView(row(L("Balance today"), money(fc.balance), if (fc.balance < 0) RED else TEXT,
            sub = L("{0} account{1} · data as of {2}", fc.accounts.size, if (fc.accounts.size == 1) "" else "s", date(fc.asOf))).also { r -> clickable(r) { accountsDialog() } })
        liq.addView(row(L("Lowest point"), money(fc.lowBalance), if (fc.lowBalance < 0) RED else TEXT,
            sub = L("on {0} · with fixed costs and budgets", day(fc.lowDate))))
        liq.addView(row(L("Expected at cycle end"), money(fc.endBalance), if (fc.endBalance < 0) RED else TEXT,
            sub = L("if you spend nothing beyond fixed costs and budgets")))
        if (fc.excluded != 0L) liq.addView(row(L("Not in the Spielraum"), money(fc.excluded, true), amountColor(fc.excluded), sub = L("this cycle: tax refunds, money expected back, paid from pots")))
        val refunds = fc.plans.filter { it.plan.isRefund && it.open }
        if (refunds.isNotEmpty()) liq.addView(row(L("Still to come back"), money(fc.refundsOpen), GREEN,
            sub = refunds.sortedBy { it.plan.date }.joinToString(" · ") { "${it.plan.name} ${money(it.remaining)}" }).also { r -> clickable(r) { showPlans(1) } })
        liq.addView(divider())
        liq.addView(row(L("Forecast for 6 months"), "›", ACCENT, bold = true, sub = L("balance with recurring payments and budgets")).also { r -> clickable(r) { open(Page.Liquidity) } })
        col.addView(liq)
        wealthCard(col, s)
        if (fc.lowBalance < 0) col.addView(note(L("Your balance is expected to go below zero on {0}, before money comes in. ", date(fc.lowDate)) +
            L("The Spielraum may be positive, but there is not enough money on the account at that time."), null) {})

        // --- planned payments and the cycle's fixed costs and income
        val pc = card()
        val plans = fc.plans.filter { it.open || it.txs.any { t -> !t.date.isBefore(cyc.start) } || ((it.plan.done || it.plan.closed != null) && !it.plan.date.isBefore(cyc.start)) }
            .sortedBy { it.plan.date }
        for (ps in plans) {
            val r = row(planIcon(ps.plan) + ps.plan.name, money(ps.plan.amount, true),
                if (ps.open) amountColor(ps.plan.amount) else SUB, sub = planStatus(ps, fc.today) +
                    (if (ps.plan.saveUp && ps.open) L(" · {0} set aside", money(ps.plan.savedBy(fc.today))) else ""))
            clickable(r) { open(Page.Plan(ps.plan.id)) }
            pc.addView(r)
        }
        if (s.data.plans.isNotEmpty()) {
            col.addView(sectionHelp(L("Planned & expected   ·   all ›"), "plan").also { t -> clickable(t.getChildAt(0)) { showPlans(3) } })
            if (plans.isNotEmpty()) col.addView(pc)
        }

        col.addView(section(L("Fixed costs & income this cycle")))
        val c = card()
        val dues = fc.dues
        if (dues.isEmpty()) c.addView(text(if (s.recs.none { it.status == RecStatus.CONFIRMED }) L("No confirmed recurring payments yet.") else L("Nothing in this cycle."), 14f, SUB))
        for (d in dues) c.addView(dueRow(s, d))
        col.addView(c)
    }

    /** sources (banks) of counted accounts whose newest data is older than their reminder (default a week) */
    private fun staleSources(s: State) = s.fc.sources.filter { src ->
        src.accounts.any { a -> s.fc.accounts.any { it.id == a.id } } &&
            Reminders.isDue(src.asOf, s.fc.today, Reminders.days(s.settings, Reminders.sourceKey(src.id), Reminders.SOURCE))
    }
    private fun assetDays(s: State, a: Asset) = Reminders.days(s.settings, Reminders.assetKey(a.id), Reminders.ASSET)
    private fun staleAssets(s: State) = s.data.assets.filter { Reminders.isDue(it.asOf, s.fc.today, assetDays(s, it)) }

    private fun note(msg: String, action: String?, onClick: () -> Unit): View {
        val c = card()
        c.background = Ui.round(Ui.CHIP, dp(16).toFloat())
        val h = hbox()
        h.addView(text(msg, 14f, TEXT), lp(0, weight = 1f))
        if (action != null) h.addView(text(action, 14f, ACCENT, true).apply { setPadding(dp(12), dp(4), 0, dp(4)) })
        c.addView(h)
        clickable(c, onClick)
        return c
    }

    // ---------------------------------------------------------------- cycle

    private fun cycleDialog() {
        val s = st ?: return
        val incomes = s.recs.filter { it.sign > 0 && it.status == RecStatus.CONFIRMED }.sortedByDescending { it.effAmount }
        val main = Cycles.mainIncome(s.recs, s.settings[Keys2.MAIN_INCOME])
        val cur = s.mode
        val opts = arrayOf(
            (if (cur == CycleMode.SALARY) "● " else "○ ") + L("Salary to salary — ") + (main?.let { "${it.name} (${money(it.effAmount)})" } ?: L("no main income yet")),
            (if (cur == CycleMode.CALENDAR) "● " else "○ ") + L("Calendar month (1st to last day)"),
            (if (cur == CycleMode.DAY) "● " else "○ ") + L("Fixed start day") + (if (cur == CycleMode.DAY) L(" (day {0})", s.settings[Keys2.CYCLE_DAY] ?: 1) else "") + "…",
        )
        AlertDialog.Builder(this).setTitle(L("Cycle"))
            .setItems(opts) { _, i ->
                when (i) {
                    0 -> if (incomes.size <= 1) write { store.setSetting(Keys2.CYCLE_MODE, CycleMode.SALARY.name) }
                    else {
                        val names = listOf(L("Automatic: largest monthly income ≥ {0}", money(Cycles.MIN_SALARY))) + incomes.map { "${it.name}  ${money(it.effAmount)}" }
                        AlertDialog.Builder(this).setTitle(L("Main income"))
                            .setItems(names.toTypedArray()) { _, k ->
                                write {
                                    store.setSetting(Keys2.CYCLE_MODE, CycleMode.SALARY.name)
                                    store.setSetting(Keys2.MAIN_INCOME, if (k == 0) null else incomes[k - 1].id)
                                }
                            }.show()
                    }
                    1 -> write { store.setSetting(Keys2.CYCLE_MODE, CycleMode.CALENDAR.name) }
                    2 -> {
                        val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(s.settings[Keys2.CYCLE_DAY] ?: "1"); setSelectAllOnFocus(true) }
                        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(text(L("Day of the month the cycle starts (1–31):"), 14f, SUB)); addView(input) }
                        AlertDialog.Builder(this).setTitle(L("Fixed start day")).setView(box)
                            .setPositiveButton("OK") { _, _ ->
                                val d = input.text.toString().toIntOrNull()?.coerceIn(1, 31) ?: 1
                                write { store.setSetting(Keys2.CYCLE_MODE, CycleMode.DAY.name); store.setSetting(Keys2.CYCLE_DAY, d.toString()) }
                            }.setNegativeButton(L("Cancel"), null).show()
                    }
                }
            }
            .setNegativeButton(L("Close"), null).show()
    }

    // ---------------------------------------------------------------- recurring

    private fun recurringTab(s: State) {
        val col = scroll()
        val fc = s.fc
        val group = s.settings[Keys2.REC_GROUP] ?: "FLOW"
        val ended = s.recs.filter { it.status != RecStatus.REJECTED && it.endsBefore(fc.today) }.sortedByDescending { it.endDate }
        val shown = s.recs.filter { ((it.status == RecStatus.SUGGESTED && it.active) || it.status == RecStatus.CONFIRMED) && !it.endsBefore(fc.today) }
        val rej = s.recs.filter { it.status == RecStatus.REJECTED }.sortedBy { it.name.lowercase() }
        val order = compareBy<RecItem>({ it.status != RecStatus.SUGGESTED }, { -abs(it.monthly) })

        col.addView(sectionHelp(L("Per month"), "recurring"))
        val sum = card()
        sum.addView(row(L("Recurring income"), money(fc.fixedMonthlyIn, true) + L(" / month"), GREEN))
        sum.addView(row(L("Fixed costs"), money(fc.fixedMonthlyOut) + L(" / month"), RED))
        sum.addView(divider())
        sum.addView(row(L("Left after fixed costs"), money(fc.fixedMonthlyIn + fc.fixedMonthlyOut, true) + L(" / month"),
            amountColor(fc.fixedMonthlyIn + fc.fixedMonthlyOut), bold = true))
        col.addView(sum)

        val chips = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(2)) }
        chips.addView(text(L("Group by"), 13f, SUB).apply { setPadding(dp(4), 0, dp(8), 0) })
        for ((id, label) in listOf("FLOW" to L("Income / spending"), "STATUS" to L("Status"), "CATEGORY" to L("Category"))) {
            chips.addView(chip(label) {
                Ui.bg.execute { store.setSetting(Keys2.REC_GROUP, id) }
                st = State(s.data, s.settings + (Keys2.REC_GROUP to id), s.cat, s.recs, s.fc, s.avg, s.treat, s.accounts)
                scrollPos[1] = 0; render()
            }.apply { if (id == group) { setTextColor(android.graphics.Color.WHITE); background = Ui.round(ACCENT, dp(16).toFloat()) } })
            chips.addView(View(this), lp(dp(6), 1))
        }
        val fchips = hbox().apply { setPadding(dp(12), dp(2), dp(12), dp(2)) }
        if (recDue != 0) { fchips.addView(chip(L("✕ Clear all")) { recDue = 0; render() }.apply { setTextColor(ACCENT) }); fchips.addView(View(this), lp(dp(8), 1)) }
        fchips.addView(chip(when (recDue) { -1 -> L("Due this cycle: payments ▾"); 1 -> L("Due this cycle: income ▾"); 2 -> L("Due this cycle ▾"); else -> L("Due this cycle") }) {
            AlertDialog.Builder(this).setTitle(L("Due this cycle (until {0})", day(fc.end)))
                .setItems(arrayOf(L("Payments and income"), L("Payments only"), L("Income only"), L("Off"))) { _, i -> recDue = when (i) { 0 -> 2; 1 -> -1; 2 -> 1; else -> 0 }; render() }.show()
        }.apply { if (recDue != 0) { setTextColor(android.graphics.Color.WHITE); background = Ui.round(ACCENT, dp(16).toFloat()) } })
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(fchips) })

        if (recDue != 0) {
            val due = fc.dues.filter { it.state != DueState.PAID && it.state != DueState.ASSUMED && (recDue == 2 || (recDue < 0) == (it.amount < 0)) }
            val counted = due.filter { it.state.counted }.sortedBy { it.date }
            val other = due.filter { !it.state.counted }.sortedBy { it.date }
            col.addView(section(L("Due until {0} ({1}) · {2}", day(fc.end), counted.size, money(counted.sumOf { it.amount }, true))))
            val c = card()
            if (counted.isEmpty()) c.addView(text(L("Nothing still due in this cycle."), 14f, SUB))
            counted.forEachIndexed { i, d -> if (i > 0) c.addView(divider()); c.addView(dueRow(s, d)) }
            col.addView(c)
            if (other.isNotEmpty()) {
                col.addView(section(L("Not counted ({0})", other.size)))
                val o = card()
                other.forEachIndexed { i, d -> if (i > 0) o.addView(divider()); o.addView(dueRow(s, d)) }
                col.addView(o)
            }
            col.addView(text(L("Overdue: the date has passed but the bank's newest export does not reach it yet. Not found: the export covers the ") +
                L("date, but no booking is there — still counted until it is booked or you confirm it was skipped."), 12f, SUB).apply { setPadding(dp(16), dp(6), dp(16), 0) })
            return
        }

        if (s.recs.isEmpty()) {
            col.addView(note(L("No recurring payments recognised yet. They need at least 3 monthly bookings (2 for yearly ones) — ") +
                L("import a longer period (6–12 months)."), null) {})
        }
        val sugg = shown.count { it.status == RecStatus.SUGGESTED }
        if (sugg > 0) col.addView(text(L("{0} new item{1} to review (✓ confirm, ✕ not recurring). Only confirmed items count.", sugg, if (sugg == 1) "" else "s"), 13f, SUB)
            .apply { setPadding(dp(16), dp(6), dp(16), 0) })

        val sections: List<Pair<String, List<RecItem>>> = when (group) {
            "STATUS" -> listOf(
                L("To review") to shown.filter { it.status == RecStatus.SUGGESTED }.sortedBy { it.name.lowercase() },
                L("Confirmed income") to shown.filter { it.status == RecStatus.CONFIRMED && it.sign > 0 }.sortedWith(order),
                L("Confirmed spending") to shown.filter { it.status == RecStatus.CONFIRMED && it.sign < 0 }.sortedWith(order))
            "CATEGORY" -> shown.groupBy { it.category }.entries
                .sortedBy { e -> Categories.all.indexOfFirst { it.id == e.key } }
                .map { (c, l) -> Categories.name(c) to l.sortedWith(order) }
            else -> listOf(
                L("Income") to shown.filter { it.sign > 0 }.sortedWith(order),
                L("Spending") to shown.filter { it.sign < 0 }.sortedWith(order))
        }
        for ((title, items) in sections) {
            if (items.isEmpty()) continue
            val confirmedMonthly = items.filter { it.status == RecStatus.CONFIRMED }.sumOf { it.monthly }
            col.addView(section("$title (${items.size})" + if (confirmedMonthly != 0L) L(" · {0} / month", money(confirmedMonthly, true)) else ""))
            val c = card()
            items.forEachIndexed { i, r ->
                if (i > 0) c.addView(divider())
                c.addView(recRow(r, s))
            }
            col.addView(c)
        }
        if (ended.isNotEmpty()) {
            col.addView(section(L("Ended ({0})", ended.size)).also { t -> t.text = t.text.toString() + if (showEnded) "  ▴" else "  ▾"; clickable(t) { showEnded = !showEnded; render() } })
            if (showEnded) {
                val c = card()
                ended.forEachIndexed { i, r ->
                    if (i > 0) c.addView(divider())
                    c.addView(recRow(r, s))
                }
                col.addView(c)
            }
        }
        if (rej.isNotEmpty()) {
            col.addView(section(L("Not recurring ({0})", rej.size)).also { t -> t.text = t.text.toString() + if (showRejected) "  ▴" else "  ▾"; clickable(t) { showRejected = !showRejected; render() } })
            if (showRejected) {
                val c = card()
                rej.forEachIndexed { i, r ->
                    if (i > 0) c.addView(divider())
                    c.addView(recRow(r, s))
                }
                col.addView(c)
            }
        }
    }

    private fun recRow(r: RecItem, s: State): View {
        val h = hbox()
        val v = hbox().apply { setPadding(0, dp(4), 0, dp(4)) }
        val left = vbox()
        val new = r.status == RecStatus.SUGGESTED
        left.addView(text((if (new) "● " else "") + r.name, 15f, if (r.status == RecStatus.REJECTED) SUB else TEXT, true)
            .apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        val info = when {
            r.id == s.mainIncomeId -> L("★ main income · {0} · next ≈ {1}", L(r.period.label), day(r.nextDate))
            r.endDate != null && r.endsBefore(s.fc.today) -> L("{0} · ended {1}", L(r.period.label), date(r.endDate))
            r.endDate != null -> L("{0} · ends {1} · next ≈ {2}", L(r.period.label), date(r.endDate), day(r.nextDate))
            !r.active && r.status != RecStatus.REJECTED -> L("{0} · last {1} — ended? set an end date", L(r.period.label), date(r.lastDate))
            else -> L("{0} · {1} · next ≈ {2}", L(r.period.label), Categories.name(r.category), day(r.nextDate))
        }
        left.addView(text(info, 12.5f, if (!r.active && r.status == RecStatus.CONFIRMED) RED else SUB))
        v.addView(left, lp(0, weight = 1f))
        v.addView(text((if (r.userAmount == null) "" else "✎ ") + money(r.effAmount, true), 15f,
            if (r.status == RecStatus.REJECTED) SUB else amountColor(r.effAmount)).apply { setPadding(dp(8), 0, 0, 0) })
        clickable(v) { open(Page.Rec(r.id)) }
        h.addView(v, lp(0, weight = 1f))
        if (new) {
            h.addView(chip("✓") { write { store.setRec(r.id, RecStatus.CONFIRMED, r.userAmount) } }.apply { setTextColor(GREEN); textSize = 18f },
                lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
            h.addView(chip("✕") { write { store.setRec(r.id, RecStatus.REJECTED, r.userAmount) } }.apply { setTextColor(RED); textSize = 18f },
                lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
        }
        return h
    }

    // ---------------------------------------------------------------- budgets

    private fun monthName(d: LocalDate): String = d.month.getDisplayName(TextStyle.SHORT, I18n.locale) + (if (d.dayOfMonth > 15) "/" + d.plusMonths(1).month.getDisplayName(TextStyle.SHORT, I18n.locale) else "")

    /** the previous cycle's budget results: carry each into the next cycles, or not */
    private fun carryReviewPage(s: State) {
        val col = page(L("Budgets of the last cycle"))
        if (s.carryPending.isEmpty()) { col.addView(text(L("Nothing to decide."), 14f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) }); return }
        col.addView(text(L("Cycle {0}. An overrun carried makes the next budgets smaller and is made up in the Spielraum; ", cycleText(s.carryPending[0].cycle)) +
            L("a leftover carried makes them bigger."), 13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(8)) })
        val c = card()
        s.carryPending.forEachIndexed { i, r ->
            if (i > 0) c.addView(divider())
            val over = r.result < 0
            val row = row(Categories.name(r.category), (if (over) L("{0} over", money(-r.result)) else L("{0} left", money(r.result))), if (over) RED else GREEN,
                sub = L("spent {0} of {1} · tap to decide", money(r.spent), money(r.limit)))
            clickable(row) {
                AlertDialog.Builder(this).setTitle("${Categories.name(r.category)}: ${if (over) L("{0} over", money(-r.result)) else L("{0} left", money(r.result))}")
                    .setItems(arrayOf(L("Carry into the next cycle"), L("Spread over the next 2 cycles"), L("Spread over the next 3 cycles"), L("Don't carry"))) { _, k ->
                        write {
                            store.setSetting(Carry.key(r.category, r.cycle.start), if (k == 3) Carry.value(0, 0) else Carry.value(r.result, k + 1))
                            AppLog.i("carry-over decided by hand")
                        }
                    }.show()
            }
            c.addView(row)
        }
        col.addView(c)
        col.addView(button(L("Don't carry any"), filled = false) {
            write { for (r in s.carryPending) store.setSetting(Carry.key(r.category, r.cycle.start), Carry.value(0, 0)) }
        }, lp().apply { setMargins(dp(12), dp(8), dp(12), 0) })
    }

    private fun budgetsTab(s: State) {
        val col = scroll()
        val fc = s.fc
        // no carry-over since 1.11 (as in the web app): a leftover lapses, an overrun is made up with a balancing pot
        col.addView(sectionHelp(L("Budgets this cycle"), "budgets"))
        if (s.carryPending.isNotEmpty()) col.addView(note(L("Budgets of {0}: {1} over, ", monthName(s.carryPending[0].cycle.start), s.carryPending.count { it.result < 0 }) +
            L("{0} with money left. Carry into the next cycles?", s.carryPending.count { it.result > 0 }), L("Decide")) { open(Page.CarryReview) })
        col.addView(button(L("Use average spending as budgets"), filled = false) { takeOverBudgets(s) }, lp().apply { setMargins(dp(12), dp(4), dp(12), dp(6)) })
        if (fc.budgets.isEmpty()) col.addView(note(L("Budgets are limits per cycle and category (e.g. 400 € for groceries). ") +
            L("What is left of them is set aside in the Spielraum. Tap a category below to set one."), null) {})
        for (b in fc.budgets) {
            val c = card()
            val h = hbox()
            h.addView(text(Categories.name(b.category), 16f, TEXT, true), lp(0, weight = 1f))
            h.addView(text(L("{0} of {1}", money(b.spent), money(b.effLimit)), 14f, SUB))
            c.addView(h)
            val over = b.spent > b.effLimit
            c.addView(progress(b.spent, b.effLimit, if (over) RED else if (b.spent * 100 > b.effLimit * 85) 0xFFE0A100.toInt() else GREEN))
            if (b.carry != 0L) c.addView(text(if (b.carry < 0) L("{0} − {1} overrun from before", money(b.limit), money(-b.carry))
                else L("{0} + {1} left over from before", money(b.limit), money(b.carry)), 12.5f, ACCENT))
            val left = b.effLimit - b.spent
            var info = if (over) L("{0} over", money(-left)) else L("{0} left", money(left))
            if (b.fixedOpen > 0) info += L(" · {0} of it for recurring payments still due", money(b.fixedOpen))
            val rm = Budgets.recurringMonthly(b.category, s.recs, fc.today)
            if (rm > b.limit) info += L(" · ⚠ recurring {0} / month is more", money(rm))
            s.avg[b.category]?.let { info += L(" · Ø {0} / month", money(it)) }
            c.addView(text(info, 13f, if (over) RED else SUB))
            clickable(c) { open(Page.Budget(b.category)) }
            col.addView(c)
        }
        col.addView(section(L("Spending by category")))
        val c = card()
        c.addView(hbox().apply {
            addView(text("", 12f, SUB), lp(0, weight = 1f))
            addView(text(L("Ø month"), 12f, SUB, true).apply { gravity = Gravity.END }, lp(dp(84)))
            addView(text(L("this cycle"), 12f, SUB, true).apply { gravity = Gravity.END }, lp(dp(84)))
        })
        val cats = (s.avg.keys + fc.spendByCategory.keys).filter { it !in Categories.notSpending }.distinct()
            .sortedByDescending { maxOf(s.avg[it] ?: 0, fc.spendByCategory[it] ?: 0) }
        if (cats.isEmpty()) c.addView(text(L("No spending in the data yet."), 14f, SUB))
        for (cat in cats) {
            val budget = s.data.budgets[cat]
            val r = hbox().apply { setPadding(0, dp(6), 0, dp(6)) }
            val left = vbox()
            left.addView(text(Categories.name(cat), 15f, TEXT).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            left.addView(text(if (budget != null) L("budget {0}", money(budget)) else L("no budget · tap to set"), 12f, if (budget != null) SUB else ACCENT))
            r.addView(left, lp(0, weight = 1f))
            r.addView(text(s.avg[cat]?.let { money(it) } ?: "–", 14f, SUB).apply { gravity = Gravity.END }, lp(dp(84)))
            val cur = fc.spendByCategory[cat] ?: 0
            r.addView(text(money(cur), 14f, if (budget != null && cur > budget) RED else TEXT, true).apply { gravity = Gravity.END }, lp(dp(84)))
            clickable(r) { open(Page.Budget(cat)) }
            c.addView(r)
        }
        col.addView(c)
        col.addView(text(L("Ø month: average of the last 3 complete months. Both columns include recurring payments, like the budgets. This cycle: {0}.", cycleText(fc.cycle)),
            12f, SUB).apply { setPadding(dp(16), dp(4), dp(16), 0) })
    }

    private fun addBudget(s: State) {
        val cats = Categories.all.filter { it.id !in Categories.notSpending && it.id !in s.data.budgets }
        AlertDialog.Builder(this).setTitle(L("Budget for …"))
            .setItems(cats.map { Categories.name(it.id) + (s.avg[it.id]?.let { v -> "   (Ø ${money(v)})" } ?: "") }.toTypedArray()) { _, i ->
                budgetDialog(s, cats[i].id)
            }.setNegativeButton(L("Cancel"), null).show()
    }

    /** create / change / delete the budget of [cat]: suggestions (average, this cycle), custom amount, −/+ 10 % */
    private fun budgetDialog(s: State, cat: String) {
        val avg = s.avg[cat]
        val cur = s.fc.spendByCategory[cat]?.takeIf { it > 0 }
        val existing = s.data.budgets[cat]
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val recMonthly = Budgets.recurringMonthly(cat, s.recs, s.fc.today)
        box.addView(text(L("Average: {0}\nThis cycle so far: {1}", avg?.let { money(it) + L(" / month") } ?: "–", money(cur ?: 0)) +
            (if (recMonthly > 0) L("\nRecurring payments: {0} / month", money(recMonthly)) else "") +
            (existing?.let { L("\nCurrent budget: {0}", money(it)) } ?: ""), 14f, SUB))
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = L("Amount per cycle, e.g. 250")
            setSelectAllOnFocus(true)
        }
        // slider: recurring payments shaded, markers for the average and this cycle; ticks when crossing them
        val top = listOfNotNull(avg, cur, existing, recMonthly.takeIf { it > 0 }).maxOrNull() ?: 30000L
        val slider = BudgetSlider(this).apply {
            max = ((top * 3 / 2 + 4999) / 5000) * 5000
            recurring = recMonthly
            marks = listOfNotNull(avg?.let { BudgetSlider.Mark(it, "Ø ${money(it).replace(",00", "")}", ACCENT) },
                cur?.let { BudgetSlider.Mark(it, L("now {0}", money(it).replace(",00", "")), 0xFFE0A100.toInt()) })
        }
        var fromSlider = false
        fun set(c: Long) { input.setText("%.2f".format(Locale.GERMANY, c / 100.0)) }
        fun value(): Long? = Text.cents(input.text.toString())?.let { abs(it) }
        slider.onChange = { v -> fromSlider = true; set(v); fromSlider = false }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun onTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun afterTextChanged(e: Editable?) {
                if (fromSlider) return
                value()?.let { v -> if (v > slider.max) slider.max = ((v * 5 / 4 + 4999) / 5000) * 5000; slider.value = v }
            }
        })
        (existing ?: avg?.let { ((it + 999) / 1000) * 1000 })?.let { set(it) }
        val sugg = hbox().apply { setPadding(0, dp(10), 0, dp(4)) }
        if (avg != null) { sugg.addView(chip("Ø ${money(avg)}") { set(avg) }); sugg.addView(View(this), lp(dp(8), 1)) }
        if (cur != null) sugg.addView(chip(L("This cycle {0}", money(cur))) { set(cur) })
        if (sugg.childCount > 0) box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(sugg) })
        box.addView(slider, lp().apply { setMargins(0, dp(6), 0, 0) })
        box.addView(input)
        val adj = hbox().apply { setPadding(0, dp(4), 0, 0) }
        adj.addView(chip("−10 %") { (value() ?: avg)?.let { set(Math.round(it * 0.9)) } })
        adj.addView(View(this), lp(dp(8), 1))
        adj.addView(chip("+10 %") { (value() ?: avg)?.let { set(Math.round(it * 1.1)) } })
        box.addView(adj)
        val b = AlertDialog.Builder(this).setTitle(Categories.name(cat)).setView(box)
            .setPositiveButton(L("Save")) { _, _ ->
                val v = value()
                when {
                    v == null || v == 0L -> Ui.message(this, L("Budget"), L("Please enter an amount like 250."))
                    v < recMonthly -> AlertDialog.Builder(this).setTitle(L("Budget below the recurring payments"))
                        .setMessage(L("{0} has {1} / month in confirmed recurring payments. ", Categories.name(cat), money(recMonthly)) +
                            L("A budget of {0} will be exceeded every cycle. Set it anyway?", money(v)))
                        .setPositiveButton(L("Set {0}", money(v))) { _, _ -> write { store.setBudget(cat, v) } }
                        .setNeutralButton(L("Use {0}", money(recMonthly))) { _, _ -> write { store.setBudget(cat, recMonthly) } }
                        .setNegativeButton(L("Cancel"), null).show()
                    else -> write { store.setBudget(cat, v) }
                }
            }
            .setNegativeButton(L("Cancel"), null)
        if (existing != null) b.setNeutralButton(L("Delete")) { _, _ -> write { store.setBudget(cat, null) } }
        else b.setNeutralButton(L("Bookings")) { _, _ -> showTx(cat, s.fc.start, s.fc.end, L("This cycle")) }
        b.show()
    }

    // ---------------------------------------------------------------- transactions

    private fun transactionsTab(s: State) {
        val root = vbox()
        content.addView(root)
        val search = EditText(this).apply {
            hint = L("Search name, purpose, amount")
            setSingleLine(); textSize = 15f; setTextColor(TEXT); setHintTextColor(SUB)
            background = Ui.round(Ui.CARD, dp(12).toFloat())
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setText(txQuery)
        }
        root.addView(search, lp().apply { setMargins(dp(12), dp(6), dp(12), dp(4)) })
        val chips = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        chips.addView(chip(if (txCat == null) L("Category ▾") else "✕ ${Categories.name(txCat!!)}") {
            if (txCat != null) { txCat = null; render() } else pickCategory(L("Show category"), false) { c -> txCat = c; render() }
        })
        chips.addView(View(this), lp(dp(8), 1))
        if (txCat != null || txDir != 0 || txTreat != 0 || txBucket != null || txRange != null || txQuery.isNotBlank() || txPlans != 0) {
            chips.addView(chip(L("✕ Clear all")) {
                txCat = null; txDir = 0; txTreat = 0; txBucket = null; txRange = null; txQuery = ""; txPlans = 0; render()
            }.apply { setTextColor(ACCENT) })
            chips.addView(View(this), lp(dp(8), 1))
        }
        val sortLabels = arrayOf(L("Newest first"), L("Oldest first"), L("Amount: lowest first"), L("Amount: highest first"), L("Name A–Z"), L("Name Z–A"))
        chips.addView(chip("⇅ ${sortLabels[txSort]}") {
            AlertDialog.Builder(this).setTitle(L("Sort")).setItems(sortLabels) { _, i -> txSort = i; render() }.show()
        })
        chips.addView(View(this), lp(dp(8), 1))
        txBucket?.let { b ->
            chips.addView(chip("✕ ${L(b.label)}") { txBucket = null; render() }.apply { setTextColor(ACCENT) })
            chips.addView(View(this), lp(dp(8), 1))
        }
        chips.addView(chip(when (txDir) { 1 -> L("✕ Incoming"); -1 -> L("✕ Outgoing"); else -> L("In / out ▾") }) {
            if (txDir != 0) { txDir = 0; render() } else AlertDialog.Builder(this).setTitle(L("Show"))
                .setItems(arrayOf(L("Incoming payments"), L("Outgoing payments"))) { _, i -> txDir = if (i == 0) 1 else -1; render() }.show()
        })
        chips.addView(View(this), lp(dp(8), 1))
        chips.addView(chip(when (txPlans) { 1 -> L("✕ Planned: open"); 2 -> L("✕ Planned: matched / done"); 3 -> L("✕ Planned & expected"); else -> L("📅 Planned ▾") }) {
            if (txPlans != 0) { txPlans = 0; render() } else AlertDialog.Builder(this).setTitle(L("Planned & expected (all dates)"))
                .setItems(arrayOf(L("Open (still expected)"), L("Matched, done or closed"), L("All"))) { _, i -> txPlans = i + 1; render() }.show()
        }.apply { if (txPlans != 0) setTextColor(ACCENT) })
        chips.addView(View(this), lp(dp(8), 1))
        chips.addView(chip(when (txTreat) { 1 -> L("✕ In the Spielraum"); 2 -> L("✕ Not in the Spielraum"); 3 -> L("✕ Money back"); else -> L("Spielraum ▾") }) {
            if (txTreat != 0) { txTreat = 0; render() } else AlertDialog.Builder(this).setTitle(L("Show"))
                .setItems(arrayOf(L("Counted in the Spielraum"), L("Not in the Spielraum (ignored, money expected back)"), L("Money back: expected for or received"))) { _, i -> txTreat = i + 1; render() }.show()
        })
        chips.addView(View(this), lp(dp(8), 1))
        chips.addView(chip(if (txRange != null) "✕ $txRangeLabel" else L("Period ▾")) {
            if (txRange != null) { txRange = null; render() } else {
                val cyc = s.cycle
                val months = s.txs.map { YearMonth.from(it.date) }.distinct()
                val labels = listOf(L("This cycle ({0})", cycleText(cyc))) + months.map { it.month.getDisplayName(TextStyle.FULL, I18n.locale) + " " + it.year }
                AlertDialog.Builder(this).setTitle(L("Period"))
                    .setItems(labels.toTypedArray()) { _, i ->
                        if (i == 0) { txRange = cyc.start to cyc.end; txRangeLabel = L("This cycle") }
                        else { val m = months[i - 1]; txRange = m.atDay(1) to m.atEndOfMonth(); txRangeLabel = labels[i] }
                        render()
                    }.show()
            }
        })
        val others = s.txs.count { s.cat.of(it) == Categories.OTHER }
        if (others > 0) {
            chips.addView(View(this), lp(dp(8), 1))
            chips.addView(chip(L("Review “Other” ({0})", others)) { open(Page.Review) }.apply { setTextColor(ACCENT) })
        }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        val summary = text("", 12.5f, SUB).apply { setPadding(dp(16), dp(2), dp(16), dp(4)) }
        root.addView(summary)
        if (txPlans != 0) { plansList(root, s, search, summary); return }
        val list = ListView(this).apply { divider = null; setSelector(android.R.color.transparent) }
        val adapter = TxAdapter(s)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ -> open(Page.Booking(adapter.items[pos].id)) }
        root.addView(list, lp(h = 0, weight = 1f))

        val refundIds = s.fc.plans.filter { it.plan.isRefund }.flatMap { ps -> ps.txs.map { it.id } + ps.plan.origin }.toSet()
        fun apply() {
            val range = txRange
            adapter.items = s.txs.filter { t ->
                (txCat == null || s.cat.of(t) == txCat) &&
                    (when (txDir) { 1 -> t.amount > 0; -1 -> t.amount < 0; else -> true }) &&
                    (when (txTreat) {
                        1 -> s.treat.of(t) == Treat.COUNT && s.fc.countedPart[t.id] != 0L
                        2 -> s.treat.of(t) != Treat.COUNT || t.id in s.fc.countedPart
                        3 -> t.id in refundIds
                        else -> true
                    }) &&
                    (txBucket == null || s.fc.buckets[t.id] == txBucket) &&
                    (range == null || (!t.date.isBefore(range.first) && !t.date.isAfter(range.second))) &&
                    Search.matches(t, txQuery, Categories.name(s.cat.of(t)))
            }.let { l ->
                when (txSort) {
                    1 -> l.reversed()
                    2 -> l.sortedBy { it.amount }
                    3 -> l.sortedByDescending { it.amount }
                    4 -> l.sortedBy { Text.fold(Keys.display(it)) }
                    5 -> l.sortedByDescending { Text.fold(Keys.display(it)) }
                    else -> l
                }
            }
            adapter.notifyDataSetChanged()
            summary.text = L("{0} booking{1} · sum {2}", adapter.items.size, if (adapter.items.size == 1) "" else "s", money(adapter.items.sumOf { it.amount }, true))
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun onTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun afterTextChanged(e: Editable?) { txQuery = e?.toString() ?: ""; apply() }
        })
        apply()
    }

    private inner class TxAdapter(val s: State) : BaseAdapter() {
        var items: List<Tx> = emptyList()
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, convert: View?, parent: ViewGroup?): View {
            val t = items[p]
            val v = (convert as? LinearLayout) ?: hbox().apply {
                setPadding(dp(16), dp(9), dp(16), dp(9))
                val left = vbox()
                left.addView(text("", 15f, TEXT).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                left.addView(text("", 12.5f, SUB).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(left, lp(0, weight = 1f))
                addView(text("", 15f, TEXT).apply { setPadding(dp(8), 0, 0, 0) })
            }
            val left = v.getChildAt(0) as LinearLayout
            (left.getChildAt(0) as TextView).text = Keys.display(t)
            val cat = s.cat.of(t)
            val plan = s.planOf[t.id]?.let { planIcon(it.plan) + it.plan.name + " · " } ?: ""
            (left.getChildAt(1) as TextView).text = (s.treat.of(t).short.let { if (it.isEmpty()) "" else "$it " }) + plan + "${date(t.date)} · ${Categories.name(cat)} · ${s.accountName[t.account] ?: t.account}"
            (v.getChildAt(1) as TextView).apply {
                text = money(t.amount, true)
                setTextColor(if (cat == Categories.TRANSFER) SUB else amountColor(t.amount))
            }
            return v
        }
    }

    /** [onPick] gets null for "Automatic" (only offered when [withAuto]); "New category…" creates one */
    private fun pickCategory(title: String, withAuto: Boolean, onPick: (String?) -> Unit) {
        val cats = Categories.all
        val names = (if (withAuto) listOf(L("↺ Automatic")) else emptyList()) + cats.map { Categories.name(it.id) } + listOf(L("＋ New category…"))
        AlertDialog.Builder(this).setTitle(title).setItems(names.toTypedArray()) { _, i ->
            val k = i - if (withAuto) 1 else 0
            when {
                withAuto && i == 0 -> onPick(null)
                k == cats.size -> newCategory { onPick(it) }
                else -> onPick(cats[k].id)
            }
        }.show()
    }

    private fun newCategory(onCreated: (String) -> Unit) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val name = EditText(this).apply { hint = L("Name, e.g. Hobby"); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val icon = EditText(this).apply { hint = L("Symbol or emoji (optional)"); setSingleLine() }
        box.addView(name); box.addView(icon)
        AlertDialog.Builder(this).setTitle(L("New category")).setView(box)
            .setPositiveButton(L("Create")) { _, _ ->
                val n = name.text.toString().trim()
                if (n.isEmpty()) return@setPositiveButton
                val ic = icon.text.toString().trim().take(4).ifEmpty { "🏷" }
                val id = Categories.newId(n)
                // runs before the caller's write on the same single background thread
                Ui.bg.execute { store.setSetting("cat:$id", "$ic|$n"); AppLog.i("category created") }
                Categories.custom = Categories.custom + app.spielraum.core.Category(id, n, ic, emptyList())
                onCreated(id)
            }.setNegativeButton(L("Cancel"), null).show()
    }

    /** bookings in "Other", by counterparty: one tap sets the category for all of them (a rule) */
    private fun reviewPage(s: State) {
        val col = page(L("Review “Other”"))
        val other = s.txs.filter { s.cat.of(it) == Categories.OTHER }
        val ai = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        ai.addView(button(L("Share for AI…"), filled = false) { shareForAi(s) }, lp(0, weight = 1f))
        ai.addView(button(L("Import AI answer"), filled = false) { importAiAnswer() }, lp(0, weight = 1f).apply { setMargins(dp(8), 0, 0, 0) })
        if (other.isNotEmpty()) col.addView(ai)
        val groups = other.groupBy { Keys.group(it) }.entries.sortedByDescending { e -> e.value.sumOf { abs(it.amount) } }
        col.addView(text(if (groups.isEmpty()) L("Nothing left in “Other”. 🎉")
            else L("{0} bookings from {1} counterparties. Tap one to choose a category for all its bookings ", other.size, groups.size) +
                L("(also future ones). To change a single booking, open it with ›."), 14f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(8)) })
        val c = card()
        groups.forEachIndexed { i, (key, list) ->
            if (i > 0) c.addView(divider())
            val latest = list.first()
            val h = hbox()
            val r = row(Keys.display(latest), money(list.sumOf { it.amount }, true), amountColor(list.sumOf { it.amount }),
                sub = L("{0} booking{1} · last {2}", list.size, if (list.size == 1) "" else "s", date(latest.date)) +
                    (latest.purpose.takeIf { it.isNotBlank() }?.let { " · ${it.take(40)}" } ?: ""))
            clickable(r) {
                pickCategory(L("Category for “{0}”", Keys.display(latest)), false) { cat ->
                    if (cat != null) write { store.setRule(key, cat); AppLog.i("review: rule set") }
                }
            }
            h.addView(r, lp(0, weight = 1f))
            h.addView(text("›", 22f, ACCENT).apply { setPadding(dp(14), 0, dp(4), 0) }.also { v -> clickable(v) { open(Page.Booking(latest.id)) } })
            c.addView(h)
        }
        if (groups.isNotEmpty()) col.addView(c)
    }

    // ---------------------------------------------------------------- Spielraum treatment

    /** a getter: the language is only known after I18n.init in onCreate */
    private val treatHelp: String get() = L("Not in the Spielraum: e.g. a tax refund — it stays in your balance, but does not raise what you can spend.\n\n") +
        L("Money you lay out and get back (deposit, business trip, returned goods, friends paying their share): open the payment → ") +
        L("“Expect money back…”. The part that comes back stays out of the Spielraum, and so does the money when it comes.")

    /** the treatments offered (money expected back is set per payment instead) */
    private val treats = Treat.values().filter { it != Treat.REIMBURSABLE }

    /** choose how a booking (or all from its counterparty in that direction) enters the Spielraum */
    private fun treatDialog(s: State, t: Tx) {
        val cur = s.treat.of(t)
        val opts = treats
        AlertDialog.Builder(this).setTitle(L("In the Spielraum"))
            .setItems(opts.map { (if (it == cur) "● " else "○ ") + L(it.label) }.toTypedArray() + arrayOf(L("↺ Default (category / rule)"))) { _, i ->
                val chosen = opts.getOrNull(i)
                val dir = if (t.amount < 0) L("payments to") else L("money from")
                AlertDialog.Builder(this).setTitle(chosen?.label?.let { L(it) } ?: L("Default"))
                    .setItems(arrayOf(L("Only this booking"), L("All {0} “{1}” (also future ones)", dir, Keys.display(t)))) { _, k ->
                        write {
                            if (k == 0) store.setTxFlag(t.id, chosen)
                            else { store.setSetting("treat:" + Treatment.ruleKey(t), chosen?.name); store.setTxFlag(t.id, null) }
                            AppLog.i("treatment set (${chosen ?: "default"}, ${if (k == 0) "booking" else "rule"})")
                        }
                    }.show()
            }
            .setNegativeButton(L("Help")) { _, _ -> Ui.message(this, L("In the Spielraum"), treatHelp) }
            .show()
    }

    /** categories: how each enters the Spielraum; rename / delete own categories */
    private fun categoriesDialog() {
        val s = st ?: return
        val cats = Categories.all
        val items = cats.map { c ->
            val tr = s.treat.byCategory[c.id]
            Categories.name(c.id) + (tr?.takeIf { it != Treat.COUNT }?.let { "   ${it.short} ${L(it.label)}" } ?: "") +
                (if (c.id.startsWith("c_")) L("   (yours)") else "")
        }
        AlertDialog.Builder(this).setTitle(L("Categories"))
            .setItems(items.toTypedArray()) { _, i -> categoryOptions(s, cats[i]) }
            .setPositiveButton(L("＋ New")) { _, _ -> newCategory { } }
            .setNeutralButton(L("Text rules")) { _, _ -> textRulesDialog() }
            .setNegativeButton(L("Close"), null).show()
    }

    private fun categoryOptions(s: State, c: app.spielraum.core.Category) {
        val cur = s.treat.byCategory[c.id] ?: Treat.COUNT
        val actions = ArrayList<Pair<String, () -> Unit>>()
        for (tr in treats) actions.add(((if (tr == cur) "● " else "○ ") + L(tr.label)) to {
            write { store.setSetting("cattreat:${c.id}", if (Treatment.DEFAULTS[c.id] ?: Treat.COUNT == tr) null else tr.name) }
        })
        if (c.id.startsWith("c_")) {
            actions.add(L("Rename…") to {
                val name = EditText(this).apply { setText(c.name); setSingleLine() }
                val icon = EditText(this).apply { setText(c.icon); setSingleLine() }
                val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(name); addView(icon) }
                AlertDialog.Builder(this).setTitle(L("Rename")).setView(box).setPositiveButton("OK") { _, _ ->
                    val n = name.text.toString().trim().ifEmpty { c.name }
                    write { store.setSetting("cat:${c.id}", "${icon.text.toString().trim().ifEmpty { c.icon }}|$n") }
                }.setNegativeButton(L("Cancel"), null).show()
            })
            actions.add(L("Delete") to {
                AlertDialog.Builder(this).setTitle(L("Delete {0}?", c.name))
                    .setMessage(L("Its bookings go back to automatic categories; rules and budgets for it are removed."))
                    .setPositiveButton(L("Delete")) { _, _ -> write { store.deleteCategory(c.id) } }
                    .setNegativeButton(L("Cancel"), null).show()
            })
        }
        AlertDialog.Builder(this).setTitle(Categories.name(c.id))
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .setNegativeButton(L("Help")) { _, _ -> Ui.message(this, L("In the Spielraum"), treatHelp) }
            .show()
    }

    // ---------------------------------------------------------------- planned payments

    private fun planStatus(ps: PlanState, today: LocalDate): String {
        val p = ps.plan
        return when (ps.status(today)) {
            PlanStatus.CLOSED -> L("closed · {0} of {1} came", money(abs(ps.received)), money(abs(p.amount)))
            PlanStatus.DONE -> L("done")
            PlanStatus.PARTLY -> L("{0} of {1} {2} · {3} open", money(abs(ps.received)), money(abs(p.amount)), if (p.isRefund || p.amount > 0) L("received") else L("booked"), money(abs(ps.remaining)))
            PlanStatus.MATCHED -> if (ps.txs.size == 1) L("booked {0} · {1}", date(ps.tx!!.date), money(ps.tx!!.amount, true)) else L("{0} bookings · {1}", ps.txs.size, money(ps.received, true))
            PlanStatus.OVERDUE -> if (p.isRefund) L("expected back by {0} — overdue", date(p.date)) else L("overdue since {0} — not in the data yet", date(p.date))
            PlanStatus.OPEN -> if (p.isRefund) L("expected back by {0}", date(p.date)) else L("due {0}", date(p.date))
        }
    }

    /** Transactions → "Planned": the entries (all dates) instead of bookings */
    private fun plansList(root: LinearLayout, s: State, search: EditText, summary: TextView) {
        val sv = ScrollView(this)
        val col = vbox().apply { setPadding(0, 0, 0, dp(24)) }
        sv.addView(col)
        root.addView(sv, lp(h = 0, weight = 1f))
        val today = s.fc.today
        fun apply() {
            col.removeAllViews()
            val q = txQuery.trim()
            val items = s.fc.plans.filter { ps ->
                (when (txPlans) { 1 -> ps.open; 2 -> !ps.open; else -> true }) &&
                    (q.isEmpty() || Text.fold(ps.plan.name + " " + ps.plan.hint + " " + Categories.name(ps.plan.category)).contains(Text.fold(q)) ||
                        Search.amountMatches(ps.plan.amount, q))
            }.sortedWith(if (txPlans == 1) compareBy { it.plan.date } else compareByDescending { it.plan.date })
            summary.text = L("{0} planned & expected · {1} open", items.size, items.count { it.open }) +
                (if (items.any { it.open }) L(" · {0} still expected", money(items.sumOf { it.remaining }, true)) else "")
            if (items.isEmpty()) { col.addView(text(L("Nothing here. Plan a payment with ＋ Plan on the overview, or open a payment → “Expect money back…”."), 14f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) }); return }
            val c = card()
            items.forEachIndexed { i, ps ->
                if (i > 0) c.addView(divider())
                val st = ps.status(today)
                val r = row(planIcon(ps.plan) + ps.plan.name, money(ps.plan.amount, true), if (ps.open) amountColor(ps.plan.amount) else SUB,
                    sub = planStatus(ps, today) + " · " + Categories.name(ps.plan.category))
                if (st == PlanStatus.OVERDUE || st == PlanStatus.CLOSED) ((r.getChildAt(0) as LinearLayout).getChildAt(1) as TextView).setTextColor(RED)
                clickable(r) { open(Page.Plan(ps.plan.id)) }
                c.addView(r)
            }
            col.addView(c)
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun onTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun afterTextChanged(e: Editable?) { txQuery = e?.toString() ?: ""; apply() }
        })
        apply()
    }

    /** form to create or edit a planned payment / expected income */
    private fun planForm(existing: Planned?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val name = EditText(this).apply { hint = L("What, e.g. Bike"); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; setText(existing?.name ?: "") }
        val amount = EditText(this).apply {
            hint = L("Amount, e.g. 1000"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            existing?.let { setText("%.2f".format(Locale.GERMANY, abs(it.amount) / 100.0)) }
        }
        var income = (existing?.amount ?: -1) > 0
        var day = existing?.date ?: LocalDate.now().plusMonths(1)
        var category = existing?.category ?: Categories.OTHER
        val kind = chip("") {}
        fun showKind() { kind.text = if (income) L("Expected income  ⇄") else L("Payment  ⇄") }
        showKind()
        val dateChip = chip(L("By {0}", date(day))) {}
        val catChip = chip(Categories.name(category)) {}
        val accs = st?.data?.accounts.orEmpty().filter { it.currency == "EUR" }
        var account = existing?.account ?: ""
        fun accName(id: String) = if (id.isEmpty()) L("Any account ▾") else (accs.firstOrNull { it.id == id }?.let { accountLabel(it) } ?: id) + " ▾"
        val accChip = chip(accName(account)) {}
        clickable(accChip) {
            AlertDialog.Builder(this).setTitle(L("Expected on account"))
                .setItems((listOf(L("Any account")) + accs.map { accountLabel(it) }).toTypedArray()) { _, i -> account = if (i == 0) "" else accs[i - 1].id; accChip.text = accName(account) }.show()
        }
        val save = android.widget.CheckBox(this).apply {
            text = L("Save up for it (set aside a share every day until the date)")
            isChecked = existing?.saveUp ?: false
            setTextColor(TEXT)
        }
        val aside = android.widget.CheckBox(this).apply {
            text = L("Put the money into a pot when it arrives (gift, bonus …) — income only")
            isChecked = existing?.setAside ?: false
            setTextColor(TEXT); isEnabled = income
        }
        val hint = EditText(this).apply { this.hint = L("Shop / name in the booking (optional, for matching)"); setSingleLine(); setText(existing?.hint ?: "") }
        clickable(kind) { income = !income; showKind(); save.isEnabled = !income; aside.isEnabled = income; if (income) save.isChecked = false else aside.isChecked = false }
        clickable(dateChip) {
            android.app.DatePickerDialog(this, { _, y, m, d -> day = LocalDate.of(y, m + 1, d); dateChip.text = L("By {0}", date(day)) },
                day.year, day.monthValue - 1, day.dayOfMonth).show()
        }
        clickable(catChip) { pickCategory(L("Category"), false) { c -> if (c != null) { category = c; catChip.text = Categories.name(c) } } }
        save.isEnabled = !income
        box.addView(name); box.addView(amount)
        val chips = hbox().apply { setPadding(0, dp(8), 0, dp(4)) }
        chips.addView(kind); chips.addView(View(this), lp(dp(8), 1)); chips.addView(dateChip)
        box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        val catRow = hbox().apply { setPadding(0, dp(4), 0, dp(4)) }
        catRow.addView(catChip); catRow.addView(View(this), lp(dp(8), 1)); catRow.addView(accChip)
        box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(catRow) })
        if (existing?.saveUp == true) box.addView(save)
        box.addView(aside)
        box.addView(hint)
        box.addView(text(L("It counts in the Spielraum of the cycle it is due in, until a booking with a similar amount around the date is found. To save up for it bit by bit, make a pot instead (💰 Pots). Money put into a pot on arrival never raises the Spielraum."),
            12.5f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        keepOpen(AlertDialog.Builder(this).setTitle(if (existing == null) L("Plan a payment") else L("Edit plan")).setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton(L("Cancel"), null), L("Save")) {
                val n = name.text.toString().trim()
                if (n.isEmpty()) name.error = L("Please fill in.")
                val a = needAmount(amount)
                if (n.isEmpty() || a == null) return@keepOpen false
                val today = LocalDate.now()
                val p = (existing ?: Planned("p${System.currentTimeMillis()}", n, 0, day, minOf(today, day))).copy(
                    name = n, amount = if (income) a else -a, date = day, saveUp = save.isChecked && !income,
                    hint = hint.text.toString().trim(), category = category, account = account)
                val asideOn = aside.isChecked && income
                write { store.savePlan(p); store.setSetting("plan_aside:${p.id}", if (asideOn) "1" else null); AppLog.i("plan saved (saveUp=${p.saveUp}, aside=$asideOn)") }
                true
            }
    }

    private fun planPage(s: State, ps: PlanState) {
        val p = ps.plan
        val today = s.fc.today
        val col = page(p.name)
        header(col, (if (p.isRefund) L("money expected back") else if (p.saveUp) L("saving up") else if (p.amount > 0) L("expected income") else L("planned payment")) +
            " · " + Categories.name(p.category), p.amount, planStatus(ps, today))
        val origin = if (p.isRefund) s.data.txs.firstOrNull { it.id == p.origin } else null
        if (p.account.isNotEmpty()) col.addView(text(L("Expected on {0} — only bookings there match.", s.accountName[p.account] ?: p.account) +
            (if (s.fc.accounts.none { it.id == p.account }) L(" This account is not counted, so it is not in the Spielraum.") else ""), 13f, SUB).apply { setPadding(dp(16), dp(2), dp(16), dp(4)) })
        if (p.isRefund) {
            val c = card()
            if (origin != null) actionRow(c, L("For: {0}", Keys.display(origin)), "${date(origin.date)} · ${money(origin.amount, true)}") { open(Page.Booking(origin.id)) }
            c.addView(row(L("Expected back"), money(p.amount)))
            c.addView(row(L("Received"), money(ps.received), if (ps.received > 0) GREEN else SUB))
            c.addView(progress(ps.received, p.amount, GREEN))
            if (origin != null) c.addView(text(L("Counts in the Spielraum: {0} of {1} (the part that does not come back).", money(abs(origin.amount + p.amount)), money(abs(origin.amount))) +
                (if (ps.shortfall > 0) L(" Did not come back: {0}, counted in the cycle of {1}.", money(ps.shortfall), date(p.closed)) else ""), 13f, SUB).apply { setPadding(0, dp(6), 0, 0) })
            col.addView(c)
        }
        if (p.saveUp && ps.open) {
            col.addView(section(L("Saving up")))
            val c = card()
            val saved = p.savedBy(today)
            c.addView(row(L("Set aside by today"), L("{0} of {1}", money(saved), money(abs(p.amount)))))
            c.addView(progress(saved, abs(p.amount), GREEN))
            val perMonth = abs(p.amount) * 3044 / 100 / p.totalDays
            c.addView(text(L("≈ {0} per month from {1} to {2}. ", money(perMonth), date(p.start), date(p.date)) +
                L("This cycle: {0} less Spielraum.", money(p.savingIn(s.fc.start, s.fc.end))), 13f, SUB))
            col.addView(c)
        }
        if (ps.txs.isNotEmpty()) {
            col.addView(section(if (ps.txs.size == 1) L("Matched booking") else L("Matched bookings ({0})", ps.txs.size)))
            val c = card()
            ps.txs.forEachIndexed { i, t ->
                if (i > 0) c.addView(divider())
                val h = hbox()
                val r = row(Keys.display(t), money(t.amount, true), amountColor(t.amount), sub = date(t.date) + (if (t.id in p.matched) L(" · matched by you") else L(" · found automatically")))
                clickable(r) { open(Page.Booking(t.id)) }
                h.addView(r, lp(0, weight = 1f))
                h.addView(chip(L("✕ Not this")) {
                    write {
                        store.savePlan(if (t.id in p.matched) p.copy(matched = p.matched - t.id) else p.copy(skip = p.skip + t.id))
                        AppLog.i("plan: booking unmatched")
                    }
                }, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
                c.addView(h)
            }
            col.addView(c)
        }
        val a = card()
        if (!p.done && p.closed == null) actionRow(a, if (ps.txs.isEmpty()) L("Match a booking…") else L("＋ Match another booking…"),
            L("bookings within 5 % of {0} first, or search", money(abs(if (ps.open) ps.remaining else p.amount)))) { open(Page.PlanMatch(p.id)) }
        if (p.isRefund || p.amount > 0) {
            if (p.closed == null && !p.done && ps.open) actionRow(a, L("Close — no more is coming"), if (p.isRefund) L("what did not come back counts in this cycle") else L("stop expecting it")) {
                write { store.savePlan(p.copy(closed = LocalDate.now())); AppLog.i("plan closed short") }
            }
            if (p.closed != null) actionRow(a, L("Reopen"), L("still expecting money")) { write { store.savePlan(p.copy(closed = null)) } }
        }
        if (p.isRefund && origin != null) actionRow(a, L("Edit…")) { expectBackForm(s, origin, p) } else actionRow(a, L("Edit…")) { planForm(p) }
        if (!p.isRefund) actionRow(a, if (p.done) L("Not done yet") else L("Mark as done"), if (p.done) null else L("without a matching booking (e.g. paid in cash)")) {
            write { store.savePlan(p.copy(done = !p.done)) }
        }
        actionRow(a, L("Delete"), if (p.isRefund) L("the whole payment counts again") else null, RED) {
            AlertDialog.Builder(this).setTitle(L("Delete {0}?", p.name))
                .setPositiveButton(L("Delete")) { _, _ -> pages.removeAt(pages.size - 1); write { store.deletePlan(p.id) } }
                .setNegativeButton(L("Cancel"), null).show()
        }
        col.addView(a)
    }

    /** match bookings to a plan by hand: suggestions within 5 %, or search all */
    private fun planMatchPage(s: State, ps: PlanState) {
        val p = ps.plan
        val col = page(L("Match: {0}", p.name))
        val want = abs(if (ps.open && ps.remaining != 0L) ps.remaining else p.amount)
        col.addView(text((if (p.amount < 0) L("Suggestions: payments within 5 % of {0} around {1}. ", money(want), date(p.date))
            else L("Suggestions: money in within 5 % of {0} around {1}. ", money(want), date(p.date))) +
            L("Search to find any other booking. Several bookings can be matched (e.g. friends paying back one by one)."), 13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val used = s.fc.plans.filter { it.plan.id != p.id }.flatMap { o -> o.txs.map { it.id } + o.plan.origin }.toSet()
        searchableTxList(col, s, L("Search name, purpose, amount"), L("No booking within 5 % — search for it."), { q ->
            if (q.isEmpty()) Plans.candidates(ps, s.txs, used)
            else s.txs.filter { t -> (t.amount < 0) == (p.amount < 0) && t.id != p.origin && t.id !in p.matched && Search.matches(t, q, Categories.name(s.cat.of(t))) }
        }, { t -> date(t.date) + (s.planOf[t.id]?.let { L(" · now in {0}", it.plan.name) } ?: "") + (t.purpose.takeIf { it.isNotBlank() }?.let { " · " + it.take(40) } ?: "") }) { t ->
            val keep = if (p.matched.isEmpty()) ps.txs.map { it.id } else p.matched
            pages.removeAt(pages.size - 1)
            write { store.savePlan(p.copy(matched = (keep + t.id).distinct(), skip = p.skip - t.id)); AppLog.i("plan: booking matched by hand") }
        }
    }

    /** a payment with money expected back (all or part): deposit, returned goods, friends paying their share */
    private fun expectBackForm(s: State, t: Tx, existing: Planned?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val amount = EditText(this).apply {
            hint = L("Amount expected back"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText("%.2f".format(Locale.GERMANY, (existing?.amount ?: abs(t.amount)) / 100.0))
        }
        val quick = hbox().apply { setPadding(0, dp(4), 0, dp(4)) }
        for ((label, share) in listOf(L("Full amount") to 1.0, L("Half") to 0.5)) {
            quick.addView(chip(label) { amount.setText("%.2f".format(Locale.GERMANY, abs(t.amount) * share / 100.0)) })
            quick.addView(View(this), lp(dp(8), 1))
        }
        var day = existing?.date ?: t.date.plusDays(30)
        val dateChip = chip(L("Expected by {0}", date(day))) {}
        clickable(dateChip) {
            android.app.DatePickerDialog(this, { _, y, m, d -> day = LocalDate.of(y, m + 1, d); dateChip.text = L("Expected by {0}", date(day)) },
                day.year, day.monthValue - 1, day.dayOfMonth).show()
        }
        val hint = EditText(this).apply { this.hint = L("From whom / name in the booking (optional)"); setSingleLine(); setText(existing?.hint ?: "") }
        box.addView(text(L("{0} · {1} on {2}", Keys.display(t), money(t.amount, true), date(t.date)), 14f, SUB))
        box.addView(amount); box.addView(quick); box.addView(dateChip, lp(ViewGroup.LayoutParams.WRAP_CONTENT)); box.addView(hint)
        box.addView(text(L("The part you get back stays out of the Spielraum, and so does the money when it comes. The rest counts as spending. ") +
            L("Money that comes back is matched automatically when one booking fits (±15 %); several bookings can be matched by hand. ") +
            L("If less comes back, close it: the missing part then counts."), 12.5f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        AlertDialog.Builder(this).setTitle(L("Expect money back")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L("Save")) { _, _ ->
                val a = Text.cents(amount.text.toString())?.let { abs(it) }?.coerceAtMost(abs(t.amount))
                if (a == null || a == 0L) { Ui.message(this, L("Expect money back"), L("Please enter the amount you expect back.")); return@setPositiveButton }
                val p = (existing ?: Planned("rf:${t.id}", L("Back: {0}", Keys.display(t)), a, day, t.date, origin = t.id, category = s.cat.of(t)))
                    .copy(amount = a, date = day, hint = hint.text.toString().trim())
                write { store.savePlan(p); AppLog.i("money expected back (${if (a == abs(t.amount)) "full" else "part"})") }
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    // ---------------------------------------------------------------- set aside (reserve) and deficit

    /** a booking of money that came in, which is not salary, a transfer or money back */
    private fun isAsideCandidate(s: State, t: Tx): Boolean {
        if (t.amount < Reserves.MIN_OFFER) return false
        val c = s.cat.of(t)
        if (c == Categories.TRANSFER || c == Categories.REIMBURSEMENT || c == Categories.TAX_REFUND) return false
        if (s.treat.of(t) != Treat.COUNT || t.id in s.fc.countedPart || s.planOf.containsKey(t.id)) return false
        if (s.reserves.any { it.tx == t.id } || s.pots.any { p -> p.adds.any { it.tx == t.id } }) return false
        return s.recs.none { it.status == RecStatus.CONFIRMED && Recurring.matches(t, it) }
    }

    private fun asideCandidates(s: State): List<Tx> = s.txs.filter { isAsideCandidate(s, it) }

    private fun editText(hint: String, value: String, number: Boolean = false) = EditText(this).apply {
        this.hint = hint; setText(value); setSingleLine()
        inputType = if (number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }
    private fun eur(c: Long) = "%.2f".format(Locale.GERMANY, c / 100.0)

    /** "Plan this money…": put all or a part of an incoming booking aside, so it does not raise the Spielraum */
    private fun planMoney(s: State, t: Tx) {
        val existing = s.reserves.firstOrNull { it.tx == t.id }
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text(L("{0} · {1} on {2}\n\nMoney put aside stays in your balance, but not in the Spielraum — as if it were not there. ", Keys.display(t), money(t.amount, true), date(t.date)) +
            L("Release parts of it later, whenever you want to use them."), 13f, SUB))
        val amount = editText(L("Put aside (€), at most {0}", money(t.amount)), eur(existing?.amount ?: t.amount), true)
        val name = editText(L("What for / from whom"), existing?.name ?: Keys.display(t))
        val note = editText(L("Note (optional)"), existing?.note ?: "")
        box.addView(amount); box.addView(name); box.addView(note)
        val b = AlertDialog.Builder(this).setTitle(if (existing != null) L("Change the money put aside") else L("Plan this money")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(if (existing != null) L("Save") else L("Put aside")) { _, _ ->
                val a = Text.cents(amount.text.toString())?.let { abs(it) }
                if (a == null || a == 0L || a > t.amount) { Ui.message(this, L("Plan this money"), L("Please enter an amount up to {0}.", money(t.amount))); return@setPositiveButton }
                val r = (existing ?: Reserve("r" + System.currentTimeMillis().toString(36), "", a, t.date, t.id)).copy(
                    amount = a, name = name.text.toString().trim().ifEmpty { Keys.display(t) }, note = note.text.toString().trim())
                write { store.setSetting(Reserves.key(r.id), Reserves.value(r)); AppLog.i("money put aside") }
            }
            .setNegativeButton(L("Cancel"), null)
        b.setNeutralButton(if (existing != null) L("Count it again") else L("Count as income")) { _, _ ->
            write {
                if (existing != null) store.setSetting(Reserves.key(existing.id), null) else store.setSetting(Reserves.SKIP + t.id, "1")
            }
        }
        b.show()
    }

    // ---------------------------------------------------------------- pots (core/Pots.kt; the same as pwa/src/ui/pots.tsx)

    private class PotNow(val pot: Pot, val rows: List<PotRow>, val cur: PotRow?, val balance: Long, val funded: Long, val over: Boolean, val cycleStart: LocalDate)

    private fun potNow(s: State, p: Pot): PotNow {
        val rows = s.potRows[p.id] ?: emptyList()
        val last = rows.lastOrNull()
        return PotNow(p, rows, rows.firstOrNull { it.start == s.fc.cycle.start }, last?.balance ?: p.initial, last?.funded ?: p.initial,
            p.date != null && p.date.isBefore(s.fc.cycle.start), s.fc.cycle.start)
    }

    private fun plainCat(c: String) = Categories.byId[c]?.let { L(it.name) } ?: c
    private fun toast(msg: String) = runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    private fun noteView(t: String) = text(t, 13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) }
    private fun shortMonth(d: LocalDate) = d.plusDays(14).month.getDisplayName(TextStyle.SHORT, I18n.locale)

    /** a dialog that stays open while [onOk] returns false (fields marked red with their error) */
    private fun keepOpen(b: AlertDialog.Builder, ok: String, onOk: () -> Boolean): AlertDialog {
        b.setPositiveButton(ok, null)
        val d = b.create()
        d.setOnShowListener { d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { if (onOk()) d.dismiss() } }
        d.show()
        return d
    }

    /** a required amount field: the cents, or null with the field marked */
    private fun needAmount(e: EditText): Long? {
        val v = e.text.toString().trim()
        val c = Text.cents(v)
        if (c == null) e.error = if (v.isEmpty()) L("Please enter an amount.") else L("Please enter an amount like 12,50.")
        return c?.let { abs(it) }
    }

    /** one line about where the pot stands */
    private fun potStatus(n: PotNow): String {
        val p = n.pot; val dep = n.cur?.deposit ?: 0
        if (p.closed != null) return L("closed on {0}", date(p.closed))
        if (n.over) return if (n.balance > 0) L("goal over · {0} left, you can close it", money(n.balance)) else L("goal over · used up, you can close it")
        if (p.from != null) return if (n.balance < 0) (if (p.from.isNotEmpty()) L("overrun of {0} · made up by {1}", Categories.name(p.from), date(p.date ?: n.cycleStart))
            else L("deficit · made up by {0}", date(p.date ?: n.cycleStart))) else L("made up · closes by itself")
        if (p.date != null && p.goal != null) {
            val adv = if (n.balance < 0) L(" · {0} advanced", money(-n.balance)) else ""
            return L("until {0} · {1} this cycle{2}{3}", date(p.date), money(dep), if (n.cur?.fixed == true) L(" (set by you)") else "", adv)
        }
        return if (dep > 0) L("{0} per cycle", money(dep)) else L("no regular deposit")
    }

    private fun potsTab(s: State) {
        val col = scroll()
        val fc = s.fc
        val active = s.pots.filter { it.closed == null }
        // closed balancing pots are of no interest after a month
        val closed = s.pots.filter { it.closed != null && !(it.from != null && it.closed.isBefore(fc.today.minusDays(30))) }
        col.addView(section(L("Pots")))
        if (active.isNotEmpty() && s.recs.any { it.status == RecStatus.CONFIRMED && it.sign < 0 && it.category == Categories.TRANSFER } && fc.transfers < 0)
            col.addView(noteView(L("Do you save for a pot by standing order onto a savings account? Then let that account count in the Spielraum (⋮ → Accounts & balances), otherwise the money is taken off twice: as a transfer and as a deposit.")))
        if (active.isEmpty()) col.addView(noteView(L("A pot saves up for something — a holiday, a bike, presents — or keeps money you put aside, e.g. a gift. Its deposits come out of the Spielraum bit by bit; what you pay from it does not.")))
        for (p in active) {
            val n = potNow(s, p)
            val c = card()
            c.addView(row("💰 " + p.name, if (p.goal != null) L("{0} of {1}", money(n.funded), money(p.goal)) else money(n.balance), bold = true))
            if (p.goal != null) c.addView(progress(maxOf(0L, n.funded), p.goal, ACCENT))
            c.addView(text(potStatus(n), 13f, SUB))
            clickable(c) { open(Page.Pot(p.id)) }
            col.addView(c)
        }
        col.addView(button(L("＋ New pot")) { potWizard(s, null) }, lp().apply { setMargins(dp(16), dp(8), dp(16), dp(4)) })
        if (fc.potDeposits > 0) col.addView(noteView(L("Into pots this cycle: {0} — out of the Spielraum.", money(fc.potDeposits))))
        if (closed.isNotEmpty()) {
            col.addView(section(L("Closed")))
            val c = card()
            closed.forEachIndexed { i, p ->
                if (i > 0) c.addView(divider())
                val n = potNow(s, p)
                val r = row("💰 " + p.name, money(n.balance), SUB, sub = potStatus(n))
                clickable(r) { open(Page.Pot(p.id)) }
                c.addView(r)
            }
            col.addView(c)
        }
    }

    private fun potPage(s: State, id: String) {
        val p = s.pots.firstOrNull { it.id == id }
        if (p == null) { page(L("Pot")).addView(noteView(L("This pot is gone."))); return }
        val col = page("💰 " + p.name)
        val fc = s.fc
        val n = potNow(s, p)
        val counted = fc.accounts.map { it.id }.toSet()
        val paid = s.txs.filter { it.account in counted && s.cat.of(it) == p.cat }
        val ahead = if (p.closed != null) emptyList() else Pots.ahead(p, n.funded, n.balance, fc.cycle.start)
        val overflows = n.rows.filter { it.overflow > 0 }
        val bars = n.rows.takeLast(6).map { PotChart.Bar(shortMonth(it.start), it.balance, it.start == fc.cycle.start) } +
            ahead.map { (st, bal, goal) -> PotChart.Bar((if (goal) "🎯" else "") + shortMonth(st), bal, ahead = true) }
        val dep = n.cur?.deposit ?: 0
        val c = card()
        if (p.goal != null) {
            c.addView(row(if (p.from != null) L("Made up") else L("Saved"), L("{0} of {1}", money(n.funded), money(p.goal)), bold = true))
            c.addView(progress(maxOf(0L, n.funded), p.goal, ACCENT))
            c.addView(row(if (n.balance < 0) L("Advanced") else L("In the pot"), money(abs(n.balance)),
                sub = if (n.balance < 0) L("paid ahead from the pot; the deposits until {0} make it up", date(p.date ?: fc.cycle.end))
                    else if (n.funded > n.balance) L("{0} paid from it so far", money(n.funded - n.balance)) else null))
        } else c.addView(row(L("In the pot"), money(n.balance), bold = true))
        c.addView(text(potStatus(n), 13f, SUB))
        if (p.closed == null && !((p.advance ?: 0L) != 0L && n.cur?.start == p.created))
            actionRow(c, L("This cycle: {0} into the pot", money(dep)), if (n.cur?.fixed == true) L("set by you · tap to change")
                else if (p.date != null) L("automatic: what is missing, spread over the cycles left · tap to change for this cycle") else L("tap to change for this cycle")) { potDepositDialog(p, n) }
        if (p.closed == null && n.over) c.addView(button(L("Close the pot")) { closePot(s, p, n.balance) }, lp().apply { setMargins(0, dp(8), 0, 0) })
        col.addView(c)
        if (bars.size >= 2) {
            val cc = card()
            cc.addView(PotChart(this).apply { this.bars = bars })
            cc.addView(text((if (ahead.isNotEmpty()) L("In the pot at the end of each cycle, with the look ahead to the goal (🎯).") else L("In the pot at the end of each cycle.")) +
                (if (n.balance < 0) " " + L("Below zero: paid ahead; the next deposits make it up.") else ""), 12f, SUB))
            col.addView(cc)
        }
        if (overflows.isNotEmpty()) {
            val oc = card()
            for (r in overflows) oc.addView(row(L("More than in the pot · {0}", shortMonth(r.start)), money(-r.overflow, true), RED,
                sub = L("spent beyond what the pot could pay: counts in the Spielraum of that cycle")))
            col.addView(oc)
        }
        if (p.closed == null) {
            val a = card()
            if (p.from == null) actionRow(a, L("＋ Pay a booking from the pot"), L("e.g. the flight or the hotel; it then does not count in the Spielraum")) { open(Page.PotAdd(p.id)) }
            actionRow(a, L("＋ Put money in"), L("from this cycle’s Spielraum")) { potMoneyDialog(s, p, true, 0) }
            if (n.balance > 0) actionRow(a, L("Take money out"), L("into this cycle’s Spielraum")) { potMoneyDialog(s, p, false, n.balance) }
            actionRow(a, L("Edit…"), if (p.goal != null) L("goal {0}{1}", money(p.goal), p.date?.let { L(" on {0}", date(it)) } ?: "") else L("name, goal, date")) { potEdit(s, p) }
            if (!n.over) actionRow(a, L("Close the pot"), if (n.balance > 0) L("{0} go back into the Spielraum", money(n.balance))
                else if (n.balance < 0) L("the {0} advanced come out of this cycle’s Spielraum", money(-n.balance)) else L("nothing left in it")) { closePot(s, p, n.balance) }
            col.addView(a)
        }
        txList(col, s, L("Paid from the pot"), paid)
        if (paid.isEmpty()) col.addView(noteView(L("Nothing paid from it yet. Open a booking and choose “Pay from a pot”, or book into the category of the pot.")))
        if (p.adds.isNotEmpty() || p.outs.isNotEmpty()) {
            col.addView(section(L("Put in and taken out")))
            val m = card()
            for (ad in p.adds) {
                val t = if (ad.tx.isNotEmpty()) s.data.txs.firstOrNull { it.id == ad.tx } else null
                val r = row(if (t != null) L("From {0}", Keys.display(t)) else L("Put in"), money(ad.amount, true), GREEN, sub = date(ad.date))
                if (t != null) clickable(r) { open(Page.Booking(t.id)) }
                m.addView(r)
            }
            for (o in p.outs) m.addView(row(L("Taken out"), money(-o.amount, true), RED, sub = date(o.date)))
            col.addView(m)
        }
        if (p.closed != null) {
            val d = card()
            d.addView(button(L("Delete the pot"), filled = false) {
                AlertDialog.Builder(this).setTitle(L("Delete {0}?", p.name)).setMessage(L("The pot goes; its bookings stay and count in the Spielraum again."))
                    .setPositiveButton(L("Delete")) { _, _ -> pages.removeAt(pages.size - 1); write { store.setSetting(Pots.key(p.id), null); AppLog.i("pot deleted") } }
                    .setNegativeButton(L("Cancel"), null).show()
            }, lp())
            col.addView(d)
        }
    }

    /** pick a booking to pay from the pot */
    private fun potAddPage(s: State, id: String) {
        val p = s.pots.firstOrNull { it.id == id } ?: run { pages.removeAt(pages.size - 1); render(); return }
        val col = page(L("Pay from {0}", p.name))
        col.addView(noteView(L("Tap a booking to pay it from the pot {0}: it then does not count in the Spielraum.", p.name)))
        val counted = s.fc.accounts.map { it.id }.toSet()
        val cand = s.txs.filter { it.account in counted && it.amount < 0 && s.cat.of(it) != p.cat && s.cat.of(it) !in Categories.notSpending }.take(400)
        searchableTxList(col, s, L("Search name, purpose, amount"), L("Nothing to add."), { q ->
            if (q.isEmpty()) cand else cand.filter { Search.matches(it, q, Categories.name(s.cat.of(it))) }
        }, { t -> "${date(t.date)} · ${Categories.name(s.cat.of(t))}" }) { t -> write { store.setTxCategory(t.id, p.cat) }; toast(L("Paid from {0}", p.name)) }
    }

    /** change a pot: name, goal, date or deposit per cycle */
    private fun potEdit(s: State, p: Pot) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text(L("With a date the deposit is automatic: what is missing, spread over the cycles until then. Without a date you put a fixed amount in each cycle until the goal is reached.") +
            (if (p.date != null && !p.date.isAfter(s.fc.cycle.end)) "\n\n" + L("The date is in this cycle: raising the goal now comes out of this cycle’s Spielraum at once. To spread it, move the date later.") else ""), 13f, SUB))
        val name = editText(L("What for, e.g. Holiday"), p.name)
        val goal = editText(L("Goal (€)"), p.goal?.let { eur(it) } ?: "", true)
        var day: LocalDate? = p.date
        val dateC = text("", 15f, ACCENT).apply { setPadding(0, dp(12), 0, dp(12)) }
        val monthly = editText(L("Without a date: per cycle (€)"), p.monthly?.let { eur(it) } ?: "", true)
        fun show() { dateC.text = day?.let { L("By {0}", date(it)) } ?: L("By when (empty: not fixed yet)"); monthly.visibility = if (day == null) View.VISIBLE else View.GONE }
        clickable(dateC) {
            val d0 = day ?: s.fc.cycle.end.plusMonths(6)
            android.app.DatePickerDialog(this, { _, y, m, dd -> day = LocalDate.of(y, m + 1, dd); show() }, d0.year, d0.monthValue - 1, d0.dayOfMonth).apply {
                setButton(android.content.DialogInterface.BUTTON_NEUTRAL, L("No date")) { _, _ -> day = null; show() }
            }.show()
        }
        show()
        box.addView(name); box.addView(goal); box.addView(dateC); box.addView(monthly)
        keepOpen(AlertDialog.Builder(this).setTitle(L("Edit {0}", p.name)).setView(ScrollView(this).apply { addView(box) }).setNegativeButton(L("Cancel"), null), L("Save")) {
            if (name.text.isBlank()) { name.error = L("Please fill in."); return@keepOpen false }
            val g = needAmount(goal) ?: return@keepOpen false
            val m = if (day == null) {
                if (monthly.text.isBlank()) { monthly.error = L("Without a date, choose how much goes in per cycle."); return@keepOpen false }
                needAmount(monthly) ?: return@keepOpen false
            } else null
            write { store.setSetting(Pots.key(p.id), Pots.value(p.copy(name = name.text.toString().trim(), goal = g, date = day, monthly = m))) }
            true
        }
    }

    /** a balancing pot (from = the budget's category) or a deficit pot (from = "") */
    private class PotPreset(val name: String, val goal: Long, val from: String)

    /** the wizard for a new pot: what for and how much → is the date fixed? → per cycle (live) → create */
    private fun potWizard(s: State, preset: PotPreset?, done: ((Pot) -> Unit)? = null) {
        val fc = s.fc
        // balancing an overrun: the deposits start with the next cycle (this one is relieved)
        val start = if (!preset?.from.isNullOrEmpty()) fc.cycle.start.plusMonths(1) else fc.cycle.start
        var step = if (preset != null) 1 else 0
        val first = step
        var fixed: Boolean? = if (preset != null) true else null
        var date0 = fc.cycle.end.plusMonths(if (preset != null) 1 else 6)
        val name = editText(L("e.g. Holiday, bike, emergency fund"), preset?.name ?: "")
        val amount = editText("2000", preset?.let { eur(it.goal) } ?: "", true)
        var monthly = preset?.let { maxOf(1000L, (it.goal / 2 + 999) / 1000 * 1000) } ?: 0L
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val err = text("", 13f, RED)
        var dlgRef: AlertDialog? = null
        fun goal() = Text.cents(amount.text.toString())?.let { abs(it) } ?: 0L
        fun maxMonthly() = maxOf(100000L, (goal() + 299) / 300 * 100)
        fun per() = if (fixed == true && goal() > 0) Pots.perCycleFor(goal(), start, date0) else 0L
        fun months(): Int? = if (fixed == true) Pots.cyclesUntil(start, date0) + 1 else Pots.monthsToGoal(goal(), 0, monthly)
        fun reach() = months()?.let { if (fixed != true && it > 0) start.plusMonths((it - 1).toLong()) else null }
        fun cycles(n: Int) = L(" · {0} cycle{1} until {2}", n, if (n == 1) "" else "s", date(date0))
        fun build() {
            box.removeAllViews()
            if (preset == null) box.addView(text(L("Step {0} of 3", step + 1), 12.5f, SUB))
            when (step) {
                0 -> {
                    box.addView(text(L("I save for …"), 13f, SUB)); box.addView(name)
                    box.addView(text(L("Amount (€)"), 13f, SUB)); box.addView(amount)
                }
                1 -> {
                    val g = goal()
                    box.addView(text(if (preset != null) (if (preset.from.isNotEmpty()) L("{0}: make up {1} by when?", Categories.name(preset.from), money(g)) else L("Deficit: make up {0} by when?", money(g)))
                        else L("When will you spend the {0}?", money(g)), 15f, TEXT, true))
                    if (preset != null) box.addView(text(if (preset.from.isNotEmpty()) L("A balancing pot pays the overrun now, so this cycle’s Spielraum is not hit; from the next cycle on you pay it back. If a corrected booking makes the overrun smaller, the pot follows; it closes by itself when done.")
                        else L("Each cycle a deposit goes into this pot until the deficit is made up; it closes by itself when done."), 12.5f, SUB))
                    val seg = hbox().apply { setPadding(0, dp(8), 0, dp(8)) }
                    val a = chip((if (fixed == true) "● " else "○ ") + (if (preset != null) L("By a date") else L("Date is fixed"))) { fixed = true; build() }
                    val b = chip((if (fixed == false) "● " else "○ ") + (if (preset != null) L("Amount per cycle") else L("Not fixed yet"))) { fixed = false; build() }
                    seg.addView(a, lp(0, weight = 1f)); seg.addView(b, lp(0, weight = 1f).apply { setMargins(dp(8), 0, 0, 0) })
                    box.addView(seg)
                    if (fixed == true) {
                        val h = hbox()
                        h.addView(chip("◀") { val d = date0.minusMonths(1); if (d.isAfter(fc.today)) { date0 = d; build() } })
                        val dt = text(date(date0), 15f, ACCENT, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10)) }
                        clickable(dt) { android.app.DatePickerDialog(this, { _, y, m, dd -> date0 = LocalDate.of(y, m + 1, dd); build() }, date0.year, date0.monthValue - 1, date0.dayOfMonth).show() }
                        h.addView(dt, lp(0, weight = 1f))
                        h.addView(chip("▶") { date0 = date0.plusMonths(1); build() })
                        box.addView(h)
                        box.addView(text(L("{0} per cycle", money(per())) + cycles(months() ?: 1), 15f, TEXT, true).apply { setPadding(0, dp(8), 0, 0) })
                    } else if (fixed == false) {
                        box.addView(text(L("Put aside per cycle"), 13f, SUB))
                        val res = text("", 15f, TEXT, true)
                        fun showRes() { res.text = L("{0} per cycle", money(monthly)) + (reach()?.let { L(" · goal reached in {0} ({1} cycles)", monthName(it), months()) } ?: "") }
                        val steps = (maxMonthly() / 1000).toInt()
                        box.addView(android.widget.SeekBar(this).apply {
                            max = steps - 1; progress = ((monthly / 1000).toInt() - 1).coerceIn(0, steps - 1)
                            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                                override fun onProgressChanged(sb: android.widget.SeekBar, v: Int, user: Boolean) { monthly = (v + 1) * 1000L; showRes() }
                                override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
                                override fun onStopTrackingTouch(sb: android.widget.SeekBar) {}
                            })
                        }, lp().apply { setMargins(0, dp(8), 0, dp(8)) })
                        showRes()
                        box.addView(res)
                    }
                }
                else -> {
                    val g = goal()
                    box.addView(text("💰 " + name.text.toString().trim(), 18f, TEXT, true))
                    box.addView(text(if (fixed == true) L("{0} by {1} · {2} per cycle, automatic", money(g), date(date0), money(per()))
                        else L("{0} · {1} per cycle · reached about {2}", money(g), money(monthly), reach()?.let { monthName(it) } ?: "–"), 14f, SUB).apply { setPadding(0, dp(6), 0, dp(6)) })
                    box.addView(text(if (preset != null) L("This cycle’s Spielraum is relieved by the overrun; from the next cycle on the deposits pay it back. You can change a single cycle’s deposit at any time.")
                        else L("The deposits come out of the Spielraum each cycle. What you pay from the pot does not count in it: open a booking and choose “Pay from a pot”. You can change the deposit for a single cycle at any time."), 12.5f, SUB))
                }
            }
            err.text = ""
            box.addView(err)
            dlgRef?.let { dlg ->
                dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.text = if (step == 2) L("Create") else L("Next")
                dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.text = if (step == first) L("Cancel") else L("Back")
                dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !(step == 1 && fixed == null)
            }
        }
        build()
        val dlg = AlertDialog.Builder(this).setTitle(L("New pot")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L("Next"), null).setNegativeButton(L("Cancel"), null).create()
        dlgRef = dlg
        dlg.setOnShowListener {
            build()
            dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { if (step == first) dlg.dismiss() else { step--; build() } }
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                when (step) {
                    0 -> {
                        if (name.text.isBlank()) { err.text = L("Please fill in what you save for."); name.error = err.text; return@setOnClickListener }
                        if (goal() <= 0) { err.text = L("Please enter an amount like 2000."); amount.error = err.text; return@setOnClickListener }
                        if (monthly == 0L) monthly = minOf(maxMonthly(), maxOf(1000L, (goal() / 12 + 999) / 1000 * 1000))
                        step = 1; build()
                    }
                    1 -> {
                        if (fixed == true && !date0.isAfter(fc.today)) { err.text = L("Please choose a day in the future."); return@setOnClickListener }
                        step = 2; build()
                    }
                    else -> {
                        dlg.dismiss()
                        val nm = name.text.toString().trim()
                        val id = Categories.newId("pot $nm")
                        val np = Pot(id, nm, id, goal(), if (fixed == true) date0 else null, if (fixed == true) null else monthly, fc.cycle.start, null, 0,
                            dep = if (!preset?.from.isNullOrEmpty()) mapOf(fc.cycle.start to 0L) else emptyMap(),
                            advance = preset?.goal, from = preset?.from, cap = preset?.goal)
                        pages.add(Page.Pot(id))
                        write { store.setSetting("cat:$id", "💰|$nm"); store.setSetting(Pots.key(id), Pots.value(np)); AppLog.i("pot created") }
                        done?.invoke(np)
                    }
                }
            }
        }
        dlg.show()
    }

    private fun potDepositDialog(p: Pot, n: PotNow) {
        val start = n.cycleStart
        Ui.askAmount(this, L("{0}: this cycle", p.name), n.cur?.deposit ?: 0,
            (if (p.date != null) L("Only for this cycle. The next cycles adjust by themselves: less now means a bit more later, so the goal is still reached.") else L("Only for this cycle.")) +
                "\n\n" + L("Into the pot this cycle (€)"),
            neutral = if (n.cur?.fixed == true) L("Automatic again") to { write { store.setSetting(Pots.key(p.id), Pots.value(p.copy(dep = p.dep - start))) } } else null) { c ->
            write { store.setSetting(Pots.key(p.id), Pots.value(p.copy(dep = p.dep + (start to abs(c))))) }
        }
    }

    private fun potMoneyDialog(s: State, p: Pot, into: Boolean, max: Long) {
        Ui.askAmount(this, if (into) L("Put money into {0}", p.name) else L("Take money out of {0}", p.name), null,
            if (into) L("It comes out of this cycle’s Spielraum, once.") else L("Up to {0}. It goes into this cycle’s Spielraum.", money(max))) { c ->
            val a = abs(c)
            if (a == 0L) return@askAmount
            if (!into && a > max) { Ui.message(this, L("Take money out of {0}", p.name), L("At most {0}.", money(max))); return@askAmount }
            val today = s.fc.today
            val np = if (into) p.copy(adds = p.adds + PotAdd(today, a, "")) else p.copy(outs = p.outs + PotOut(today, a))
            write { store.setSetting(Pots.key(p.id), Pots.value(np)) }
        }
    }

    private fun closePot(s: State, p: Pot, balance: Long) {
        val msg = if (balance > 0) L("{0} are left: they go back into this cycle’s Spielraum (like income). The bookings paid from it stay paid from it.", money(balance))
            else if (balance < 0) L("{0} were advanced and not saved yet: they come out of this cycle’s Spielraum. The bookings paid from it stay paid from it.", money(-balance))
            else L("The bookings paid from it stay paid from it.")
        AlertDialog.Builder(this).setTitle(L("Close {0}?", p.name)).setMessage(msg)
            .setPositiveButton(L("Close the pot")) { _, _ ->
                val today = s.fc.today
                val np = if (balance > 0) p.copy(outs = p.outs + PotOut(today, balance)) else if (balance < 0) p.copy(adds = p.adds + PotAdd(today, -balance, "")) else p
                write { store.setSetting(Pots.key(p.id), Pots.value(np.copy(closed = today))); AppLog.i("pot closed") }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    /** budget page: make an overrun of this cycle up later — a balancing pot pays it now, the next cycles pay it back */
    private fun balanceOverrun(s: State, cat: String, over: Long) {
        potWizard(s, PotPreset(L("Make up {0}", plainCat(cat)), over, cat)) { toast(L("{0} are made up later", money(over))) }
    }

    /** booking page: pay a spending from a pot (or not any more) */
    private fun payFromPot(s: State, t: Tx) {
        val inPot = s.pots.firstOrNull { it.cat == s.cat.of(t) }
        if (inPot != null) {
            AlertDialog.Builder(this).setTitle(L("Paid from {0}", inPot.name)).setMessage(L("Take it out of the pot? It then counts in the Spielraum again, in its own category."))
                .setPositiveButton(L("Take out of the pot")) { _, _ -> write { store.setTxCategory(t.id, null) } }
                .setNegativeButton(L("Cancel"), null).show()
            return
        }
        val pots = s.pots.filter { it.closed == null }
        AlertDialog.Builder(this).setTitle(L("Pay from which pot?"))
            .setItems((pots.map { "💰 ${it.name}" } + L("＋ New pot…")).toTypedArray()) { _, i ->
                if (i < pots.size) write { store.setTxCategory(t.id, pots[i].cat) }
                else potWizard(s, null) { np -> pages.remove(Page.Pot(np.id)); write { store.setTxCategory(t.id, np.cat) } }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    /** booking page: put (a part of) an income into a pot, so it does not raise the Spielraum; [offer]: asked from
     *  the overview, with "count as income" to stop asking */
    private fun incomeToPot(s: State, t: Tx, offer: Boolean = false) {
        val holding = s.pots.firstOrNull { p -> p.adds.any { it.tx == t.id } }
        if (holding != null) { incomeToPotAmount(holding, t); return }
        val pots = s.pots.filter { it.closed == null }
        val items = pots.map { "💰 ${it.name}" } + L("＋ New pot…") + (if (offer) listOf(L("Count as income")) else emptyList())
        AlertDialog.Builder(this).setTitle(L("Into which pot?"))
            .setItems(items.toTypedArray()) { _, i ->
                when {
                    i < pots.size -> incomeToPotAmount(pots[i], t)
                    i == pots.size -> potWizard(s, null) { np -> pages.remove(Page.Pot(np.id)); incomeToPotAmount(np, t) }
                    else -> write { store.setSetting(Reserves.SKIP + t.id, "1") }
                }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    private fun incomeToPotAmount(p: Pot, t: Tx) {
        val prev = p.adds.firstOrNull { it.tx == t.id }
        Ui.askAmount(this, L("Into {0}", p.name), prev?.amount ?: t.amount, L("of {0} — the rest counts as income of this cycle", money(t.amount)),
            neutral = if (prev != null) L("Take it out again") to { write { store.setSetting(Pots.key(p.id), Pots.value(p.copy(adds = p.adds.filter { it.tx != t.id }))) } } else null) { c ->
            val a = abs(c)
            if (a == 0L || a > t.amount) { Ui.message(this, L("Into {0}", p.name), L("At most {0}.", money(t.amount))); return@askAmount }
            write {
                // the pot as stored now (it may just have been created)
                val cur = Pots.parse(store.settings()).firstOrNull { it.id == p.id } ?: p
                store.setSetting(Pots.key(p.id), Pots.value(cur.copy(adds = cur.adds.filter { it.tx != t.id } + PotAdd(t.date, a, t.id))))
            }
        }
    }

    /** the rows on a booking page */
    private fun potRows(c: LinearLayout, s: State, t: Tx) {
        val inPot = s.pots.firstOrNull { it.cat == s.cat.of(t) }
        if (t.amount < 0) {
            if (inPot != null) actionRow(c, L("💰 Paid from {0}", inPot.name), L("not in the Spielraum · tap to take it out of the pot")) { payFromPot(s, t) }
            else actionRow(c, L("💰 Pay from a pot…"), L("e.g. holiday: it then does not count in the Spielraum")) { payFromPot(s, t) }
            return
        }
        val holding = s.pots.firstOrNull { p -> p.adds.any { it.tx == t.id } }
        val a = holding?.adds?.firstOrNull { it.tx == t.id }
        if (holding != null && a != null) actionRow(c, L("💰 {0} in {1}", money(a.amount), holding.name), L("not in the Spielraum · tap to change")) { incomeToPot(s, t) }
        else actionRow(c, L("💰 Put into a pot…"), L("e.g. a gift: it does not raise this cycle’s Spielraum")) { incomeToPot(s, t) }
    }

    private fun deficitNets(s: State): List<CycleNet> {
        val fc = s.fc
        val aside = Reserves.asideByTx(s.reserves)
        return Deficit.cycleNets(fc.cycle, s.data.txs, s.settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1, LocalDate.of(fc.today.year, 1, 1), fc.asOf,
            compute = { d, c -> Forecaster.compute(d, c, s.accounts, s.data.txs, s.recs, emptyMap(), s.cat::of, s.treat::of, s.data.plans, aside = aside) },
            potsIn = { c -> Pots.spendingIn(s.pots, s.potRows, c.start) })
    }

    /** overview card: money set aside and the result of the year */
    private fun reserveCard(col: LinearLayout, s: State) {
        val total = Reserves.total(s.reserves)
        val nets = deficitNets(s)
        val done = nets.filter { !it.running }
        val cum = Deficit.cumulative(nets)
        val fc = s.fc
        if (total == 0L && fc.setAside == 0L && fc.plannedOpenAside == 0L && done.isEmpty() && s.deficitPlans.isEmpty()) return
        col.addView(section(L("Set aside & deficit")))
        val c = card()
        val a = row(L("💰 Set aside"), money(total), sub = if (total == 0L) L("nothing put aside — gifts and one-off money can wait here")
            else L("not in the Spielraum") + (if (fc.reserveReleased != 0L) L(" · {0} released this cycle", money(fc.reserveReleased)) else "") +
                (if (fc.plannedOpenAside != 0L) L(" · {0} expected", money(fc.plannedOpenAside)) else ""))
        clickable(a) { open(Page.Reserve) }
        c.addView(a)
        if (done.isNotEmpty()) {
            val r = row(L("📉 Result this year"), money(cum, true), if (cum < 0) RED else GREEN, sub = L("{0} complete cycle{1} · income against spending", done.size, if (done.size == 1) "" else "s"))
            clickable(r) { open(Page.DeficitPage) }
            c.addView(r)
        }
        if (fc.deficitRepay != 0L) {
            val r = row(L("Deficit repayment"), money(fc.deficitRepay, true), RED, sub = L("part of this cycle's Spielraum goes to pay the deficit back"))
            clickable(r) { open(Page.DeficitPage) }
            c.addView(r)
        }
        col.addView(c)
    }

    private fun reservePage(s: State) {
        val col = page(L("Set aside"))
        val fc = s.fc
        val total = Reserves.total(s.reserves)
        val top = card()
        top.addView(text(L("Put aside virtually"), 14f, SUB))
        top.addView(text(money(total), 28f, TEXT, true))
        top.addView(text((if (total == 0L) L("Nothing yet. ") else L("Still in your balance, but not part of the Spielraum. ")) +
            L("Gifts and one-off money can wait here, so a single big booking does not make a single month look rich."), 13.5f, SUB))
        if (fc.setAside > 0) top.addView(row(L("Put aside from this cycle's bookings"), money(fc.setAside), SUB))
        if (fc.reserveReleased > 0) top.addView(row(L("Released into this cycle"), money(fc.reserveReleased, true), GREEN, sub = L("raises this cycle's Spielraum")))
        col.addView(top)
        val byId = s.data.txs.associateBy { it.id }
        if (s.reserves.isNotEmpty()) {
            col.addView(section(L("Your reserves ({0})", s.reserves.size)))
            val c = card()
            s.reserves.forEachIndexed { i, r ->
                if (i > 0) c.addView(divider())
                val t = byId[r.tx]
                val row = row("💰 ${r.name}", money(r.left), if (r.left > 0) TEXT else SUB,
                    sub = L("{0} put aside on {1}", money(r.amount), date(r.date)) + (if (r.released > 0) L(" · {0} released", money(r.released)) else "") +
                        (t?.let { L(" · from {0}", Keys.display(it)) } ?: "") + (if (r.note.isNotBlank()) " · ${r.note}" else ""))
                clickable(row) { reserveOptions(s, r) }
                c.addView(row)
            }
            col.addView(c)
        }
        val planned = fc.plans.filter { it.plan.setAside && it.plan.amount > 0 && it.txs.isEmpty() }
        if (planned.isNotEmpty()) {
            col.addView(section(L("Expected, to be put aside")))
            val c = card()
            for (ps in planned) {
                val r = row("📅 ${ps.plan.name}", money(ps.plan.amount, true), GREEN, sub = L("due {0} · put aside automatically when it arrives", date(ps.plan.date)))
                clickable(r) { open(Page.Plan(ps.plan.id)) }
                c.addView(r)
            }
            col.addView(c)
        }
        val cands = asideCandidates(s).filter { !it.date.isBefore(fc.today.minusDays(120)) }.take(6)
        if (cands.isNotEmpty()) {
            col.addView(section(L("Money that came in")))
            val c = card()
            for (t in cands) {
                val r = row(Keys.display(t), money(t.amount, true), GREEN, sub = L("{0} · tap to put it aside", date(t.date)))
                clickable(r) { planMoney(s, t) }
                c.addView(r)
            }
            col.addView(c)
        }
        val a = card()
        actionRow(a, L("＋ Expect money to put aside"), L("e.g. a gift of 10.000 € that is coming: it will not raise the Spielraum")) { planForm(null) }
        actionRow(a, L("Result this year & deficit"), L("income against spending, and paying a deficit back")) { open(Page.DeficitPage) }
        col.addView(a)
    }

    private fun reserveOptions(s: State, r: Reserve) {
        val t = s.data.txs.firstOrNull { it.id == r.tx }
        val opts = listOf(L("Release into this cycle…"), L("Rename / note…")) + (if (t != null) listOf(L("Open the booking")) else emptyList()) + L("Count it as income again (delete)")
        AlertDialog.Builder(this).setTitle("💰 ${r.name}").setMessage(L("{0} of {1} still set aside.", money(r.left), money(r.amount)))
            .setItems(opts.toTypedArray()) { _, i ->
                val what = when { i == 0 -> "release"; i == 1 -> "rename"; t != null && i == 2 -> "open"; else -> "delete" }
                when (what) {
                    "release" -> {
                        if (r.left <= 0) { Ui.message(this, L("Release"), L("Nothing left to release.")); return@setItems }
                        Ui.askAmount(this, L("Release into this cycle"), r.left, L("Up to {0}. The amount raises this cycle's Spielraum (it is then money you may spend).", money(r.left))) { a ->
                            val amt = minOf(abs(a), r.left)
                            if (amt > 0) write { store.setSetting(Reserves.key(r.id), Reserves.value(r.copy(releases = r.releases + (s.fc.today to amt)))); AppLog.i("reserve released") }
                        }
                    }
                    "rename" -> {
                        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
                        val name = editText(L("Name"), r.name); val note = editText(L("Note"), r.note)
                        box.addView(name); box.addView(note)
                        AlertDialog.Builder(this).setTitle(L("Reserve")).setView(box).setPositiveButton("OK") { _, _ ->
                            write { store.setSetting(Reserves.key(r.id), Reserves.value(r.copy(name = name.text.toString().trim().ifEmpty { r.name }, note = note.text.toString().trim()))) }
                        }.setNegativeButton(L("Cancel"), null).show()
                    }
                    "open" -> open(Page.Booking(r.tx))
                    else -> AlertDialog.Builder(this).setTitle(L("Delete this reserve?"))
                        .setMessage(L("The {0} count as income of {1} again (in the cycle it came in).", money(r.amount), date(r.date)))
                        .setPositiveButton(L("Delete")) { _, _ -> write { store.setSetting(Reserves.key(r.id), null); if (r.tx.isNotEmpty()) store.setSetting(Reserves.SKIP + r.tx, "1") } }
                        .setNegativeButton(L("Cancel"), null).show()
                }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    private fun deficitPage(s: State) {
        val col = page(L("Result this year"))
        val fc = s.fc
        val nets = deficitNets(s)
        val done = nets.filter { !it.running }
        val run = nets.firstOrNull { it.running }
        val cum = Deficit.cumulative(nets); val defM = Deficit.deficitMonths(nets)
        val deficit = maxOf(0L, -cum)
        val startsNow = listOf(fc.cycle.start) + s.prevStarts
        val top = card()
        top.addView(text(L("Since 1 January · {0} complete cycle{1}", done.size, if (done.size == 1) "" else "s"), 14f, SUB))
        top.addView(text(money(cum, true), 28f, if (cum < 0) RED else GREEN, true))
        top.addView(text(if (done.isEmpty()) L("Not enough complete cycles yet.") else if (cum < 0)
            L("More spent than earned: a deficit of {0}", money(deficit)) + (if (defM > deficit) L(" (deficit cycles alone: {0}; the good ones made up {1})", money(defM), money(defM - deficit)) else "") + "."
            else L("More earned than spent so far — no deficit."), 13.5f, SUB))
        top.addView(text(L("Income against spending per cycle, without transfers and money expected back. Deposits into pots count as spending; what you pay from a pot does not."), 12f, SUB).apply { setPadding(0, dp(4), 0, 0) })
        col.addView(top)
        if (nets.isNotEmpty()) {
            col.addView(section(L("Result per cycle")))
            val c = card()
            c.addView(NetBarChart(this).apply { this.nets = nets; labels = nets.map { monthName(it.cycle.start) } })
            c.addView(text(L("Bars: result of the cycle · dashed line: running total · pale bar: the cycle that is still running."), 12f, SUB))
            col.addView(c)
            val t = card()
            t.addView(hbox().apply {
                addView(text(L("Cycle"), 12f, SUB, true), lp(0, weight = 1f))
                for (h in listOf(L("income"), L("spending"), L("result"))) addView(text(h, 12f, SUB, true).apply { gravity = Gravity.END }, lp(dp(84)))
            })
            for (n in nets) {
                val r = hbox().apply { setPadding(0, dp(6), 0, dp(6)) }
                val left = vbox()
                left.addView(text(monthName(n.cycle.start) + (if (n.running) L(" · running") else ""), 15f, TEXT))
                left.addView(text("${day(n.cycle.start)} – ${day(n.cycle.end)}", 12f, SUB))
                r.addView(left, lp(0, weight = 1f))
                r.addView(text(money(n.income), 13f, SUB).apply { gravity = Gravity.END }, lp(dp(84)))
                r.addView(text(money(n.spending), 13f, SUB).apply { gravity = Gravity.END }, lp(dp(84)))
                r.addView(text(money(n.net, true), 13f, amountColor(n.net), true).apply { gravity = Gravity.END }, lp(dp(84)))
                clickable(r) { showTx(null, n.cycle.start, n.cycle.end, monthName(n.cycle.start)) }
                t.addView(r)
            }
            t.addView(divider())
            t.addView(row(L("Total (complete cycles)"), money(cum, true), if (cum < 0) RED else GREEN, bold = true))
            col.addView(t)
        }
        if (run != null) col.addView(text(L("The running cycle so far: {0} (income {1}, spending {2}).", money(run.net, true), money(run.income), money(run.spending)), 12.5f, SUB).apply { setPadding(dp(16), dp(2), dp(16), 0) })

        // making a deficit up is a pot: each cycle pays a part into it until the deficit is made up
        col.addView(section(L("Make the deficit up")))
        val pc = card()
        val deficitPots = s.pots.filter { it.from == "" && it.closed == null }
        val deficitLeft = maxOf(0L, deficit - deficitPots.sumOf { it.goal ?: 0 })
        for (p in deficitPots) { val r = row("💰 " + p.name, money(p.goal ?: 0), sub = L("a pot · tap to open")); clickable(r) { open(Page.Pot(p.id)) }; pc.addView(r) }
        if (deficitPots.isEmpty()) pc.addView(text(if (deficit > 0) L("Spread the deficit over the next cycles with a pot: each cycle pays a part into it until the deficit is made up.") else L("No deficit to make up."), 13.5f, SUB))
        if (deficitLeft >= 100) pc.addView(button(L("Make up {0}…", money(deficitLeft))) { potWizard(s, PotPreset(L("Make up the deficit"), deficitLeft, "")) }, lp().apply { setMargins(0, dp(8), 0, 0) })
        col.addView(pc)

        col.addView(section(L("Ideas to save")))
        val ic = card()
        val ideas = Deficit.savingIdeas(s.avg, s.data.budgets, setOf("housing", "insurance"), 10)
        if (ideas.isEmpty()) ic.addView(text(L("Not enough spending data yet — import a few months first."), 13.5f, SUB))
        for (i in ideas) {
            val h = hbox()
            val r = row(Categories.name(i.category), L("−{0} / month", money(i.saves)), GREEN,
                sub = L("Ø {0} / month", money(i.avg)) + (i.budget?.let { L(" · budget {0}", money(it)) } ?: L(" · no budget")) + L(" · {0} % less", i.cutPct))
            clickable(r) { open(Page.Budget(i.category)) }
            h.addView(r, lp(0, weight = 1f))
            h.addView(chip(L("Set budget")) { cutBudget(s, i.category, i.avg, i.cutPct) }, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
            ic.addView(h)
        }
        if (ideas.isNotEmpty()) {
            val save = ideas.sumOf { it.saves }
            ic.addView(divider())
            ic.addView(row(L("All {0} cut by 10 %", ideas.size), L("−{0} / month", money(save)), GREEN, bold = true,
                sub = if (deficit > 0 && save > 0) L("the deficit of {0} would be gone in about {1} month{2}", money(deficit), (deficit + save - 1) / save, if ((deficit + save - 1) / save == 1L) "" else "s") else L("and then stays in your account")))
            ic.addView(button(L("Set all these budgets…"), filled = false) { cutAll(s, ideas.map { it.category to it.avg }) }, lp().apply { setMargins(0, dp(6), 0, 0) })
        }
        ic.addView(text(L("Fixed costs like rent and insurance are not suggested — they change with a contract, not with a budget."), 12f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        col.addView(ic)
    }

    private fun planRepayment(s: State, deficit: Long) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text(L("Each cycle a share is subtracted from the Spielraum (line “Deficit repayment”) — like carrying an overrun over several cycles. ") +
            L("Nothing is booked: you just plan to spend less."), 13f, SUB))
        val amount = editText(L("Amount to pay back (€)"), eur(deficit), true)
        val cycles = editText(L("Over how many cycles (1–24)"), "3", true).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val name = editText(L("Name"), L("Deficit {0}", s.fc.today.year))
        var thisCycle = false
        val startChip = chip("") {}
        fun show() { startChip.text = if (thisCycle) L("Start with this cycle ({0}) ⇄", day(s.fc.start)) else L("Start with the next cycle ({0}) ⇄", day(s.fc.end.plusDays(1))) }
        show(); clickable(startChip) { thisCycle = !thisCycle; show() }
        box.addView(amount); box.addView(cycles); box.addView(name); box.addView(startChip, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(8), 0, 0) })
        AlertDialog.Builder(this).setTitle(L("Pay the deficit back")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L("Start")) { _, _ ->
                val a = Text.cents(amount.text.toString())?.let { abs(it) }
                val n = cycles.text.toString().toIntOrNull()
                if (a == null || a == 0L || n == null || n !in 1..24) { Ui.message(this, L("Deficit"), L("Please enter an amount and 1 to 24 cycles.")); return@setPositiveButton }
                val p = DeficitPlan("d" + System.currentTimeMillis().toString(36), name.text.toString().trim().ifEmpty { L("Deficit") }, a, if (thisCycle) s.fc.start else s.fc.end.plusDays(1), n)
                write { store.setSetting(Deficit.PREFIX + p.id, Deficit.value(p)); AppLog.i("deficit repayment planned") }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    private fun deficitOptions(p: DeficitPlan) {
        AlertDialog.Builder(this).setTitle(p.name).setItems(arrayOf(L("Stop this repayment"), L("Change the number of cycles…"))) { _, i ->
            if (i == 0) AlertDialog.Builder(this).setTitle(L("Stop the repayment?")).setMessage(L("The Spielraum is not reduced any more."))
                .setPositiveButton(L("Stop")) { _, _ -> write { store.setSetting(Deficit.PREFIX + p.id, null) } }.setNegativeButton(L("Cancel"), null).show()
            else {
                val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
                val n = editText(L("Over how many cycles (1–24)"), p.cycles.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
                box.addView(n)
                AlertDialog.Builder(this).setTitle(L("Cycles")).setView(box).setPositiveButton("OK") { _, _ ->
                    n.text.toString().toIntOrNull()?.takeIf { it in 1..24 }?.let { k -> write { store.setSetting(Deficit.PREFIX + p.id, Deficit.value(p.copy(cycles = k))) } }
                }.setNegativeButton(L("Cancel"), null).show()
            }
        }.show()
    }

    private fun cutValue(avg: Long, pct: Int) = maxOf(1000L, Math.round(avg * (100 - pct) / 100.0 / 1000.0) * 1000)

    private fun cutBudget(s: State, cat: String, avg: Long, pct: Int) {
        val v = cutValue(avg, pct)
        val cur = s.data.budgets[cat]
        if (cur != null && cur <= v) { Ui.message(this, L("Budget"), L("The budget {0} is already below {1}.", money(cur), money(v))); return }
        AlertDialog.Builder(this).setTitle(L("Budget for {0}", Categories.name(cat)))
            .setMessage(L("Set the budget to {0} per cycle ({1} % under the average of {2}).", money(v), pct, money(avg)) + (cur?.let { L(" Now: {0}.", money(it)) } ?: ""))
            .setPositiveButton(L("Set budget")) { _, _ -> write { store.setBudget(cat, v) } }.setNegativeButton(L("Cancel"), null).show()
    }

    private fun cutAll(s: State, items: List<Pair<String, Long>>) {
        AlertDialog.Builder(this).setTitle(L("Set budgets"))
            .setMessage(items.joinToString("\n") { (c, a) -> "${Categories.name(c)}  ${money(cutValue(a, 10))}" } +
                L("\n\n10 % under the average of the last 3 months (rounded to 10 €). Existing budgets that are lower stay."))
            .setPositiveButton(L("Set budgets")) { _, _ ->
                write { for ((c, a) in items) { val v = cutValue(a, 10); val cur = s.data.budgets[c]; if (cur == null || cur > v) store.setBudget(c, v) } }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    // ---------------------------------------------------------------- text rules

    /**
     * Create or edit a text rule: a pattern (suggested from [sample]) with a live count and preview of
     * the bookings it matches.
     */
    private fun patternDialog(s: State, category: String, sample: Tx?, existing: PatternRule?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text(L("Bookings whose counterparty, purpose or type match this pattern get {0} — also future ones. ", Categories.name(category)) +
            L("Ignores case; “.*” = anything in between, “a|b” = a or b; umlauts can be written as ae / oe / ue."), 13f, SUB))
        val input = EditText(this).apply {
            setSingleLine(); textSize = 15f
            setText(existing?.pattern ?: sample?.let { Patterns.suggest(it, s.data.txs) } ?: "")
        }
        box.addView(input)
        var sign = existing?.sign ?: sample?.let { if (it.amount < 0) -1 else 1 } ?: 0
        val dir = chip("") {}
        fun showDir() { dir.text = when (sign) { -1 -> L("Payments only ⇄"); 1 -> L("Incoming only ⇄"); else -> L("Both directions ⇄") } }
        box.addView(dir, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(6), 0, dp(6)) })
        val preview = text("", 13f, TEXT)
        box.addView(preview)
        fun update() {
            val p = input.text.toString()
            val err = Patterns.error(p)
            // the regex engine's message is English only: shown in English
            if (err != null) { preview.text = L("Invalid pattern") + (if (I18n.de || p.isBlank()) "" else ": $err"); preview.setTextColor(RED); return }
            val rule = PatternRule("x", p, category, sign)
            val hits = s.txs.filter { rule.matches(it) }
            preview.setTextColor(TEXT)
            preview.text = L("{0} booking{1} match", hits.size, if (hits.size == 1) "" else "s") + (if (hits.isEmpty()) "" else ":\n") +
                hits.take(6).joinToString("\n") { "${day(it.date)}  ${Keys.display(it).take(22)}  ${money(it.amount, true)}" } +
                (if (hits.size > 6) "\n…" else "")
        }
        showDir()
        clickable(dir) { sign = when (sign) { -1 -> 1; 1 -> 0; else -> -1 }; showDir(); update() }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun onTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun afterTextChanged(e: Editable?) { update() }
        })
        update()
        val b = AlertDialog.Builder(this).setTitle(L("Similar bookings → {0}", Categories.name(category))).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L("Save")) { _, _ ->
                val p = input.text.toString().trim()
                if (Patterns.error(p) != null) { Ui.message(this, L("Text rule"), L("The pattern is not valid.")); return@setPositiveButton }
                val id = existing?.id ?: "r${System.currentTimeMillis()}"
                write {
                    store.setSetting("prule:$id", "$category\t$sign\t$p")
                    if (sample != null) store.setTxCategory(sample.id, null)
                    AppLog.i("text rule saved")
                }
            }
            .setNegativeButton(L("Cancel"), null)
        if (existing != null) b.setNeutralButton(L("Delete")) { _, _ -> write { store.setSetting("prule:${existing.id}", null) } }
        b.show()
    }

    private fun textRulesDialog() {
        val s = st ?: return
        val rules = s.cat.patterns
        if (rules.isEmpty()) {
            Ui.message(this, L("Text rules"), L("No text rules yet. Change a booking's category and choose “All similar bookings” to create one."))
            return
        }
        val items = rules.map { r ->
            val n = s.txs.count { r.matches(it) }
            L("“{0}”\n→ {1} · {2} · {3} bookings", r.pattern, Categories.name(r.category), when (r.sign) { -1 -> L("payments"); 1 -> L("incoming"); else -> L("both") }, n)
        }
        AlertDialog.Builder(this).setTitle(L("Text rules (first match wins)"))
            .setItems(items.toTypedArray()) { _, i -> patternDialog(s, rules[i].category, null, rules[i]) }
            .setNegativeButton(L("Close"), null).show()
    }

    // ---------------------------------------------------------------- budget pages

    /** a category's budget: amount, spending this cycle, its bookings, and adding bookings to it */
    private fun budgetPage(s: State, cat: String) {
        val col = page(Categories.name(cat))
        val fc = s.fc
        val b = fc.budgets.firstOrNull { it.category == cat }
        val spent = fc.spendByCategory[cat] ?: 0
        val counted = fc.accounts.map { it.id }.toSet()
        val part = { t: Tx -> fc.countedPart[t.id] ?: t.amount }
        // this cycle: exactly the forecast's lines (fixed costs paid / variable spending)
        val fixedNow = -s.txs.filter { fc.buckets[it.id] == Bucket.FIXED_PAID && s.cat.of(it) == cat }.sumOf(part)
        val recMonthly = Budgets.recurringMonthly(cat, s.recs, fc.today)
        val c = card()
        val limitText = b?.let { L(" of {0}", money(it.effLimit)) } ?: ""
        c.addView(row(L("Spent this cycle"), money(spent) + limitText, bold = true,
            sub = if (fixedNow != 0L) L("recurring payments {0} · other {1}", money(fixedNow), money(spent - fixedNow)) else null))
        if (b != null) {
            val over = spent > b.effLimit
            c.addView(progress(spent, b.effLimit, if (over) RED else if (spent * 100 > b.effLimit * 85) 0xFFE0A100.toInt() else GREEN))
            c.addView(text((if (over) L("{0} over", money(spent - b.effLimit)) else L("{0} left", money(b.effLimit - spent))) +
                (if (b.fixedOpen > 0) L(" · {0} of it for recurring payments still due", money(b.fixedOpen)) else ""), 13f, if (over) RED else SUB))
            if (recMonthly > b.limit) c.addView(text(L("⚠ The recurring payments of this category ({0} / month) are more than the budget.", money(recMonthly)), 13f, RED))
        } else {
            c.addView(text(L("No budget for this category yet."), 13f, SUB))
        }
        if (recMonthly > 0) c.addView(row(L("Recurring payments"), L("{0} / month", money(recMonthly)), SUB, sub = L("confirmed, in this category")))
        // overruns of this cycle made up later by balancing pots (each covers at most what was confirmed)
        val balancing = s.pots.filter { it.from == cat && it.created == fc.cycle.start && it.closed == null }
        val balanced = balancing.sumOf { it.advance ?: 0 }
        val openOver = if (b != null) maxOf(0L, spent - b.effLimit - balanced) else 0L
        for (p in balancing) actionRow(c, "💰 " + p.name, L("{0} of the overrun are made up later · tap to open", money(p.advance ?: 0))) { open(Page.Pot(p.id)) }
        if (b != null && openOver >= 100) actionRow(c, L("Make it up later…"), if (balanced > 0) L("another {0} over budget since: a balancing pot pays it now, the next cycles pay it back", money(openOver))
            else L("{0} over budget: a balancing pot pays it now, the next cycles pay it back", money(openOver))) { balanceOverrun(s, cat, openOver) }
        c.addView(row(L("Average per month"), s.avg[cat]?.let { money(it) } ?: "–", SUB, sub = L("last 3 complete months, recurring payments included")))
        c.addView(row(L("Cycle"), cycleText(fc.cycle), SUB))
        val bh = hbox().apply { setPadding(0, dp(8), 0, 0) }
        bh.addView(button(if (b == null) L("Set budget") else L("Change amount")) { budgetDialog(s, cat) }, lp(0, weight = 1f))
        if (b != null) bh.addView(button(L("Delete"), filled = false) {
            AlertDialog.Builder(this).setTitle(L("Delete the budget?"))
                .setPositiveButton(L("Delete")) { _, _ -> write { store.setBudget(cat, null) } }
                .setNegativeButton(L("Cancel"), null).show()
        }, lp(0, weight = 1f).apply { setMargins(dp(8), 0, 0, 0) })
        c.addView(bh)
        col.addView(c)

        // history: what was spent in the last cycles, against the current limit
        val day = s.settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1
        val past = History.cycles(fc.cycle, s.data.txs, day, 6)
        val first = s.data.txs.minOfOrNull { it.date }
        val bars = past.filter { first != null && !it.end.isBefore(first) }.map { cy ->
            val sp = History.split(cy, cat, s.data.txs, s.recs, counted, s.cat::of, s.treat::of, part)
            BarChart.Bar(cy.start.month.getDisplayName(TextStyle.SHORT, I18n.locale), sp.variable, false, sp.fixed)
        } + BarChart.Bar(L("now"), spent, true, fixedNow)
        val shown = past.filter { first != null && !it.end.isBefore(first) }
        if (bars.size >= 2) {
            col.addView(section(L("Previous cycles")))
            val hc = card()
            hc.addView(BarChart(this).apply { this.bars = bars; limit = b?.limit
                onPick = { i -> if (i < shown.size) shown[i].let { cy -> showTx(cat, cy.start, cy.end, monthName(cy.start)) } else showTx(cat, fc.start, fc.end, L("This cycle")) } })
            val hasFixed = bars.any { it.fixed != 0L }
            hc.addView(text((if (hasFixed) L("Grey: recurring payments · colour: other spending. ") else "") +
                (if (b != null) L("Bars over the dashed line: more than the current budget. ") else L("No budget set. ")) +
                L("“now” is the running cycle.") + " " + L("Tap a bar to see its bookings."), 12f, SUB).apply { setPadding(0, dp(4), 0, 0) })
            col.addView(hc)
        }
        // history: each finished cycle with its result (a leftover lapses; an overrun can be made up while its cycle runs)
        if (b != null) {
            val done = History.cycles(fc.cycle, s.data.txs, day, 12).filter { first != null && !it.end.isBefore(first) }
            if (done.isNotEmpty()) {
                col.addView(section(L("History")))
                val hc = card()
                done.reversed().forEachIndexed { k, cy ->
                    if (k > 0) hc.addView(divider())
                    val sp = History.split(cy, cat, s.data.txs, s.recs, counted, s.cat::of, s.treat::of, part).total
                    val result = b.limit - sp
                    val r = row(monthName(cy.start), if (result < 0) L("{0} over", money(-result)) else L("{0} left", money(result)), if (result < 0) RED else if (result > 0) GREEN else SUB,
                        sub = L("spent {0} of {1} · {2}", money(sp), money(b.limit), if (result < 0) L("over budget") else if (result > 0) L("leftover lapsed") else L("exactly used")))
                    clickable(r) { showTx(cat, cy.start, cy.end, monthName(cy.start)) }
                    hc.addView(r)
                }
                col.addView(hc)
                col.addView(noteView(L("Tap a cycle to see its bookings. A leftover lapses; an overrun can be made up later with “Make it up later…” while its cycle runs.")))
            }
        }

        val a = card()
        actionRow(a, L("＋ Add bookings to this budget"), L("move bookings of this cycle from other categories here")) { open(Page.BudgetAdd(cat)) }
        actionRow(a, L("All bookings of this category"), L("in Transactions, over all cycles")) { showTx(cat, first ?: fc.start, fc.today, L("all cycles")) }
        col.addView(a)

        val inBudget = s.txs.filter { fc.buckets[it.id] in setOf(Bucket.VARIABLE, Bucket.BUDGET, Bucket.MONEY_IN, Bucket.FIXED_PAID) && s.cat.of(it) == cat }
        txList(col, s, L("In the budget this cycle"), inBudget)
        if (inBudget.isNotEmpty()) col.addView(text(L("Tap a booking to move it to another category (or to a recurring payment)."), 12f, SUB).apply { setPadding(dp(16), dp(2), dp(16), 0) })
        if (inBudget.isEmpty()) col.addView(text(L("No bookings in this category in this cycle yet."), 13f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) })
        // money back for payments of this category: open ones, and those of this cycle
        val byId = s.data.txs.associateBy { it.id }
        val refunds = fc.plans.filter { ps ->
            val o = byId[ps.plan.origin]
            ps.plan.isRefund && o != null && s.cat.of(o) == cat &&
                (ps.open || !o.date.isBefore(fc.start) || ps.txs.any { !it.date.isBefore(fc.start) } || (ps.plan.closed?.isBefore(fc.start) == false))
        }.sortedByDescending { byId[it.plan.origin]!!.date }
        if (refunds.isNotEmpty()) {
            col.addView(section(L("Money back ({0}) · {1} received", refunds.size, money(refunds.sumOf { it.received }, true))))
            val rc = card()
            refunds.forEachIndexed { i, ps ->
                if (i > 0) rc.addView(divider())
                val o = byId[ps.plan.origin]!!
                val r = row("↺ " + Keys.display(o), L("{0} of {1}", money(ps.received), money(ps.plan.amount)), if (ps.open) GREEN else SUB,
                    sub = L("paid {0} on {1} · counts {2} · ", money(o.amount, true), date(o.date), money(o.amount + ps.plan.amount, true)) + planStatus(ps, fc.today))
                clickable(r) { open(Page.Plan(ps.plan.id)) }
                rc.addView(r)
            }
            col.addView(rc)
            col.addView(text(L("The part that comes back is not in the budget, nor is the money when it comes. Open one to match or close it."),
                12f, SUB).apply { setPadding(dp(16), dp(2), dp(16), 0) })
        }
    }

    /** bookings of this cycle in other categories; tapping one moves it into [cat] */
    private fun budgetAddPage(s: State, cat: String) {
        val col = page(L("Add to {0}", Categories.name(cat)))
        col.addView(text(L("Bookings of this cycle from other categories. Tap one to move it into {0} — ", Categories.name(cat)) +
            L("only this booking, all from its counterparty, or all similar ones."), 13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val cand = s.txs.filter { s.fc.buckets[it.id] in setOf(Bucket.VARIABLE, Bucket.BUDGET, Bucket.FIXED_PAID) && s.cat.of(it) != cat }
        searchableTxList(col, s, L("Search name, purpose, amount"), L("Nothing to add."), { q ->
            if (q.isEmpty()) cand else cand.filter { Search.matches(it, q, Categories.name(s.cat.of(it))) }
        }, { t -> "${date(t.date)} · ${Categories.name(s.cat.of(t))}" }) { t -> applyCategory(t, cat) }
    }

    // ---------------------------------------------------------------- AI review, manual recurring links

    /** share the open "Other" counterparties as text for an AI assistant (Claude, Gemini …) */
    private fun shareForAi(s: State) {
        val items = Review.items(s.txs, s.cat::of)
        if (items.isEmpty()) { Ui.message(this, L("Review"), L("Nothing in “Other”.")); return }
        val (text, n) = Review.export(items, Categories.all, I18n.de)
        AlertDialog.Builder(this).setTitle(L("Categorise with an AI"))
            .setMessage(L("Shares {0} counterparties in “Other” as text: names, ", if (n < items.size) L("the {0} largest of {1}", n, items.size) else L("all {0}", n)) +
                L("short purposes (without IBANs and reference numbers) and amounts, plus the answer format.\n\n") +
                L("Choose your AI app (e.g. Claude or Gemini). Then copy its answer and use “Import AI answer”, or share the answer back to Spielraum."))
            .setPositiveButton(L("Share")) { _, _ ->
                AppLog.i("review export: $n of ${items.size} items, ${text.length} chars")
                val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text); putExtra(Intent.EXTRA_SUBJECT, L("Categorise my bookings")) }
                startActivity(Intent.createChooser(send, L("Share with your AI app")))
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    /** paste (or receive) the AI's JSON answer */
    private fun importAiAnswer(prefill: String? = null) {
        if (prefill != null) { previewAiAnswer(prefill); return }
        val input = EditText(this).apply {
            hint = L("Paste the AI's answer (JSON) here")
            minLines = 6; maxLines = 12; gravity = Gravity.TOP; textSize = 13f
        }
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
        AlertDialog.Builder(this).setTitle(L("Import AI answer")).setView(box)
            .setPositiveButton(L("Check")) { _, _ -> previewAiAnswer(input.text.toString()) }
            .setNeutralButton(L("Paste")) { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                previewAiAnswer(cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: "")
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    private fun previewAiAnswer(text: String) {
        val s = st ?: run { reload { previewAiAnswer(text) }; return }
        val items = Review.items(s.txs, s.cat::of).associateBy { it.id }
        val ans = try { Review.parse(text, items, Categories.all.map { it.id }.toSet()) } catch (e: Exception) {
            AppLog.w("AI answer not readable: ${e.message}")
            Ui.message(this, L("Import AI answer"), L("The answer could not be read: {0}", I18n.tr(e.message ?: ""))); return
        }
        AppLog.i("AI answer: ${ans.assignments.size} assignments, ${ans.newCategories.size} new categories, ${ans.problems.size} problems")
        if (ans.assignments.isEmpty()) { Ui.message(this, L("Import AI answer"), L("No usable assignments.") + ans.problems.take(5).joinToString("\n", "\n\n") { I18n.tr(it) }); return }
        val byKey = items.values.associateBy { it.key }
        val newNames = ans.newCategories.associate { it.id to "${it.icon} ${it.name}" }
        val lines = ans.assignments.entries.take(40).joinToString("\n") { (k, c) ->
            "${byKey[k]?.name?.take(28) ?: k} → ${newNames[c] ?: Categories.name(c)}"
        }
        val msg = (if (ans.newCategories.isNotEmpty()) L("New categories: {0}\n\n", ans.newCategories.joinToString { "${it.icon} ${it.name}" }) else "") +
            lines + (if (ans.assignments.size > 40) L("\n… and {0} more", ans.assignments.size - 40) else "") +
            (if (ans.problems.isNotEmpty()) L("\n\nSkipped: ") + ans.problems.take(5).joinToString("; ") { I18n.tr(it) } else "") +
            L("\n\nEach applies to all bookings of that counterparty, also future ones.")
        AlertDialog.Builder(this).setTitle(L("Apply {0} categories?", ans.assignments.size)).setMessage(msg)
            .setPositiveButton(L("Apply")) { _, _ ->
                write {
                    for (c in ans.newCategories) store.setSetting("cat:${c.id}", "${c.icon}|${c.name}")
                    for ((k, c) in ans.assignments) store.setRule(k, c)
                    AppLog.i("AI answer applied")
                }
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    /** add a booking to a recurring payment by hand */
    private fun linkToRecurring(s: State, t: Tx) {
        val sign = if (t.amount < 0) -1 else 1
        if (s.recs.none { it.status != RecStatus.REJECTED && it.sign == sign }) {
            Ui.message(this, L("Recurring payments"), if (sign < 0) L("There are no recurring payments yet.") else L("There are no recurring incomes yet.")); return
        }
        open(Page.LinkRec(t.id))
    }

    /** choose the recurring payment a booking belongs to (searchable) */
    private fun linkRecPage(s: State, t: Tx) {
        val col = page(L("Add to a recurring payment"))
        col.addView(text(L("{0} · {1} on {2}", Keys.display(t), money(t.amount, true), date(t.date)), 14f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val sign = if (t.amount < 0) -1 else 1
        val cands = s.recs.filter { it.status != RecStatus.REJECTED && it.sign == sign }
            .sortedWith(compareBy({ it.key.substringBefore(Recurring.MANDATE) != Keys.group(t) }, { abs(abs(it.effAmount) - abs(t.amount)) }))
        val holder = vbox()
        fun fill(q: String) {
            holder.removeAllViews()
            val items = cands.filter { r -> q.isBlank() || Text.fold(r.name + " " + Categories.name(r.category)).contains(Text.fold(q.trim())) || Search.amountMatches(r.effAmount, q) }
            if (items.isEmpty()) { holder.addView(text(L("Nothing found."), 14f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) }); return }
            val c = card()
            items.forEachIndexed { i, r ->
                if (i > 0) c.addView(divider())
                val row = row(r.name, money(r.effAmount, true), amountColor(r.effAmount),
                    sub = "${L(r.period.label)} · ${Categories.name(r.category)} · ${if (r.status == RecStatus.CONFIRMED) L("confirmed") else L("to review")}")
                clickable(row) {
                    pages.removeAt(pages.size - 1)
                    write { store.setSetting("rlink:${t.id}", r.id); AppLog.i("booking linked to a recurring payment") }
                }
                c.addView(row)
            }
            holder.addView(c)
        }
        searchField(col, L("Search name, category, amount")) { fill(it) }
        col.addView(holder)
        fill(pageQuery)
    }

    /** a search field on a page; keeps its text across re-renders of the page */
    private fun searchField(col: LinearLayout, hint: String, onChange: (String) -> Unit): EditText {
        val e = EditText(this).apply {
            this.hint = hint
            setSingleLine(); textSize = 15f; setTextColor(TEXT); setHintTextColor(SUB)
            background = Ui.round(Ui.CARD, dp(12).toFloat())
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setText(pageQuery)
        }
        col.addView(e, lp().apply { setMargins(dp(12), dp(6), dp(12), dp(4)) })
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun onTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun afterTextChanged(ed: Editable?) { pageQuery = ed?.toString() ?: ""; onChange(pageQuery) }
        })
        return e
    }

    /** a search field and a list of bookings that refills on every change; [list] gets the trimmed query */
    private fun searchableTxList(col: LinearLayout, s: State, hint: String, empty: String, list: (String) -> List<Tx>, sub: (Tx) -> String, onPick: (Tx) -> Unit) {
        val holder = vbox()
        fun fill(q: String) {
            holder.removeAllViews()
            val items = list(q.trim())
            if (items.isEmpty()) { holder.addView(text(if (q.isBlank()) empty else L("Nothing found."), 14f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) }); return }
            val c = card()
            items.take(150).forEachIndexed { i, t ->
                if (i > 0) c.addView(divider())
                val r = row(Keys.display(t), money(t.amount, true), amountColor(t.amount), sub = sub(t))
                clickable(r) { onPick(t) }
                c.addView(r)
            }
            if (items.size > 150) c.addView(text(L("… and {0} more — search to narrow it down", items.size - 150), 12.5f, SUB))
            holder.addView(c)
        }
        searchField(col, hint) { fill(it) }
        col.addView(holder)
        fill(pageQuery)
    }

    /** bookings that belong to no recurring payment (or, when searching, any booking); tapping one adds it to [r] */
    private fun recAddPage(s: State, r: RecItem) {
        val col = page(L("Add to {0}", r.name))
        col.addView(text(L("Bookings in the same direction that belong to no recurring payment yet, closest amount first. ") +
            L("Search to find any booking (also one now counted for another recurring payment). Tap one to add it."),
            13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val since = s.fc.today.minusDays(400)
        val active = s.recs.filter { it.status != RecStatus.REJECTED }
        val sameDir = { t: Tx -> (t.amount < 0) == (r.sign < 0) }
        searchableTxList(col, s, L("Search name, purpose, amount"), L("Nothing to add — search for the booking."), { q ->
            if (q.isEmpty()) s.txs.filter { t -> sameDir(t) && t.date.isAfter(since) && active.none { Recurring.matches(t, it) } }
                .sortedWith(compareBy({ abs(abs(it.amount) - abs(r.effAmount)) }, { -it.date.toEpochDay() })).take(100)
            else s.txs.filter { t -> sameDir(t) && !Recurring.matches(t, r) && Search.matches(t, q, Categories.name(s.cat.of(t))) }
        }, { t -> date(t.date) + (active.firstOrNull { it.id != r.id && Recurring.matches(t, it) }?.let { L(" · now part of {0}", it.name) } ?: "") + (t.purpose.takeIf { it.isNotBlank() }?.let { " · " + it.take(50) } ?: "") }) { t ->
            write { store.setSetting("rlink:${t.id}", r.id); AppLog.i("booking linked to a recurring payment") }
        }
    }

    // ---------------------------------------------------------------- wealth & liquidity

    /** overview card: money by how quickly it is available (not part of the Spielraum) */
    private fun wealthCard(col: LinearLayout, s: State) {
        val w = Wealth.summary(s.accounts, s.data.assets, s.fc.today)
        col.addView(section(L("Wealth & liquidity")))
        val c = card()
        c.addView(row(L(AssetKind.CASH.label), money(w.availableToday), if (w.availableToday < 0) RED else TEXT,
            sub = L("bank accounts") + (if ((w.byKind[AssetKind.CASH] ?: 0) != 0L) L(" + cash at brokers") else "")))
        if (w.withinDays != 0L) c.addView(row(L(AssetKind.SECURITIES.label), money(w.withinDays), sub = L("securities, sale takes a few days")))
        if (w.longTerm != 0L) c.addView(row(L(AssetKind.LONG_TERM.label), money(w.longTerm)))
        c.addView(divider())
        c.addView(row(L("Total"), money(w.total), bold = true))
        if (s.data.assets.isEmpty()) c.addView(text(L("Add Scalable, Quirion & co. by hand: ＋ Add investment or savings."), 12.5f, SUB))
        clickable(c) { open(Page.Wealth) }
        col.addView(c)
    }

    private fun wealthPage(s: State) {
        val col = page(L("Wealth & liquidity"))
        val w = Wealth.summary(s.accounts, s.data.assets, s.fc.today)
        val top = card()
        top.addView(row(L("Total"), money(w.total), bold = true))
        top.addView(text(L("Not part of the Spielraum. Values of investments are entered by hand — update them when you look into the broker's app."), 12.5f, SUB))
        col.addView(top)

        // the whole time of the data, then 6 months ahead (dashed)
        val past = Wealth.timeline(s.accounts, s.data.txs, s.data.assets, s.data.assetValues, s.fc.today)
        if (past.isNotEmpty()) {
            val proj = Projection.compute(s.fc, s.recs, s.data.txs, s.data.budgets, 183) { it == Categories.TRANSFER }.points
            val now = past.last().second
            col.addView(section(L("Wealth over time")))
            val c = card()
            c.addView(LineChart(this).apply {
                points = past + proj.filterIndexed { i, _ -> i > 0 && (i % 7 == 0 || i == proj.size - 1) }.map { it.date to now + it.balance - s.fc.balance }
                color = GREEN; dots = false; today = s.fc.today; dashFrom = s.fc.today
            })
            c.addView(text(L("Accounts worked back from today's balance with their bookings; investments with the values you entered (before the first one: that one). Dashed: the next 6 months with the confirmed recurring payments and your budgets, without transfers between your accounts; investments stay as they are."), 12.5f, SUB))
            col.addView(c)
        }

        val hist = Wealth.history(s.data.assetValues)
        if (hist.size >= 2) chartCard(col, L("Investments & savings over time"), hist, GREEN, dots = hist.size <= 40)

        for (kind in AssetKind.values()) {
            val assets = s.data.assets.filter { it.kind == kind }
            val accs = if (kind == AssetKind.CASH) s.accounts.filter { it.currency == "EUR" } else emptyList()
            if (assets.isEmpty() && accs.isEmpty()) continue
            val sum = assets.sumOf { it.value } + accs.sumOf { it.balance ?: 0 }
            col.addView(section("${L(kind.label)} · ${money(sum)}"))
            val c = card()
            for (a in accs) {
                val inSr = if (a.include) L("in the Spielraum") else L("not in the Spielraum")
                val r = row(accountLabel(a), a.balance?.let { money(it) } ?: "–", sub = if (a.id == Manual.CASH) inSr else L("bank account · {0} · {1}", inSr, date(a.balanceDate)))
                clickable(r) { accountOptions(a) }
                c.addView(r)
            }
            for (a in assets) {
                val old = Reminders.isDue(a.asOf, s.fc.today, assetDays(s, a))
                val r = row(a.name, money(a.value), sub = L("as of {0}", date(a.asOf)) + (if (old) L(" · please update") else "") +
                    (if (a.note.isNotBlank()) " · ${a.note}" else ""))
                if (old) ((r.getChildAt(0) as LinearLayout).getChildAt(1) as TextView).setTextColor(RED)
                clickable(r) { assetOptions(a) }
                c.addView(r)
            }
            col.addView(c)
        }
        val a = card()
        actionRow(a, L("＋ Add investment or savings"), L("e.g. Scalable cash, Scalable portfolio, Quirion")) { assetForm(null) }
        col.addView(a)
    }

    private fun assetOptions(a: Asset) {
        val d = st?.let { assetDays(it, a) } ?: Reminders.ASSET
        AlertDialog.Builder(this).setTitle(a.name)
            .setItems(arrayOf(L("Update value (today)…"), L("Edit…"), if (d == null) L("Reminder: off…") else L("Reminder: after {0} days…", d), L("Delete"))) { _, i ->
                when (i) {
                    0 -> Ui.askAmount(this, L("{0} today", a.name), a.value, L("Current value, e.g. from the broker's app.")) { v ->
                        write { store.saveAsset(a.copy(value = v, asOf = LocalDate.now())); AppLog.i("asset value updated") }
                    }
                    1 -> assetForm(a)
                    2 -> daysDialog(L("Reminder: {0}", a.name), L("A reminder shows at the top of the overview. 0 = no reminder."),
                        listOf(Triple(Reminders.assetKey(a.id), L("Remind me when the value is older than … days"), Reminders.ASSET)))
                    else -> AlertDialog.Builder(this).setTitle(L("Delete {0}?", a.name)).setMessage(L("Its value history is deleted too."))
                        .setPositiveButton(L("Delete")) { _, _ -> write { store.deleteAsset(a.id) } }
                        .setNegativeButton(L("Cancel"), null).show()
                }
            }.show()
    }

    private fun assetForm(existing: Asset?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val name = EditText(this).apply { hint = L("Name, e.g. Scalable portfolio"); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; setText(existing?.name ?: "") }
        val value = EditText(this).apply {
            hint = L("Current value, e.g. 8400"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            existing?.let { setText("%.2f".format(Locale.GERMANY, it.value / 100.0)) }
        }
        val note = EditText(this).apply { hint = L("Note (optional), e.g. Tagesgeld 2.5 %"); setSingleLine(); setText(existing?.note ?: "") }
        var kind = existing?.kind ?: AssetKind.SECURITIES
        val kindChip = chip("") {}
        fun showKind() { kindChip.text = "${L(kind.label)} ▾" }
        showKind()
        clickable(kindChip) {
            AlertDialog.Builder(this).setTitle(L("Available …"))
                .setItems(AssetKind.values().map { "${L(it.label)} — ${L(it.hint)}" }.toTypedArray()) { _, i -> kind = AssetKind.values()[i]; showKind() }.show()
        }
        box.addView(name); box.addView(value)
        box.addView(kindChip, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(8), 0, dp(4)) })
        box.addView(note)
        AlertDialog.Builder(this).setTitle(if (existing == null) L("Add investment or savings") else L("Edit {0}", existing.name)).setView(box)
            .setPositiveButton(L("Save")) { _, _ ->
                val n = name.text.toString().trim()
                val v = Text.cents(value.text.toString())
                if (n.isEmpty() || v == null) { Ui.message(this, L("Investment"), L("Please enter a name and a value.")); return@setPositiveButton }
                val changed = existing == null || existing.value != v
                val a = Asset(existing?.id ?: "a${System.currentTimeMillis()}", n, kind, v,
                    if (changed) LocalDate.now() else existing!!.asOf, note.text.toString().trim())
                write { store.saveAsset(a); AppLog.i("asset saved (${a.kind})") }
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    // ---------------------------------------------------------------- reminders

    /** number fields for reminder days ([key], label, default); 0 = off; defaults are not stored */
    private fun daysDialog(title: String, msg: String, items: List<Triple<String, String, Int>>) {
        val s = st ?: return
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text(msg, 14f, SUB))
        val fields = items.map { (key, label, def) ->
            box.addView(text(label, 13f, SUB).apply { setPadding(0, dp(10), 0, 0) })
            EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText((Reminders.days(s.settings, key, def) ?: 0).toString())
                setSelectAllOnFocus(true)
            }.also { box.addView(it) }
        }
        AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L("Save")) { _, _ ->
                val values = fields.map { it.text.toString().trim().toIntOrNull() }
                if (values.any { it == null || it < 0 || it > 999 }) { Ui.message(this, title, L("Please enter whole days (0–999).")); return@setPositiveButton }
                write { items.forEachIndexed { i, (key, _, def) -> store.setSetting(key, if (values[i] == def) null else values[i].toString()) } }
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    private fun remindersDialog() {
        val s = st ?: return
        val items = ArrayList<Triple<String, String, Int>>()
        for (src in s.fc.sources) items.add(Triple(Reminders.sourceKey(src.id), L("⤓ {0}: bank data older than … days", src.name), Reminders.SOURCE))
        for (a in s.data.assets) items.add(Triple(Reminders.assetKey(a.id), L("📈 {0}: value older than … days", a.name), Reminders.ASSET))
        items.add(Triple(Reminders.BACKUP_KEY, L("🔒 Backup older than … days"), Reminders.BACKUP))
        daysDialog(L("Reminders"), L("When something is older than this, a reminder shows at the top of the overview. 0 = no reminder."), items)
    }

    // ---------------------------------------------------------------- PIN lock (core/Lock.kt, AppLock.kt)

    private lateinit var root: View
    /** covers the app while it is locked: a window of its own, so it is also above open dialogs */
    private var lockScreen: android.app.Dialog? = null
    private var lockAutoBio = false
    private var bioCancel: android.os.CancellationSignal? = null
    /** what waits for the PIN: INTENT or the request code of a picked file, with its intent */
    private val afterUnlock = ArrayList<Pair<Int, Intent>>()

    /** for intents and picked files: they can arrive before onStart, so the time in the background is checked here too */
    private fun whenUnlocked(code: Int, i: Intent) { AppLock.toForeground(); if (AppLock.locked(this)) afterUnlock.add(code to i) else received(code, i) }
    private fun received(code: Int, i: Intent) { if (code == INTENT) handleIntent(i) else filesPicked(code, i) }

    /** shows or removes the lock screen; hides the app in the list of recent apps while a PIN is set */
    private fun updateLock() {
        val on = AppLock.enabled(this)
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!on)
        else if (on) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        val locked = AppLock.locked(this)
        root.visibility = if (locked) View.INVISIBLE else View.VISIBLE
        if (locked && lockScreen == null) showLockScreen() else if (!locked) closeLockScreen()
    }

    private fun closeLockScreen() {
        bioCancel?.cancel(); bioCancel = null
        lockScreen?.dismiss(); lockScreen = null
    }

    private fun unlocked() {
        AppLock.unlock()
        updateLock()
        val todo = ArrayList(afterUnlock); afterUnlock.clear()
        todo.forEach { (code, i) -> received(code, i) }
        if (st != null) syncNow()
    }

    private fun lockBio() {
        bioCancel?.cancel()
        bioCancel = AppLock.askBio(this, L("Unlock Spielraum"), L("Use PIN")) { ok -> bioCancel = null; if (ok && lockScreen != null) unlocked() }
    }

    private fun waitText(ms: Long): String {
        val s = (ms + 999) / 1000
        return L("Too many wrong tries. Try again in {0}.", if (s >= 60) "%d:%02d min".format(s / 60, s % 60) else "$s s")
    }

    private fun pinField(hint: String) = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        filters = arrayOf(android.text.InputFilter.LengthFilter(Lock.PIN_MAX)); this.hint = hint
    }

    /** the PIN hash is slow on purpose: checked in the background, the answer comes on the main thread */
    private fun checkPin(pin: String, then: (Boolean) -> Unit) {
        Thread { val ok = AppLock.check(this, pin); runOnUiThread { if (!isDestroyed) then(ok) } }.start()
    }

    private fun showLockScreen() {
        val bio = AppLock.bioEnabled(this) && AppLock.bioAvailable(this)
        val box = vbox().apply { setPadding(dp(32), dp(32), dp(32), dp(32)); gravity = Gravity.CENTER }
        box.addView(text(L("Spielraum"), 26f, ACCENT, true).apply { gravity = Gravity.CENTER })
        box.addView(text(L("Enter PIN"), 17f, TEXT).apply { gravity = Gravity.CENTER; setPadding(0, dp(18), 0, dp(6)) })
        val input = pinField("").apply { gravity = Gravity.CENTER; textSize = 24f; contentDescription = "PIN"; setTextColor(TEXT) }
        input.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        box.addView(input, lp(dp(220)))
        val err = text("", 14f, RED).apply { gravity = Gravity.CENTER; minHeight = dp(40); setPadding(0, dp(8), 0, dp(8)) }
        box.addView(err, lp())
        val dlg = android.app.Dialog(this, if (Ui.night) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
        var busy = false
        fun tick() {
            if (lockScreen !== dlg) return
            val w = AppLock.wait(this)
            input.isEnabled = w <= 0
            if (w > 0) { err.text = waitText(w); err.postDelayed({ tick() }, 500) } else err.text = ""
        }
        fun submit() {
            if (busy || input.text.isEmpty() || AppLock.wait(this) > 0) return
            busy = true
            checkPin(input.text.toString()) { ok ->
                busy = false; input.setText("")
                if (lockScreen !== dlg) return@checkPin
                if (ok) unlocked() else if (AppLock.wait(this) > 0) tick() else err.text = L("Wrong PIN.")
            }
        }
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        box.addView(button(L("Unlock")) { submit() }, lp(dp(260)))
        if (bio) box.addView(button(L("Use fingerprint or face"), filled = false) { lockBio() }, lp(dp(260)).apply { topMargin = dp(10) })
        val forgot = text(L("PIN forgotten?"), 14f, SUB).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        clickable(forgot) { pinForgotten() }
        box.addView(forgot, lp(ViewGroup.LayoutParams.WRAP_CONTENT))
        val sv = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(BG); addView(box) }
        dlg.setContentView(sv)
        dlg.setCancelable(false)
        // back leaves the app instead of opening it
        dlg.setOnKeyListener { _, code, e -> if (code == android.view.KeyEvent.KEYCODE_BACK) { if (e.action == android.view.KeyEvent.ACTION_UP) moveTaskToBack(true); true } else false }
        dlg.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(BG))
            statusBarColor = BG; navigationBarColor = BG
            @Suppress("DEPRECATION")
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                (if (bio) android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN else android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE))
            @Suppress("DEPRECATION")
            if (!Ui.night) decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        lockScreen = dlg
        lockAutoBio = bio
        dlg.show()
        input.requestFocus()
        tick()
    }

    private fun pinForgotten() {
        AlertDialog.Builder(this).setTitle(L("PIN forgotten?"))
            .setMessage(L("The PIN cannot be recovered. You can reset the app: all data of all profiles on this device is deleted, and the PIN with it. Then you can restore a backup.") +
                "\n\n" + L("Without a backup the data is gone for good."))
            .setPositiveButton(L("Delete all data and reset")) { _, _ ->
                // Android deletes everything the app has stored and closes it; backups in Download/Spielraum stay
                (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).clearApplicationUserData()
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    /** asks for a new PIN; the dialog stays open while something is wrong */
    private fun askNewPin(then: () -> Unit) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text(L("Spielraum asks for the PIN when it starts and after 5 minutes in the background. It protects against curious eyes; it does not encrypt the data on this device.\n\nIf you forget the PIN, only resetting the app and restoring a backup helps. So keep a backup."), 14f, SUB))
        val p1 = pinField(L("PIN ({0} to {1} digits)", Lock.PIN_MIN, Lock.PIN_MAX)); val p2 = pinField(L("Repeat PIN"))
        box.addView(p1); box.addView(p2)
        val dlg = AlertDialog.Builder(this).setTitle(L("Set a PIN")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("OK", null).setNegativeButton(L("Cancel"), null).show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { b ->
            val a = p1.text.toString()
            when {
                !Lock.validPin(a) -> { p1.error = L("Please enter {0} to {1} digits.", Lock.PIN_MIN, Lock.PIN_MAX); p1.requestFocus() }
                a != p2.text.toString() -> { p2.error = L("The two PINs differ."); p2.requestFocus() }
                else -> {
                    b.isEnabled = false
                    Thread {
                        AppLock.setPin(this, a); AppLock.setAsked(this); AppLog.i("PIN lock set")
                        runOnUiThread { if (!isDestroyed) { dlg.dismiss(); updateLock(); then() } }
                    }.start()
                }
            }
        }
    }

    private fun turnOnBio() {
        AppLock.askBio(this, L("Turn on fingerprint or face"), L("Cancel")) { ok ->
            if (ok) { AppLock.setBio(this, true); Toast.makeText(this, L("Fingerprint or face is on"), Toast.LENGTH_SHORT).show() }
            else if (!isDestroyed) Ui.message(this, L("Fingerprint or face"), L("That did not work. The PIN stays on; you can try again under ⋮ → PIN lock…"))
        }
    }

    private fun setUpLock() = askNewPin {
        Toast.makeText(this, L("PIN lock is on"), Toast.LENGTH_SHORT).show()
        if (AppLock.bioAvailable(this)) AlertDialog.Builder(this).setTitle(L("Fingerprint or face"))
            .setMessage(L("Also unlock Spielraum with fingerprint or face? The PIN keeps working."))
            .setPositiveButton(L("Turn on")) { _, _ -> turnOnBio() }.setNegativeButton(L("Not now"), null).show()
    }

    /** the current PIN before the lock is changed (the phone may lie around unlocked) */
    private fun confirmPin(then: () -> Unit) {
        val w = AppLock.wait(this)
        if (w > 0) { Ui.message(this, L("PIN lock"), waitText(w)); return }
        val input = pinField("PIN")
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
        AlertDialog.Builder(this).setTitle(L("Current PIN")).setView(box)
            .setPositiveButton("OK") { _, _ -> checkPin(input.text.toString()) { ok -> if (ok) then() else Ui.message(this, L("PIN lock"), L("Wrong PIN.")) } }
            .setNegativeButton(L("Cancel"), null).show()
    }

    private fun lockDialog() {
        if (!AppLock.enabled(this)) { setUpLock(); return }
        val bio = AppLock.bioEnabled(this)
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add(L("Change PIN…") to { askNewPin { Toast.makeText(this, L("PIN changed"), Toast.LENGTH_SHORT).show() } })
        if (bio) items.add(L("Turn off fingerprint or face") to { AppLock.setBio(this, false); Toast.makeText(this, L("Fingerprint or face is off"), Toast.LENGTH_SHORT).show() })
        else if (AppLock.bioAvailable(this)) items.add(L("Turn on fingerprint or face") to { turnOnBio() })
        items.add(L("Turn off PIN lock") to { AppLock.clear(this); updateLock(); AppLog.i("PIN lock off"); Toast.makeText(this, L("PIN lock is off"), Toast.LENGTH_SHORT).show() })
        AlertDialog.Builder(this).setTitle(if (bio) L("The PIN lock is on, also with fingerprint or face.") else L("The PIN lock is on."))
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> confirmPin(items[i].second) }
            .setNegativeButton(L("Close"), null).show()
    }

    private fun askForLock(title: String, msg: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton(L("Set a PIN…")) { _, _ -> setUpLock() }.setNegativeButton(L("Not now"), null).show()
    }

    /** once per phone, after the first import of own data: a PIN? */
    private fun offerLock() {
        if (AppLock.asked(this) || AppLock.enabled(this) || Profiles.active(this).demo) return
        AppLock.setAsked(this)
        askForLock(L("Set up a PIN lock?"), L("Your bookings are in Spielraum now. Should the app ask for a PIN when it starts?\n\nYou can change this any time under ⋮ → PIN lock…"))
    }

    /** after restoring a backup the lock is off: always ask again */
    private fun lockAfterRestore(was: Boolean) {
        updateLock()
        askForLock(L("Backup restored"), (if (was) L("Restoring the backup has turned the PIN lock off.") else L("A backup does not contain a PIN lock.")) + " " + L("Set a PIN for this device now?"))
    }

    // ---------------------------------------------------------------- what's new (pwa/src/news/*.json → News.kt)

    private fun newsPrefs() = getSharedPreferences("news", MODE_PRIVATE)
    private fun newsTitle(n: News.Entry) = if (I18n.de) n.deTitle else n.enTitle
    private fun newsUnseen(): List<News.Entry> { val seen = newsPrefs().getString("seen", null) ?: return emptyList(); return News.ALL.filter { it.id > seen } }

    /** first start of this feature: a new user has seen everything, someone with data sees the last 14 days */
    private fun initNews(hasData: Boolean) {
        if (newsPrefs().contains("seen") || News.ALL.isEmpty()) return
        newsPrefs().edit().putString("seen", if (hasData) LocalDate.now().minusDays(14).toString() else News.ALL[0].id).apply()
    }

    private fun showNews(all: Boolean) {
        val items = if (all) News.ALL else newsUnseen().ifEmpty { News.ALL }
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), dp(8)) }
        for (n in items) {
            val d = n.id.take(10).split('-')
            box.addView(text(newsTitle(n) + "  · ${d[2]}.${d[1]}.${d[0]}", 15f, TEXT, true).apply { setPadding(0, dp(10), 0, dp(4)) })
            box.addView(text(if (I18n.de) n.deText else n.enText, 14f, SUB))
        }
        AlertDialog.Builder(this).setTitle(L("What’s new")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("OK", null)
            .setOnDismissListener { if (News.ALL.isNotEmpty()) { newsPrefs().edit().putString("seen", News.ALL[0].id).apply(); render() } }
            .show()
    }

    // ---------------------------------------------------------------- new accounts: how are they used?

    private fun askAccountUse(accs: List<Account>, then: () -> Unit) {
        val a = accs.firstOrNull() ?: return then()
        val hint = if (a.id.startsWith(TradeRepublic.PREFIX)) "\n\n" + L("Trade Republic: if you pay with its card or get your salary there, choose “everyday account”. The portfolio value is not in the export; add it under Wealth & liquidity (＋ Add investment or savings) if you like.") else ""
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text(L("How do you use this account?\n\n• Everyday account (current account, card account): its income and spending decide what you can still spend.\n• Saving or investing (call money, broker, pockets): not part of the Spielraum. Money you move there leaves the Spielraum as saved; its balance shows under Wealth & liquidity.\n\nYou can change this any time under ⋮ → Accounts & balances.") + hint, 14f, SUB))
        val next = { askAccountUse(accs.drop(1), then) }
        AlertDialog.Builder(this).setTitle(L("New account: {0}", accountLabel(a))).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L("Everyday account")) { _, _ -> write { store.saveAccount(a.copy(include = true)); AppLog.i("new account: everyday") }; next() }
            .setNeutralButton(L("Saving / investing")) { _, _ -> write { store.saveAccount(a.copy(include = false)); AppLog.i("new account: saving") }; next() }
            .setNegativeButton(L("Decide later")) { _, _ -> next() }
            .setCancelable(false).show()
    }

    // ---------------------------------------------------------------- sync (core/Sync.kt, SyncAndroid.kt, docs/sync.md)

    private val syncHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val syncLater = Runnable { syncNow() }
    private val syncPoll: Runnable = object : Runnable { override fun run() { if (st != null) syncNow(); syncHandler.postDelayed(this, 120_000) } }
    private var syncBusy = false
    private var syncPending = false
    private val syncAsked = HashSet<String>()

    /** sync a few seconds after a change (changes come in bursts) */
    private fun scheduleSync() {
        if (syncBusy || !SyncAndroid.active(this)) return
        syncHandler.removeCallbacks(syncLater); syncPending = true
        syncHandler.postDelayed(syncLater, 4000)
    }

    private fun syncNow(interactive: Boolean = false) {
        if (AppLock.locked(this)) return // it may have to ask something; runs after unlocking
        syncHandler.removeCallbacks(syncLater); syncPending = false
        if (!SyncAndroid.active(this) || syncBusy) return
        syncBusy = true
        Ui.bg.execute {
            var c = SyncAndroid.config(this)
            try {
                val pw = store.settings()[Keys2.BACKUP_PW] ?: throw SyncError("Set a backup password first (⋮ → Back up data).")
                val local = SyncAndroid.local(this, store, pw)
                val (o, nc) = Sync.once(c, local, SyncAndroid.http, java.time.Instant.now().toString())
                c = nc; SyncAndroid.save(this, c)
                AppLog.i("sync: ${o::class.simpleName}")
                when (o) {
                    is SyncOutcome.Downloaded -> reload { runOnUiThread { Toast.makeText(this, L("Sync: data from the server taken over"), Toast.LENGTH_SHORT).show() } }
                    is SyncOutcome.Uploaded -> runOnUiThread { if (interactive) Toast.makeText(this, L("Sync: saved on the server"), Toast.LENGTH_SHORT).show(); render() }
                    is SyncOutcome.Unchanged -> runOnUiThread { if (interactive) Toast.makeText(this, L("Sync: everything up to date"), Toast.LENGTH_SHORT).show(); render() }
                    is SyncOutcome.Conflict -> {
                        val tag = o.etag ?: o.remote.size.toString()
                        if (interactive || syncAsked.add(tag)) runOnUiThread { syncConflict(c, local, o) }
                    }
                }
            } catch (e: Throwable) {
                AppLog.w("sync failed: ${e.message}")
                SyncAndroid.save(this, c.copy(error = e.message ?: e.toString()))
                runOnUiThread { if (interactive) Ui.message(this, L("Sync failed"), I18n.tr(e.message ?: e.toString())); render() }
            } finally { syncBusy = false }
        }
    }

    private fun syncConflict(c: SyncConfig, local: SyncLocal, o: SyncOutcome.Conflict) {
        fun run(block: () -> SyncConfig, msg: String, reloadAfter: Boolean) = Ui.bg.execute {
            try {
                SyncAndroid.save(this, block())
                if (reloadAfter) reload { runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() } }
                else runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
            } catch (e: Throwable) {
                SyncAndroid.save(this, c.copy(error = e.message ?: e.toString()))
                runOnUiThread { Ui.message(this, L("Sync failed"), I18n.tr(e.message ?: e.toString())) }
            }
        }
        val now = { java.time.Instant.now().toString() }
        AlertDialog.Builder(this).setTitle(L("Sync: changed on two devices"))
            .setMessage(L("The data on the server was changed on another device, and the data here was changed too. Spielraum cannot combine them. Which one should be kept? The other one’s changes since the last sync are lost.\n\nTip: make a backup first (⋮ → Back up data) if you are unsure."))
            .setPositiveButton(L("Keep this device’s")) { _, _ -> run({ Sync.keepLocal(c, local, SyncAndroid.http, o.etag, now()) }, L("Sync: saved on the server"), false) }
            .setNeutralButton(L("Take the server’s")) { _, _ -> run({ Sync.keepRemote(c, local, o.remote, o.etag, now()) }, L("Sync: data from the server taken over"), true) }
            .setNegativeButton(L("Later"), null).show()
    }

    private fun syncDialog() {
        if (Profiles.active(this).demo) { Ui.message(this, L("Sync"), L("The demo profile is not synced.")); return }
        val s = st ?: return
        if (s.settings[Keys2.BACKUP_PW] == null) {
            AlertDialog.Builder(this).setTitle(L("Sync"))
                .setMessage(L("The data on the server is encrypted with your backup password. Choose one now — on your other devices, enter the same password."))
                .setPositiveButton("OK") { _, _ -> askNewPassword { syncDialog() } }.setNegativeButton(L("Cancel"), null).show()
            return
        }
        val c = SyncAndroid.config(this)
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val status = c.last?.let { L("Last sync: {0}", it.take(16).replace('T', ' ')) } ?: L("Not synced yet.")
        box.addView(text(L("Keeps your devices in step through a file on your own WebDAV server (e.g. Nextcloud or rclone). The file is the encrypted backup (backup password), the server cannot read it. Without merging: if two devices changed something before syncing, you choose which one to keep. Settings here apply to this device only.") +
            "\n\n" + status + (c.error?.let { "\n⚠ " + I18n.tr(it) } ?: ""), 14f, SUB))
        val on = android.widget.CheckBox(this).apply { text = L("Sync this profile"); isChecked = c.on }
        fun field(hint: String, value: String, pw: Boolean = false) = EditText(this).apply {
            this.hint = hint; setText(value); setSingleLine()
            inputType = if (pw) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val url = field(L("Folder address (WebDAV), e.g. https://dav.example.org/spielraum/"), c.url)
        val user = field(L("User name"), c.user)
        val pass = field(L("Password (of the server)"), c.pass, pw = true)
        val file = field(L("File name (the same on all devices)"), c.file)
        box.addView(on); box.addView(url); box.addView(user); box.addView(pass); box.addView(file)
        AlertDialog.Builder(this).setTitle(L("Sync with your own server (WebDAV)")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L("Save and sync")) { _, _ ->
                val u = url.text.toString().trim()
                if (on.isChecked && !u.startsWith("https://", ignoreCase = true)) { Ui.message(this, L("Sync"), L("Please enter an https:// address.")); return@setPositiveButton }
                var n = c.copy(on = on.isChecked, url = u, user = user.text.toString().trim(), pass = pass.text.toString(),
                    file = file.text.toString().trim().ifEmpty { "spielraum.zip" }, error = null)
                if (n.url != c.url || n.file != c.file || n.user != c.user) n = n.copy(etag = null, hash = null, rhash = null, last = null)
                SyncAndroid.save(this, n)
                AppLog.i("sync settings saved (on=${n.on})")
                if (n.on) syncNow(interactive = true) else render()
            }
            .setNegativeButton(L("Cancel"), null).show()
    }

    // ---------------------------------------------------------------- to-do strip, due states

    /** what is due, as chips under the top bar of the overview (only when something is due) */
    private fun todoStrip(col: LinearLayout, s: State) {
        val fc = s.fc
        val chips = hbox().apply { setPadding(dp(12), dp(2), dp(12), dp(6)) }
        fun add(label: String, onClick: () -> Unit) {
            if (chips.childCount > 0) chips.addView(View(this), lp(dp(8), 1))
            chips.addView(chip(label, onClick).apply { setTextColor(ACCENT) })
        }
        newsUnseen().takeIf { it.isNotEmpty() }?.let { u ->
            add(if (u.size == 1) L("✨ New: {0}", newsTitle(u[0])) else L("✨ What’s new ({0})", u.size)) { showNews(all = false) }
        }
        for (src in staleSources(s)) {
            val days = src.asOf?.let { ChronoUnit.DAYS.between(it, fc.today) }
            add(if (days == null) L("⤓ {0}: no data", src.name) else L("⤓ {0} {1} days old", src.name, days)) { pickFiles(REQ_IMPORT) }
        }
        val sugg = s.recs.count { it.status == RecStatus.SUGGESTED && it.active }
        if (sugg > 0) add(L("↻ {0} to confirm", sugg)) { recDue = 0; tab = 1; render() }
        val notFound = fc.dues.count { it.state == DueState.NOT_FOUND }
        if (notFound > 0) add(L("? {0} not found", notFound)) { recDue = 2; tab = 1; render() }
        val others = s.txs.count { s.cat.of(it) == Categories.OTHER }
        if (others > 0) add(L("🏷 {0} in Other", others)) { open(Page.Review) }
        for (a in staleAssets(s)) add(L("📈 Update {0}", a.name)) {
            Ui.askAmount(this, L("{0} today", a.name), a.value, L("Current value, e.g. from the broker's app.")) { v ->
                write { store.saveAsset(a.copy(value = v, asOf = LocalDate.now())) }
            }
        }
        asideCandidates(s).firstOrNull { s.settings[Reserves.SKIP + it.id] == null && !it.date.isBefore(fc.today.minusDays(30)) }?.let { t -> add(L("💰 {0} came in: plan it", money(t.amount))) { incomeToPot(s, t, true) } }
        // pots that advanced money while the account runs low before the cycle's end
        val advanced = -s.pots.filter { it.closed == null }.sumOf { minOf(0L, s.potRows[it.id]?.lastOrNull()?.balance ?: 0L) }
        if (advanced > 0 && fc.lowBalance < 0) add(L("⚠ {0} advanced from pots, the account gets tight", money(advanced))) { open(Page.Liquidity) }
        if (s.carryPending.isNotEmpty()) add(L("◔ Budgets of {0}: decide", monthName(s.carryPending[0].cycle.start))) { open(Page.CarryReview) }
        val refundsDue = fc.plans.count { it.plan.isRefund && it.open && it.plan.date.isBefore(fc.today) }
        if (refundsDue > 0) add(L("↺ {0} refund{1} overdue", refundsDue, if (refundsDue == 1) "" else "s")) { showPlans(1) }
        val noBalance = fc.accounts.filter { it.balance == null }
        if (noBalance.isNotEmpty()) add(L("€ Balance missing")) { accountsDialog() }
        if (s.mode == CycleMode.SALARY && fc.cycle.mode != CycleMode.SALARY) add(L("💶 Main income?")) { cycleDialog() }
        val lastBackup = s.settings[Keys2.LAST_AUTO_BACKUP]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val prof = Profiles.active(this)
        if (!prof.demo && Reminders.isDue(lastBackup, fc.today, Reminders.days(s.settings, Reminders.BACKUP_KEY, Reminders.BACKUP))) add(L("🔒 Back up")) { backupDialog() }
        if (SyncAndroid.active(this) && SyncAndroid.config(this).error != null) add(L("⚠ Sync failed")) { syncNow(interactive = true) }
        if (chips.childCount == 0) chips.addView(chip(L("All up to date ✓")) {}.apply { setTextColor(GREEN) })
        if (prof.demo) { chips.addView(View(this), lp(dp(8), 1)); chips.addView(chip(L("🧪 Demo data of {0}", runCatching { date(LocalDate.parse(prof.demoDate)) }.getOrDefault(prof.demoDate))) { profilesDialog() }.apply { setTextColor(SUB) }) }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
    }

    private fun dueText(d: Due, today: LocalDate): String = when (d.state) {
        DueState.PAID -> L("booked {0}", day(d.date))
        DueState.OPEN -> if (d.date.isBefore(today)) L("overdue since {0} · not in the data yet", day(d.date)) else L("due {0}", day(d.date))
        DueState.NOT_FOUND -> L("{0} · not found in the data — still counted", day(d.date))
        DueState.SKIPPED -> L("{0} · skipped (confirmed)", day(d.date))
        DueState.ASSUMED -> L("{0} · assumed in your balance", day(d.date))
    }

    private fun skipped(s: State, recId: String): Set<LocalDate> =
        s.settings["skip:$recId"].orEmpty().split(',').mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()

    private fun setSkipped(s: State, d: Due, skip: Boolean) {
        val set = skipped(s, d.item.id).let { if (skip) it + d.date else it - d.date }
        write { store.setSetting("skip:${d.item.id}", set.sorted().joinToString(",").ifEmpty { null }); AppLog.i("due ${if (skip) "skipped" else "unskipped"}") }
    }

    /** a row of a due payment, with "Skipped" for one that is overdue or not found */
    private fun dueRow(s: State, d: Due): View {
        val h = hbox()
        val counted = d.state.counted
        val r = row(d.item.name, money(d.amount, true), if (counted) amountColor(d.amount) else SUB, sub = dueText(d, s.fc.today))
        if (!counted) ((r.getChildAt(0) as LinearLayout).getChildAt(0) as TextView).setTextColor(SUB)
        if (d.state == DueState.NOT_FOUND) ((r.getChildAt(0) as LinearLayout).getChildAt(1) as TextView).setTextColor(RED)
        clickable(r) { open(Page.Rec(d.item.id)) }
        h.addView(r, lp(0, weight = 1f))
        if (d.state == DueState.NOT_FOUND || (d.state == DueState.OPEN && d.date.isBefore(s.fc.today))) {
            h.addView(chip(L("Skipped")) {
                AlertDialog.Builder(this).setTitle(L("{0}: skipped on {1}?", d.item.name, date(d.date)))
                    .setMessage(L("This payment will not come for this date; it is no longer counted. Later dates are still expected. ") +
                        L("If it was booked under another name, open the item and use “＋ Add a missing booking” instead."))
                    .setPositiveButton(L("Skipped")) { _, _ -> setSkipped(s, d, true) }
                    .setNegativeButton(L("Cancel"), null).show()
            }, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
        }
        if (d.state == DueState.SKIPPED) h.addView(chip(L("Undo")) { setSkipped(s, d, false) }, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
        return h
    }

    // ---------------------------------------------------------------- adding: recurring by hand, manual bookings

    private fun pickPeriod(onPick: (Period) -> Unit) {
        val ps = Period.values()
        AlertDialog.Builder(this).setTitle(L("How often?")).setItems(ps.map { L(it.label) }.toTypedArray()) { _, i -> onPick(ps[i]) }.show()
    }

    /** "Make recurring…" for a booking */
    private fun makeRecurring(s: State, t: Tx) {
        pickPeriod { p ->
            Ui.askAmount(this, "${Keys.display(t)} · ${L(p.label)}", abs(t.amount), L("Expected amount (next date ≈ {0}).", date(p.step(t.date, 1)))) { a ->
                val r = Recurring.fromBooking(t, p, abs(a), s.cat.of(t))
                write { store.addRec(r); AppLog.i("recurring made by hand (${p.name})") }
            }
        }
    }

    private fun addRecurringDialog(s: State) {
        AlertDialog.Builder(this).setTitle(L("New recurring payment"))
            .setItems(arrayOf(L("From a booking…"), L("Without a booking yet (e.g. rent of a new flat)…"))) { _, i ->
                if (i == 0) open(Page.PickBooking) else recurringForm(s)
            }.setNegativeButton(L("Cancel"), null).show()
    }

    /** bookings that are not part of a recurring payment; tapping one makes it recurring */
    private fun pickBookingPage(s: State) {
        val col = page(L("Make a booking recurring"))
        col.addView(text(L("Bookings of the last 13 months that are not part of a recurring payment, newest first."), 13f, SUB)
            .apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val active = s.recs.filter { it.status != RecStatus.REJECTED }
        val cand = s.txs.filter { t -> t.date.isAfter(s.fc.today.minusDays(400)) && s.cat.of(t) != Categories.TRANSFER && active.none { Recurring.matches(t, it) } }
        searchableTxList(col, s, L("Search name, purpose, amount"), L("Nothing to choose from."), { q ->
            if (q.isEmpty()) cand else cand.filter { Search.matches(it, q, Categories.name(s.cat.of(it))) }
        }, { t -> "${date(t.date)} · ${Categories.name(s.cat.of(t))}" }) { t -> pages.removeAt(pages.size - 1); makeRecurring(s, t) }
    }

    private fun recurringForm(s: State) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val name = EditText(this).apply { hint = L("Name, e.g. Rent new flat"); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val hint = EditText(this).apply { this.hint = L("Name in the booking (to find it later), e.g. Wohnbau"); setSingleLine() }
        val amount = EditText(this).apply { this.hint = L("Amount, e.g. 950"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        var income = false
        var period = Period.MONTHLY
        var first = LocalDate.now().plusMonths(1).withDayOfMonth(1)
        var category = Categories.OTHER
        val accounts = s.fc.accounts
        var account = accounts.firstOrNull { it.id.startsWith("iban:") }?.id ?: accounts.firstOrNull()?.id ?: Manual.CASH
        val kind = chip("") {}; val per = chip("") {}; val dateC = chip("") {}; val catC = chip("") {}; val accC = chip("") {}
        fun show() {
            kind.text = if (income) L("Income ⇄") else L("Payment ⇄"); per.text = "${L(period.label)} ▾"; dateC.text = L("First {0}", date(first))
            catC.text = Categories.name(category); accC.text = (s.accountName[account] ?: account) + " ▾"
        }
        show()
        clickable(kind) { income = !income; show() }
        clickable(per) { pickPeriod { period = it; show() } }
        clickable(dateC) { android.app.DatePickerDialog(this, { _, y, m, d -> first = LocalDate.of(y, m + 1, d); show() }, first.year, first.monthValue - 1, first.dayOfMonth).show() }
        clickable(catC) { pickCategory(L("Category"), false) { c -> if (c != null) { category = c; show() } } }
        clickable(accC) {
            AlertDialog.Builder(this).setTitle(L("Account")).setItems(accounts.map { accountLabel(it) }.toTypedArray()) { _, i -> account = accounts[i].id; show() }.show()
        }
        box.addView(name); box.addView(hint); box.addView(amount)
        for (row in listOf(listOf(kind, per), listOf(dateC, catC), listOf(accC))) {
            val h = hbox().apply { setPadding(0, dp(6), 0, 0) }
            row.forEachIndexed { i, v -> if (i > 0) h.addView(View(this), lp(dp(8), 1)); h.addView(v) }
            box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(h) })
        }
        AlertDialog.Builder(this).setTitle(L("Recurring payment without a booking")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L("Save")) { _, _ ->
                val n = name.text.toString().trim(); val a = Text.cents(amount.text.toString())?.let { abs(it) }
                if (n.isEmpty() || a == null || a == 0L) { Ui.message(this, L("Recurring payment"), L("Please enter a name and an amount.")); return@setPositiveButton }
                val r = Recurring.withoutBooking(n, hint.text.toString(), if (income) a else -a, period, first, category, account)
                write { store.addRec(r); AppLog.i("recurring without booking added") }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    /** a booking entered by hand (cash, or not in the export yet) */
    private fun manualBookingForm(s: State, existing: Tx? = null) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val who = EditText(this).apply { hint = L("Who / where, e.g. Bäckerei"); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val amount = EditText(this).apply { hint = L("Amount, e.g. 12,50"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        val purpose = EditText(this).apply { hint = L("Note (optional)"); setSingleLine() }
        var income = (existing?.amount ?: -1) > 0
        var day = existing?.date ?: LocalDate.now()
        var category: String? = existing?.categoryOverride
        val accounts = s.data.accounts.filter { it.currency == "EUR" && it.id != Manual.CASH } + Manual.cashAccount()
        var account = existing?.account ?: Manual.CASH
        if (existing != null) {
            who.setText(existing.counterparty); purpose.setText(existing.purpose)
            amount.setText("%.2f".format(Locale.GERMANY, abs(existing.amount) / 100.0))
        }
        val kind = chip("") {}; val dateC = chip("") {}; val catC = chip("") {}; val accC = chip("") {}
        fun show() {
            kind.text = if (income) L("Money in ⇄") else L("Payment ⇄"); dateC.text = date(day)
            catC.text = category?.let { Categories.name(it) } ?: L("Category: automatic ▾"); accC.text = (accounts.firstOrNull { it.id == account }?.let { accountLabel(it) } ?: L("Cash")) + " ▾"
        }
        show()
        clickable(kind) { income = !income; show() }
        clickable(dateC) { android.app.DatePickerDialog(this, { _, y, m, d -> day = LocalDate.of(y, m + 1, d); show() }, day.year, day.monthValue - 1, day.dayOfMonth).show() }
        clickable(catC) { pickCategory(L("Category"), true) { c -> category = c; show() } }
        clickable(accC) { AlertDialog.Builder(this).setTitle(L("Account")).setItems(accounts.map { accountLabel(it) }.toTypedArray()) { _, i -> account = accounts[i].id; show() }.show() }
        box.addView(who); box.addView(amount); box.addView(purpose)
        for (row in listOf(listOf(kind, dateC), listOf(catC), listOf(accC))) {
            val h = hbox().apply { setPadding(0, dp(6), 0, 0) }
            row.forEachIndexed { i, v -> if (i > 0) h.addView(View(this), lp(dp(8), 1)); h.addView(v) }
            box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(h) })
        }
        box.addView(text(L("On a bank account: for a booking that is not in the export yet; when an import contains it, Spielraum offers to ") +
            L("replace yours. Cash: note that the cash withdrawal itself already counts as spending (category Cash). ") +
            L("A date in the future makes it an expected entry (in the forecast on its date, not in today's balance)."), 12f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        keepOpen(AlertDialog.Builder(this).setTitle(if (existing == null) L("New booking") else L("Edit booking")).setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton(L("Cancel"), null), L("Save")) {
                val w = who.text.toString().trim()
                if (w.isEmpty()) who.error = L("Please fill in.")
                val a = needAmount(amount)
                if (w.isEmpty() || a == null) return@keepOpen false
                val t = Manual.booking(account, day, if (income) a else -a, w, purpose.text.toString().trim(), category)
                    .let { if (existing != null) it.copy(id = existing.id) else it }
                if (day.isAfter(LocalDate.now())) {
                    val p = Manual.toPlan(t, LocalDate.now(), category ?: s.cat.of(t))
                    Toast.makeText(this, L("In the future: added as an expected entry (📅 Planned)"), Toast.LENGTH_LONG).show()
                    if (existing != null) pages.removeAt(pages.size - 1)
                    write { store.savePlan(p); if (existing != null) store.deleteTx(existing.id); AppLog.i("future booking saved as a plan") }
                    return@keepOpen true
                }
                write {
                    if (account == Manual.CASH && s.data.accounts.none { it.id == Manual.CASH }) store.saveAccount(Manual.cashAccount())
                    store.addManualTx(t); AppLog.i(if (existing == null) "manual booking added" else "manual booking edited")
                }
                true
            }
    }

    // ---------------------------------------------------------------- full-screen pages

    /** page frame: back arrow + title, scrolling column */
    private fun page(title: String): LinearLayout {
        val root = vbox()
        val bar = hbox().apply { setPadding(dp(4), dp(4), dp(16), dp(4)) }
        val back = text("←", 24f, TEXT).apply { setPadding(dp(14), dp(6), dp(14), dp(6)) }
        @Suppress("DEPRECATION")
        clickable(back) { onBackPressed() }
        bar.addView(back)
        bar.addView(text(title, 18f, TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, lp(0, weight = 1f))
        root.addView(bar)
        val sv = ScrollView(this).apply { isFillViewport = true }
        val col = vbox().apply { setPadding(0, dp(2), 0, dp(24)) }
        sv.addView(col)
        root.addView(sv, lp(h = 0, weight = 1f))
        content.addView(root)
        return col
    }

    private fun header(col: LinearLayout, title: String, amount: Long, sub: String) {
        val c = card()
        c.addView(text(title, 15f, SUB))
        c.addView(text(money(amount, true), 32f, amountColor(amount), true))
        c.addView(text(sub, 14f, SUB))
        col.addView(c)
    }

    private fun chartCard(col: LinearLayout, title: String, pts: List<Pair<LocalDate, Long>>, color: Int = ACCENT, zero: Boolean = false, dots: Boolean = true,
                          markers: List<Pair<LocalDate, String>> = emptyList()) {
        if (pts.size < 2) return
        col.addView(section(title))
        val c = card()
        c.addView(LineChart(this).apply { points = pts; this.color = color; zeroLine = zero; this.dots = dots; this.markers = markers })
        col.addView(c)
    }

    /** open planned payments as chart markers */
    private fun planMarkers(s: State, to: LocalDate): List<Pair<LocalDate, String>> = s.fc.plans
        .filter { it.open && !it.plan.date.isAfter(to) }
        .map { (if (it.plan.date.isBefore(s.fc.today)) s.fc.today else it.plan.date) to it.plan.name }

    private fun actionRow(c: LinearLayout, label: String, sub: String? = null, color: Int = ACCENT, onClick: () -> Unit) {
        val r = row(label, "›", color, sub = sub)
        ((r.getChildAt(0) as LinearLayout).getChildAt(0) as TextView).setTextColor(color)
        clickable(r, onClick)
        c.addView(r)
    }

    private fun txList(col: LinearLayout, s: State, title: String, txs: List<Tx>, except: String? = null) {
        val list = txs.filter { it.id != except }
        if (list.isEmpty()) return
        col.addView(section("$title (${list.size})"))
        val c = card()
        for (t in list.take(40)) {
            val r = row(date(t.date), money(t.amount, true), amountColor(t.amount),
                sub = listOf(s.fc.countedPart[t.id]?.let { L("counts {0} (money back)", money(it, true)) } ?: "", s.accountName[t.account] ?: "", t.purpose.take(60))
                    .filter { it.isNotBlank() }.joinToString(" · "))
            clickable(r) { open(Page.Booking(t.id)) }
            c.addView(r)
        }
        if (list.size > 40) c.addView(text(L("… and {0} more", list.size - 40), 12.5f, SUB))
        col.addView(c)
    }

    private fun bookingPage(s: State, t: Tx) {
        val name = Keys.display(t)
        val col = page(name)
        val cat = s.cat.of(t)
        header(col, name, t.amount, "${date(t.date)} · ${s.accountName[t.account] ?: t.account}")

        val how = when {
            t.categoryOverride != null -> L("set by you for this booking")
            s.cat.pattern(t) != null -> L("text rule “{0}”", s.cat.pattern(t)!!.pattern)
            s.data.rules.containsKey(Keys.group(t)) -> L("your rule for “{0}”", name)
            else -> L("automatic")
        }
        val c = card()
        actionRow(c, Categories.name(cat), L("category · {0} · tap to change", how), TEXT) { changeCategory(t) }
        val tr = s.treat.of(t)
        actionRow(c, (if (tr == Treat.COUNT) "" else tr.short + " ") + L(tr.label), L("{0} · tap to change", I18n.tr(s.treat.source(t))),
            if (tr == Treat.COUNT) TEXT else ACCENT) { treatDialog(s, t) }
        val rec = s.recs.firstOrNull { it.status != RecStatus.REJECTED && Recurring.matches(t, it) }
        val link = Recurring.links[t.id]
        if (rec != null) {
            actionRow(c, L("Recurring: {0}", rec.name), "${L(rec.period.label)} · ${if (rec.status == RecStatus.CONFIRMED) L("confirmed") else L("to review")}" +
                (if (link == rec.id) L(" · added by you") else "")) { open(Page.Rec(rec.id)) }
            actionRow(c, L("Not part of {0}", rec.name), L("take this booking out of the recurring payment"), SUB) {
                write { store.setSetting("rlink:${t.id}", Recurring.UNLINKED) }
            }
        } else {
            actionRow(c, L("Make recurring…"), L("a new recurring payment from this booking")) { makeRecurring(s, t) }
            actionRow(c, L("＋ Add to a recurring payment…"), if (link == Recurring.UNLINKED) L("taken out by you") else L("e.g. a booking that was not recognised")) { linkToRecurring(s, t) }
            if (link == Recurring.UNLINKED) actionRow(c, L("Undo “not part of”"), null, SUB) { write { store.setSetting("rlink:${t.id}", null) } }
        }
        val ps = s.planOf[t.id]
        when {
            ps != null && ps.plan.origin == t.id -> actionRow(c, L("↺ {0} of {1} expected back", money(ps.plan.amount), money(abs(t.amount))), planStatus(ps, s.fc.today)) { open(Page.Plan(ps.plan.id)) }
            ps != null -> actionRow(c, (if (ps.plan.isRefund) L("↺ Money back for: ") else L("📅 Planned: ")) + ps.plan.name, planStatus(ps, s.fc.today)) { open(Page.Plan(ps.plan.id)) }
            t.amount < 0 -> actionRow(c, L("Expect money back…"), L("all or part: deposit, returned goods, friends paying their share")) { expectBackForm(s, t, null) }
            else -> {
                val open = s.fc.plans.filter { it.open && it.plan.amount > 0 }
                if (open.isNotEmpty()) actionRow(c, L("This is money back / expected…"), L("match it to {0}", if (open.size == 1) open[0].plan.name else L("one of {0} open entries", open.size))) {
                    AlertDialog.Builder(this).setTitle(L("Money for …"))
                        .setItems(open.map { L("{0} · {1} open", it.plan.name, money(it.remaining)) }.toTypedArray()) { _, i ->
                            val p = open[i].plan
                            val keep = if (p.matched.isEmpty()) open[i].txs.map { it.id } else p.matched
                            write { store.savePlan(p.copy(matched = (keep + t.id).distinct(), skip = p.skip - t.id)); AppLog.i("booking matched to a plan") }
                        }.setNegativeButton(L("Cancel"), null).show()
                }
            }
        }
        s.fc.countedPart[t.id]?.let { part -> c.addView(text(L("Counts in the Spielraum: {0}", money(part, true)), 12.5f, SUB).apply { setPadding(0, dp(4), 0, 0) }) }
        if (s.cat.of(t) != Categories.TRANSFER) potRows(c, s, t)
        col.addView(c)

        if (Manual.isManual(t)) actionRow(c, L("Edit this booking…"), L("added by hand")) { manualBookingForm(s, t) }
        if (Manual.isManual(t)) actionRow(c, L("Delete this booking"), L("added by hand"), RED) {
            AlertDialog.Builder(this).setTitle(L("Delete this booking?"))
                .setPositiveButton(L("Delete")) { _, _ -> pages.removeAt(pages.size - 1); write { store.deleteTx(t.id) } }
                .setNegativeButton(L("Cancel"), null).show()
        }
        val same = s.txs.filter { Keys.group(it) == Keys.group(t) && (it.amount < 0) == (t.amount < 0) }
        chartCard(col, L("Amounts over time"), same.reversed().map { it.date to abs(it.amount) }, if (t.amount < 0) RED else GREEN)

        col.addView(section(L("Details")))
        val d = card()
        fun field(label: String, v: String) { if (v.isNotBlank()) { d.addView(text(label, 12.5f, SUB)); d.addView(text(v, 15f, TEXT).apply { setTextIsSelectable(true); setPadding(0, 0, 0, dp(8)) }) } }
        field(L("Counterparty"), t.counterparty)
        field("IBAN", t.iban)
        field(L("Type"), if (t.bookingText == "added by hand") L("added by hand") else t.bookingText)
        field(L("Purpose"), t.purpose)
        field(L("Bank's category"), t.bankCategory)
        field(L("Creditor ID"), t.creditorId)
        field(L("Mandate"), t.mandateRef)
        field(L("Currency"), if (t.currency != "EUR") t.currency else "")
        if (d.childCount > 0) col.addView(d)

        txList(col, s, L("Other bookings from {0}", name), same, except = t.id)
    }

    private fun changeCategory(t: Tx) {
        pickCategory(L("Category"), true) { c ->
            if (c == null) write { store.setTxCategory(t.id, null); store.setRule(Keys.group(t), null) }
            else applyCategory(t, c)
        }
    }

    /** set category [c] for this booking, all from its counterparty, or all similar ones (text rule) */
    private fun applyCategory(t: Tx, c: String) {
        AlertDialog.Builder(this).setTitle(Categories.name(c))
            .setItems(arrayOf(L("Only this booking"), L("All bookings from “{0}” (also future ones)", Keys.display(t)),
                L("All similar bookings (text rule)…"))) { _, i ->
                when (i) {
                    0 -> write { store.setTxCategory(t.id, c) }
                    1 -> write { store.setRule(Keys.group(t), c); store.setTxCategory(t.id, null) }
                    else -> st?.let { patternDialog(it, c, t, null) }
                }
            }.show()
    }

    private fun recPage(s: State, r: RecItem) {
        val col = page(r.name)
        val txs = s.txs.filter { Recurring.matches(it, r) }
        val isMain = r.id == s.mainIncomeId
        val status = when (r.status) {
            RecStatus.CONFIRMED -> L("confirmed")
            RecStatus.SUGGESTED -> L("suggested — please review")
            RecStatus.REJECTED -> L("not recurring")
        }
        header(col, (if (isMain) L("★ main income · ") else "") + L(r.period.label), r.effAmount,
            L("≈ {0} per month · {1}", money(r.monthly, true), status))

        val b = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        if (r.status != RecStatus.CONFIRMED) b.addView(button(L("✓ Confirm")) { write { store.setRec(r.id, RecStatus.CONFIRMED, r.userAmount) } }, lp(0, weight = 1f).apply { setMargins(0, 0, dp(6), 0) })
        if (r.status != RecStatus.REJECTED) b.addView(button(L("✕ Not recurring"), filled = false) {
            write { store.setRec(r.id, RecStatus.REJECTED, r.userAmount) }
        }, lp(0, weight = 1f).apply { setMargins(dp(6), 0, 0, 0) })
        col.addView(b)

        val myDues = s.fc.dues.filter { it.item.id == r.id && it.state != DueState.PAID }
        if (myDues.isNotEmpty()) {
            col.addView(section(L("This cycle")))
            val dc = card()
            myDues.forEachIndexed { i, d -> if (i > 0) dc.addView(divider()); dc.addView(dueRow(s, d)) }
            col.addView(dc)
        }
        chartCard(col, L("Amounts over time"), txs.reversed().map { it.date to abs(it.amount) }, if (r.sign < 0) RED else GREEN)

        col.addView(section(L("Details")))
        val info = card()
        actionRow(info, Categories.name(r.category), L("category of this payment and all its bookings · tap to change"), TEXT) {
            pickCategory(L("Category of {0}", r.name), false) { c ->
                if (c != null) write {
                    store.setSetting("reccat:${r.id}", c)
                    // its bookings follow the payment, also those changed one by one before
                    for (t in s.data.txs) if (t.categoryOverride != null && Recurring.matches(t, r)) store.setTxCategory(t.id, null)
                    AppLog.i("recurring category set")
                }
            }
        }
        info.addView(row(L("Account"), s.accountName[r.account] ?: r.account))
        info.addView(row(L("Last booking"), date(r.lastDate)))
        info.addView(row(L("Next expected"), if (r.endsBefore(r.nextDate)) L("ended") else if (r.active) "≈ ${date(r.nextDate)}" else L("overdue — ended?"),
            if (!r.active && r.status == RecStatus.CONFIRMED) RED else TEXT))
        info.addView(row(L("Ends"), r.endDate?.let { date(it) } ?: L("open-ended")))
        Recurring.profiles[r.id]?.let { p ->
            val parts = listOfNotNull(p.amount?.let { L("amount {0}", money(it)) }, p.day?.let { if (r.period == Period.MONTHLY) L("one a month around day {0}", it) else L("one per period around day {0}", it) },
                p.word?.let { L("text “{0}”", it) })
            if (parts.isNotEmpty()) info.addView(row(L("Recognised by"), "", SUB, sub = parts.joinToString(" · ") + L(" — learned from its bookings")))
        }
        if (r.userAmount != null) info.addView(row(L("Last booked amount"), money(r.amount, true), SUB))
        col.addView(info)

        col.addView(section(L("Change")))
        val a = card()
        actionRow(a, L("Rename…"), r.nameAuto?.let { L("from the bookings: {0} · tap to change", it) } ?: L("a name of your own, e.g. “Rent” instead of the landlord")) { renameRec(r) }
        actionRow(a, L("＋ Add a missing booking"), L("a booking that was not recognised as part of it")) { open(Page.RecAdd(r.id)) }
        actionRow(a, L("Set expected amount…"), L("used for the next payments")) {
            Ui.askAmount(this, L("Expected amount"), abs(r.effAmount), L("Used for the next payments of {0}.", r.name)) { c -> write { store.setRec(r.id, r.status, r.sign * abs(c)) } }
        }
        if (r.userAmount != null) actionRow(a, L("Use the amount of the bookings")) { write { store.setRec(r.id, r.status, null) } }
        actionRow(a, if (r.endDate == null) L("End by …") else L("Change end date …"), L("no payments expected after this day (contract cancelled, loan paid off)")) {
            val d = r.endDate ?: r.nextDate
            android.app.DatePickerDialog(this, { _, y, m, dd -> write { store.setRecEnd(r.id, LocalDate.of(y, m + 1, dd)) } }, d.year, d.monthValue - 1, d.dayOfMonth).show()
        }
        if (r.endDate != null) actionRow(a, L("Remove end date")) { write { store.setRecEnd(r.id, null) } }
        if (r.sign > 0 && !isMain) actionRow(a, L("Use as main income"), L("the cycle starts with it")) {
            write {
                if (r.status != RecStatus.CONFIRMED) store.setRec(r.id, RecStatus.CONFIRMED, r.userAmount)
                store.setSetting(Keys2.MAIN_INCOME, r.id); store.setSetting(Keys2.CYCLE_MODE, CycleMode.SALARY.name)
            }
        }
        if (isMain && s.settings[Keys2.MAIN_INCOME] == r.id) actionRow(a, L("Choose the main income automatically")) { write { store.setSetting(Keys2.MAIN_INCOME, null) } }
        if (Recurring.canSplit(r, s.data.txs)) actionRow(a, L("Split into two"), L("e.g. two contracts with the same company: the bookings are divided by amount")) {
            AlertDialog.Builder(this).setTitle(L("Split {0}?", r.name))
                .setMessage(L("The bookings are divided into two series by amount. Both keep the status of this item."))
                .setPositiveButton(L("Split")) { _, _ -> pages.removeAt(pages.size - 1); write { store.setSetting("split:${r.group}", "1") } }
                .setNegativeButton(L("Cancel"), null).show()
        }
        if (r.cluster != null && s.settings.containsKey("split:${r.group}")) actionRow(a, L("Merge with the other part again")) {
            pages.removeAt(pages.size - 1); write { store.setSetting("split:${r.group}", null) }
        }
        col.addView(a)

        recBookings(col, s, r, txs)
    }

    /** a name of the user's own (setting recname:<id>, as in the web app); the detected name stays */
    private fun renameRec(r: RecItem) {
        val input = EditText(this).apply { hint = L("Name"); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; setText(r.name); setSelectAllOnFocus(true) }
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
        fun save(name: String) = write { store.setSetting("recname:${r.id}", name.takeIf { it.isNotEmpty() && it != (r.nameAuto ?: r.name) }) }
        val b = AlertDialog.Builder(this).setTitle(L("Rename")).setView(box).setPositiveButton(L("Save"), null).setNegativeButton(L("Cancel"), null)
        if (r.nameAuto != null) b.setNeutralButton(L("Name from the bookings")) { _, _ -> save("") }
        val dlg = b.show()
        // stays open while the name is empty
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isEmpty()) input.error = L("Please fill in.") else { dlg.dismiss(); save(name) }
        }
        input.requestFocus()
    }

    /** the bookings of a recurring payment, with selection (take out, move, new item) and the ones left out */
    private fun recBookings(col: LinearLayout, s: State, r: RecItem, txs: List<Tx>) {
        val sel = recSel
        val head = hbox().apply { setPadding(dp(16), dp(14), dp(12), dp(4)) }
        head.addView(text(L("Bookings ({0})", txs.size), 13f, SUB, true), lp(0, weight = 1f))
        if (txs.isNotEmpty()) head.addView(chip(if (sel == null) L("Select") else L("Done")) { recSel = if (sel == null) HashSet() else null; render() })
        col.addView(head)
        if (sel != null) {
            val bar = card()
            val count = text(L("Tap bookings to select them."), 13f, SUB)
            bar.addView(count)
            val b = hbox().apply { setPadding(0, dp(6), 0, 0) }
            fun picked(): List<Tx> = txs.filter { it.id in sel }
            fun need(then: (List<Tx>) -> Unit) { val l = picked(); if (l.isEmpty()) Toast.makeText(this, L("Select bookings first"), Toast.LENGTH_SHORT).show() else then(l) }
            b.addView(button(L("Remove"), filled = false) { need { l ->
                recSel = null
                write { for (t in l) store.setSetting("rlink:${t.id}", Recurring.UNLINKED); AppLog.i("${l.size} bookings taken out of a recurring payment") }
            } }, lp(0, weight = 1f))
            b.addView(button(L("Move to…"), filled = false) { need { l -> moveBookings(s, r, l) } }, lp(0, weight = 1f).apply { setMargins(dp(6), 0, 0, 0) })
            bar.addView(b)
            bar.addView(button(L("New recurring payment from them…"), filled = false) { need { l -> newRecFrom(s, l) } }, lp().apply { setMargins(0, dp(6), 0, 0) })
            bar.addView(text(L("Removing only takes them out of {0} (they stay as normal bookings); the recognition learns from it.", r.name), 12f, SUB).apply { setPadding(0, dp(6), 0, 0) })
            col.addView(bar)
            val c = card()
            txs.forEachIndexed { i, t ->
                if (i > 0) c.addView(divider())
                val h = hbox()
                val cb = android.widget.CheckBox(this).apply { isChecked = t.id in sel; isClickable = false }
                h.addView(cb)
                h.addView(row(date(t.date), money(t.amount, true), amountColor(t.amount), sub = t.purpose.take(60)), lp(0, weight = 1f))
                clickable(h) {
                    if (!sel.remove(t.id)) sel.add(t.id)
                    cb.isChecked = t.id in sel
                    count.text = if (sel.isEmpty()) L("Tap bookings to select them.") else L("{0} selected · {1}", sel.size, money(picked().sumOf { it.amount }, true))
                }
                c.addView(h)
            }
            col.addView(c)
        } else if (txs.isNotEmpty()) {
            val c = card()
            for (t in txs.take(60)) {
                val rr = row(date(t.date), money(t.amount, true), amountColor(t.amount),
                    sub = listOfNotNull(if (Recurring.links[t.id] == r.id) L("added by you") else null, t.purpose.take(60).ifBlank { null }).joinToString(" · "))
                clickable(rr) { open(Page.Booking(t.id)) }
                c.addView(rr)
            }
            if (txs.size > 60) c.addView(text(L("… and {0} more", txs.size - 60), 12.5f, SUB))
            col.addView(c)
        }
        // bookings of the counterparty that do not count for it, and why
        val byId = s.data.txs.associateBy { it.id }
        val leftOut = (Recurring.profiles[r.id]?.left.orEmpty().mapNotNull { (id, why) -> byId[id]?.let { it to why } } +
            s.data.txs.filter { Recurring.links[it.id] == Recurring.UNLINKED && Recurring.keyMatches(it, r.key) && (it.amount < 0) == (r.sign < 0) }
                .map { it to L("taken out by you") })
            .filter { (t, _) -> s.recs.none { o -> o.id != r.id && Recurring.matches(t, o) } }
            .distinctBy { it.first.id }.sortedByDescending { it.first.date }
        if (leftOut.isNotEmpty()) {
            col.addView(section(L("Left out ({0}) — other bookings from {1}", leftOut.size, r.name)))
            val c = card()
            leftOut.take(40).forEachIndexed { i, (t, why) ->
                if (i > 0) c.addView(divider())
                val h = hbox()
                val rr = row(date(t.date), money(t.amount, true), SUB, sub = I18n.tr(why) + (t.purpose.takeIf { it.isNotBlank() }?.let { " · ${it.take(40)}" } ?: ""))
                clickable(rr) { open(Page.Booking(t.id)) }
                h.addView(rr, lp(0, weight = 1f))
                h.addView(chip(L("＋ Add")) { write { store.setSetting("rlink:${t.id}", r.id); AppLog.i("booking added back to a recurring payment") } },
                    lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
                c.addView(h)
            }
            col.addView(c)
            col.addView(text(L("Left out: a different amount than usual, a second booking in the same period, another day than usual, or a text ") +
                L("without the word its bookings share. They count as normal spending."), 12f, SUB).apply { setPadding(dp(16), dp(2), dp(16), 0) })
        }
    }

    /** move selected bookings of [from] to another recurring payment */
    private fun moveBookings(s: State, from: RecItem, l: List<Tx>) {
        val cands = s.recs.filter { it.id != from.id && it.status != RecStatus.REJECTED && it.sign == from.sign }.sortedBy { it.name.lowercase() }
        if (cands.isEmpty()) { Ui.message(this, L("Move"), L("There is no other recurring payment in this direction. Use “New recurring payment from them…”.")); return }
        AlertDialog.Builder(this).setTitle(L("Move {0} booking{1} to …", l.size, if (l.size == 1) "" else "s"))
            .setItems(cands.map { "${it.name} · ${money(it.effAmount, true)} ${L(it.period.label)}" }.toTypedArray()) { _, i ->
                recSel = null
                write { for (t in l) store.setSetting("rlink:${t.id}", cands[i].id); AppLog.i("${l.size} bookings moved to another recurring payment") }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    /** a new recurring payment made of the selected bookings (period from their dates, or asked) */
    private fun newRecFrom(s: State, l: List<Tx>) {
        val sorted = l.sortedBy { it.date }
        val last = sorted.last()
        fun create(p: Period) {
            Ui.askAmount(this, "${Keys.display(last)} · ${L(p.label)}", abs(last.amount), L("Expected amount (next date ≈ {0}).", date(p.step(last.date, 1)))) { a ->
                val nr = Recurring.fromBooking(last, p, abs(a), s.cat.of(last))
                recSel = null
                write { store.addRec(nr); for (t in l) store.setSetting("rlink:${t.id}", nr.id); AppLog.i("recurring made from ${l.size} bookings") }
            }
        }
        val guess = if (sorted.size >= 2) Recurring.series(sorted, s.cat::of) else null
        if (guess != null) AlertDialog.Builder(this).setTitle(L("New recurring payment"))
            .setMessage(L("{0} bookings, {1}. Use this period?", l.size, L(guess.label)))
            .setPositiveButton(L(guess.label)) { _, _ -> create(guess) }
            .setNeutralButton(L("Other period…")) { _, _ -> pickPeriod { create(it) } }
            .setNegativeButton(L("Cancel"), null).show()
        else pickPeriod { create(it) }
    }

    private fun liquidityPage(s: State) {
        val col = page(L("Liquidity forecast"))
        val fc = s.fc
        val proj = Projection.compute(fc, s.recs, s.data.txs, s.data.budgets)
        val c = card()
        c.addView(row(L("Balance today"), money(fc.balance), if (fc.balance < 0) RED else TEXT, sub = L("data as of {0}", date(fc.asOf))))
        c.addView(row(L("Lowest point"), money(proj.low.balance), if (proj.low.balance < 0) RED else TEXT, sub = L("on {0}", date(proj.low.date))))
        c.addView(row(L("In 6 months"), money(proj.points.last().balance), amountColor(proj.points.last().balance - fc.balance), sub = date(proj.points.last().date)))
        col.addView(c)
        chartCard(col, L("Balance, next 6 months"), proj.points.map { it.date to it.balance }, markers = planMarkers(s, proj.points.last().date), color =
            if (proj.low.balance < 0) RED else ACCENT, zero = true, dots = false)

        col.addView(section(L("Assumptions per month")))
        val a = card()
        a.addView(row(L("Recurring income"), money(fc.fixedMonthlyIn, true), GREEN, sub = L("confirmed, constant")))
        a.addView(row(L("Fixed costs"), money(fc.fixedMonthlyOut, true), RED, sub = L("confirmed, until their end date")))
        a.addView(row(L("Budgets"), money(-proj.monthlyBudgets, true), RED, sub = if (proj.monthlyBudgets == 0L) L("none set — variable spending is missing") else L("beyond their recurring payments, spent evenly over the days")))
        a.addView(divider())
        val net = fc.fixedMonthlyIn + fc.fixedMonthlyOut - proj.monthlyBudgets
        a.addView(row(L("Per month"), money(net, true), amountColor(net), bold = true))
        actionRow(a, L("Budgets"), if (proj.monthlyBudgets == 0L) L("tip: “{0}”", L("Use average spending as budgets")) else L("change them")) { pages.clear(); tab = 2; render() }
        col.addView(a)

        col.addView(section(L("End of month")))
        val m = card()
        for (p in proj.monthEnds) {
            m.addView(row(p.date.month.getDisplayName(TextStyle.FULL, I18n.locale) + " " + p.date.year, money(p.balance), if (p.balance < 0) RED else TEXT,
                sub = date(p.date)))
        }
        col.addView(m)
        col.addView(text(L("Only confirmed recurring items and your budgets are projected; other income and spending are not. ") +
            L("Overdue items count today."), 12.5f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) })
    }

    private fun takeOverBudgets(s: State) {
        val sugg = Budgets.suggest(s.fc.today, s.data.txs, s.recs, s.fc.accounts.map { it.id }.toSet(), s.cat::of, treat = s.treat::of) { s.fc.countedPart[it.id] ?: it.amount }
        if (sugg.isEmpty()) { Ui.message(this, L("Budgets"), L("Not enough data: the last three complete months are needed.")); return }
        val lines = sugg.entries.sortedByDescending { it.value }.joinToString("\n") { (c, v) ->
            "${Categories.name(c)}   ${money(v)}" + (s.data.budgets[c]?.let { L(" (now {0})", money(it)) } ?: "")
        }
        AlertDialog.Builder(this).setTitle(L("Average spending per month"))
            .setMessage(L("Last 3 complete months, recurring payments included (without transfers). ") +
                L("Categories with only recurring payments (rent, insurance …) get no budget here; set one by hand if you want.\n\n{0}", lines))
            .setPositiveButton(L("Add missing")) { _, _ -> write { for ((c, v) in sugg) if (c !in s.data.budgets) store.setBudget(c, v) } }
            .setNeutralButton(L("Replace all")) { _, _ -> write { for ((c, v) in sugg) store.setBudget(c, v) } }
            .setNegativeButton(L("Cancel"), null).show()
    }

    // ---------------------------------------------------------------- accounts

    private fun accountsDialog() {
        val s = st ?: return
        val accs = s.data.accounts
        if (accs.isEmpty()) { Ui.message(this, L("Accounts"), L("No accounts yet. Import a bank export first.")); return }
        val sourceOf = s.fc.sources.flatMap { src -> src.accounts.map { it.id to src } }.toMap()
        val items = accs.map { a ->
            val src = sourceOf[a.id]
            "${accountLabel(a)}\n${a.balance?.let { money(it) } ?: L("no balance")}" +
                (if (a.manualBalance) L(" · set by you {0}", date(a.balanceDate)) else "") +
                (if (src != null) L(" · {0} data as of {1}", src.name, date(src.asOf)) else "") +
                (if (!a.include) L(" · not counted") else "") + (if (a.currency != "EUR") " · ${a.currency}" else "")
        }
        AlertDialog.Builder(this).setTitle(L("Accounts & balances"))
            .setItems(items.toTypedArray()) { _, i -> accountOptions(accs[i]) }
            .setNegativeButton(L("Close"), null).show()
    }

    private fun accountOptions(a: Account) {
        val opts = arrayOf(L("Set today's balance"), if (a.include) L("Don't count in Spielraum") else L("Count in Spielraum"), L("Rename"), L("Delete account and its bookings"))
        AlertDialog.Builder(this).setTitle(accountLabel(a)).setItems(opts) { _, i ->
            when (i) {
                0 -> Ui.askAmount(this, L("Balance today"), a.balance, L("Current balance of {0} (negative with a minus). ", accountLabel(a)) +
                    L("Payments expected before today are then assumed to be in it.")) { c ->
                    write { store.saveAccount(a.copy(balance = c, balanceDate = LocalDate.now(), manualBalance = true)) }
                }
                1 -> write { store.saveAccount(a.copy(include = !a.include)) }
                2 -> {
                    val input = EditText(this).apply { setText(accountLabel(a)); setSingleLine() }
                    val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
                    AlertDialog.Builder(this).setTitle(L("Rename")).setView(box)
                        .setPositiveButton("OK") { _, _ -> write { store.saveAccount(a.copy(name = input.text.toString().trim().ifEmpty { a.name })) } }
                        .setNegativeButton(L("Cancel"), null).show()
                }
                3 -> AlertDialog.Builder(this).setTitle(L("Delete {0}?", accountLabel(a))).setMessage(L("Its bookings are removed from Spielraum. You can import them again later."))
                    .setPositiveButton(L("Delete")) { _, _ -> write { store.deleteAccount(a.id) } }
                    .setNegativeButton(L("Cancel"), null).show()
            }
        }.show()
    }

    // ---------------------------------------------------------------- backup

    private fun backupDialog() {
        val s = st ?: return
        val pw = s.settings[Keys2.BACKUP_PW]
        if (pw == null) { askNewPassword { backup(auto = false) }; return }
        AlertDialog.Builder(this).setTitle(L("Backup"))
            .setMessage(L("Saves all data as an AES-encrypted ZIP to Download/Spielraum. It opens in Spielraum (⋮ → Restore backup) ") +
                L("or in 7-Zip with your backup password.\n\nAn automatic backup is made after each import (once a day)."))
            .setPositiveButton(L("Back up now")) { _, _ -> backup(auto = false) }
            .setNeutralButton(L("Change password")) { _, _ -> askNewPassword(null) }
            .setNegativeButton(L("Close"), null).show()
    }

    private fun askNewPassword(then: (() -> Unit)?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text(L("Backups are encrypted with this password (AES-256). Keep it safe: without it a backup cannot be opened. ") +
            L("It is stored in the app so automatic backups can use it."), 14f, SUB))
        fun pwField(hint: String) = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; this.hint = hint
        }
        val p1 = pwField(L("Password")); val p2 = pwField(L("Repeat password"))
        box.addView(p1); box.addView(p2)
        AlertDialog.Builder(this).setTitle(L("Backup password")).setView(box)
            .setPositiveButton("OK") { _, _ ->
                val a = p1.text.toString(); val b = p2.text.toString()
                when {
                    a.length < 6 -> Ui.message(this, L("Backup password"), L("Please use at least 6 characters."))
                    a != b -> Ui.message(this, L("Backup password"), L("The two passwords differ."))
                    else -> Ui.bg.execute {
                        store.setSetting(Keys2.BACKUP_PW, a)
                        AppLog.i("backup password set")
                        reload { then?.invoke() }
                    }
                }
            }.setNegativeButton(L("Cancel"), null).show()
    }

    /** writes a backup ZIP to Download/Spielraum (on the background thread) */
    private fun backup(auto: Boolean) {
        Ui.bg.execute {
            try {
                val pw = store.settings()[Keys2.BACKUP_PW] ?: return@execute
                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date())
                val prof = Profiles.active(this)
                val name = if (prof.id == Profiles.MAIN) "spielraum-backup-$stamp.zip" else "spielraum-${Text.squash(prof.name, 20)}-backup-$stamp.zip"
                val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "?" }
                val zip = AppLog.timed("backup") {
                    SecureZip.write(listOf(
                        "spielraum.db" to store.snapshot(),
                        "README.txt" to L("Spielraum {0} backup of {1}. Restore: Spielraum ⋮ → Restore backup.\n", version, stamp).toByteArray()), pw)
                }
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Spielraum")
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw java.io.IOException("cannot create $name")
                contentResolver.openOutputStream(uri, "w")!!.use { it.write(zip) }
                store.setSetting(Keys2.LAST_AUTO_BACKUP, LocalDate.now().toString())
                AppLog.i("backup saved (${zip.size} bytes, auto=$auto)")
                runOnUiThread {
                    if (auto) Toast.makeText(this, L("Backup saved: Download/Spielraum/{0}", name), Toast.LENGTH_LONG).show()
                    else AlertDialog.Builder(this).setTitle(L("Backup saved")).setMessage(L("Download/Spielraum/{0}", name))
                        .setPositiveButton("OK", null)
                        .setNeutralButton(L("Share")) { _, _ ->
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "application/zip"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(send, L("Share backup")))
                        }.show()
                }
            } catch (e: Throwable) {
                AppLog.e("backup failed", e)
                runOnUiThread { Ui.error(this, L("Backup failed"), e) }
            }
        }
    }

    private fun restore(uri: Uri) {
        Ui.bg.execute {
            try {
                val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                if (!SecureZip.isEncrypted(bytes)) { restoreFrom(bytes, null); return@execute }
                val saved = store.settings()[Keys2.BACKUP_PW]
                val ok = saved != null && try { SecureZip.read(bytes, saved); true } catch (_: SecureZip.WrongPassword) { false }
                runOnUiThread {
                    if (ok) confirmRestore(bytes, saved)
                    else {
                        val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; hint = L("Backup password") }
                        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
                        AlertDialog.Builder(this).setTitle(L("Password of the backup")).setView(box)
                            .setPositiveButton("OK") { _, _ -> confirmRestore(bytes, input.text.toString()) }
                            .setNegativeButton(L("Cancel"), null).show()
                    }
                }
            } catch (e: Throwable) {
                AppLog.e("restore failed", e)
                runOnUiThread { Ui.error(this, L("Restore failed"), e) }
            }
        }
    }

    private fun confirmRestore(bytes: ByteArray, pw: String?) {
        AlertDialog.Builder(this).setTitle(L("Restore backup?"))
            .setMessage(L("All data on this phone is replaced by the backup."))
            .setPositiveButton(L("Restore")) { _, _ -> Ui.bg.execute { restoreFrom(bytes, pw) } }
            .setNegativeButton(L("Cancel"), null).show()
    }

    /** on the background thread */
    private fun restoreFrom(bytes: ByteArray, pw: String?) {
        try {
            val files = SecureZip.read(bytes, pw)
            val db = files["spielraum.db"] ?: throw IllegalArgumentException(L("This ZIP is not a Spielraum backup."))
            store.restore(db)
            if (pw != null) store.setSetting(Keys2.BACKUP_PW, pw)
            AppLog.i("backup restored (${db.size} bytes)")
            // the PIN lock is not part of a backup: off after a restore, then ask again
            val hadLock = AppLock.enabled(this)
            AppLock.clear(this); AppLock.setAsked(this)
            reload { lockAfterRestore(hadLock) }
        } catch (e: SecureZip.WrongPassword) {
            runOnUiThread { Ui.message(this, L("Restore"), L("Wrong password.")) }
        } catch (e: app.spielraum.core.TooNewData) {
            AppLog.w("restore refused: data from a newer version")
            runOnUiThread { Ui.message(this, L("Restore failed"), L(DataFormat.TOO_NEW_BACKUP)) }
        } catch (e: Throwable) {
            AppLog.e("restore failed", e)
            runOnUiThread { Ui.error(this, L("Restore failed"), e) }
        }
    }

    // ---------------------------------------------------------------- import

    private fun pickFiles(req: Int) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, req == REQ_IMPORT)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, req)
        } catch (e: Exception) {
            Ui.error(this, L("No file picker"), e)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        // the file picker may have been open so long that the app is locked now
        whenUnlocked(requestCode, data)
    }

    private fun filesPicked(requestCode: Int, data: Intent) {
        val uris = ArrayList<Uri>()
        data.clipData?.let { cd -> for (k in 0 until cd.itemCount) uris.add(cd.getItemAt(k).uri) }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }
        when (requestCode) {
            REQ_IMPORT -> importUris(uris)
            REQ_RESTORE -> uris.firstOrNull()?.let { restore(it) }
        }
    }

    @Suppress("DEPRECATION")
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val uris = ArrayList<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (stream != null) uris.add(stream)
                else if (Links.hasLinks(text)) { confirmLinks(text!!); return }
                else if (text != null && text.contains("assignments")) { importAiAnswer(text); return }
            }
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris.addAll(it) }
            Intent.ACTION_VIEW -> intent.data?.let { u -> if (u.scheme == Links.SCHEME) { confirmLinks(intent.dataString ?: ""); return } else uris.add(u) }
        }
        if (uris.isNotEmpty()) importUris(uris)
    }

    private fun displayName(uri: Uri): String = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "file"
    } catch (_: Exception) { uri.lastPathSegment ?: "file" }

    private fun importUris(uris: List<Uri>) {
        Toast.makeText(this, L("Importing …"), Toast.LENGTH_SHORT).show()
        Ui.bg.execute {
            val known = store.load().accounts.map { it.id }.toSet()
            val lines = ArrayList<String>()
            var total = 0
            for (uri in uris) {
                val name = displayName(uri)
                try {
                    val bytes = contentResolver.openInputStream(uri)!!.use { inp ->
                        val b = inp.readBytes()
                        if (b.size > 50 shl 20) throw ImportError(L("{0} is larger than 50 MB.", name))
                        b
                    }
                    if (SecureZip.isEncrypted(bytes)) throw ImportError(L("{0} is an encrypted ZIP — to restore a backup use ⋮ → Restore backup.", name))
                    val r = AppLog.timed("parse ${bytes.size} bytes") { Importers.read(bytes, name) }
                    val added = store.addImport(r)
                    val dups = Manual.duplicates(store.load().txs.filter { Manual.isManual(it) }, r.txs)
                    if (dups.isNotEmpty()) runOnUiThread {
                        AlertDialog.Builder(this).setTitle(L("Bookings added by hand"))
                            .setMessage(if (dups.size == 1) L("A booking you added by hand is now in the import. Replace it with the imported one? (Otherwise it counts twice.)") else L("{0} bookings you added by hand are now in the import. Replace them with the imported ones? (Otherwise they count twice.)", dups.size))
                            .setPositiveButton(L("Replace")) { _, _ -> write { for (id in dups.keys) store.deleteTx(id); AppLog.i("${dups.size} manual bookings replaced") } }
                            .setNegativeButton(L("Keep both"), null).show()
                    }
                    total += added
                    AppLog.i("import: ${r.format}, ${r.accounts.size} accounts, ${r.txs.size} tx, $added new, ${r.skipped} skipped")
                    lines.add(L("{0}\n{1}: {2} bookings, {3} new", name, r.format, r.txs.size, added) +
                        (if (r.txs.size > added) L(" ({0} already there)", r.txs.size - added) else "") +
                        (if (r.skipped > 0) L(", {0} pending/declined skipped", r.skipped) else "") +
                        (r.txs.minOfOrNull { it.date }?.let { "\n${date(it)} – ${date(r.txs.maxOf { t -> t.date })}" } ?: ""))
                } catch (e: ImportError) {
                    AppLog.w("import rejected: ${e.message}")
                    lines.add("$name\n✕ ${I18n.tr(e.message ?: "")}")
                } catch (e: Throwable) {
                    AppLog.e("import failed", e)
                    lines.add(L("{0}\n✕ Could not read the file: {1}", name, e.message ?: e))
                }
            }
            val settings = store.settings()
            if (total > 0 && settings[Keys2.BACKUP_PW] != null && settings[Keys2.LAST_AUTO_BACKUP] != LocalDate.now().toString() && !Profiles.active(this).demo) backup(auto = true)
            runOnUiThread {
                reload { s ->
                    val sugg = s.recs.count { it.status == RecStatus.SUGGESTED && it.active }
                    var msg = lines.joinToString("\n\n")
                    if (total > 0 && sugg > 0) msg += L("\n\n{0} possible recurring payments to review.", sugg)
                    val fresh = s.data.accounts.filter { it.id !in known && it.currency == "EUR" }
                    AlertDialog.Builder(this).setTitle(if (total > 0) L("Imported") else L("Import")).setMessage(msg)
                        .setPositiveButton("OK", null)
                        .apply { if (total > 0 && sugg > 0) setNeutralButton(L("Review")) { _, _ -> tab = 1; render() } }
                        .setOnDismissListener { askAccountUse(fresh) { if (total > 0) offerLock() } }
                        .show()
                }
            }
        }
    }

    companion object {
        /** opened or shared with the app (not a result of the file picker) */
        private const val INTENT = 0
        const val REQ_IMPORT = 1
        const val REQ_RESTORE = 2
        /** a source (bank) whose newest data is older than this gets a reminder */
        const val STALE_DAYS = 7L

        val EXPLAIN get() = if (I18n.de) EXPLAIN_DE else EXPLAIN_EN
        val HELP get() = if (I18n.de) HELP_DE else HELP_EN

        private val EXPLAIN_EN = """
The Spielraum is what you can still spend in this cycle without becoming poorer — what goes into your pots and what is still in your budgets is already taken off. It comes from the cycle's income, not from your balance:

  Income received
+ Income still expected (confirmed recurring income)
− Fixed costs paid
− Fixed costs still due (confirmed recurring payments)
− Spending in budgets so far (categories with a budget)
− What is still free in your budgets (a budget covers all of its category, recurring payments too; those still due are counted once, as fixed costs)
− Other variable spending (categories without a budget)
− Transfers to accounts that are not counted
− Deposits into pots (what you pay from a pot does not count here; what goes beyond what a pot can pay does)
+ Money taken out of a pot, or a budget overrun a balancing pot pays for now
= Spielraum

If you spend exactly the Spielraum, you end the cycle no poorer: your balance is then higher by what went into pots and what is left of your budgets (and lower by what a pot advanced) — that money is still there, it is just set aside.

Planned payments (Overview → Planned) count in the cycle they are due in, until a matching booking appears. “Save up for it” spreads the amount over the days until its date instead: every cycle sets aside its share, and the purchase itself is then paid from those savings.

Some bookings are kept out of the Spielraum (open a booking → “In the Spielraum”), e.g. tax refunds (the default for the category Tax refunds). Money you expect back for a payment (deposit, business trip, returned goods, friends paying their share: open the payment → “Expect money back…”) stays out too — only the part that does not come back counts, and the money that comes back does not count. If less comes back and you close it, the missing part counts in that cycle. All of it stays in the balance and in Liquidity, which also shows what is still to come back.

The cycle runs from your main income to the day before the next one (or a calendar month / a fixed start day: ⋮ → Cycle).

Liquidity is shown separately: the balance at the start of the cycle, today, the lowest point until the cycle's end (fixed costs on their days, budgets spread over the days) and the expected balance at the end. A positive Spielraum with a negative lowest point means the money comes in too late.
""".trim()

        private val HELP_EN = """
Spielraum reads exports from your online banking. Export as long a period as possible (6–12 months) so recurring payments can be recognised. Overlapping exports are fine: bookings that are already there are skipped.

VOLKSBANK / VR BANK
In the online banking in the browser:
1. Open your Girokonto → Umsätze (transactions).
2. Set the period (e.g. the last 12 months) with the filter / search.
3. Use the export / download button and choose CSV. CAMT (XML or ZIP) also works.
4. Open the file with Spielraum (share it or “Open with”), or import it with ⤓ at the top.
The VR Banking app may also offer the export in the account's menu.

REVOLUT
In the Revolut app:
1. Open your EUR account on the home screen.
2. ⋯ (More) → Statement.
3. Choose “Excel” (this gives a CSV file), not PDF, and the period.
4. Share the file to Spielraum, or save it and import it with ⤓.
Each currency / pocket becomes its own account; only EUR accounts are counted.

TRADE REPUBLIC
In the Trade Republic app:
1. Tap the profile icon at the top → Kontoauszüge (statements).
2. Transaktionsexport (transaction export), choose the period (e.g. since opening the account).
3. Tap “Erstellen” (create) and save or share the file.
4. Import it with ⤓, or share it to Spielraum.
Only euro bookings of the cash account are taken: card payments, transfers, interest, dividends and buys/sells (as savings & investing). The file has no balance; set it by hand if you like.

OTHER BANKS
Most German banks can export CAMT.053 (XML) or a CSV with “Buchungstag” and “Betrag”; both usually work.

Not supported: PDF statements, MT940, Excel .xlsx.
""".trim()

        private val EXPLAIN_DE = """
Der Spielraum ist der Betrag, den du in diesem Zyklus noch ausgeben kannst, ohne ärmer zu werden – was in deine Töpfe geht und was noch in deinen Budgets steht, ist schon abgezogen. Er ergibt sich aus den Einnahmen des Zyklus, nicht aus deinem Kontostand:

  Erhaltene Einnahmen
+ Noch erwartete Einnahmen (bestätigte wiederkehrende Einnahmen)
− Bezahlte Fixkosten
− Noch offene Fixkosten (bestätigte wiederkehrende Zahlungen)
− Ausgaben in Budgets bisher (Kategorien mit Budget)
− Was in deinen Budgets noch frei ist (ein Budget umfasst seine ganze Kategorie, auch wiederkehrende Zahlungen; noch offene zählen nur einmal, nämlich als Fixkosten)
− Sonstige variable Ausgaben (Kategorien ohne Budget)
− Umbuchungen auf Konten, die nicht mitzählen
− Einzahlungen in Töpfe (was du aus einem Topf bezahlst, zählt hier nicht; was über den Topf hinausgeht, schon)
+ Aus einem Topf herausgenommenes Geld, oder eine Budget-Überschreitung, die ein Ausgleichstopf jetzt bezahlt
= Spielraum

Gibst du genau den Spielraum aus, bist du am Ende des Zyklus nicht ärmer: Dein Kontostand ist dann um das höher, was in Töpfe ging und von den Budgets übrig ist (und um das niedriger, was ein Topf vorgestreckt hat) – dieses Geld ist noch da, nur schon verplant.

Geplante Zahlungen (Übersicht → Geplant) zählen in dem Zyklus, in dem sie fällig sind – bis eine passende Buchung auftaucht. Mit „Dafür ansparen“ wird der Betrag stattdessen auf die Tage bis zum Termin verteilt: Jeder Zyklus legt seinen Anteil zurück, und der Kauf wird später aus dem Angesparten bezahlt.

Manche Buchungen zählen nicht zum Spielraum (Buchung öffnen → „Im Spielraum“), z. B. Steuererstattungen (Standard für die Kategorie Steuererstattungen). Auch Geld, das du für eine Zahlung zurückerwartest (Kaution, Dienstreise, Rücksendung, Freunde zahlen ihren Anteil: Zahlung öffnen → „Rückzahlung erwarten…“), bleibt draußen: Es zählt nur der Teil, der nicht zurückkommt, und das zurückgezahlte Geld zählt nicht als Einnahme. Kommt weniger zurück und du schließt die Rückzahlung ab, zählt der fehlende Teil in diesem Zyklus. Im Kontostand und in der Liquidität ist alles enthalten; dort siehst du auch, was noch zurückkommt.

Der Zyklus läuft von deiner Haupteinnahme bis zum Tag vor der nächsten (oder einen Kalendermonat lang bzw. ab einem festen Starttag: ⋮ → Zyklus).

Die Liquidität wird getrennt angezeigt: der Kontostand zu Beginn des Zyklus, heute, der Tiefpunkt bis zum Zyklusende (Fixkosten an ihren Tagen, Budgets über die Tage verteilt) und der erwartete Kontostand am Ende. Ist der Spielraum positiv, der Tiefpunkt aber negativ, kommt das Geld zu spät.
""".trim()

        private val HELP_DE = """
Spielraum liest Exporte aus deinem Online-Banking. Exportiere einen möglichst langen Zeitraum (6–12 Monate), damit wiederkehrende Zahlungen erkannt werden. Überlappende Exporte sind kein Problem: Buchungen, die schon da sind, werden übersprungen.

VOLKSBANK / VR BANK
Im Online-Banking im Browser:
1. Girokonto → Umsätze öffnen.
2. Über Filter / Suche den Zeitraum einstellen (z. B. die letzten 12 Monate).
3. Über „Export“ bzw. „Download“ das Format CSV wählen. CAMT (XML oder ZIP) geht auch.
4. Die Datei mit Spielraum öffnen (teilen oder „Öffnen mit“) oder oben mit ⤓ importieren.
Auch in der VR-Banking-App gibt es den Export eventuell im Menü des Kontos.

REVOLUT
In der Revolut-App:
1. Auf dem Startbildschirm dein EUR-Konto öffnen.
2. ⋯ (Mehr) → Kontoauszug.
3. „Excel“ wählen (das ergibt eine CSV-Datei, kein PDF) und den Zeitraum festlegen.
4. Die Datei mit Spielraum teilen oder speichern und mit ⤓ importieren.
Jede Währung und jeder Pocket wird ein eigenes Konto; nur EUR-Konten zählen.

TRADE REPUBLIC
In der Trade-Republic-App:
1. Oben auf das Profilsymbol tippen → Kontoauszüge.
2. Transaktionsexport wählen und den Zeitraum festlegen (z. B. seit Kontoeröffnung).
3. Auf „Erstellen“ tippen und die Datei speichern oder teilen.
4. Mit ⤓ importieren oder an Spielraum teilen.
Übernommen werden nur Euro-Buchungen des Verrechnungskontos: Kartenzahlungen, Überweisungen, Zinsen, Dividenden sowie Käufe und Verkäufe (als Sparen & Anlegen). Die Datei enthält keinen Kontostand; du kannst ihn von Hand eintragen.

ANDERE BANKEN
Die meisten deutschen Banken können CAMT.053 (XML) oder eine CSV-Datei mit „Buchungstag“ und „Betrag“ exportieren; beides funktioniert in der Regel.

Nicht unterstützt: PDF-Kontoauszüge, MT940, Excel-Dateien (.xlsx).
""".trim()

    }
}
