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
import app.spielraum.core.Search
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
            val reserves: List<Reserve> = emptyList(), val deficitPlans: List<DeficitPlan> = emptyList(), val prevStarts: List<LocalDate> = emptyList()) {
    val txs: List<Tx> = data.txs.sortedWith(compareByDescending<Tx> { it.date }.thenByDescending { it.sortKey })
    val accountName: Map<String, String> = data.accounts.associate { it.id to it.name }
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

        fun compute(store: Store): State {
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
            val asOf = Sources.asOfByAccount(Sources.all(data0.accounts, data0.txs))
            Recurring.links = settings.filter { it.key.startsWith("rlink:") }.mapKeys { it.key.removePrefix("rlink:") }
            Recurring.profiles = emptyMap()
            val split = settings.filter { it.key.startsWith("split:") }.map { it.key.removePrefix("split:") }.toSet()
            val treat = Treatment(
                settings.filter { it.key.startsWith("treat:") }.mapNotNull { (k, v) -> runCatching { k.removePrefix("treat:") to Treat.valueOf(v) }.getOrNull() }.toMap(),
                settings.filter { it.key.startsWith("cattreat:") }.mapNotNull { (k, v) -> runCatching { k.removePrefix("cattreat:") to Treat.valueOf(v) }.getOrNull() }.toMap(),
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
                return compute(store)
            }
            // a booking added by hand with a date in the future is an expected one (1.4 counted it at once)
            val future = data0.txs.filter { Manual.isManual(it) && it.date.isAfter(today) }
            if (future.isNotEmpty()) {
                for (t in future) { store.savePlan(Manual.toPlan(t, today, t.categoryOverride ?: cat.of(t))); store.deleteTx(t.id) }
                AppLog.i("${future.size} future manual bookings became expected entries")
                return compute(store)
            }
            val detected = Recurring.detect(data0.txs.filter { treat.of(it) == Treat.COUNT }, cat::of, dataEnd = { a -> asOf[a] ?: today }, split = split)
            // which bookings really belong to each item: usual amount, one per period, a shared word
            val merged = Recurring.applyProfiles(Recurring.merge(data0.recs, detected, data0.txs), data0.txs)
            store.saveRecs(merged)
            if (Profiles.confirmDemo(store, merged)) return compute(store)
            // a category chosen on a recurring payment applies to all its bookings
            val (catTxs, recs) = Recurring.withCategories(data0.txs, merged,
                settings.filter { it.key.startsWith("reccat:") }.mapKeys { it.key.removePrefix("reccat:") })
            val data1 = if (catTxs === data0.txs) data0 else data0.copy(txs = catTxs)
            // plans put aside on arrival: a setting carries the flag (the table has no column)
            val data = if (data1.plans.any { settings["plan_aside:" + it.id] == "1" }) data1.copy(plans = data1.plans.map { if (settings["plan_aside:" + it.id] == "1") it.copy(setAside = true) else it }) else data1
            val cycle = Cycles.current(today, modeOf(settings), settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1, recs, data.txs, settings[Keys2.MAIN_INCOME])
            val accounts = Manual.effectiveAccounts(data.accounts, data.txs, today)
            val skipped = settings.filter { it.key.startsWith("skip:") }.mapKeys { it.key.removePrefix("skip:") }
                .mapValues { (_, v) -> v.split(',').mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet() }
            // budget carry-over: shares of earlier results, by the previous cycles' starts (newest first)
            val prevCycles = History.cycles(cycle, data.txs, settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1, 4).reversed()
            val entries = Carry.parse(settings)
            val carries = Carry.applied(entries, prevCycles.map { it.start }).filterKeys { it in data.budgets }
            val reserves = Reserves.parse(settings)
            val deficitPlans = Deficit.parse(settings)
            val startsAll = History.cycles(cycle, data.txs, settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1, 12).reversed().map { it.start }
            val repay = Deficit.repaymentNow(deficitPlans, listOf(cycle.start) + startsAll)
            val release = Reserves.releasedIn(reserves, cycle.start, cycle.end)
            val fc = Forecaster.compute(today, cycle, accounts, data.txs, recs, data.budgets, cat::of, treat::of, data.plans, skipped, carries,
                Reserves.asideByTx(reserves), release, repay)
            // expected income put aside on arrival: when its booking is there, the reserve is made (once)
            var made = false
            for (ps in fc.plans) {
                if (!ps.plan.setAside || ps.plan.amount <= 0) continue
                for (t in ps.txs) {
                    if (t.amount <= 0 || reserves.any { it.tx == t.id }) continue
                    val r = Reserve("a" + Math.abs((ps.plan.id + t.id).hashCode()).toString(36), ps.plan.name, t.amount, t.date, t.id, ps.plan.id)
                    store.setSetting(Reserves.key(r.id), Reserves.value(r)); made = true
                }
            }
            if (made) return compute(store)
            val avg = Budgets.average(today, data.txs, recs, fc.accounts.map { it.id }.toSet(), cat::of, treat = treat::of, amountOf = { fc.countedPart[it.id] ?: it.amount })
            // the previous cycle's results, once its data is complete
            val prev = prevCycles.first()
            val first = data.txs.minOfOrNull { it.date }
            val complete = fc.asOf?.let { !it.isBefore(prev.end) } == true && first != null && !first.isAfter(prev.start)
            val pending = ArrayList<app.spielraum.core.CarryResult>()
            if (complete && data.budgets.isNotEmpty()) {
                val prevCarry = Carry.applied(entries, prevCycles.drop(1).map { it.start })
                val counted = fc.accounts.map { it.id }.toSet()
                var decided = false
                for ((c, limit) in data.budgets) {
                    if (entries.any { it.category == c && abs(ChronoUnit.DAYS.between(it.from, prev.start)) <= 7 }) continue
                    val spent = History.split(prev, c, data.txs, recs, counted, cat::of, treat::of) { fc.countedPart[it.id] ?: it.amount }.total
                    val r = app.spielraum.core.CarryResult(c, prev, limit + (prevCarry[c] ?: 0), spent)
                    val mode = Carry.mode(settings, c)
                    if (mode != CarryMode.OFF) {
                        val amount = Carry.proposal(mode, r.result)
                        store.setSetting(Carry.key(c, prev.start), Carry.value(amount ?: 0, if (amount == null) 0 else Carry.spread(settings)))
                        decided = true
                    } else if (abs(r.result) >= 100) pending.add(r)
                }
                if (decided) { AppLog.i("budget carry-over applied for the cycle of ${prev.start}"); return compute(store) }
            }
            return State(data, settings, cat, recs, fc, avg, treat, accounts, pending, reserves, deficitPlans, startsAll)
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
    private val scrollPos = IntArray(4)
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
        object Reserve : Page()
        object DeficitPage : Page()
    }
    private val pages = ArrayList<Page>()
    private fun open(p: Page) { pages.add(p); pageQuery = ""; recSel = null; render() }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        AppLog.init(this)
        Ui.init(this)
        store = Store(this, Profiles.active(this).dbName)
        tab = saved?.getInt("tab") ?: 0
        window.statusBarColor = BG
        window.navigationBarColor = CARD
        @Suppress("DEPRECATION")
        if (!Ui.night) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContentView(shell())
        reload()
        if (saved == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", tab)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (pages.isNotEmpty()) { pages.removeAt(pages.size - 1); render() }
        else if (tab != 0) { tab = 0; render() } else @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        // a new day changes "today" in the forecast
        if (st != null && st!!.fc.today != LocalDate.now()) reload()
    }

    // ---------------------------------------------------------------- shell

    private fun shell(): View {
        val root = vbox().apply { setBackgroundColor(BG) }
        val bar = hbox().apply { setPadding(dp(16), dp(8), dp(4), dp(4)) }
        topBar = bar
        titleView = text("Spielraum", 22f, TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        clickable(titleView) { if (Profiles.list(this).size > 1) profilesDialog() }
        bar.addView(titleView, lp(0, weight = 1f))
        addBtn = button("＋", filled = false) { addForTab() }.apply { setPadding(dp(14), dp(6), dp(14), dp(6)) }
        bar.addView(addBtn)
        val imp = text("⤓", 22f, ACCENT, true).apply { setPadding(dp(14), dp(2), dp(4), dp(2)) }
        clickable(imp) { pickFiles(REQ_IMPORT) }
        bar.addView(imp)
        val more = text("⋮", 24f, TEXT).apply { setPadding(dp(14), dp(4), dp(12), dp(4)) }
        clickable(more) { menu(more) }
        bar.addView(more)
        root.addView(bar)
        content = FrameLayout(this)
        root.addView(content, lp(h = 0, weight = 1f))
        nav = hbox().apply { setBackgroundColor(CARD); setPadding(0, dp(4), 0, dp(4)) }
        listOf("◎" to "Overview", "↻" to "Recurring", "◔" to "Budgets", "≡" to "Transactions").forEachIndexed { i, (icon, label) ->
            val t = text("$icon\n$label", 12.5f, SUB).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(6)) }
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
            else -> manualBookingForm(s)
        }
    }

    private fun menu(anchor: View) {
        val p = PopupMenu(this, anchor)
        val items: List<Pair<String, () -> Unit>> = listOf(
            "Accounts & balances" to { accountsDialog() },
            "Cycle (what a “month” is)" to { cycleDialog() },
            "Categories & text rules" to { categoriesDialog() },
            "Set aside & deficit" to { open(Page.Reserve) },
            "Profiles (e.g. demo data)…" to { profilesDialog() },
            "Back up data" to { backupDialog() },
            "Restore backup" to { pickFiles(REQ_RESTORE) },
            "How to export from your bank" to { Ui.message(this, "How to export", HELP) },
            "How the Spielraum is calculated" to { Ui.message(this, "The Spielraum", EXPLAIN) },
            "Links for AI assistants" to { linksHelp() },
            "Share log" to { AppLog.share(this) },
            "About" to { about() },
            "Delete all data" to {
                AlertDialog.Builder(this).setTitle("Delete all data?")
                    .setMessage("All imported transactions, accounts, budgets, plans and decisions are deleted from this phone. Settings and the backup password stay.")
                    .setPositiveButton("Delete") { _, _ -> write { store.wipe(); AppLog.i("all data deleted") } }
                    .setNegativeButton("Cancel", null).show()
                Unit
            },
        )
        items.forEachIndexed { i, (label, _) -> p.menu.add(0, i, i, label) }
        p.setOnMenuItemClickListener { mi ->
            items[mi.itemId].second()
            true
        }
        p.show()
    }

    private fun about() {
        val v = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "?" }
        Ui.message(this, "Spielraum $v",
            "Tracks your fixed costs and shows how much you can still spend in this cycle.\n\n" +
                "All data stays on this phone (app storage, deleted when the app is uninstalled): the app has no internet permission. " +
                "Data comes only from bank exports you import (Volksbank CSV, Revolut CSV, CAMT XML).\n\n" +
                "Backups: ⋮ → Back up data (password-protected ZIP in Download/Spielraum).\n\nFor problems: ⋮ → Share log, and send the file.")
    }

    // ---------------------------------------------------------------- profiles, links

    private fun profilesDialog() {
        val list = Profiles.list(this)
        val act = Profiles.active(this)
        val labels = list.map { (if (it.id == act.id) "● " else "○ ") + it.name + (if (it.demo) "  (demo)" else "") } +
            listOf("＋ New empty profile…", "＋ Demo profile (test data)")
        AlertDialog.Builder(this).setTitle("Profiles")
            .setItems(labels.toTypedArray()) { _, i ->
                when {
                    i < list.size -> profileOptions(list[i], list[i].id == act.id)
                    i == list.size -> askText("New profile", "Name, e.g. Household", "") { n -> switchProfile(Profiles.add(this, n, false)) }
                    else -> createDemo()
                }
            }
            .setNegativeButton("Help") { _, _ ->
                Ui.message(this, "Profiles", "Each profile has its own data (bookings, decisions, budgets, plans, backup password). " +
                    "The demo profile is filled with test data relative to the day it was made; “Reset demo data” makes it current again. " +
                    "Use it to try things out, or to describe a problem so it can be reproduced. Your own data is never touched.")
            }.show()
    }

    private fun profileOptions(p: Profiles.Profile, active: Boolean) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        if (!active) acts.add("Switch to ${p.name}" to { switchProfile(p) })
        acts.add("Rename…" to { askText("Rename", "Name", p.name) { n -> Profiles.update(this, p.copy(name = n)); render() } })
        if (p.demo) acts.add("Reset demo data to today" to { resetDemo(p) })
        if (p.id != Profiles.MAIN) acts.add("Delete…" to {
            AlertDialog.Builder(this).setTitle("Delete the profile ${p.name}?")
                .setMessage("All its data is deleted from this phone.")
                .setPositiveButton("Delete") { _, _ ->
                    val main = Profiles.list(this).first { it.id == Profiles.MAIN }
                    if (active) switchProfile(main) { Profiles.remove(this, p.id) } else { Profiles.remove(this, p.id); render() }
                    AppLog.i("profile deleted")
                }.setNegativeButton("Cancel", null).show()
            Unit
        })
        AlertDialog.Builder(this).setTitle(p.name).setItems(acts.map { it.first }.toTypedArray()) { _, i -> acts[i].second() }.show()
    }

    private fun askText(title: String, hint: String, value: String, onOk: (String) -> Unit) {
        val e = EditText(this).apply { this.hint = hint; setText(value); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(e) }
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("OK") { _, _ -> e.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onOk) }
            .setNegativeButton("Cancel", null).show()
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
            AlertDialog.Builder(this).setTitle("Demo profile")
                .setMessage("There is a demo profile already. Switch to it and reset its data to today?")
                .setPositiveButton("Reset and open") { _, _ -> resetDemo(existing) }
                .setNegativeButton("Cancel", null).show()
            return
        }
        val p = Profiles.add(this, "Demo", true, today.toString())
        Toast.makeText(this, "Creating demo data …", Toast.LENGTH_SHORT).show()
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
        AlertDialog.Builder(this).setTitle("Links for AI assistants")
            .setMessage(Links.FORMAT + "\n\nOpen such a link on this phone, or share / copy the text with the links to Spielraum. " +
                "You always see what will be added first.")
            .setPositiveButton("Copy format") { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Spielraum links", Links.FORMAT))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null).show()
    }

    /** entries from spielraum:// links: shown first, added only after "Add" */
    private fun confirmLinks(text: String) {
        val s = st ?: run { pendingLinks = text; return }
        val r = Links.parse(text, LocalDate.now(), s.data.accounts)
        AppLog.i("links: ${r.actions.size} entries, ${r.errors.size} errors")
        val msg = StringBuilder()
        for (a in r.actions) msg.append("• ").append(a.summary).append('\n')
        if (r.warnings.isNotEmpty()) msg.append('\n').append(r.warnings.joinToString("\n"))
        if (r.errors.isNotEmpty()) msg.append("\n\nNot added:\n").append(r.errors.joinToString("\n"))
        if (r.actions.isEmpty()) { Ui.message(this, "Spielraum link", "Nothing to add.\n\n" + msg.toString().trim()); return }
        val profiles = Profiles.list(this)
        AlertDialog.Builder(this)
            .setTitle(if (profiles.size > 1) "Add to “${Profiles.active(this).name}”?" else "Add from the link?")
            .setMessage(msg.toString().trim())
            .setPositiveButton(if (r.actions.size == 1) "Add" else "Add all ${r.actions.size}") { _, _ ->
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
            .setNegativeButton("Cancel", null).show()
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
                    st = s; render(); then?.invoke(s)
                    pendingLinks?.let { pendingLinks = null; confirmLinks(it) }
                }
            } catch (e: Throwable) {
                AppLog.e("compute failed", e)
                runOnUiThread { Ui.error(this, "Something went wrong", e) }
            }
        }
    }

    /** database change in the background, then recompute */
    private fun write(block: () -> Unit) {
        Ui.bg.execute {
            try { block() } catch (e: Throwable) {
                AppLog.e("write failed", e)
                runOnUiThread { Ui.error(this, "Could not save", e) }
            }
            reload()
        }
    }

    private fun render() {
        tabViews.forEachIndexed { i, t -> t.setTextColor(if (i == tab) ACCENT else SUB) }
        val profiles = Profiles.list(this)
        titleView.text = if (profiles.size > 1) "Spielraum · ${Profiles.active(this).name}" else "Spielraum"
        addBtn.text = when (tab) { 0 -> "＋ Plan"; 1 -> "＋ Recurring"; 2 -> "＋ Budget"; else -> "＋ Booking" }
        (content.getChildAt(0) as? ScrollView)?.let { sv -> (sv.tag as? Int)?.let { scrollPos[it] = sv.scrollY } }
        content.removeAllViews()
        val s = st ?: run { content.addView(text("Loading …", 15f, SUB).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }); return }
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
                Page.Reserve -> reservePage(s)
                Page.DeficitPage -> deficitPage(s)
                is Page.PlanMatch -> s.fc.plans.firstOrNull { it.plan.id == p.id }?.let { planMatchPage(s, it) } ?: run { pages.removeAt(pages.size - 1); render() }
                is Page.LinkRec -> s.data.txs.firstOrNull { it.id == p.txId }?.let { linkRecPage(s, it) } ?: run { pages.removeAt(pages.size - 1); render() }
            }
            return
        }
        when (tab) {
            0 -> overview(s)
            1 -> recurringTab(s)
            2 -> budgetsTab(s)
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
    private fun showBucket(b: Bucket) {
        val c = st?.cycle ?: return
        showTx(null, c.start, c.end, "This cycle")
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
            c.addView(text("Welcome to Spielraum", 20f, TEXT, true))
            c.addView(text("\nImport an export of your account transactions (Volksbank CSV, Revolut CSV or CAMT XML). " +
                "Spielraum finds your recurring payments, you confirm them, and it shows how much you can still spend in this cycle.\n\n" +
                "Tip: export 6–12 months so recurring payments can be recognised.\n", 15f, SUB))
            c.addView(button("Import bank export") { pickFiles(REQ_IMPORT) }, lp())
            c.addView(View(this), lp(h = dp(8)))
            c.addView(button("How to export from my bank", filled = false) { Ui.message(this, "How to export", HELP) }, lp())
            c.addView(View(this), lp(h = dp(8)))
            c.addView(button("Restore a backup", filled = false) { pickFiles(REQ_RESTORE) }, lp())
            c.addView(View(this), lp(h = dp(8)))
            c.addView(button("Try with demo data", filled = false) { createDemo() }, lp())
            c.addView(text("The demo opens as a separate profile; your own data stays apart (⋮ → Profiles).", 12.5f, SUB).apply { setPadding(0, dp(6), 0, 0) })
            col.addView(c)
            return
        }
        todoStrip(col, s)
        val cyc = fc.cycle
        val cycleLabel = when (cyc.mode) {
            CycleMode.SALARY -> "salary to salary (${cyc.salary?.name})"
            CycleMode.CALENDAR -> if (s.mode == CycleMode.SALARY) "calendar month (no main income yet)" else "calendar month"
            CycleMode.DAY -> "from day ${cyc.start.dayOfMonth}"
        }

        // --- the Spielraum
        val hero = card().apply { gravity = Gravity.CENTER_HORIZONTAL }
        hero.addView(text("Spielraum until ${day(fc.end)}", 14f, SUB))
        hero.addView(RingView(this).apply { free = fc.free; income = fc.income; subtitle = "of ${money(fc.income)} income" },
            lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(10), 0, dp(10)) })
        hero.addView(text(if (fc.free > 0) "≈ ${money(fc.perDay)} per day for ${fc.daysLeft} days"
            else "This cycle costs more than it brings in", 15f, if (fc.free > 0) TEXT else RED, true))
        hero.addView(text("What you can still spend and end the cycle no poorer than you started it.", 12.5f, SUB).apply { setPadding(0, dp(6), 0, 0); gravity = Gravity.CENTER })
        clickable(hero) { Ui.message(this, "The Spielraum", EXPLAIN) }
        col.addView(hero)

        // --- how it is calculated
        col.addView(section("How it is calculated · ${cycleText(cyc)}"))
        val calc = card()
        fun line(label: String, v: Long, sub: String?, onClick: (() -> Unit)?) {
            val r = row(label, money(v, true), if (v == 0L) SUB else amountColor(v), sub = sub)
            if (onClick != null) clickable(r, onClick)
            calc.addView(r)
        }
        line("Income received", fc.moneyIn, "salary, refunds, other money in") { showBucket(Bucket.MONEY_IN) }
        line("Income still expected", fc.openIn, "confirmed recurring income") { recDue = 1; tab = 1; render() }
        line("Fixed costs paid", fc.fixedPaid, null) { showBucket(Bucket.FIXED_PAID) }
        line("Fixed costs still due", fc.openOut, null) { recDue = -1; tab = 1; render() }
        line("Variable spending so far", fc.variableSpent, null) { showBucket(Bucket.VARIABLE) }
        if (fc.plannedPaid != 0L) line("Planned, paid", fc.plannedPaid, null) { showBucket(Bucket.PLANNED_PAID) }
        if (fc.plannedOpen != 0L) line("Planned, still due", fc.plannedOpen, null, null)
        if (fc.savings != 0L) line("Saving up", -fc.savings, "share of this cycle for planned purchases", null)
        if (fc.transfers != 0L) line("Transfers to other accounts", fc.transfers, "accounts not counted, e.g. savings") { showBucket(Bucket.TRANSFER) }
        if (fc.refundShortfall != 0L) line("Money back that did not come", fc.refundShortfall, "refunds closed with less than expected") { showPlans(2) }
        if (fc.budgetOverruns != 0L) line("Budget overruns", fc.budgetOverruns, "made up from earlier cycles: ${fc.budgets.filter { it.carry < 0 }.joinToString { Categories.name(it.category) }}") { tab = 2; render() }
        if (fc.budgetLeftover != 0L) line("Budget leftover", fc.budgetLeftover, "carried from earlier cycles: ${fc.budgets.filter { it.carry > 0 }.joinToString { Categories.name(it.category) }}") { tab = 2; render() }
        if (fc.budgets.isNotEmpty()) line("Set aside for budgets", -fc.budgetReserve, "what is left of your budgets") { tab = 2; render() }
        calc.addView(divider())
        calc.addView(row("Spielraum", money(fc.free, true), if (fc.free < 0) RED else TEXT, bold = true))
        if (fc.excluded != 0L) calc.addView(text("Not in the Spielraum: ${money(fc.excluded, true)} (tax refunds, money expected back) — still in the balance.",
            12.5f, SUB).also { t -> clickable(t) { showBucket(Bucket.EXCLUDED) } })
        calc.addView(text("Cycle: $cycleLabel", 12.5f, SUB).also { t -> clickable(t) { cycleDialog() } })
        col.addView(calc)

        // --- liquidity
        col.addView(section("Liquidity"))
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
        liq.addView(row("Balance at cycle start", money(fc.startBalance), amountColor(fc.startBalance).takeIf { fc.startBalance < 0 } ?: TEXT,
            sub = "on ${day(cyc.start)}, before its bookings"))
        liq.addView(row("Balance today", money(fc.balance), if (fc.balance < 0) RED else TEXT,
            sub = "${fc.accounts.size} account${if (fc.accounts.size == 1) "" else "s"} · data as of ${date(fc.asOf)}").also { r -> clickable(r) { accountsDialog() } })
        liq.addView(row("Lowest point", money(fc.lowBalance), if (fc.lowBalance < 0) RED else TEXT,
            sub = "on ${day(fc.lowDate)} · with fixed costs and budgets"))
        liq.addView(row("Expected at cycle end", money(fc.endBalance), if (fc.endBalance < 0) RED else TEXT,
            sub = "if you spend nothing beyond fixed costs and budgets"))
        if (fc.excluded != 0L) liq.addView(row("Not in the Spielraum", money(fc.excluded, true), amountColor(fc.excluded), sub = "this cycle: tax refunds, money expected back"))
        val refunds = fc.plans.filter { it.plan.isRefund && it.open }
        if (refunds.isNotEmpty()) liq.addView(row("Still to come back", money(fc.refundsOpen), GREEN,
            sub = refunds.sortedBy { it.plan.date }.joinToString(" · ") { "${it.plan.name} ${money(it.remaining)}" }).also { r -> clickable(r) { showPlans(1) } })
        liq.addView(divider())
        liq.addView(row("Forecast for 6 months", "›", ACCENT, bold = true, sub = "balance with recurring payments and budgets").also { r -> clickable(r) { open(Page.Liquidity) } })
        col.addView(liq)
        wealthCard(col, s)
        reserveCard(col, s)
        if (fc.lowBalance < 0) col.addView(note("Your balance is expected to go below zero on ${date(fc.lowDate)}, before money comes in. " +
            "The Spielraum may be positive, but there is not enough money on the account at that time.", null) {})

        // --- planned payments and the cycle's fixed costs and income
        val pc = card()
        val plans = fc.plans.filter { it.open || it.txs.any { t -> !t.date.isBefore(cyc.start) } || ((it.plan.done || it.plan.closed != null) && !it.plan.date.isBefore(cyc.start)) }
            .sortedBy { it.plan.date }
        for (ps in plans) {
            val r = row(planIcon(ps.plan) + ps.plan.name, money(ps.plan.amount, true),
                if (ps.open) amountColor(ps.plan.amount) else SUB, sub = planStatus(ps, fc.today) +
                    (if (ps.plan.saveUp && ps.open) " · ${money(ps.plan.savedBy(fc.today))} set aside" else ""))
            clickable(r) { open(Page.Plan(ps.plan.id)) }
            pc.addView(r)
        }
        if (s.data.plans.isNotEmpty()) {
            col.addView(section("Planned & expected   ·   all ›").also { t -> clickable(t) { showPlans(3) } })
            if (plans.isNotEmpty()) col.addView(pc)
        }

        col.addView(section("Fixed costs & income this cycle"))
        val c = card()
        val dues = fc.dues
        if (dues.isEmpty()) c.addView(text(if (s.recs.none { it.status == RecStatus.CONFIRMED }) "No confirmed recurring payments yet." else "Nothing in this cycle.", 14f, SUB))
        for (d in dues) c.addView(dueRow(s, d))
        col.addView(c)
    }

    /** sources (banks) of counted accounts whose newest data is older than a week */
    private fun staleSources(s: State) = s.fc.sources.filter { src ->
        src.accounts.any { a -> s.fc.accounts.any { it.id == a.id } } &&
            (src.asOf == null || src.asOf.isBefore(s.fc.today.minusDays(STALE_DAYS)))
    }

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
            (if (cur == CycleMode.SALARY) "● " else "○ ") + "Salary to salary — " + (main?.let { "${it.name} (${money(it.effAmount)})" } ?: "no main income yet"),
            (if (cur == CycleMode.CALENDAR) "● " else "○ ") + "Calendar month (1st to last day)",
            (if (cur == CycleMode.DAY) "● " else "○ ") + "Fixed start day" + (if (cur == CycleMode.DAY) " (day ${s.settings[Keys2.CYCLE_DAY] ?: 1})" else "") + "…",
        )
        AlertDialog.Builder(this).setTitle("Cycle")
            .setItems(opts) { _, i ->
                when (i) {
                    0 -> if (incomes.size <= 1) write { store.setSetting(Keys2.CYCLE_MODE, CycleMode.SALARY.name) }
                    else {
                        val names = listOf("Automatic: largest monthly income ≥ ${money(Cycles.MIN_SALARY)}") + incomes.map { "${it.name}  ${money(it.effAmount)}" }
                        AlertDialog.Builder(this).setTitle("Main income")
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
                        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(text("Day of the month the cycle starts (1–31):", 14f, SUB)); addView(input) }
                        AlertDialog.Builder(this).setTitle("Fixed start day").setView(box)
                            .setPositiveButton("OK") { _, _ ->
                                val d = input.text.toString().toIntOrNull()?.coerceIn(1, 31) ?: 1
                                write { store.setSetting(Keys2.CYCLE_MODE, CycleMode.DAY.name); store.setSetting(Keys2.CYCLE_DAY, d.toString()) }
                            }.setNegativeButton("Cancel", null).show()
                    }
                }
            }
            .setNegativeButton("Close", null).show()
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

        val sum = card()
        sum.addView(row("Recurring income", money(fc.fixedMonthlyIn, true) + " / month", GREEN))
        sum.addView(row("Fixed costs", money(fc.fixedMonthlyOut) + " / month", RED))
        sum.addView(divider())
        sum.addView(row("Left after fixed costs", money(fc.fixedMonthlyIn + fc.fixedMonthlyOut, true) + " / month",
            amountColor(fc.fixedMonthlyIn + fc.fixedMonthlyOut), bold = true))
        col.addView(sum)

        val chips = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(2)) }
        chips.addView(text("Group by", 13f, SUB).apply { setPadding(dp(4), 0, dp(8), 0) })
        for ((id, label) in listOf("FLOW" to "Income / spending", "STATUS" to "Status", "CATEGORY" to "Category")) {
            chips.addView(chip(label) {
                Ui.bg.execute { store.setSetting(Keys2.REC_GROUP, id) }
                st = State(s.data, s.settings + (Keys2.REC_GROUP to id), s.cat, s.recs, s.fc, s.avg, s.treat, s.accounts)
                scrollPos[1] = 0; render()
            }.apply { if (id == group) { setTextColor(android.graphics.Color.WHITE); background = Ui.round(ACCENT, dp(16).toFloat()) } })
            chips.addView(View(this), lp(dp(6), 1))
        }
        val fchips = hbox().apply { setPadding(dp(12), dp(2), dp(12), dp(2)) }
        if (recDue != 0) { fchips.addView(chip("✕ Clear all") { recDue = 0; render() }.apply { setTextColor(ACCENT) }); fchips.addView(View(this), lp(dp(8), 1)) }
        fchips.addView(chip(when (recDue) { -1 -> "Due this cycle: payments ▾"; 1 -> "Due this cycle: income ▾"; 2 -> "Due this cycle ▾"; else -> "Due this cycle" }) {
            AlertDialog.Builder(this).setTitle("Due this cycle (until ${day(fc.end)})")
                .setItems(arrayOf("Payments and income", "Payments only", "Income only", "Off")) { _, i -> recDue = when (i) { 0 -> 2; 1 -> -1; 2 -> 1; else -> 0 }; render() }.show()
        }.apply { if (recDue != 0) { setTextColor(android.graphics.Color.WHITE); background = Ui.round(ACCENT, dp(16).toFloat()) } })
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(fchips) })

        if (recDue != 0) {
            val due = fc.dues.filter { it.state != DueState.PAID && it.state != DueState.ASSUMED && (recDue == 2 || (recDue < 0) == (it.amount < 0)) }
            val counted = due.filter { it.state.counted }.sortedBy { it.date }
            val other = due.filter { !it.state.counted }.sortedBy { it.date }
            col.addView(section("Due until ${day(fc.end)} (${counted.size}) · ${money(counted.sumOf { it.amount }, true)}"))
            val c = card()
            if (counted.isEmpty()) c.addView(text("Nothing still due in this cycle.", 14f, SUB))
            counted.forEachIndexed { i, d -> if (i > 0) c.addView(divider()); c.addView(dueRow(s, d)) }
            col.addView(c)
            if (other.isNotEmpty()) {
                col.addView(section("Not counted (${other.size})"))
                val o = card()
                other.forEachIndexed { i, d -> if (i > 0) o.addView(divider()); o.addView(dueRow(s, d)) }
                col.addView(o)
            }
            col.addView(text("Overdue: the date has passed but the bank's newest export does not reach it yet. Not found: the export covers the " +
                "date, but no booking is there — still counted until it is booked or you confirm it was skipped.", 12f, SUB).apply { setPadding(dp(16), dp(6), dp(16), 0) })
            return
        }

        if (s.recs.isEmpty()) {
            col.addView(note("No recurring payments recognised yet. They need at least 3 monthly bookings (2 for yearly ones) — " +
                "import a longer period (6–12 months).", null) {})
        }
        val sugg = shown.count { it.status == RecStatus.SUGGESTED }
        if (sugg > 0) col.addView(text("$sugg new item${if (sugg == 1) "" else "s"} to review (✓ confirm, ✕ not recurring). Only confirmed items count.", 13f, SUB)
            .apply { setPadding(dp(16), dp(6), dp(16), 0) })

        val sections: List<Pair<String, List<RecItem>>> = when (group) {
            "STATUS" -> listOf(
                "To review" to shown.filter { it.status == RecStatus.SUGGESTED }.sortedBy { it.name.lowercase() },
                "Confirmed income" to shown.filter { it.status == RecStatus.CONFIRMED && it.sign > 0 }.sortedWith(order),
                "Confirmed spending" to shown.filter { it.status == RecStatus.CONFIRMED && it.sign < 0 }.sortedWith(order))
            "CATEGORY" -> shown.groupBy { it.category }.entries
                .sortedBy { e -> Categories.all.indexOfFirst { it.id == e.key } }
                .map { (c, l) -> Categories.name(c) to l.sortedWith(order) }
            else -> listOf(
                "Income" to shown.filter { it.sign > 0 }.sortedWith(order),
                "Spending" to shown.filter { it.sign < 0 }.sortedWith(order))
        }
        for ((title, items) in sections) {
            if (items.isEmpty()) continue
            val confirmedMonthly = items.filter { it.status == RecStatus.CONFIRMED }.sumOf { it.monthly }
            col.addView(section("$title (${items.size})" + if (confirmedMonthly != 0L) " · ${money(confirmedMonthly, true)} / month" else ""))
            val c = card()
            items.forEachIndexed { i, r ->
                if (i > 0) c.addView(divider())
                c.addView(recRow(r, s))
            }
            col.addView(c)
        }
        if (ended.isNotEmpty()) {
            col.addView(section("Ended (${ended.size})").also { t -> t.text = t.text.toString() + if (showEnded) "  ▴" else "  ▾"; clickable(t) { showEnded = !showEnded; render() } })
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
            col.addView(section("Not recurring (${rej.size})").also { t -> t.text = t.text.toString() + if (showRejected) "  ▴" else "  ▾"; clickable(t) { showRejected = !showRejected; render() } })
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
            r.id == s.mainIncomeId -> "★ main income · ${r.period.label} · next ≈ ${day(r.nextDate)}"
            r.endDate != null && r.endsBefore(s.fc.today) -> "${r.period.label} · ended ${date(r.endDate)}"
            r.endDate != null -> "${r.period.label} · ends ${date(r.endDate)} · next ≈ ${day(r.nextDate)}"
            !r.active && r.status != RecStatus.REJECTED -> "${r.period.label} · last ${date(r.lastDate)} — ended? set an end date"
            else -> "${r.period.label} · ${Categories.name(r.category)} · next ≈ ${day(r.nextDate)}"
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

    private fun monthName(d: LocalDate): String = d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + (if (d.dayOfMonth > 15) "/" + d.plusMonths(1).month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) else "")

    /** global carry-over: what is carried, and over how many cycles */
    private fun carrySettings(s: State) {
        val modes = CarryMode.values()
        val cur = Carry.mode(s.settings)
        AlertDialog.Builder(this).setTitle("Carry-over of budgets")
            .setItems(modes.map { (if (it == cur) "● " else "○ ") + it.label }.toTypedArray()) { _, i ->
                val m = modes[i]
                if (m == CarryMode.OFF) { write { store.setSetting(Carry.MODE, m.name) }; return@setItems }
                AlertDialog.Builder(this).setTitle("Spread over")
                    .setItems(arrayOf("The next cycle", "The next 2 cycles", "The next 3 cycles")) { _, k ->
                        write { store.setSetting(Carry.MODE, m.name); store.setSetting(Carry.SPREAD, (k + 1).toString()); AppLog.i("carry-over: $m over ${k + 1}") }
                    }.show()
            }
            .setNegativeButton("Help") { _, _ ->
                Ui.message(this, "Carry-over", "At the end of a cycle, a budget's overrun (or leftover) can be carried into the next cycles: " +
                    "an overrun makes the budget smaller and is made up in the Spielraum (line “Budget overruns”), so you end the cycle that much better off; " +
                    "a leftover makes the budget bigger and comes from the earlier cycle (line “Budget leftover”), so it does not cut into the new Spielraum.\n\n" +
                    "On: applied automatically when a new cycle starts (Undo on the budget's page). Off: Spielraum asks you per budget. " +
                    "Each budget can have its own setting (its page → Carry-over).")
            }.show()
    }

    /** the previous cycle's budget results: carry each into the next cycles, or not */
    private fun carryReviewPage(s: State) {
        val col = page("Budgets of the last cycle")
        if (s.carryPending.isEmpty()) { col.addView(text("Nothing to decide.", 14f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) }); return }
        col.addView(text("Cycle ${cycleText(s.carryPending[0].cycle)}. An overrun carried makes the next budgets smaller and is made up in the Spielraum; " +
            "a leftover carried makes them bigger.", 13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(8)) })
        val c = card()
        s.carryPending.forEachIndexed { i, r ->
            if (i > 0) c.addView(divider())
            val over = r.result < 0
            val row = row(Categories.name(r.category), (if (over) "${money(-r.result)} over" else "${money(r.result)} left"), if (over) RED else GREEN,
                sub = "spent ${money(r.spent)} of ${money(r.limit)} · tap to decide")
            clickable(row) {
                AlertDialog.Builder(this).setTitle("${Categories.name(r.category)}: ${if (over) "${money(-r.result)} over" else "${money(r.result)} left"}")
                    .setItems(arrayOf("Carry into the next cycle", "Spread over the next 2 cycles", "Spread over the next 3 cycles", "Don't carry")) { _, k ->
                        write {
                            store.setSetting(Carry.key(r.category, r.cycle.start), if (k == 3) Carry.value(0, 0) else Carry.value(r.result, k + 1))
                            AppLog.i("carry-over decided by hand")
                        }
                    }.show()
            }
            c.addView(row)
        }
        col.addView(c)
        col.addView(button("Don't carry any", filled = false) {
            write { for (r in s.carryPending) store.setSetting(Carry.key(r.category, r.cycle.start), Carry.value(0, 0)) }
        }, lp().apply { setMargins(dp(12), dp(8), dp(12), 0) })
    }

    private fun budgetsTab(s: State) {
        val col = scroll()
        val fc = s.fc
        val mode = Carry.mode(s.settings)
        val banner = row("Carry-over: ${mode.label}" + (if (mode != CarryMode.OFF) " · over ${Carry.spread(s.settings)} cycle${if (Carry.spread(s.settings) == 1) "" else "s"}" else ""),
            "▾", ACCENT, sub = if (mode == CarryMode.OFF) "results are offered at the end of each cycle to carry by hand" else "applied automatically when a new cycle starts")
        col.addView(card().apply { addView(banner); clickable(this) { carrySettings(s) } })
        if (s.carryPending.isNotEmpty()) col.addView(note("Budgets of ${monthName(s.carryPending[0].cycle.start)}: ${s.carryPending.count { it.result < 0 }} over, " +
            "${s.carryPending.count { it.result > 0 }} with money left. Carry into the next cycles?", "Decide") { open(Page.CarryReview) })
        col.addView(button("Use average spending as budgets", filled = false) { takeOverBudgets(s) }, lp().apply { setMargins(dp(12), dp(4), dp(12), dp(6)) })
        if (fc.budgets.isEmpty()) col.addView(note("Budgets are limits per cycle and category (e.g. 400 € for groceries). " +
            "What is left of them is set aside in the Spielraum. Tap a category below to set one.", null) {})
        for (b in fc.budgets) {
            val c = card()
            val h = hbox()
            h.addView(text(Categories.name(b.category), 16f, TEXT, true), lp(0, weight = 1f))
            h.addView(text("${money(b.spent)} of ${money(b.effLimit)}", 14f, SUB))
            c.addView(h)
            val over = b.spent > b.effLimit
            c.addView(progress(b.spent, b.effLimit, if (over) RED else if (b.spent * 100 > b.effLimit * 85) 0xFFE0A100.toInt() else GREEN))
            if (b.carry != 0L) c.addView(text("${money(b.limit)} ${if (b.carry < 0) "−" else "+"} ${money(abs(b.carry))} ${if (b.carry < 0) "overrun" else "left over"} from before", 12.5f, ACCENT))
            val left = b.effLimit - b.spent
            var info = if (over) "${money(-left)} over" else "${money(left)} left"
            if (b.fixedOpen > 0) info += " · ${money(b.fixedOpen)} of it for recurring payments still due"
            val rm = Budgets.recurringMonthly(b.category, s.recs, fc.today)
            if (rm > b.limit) info += " · ⚠ recurring ${money(rm)} / month is more"
            s.avg[b.category]?.let { info += " · Ø ${money(it)} / month" }
            c.addView(text(info, 13f, if (over) RED else SUB))
            clickable(c) { open(Page.Budget(b.category)) }
            col.addView(c)
        }
        col.addView(section("Spending by category"))
        val c = card()
        c.addView(hbox().apply {
            addView(text("", 12f, SUB), lp(0, weight = 1f))
            addView(text("Ø month", 12f, SUB, true).apply { gravity = Gravity.END }, lp(dp(84)))
            addView(text("this cycle", 12f, SUB, true).apply { gravity = Gravity.END }, lp(dp(84)))
        })
        val cats = (s.avg.keys + fc.spendByCategory.keys).filter { it !in Categories.notSpending }.distinct()
            .sortedByDescending { maxOf(s.avg[it] ?: 0, fc.spendByCategory[it] ?: 0) }
        if (cats.isEmpty()) c.addView(text("No spending in the data yet.", 14f, SUB))
        for (cat in cats) {
            val budget = s.data.budgets[cat]
            val r = hbox().apply { setPadding(0, dp(6), 0, dp(6)) }
            val left = vbox()
            left.addView(text(Categories.name(cat), 15f, TEXT).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            left.addView(text(if (budget != null) "budget ${money(budget)}" else "no budget · tap to set", 12f, if (budget != null) SUB else ACCENT))
            r.addView(left, lp(0, weight = 1f))
            r.addView(text(s.avg[cat]?.let { money(it) } ?: "–", 14f, SUB).apply { gravity = Gravity.END }, lp(dp(84)))
            val cur = fc.spendByCategory[cat] ?: 0
            r.addView(text(money(cur), 14f, if (budget != null && cur > budget) RED else TEXT, true).apply { gravity = Gravity.END }, lp(dp(84)))
            clickable(r) { open(Page.Budget(cat)) }
            c.addView(r)
        }
        col.addView(c)
        col.addView(text("Ø month: average of the last 3 complete months. Both columns include recurring payments, like the budgets. This cycle: ${cycleText(fc.cycle)}.",
            12f, SUB).apply { setPadding(dp(16), dp(4), dp(16), 0) })
    }

    private fun addBudget(s: State) {
        val cats = Categories.all.filter { it.id !in Categories.notSpending && it.id !in s.data.budgets }
        AlertDialog.Builder(this).setTitle("Budget for …")
            .setItems(cats.map { "${it.icon} ${it.name}" + (s.avg[it.id]?.let { v -> "   (Ø ${money(v)})" } ?: "") }.toTypedArray()) { _, i ->
                budgetDialog(s, cats[i].id)
            }.setNegativeButton("Cancel", null).show()
    }

    /** create / change / delete the budget of [cat]: suggestions (average, this cycle), custom amount, −/+ 10 % */
    private fun budgetDialog(s: State, cat: String) {
        val avg = s.avg[cat]
        val cur = s.fc.spendByCategory[cat]?.takeIf { it > 0 }
        val existing = s.data.budgets[cat]
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val recMonthly = Budgets.recurringMonthly(cat, s.recs, s.fc.today)
        box.addView(text("Average: ${avg?.let { money(it) + " / month" } ?: "–"}\nThis cycle so far: ${money(cur ?: 0)}" +
            (if (recMonthly > 0) "\nRecurring payments: ${money(recMonthly)} / month" else "") +
            (existing?.let { "\nCurrent budget: ${money(it)}" } ?: ""), 14f, SUB))
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "Amount per cycle, e.g. 250"
            setSelectAllOnFocus(true)
        }
        // slider: recurring payments shaded, markers for the average and this cycle; ticks when crossing them
        val top = listOfNotNull(avg, cur, existing, recMonthly.takeIf { it > 0 }).maxOrNull() ?: 30000L
        val slider = BudgetSlider(this).apply {
            max = ((top * 3 / 2 + 4999) / 5000) * 5000
            recurring = recMonthly
            marks = listOfNotNull(avg?.let { BudgetSlider.Mark(it, "Ø ${money(it).replace(",00", "")}", ACCENT) },
                cur?.let { BudgetSlider.Mark(it, "now ${money(it).replace(",00", "")}", 0xFFE0A100.toInt()) })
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
        if (cur != null) sugg.addView(chip("This cycle ${money(cur)}") { set(cur) })
        if (sugg.childCount > 0) box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(sugg) })
        box.addView(slider, lp().apply { setMargins(0, dp(6), 0, 0) })
        box.addView(input)
        val adj = hbox().apply { setPadding(0, dp(4), 0, 0) }
        adj.addView(chip("−10 %") { (value() ?: avg)?.let { set(Math.round(it * 0.9)) } })
        adj.addView(View(this), lp(dp(8), 1))
        adj.addView(chip("+10 %") { (value() ?: avg)?.let { set(Math.round(it * 1.1)) } })
        box.addView(adj)
        val b = AlertDialog.Builder(this).setTitle(Categories.name(cat)).setView(box)
            .setPositiveButton("Save") { _, _ ->
                val v = value()
                when {
                    v == null || v == 0L -> Ui.message(this, "Budget", "Please enter an amount like 250.")
                    v < recMonthly -> AlertDialog.Builder(this).setTitle("Budget below the recurring payments")
                        .setMessage("${Categories.name(cat)} has ${money(recMonthly)} / month in confirmed recurring payments. " +
                            "A budget of ${money(v)} will be exceeded every cycle. Set it anyway?")
                        .setPositiveButton("Set ${money(v)}") { _, _ -> write { store.setBudget(cat, v) } }
                        .setNeutralButton("Use ${money(recMonthly)}") { _, _ -> write { store.setBudget(cat, recMonthly) } }
                        .setNegativeButton("Cancel", null).show()
                    else -> write { store.setBudget(cat, v) }
                }
            }
            .setNegativeButton("Cancel", null)
        if (existing != null) b.setNeutralButton("Delete") { _, _ -> write { store.setBudget(cat, null) } }
        else b.setNeutralButton("Bookings") { _, _ -> showTx(cat, s.fc.start, s.fc.end, "This cycle") }
        b.show()
    }

    // ---------------------------------------------------------------- transactions

    private fun transactionsTab(s: State) {
        val root = vbox()
        content.addView(root)
        val search = EditText(this).apply {
            hint = "Search name, purpose, amount"
            setSingleLine(); textSize = 15f; setTextColor(TEXT); setHintTextColor(SUB)
            background = Ui.round(Ui.CARD, dp(12).toFloat())
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setText(txQuery)
        }
        root.addView(search, lp().apply { setMargins(dp(12), dp(6), dp(12), dp(4)) })
        val chips = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        chips.addView(chip(if (txCat == null) "Category ▾" else "✕ ${Categories.name(txCat!!)}") {
            if (txCat != null) { txCat = null; render() } else pickCategory("Show category", false) { c -> txCat = c; render() }
        })
        chips.addView(View(this), lp(dp(8), 1))
        if (txCat != null || txDir != 0 || txTreat != 0 || txBucket != null || txRange != null || txQuery.isNotBlank() || txPlans != 0) {
            chips.addView(chip("✕ Clear all") {
                txCat = null; txDir = 0; txTreat = 0; txBucket = null; txRange = null; txQuery = ""; txPlans = 0; render()
            }.apply { setTextColor(ACCENT) })
            chips.addView(View(this), lp(dp(8), 1))
        }
        val sortLabels = arrayOf("Newest first", "Oldest first", "Amount: lowest first", "Amount: highest first", "Name A–Z", "Name Z–A")
        chips.addView(chip("⇅ ${sortLabels[txSort]}") {
            AlertDialog.Builder(this).setTitle("Sort").setItems(sortLabels) { _, i -> txSort = i; render() }.show()
        })
        chips.addView(View(this), lp(dp(8), 1))
        txBucket?.let { b ->
            chips.addView(chip("✕ ${b.label}") { txBucket = null; render() }.apply { setTextColor(ACCENT) })
            chips.addView(View(this), lp(dp(8), 1))
        }
        chips.addView(chip(when (txDir) { 1 -> "✕ Incoming"; -1 -> "✕ Outgoing"; else -> "In / out ▾" }) {
            if (txDir != 0) { txDir = 0; render() } else AlertDialog.Builder(this).setTitle("Show")
                .setItems(arrayOf("Incoming payments", "Outgoing payments")) { _, i -> txDir = if (i == 0) 1 else -1; render() }.show()
        })
        chips.addView(View(this), lp(dp(8), 1))
        chips.addView(chip(when (txPlans) { 1 -> "✕ Planned: open"; 2 -> "✕ Planned: matched / done"; 3 -> "✕ Planned & expected"; else -> "📅 Planned ▾" }) {
            if (txPlans != 0) { txPlans = 0; render() } else AlertDialog.Builder(this).setTitle("Planned & expected (all dates)")
                .setItems(arrayOf("Open (still expected)", "Matched, done or closed", "All")) { _, i -> txPlans = i + 1; render() }.show()
        }.apply { if (txPlans != 0) setTextColor(ACCENT) })
        chips.addView(View(this), lp(dp(8), 1))
        chips.addView(chip(when (txTreat) { 1 -> "✕ In the Spielraum"; 2 -> "✕ Not in the Spielraum"; 3 -> "✕ Money back"; else -> "Spielraum ▾" }) {
            if (txTreat != 0) { txTreat = 0; render() } else AlertDialog.Builder(this).setTitle("Show")
                .setItems(arrayOf("Counted in the Spielraum", "Not in the Spielraum (ignored, money expected back)", "Money back: expected for or received")) { _, i -> txTreat = i + 1; render() }.show()
        })
        chips.addView(View(this), lp(dp(8), 1))
        chips.addView(chip(if (txRange != null) "✕ $txRangeLabel" else "Period ▾") {
            if (txRange != null) { txRange = null; render() } else {
                val cyc = s.cycle
                val months = s.txs.map { YearMonth.from(it.date) }.distinct()
                val labels = listOf("This cycle (${cycleText(cyc)})") + months.map { it.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + it.year }
                AlertDialog.Builder(this).setTitle("Period")
                    .setItems(labels.toTypedArray()) { _, i ->
                        if (i == 0) { txRange = cyc.start to cyc.end; txRangeLabel = "This cycle" }
                        else { val m = months[i - 1]; txRange = m.atDay(1) to m.atEndOfMonth(); txRangeLabel = labels[i] }
                        render()
                    }.show()
            }
        })
        val others = s.txs.count { s.cat.of(it) == Categories.OTHER }
        if (others > 0) {
            chips.addView(View(this), lp(dp(8), 1))
            chips.addView(chip("Review “Other” ($others)") { open(Page.Review) }.apply { setTextColor(ACCENT) })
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
            summary.text = "${adapter.items.size} bookings · sum ${money(adapter.items.sumOf { it.amount }, true)}"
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
        val names = (if (withAuto) listOf("↺ Automatic") else emptyList()) + cats.map { "${it.icon} ${it.name}" } + listOf("＋ New category…")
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
        val name = EditText(this).apply { hint = "Name, e.g. Hobby"; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val icon = EditText(this).apply { hint = "Symbol or emoji (optional)"; setSingleLine() }
        box.addView(name); box.addView(icon)
        AlertDialog.Builder(this).setTitle("New category").setView(box)
            .setPositiveButton("Create") { _, _ ->
                val n = name.text.toString().trim()
                if (n.isEmpty()) return@setPositiveButton
                val ic = icon.text.toString().trim().take(4).ifEmpty { "🏷" }
                val id = Categories.newId(n)
                // runs before the caller's write on the same single background thread
                Ui.bg.execute { store.setSetting("cat:$id", "$ic|$n"); AppLog.i("category created") }
                Categories.custom = Categories.custom + app.spielraum.core.Category(id, n, ic, emptyList())
                onCreated(id)
            }.setNegativeButton("Cancel", null).show()
    }

    /** bookings in "Other", by counterparty: one tap sets the category for all of them (a rule) */
    private fun reviewPage(s: State) {
        val col = page("Review “Other”")
        val other = s.txs.filter { s.cat.of(it) == Categories.OTHER }
        val ai = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        ai.addView(button("Share for AI…", filled = false) { shareForAi(s) }, lp(0, weight = 1f))
        ai.addView(button("Import AI answer", filled = false) { importAiAnswer() }, lp(0, weight = 1f).apply { setMargins(dp(8), 0, 0, 0) })
        if (other.isNotEmpty()) col.addView(ai)
        val groups = other.groupBy { Keys.group(it) }.entries.sortedByDescending { e -> e.value.sumOf { abs(it.amount) } }
        col.addView(text(if (groups.isEmpty()) "Nothing left in “Other”. 🎉"
            else "${other.size} bookings from ${groups.size} counterparties. Tap one to choose a category for all its bookings " +
                "(also future ones). To change a single booking, open it with ›.", 14f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(8)) })
        val c = card()
        groups.forEachIndexed { i, (key, list) ->
            if (i > 0) c.addView(divider())
            val latest = list.first()
            val h = hbox()
            val r = row(Keys.display(latest), money(list.sumOf { it.amount }, true), amountColor(list.sumOf { it.amount }),
                sub = "${list.size} booking${if (list.size == 1) "" else "s"} · last ${date(latest.date)}" +
                    (latest.purpose.takeIf { it.isNotBlank() }?.let { " · ${it.take(40)}" } ?: ""))
            clickable(r) {
                pickCategory("Category for “${Keys.display(latest)}”", false) { cat ->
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

    private val treatHelp = "Not in the Spielraum: e.g. a tax refund — it stays in your balance, but does not raise what you can spend.\n\n" +
        "Money you lay out and get back (deposit, business trip, returned goods, friends paying their share): open the payment → " +
        "“Expect money back…”. The part that comes back stays out of the Spielraum, and so does the money when it comes."

    /** the treatments offered (money expected back is set per payment instead) */
    private val treats = Treat.values().filter { it != Treat.REIMBURSABLE }

    /** choose how a booking (or all from its counterparty in that direction) enters the Spielraum */
    private fun treatDialog(s: State, t: Tx) {
        val cur = s.treat.of(t)
        val opts = treats
        AlertDialog.Builder(this).setTitle("In the Spielraum")
            .setItems(opts.map { (if (it == cur) "● " else "○ ") + it.label }.toTypedArray() + arrayOf("↺ Default (category / rule)")) { _, i ->
                val chosen = opts.getOrNull(i)
                val dir = if (t.amount < 0) "payments to" else "money from"
                AlertDialog.Builder(this).setTitle(chosen?.label ?: "Default")
                    .setItems(arrayOf("Only this booking", "All $dir “${Keys.display(t)}” (also future ones)")) { _, k ->
                        write {
                            if (k == 0) store.setTxFlag(t.id, chosen)
                            else { store.setSetting("treat:" + Treatment.ruleKey(t), chosen?.name); store.setTxFlag(t.id, null) }
                            AppLog.i("treatment set (${chosen ?: "default"}, ${if (k == 0) "booking" else "rule"})")
                        }
                    }.show()
            }
            .setNegativeButton("Help") { _, _ -> Ui.message(this, "In the Spielraum", treatHelp) }
            .show()
    }

    /** categories: how each enters the Spielraum; rename / delete own categories */
    private fun categoriesDialog() {
        val s = st ?: return
        val cats = Categories.all
        val items = cats.map { c ->
            val tr = s.treat.byCategory[c.id]
            "${c.icon} ${c.name}" + (tr?.takeIf { it != Treat.COUNT }?.let { "   ${it.short} ${it.label}" } ?: "") +
                (if (c.id.startsWith("c_")) "   (yours)" else "")
        }
        AlertDialog.Builder(this).setTitle("Categories")
            .setItems(items.toTypedArray()) { _, i -> categoryOptions(s, cats[i]) }
            .setPositiveButton("＋ New") { _, _ -> newCategory { } }
            .setNeutralButton("Text rules") { _, _ -> textRulesDialog() }
            .setNegativeButton("Close", null).show()
    }

    private fun categoryOptions(s: State, c: app.spielraum.core.Category) {
        val cur = s.treat.byCategory[c.id] ?: Treat.COUNT
        val actions = ArrayList<Pair<String, () -> Unit>>()
        for (tr in treats) actions.add(((if (tr == cur) "● " else "○ ") + tr.label) to {
            write { store.setSetting("cattreat:${c.id}", if (Treatment.DEFAULTS[c.id] ?: Treat.COUNT == tr) null else tr.name) }
        })
        if (c.id.startsWith("c_")) {
            actions.add("Rename…" to {
                val name = EditText(this).apply { setText(c.name); setSingleLine() }
                val icon = EditText(this).apply { setText(c.icon); setSingleLine() }
                val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(name); addView(icon) }
                AlertDialog.Builder(this).setTitle("Rename").setView(box).setPositiveButton("OK") { _, _ ->
                    val n = name.text.toString().trim().ifEmpty { c.name }
                    write { store.setSetting("cat:${c.id}", "${icon.text.toString().trim().ifEmpty { c.icon }}|$n") }
                }.setNegativeButton("Cancel", null).show()
            })
            actions.add("Delete" to {
                AlertDialog.Builder(this).setTitle("Delete ${c.name}?")
                    .setMessage("Its bookings go back to automatic categories; rules and budgets for it are removed.")
                    .setPositiveButton("Delete") { _, _ -> write { store.deleteCategory(c.id) } }
                    .setNegativeButton("Cancel", null).show()
            })
        }
        AlertDialog.Builder(this).setTitle("${c.icon} ${c.name}")
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .setNegativeButton("Help") { _, _ -> Ui.message(this, "In the Spielraum", treatHelp) }
            .show()
    }

    // ---------------------------------------------------------------- planned payments

    private fun planStatus(ps: PlanState, today: LocalDate): String {
        val p = ps.plan
        return when (ps.status(today)) {
            PlanStatus.CLOSED -> "closed · ${money(abs(ps.received))} of ${money(abs(p.amount))} came"
            PlanStatus.DONE -> "done"
            PlanStatus.PARTLY -> "${money(abs(ps.received))} of ${money(abs(p.amount))} ${if (p.isRefund || p.amount > 0) "received" else "booked"} · ${money(abs(ps.remaining))} open"
            PlanStatus.MATCHED -> if (ps.txs.size == 1) "booked ${date(ps.tx!!.date)} · ${money(ps.tx!!.amount, true)}" else "${ps.txs.size} bookings · ${money(ps.received, true)}"
            PlanStatus.OVERDUE -> if (p.isRefund) "expected back by ${date(p.date)} — overdue" else "overdue since ${date(p.date)} — not in the data yet"
            PlanStatus.OPEN -> if (p.isRefund) "expected back by ${date(p.date)}" else "due ${date(p.date)}"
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
            summary.text = "${items.size} planned & expected · ${items.count { it.open }} open" +
                (if (items.any { it.open }) " · ${money(items.sumOf { it.remaining }, true)} still expected" else "")
            if (items.isEmpty()) { col.addView(text("Nothing here. Plan a payment with ＋ Plan on the overview, or open a payment → “Expect money back…”.", 14f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) }); return }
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
        val name = EditText(this).apply { hint = "What, e.g. Bike"; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; setText(existing?.name ?: "") }
        val amount = EditText(this).apply {
            hint = "Amount, e.g. 1000"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            existing?.let { setText("%.2f".format(Locale.GERMANY, abs(it.amount) / 100.0)) }
        }
        var income = (existing?.amount ?: -1) > 0
        var day = existing?.date ?: LocalDate.now().plusMonths(1)
        var category = existing?.category ?: Categories.OTHER
        val kind = chip("") {}
        fun showKind() { kind.text = if (income) "Expected income  ⇄" else "Payment  ⇄" }
        showKind()
        val dateChip = chip("By ${date(day)}") {}
        val catChip = chip(Categories.name(category)) {}
        val accs = st?.data?.accounts.orEmpty().filter { it.currency == "EUR" }
        var account = existing?.account ?: ""
        fun accName(id: String) = if (id.isEmpty()) "Any account ▾" else (accs.firstOrNull { it.id == id }?.name ?: id) + " ▾"
        val accChip = chip(accName(account)) {}
        clickable(accChip) {
            AlertDialog.Builder(this).setTitle("Expected on account")
                .setItems((listOf("Any account") + accs.map { it.name }).toTypedArray()) { _, i -> account = if (i == 0) "" else accs[i - 1].id; accChip.text = accName(account) }.show()
        }
        val save = android.widget.CheckBox(this).apply {
            text = "Save up for it (set aside a share every day until the date)"
            isChecked = existing?.saveUp ?: false
            setTextColor(TEXT)
        }
        val aside = android.widget.CheckBox(this).apply {
            text = "Put the money aside when it arrives (gift, bonus …) — income only"
            isChecked = existing?.setAside ?: false
            setTextColor(TEXT); isEnabled = income
        }
        val hint = EditText(this).apply { this.hint = "Shop / name in the booking (optional, for matching)"; setSingleLine(); setText(existing?.hint ?: "") }
        clickable(kind) { income = !income; showKind(); save.isEnabled = !income; aside.isEnabled = income; if (income) save.isChecked = false else aside.isChecked = false }
        clickable(dateChip) {
            android.app.DatePickerDialog(this, { _, y, m, d -> day = LocalDate.of(y, m + 1, d); dateChip.text = "By ${date(day)}" },
                day.year, day.monthValue - 1, day.dayOfMonth).show()
        }
        clickable(catChip) { pickCategory("Category", false) { c -> if (c != null) { category = c; catChip.text = Categories.name(c) } } }
        save.isEnabled = !income
        box.addView(name); box.addView(amount)
        val chips = hbox().apply { setPadding(0, dp(8), 0, dp(4)) }
        chips.addView(kind); chips.addView(View(this), lp(dp(8), 1)); chips.addView(dateChip)
        box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        val catRow = hbox().apply { setPadding(0, dp(4), 0, dp(4)) }
        catRow.addView(catChip); catRow.addView(View(this), lp(dp(8), 1)); catRow.addView(accChip)
        box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(catRow) })
        box.addView(save)
        box.addView(aside)
        box.addView(hint)
        box.addView(text("It counts in the Spielraum of the cycle it is due in, until a booking with a similar amount around the date is found. " +
            "Saving up spreads it over the time until the date instead; the purchase is then paid from the savings.", 12.5f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        AlertDialog.Builder(this).setTitle(if (existing == null) "Plan a payment" else "Edit plan").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val n = name.text.toString().trim()
                val a = Text.cents(amount.text.toString())?.let { abs(it) }
                if (n.isEmpty() || a == null || a == 0L) { Ui.message(this, "Plan", "Please enter a name and an amount."); return@setPositiveButton }
                val today = LocalDate.now()
                val p = (existing ?: Planned("p${System.currentTimeMillis()}", n, 0, day, minOf(today, day))).copy(
                    name = n, amount = if (income) a else -a, date = day, saveUp = save.isChecked && !income,
                    hint = hint.text.toString().trim(), category = category, account = account)
                val asideOn = aside.isChecked && income
                write { store.savePlan(p); store.setSetting("plan_aside:${p.id}", if (asideOn) "1" else null); AppLog.i("plan saved (saveUp=${p.saveUp}, aside=$asideOn)") }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun planPage(s: State, ps: PlanState) {
        val p = ps.plan
        val today = s.fc.today
        val col = page(p.name)
        header(col, (if (p.isRefund) "money expected back" else if (p.saveUp) "saving up" else if (p.amount > 0) "expected income" else "planned payment") +
            " · " + Categories.name(p.category), p.amount, planStatus(ps, today))
        val origin = if (p.isRefund) s.data.txs.firstOrNull { it.id == p.origin } else null
        if (p.account.isNotEmpty()) col.addView(text("Expected on ${s.accountName[p.account] ?: p.account} — only bookings there match." +
            (if (s.fc.accounts.none { it.id == p.account }) " This account is not counted, so it is not in the Spielraum." else ""), 13f, SUB).apply { setPadding(dp(16), dp(2), dp(16), dp(4)) })
        if (p.isRefund) {
            val c = card()
            if (origin != null) actionRow(c, "For: ${Keys.display(origin)}", "${date(origin.date)} · ${money(origin.amount, true)}") { open(Page.Booking(origin.id)) }
            c.addView(row("Expected back", money(p.amount)))
            c.addView(row("Received", money(ps.received), if (ps.received > 0) GREEN else SUB))
            c.addView(progress(ps.received, p.amount, GREEN))
            if (origin != null) c.addView(text("Counts in the Spielraum: ${money(abs(origin.amount + p.amount))} of ${money(abs(origin.amount))} (the part that does not come back)." +
                (if (ps.shortfall > 0) " Did not come back: ${money(ps.shortfall)}, counted in the cycle of ${date(p.closed)}." else ""), 13f, SUB).apply { setPadding(0, dp(6), 0, 0) })
            col.addView(c)
        }
        if (p.saveUp && ps.open) {
            col.addView(section("Saving up"))
            val c = card()
            val saved = p.savedBy(today)
            c.addView(row("Set aside by today", "${money(saved)} of ${money(abs(p.amount))}"))
            c.addView(progress(saved, abs(p.amount), GREEN))
            val perMonth = abs(p.amount) * 3044 / 100 / p.totalDays
            c.addView(text("≈ ${money(perMonth)} per month from ${date(p.start)} to ${date(p.date)}. " +
                "This cycle: ${money(p.savingIn(s.fc.start, s.fc.end))} less Spielraum.", 13f, SUB))
            col.addView(c)
        }
        if (ps.txs.isNotEmpty()) {
            col.addView(section(if (ps.txs.size == 1) "Matched booking" else "Matched bookings (${ps.txs.size})"))
            val c = card()
            ps.txs.forEachIndexed { i, t ->
                if (i > 0) c.addView(divider())
                val h = hbox()
                val r = row(Keys.display(t), money(t.amount, true), amountColor(t.amount), sub = date(t.date) + (if (t.id in p.matched) " · matched by you" else " · found automatically"))
                clickable(r) { open(Page.Booking(t.id)) }
                h.addView(r, lp(0, weight = 1f))
                h.addView(chip("✕ Not this") {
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
        if (!p.done && p.closed == null) actionRow(a, if (ps.txs.isEmpty()) "Match a booking…" else "＋ Match another booking…",
            "bookings within 5 % of ${money(abs(if (ps.open) ps.remaining else p.amount))} first, or search") { open(Page.PlanMatch(p.id)) }
        if (p.isRefund || p.amount > 0) {
            if (p.closed == null && !p.done && ps.open) actionRow(a, "Close — no more is coming", if (p.isRefund) "what did not come back counts in this cycle" else "stop expecting it") {
                write { store.savePlan(p.copy(closed = LocalDate.now())); AppLog.i("plan closed short") }
            }
            if (p.closed != null) actionRow(a, "Reopen", "still expecting money") { write { store.savePlan(p.copy(closed = null)) } }
        }
        if (p.isRefund && origin != null) actionRow(a, "Edit…") { expectBackForm(s, origin, p) } else actionRow(a, "Edit…") { planForm(p) }
        if (!p.isRefund) actionRow(a, if (p.done) "Not done yet" else "Mark as done", if (p.done) null else "without a matching booking (e.g. paid in cash)") {
            write { store.savePlan(p.copy(done = !p.done)) }
        }
        actionRow(a, "Delete", if (p.isRefund) "the whole payment counts again" else null, RED) {
            AlertDialog.Builder(this).setTitle("Delete ${p.name}?")
                .setPositiveButton("Delete") { _, _ -> pages.removeAt(pages.size - 1); write { store.deletePlan(p.id) } }
                .setNegativeButton("Cancel", null).show()
        }
        col.addView(a)
    }

    /** match bookings to a plan by hand: suggestions within 5 %, or search all */
    private fun planMatchPage(s: State, ps: PlanState) {
        val p = ps.plan
        val col = page("Match: ${p.name}")
        val want = abs(if (ps.open && ps.remaining != 0L) ps.remaining else p.amount)
        col.addView(text("Suggestions: ${if (p.amount < 0) "payments" else "money in"} within 5 % of ${money(want)} around ${date(p.date)}. " +
            "Search to find any other booking. Several bookings can be matched (e.g. friends paying back one by one).", 13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val used = s.fc.plans.filter { it.plan.id != p.id }.flatMap { o -> o.txs.map { it.id } + o.plan.origin }.toSet()
        searchableTxList(col, s, "Search name, purpose, amount", "No booking within 5 % — search for it.", { q ->
            if (q.isEmpty()) Plans.candidates(ps, s.txs, used)
            else s.txs.filter { t -> (t.amount < 0) == (p.amount < 0) && t.id != p.origin && t.id !in p.matched && Search.matches(t, q, Categories.name(s.cat.of(t))) }
        }, { t -> date(t.date) + (s.planOf[t.id]?.let { " · now in ${it.plan.name}" } ?: "") + " · " + t.purpose.take(40) }) { t ->
            val keep = if (p.matched.isEmpty()) ps.txs.map { it.id } else p.matched
            pages.removeAt(pages.size - 1)
            write { store.savePlan(p.copy(matched = (keep + t.id).distinct(), skip = p.skip - t.id)); AppLog.i("plan: booking matched by hand") }
        }
    }

    /** a payment with money expected back (all or part): deposit, returned goods, friends paying their share */
    private fun expectBackForm(s: State, t: Tx, existing: Planned?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val amount = EditText(this).apply {
            hint = "Amount expected back"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText("%.2f".format(Locale.GERMANY, (existing?.amount ?: abs(t.amount)) / 100.0))
        }
        val quick = hbox().apply { setPadding(0, dp(4), 0, dp(4)) }
        for ((label, share) in listOf("All" to 1.0, "Half" to 0.5)) {
            quick.addView(chip(label) { amount.setText("%.2f".format(Locale.GERMANY, abs(t.amount) * share / 100.0)) })
            quick.addView(View(this), lp(dp(8), 1))
        }
        var day = existing?.date ?: t.date.plusDays(30)
        val dateChip = chip("Expected by ${date(day)}") {}
        clickable(dateChip) {
            android.app.DatePickerDialog(this, { _, y, m, d -> day = LocalDate.of(y, m + 1, d); dateChip.text = "Expected by ${date(day)}" },
                day.year, day.monthValue - 1, day.dayOfMonth).show()
        }
        val hint = EditText(this).apply { this.hint = "From whom / name in the booking (optional)"; setSingleLine(); setText(existing?.hint ?: "") }
        box.addView(text("${Keys.display(t)} · ${money(t.amount, true)} on ${date(t.date)}", 14f, SUB))
        box.addView(amount); box.addView(quick); box.addView(dateChip, lp(ViewGroup.LayoutParams.WRAP_CONTENT)); box.addView(hint)
        box.addView(text("The part you get back stays out of the Spielraum, and so does the money when it comes. The rest counts as spending. " +
            "Money that comes back is matched automatically when one booking fits (±15 %); several bookings can be matched by hand. " +
            "If less comes back, close it: the missing part then counts.", 12.5f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        AlertDialog.Builder(this).setTitle("Expect money back").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val a = Text.cents(amount.text.toString())?.let { abs(it) }?.coerceAtMost(abs(t.amount))
                if (a == null || a == 0L) { Ui.message(this, "Expect money back", "Please enter the amount you expect back."); return@setPositiveButton }
                val p = (existing ?: Planned("rf:${t.id}", "Back: ${Keys.display(t)}", a, day, t.date, origin = t.id, category = s.cat.of(t)))
                    .copy(amount = a, date = day, hint = hint.text.toString().trim())
                write { store.savePlan(p); AppLog.i("money expected back (${if (a == abs(t.amount)) "full" else "part"})") }
            }
            .setNegativeButton("Cancel", null).show()
    }

    // ---------------------------------------------------------------- set aside (reserve) and deficit

    /** a booking of money that came in, which is not salary, a transfer or money back */
    private fun isAsideCandidate(s: State, t: Tx): Boolean {
        if (t.amount < Reserves.MIN_OFFER) return false
        val c = s.cat.of(t)
        if (c == Categories.TRANSFER || c == Categories.REIMBURSEMENT || c == Categories.TAX_REFUND) return false
        if (s.treat.of(t) != Treat.COUNT || t.id in s.fc.countedPart || s.planOf.containsKey(t.id)) return false
        if (s.reserves.any { it.tx == t.id }) return false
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
        box.addView(text("${Keys.display(t)} · ${money(t.amount, true)} on ${date(t.date)}\n\nMoney put aside stays in your balance, but not in the Spielraum — as if it were not there. " +
            "Release parts of it later, whenever you want to use them.", 13f, SUB))
        val amount = editText("Put aside (€), at most ${money(t.amount)}", eur(existing?.amount ?: t.amount), true)
        val name = editText("What for / from whom", existing?.name ?: Keys.display(t))
        val note = editText("Note (optional)", existing?.note ?: "")
        box.addView(amount); box.addView(name); box.addView(note)
        val b = AlertDialog.Builder(this).setTitle(if (existing != null) "Change the money put aside" else "Plan this money").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(if (existing != null) "Save" else "Put aside") { _, _ ->
                val a = Text.cents(amount.text.toString())?.let { abs(it) }
                if (a == null || a == 0L || a > t.amount) { Ui.message(this, "Plan this money", "Please enter an amount up to ${money(t.amount)}."); return@setPositiveButton }
                val r = (existing ?: Reserve("r" + System.currentTimeMillis().toString(36), "", a, t.date, t.id)).copy(
                    amount = a, name = name.text.toString().trim().ifEmpty { Keys.display(t) }, note = note.text.toString().trim())
                write { store.setSetting(Reserves.key(r.id), Reserves.value(r)); AppLog.i("money put aside") }
            }
            .setNegativeButton("Cancel", null)
        b.setNeutralButton(if (existing != null) "Count it again" else "Count as income") { _, _ ->
            write {
                if (existing != null) store.setSetting(Reserves.key(existing.id), null) else store.setSetting(Reserves.SKIP + t.id, "1")
            }
        }
        b.show()
    }

    private fun deficitNets(s: State): List<CycleNet> {
        val fc = s.fc
        val aside = Reserves.asideByTx(s.reserves)
        return Deficit.cycleNets(fc.cycle, s.data.txs, s.settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1, LocalDate.of(fc.today.year, 1, 1), fc.asOf) { d, c ->
            Forecaster.compute(d, c, s.accounts, s.data.txs, s.recs, emptyMap(), s.cat::of, s.treat::of, s.data.plans, aside = aside)
        }
    }

    /** overview card: money set aside and the result of the year */
    private fun reserveCard(col: LinearLayout, s: State) {
        val total = Reserves.total(s.reserves)
        val nets = deficitNets(s)
        val done = nets.filter { !it.running }
        val cum = Deficit.cumulative(nets)
        val fc = s.fc
        if (total == 0L && fc.setAside == 0L && fc.plannedOpenAside == 0L && done.isEmpty() && s.deficitPlans.isEmpty()) return
        col.addView(section("Set aside & deficit"))
        val c = card()
        val a = row("💰 Set aside", money(total), sub = if (total == 0L) "nothing put aside — gifts and one-off money can wait here"
            else "not in the Spielraum" + (if (fc.reserveReleased != 0L) " · ${money(fc.reserveReleased)} released this cycle" else "") +
                (if (fc.plannedOpenAside != 0L) " · ${money(fc.plannedOpenAside)} expected" else ""))
        clickable(a) { open(Page.Reserve) }
        c.addView(a)
        if (done.isNotEmpty()) {
            val r = row("📉 Result this year", money(cum, true), if (cum < 0) RED else GREEN, sub = "${done.size} complete cycle${if (done.size == 1) "" else "s"} · income against spending")
            clickable(r) { open(Page.DeficitPage) }
            c.addView(r)
        }
        if (fc.deficitRepay != 0L) {
            val r = row("Deficit repayment", money(fc.deficitRepay, true), RED, sub = "part of this cycle's Spielraum goes to pay the deficit back")
            clickable(r) { open(Page.DeficitPage) }
            c.addView(r)
        }
        col.addView(c)
    }

    private fun reservePage(s: State) {
        val col = page("Set aside")
        val fc = s.fc
        val total = Reserves.total(s.reserves)
        val top = card()
        top.addView(text("Put aside virtually", 14f, SUB))
        top.addView(text(money(total), 28f, TEXT, true))
        top.addView(text((if (total == 0L) "Nothing yet. " else "Still in your balance, but not part of the Spielraum. ") +
            "Gifts and one-off money can wait here, so a single big booking does not make a single month look rich.", 13.5f, SUB))
        if (fc.setAside > 0) top.addView(row("Put aside from this cycle's bookings", money(fc.setAside), SUB))
        if (fc.reserveReleased > 0) top.addView(row("Released into this cycle", money(fc.reserveReleased, true), GREEN, sub = "raises this cycle's Spielraum"))
        col.addView(top)
        val byId = s.data.txs.associateBy { it.id }
        if (s.reserves.isNotEmpty()) {
            col.addView(section("Your reserves (${s.reserves.size})"))
            val c = card()
            s.reserves.forEachIndexed { i, r ->
                if (i > 0) c.addView(divider())
                val t = byId[r.tx]
                val row = row("💰 ${r.name}", money(r.left), if (r.left > 0) TEXT else SUB,
                    sub = "${money(r.amount)} put aside on ${date(r.date)}" + (if (r.released > 0) " · ${money(r.released)} released" else "") +
                        (t?.let { " · from ${Keys.display(it)}" } ?: "") + (if (r.note.isNotBlank()) " · ${r.note}" else ""))
                clickable(row) { reserveOptions(s, r) }
                c.addView(row)
            }
            col.addView(c)
        }
        val planned = fc.plans.filter { it.plan.setAside && it.plan.amount > 0 && it.txs.isEmpty() }
        if (planned.isNotEmpty()) {
            col.addView(section("Expected, to be put aside"))
            val c = card()
            for (ps in planned) {
                val r = row("📅 ${ps.plan.name}", money(ps.plan.amount, true), GREEN, sub = "due ${date(ps.plan.date)} · put aside automatically when it arrives")
                clickable(r) { open(Page.Plan(ps.plan.id)) }
                c.addView(r)
            }
            col.addView(c)
        }
        val cands = asideCandidates(s).filter { !it.date.isBefore(fc.today.minusDays(120)) }.take(6)
        if (cands.isNotEmpty()) {
            col.addView(section("Money that came in"))
            val c = card()
            for (t in cands) {
                val r = row(Keys.display(t), money(t.amount, true), GREEN, sub = "${date(t.date)} · tap to put it aside")
                clickable(r) { planMoney(s, t) }
                c.addView(r)
            }
            col.addView(c)
        }
        val a = card()
        actionRow(a, "＋ Expect money to put aside", "e.g. a gift of 10.000 € that is coming: it will not raise the Spielraum") { planForm(null) }
        actionRow(a, "Result this year & deficit", "income against spending, and paying a deficit back") { open(Page.DeficitPage) }
        col.addView(a)
    }

    private fun reserveOptions(s: State, r: Reserve) {
        val t = s.data.txs.firstOrNull { it.id == r.tx }
        val opts = listOf("Release into this cycle…", "Rename / note…") + (if (t != null) listOf("Open the booking") else emptyList()) + "Count it as income again (delete)"
        AlertDialog.Builder(this).setTitle("💰 ${r.name}").setMessage("${money(r.left)} of ${money(r.amount)} still set aside.")
            .setItems(opts.toTypedArray()) { _, i ->
                when (opts[i]) {
                    "Release into this cycle…" -> {
                        if (r.left <= 0) { Ui.message(this, "Release", "Nothing left to release."); return@setItems }
                        Ui.askAmount(this, "Release into this cycle", r.left, "Up to ${money(r.left)}. The amount raises this cycle's Spielraum (it is then money you may spend).") { a ->
                            val amt = minOf(abs(a), r.left)
                            if (amt > 0) write { store.setSetting(Reserves.key(r.id), Reserves.value(r.copy(releases = r.releases + (s.fc.today to amt)))); AppLog.i("reserve released") }
                        }
                    }
                    "Rename / note…" -> {
                        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
                        val name = editText("Name", r.name); val note = editText("Note", r.note)
                        box.addView(name); box.addView(note)
                        AlertDialog.Builder(this).setTitle("Reserve").setView(box).setPositiveButton("OK") { _, _ ->
                            write { store.setSetting(Reserves.key(r.id), Reserves.value(r.copy(name = name.text.toString().trim().ifEmpty { r.name }, note = note.text.toString().trim()))) }
                        }.setNegativeButton("Cancel", null).show()
                    }
                    "Open the booking" -> open(Page.Booking(r.tx))
                    else -> AlertDialog.Builder(this).setTitle("Delete this reserve?")
                        .setMessage("The ${money(r.amount)} count as income of ${date(r.date)} again (in the cycle it came in).")
                        .setPositiveButton("Delete") { _, _ -> write { store.setSetting(Reserves.key(r.id), null); if (r.tx.isNotEmpty()) store.setSetting(Reserves.SKIP + r.tx, "1") } }
                        .setNegativeButton("Cancel", null).show()
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun deficitPage(s: State) {
        val col = page("Result this year")
        val fc = s.fc
        val nets = deficitNets(s)
        val done = nets.filter { !it.running }
        val run = nets.firstOrNull { it.running }
        val cum = Deficit.cumulative(nets); val defM = Deficit.deficitMonths(nets)
        val deficit = maxOf(0L, -cum)
        val startsNow = listOf(fc.cycle.start) + s.prevStarts
        val top = card()
        top.addView(text("Since 1 January · ${done.size} complete cycle${if (done.size == 1) "" else "s"}", 14f, SUB))
        top.addView(text(money(cum, true), 28f, if (cum < 0) RED else GREEN, true))
        top.addView(text(if (done.isEmpty()) "Not enough complete cycles yet." else if (cum < 0)
            "More spent than earned: a deficit of ${money(deficit)}" + (if (defM > deficit) " (deficit cycles alone: ${money(defM)}; the good ones made up ${money(defM - deficit)})" else "") + "."
            else "More earned than spent so far — no deficit.", 13.5f, SUB))
        top.addView(text("Income against spending per cycle, without transfers, money put aside and money expected back.", 12f, SUB).apply { setPadding(0, dp(4), 0, 0) })
        col.addView(top)
        if (nets.isNotEmpty()) {
            col.addView(section("Result per cycle"))
            val c = card()
            c.addView(NetBarChart(this).apply { this.nets = nets; labels = nets.map { monthName(it.cycle.start) } })
            c.addView(text("Bars: result of the cycle · dashed line: running total · pale bar: the cycle that is still running.", 12f, SUB))
            col.addView(c)
            val t = card()
            t.addView(hbox().apply {
                addView(text("Cycle", 12f, SUB, true), lp(0, weight = 1f))
                for (h in listOf("income", "spending", "result")) addView(text(h, 12f, SUB, true).apply { gravity = Gravity.END }, lp(dp(84)))
            })
            for (n in nets) {
                val r = hbox().apply { setPadding(0, dp(6), 0, dp(6)) }
                val left = vbox()
                left.addView(text(monthName(n.cycle.start) + (if (n.running) " · running" else ""), 15f, TEXT))
                left.addView(text("${day(n.cycle.start)} – ${day(n.cycle.end)}", 12f, SUB))
                r.addView(left, lp(0, weight = 1f))
                r.addView(text(money(n.income), 13f, SUB).apply { gravity = Gravity.END }, lp(dp(84)))
                r.addView(text(money(n.spending), 13f, SUB).apply { gravity = Gravity.END }, lp(dp(84)))
                r.addView(text(money(n.net, true), 13f, amountColor(n.net), true).apply { gravity = Gravity.END }, lp(dp(84)))
                clickable(r) { showTx(null, n.cycle.start, n.cycle.end, monthName(n.cycle.start)) }
                t.addView(r)
            }
            t.addView(divider())
            t.addView(row("Total (complete cycles)", money(cum, true), if (cum < 0) RED else GREEN, bold = true))
            col.addView(t)
        }
        if (run != null) col.addView(text("The running cycle so far: ${money(run.net, true)} (income ${money(run.income)}, spending ${money(run.spending)}).", 12.5f, SUB).apply { setPadding(dp(16), dp(2), dp(16), 0) })

        col.addView(section("Pay the deficit back"))
        val pc = card()
        if (s.deficitPlans.isEmpty()) pc.addView(text(if (deficit > 0) "Spread the deficit over the next cycles: every cycle's Spielraum is smaller by its share, so the account recovers step by step." else "No repayment plan.", 13.5f, SUB))
        var openSum = 0L
        for (p in s.deficitPlans) {
            val paid = Deficit.repaidSoFar(p, startsNow); openSum += p.amount - paid
            val r = row(p.name, money(p.amount), sub = "${p.cycles} cycle${if (p.cycles == 1) "" else "s"} from ${date(p.from)} · ${money(paid)} paid back so far")
            clickable(r) { deficitOptions(p) }
            pc.addView(r)
        }
        if (s.deficitPlans.isNotEmpty()) pc.addView(text("Still to pay back: ${money(openSum)}", 13.5f, SUB))
        pc.addView(button(if (deficit > 0) "Pay back ${money(deficit)}…" else "New repayment…") { planRepayment(s, deficit) }, lp().apply { setMargins(0, dp(8), 0, 0) })
        col.addView(pc)

        col.addView(section("Ideas to save"))
        val ic = card()
        val ideas = Deficit.savingIdeas(s.avg, s.data.budgets, setOf("housing", "insurance"), 10)
        if (ideas.isEmpty()) ic.addView(text("Not enough spending data yet — import a few months first.", 13.5f, SUB))
        for (i in ideas) {
            val h = hbox()
            val r = row(Categories.name(i.category), "−${money(i.saves)} / month", GREEN,
                sub = "Ø ${money(i.avg)} / month" + (i.budget?.let { " · budget ${money(it)}" } ?: " · no budget") + " · ${i.cutPct} % less")
            clickable(r) { open(Page.Budget(i.category)) }
            h.addView(r, lp(0, weight = 1f))
            h.addView(chip("Set budget") { cutBudget(s, i.category, i.avg, i.cutPct) }, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
            ic.addView(h)
        }
        if (ideas.isNotEmpty()) {
            val save = ideas.sumOf { it.saves }
            ic.addView(divider())
            ic.addView(row("All ${ideas.size} cut by 10 %", "−${money(save)} / month", GREEN, bold = true,
                sub = if (deficit > 0 && save > 0) "the deficit of ${money(deficit)} would be gone in about ${(deficit + save - 1) / save} month${if ((deficit + save - 1) / save == 1L) "" else "s"}" else "and then stays in your account"))
            ic.addView(button("Set all these budgets…", filled = false) { cutAll(s, ideas.map { it.category to it.avg }) }, lp().apply { setMargins(0, dp(6), 0, 0) })
        }
        ic.addView(text("Fixed costs like rent and insurance are not suggested — they change with a contract, not with a budget.", 12f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        col.addView(ic)
    }

    private fun planRepayment(s: State, deficit: Long) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text("Each cycle a share is subtracted from the Spielraum (line “Deficit repayment”) — like carrying an overrun over several cycles. " +
            "Nothing is booked: you just plan to spend less.", 13f, SUB))
        val amount = editText("Amount to pay back (€)", eur(deficit), true)
        val cycles = editText("Over how many cycles (1–24)", "3", true).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val name = editText("Name", "Deficit ${s.fc.today.year}")
        var thisCycle = false
        val startChip = chip("") {}
        fun show() { startChip.text = if (thisCycle) "Start with this cycle (${day(s.fc.start)}) ⇄" else "Start with the next cycle (${day(s.fc.end.plusDays(1))}) ⇄" }
        show(); clickable(startChip) { thisCycle = !thisCycle; show() }
        box.addView(amount); box.addView(cycles); box.addView(name); box.addView(startChip, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(8), 0, 0) })
        AlertDialog.Builder(this).setTitle("Pay the deficit back").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Start") { _, _ ->
                val a = Text.cents(amount.text.toString())?.let { abs(it) }
                val n = cycles.text.toString().toIntOrNull()
                if (a == null || a == 0L || n == null || n !in 1..24) { Ui.message(this, "Deficit", "Please enter an amount and 1 to 24 cycles."); return@setPositiveButton }
                val p = DeficitPlan("d" + System.currentTimeMillis().toString(36), name.text.toString().trim().ifEmpty { "Deficit" }, a, if (thisCycle) s.fc.start else s.fc.end.plusDays(1), n)
                write { store.setSetting(Deficit.PREFIX + p.id, Deficit.value(p)); AppLog.i("deficit repayment planned") }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun deficitOptions(p: DeficitPlan) {
        AlertDialog.Builder(this).setTitle(p.name).setItems(arrayOf("Stop this repayment", "Change the number of cycles…")) { _, i ->
            if (i == 0) AlertDialog.Builder(this).setTitle("Stop the repayment?").setMessage("The Spielraum is not reduced any more.")
                .setPositiveButton("Stop") { _, _ -> write { store.setSetting(Deficit.PREFIX + p.id, null) } }.setNegativeButton("Cancel", null).show()
            else {
                val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
                val n = editText("Over how many cycles (1–24)", p.cycles.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
                box.addView(n)
                AlertDialog.Builder(this).setTitle("Cycles").setView(box).setPositiveButton("OK") { _, _ ->
                    n.text.toString().toIntOrNull()?.takeIf { it in 1..24 }?.let { k -> write { store.setSetting(Deficit.PREFIX + p.id, Deficit.value(p.copy(cycles = k))) } }
                }.setNegativeButton("Cancel", null).show()
            }
        }.show()
    }

    private fun cutValue(avg: Long, pct: Int) = maxOf(1000L, Math.round(avg * (100 - pct) / 100.0 / 1000.0) * 1000)

    private fun cutBudget(s: State, cat: String, avg: Long, pct: Int) {
        val v = cutValue(avg, pct)
        val cur = s.data.budgets[cat]
        if (cur != null && cur <= v) { Ui.message(this, "Budget", "The budget ${money(cur)} is already below ${money(v)}."); return }
        AlertDialog.Builder(this).setTitle("Budget for ${Categories.name(cat)}")
            .setMessage("Set the budget to ${money(v)} per cycle ($pct % under the average of ${money(avg)})." + (cur?.let { " Now: ${money(it)}." } ?: ""))
            .setPositiveButton("Set budget") { _, _ -> write { store.setBudget(cat, v) } }.setNegativeButton("Cancel", null).show()
    }

    private fun cutAll(s: State, items: List<Pair<String, Long>>) {
        AlertDialog.Builder(this).setTitle("Set budgets")
            .setMessage(items.joinToString("\n") { (c, a) -> "${Categories.name(c)}  ${money(cutValue(a, 10))}" } +
                "\n\n10 % under the average of the last 3 months (rounded to 10 €). Existing budgets that are lower stay.")
            .setPositiveButton("Set budgets") { _, _ ->
                write { for ((c, a) in items) { val v = cutValue(a, 10); val cur = s.data.budgets[c]; if (cur == null || cur > v) store.setBudget(c, v) } }
            }.setNegativeButton("Cancel", null).show()
    }

    // ---------------------------------------------------------------- text rules

    /**
     * Create or edit a text rule: a pattern (suggested from [sample]) with a live count and preview of
     * the bookings it matches.
     */
    private fun patternDialog(s: State, category: String, sample: Tx?, existing: PatternRule?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text("Bookings whose counterparty, purpose or type match this pattern get ${Categories.name(category)} — also future ones. " +
            "Ignores case; “.*” = anything in between, “a|b” = a or b; umlauts can be written as ae / oe / ue.", 13f, SUB))
        val input = EditText(this).apply {
            setSingleLine(); textSize = 15f
            setText(existing?.pattern ?: sample?.let { Patterns.suggest(it, s.data.txs) } ?: "")
        }
        box.addView(input)
        var sign = existing?.sign ?: sample?.let { if (it.amount < 0) -1 else 1 } ?: 0
        val dir = chip("") {}
        fun showDir() { dir.text = when (sign) { -1 -> "Payments only ⇄"; 1 -> "Incoming only ⇄"; else -> "Both directions ⇄" } }
        box.addView(dir, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(6), 0, dp(6)) })
        val preview = text("", 13f, TEXT)
        box.addView(preview)
        fun update() {
            val p = input.text.toString()
            val err = Patterns.error(p)
            if (err != null) { preview.text = "Invalid pattern: $err"; preview.setTextColor(RED); return }
            val rule = PatternRule("x", p, category, sign)
            val hits = s.txs.filter { rule.matches(it) }
            preview.setTextColor(TEXT)
            preview.text = "${hits.size} booking${if (hits.size == 1) "" else "s"} match" + (if (hits.isEmpty()) "" else ":\n") +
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
        val b = AlertDialog.Builder(this).setTitle("Similar bookings → ${Categories.name(category)}").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val p = input.text.toString().trim()
                if (Patterns.error(p) != null) { Ui.message(this, "Text rule", "The pattern is not valid."); return@setPositiveButton }
                val id = existing?.id ?: "r${System.currentTimeMillis()}"
                write {
                    store.setSetting("prule:$id", "$category\t$sign\t$p")
                    if (sample != null) store.setTxCategory(sample.id, null)
                    AppLog.i("text rule saved")
                }
            }
            .setNegativeButton("Cancel", null)
        if (existing != null) b.setNeutralButton("Delete") { _, _ -> write { store.setSetting("prule:${existing.id}", null) } }
        b.show()
    }

    private fun textRulesDialog() {
        val s = st ?: return
        val rules = s.cat.patterns
        if (rules.isEmpty()) {
            Ui.message(this, "Text rules", "No text rules yet. Change a booking's category and choose “All similar bookings” to create one.")
            return
        }
        val items = rules.map { r ->
            val n = s.txs.count { r.matches(it) }
            "“${r.pattern}”\n→ ${Categories.name(r.category)} · ${when (r.sign) { -1 -> "payments"; 1 -> "incoming"; else -> "both" }} · $n bookings"
        }
        AlertDialog.Builder(this).setTitle("Text rules (first match wins)")
            .setItems(items.toTypedArray()) { _, i -> patternDialog(s, rules[i].category, null, rules[i]) }
            .setNegativeButton("Close", null).show()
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
        val limitText = b?.let { " of ${money(it.effLimit)}" } ?: ""
        c.addView(row("Spent this cycle", money(spent) + limitText, bold = true,
            sub = if (fixedNow != 0L) "recurring payments ${money(fixedNow)} · other ${money(spent - fixedNow)}" else null))
        if (b != null) {
            val over = spent > b.effLimit
            c.addView(progress(spent, b.effLimit, if (over) RED else if (spent * 100 > b.effLimit * 85) 0xFFE0A100.toInt() else GREEN))
            c.addView(text((if (over) "${money(spent - b.effLimit)} over" else "${money(b.effLimit - spent)} left") +
                (if (b.fixedOpen > 0) " · ${money(b.fixedOpen)} of it for recurring payments still due" else ""), 13f, if (over) RED else SUB))
            if (recMonthly > b.limit) c.addView(text("⚠ The recurring payments of this category (${money(recMonthly)} / month) are more than the budget.", 13f, RED))
        } else {
            c.addView(text("No budget for this category yet.", 13f, SUB))
        }
        if (recMonthly > 0) c.addView(row("Recurring payments", "${money(recMonthly)} / month", SUB, sub = "confirmed, in this category"))
        // carry-over: what is carried into this cycle, where from, and this budget's setting
        if (b != null) {
            val prevStarts = History.cycles(fc.cycle, s.data.txs, s.settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1, 4).reversed().map { it.start }
            for (e in Carry.parse(s.settings).filter { it.category == cat && it.amount != 0L }) {
                val k = prevStarts.indexOfFirst { abs(ChronoUnit.DAYS.between(it, e.from)) <= 7 } + 1
                val share = Carry.share(e, k)
                if (share == 0L) continue
                val h = hbox()
                h.addView(row(if (e.amount < 0) "Overrun of ${monthName(e.from)}" else "Left over from ${monthName(e.from)}", money(share, true), amountColor(share),
                    sub = "${money(abs(e.amount))} ${if (e.amount < 0) "over" else "left"}" + (if (e.cycles > 1) " · part $k of ${e.cycles}" else "") +
                        " · ${if (share < 0) "budget smaller, made up in the Spielraum" else "budget bigger, from that cycle"}"), lp(0, weight = 1f))
                h.addView(chip("Undo") { write { store.setSetting(Carry.key(cat, e.from), Carry.value(0, 0)); AppLog.i("carry-over undone") } },
                    lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
                c.addView(h)
            }
            val own = s.settings[Carry.PER_CATEGORY + cat]
            actionRow(c, "Carry-over: " + (own?.let { Carry.mode(s.settings, cat).label } ?: "as all budgets (${Carry.mode(s.settings).label})"),
                "what happens to an overrun or leftover at the end of a cycle", TEXT) {
                val modes = CarryMode.values()
                AlertDialog.Builder(this).setTitle("Carry-over for ${Categories.name(cat)}")
                    .setItems((listOf("As all budgets") + modes.map { it.label }).toTypedArray()) { _, i ->
                        write { store.setSetting(Carry.PER_CATEGORY + cat, if (i == 0) null else modes[i - 1].name) }
                    }.show()
            }
        }
        c.addView(row("Average per month", s.avg[cat]?.let { money(it) } ?: "–", SUB, sub = "last 3 complete months, recurring payments included"))
        c.addView(row("Cycle", cycleText(fc.cycle), SUB))
        val bh = hbox().apply { setPadding(0, dp(8), 0, 0) }
        bh.addView(button(if (b == null) "Set budget" else "Change amount") { budgetDialog(s, cat) }, lp(0, weight = 1f))
        if (b != null) bh.addView(button("Delete", filled = false) {
            AlertDialog.Builder(this).setTitle("Delete the budget?")
                .setPositiveButton("Delete") { _, _ -> write { store.setBudget(cat, null) } }
                .setNegativeButton("Cancel", null).show()
        }, lp(0, weight = 1f).apply { setMargins(dp(8), 0, 0, 0) })
        c.addView(bh)
        col.addView(c)

        // history: what was spent in the last cycles, against the current limit
        val day = s.settings[Keys2.CYCLE_DAY]?.toIntOrNull() ?: 1
        val past = History.cycles(fc.cycle, s.data.txs, day, 6)
        val first = s.data.txs.minOfOrNull { it.date }
        val bars = past.filter { first != null && !it.end.isBefore(first) }.map { cy ->
            val sp = History.split(cy, cat, s.data.txs, s.recs, counted, s.cat::of, s.treat::of, part)
            BarChart.Bar(cy.start.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), sp.variable, false, sp.fixed)
        } + BarChart.Bar("now", spent, true, fixedNow)
        if (bars.size >= 2) {
            col.addView(section("Previous cycles"))
            val hc = card()
            hc.addView(BarChart(this).apply { this.bars = bars; limit = b?.limit })
            val hasFixed = bars.any { it.fixed != 0L }
            hc.addView(text((if (hasFixed) "Grey: recurring payments · colour: other spending. " else "") +
                (if (b != null) "Bars over the dashed line: more than the current budget. " else "No budget set. ") +
                "“now” is the running cycle.", 12f, SUB).apply { setPadding(0, dp(4), 0, 0) })
            col.addView(hc)
        }

        val a = card()
        actionRow(a, "＋ Add bookings to this budget", "move bookings of this cycle from other categories here") { open(Page.BudgetAdd(cat)) }
        col.addView(a)

        val inBudget = s.txs.filter { fc.buckets[it.id] in setOf(Bucket.VARIABLE, Bucket.MONEY_IN, Bucket.FIXED_PAID) && s.cat.of(it) == cat }
        txList(col, s, "In the budget this cycle", inBudget)
        if (inBudget.isNotEmpty()) col.addView(text("Tap a booking to move it to another category (or to a recurring payment).", 12f, SUB).apply { setPadding(dp(16), dp(2), dp(16), 0) })
        if (inBudget.isEmpty()) col.addView(text("No bookings in this category in this cycle yet.", 13f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) })
        // money back for payments of this category: open ones, and those of this cycle
        val byId = s.data.txs.associateBy { it.id }
        val refunds = fc.plans.filter { ps ->
            val o = byId[ps.plan.origin]
            ps.plan.isRefund && o != null && s.cat.of(o) == cat &&
                (ps.open || !o.date.isBefore(fc.start) || ps.txs.any { !it.date.isBefore(fc.start) } || (ps.plan.closed?.isBefore(fc.start) == false))
        }.sortedByDescending { byId[it.plan.origin]!!.date }
        if (refunds.isNotEmpty()) {
            col.addView(section("Money back (${refunds.size}) · ${money(refunds.sumOf { it.received }, true)} received"))
            val rc = card()
            refunds.forEachIndexed { i, ps ->
                if (i > 0) rc.addView(divider())
                val o = byId[ps.plan.origin]!!
                val r = row("↺ " + Keys.display(o), "${money(ps.received)} of ${money(ps.plan.amount)}", if (ps.open) GREEN else SUB,
                    sub = "paid ${money(o.amount, true)} on ${date(o.date)} · counts ${money(o.amount + ps.plan.amount, true)} · " + planStatus(ps, fc.today))
                clickable(r) { open(Page.Plan(ps.plan.id)) }
                rc.addView(r)
            }
            col.addView(rc)
            col.addView(text("The part that comes back is not in the budget, nor is the money when it comes. Open one to match or close it.",
                12f, SUB).apply { setPadding(dp(16), dp(2), dp(16), 0) })
        }
    }

    /** bookings of this cycle in other categories; tapping one moves it into [cat] */
    private fun budgetAddPage(s: State, cat: String) {
        val col = page("Add to ${Categories.name(cat)}")
        col.addView(text("Bookings of this cycle from other categories. Tap one to move it into ${Categories.name(cat)} — " +
            "only this booking, all from its counterparty, or all similar ones.", 13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val cand = s.txs.filter { (s.fc.buckets[it.id] == Bucket.VARIABLE || s.fc.buckets[it.id] == Bucket.FIXED_PAID) && s.cat.of(it) != cat }
        searchableTxList(col, s, "Search name, purpose, amount", "Nothing to add.", { q ->
            if (q.isEmpty()) cand else cand.filter { Search.matches(it, q, Categories.name(s.cat.of(it))) }
        }, { t -> "${date(t.date)} · ${Categories.name(s.cat.of(t))}" }) { t -> applyCategory(t, cat) }
    }

    // ---------------------------------------------------------------- AI review, manual recurring links

    /** share the open "Other" counterparties as text for an AI assistant (Claude, Gemini …) */
    private fun shareForAi(s: State) {
        val items = Review.items(s.txs, s.cat::of)
        if (items.isEmpty()) { Ui.message(this, "Review", "Nothing in “Other”."); return }
        val (text, n) = Review.export(items, Categories.all)
        AlertDialog.Builder(this).setTitle("Categorise with an AI")
            .setMessage("Shares ${if (n < items.size) "the $n largest of ${items.size}" else "all $n"} counterparties in “Other” as text: names, " +
                "short purposes (without IBANs and reference numbers) and amounts, plus the answer format.\n\n" +
                "Choose your AI app (e.g. Claude or Gemini). Then copy its answer and use “Import AI answer”, or share the answer back to Spielraum.")
            .setPositiveButton("Share") { _, _ ->
                AppLog.i("review export: $n of ${items.size} items, ${text.length} chars")
                val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text); putExtra(Intent.EXTRA_SUBJECT, "Categorise my bookings") }
                startActivity(Intent.createChooser(send, "Share with your AI app"))
            }
            .setNegativeButton("Cancel", null).show()
    }

    /** paste (or receive) the AI's JSON answer */
    private fun importAiAnswer(prefill: String? = null) {
        if (prefill != null) { previewAiAnswer(prefill); return }
        val input = EditText(this).apply {
            hint = "Paste the AI's answer (JSON) here"
            minLines = 6; maxLines = 12; gravity = Gravity.TOP; textSize = 13f
        }
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
        AlertDialog.Builder(this).setTitle("Import AI answer").setView(box)
            .setPositiveButton("Check") { _, _ -> previewAiAnswer(input.text.toString()) }
            .setNeutralButton("Paste") { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                previewAiAnswer(cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: "")
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun previewAiAnswer(text: String) {
        val s = st ?: run { reload { previewAiAnswer(text) }; return }
        val items = Review.items(s.txs, s.cat::of).associateBy { it.id }
        val ans = try { Review.parse(text, items, Categories.all.map { it.id }.toSet()) } catch (e: Exception) {
            AppLog.w("AI answer not readable: ${e.message}")
            Ui.message(this, "Import AI answer", "The answer could not be read: ${e.message}"); return
        }
        AppLog.i("AI answer: ${ans.assignments.size} assignments, ${ans.newCategories.size} new categories, ${ans.problems.size} problems")
        if (ans.assignments.isEmpty()) { Ui.message(this, "Import AI answer", "No usable assignments." + ans.problems.take(5).joinToString("\n", "\n\n")); return }
        val byKey = items.values.associateBy { it.key }
        val newNames = ans.newCategories.associate { it.id to "${it.icon} ${it.name}" }
        val lines = ans.assignments.entries.take(40).joinToString("\n") { (k, c) ->
            "${byKey[k]?.name?.take(28) ?: k} → ${newNames[c] ?: Categories.name(c)}"
        }
        val msg = (if (ans.newCategories.isNotEmpty()) "New categories: ${ans.newCategories.joinToString { "${it.icon} ${it.name}" }}\n\n" else "") +
            lines + (if (ans.assignments.size > 40) "\n… and ${ans.assignments.size - 40} more" else "") +
            (if (ans.problems.isNotEmpty()) "\n\nSkipped: " + ans.problems.take(5).joinToString("; ") else "") +
            "\n\nEach applies to all bookings of that counterparty, also future ones."
        AlertDialog.Builder(this).setTitle("Apply ${ans.assignments.size} categories?").setMessage(msg)
            .setPositiveButton("Apply") { _, _ ->
                write {
                    for (c in ans.newCategories) store.setSetting("cat:${c.id}", "${c.icon}|${c.name}")
                    for ((k, c) in ans.assignments) store.setRule(k, c)
                    AppLog.i("AI answer applied")
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    /** add a booking to a recurring payment by hand */
    private fun linkToRecurring(s: State, t: Tx) {
        val sign = if (t.amount < 0) -1 else 1
        if (s.recs.none { it.status != RecStatus.REJECTED && it.sign == sign }) {
            Ui.message(this, "Recurring payments", "There are no recurring ${if (sign < 0) "payments" else "incomes"} yet."); return
        }
        open(Page.LinkRec(t.id))
    }

    /** choose the recurring payment a booking belongs to (searchable) */
    private fun linkRecPage(s: State, t: Tx) {
        val col = page("Add to a recurring payment")
        col.addView(text("${Keys.display(t)} · ${money(t.amount, true)} on ${date(t.date)}", 14f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val sign = if (t.amount < 0) -1 else 1
        val cands = s.recs.filter { it.status != RecStatus.REJECTED && it.sign == sign }
            .sortedWith(compareBy({ it.key.substringBefore(Recurring.MANDATE) != Keys.group(t) }, { abs(abs(it.effAmount) - abs(t.amount)) }))
        val holder = vbox()
        fun fill(q: String) {
            holder.removeAllViews()
            val items = cands.filter { r -> q.isBlank() || Text.fold(r.name + " " + Categories.name(r.category)).contains(Text.fold(q.trim())) || Search.amountMatches(r.effAmount, q) }
            if (items.isEmpty()) { holder.addView(text("Nothing found.", 14f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) }); return }
            val c = card()
            items.forEachIndexed { i, r ->
                if (i > 0) c.addView(divider())
                val row = row(r.name, money(r.effAmount, true), amountColor(r.effAmount),
                    sub = "${r.period.label} · ${Categories.name(r.category)} · ${if (r.status == RecStatus.CONFIRMED) "confirmed" else "to review"}")
                clickable(row) {
                    pages.removeAt(pages.size - 1)
                    write { store.setSetting("rlink:${t.id}", r.id); AppLog.i("booking linked to a recurring payment") }
                }
                c.addView(row)
            }
            holder.addView(c)
        }
        searchField(col, "Search name, category, amount") { fill(it) }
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
            if (items.isEmpty()) { holder.addView(text(if (q.isBlank()) empty else "Nothing found.", 14f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) }); return }
            val c = card()
            items.take(150).forEachIndexed { i, t ->
                if (i > 0) c.addView(divider())
                val r = row(Keys.display(t), money(t.amount, true), amountColor(t.amount), sub = sub(t))
                clickable(r) { onPick(t) }
                c.addView(r)
            }
            if (items.size > 150) c.addView(text("… and ${items.size - 150} more — search to narrow it down", 12.5f, SUB))
            holder.addView(c)
        }
        searchField(col, hint) { fill(it) }
        col.addView(holder)
        fill(pageQuery)
    }

    /** bookings that belong to no recurring payment (or, when searching, any booking); tapping one adds it to [r] */
    private fun recAddPage(s: State, r: RecItem) {
        val col = page("Add to ${r.name}")
        col.addView(text("Bookings in the same direction that belong to no recurring payment yet, closest amount first. " +
            "Search to find any booking (also one now counted for another recurring payment). Tap one to add it.",
            13f, SUB).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val since = s.fc.today.minusDays(400)
        val active = s.recs.filter { it.status != RecStatus.REJECTED }
        val sameDir = { t: Tx -> (t.amount < 0) == (r.sign < 0) }
        searchableTxList(col, s, "Search name, purpose, amount", "Nothing to add — search for the booking.", { q ->
            if (q.isEmpty()) s.txs.filter { t -> sameDir(t) && t.date.isAfter(since) && active.none { Recurring.matches(t, it) } }
                .sortedWith(compareBy({ abs(abs(it.amount) - abs(r.effAmount)) }, { -it.date.toEpochDay() })).take(100)
            else s.txs.filter { t -> sameDir(t) && !Recurring.matches(t, r) && Search.matches(t, q, Categories.name(s.cat.of(t))) }
        }, { t -> date(t.date) + (active.firstOrNull { it.id != r.id && Recurring.matches(t, it) }?.let { " · now part of ${it.name}" } ?: "") + " · ${t.purpose.take(50)}" }) { t ->
            write { store.setSetting("rlink:${t.id}", r.id); AppLog.i("booking linked to a recurring payment") }
        }
    }

    // ---------------------------------------------------------------- wealth & liquidity

    /** overview card: money by how quickly it is available (not part of the Spielraum) */
    private fun wealthCard(col: LinearLayout, s: State) {
        val w = Wealth.summary(s.accounts, s.data.assets, s.fc.today)
        col.addView(section("Wealth & liquidity"))
        val c = card()
        c.addView(row(AssetKind.CASH.label, money(w.availableToday), if (w.availableToday < 0) RED else TEXT,
            sub = "bank accounts" + (if ((w.byKind[AssetKind.CASH] ?: 0) != 0L) " + cash at brokers" else "")))
        if (w.withinDays != 0L) c.addView(row(AssetKind.SECURITIES.label, money(w.withinDays), sub = "securities, sale takes a few days"))
        if (w.longTerm != 0L) c.addView(row(AssetKind.LONG_TERM.label, money(w.longTerm)))
        c.addView(divider())
        c.addView(row("Total", money(w.total), bold = true))
        if (s.data.assets.isEmpty()) c.addView(text("Add Scalable, Quirion & co. by hand: ＋ Add investment or savings.", 12.5f, SUB))
        clickable(c) { open(Page.Wealth) }
        col.addView(c)
    }

    private fun wealthPage(s: State) {
        val col = page("Wealth & liquidity")
        val w = Wealth.summary(s.accounts, s.data.assets, s.fc.today)
        val top = card()
        top.addView(row("Total", money(w.total), bold = true))
        top.addView(text("Not part of the Spielraum. Values of investments are entered by hand — update them when you look into the broker's app.", 12.5f, SUB))
        col.addView(top)

        val hist = Wealth.history(s.data.assetValues)
        if (hist.size >= 2) chartCard(col, "Investments & savings over time", hist, GREEN, dots = hist.size <= 40)

        for (kind in AssetKind.values()) {
            val assets = s.data.assets.filter { it.kind == kind }
            val accs = if (kind == AssetKind.CASH) s.accounts.filter { it.currency == "EUR" } else emptyList()
            if (assets.isEmpty() && accs.isEmpty()) continue
            val sum = assets.sumOf { it.value } + accs.sumOf { it.balance ?: 0 }
            col.addView(section("${kind.label} · ${money(sum)}"))
            val c = card()
            for (a in accs) {
                val r = row(a.name, a.balance?.let { money(it) } ?: "–", sub = "bank account · ${if (a.include) "in the Spielraum" else "not in the Spielraum"} · ${date(a.balanceDate)}")
                clickable(r) { accountOptions(a) }
                c.addView(r)
            }
            for (a in assets) {
                val age = ChronoUnit.DAYS.between(a.asOf, s.fc.today)
                val r = row(a.name, money(a.value), sub = "as of ${date(a.asOf)}" + (if (age > Wealth.STALE_DAYS) " · please update" else "") +
                    (if (a.note.isNotBlank()) " · ${a.note}" else ""))
                if (age > Wealth.STALE_DAYS) ((r.getChildAt(0) as LinearLayout).getChildAt(1) as TextView).setTextColor(RED)
                clickable(r) { assetOptions(a) }
                c.addView(r)
            }
            col.addView(c)
        }
        val a = card()
        actionRow(a, "＋ Add investment or savings", "e.g. Scalable cash, Scalable portfolio, Quirion") { assetForm(null) }
        col.addView(a)
    }

    private fun assetOptions(a: Asset) {
        AlertDialog.Builder(this).setTitle(a.name)
            .setItems(arrayOf("Update value (today)…", "Edit…", "Delete")) { _, i ->
                when (i) {
                    0 -> Ui.askAmount(this, "${a.name} today", a.value, "Current value, e.g. from the broker's app.") { v ->
                        write { store.saveAsset(a.copy(value = v, asOf = LocalDate.now())); AppLog.i("asset value updated") }
                    }
                    1 -> assetForm(a)
                    else -> AlertDialog.Builder(this).setTitle("Delete ${a.name}?").setMessage("Its value history is deleted too.")
                        .setPositiveButton("Delete") { _, _ -> write { store.deleteAsset(a.id) } }
                        .setNegativeButton("Cancel", null).show()
                }
            }.show()
    }

    private fun assetForm(existing: Asset?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val name = EditText(this).apply { hint = "Name, e.g. Scalable portfolio"; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; setText(existing?.name ?: "") }
        val value = EditText(this).apply {
            hint = "Current value, e.g. 8400"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            existing?.let { setText("%.2f".format(Locale.GERMANY, it.value / 100.0)) }
        }
        val note = EditText(this).apply { hint = "Note (optional), e.g. Tagesgeld 2.5 %"; setSingleLine(); setText(existing?.note ?: "") }
        var kind = existing?.kind ?: AssetKind.SECURITIES
        val kindChip = chip("") {}
        fun showKind() { kindChip.text = "${kind.label} ▾" }
        showKind()
        clickable(kindChip) {
            AlertDialog.Builder(this).setTitle("Available …")
                .setItems(AssetKind.values().map { "${it.label} — ${it.hint}" }.toTypedArray()) { _, i -> kind = AssetKind.values()[i]; showKind() }.show()
        }
        box.addView(name); box.addView(value)
        box.addView(kindChip, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(8), 0, dp(4)) })
        box.addView(note)
        AlertDialog.Builder(this).setTitle(if (existing == null) "Add investment or savings" else "Edit ${existing.name}").setView(box)
            .setPositiveButton("Save") { _, _ ->
                val n = name.text.toString().trim()
                val v = Text.cents(value.text.toString())
                if (n.isEmpty() || v == null) { Ui.message(this, "Investment", "Please enter a name and a value."); return@setPositiveButton }
                val changed = existing == null || existing.value != v
                val a = Asset(existing?.id ?: "a${System.currentTimeMillis()}", n, kind, v,
                    if (changed) LocalDate.now() else existing!!.asOf, note.text.toString().trim())
                write { store.saveAsset(a); AppLog.i("asset saved (${a.kind})") }
            }
            .setNegativeButton("Cancel", null).show()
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
        for (src in staleSources(s)) {
            val days = src.asOf?.let { ChronoUnit.DAYS.between(it, fc.today) }
            add(if (days == null) "⤓ ${src.name}: no data" else "⤓ ${src.name} $days days old") { pickFiles(REQ_IMPORT) }
        }
        val sugg = s.recs.count { it.status == RecStatus.SUGGESTED && it.active }
        if (sugg > 0) add("↻ $sugg to confirm") { recDue = 0; tab = 1; render() }
        val notFound = fc.dues.count { it.state == DueState.NOT_FOUND }
        if (notFound > 0) add("? $notFound not found") { recDue = 2; tab = 1; render() }
        val others = s.txs.count { s.cat.of(it) == Categories.OTHER }
        if (others > 0) add("🏷 $others in Other") { open(Page.Review) }
        for (a in Wealth.summary(s.accounts, s.data.assets, fc.today).stale) add("📈 Update ${a.name}") {
            Ui.askAmount(this, "${a.name} today", a.value, "Current value, e.g. from the broker's app.") { v ->
                write { store.saveAsset(a.copy(value = v, asOf = LocalDate.now())) }
            }
        }
        asideCandidates(s).firstOrNull { s.settings[Reserves.SKIP + it.id] == null && !it.date.isBefore(fc.today.minusDays(30)) }?.let { t -> add("💰 ${money(t.amount)} came in: plan it") { planMoney(s, t) } }
        if (s.carryPending.isNotEmpty()) add("◔ Budgets of ${monthName(s.carryPending[0].cycle.start)}: decide") { open(Page.CarryReview) }
        val refundsDue = fc.plans.count { it.plan.isRefund && it.open && it.plan.date.isBefore(fc.today) }
        if (refundsDue > 0) add("↺ $refundsDue refund${if (refundsDue == 1) "" else "s"} overdue") { showPlans(1) }
        val noBalance = fc.accounts.filter { it.balance == null }
        if (noBalance.isNotEmpty()) add("€ Balance missing") { accountsDialog() }
        if (s.mode == CycleMode.SALARY && fc.cycle.mode != CycleMode.SALARY) add("💶 Main income?") { cycleDialog() }
        val lastBackup = s.settings[Keys2.LAST_AUTO_BACKUP]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val prof = Profiles.active(this)
        if (!prof.demo && (lastBackup == null || lastBackup.isBefore(fc.today.minusDays(7)))) add("🔒 Back up") { backupDialog() }
        if (chips.childCount == 0) chips.addView(chip("All up to date ✓") {}.apply { setTextColor(GREEN) })
        if (prof.demo) { chips.addView(View(this), lp(dp(8), 1)); chips.addView(chip("🧪 Demo data of ${prof.demoDate}") { profilesDialog() }.apply { setTextColor(SUB) }) }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
    }

    private fun dueText(d: Due, today: LocalDate): String = when (d.state) {
        DueState.PAID -> "booked ${day(d.date)}"
        DueState.OPEN -> if (d.date.isBefore(today)) "overdue since ${day(d.date)} · not in the data yet" else "due ${day(d.date)}"
        DueState.NOT_FOUND -> "${day(d.date)} · not found in the data — still counted"
        DueState.SKIPPED -> "${day(d.date)} · skipped (confirmed)"
        DueState.ASSUMED -> "${day(d.date)} · assumed in your balance"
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
            h.addView(chip("Skipped") {
                AlertDialog.Builder(this).setTitle("${d.item.name}: skipped on ${date(d.date)}?")
                    .setMessage("This payment will not come for this date; it is no longer counted. Later dates are still expected. " +
                        "If it was booked under another name, open the item and use “＋ Add a missing booking” instead.")
                    .setPositiveButton("Skipped") { _, _ -> setSkipped(s, d, true) }
                    .setNegativeButton("Cancel", null).show()
            }, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
        }
        if (d.state == DueState.SKIPPED) h.addView(chip("Undo") { setSkipped(s, d, false) }, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
        return h
    }

    // ---------------------------------------------------------------- adding: recurring by hand, manual bookings

    private fun pickPeriod(onPick: (Period) -> Unit) {
        val ps = Period.values()
        AlertDialog.Builder(this).setTitle("How often?").setItems(ps.map { it.label }.toTypedArray()) { _, i -> onPick(ps[i]) }.show()
    }

    /** "Make recurring…" for a booking */
    private fun makeRecurring(s: State, t: Tx) {
        pickPeriod { p ->
            Ui.askAmount(this, "${Keys.display(t)} · ${p.label}", abs(t.amount), "Expected amount (next date ≈ ${date(p.step(t.date, 1))}).") { a ->
                val r = Recurring.fromBooking(t, p, abs(a), s.cat.of(t))
                write { store.addRec(r); AppLog.i("recurring made by hand (${p.name})") }
            }
        }
    }

    private fun addRecurringDialog(s: State) {
        AlertDialog.Builder(this).setTitle("New recurring payment")
            .setItems(arrayOf("From a booking…", "Without a booking yet (e.g. rent of a new flat)…")) { _, i ->
                if (i == 0) open(Page.PickBooking) else recurringForm(s)
            }.setNegativeButton("Cancel", null).show()
    }

    /** bookings that are not part of a recurring payment; tapping one makes it recurring */
    private fun pickBookingPage(s: State) {
        val col = page("Make a booking recurring")
        col.addView(text("Bookings of the last 13 months that are not part of a recurring payment, newest first.", 13f, SUB)
            .apply { setPadding(dp(16), dp(4), dp(16), dp(4)) })
        val active = s.recs.filter { it.status != RecStatus.REJECTED }
        val cand = s.txs.filter { t -> t.date.isAfter(s.fc.today.minusDays(400)) && s.cat.of(t) != Categories.TRANSFER && active.none { Recurring.matches(t, it) } }
        searchableTxList(col, s, "Search name, purpose, amount", "Nothing to choose from.", { q ->
            if (q.isEmpty()) cand else cand.filter { Search.matches(it, q, Categories.name(s.cat.of(it))) }
        }, { t -> "${date(t.date)} · ${Categories.name(s.cat.of(t))}" }) { t -> pages.removeAt(pages.size - 1); makeRecurring(s, t) }
    }

    private fun recurringForm(s: State) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val name = EditText(this).apply { hint = "Name, e.g. Rent new flat"; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val hint = EditText(this).apply { this.hint = "Name in the booking (to find it later), e.g. Wohnbau"; setSingleLine() }
        val amount = EditText(this).apply { this.hint = "Amount, e.g. 950"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        var income = false
        var period = Period.MONTHLY
        var first = LocalDate.now().plusMonths(1).withDayOfMonth(1)
        var category = Categories.OTHER
        val accounts = s.fc.accounts
        var account = accounts.firstOrNull { it.id.startsWith("iban:") }?.id ?: accounts.firstOrNull()?.id ?: Manual.CASH
        val kind = chip("") {}; val per = chip("") {}; val dateC = chip("") {}; val catC = chip("") {}; val accC = chip("") {}
        fun show() {
            kind.text = if (income) "Income ⇄" else "Payment ⇄"; per.text = "${period.label} ▾"; dateC.text = "First ${date(first)}"
            catC.text = Categories.name(category); accC.text = (accounts.firstOrNull { it.id == account }?.name ?: account) + " ▾"
        }
        show()
        clickable(kind) { income = !income; show() }
        clickable(per) { pickPeriod { period = it; show() } }
        clickable(dateC) { android.app.DatePickerDialog(this, { _, y, m, d -> first = LocalDate.of(y, m + 1, d); show() }, first.year, first.monthValue - 1, first.dayOfMonth).show() }
        clickable(catC) { pickCategory("Category", false) { c -> if (c != null) { category = c; show() } } }
        clickable(accC) {
            AlertDialog.Builder(this).setTitle("Account").setItems(accounts.map { it.name }.toTypedArray()) { _, i -> account = accounts[i].id; show() }.show()
        }
        box.addView(name); box.addView(hint); box.addView(amount)
        for (row in listOf(listOf(kind, per), listOf(dateC, catC), listOf(accC))) {
            val h = hbox().apply { setPadding(0, dp(6), 0, 0) }
            row.forEachIndexed { i, v -> if (i > 0) h.addView(View(this), lp(dp(8), 1)); h.addView(v) }
            box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(h) })
        }
        AlertDialog.Builder(this).setTitle("Recurring payment without a booking").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val n = name.text.toString().trim(); val a = Text.cents(amount.text.toString())?.let { abs(it) }
                if (n.isEmpty() || a == null || a == 0L) { Ui.message(this, "Recurring payment", "Please enter a name and an amount."); return@setPositiveButton }
                val r = Recurring.withoutBooking(n, hint.text.toString(), if (income) a else -a, period, first, category, account)
                write { store.addRec(r); AppLog.i("recurring without booking added") }
            }.setNegativeButton("Cancel", null).show()
    }

    /** a booking entered by hand (cash, or not in the export yet) */
    private fun manualBookingForm(s: State, existing: Tx? = null) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val who = EditText(this).apply { hint = "Who / where, e.g. Bäckerei"; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val amount = EditText(this).apply { hint = "Amount, e.g. 12,50"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        val purpose = EditText(this).apply { hint = "Note (optional)"; setSingleLine() }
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
            kind.text = if (income) "Money in ⇄" else "Payment ⇄"; dateC.text = date(day)
            catC.text = category?.let { Categories.name(it) } ?: "Category: automatic ▾"; accC.text = (accounts.firstOrNull { it.id == account }?.name ?: "Cash") + " ▾"
        }
        show()
        clickable(kind) { income = !income; show() }
        clickable(dateC) { android.app.DatePickerDialog(this, { _, y, m, d -> day = LocalDate.of(y, m + 1, d); show() }, day.year, day.monthValue - 1, day.dayOfMonth).show() }
        clickable(catC) { pickCategory("Category", true) { c -> category = c; show() } }
        clickable(accC) { AlertDialog.Builder(this).setTitle("Account").setItems(accounts.map { it.name }.toTypedArray()) { _, i -> account = accounts[i].id; show() }.show() }
        box.addView(who); box.addView(amount); box.addView(purpose)
        for (row in listOf(listOf(kind, dateC), listOf(catC), listOf(accC))) {
            val h = hbox().apply { setPadding(0, dp(6), 0, 0) }
            row.forEachIndexed { i, v -> if (i > 0) h.addView(View(this), lp(dp(8), 1)); h.addView(v) }
            box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(h) })
        }
        box.addView(text("On a bank account: for a booking that is not in the export yet; when an import contains it, Spielraum offers to " +
            "replace yours. Cash: note that the cash withdrawal itself already counts as spending (category Cash). " +
            "A date in the future makes it an expected entry (in the forecast on its date, not in today's balance).", 12f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        AlertDialog.Builder(this).setTitle(if (existing == null) "New booking" else "Edit booking").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val w = who.text.toString().trim(); val a = Text.cents(amount.text.toString())?.let { abs(it) }
                if (w.isEmpty() || a == null || a == 0L) { Ui.message(this, "Booking", "Please enter who / where and an amount."); return@setPositiveButton }
                val t = Manual.booking(account, day, if (income) a else -a, w, purpose.text.toString().trim(), category)
                    .let { if (existing != null) it.copy(id = existing.id) else it }
                if (day.isAfter(LocalDate.now())) {
                    val p = Manual.toPlan(t, LocalDate.now(), category ?: s.cat.of(t))
                    Toast.makeText(this, "In the future: added as an expected entry (📅 Planned)", Toast.LENGTH_LONG).show()
                    if (existing != null) pages.removeAt(pages.size - 1)
                    write { store.savePlan(p); if (existing != null) store.deleteTx(existing.id); AppLog.i("future booking saved as a plan") }
                    return@setPositiveButton
                }
                write {
                    if (account == Manual.CASH && s.data.accounts.none { it.id == Manual.CASH }) store.saveAccount(Manual.cashAccount())
                    store.addManualTx(t); AppLog.i(if (existing == null) "manual booking added" else "manual booking edited")
                }
            }.setNegativeButton("Cancel", null).show()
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
                sub = listOf(s.fc.countedPart[t.id]?.let { "counts ${money(it, true)} (money back)" } ?: "", s.accountName[t.account] ?: "", t.purpose.take(60))
                    .filter { it.isNotBlank() }.joinToString(" · "))
            clickable(r) { open(Page.Booking(t.id)) }
            c.addView(r)
        }
        if (list.size > 40) c.addView(text("… and ${list.size - 40} more", 12.5f, SUB))
        col.addView(c)
    }

    private fun bookingPage(s: State, t: Tx) {
        val name = Keys.display(t)
        val col = page(name)
        val cat = s.cat.of(t)
        header(col, name, t.amount, "${date(t.date)} · ${s.accountName[t.account] ?: t.account}")

        val how = when {
            t.categoryOverride != null -> "set by you for this booking"
            s.cat.pattern(t) != null -> "text rule “${s.cat.pattern(t)!!.pattern}”"
            s.data.rules.containsKey(Keys.group(t)) -> "your rule for “$name”"
            else -> "automatic"
        }
        val c = card()
        actionRow(c, Categories.name(cat), "category · $how · tap to change", TEXT) { changeCategory(t) }
        val tr = s.treat.of(t)
        actionRow(c, (if (tr == Treat.COUNT) "" else tr.short + " ") + tr.label, "${s.treat.source(t)} · tap to change",
            if (tr == Treat.COUNT) TEXT else ACCENT) { treatDialog(s, t) }
        val rec = s.recs.firstOrNull { it.status != RecStatus.REJECTED && Recurring.matches(t, it) }
        val link = Recurring.links[t.id]
        if (rec != null) {
            actionRow(c, "Recurring: ${rec.name}", "${rec.period.label} · ${if (rec.status == RecStatus.CONFIRMED) "confirmed" else "to review"}" +
                (if (link == rec.id) " · added by you" else "")) { open(Page.Rec(rec.id)) }
            actionRow(c, "Not part of ${rec.name}", "take this booking out of the recurring payment", SUB) {
                write { store.setSetting("rlink:${t.id}", Recurring.UNLINKED) }
            }
        } else {
            actionRow(c, "Make recurring…", "a new recurring payment from this booking") { makeRecurring(s, t) }
            actionRow(c, "＋ Add to a recurring payment…", if (link == Recurring.UNLINKED) "taken out by you" else "e.g. a booking that was not recognised") { linkToRecurring(s, t) }
            if (link == Recurring.UNLINKED) actionRow(c, "Undo “not part of”", null, SUB) { write { store.setSetting("rlink:${t.id}", null) } }
        }
        val ps = s.planOf[t.id]
        when {
            ps != null && ps.plan.origin == t.id -> actionRow(c, "↺ ${money(ps.plan.amount)} of ${money(abs(t.amount))} expected back", planStatus(ps, s.fc.today)) { open(Page.Plan(ps.plan.id)) }
            ps != null -> actionRow(c, (if (ps.plan.isRefund) "↺ Money back for: " else "📅 Planned: ") + ps.plan.name, planStatus(ps, s.fc.today)) { open(Page.Plan(ps.plan.id)) }
            t.amount < 0 -> actionRow(c, "Expect money back…", "all or part: deposit, returned goods, friends paying their share") { expectBackForm(s, t, null) }
            else -> {
                val open = s.fc.plans.filter { it.open && it.plan.amount > 0 }
                if (open.isNotEmpty()) actionRow(c, "This is money back / expected…", "match it to ${if (open.size == 1) open[0].plan.name else "one of ${open.size} open entries"}") {
                    AlertDialog.Builder(this).setTitle("Money for …")
                        .setItems(open.map { "${it.plan.name} · ${money(it.remaining)} open" }.toTypedArray()) { _, i ->
                            val p = open[i].plan
                            val keep = if (p.matched.isEmpty()) open[i].txs.map { it.id } else p.matched
                            write { store.savePlan(p.copy(matched = (keep + t.id).distinct(), skip = p.skip - t.id)); AppLog.i("booking matched to a plan") }
                        }.setNegativeButton("Cancel", null).show()
                }
            }
        }
        s.fc.countedPart[t.id]?.let { part -> c.addView(text("Counts in the Spielraum: ${money(part, true)}", 12.5f, SUB).apply { setPadding(0, dp(4), 0, 0) }) }
        if (t.amount > 0 && s.cat.of(t) != Categories.TRANSFER) {
            val rs = s.reserves.firstOrNull { it.tx == t.id }
            if (rs != null) actionRow(c, "💰 ${money(rs.amount)} put aside: ${rs.name}", "${money(rs.left)} still set aside · tap to change") { planMoney(s, t) }
            else actionRow(c, "💰 Plan this money…", "put it aside so it does not raise this cycle's Spielraum") { planMoney(s, t) }
        }
        col.addView(c)

        if (Manual.isManual(t)) actionRow(c, "Edit this booking…", "added by hand") { manualBookingForm(s, t) }
        if (Manual.isManual(t)) actionRow(c, "Delete this booking", "added by hand", RED) {
            AlertDialog.Builder(this).setTitle("Delete this booking?")
                .setPositiveButton("Delete") { _, _ -> pages.removeAt(pages.size - 1); write { store.deleteTx(t.id) } }
                .setNegativeButton("Cancel", null).show()
        }
        val same = s.txs.filter { Keys.group(it) == Keys.group(t) && (it.amount < 0) == (t.amount < 0) }
        chartCard(col, "Amounts over time", same.reversed().map { it.date to abs(it.amount) }, if (t.amount < 0) RED else GREEN)

        col.addView(section("Details"))
        val d = card()
        fun field(label: String, v: String) { if (v.isNotBlank()) { d.addView(text(label, 12.5f, SUB)); d.addView(text(v, 15f, TEXT).apply { setTextIsSelectable(true); setPadding(0, 0, 0, dp(8)) }) } }
        field("Counterparty", t.counterparty)
        field("IBAN", t.iban)
        field("Type", t.bookingText)
        field("Purpose", t.purpose)
        field("Bank's category", t.bankCategory)
        field("Creditor ID", t.creditorId)
        field("Mandate", t.mandateRef)
        field("Currency", if (t.currency != "EUR") t.currency else "")
        if (d.childCount > 0) col.addView(d)

        txList(col, s, "Other bookings from $name", same, except = t.id)
    }

    private fun changeCategory(t: Tx) {
        pickCategory("Category", true) { c ->
            if (c == null) write { store.setTxCategory(t.id, null); store.setRule(Keys.group(t), null) }
            else applyCategory(t, c)
        }
    }

    /** set category [c] for this booking, all from its counterparty, or all similar ones (text rule) */
    private fun applyCategory(t: Tx, c: String) {
        AlertDialog.Builder(this).setTitle(Categories.name(c))
            .setItems(arrayOf("Only this booking", "All bookings from “${Keys.display(t)}” (also future ones)",
                "All similar bookings (text rule)…")) { _, i ->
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
            RecStatus.CONFIRMED -> "confirmed"
            RecStatus.SUGGESTED -> "suggested — please review"
            RecStatus.REJECTED -> "not recurring"
        }
        header(col, (if (isMain) "★ main income · " else "") + r.period.label, r.effAmount,
            "≈ ${money(r.monthly, true)} per month · $status")

        val b = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        if (r.status != RecStatus.CONFIRMED) b.addView(button("✓ Confirm") { write { store.setRec(r.id, RecStatus.CONFIRMED, r.userAmount) } }, lp(0, weight = 1f).apply { setMargins(0, 0, dp(6), 0) })
        if (r.status != RecStatus.REJECTED) b.addView(button("✕ Not recurring", filled = false) {
            write { store.setRec(r.id, RecStatus.REJECTED, r.userAmount) }
        }, lp(0, weight = 1f).apply { setMargins(dp(6), 0, 0, 0) })
        col.addView(b)

        val myDues = s.fc.dues.filter { it.item.id == r.id && it.state != DueState.PAID }
        if (myDues.isNotEmpty()) {
            col.addView(section("This cycle"))
            val dc = card()
            myDues.forEachIndexed { i, d -> if (i > 0) dc.addView(divider()); dc.addView(dueRow(s, d)) }
            col.addView(dc)
        }
        chartCard(col, "Amounts over time", txs.reversed().map { it.date to abs(it.amount) }, if (r.sign < 0) RED else GREEN)

        col.addView(section("Details"))
        val info = card()
        actionRow(info, Categories.name(r.category), "category of this payment and all its bookings · tap to change", TEXT) {
            pickCategory("Category of ${r.name}", false) { c ->
                if (c != null) write {
                    store.setSetting("reccat:${r.id}", c)
                    // its bookings follow the payment, also those changed one by one before
                    for (t in s.data.txs) if (t.categoryOverride != null && Recurring.matches(t, r)) store.setTxCategory(t.id, null)
                    AppLog.i("recurring category set")
                }
            }
        }
        info.addView(row("Account", s.accountName[r.account] ?: r.account))
        info.addView(row("Last booking", date(r.lastDate)))
        info.addView(row("Next expected", if (r.endsBefore(r.nextDate)) "ended" else if (r.active) "≈ ${date(r.nextDate)}" else "overdue — ended?",
            if (!r.active && r.status == RecStatus.CONFIRMED) RED else TEXT))
        info.addView(row("Ends", r.endDate?.let { date(it) } ?: "open-ended"))
        Recurring.profiles[r.id]?.let { p ->
            val parts = listOfNotNull(p.amount?.let { "amount ${money(it)}" }, p.day?.let { if (r.period == Period.MONTHLY) "one a month around day $it" else "one per period around day $it" },
                p.word?.let { "text “$it”" })
            if (parts.isNotEmpty()) info.addView(row("Recognised by", "", SUB, sub = parts.joinToString(" · ") + " — learned from its bookings"))
        }
        if (r.userAmount != null) info.addView(row("Last booked amount", money(r.amount, true), SUB))
        col.addView(info)

        col.addView(section("Change"))
        val a = card()
        actionRow(a, "＋ Add a missing booking", "a booking that was not recognised as part of it") { open(Page.RecAdd(r.id)) }
        actionRow(a, "Set expected amount…", "used for the next payments") {
            Ui.askAmount(this, "Expected amount", abs(r.effAmount), "Used for the next payments of ${r.name}.") { c -> write { store.setRec(r.id, r.status, r.sign * abs(c)) } }
        }
        if (r.userAmount != null) actionRow(a, "Use the amount of the bookings") { write { store.setRec(r.id, r.status, null) } }
        actionRow(a, if (r.endDate == null) "End by …" else "Change end date …", "no payments expected after this day (contract cancelled, loan paid off)") {
            val d = r.endDate ?: r.nextDate
            android.app.DatePickerDialog(this, { _, y, m, dd -> write { store.setRecEnd(r.id, LocalDate.of(y, m + 1, dd)) } }, d.year, d.monthValue - 1, d.dayOfMonth).show()
        }
        if (r.endDate != null) actionRow(a, "Remove end date") { write { store.setRecEnd(r.id, null) } }
        if (r.sign > 0 && !isMain) actionRow(a, "Use as main income", "the cycle starts with it") {
            write {
                if (r.status != RecStatus.CONFIRMED) store.setRec(r.id, RecStatus.CONFIRMED, r.userAmount)
                store.setSetting(Keys2.MAIN_INCOME, r.id); store.setSetting(Keys2.CYCLE_MODE, CycleMode.SALARY.name)
            }
        }
        if (isMain && s.settings[Keys2.MAIN_INCOME] == r.id) actionRow(a, "Choose the main income automatically") { write { store.setSetting(Keys2.MAIN_INCOME, null) } }
        if (Recurring.canSplit(r, s.data.txs)) actionRow(a, "Split into two", "e.g. two contracts with the same company: the bookings are divided by amount") {
            AlertDialog.Builder(this).setTitle("Split ${r.name}?")
                .setMessage("The bookings are divided into two series by amount. Both keep the status of this item.")
                .setPositiveButton("Split") { _, _ -> pages.removeAt(pages.size - 1); write { store.setSetting("split:${r.group}", "1") } }
                .setNegativeButton("Cancel", null).show()
        }
        if (r.cluster != null && s.settings.containsKey("split:${r.group}")) actionRow(a, "Merge with the other part again") {
            pages.removeAt(pages.size - 1); write { store.setSetting("split:${r.group}", null) }
        }
        col.addView(a)

        recBookings(col, s, r, txs)
    }

    /** the bookings of a recurring payment, with selection (take out, move, new item) and the ones left out */
    private fun recBookings(col: LinearLayout, s: State, r: RecItem, txs: List<Tx>) {
        val sel = recSel
        val head = hbox().apply { setPadding(dp(16), dp(14), dp(12), dp(4)) }
        head.addView(text("Bookings (${txs.size})", 13f, SUB, true), lp(0, weight = 1f))
        if (txs.isNotEmpty()) head.addView(chip(if (sel == null) "Select" else "Done") { recSel = if (sel == null) HashSet() else null; render() })
        col.addView(head)
        if (sel != null) {
            val bar = card()
            val count = text("Tap bookings to select them.", 13f, SUB)
            bar.addView(count)
            val b = hbox().apply { setPadding(0, dp(6), 0, 0) }
            fun picked(): List<Tx> = txs.filter { it.id in sel }
            fun need(then: (List<Tx>) -> Unit) { val l = picked(); if (l.isEmpty()) Toast.makeText(this, "Select bookings first", Toast.LENGTH_SHORT).show() else then(l) }
            b.addView(button("Remove", filled = false) { need { l ->
                recSel = null
                write { for (t in l) store.setSetting("rlink:${t.id}", Recurring.UNLINKED); AppLog.i("${l.size} bookings taken out of a recurring payment") }
            } }, lp(0, weight = 1f))
            b.addView(button("Move to…", filled = false) { need { l -> moveBookings(s, r, l) } }, lp(0, weight = 1f).apply { setMargins(dp(6), 0, 0, 0) })
            bar.addView(b)
            bar.addView(button("New recurring payment from them…", filled = false) { need { l -> newRecFrom(s, l) } }, lp().apply { setMargins(0, dp(6), 0, 0) })
            bar.addView(text("Removing only takes them out of ${r.name} (they stay as normal bookings); the recognition learns from it.", 12f, SUB).apply { setPadding(0, dp(6), 0, 0) })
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
                    count.text = if (sel.isEmpty()) "Tap bookings to select them." else "${sel.size} selected · ${money(picked().sumOf { it.amount }, true)}"
                }
                c.addView(h)
            }
            col.addView(c)
        } else if (txs.isNotEmpty()) {
            val c = card()
            for (t in txs.take(60)) {
                val rr = row(date(t.date), money(t.amount, true), amountColor(t.amount),
                    sub = listOfNotNull(if (Recurring.links[t.id] == r.id) "added by you" else null, t.purpose.take(60).ifBlank { null }).joinToString(" · "))
                clickable(rr) { open(Page.Booking(t.id)) }
                c.addView(rr)
            }
            if (txs.size > 60) c.addView(text("… and ${txs.size - 60} more", 12.5f, SUB))
            col.addView(c)
        }
        // bookings of the counterparty that do not count for it, and why
        val byId = s.data.txs.associateBy { it.id }
        val leftOut = (Recurring.profiles[r.id]?.left.orEmpty().mapNotNull { (id, why) -> byId[id]?.let { it to why } } +
            s.data.txs.filter { Recurring.links[it.id] == Recurring.UNLINKED && Recurring.keyMatches(it, r.key) && (it.amount < 0) == (r.sign < 0) }
                .map { it to "taken out by you" })
            .filter { (t, _) -> s.recs.none { o -> o.id != r.id && Recurring.matches(t, o) } }
            .distinctBy { it.first.id }.sortedByDescending { it.first.date }
        if (leftOut.isNotEmpty()) {
            col.addView(section("Left out (${leftOut.size}) — other bookings from ${r.name}"))
            val c = card()
            leftOut.take(40).forEachIndexed { i, (t, why) ->
                if (i > 0) c.addView(divider())
                val h = hbox()
                val rr = row(date(t.date), money(t.amount, true), SUB, sub = why + (t.purpose.takeIf { it.isNotBlank() }?.let { " · ${it.take(40)}" } ?: ""))
                clickable(rr) { open(Page.Booking(t.id)) }
                h.addView(rr, lp(0, weight = 1f))
                h.addView(chip("＋ Add") { write { store.setSetting("rlink:${t.id}", r.id); AppLog.i("booking added back to a recurring payment") } },
                    lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, 0, 0) })
                c.addView(h)
            }
            col.addView(c)
            col.addView(text("Left out: a different amount than usual, a second booking in the same period, another day than usual, or a text " +
                "without the word its bookings share. They count as normal spending.", 12f, SUB).apply { setPadding(dp(16), dp(2), dp(16), 0) })
        }
    }

    /** move selected bookings of [from] to another recurring payment */
    private fun moveBookings(s: State, from: RecItem, l: List<Tx>) {
        val cands = s.recs.filter { it.id != from.id && it.status != RecStatus.REJECTED && it.sign == from.sign }.sortedBy { it.name.lowercase() }
        if (cands.isEmpty()) { Ui.message(this, "Move", "There is no other recurring payment in this direction. Use “New recurring payment from them…”."); return }
        AlertDialog.Builder(this).setTitle("Move ${l.size} booking${if (l.size == 1) "" else "s"} to …")
            .setItems(cands.map { "${it.name} · ${money(it.effAmount, true)} ${it.period.label}" }.toTypedArray()) { _, i ->
                recSel = null
                write { for (t in l) store.setSetting("rlink:${t.id}", cands[i].id); AppLog.i("${l.size} bookings moved to another recurring payment") }
            }.setNegativeButton("Cancel", null).show()
    }

    /** a new recurring payment made of the selected bookings (period from their dates, or asked) */
    private fun newRecFrom(s: State, l: List<Tx>) {
        val sorted = l.sortedBy { it.date }
        val last = sorted.last()
        fun create(p: Period) {
            Ui.askAmount(this, "${Keys.display(last)} · ${p.label}", abs(last.amount), "Expected amount (next date ≈ ${date(p.step(last.date, 1))}).") { a ->
                val nr = Recurring.fromBooking(last, p, abs(a), s.cat.of(last))
                recSel = null
                write { store.addRec(nr); for (t in l) store.setSetting("rlink:${t.id}", nr.id); AppLog.i("recurring made from ${l.size} bookings") }
            }
        }
        val guess = if (sorted.size >= 2) Recurring.series(sorted, s.cat::of) else null
        if (guess != null) AlertDialog.Builder(this).setTitle("New recurring payment")
            .setMessage("${l.size} bookings, ${guess.label}. Use this period?")
            .setPositiveButton(guess.label) { _, _ -> create(guess) }
            .setNeutralButton("Other period…") { _, _ -> pickPeriod { create(it) } }
            .setNegativeButton("Cancel", null).show()
        else pickPeriod { create(it) }
    }

    private fun liquidityPage(s: State) {
        val col = page("Liquidity forecast")
        val fc = s.fc
        val proj = Projection.compute(fc, s.recs, s.data.txs, s.data.budgets)
        val c = card()
        c.addView(row("Balance today", money(fc.balance), if (fc.balance < 0) RED else TEXT, sub = "data as of ${date(fc.asOf)}"))
        c.addView(row("Lowest point", money(proj.low.balance), if (proj.low.balance < 0) RED else TEXT, sub = "on ${date(proj.low.date)}"))
        c.addView(row("In 6 months", money(proj.points.last().balance), amountColor(proj.points.last().balance - fc.balance), sub = date(proj.points.last().date)))
        col.addView(c)
        chartCard(col, "Balance, next 6 months", proj.points.map { it.date to it.balance }, markers = planMarkers(s, proj.points.last().date), color =
            if (proj.low.balance < 0) RED else ACCENT, zero = true, dots = false)

        col.addView(section("Assumptions per month"))
        val a = card()
        a.addView(row("Recurring income", money(fc.fixedMonthlyIn, true), GREEN, sub = "confirmed, constant"))
        a.addView(row("Fixed costs", money(fc.fixedMonthlyOut, true), RED, sub = "confirmed, until their end date"))
        a.addView(row("Budgets", money(-proj.monthlyBudgets, true), RED, sub = if (proj.monthlyBudgets == 0L) "none set — variable spending is missing" else "beyond their recurring payments, spent evenly over the days"))
        a.addView(divider())
        val net = fc.fixedMonthlyIn + fc.fixedMonthlyOut - proj.monthlyBudgets
        a.addView(row("Per month", money(net, true), amountColor(net), bold = true))
        actionRow(a, "Budgets", if (proj.monthlyBudgets == 0L) "tip: “Use average spending as budgets”" else "change them") { pages.clear(); tab = 2; render() }
        col.addView(a)

        col.addView(section("End of month"))
        val m = card()
        for (p in proj.monthEnds) {
            m.addView(row(p.date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + p.date.year, money(p.balance), if (p.balance < 0) RED else TEXT,
                sub = date(p.date)))
        }
        col.addView(m)
        col.addView(text("Only confirmed recurring items and your budgets are projected; other income and spending are not. " +
            "Overdue items count today.", 12.5f, SUB).apply { setPadding(dp(16), dp(8), dp(16), 0) })
    }

    private fun takeOverBudgets(s: State) {
        val sugg = Budgets.suggest(s.fc.today, s.data.txs, s.recs, s.fc.accounts.map { it.id }.toSet(), s.cat::of, treat = s.treat::of) { s.fc.countedPart[it.id] ?: it.amount }
        if (sugg.isEmpty()) { Ui.message(this, "Budgets", "Not enough data: the last three complete months are needed."); return }
        val lines = sugg.entries.sortedByDescending { it.value }.joinToString("\n") { (c, v) ->
            "${Categories.name(c)}   ${money(v)}" + (s.data.budgets[c]?.let { " (now ${money(it)})" } ?: "")
        }
        AlertDialog.Builder(this).setTitle("Average spending per month")
            .setMessage("Last 3 complete months, recurring payments included (without transfers). " +
                "Categories with only recurring payments (rent, insurance …) get no budget here; set one by hand if you want.\n\n$lines")
            .setPositiveButton("Add missing") { _, _ -> write { for ((c, v) in sugg) if (c !in s.data.budgets) store.setBudget(c, v) } }
            .setNeutralButton("Replace all") { _, _ -> write { for ((c, v) in sugg) store.setBudget(c, v) } }
            .setNegativeButton("Cancel", null).show()
    }

    // ---------------------------------------------------------------- accounts

    private fun accountsDialog() {
        val s = st ?: return
        val accs = s.data.accounts
        if (accs.isEmpty()) { Ui.message(this, "Accounts", "No accounts yet. Import a bank export first."); return }
        val sourceOf = s.fc.sources.flatMap { src -> src.accounts.map { it.id to src } }.toMap()
        val items = accs.map { a ->
            val src = sourceOf[a.id]
            "${a.name}\n${a.balance?.let { money(it) } ?: "no balance"}" +
                (if (a.manualBalance) " · set by you ${date(a.balanceDate)}" else "") +
                " · ${src?.name ?: "?"} data as of ${date(src?.asOf)}" +
                (if (!a.include) " · not counted" else "") + (if (a.currency != "EUR") " · ${a.currency}" else "")
        }
        AlertDialog.Builder(this).setTitle("Accounts & balances")
            .setItems(items.toTypedArray()) { _, i -> accountOptions(accs[i]) }
            .setNegativeButton("Close", null).show()
    }

    private fun accountOptions(a: Account) {
        val opts = arrayOf("Set today's balance", if (a.include) "Don't count in Spielraum" else "Count in Spielraum", "Rename", "Delete account and its bookings")
        AlertDialog.Builder(this).setTitle(a.name).setItems(opts) { _, i ->
            when (i) {
                0 -> Ui.askAmount(this, "Balance today", a.balance, "Current balance of ${a.name} (negative with a minus). " +
                    "Payments expected before today are then assumed to be in it.") { c ->
                    write { store.saveAccount(a.copy(balance = c, balanceDate = LocalDate.now(), manualBalance = true)) }
                }
                1 -> write { store.saveAccount(a.copy(include = !a.include)) }
                2 -> {
                    val input = EditText(this).apply { setText(a.name); setSingleLine() }
                    val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
                    AlertDialog.Builder(this).setTitle("Rename").setView(box)
                        .setPositiveButton("OK") { _, _ -> write { store.saveAccount(a.copy(name = input.text.toString().trim().ifEmpty { a.name })) } }
                        .setNegativeButton("Cancel", null).show()
                }
                3 -> AlertDialog.Builder(this).setTitle("Delete ${a.name}?").setMessage("Its bookings are removed from Spielraum. You can import them again later.")
                    .setPositiveButton("Delete") { _, _ -> write { store.deleteAccount(a.id) } }
                    .setNegativeButton("Cancel", null).show()
            }
        }.show()
    }

    // ---------------------------------------------------------------- backup

    private fun backupDialog() {
        val s = st ?: return
        val pw = s.settings[Keys2.BACKUP_PW]
        if (pw == null) { askNewPassword { backup(auto = false) }; return }
        AlertDialog.Builder(this).setTitle("Backup")
            .setMessage("Saves all data as an AES-encrypted ZIP to Download/Spielraum. It opens in Spielraum (⋮ → Restore backup) " +
                "or in 7-Zip with your backup password.\n\nAn automatic backup is made after each import (once a day).")
            .setPositiveButton("Back up now") { _, _ -> backup(auto = false) }
            .setNeutralButton("Change password") { _, _ -> askNewPassword(null) }
            .setNegativeButton("Close", null).show()
    }

    private fun askNewPassword(then: (() -> Unit)?) {
        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(text("Backups are encrypted with this password (AES-256). Keep it safe: without it a backup cannot be opened. " +
            "It is stored in the app so automatic backups can use it.", 14f, SUB))
        fun pwField(hint: String) = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; this.hint = hint
        }
        val p1 = pwField("Password"); val p2 = pwField("Repeat password")
        box.addView(p1); box.addView(p2)
        AlertDialog.Builder(this).setTitle("Backup password").setView(box)
            .setPositiveButton("OK") { _, _ ->
                val a = p1.text.toString(); val b = p2.text.toString()
                when {
                    a.length < 6 -> Ui.message(this, "Backup password", "Please use at least 6 characters.")
                    a != b -> Ui.message(this, "Backup password", "The two passwords differ.")
                    else -> Ui.bg.execute {
                        store.setSetting(Keys2.BACKUP_PW, a)
                        AppLog.i("backup password set")
                        reload { then?.invoke() }
                    }
                }
            }.setNegativeButton("Cancel", null).show()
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
                        "README.txt" to "Spielraum $version backup of $stamp. Restore: Spielraum ⋮ → Restore backup.\n".toByteArray()), pw)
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
                    if (auto) Toast.makeText(this, "Backup saved: Download/Spielraum/$name", Toast.LENGTH_LONG).show()
                    else AlertDialog.Builder(this).setTitle("Backup saved").setMessage("Download/Spielraum/$name")
                        .setPositiveButton("OK", null)
                        .setNeutralButton("Share") { _, _ ->
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "application/zip"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(send, "Share backup"))
                        }.show()
                }
            } catch (e: Throwable) {
                AppLog.e("backup failed", e)
                runOnUiThread { Ui.error(this, "Backup failed", e) }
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
                        val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; hint = "Backup password" }
                        val box = vbox().apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
                        AlertDialog.Builder(this).setTitle("Password of the backup").setView(box)
                            .setPositiveButton("OK") { _, _ -> confirmRestore(bytes, input.text.toString()) }
                            .setNegativeButton("Cancel", null).show()
                    }
                }
            } catch (e: Throwable) {
                AppLog.e("restore failed", e)
                runOnUiThread { Ui.error(this, "Restore failed", e) }
            }
        }
    }

    private fun confirmRestore(bytes: ByteArray, pw: String?) {
        AlertDialog.Builder(this).setTitle("Restore backup?")
            .setMessage("All data on this phone is replaced by the backup.")
            .setPositiveButton("Restore") { _, _ -> Ui.bg.execute { restoreFrom(bytes, pw) } }
            .setNegativeButton("Cancel", null).show()
    }

    /** on the background thread */
    private fun restoreFrom(bytes: ByteArray, pw: String?) {
        try {
            val files = SecureZip.read(bytes, pw)
            val db = files["spielraum.db"] ?: throw IllegalArgumentException("This ZIP is not a Spielraum backup.")
            store.restore(db)
            if (pw != null) store.setSetting(Keys2.BACKUP_PW, pw)
            AppLog.i("backup restored (${db.size} bytes)")
            reload { runOnUiThread { Toast.makeText(this, "Backup restored", Toast.LENGTH_LONG).show() } }
        } catch (e: SecureZip.WrongPassword) {
            runOnUiThread { Ui.message(this, "Restore", "Wrong password.") }
        } catch (e: Throwable) {
            AppLog.e("restore failed", e)
            runOnUiThread { Ui.error(this, "Restore failed", e) }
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
            Ui.error(this, "No file picker", e)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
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
        Toast.makeText(this, "Importing …", Toast.LENGTH_SHORT).show()
        Ui.bg.execute {
            val lines = ArrayList<String>()
            var total = 0
            for (uri in uris) {
                val name = displayName(uri)
                try {
                    val bytes = contentResolver.openInputStream(uri)!!.use { inp ->
                        val b = inp.readBytes()
                        if (b.size > 50 shl 20) throw ImportError("$name is larger than 50 MB.")
                        b
                    }
                    if (SecureZip.isEncrypted(bytes)) throw ImportError("$name is an encrypted ZIP — to restore a backup use ⋮ → Restore backup.")
                    val r = AppLog.timed("parse ${bytes.size} bytes") { Importers.read(bytes, name) }
                    val added = store.addImport(r)
                    val dups = Manual.duplicates(store.load().txs.filter { Manual.isManual(it) }, r.txs)
                    if (dups.isNotEmpty()) runOnUiThread {
                        AlertDialog.Builder(this).setTitle("Bookings added by hand")
                            .setMessage("${dups.size} booking${if (dups.size == 1) "" else "s"} you added by hand ${if (dups.size == 1) "is" else "are"} now in the import. " +
                                "Replace ${if (dups.size == 1) "it" else "them"} with the imported one${if (dups.size == 1) "" else "s"}? (Otherwise they count twice.)")
                            .setPositiveButton("Replace") { _, _ -> write { for (id in dups.keys) store.deleteTx(id); AppLog.i("${dups.size} manual bookings replaced") } }
                            .setNegativeButton("Keep both", null).show()
                    }
                    total += added
                    AppLog.i("import: ${r.format}, ${r.accounts.size} accounts, ${r.txs.size} tx, $added new, ${r.skipped} skipped")
                    lines.add("$name\n${r.format}: ${r.txs.size} bookings, $added new" +
                        (if (r.txs.size > added) " (${r.txs.size - added} already there)" else "") +
                        (if (r.skipped > 0) ", ${r.skipped} pending/declined skipped" else "") +
                        (r.txs.minOfOrNull { it.date }?.let { "\n${date(it)} – ${date(r.txs.maxOf { t -> t.date })}" } ?: ""))
                } catch (e: ImportError) {
                    AppLog.w("import rejected: ${e.message}")
                    lines.add("$name\n✕ ${e.message}")
                } catch (e: Throwable) {
                    AppLog.e("import failed", e)
                    lines.add("$name\n✕ Could not read the file: ${e.message ?: e}")
                }
            }
            val settings = store.settings()
            if (total > 0 && settings[Keys2.BACKUP_PW] != null && settings[Keys2.LAST_AUTO_BACKUP] != LocalDate.now().toString() && !Profiles.active(this).demo) backup(auto = true)
            runOnUiThread {
                reload { s ->
                    val sugg = s.recs.count { it.status == RecStatus.SUGGESTED && it.active }
                    var msg = lines.joinToString("\n\n")
                    if (total > 0 && sugg > 0) msg += "\n\n$sugg possible recurring payments to review."
                    AlertDialog.Builder(this).setTitle(if (total > 0) "Imported" else "Import").setMessage(msg)
                        .setPositiveButton("OK", null)
                        .apply { if (total > 0 && sugg > 0) setNeutralButton("Review") { _, _ -> tab = 1; render() } }
                        .show()
                }
            }
        }
    }

    companion object {
        const val REQ_IMPORT = 1
        const val REQ_RESTORE = 2
        /** a source (bank) whose newest data is older than this gets a reminder */
        const val STALE_DAYS = 7L

        val EXPLAIN = """
The Spielraum is what you can still spend in this cycle and end it no poorer than you started it. It comes from the cycle's income, not from your balance:

  Income received
+ Income still expected (confirmed recurring income)
− Fixed costs paid
− Fixed costs still due (confirmed recurring payments)
− Variable spending so far
− Transfers to accounts that are not counted
− What is left of your budgets (a budget covers all of its category, recurring payments too; those still due are counted once, as fixed costs)
− Budget overruns carried from earlier cycles (made up now) / + budget leftovers carried from earlier cycles
= Spielraum

If you spend exactly the Spielraum, your balance at the end of the cycle equals the balance at its start.

Planned payments (Overview → Planned) count in the cycle they are due in, until a matching booking appears. “Save up for it” spreads the amount over the days until its date instead: every cycle sets aside its share, and the purchase itself is then paid from those savings.

Some bookings are kept out of the Spielraum (open a booking → “In the Spielraum”), e.g. tax refunds (the default for the category Tax refunds). Money you expect back for a payment (deposit, business trip, returned goods, friends paying their share: open the payment → “Expect money back…”) stays out too — only the part that does not come back counts, and the money that comes back does not count. If less comes back and you close it, the missing part counts in that cycle. All of it stays in the balance and in Liquidity, which also shows what is still to come back.

The cycle runs from your main income to the day before the next one (or a calendar month / a fixed start day: ⋮ → Cycle).

Liquidity is shown separately: the balance at the start of the cycle, today, the lowest point until the cycle's end (fixed costs on their days, budgets spread over the days) and the expected balance at the end. A positive Spielraum with a negative lowest point means the money comes in too late.
""".trim()

        val HELP = """
Spielraum reads exports from your online banking. Export as long a period as possible (6–12 months) so recurring payments can be recognised. Overlapping exports are fine: bookings that are already there are skipped.

VOLKSBANK / VR BANK
In the online banking in the browser:
1. Open your Girokonto → Umsätze (transactions).
2. Set the period (e.g. the last 12 months) with the filter / search.
3. Use the export / download button and choose CSV. CAMT (XML or ZIP) also works.
4. Open the file with Spielraum (share it or “Open with”), or use ＋ Import.
The VR Banking app may also offer the export in the account's menu.

REVOLUT
In the Revolut app:
1. Open your EUR account on the home screen.
2. ⋯ (More) → Statement.
3. Choose “Excel” (this gives a CSV file), not PDF, and the period.
4. Share the file to Spielraum, or save it and use ＋ Import.
Each currency / pocket becomes its own account; only EUR accounts are counted.

OTHER BANKS
Most German banks can export CAMT.053 (XML) or a CSV with “Buchungstag” and “Betrag”; both usually work.

Not supported: PDF statements, MT940, Excel .xlsx.
""".trim()
    }
}
