package app.spielraum.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.spielraum.core.Account
import app.spielraum.core.ImportResult
import app.spielraum.core.Importers
import app.spielraum.core.Asset
import app.spielraum.core.AssetKind
import app.spielraum.core.AssetValue
import app.spielraum.core.Period
import app.spielraum.core.Planned
import app.spielraum.core.RecItem
import app.spielraum.core.RecStatus
import app.spielraum.core.Treat
import app.spielraum.core.Tx
import java.time.LocalDate

data class Data(
    val accounts: List<Account>,
    val txs: List<Tx>,
    /** counterparty group key → category */
    val rules: Map<String, String>,
    /** category → monthly limit (cents) */
    val budgets: Map<String, Long>,
    val recs: List<RecItem>,
    val plans: List<Planned> = emptyList(),
    val assets: List<Asset> = emptyList(),
    val assetValues: List<AssetValue> = emptyList(),
)

/** Everything stays on the phone, in one SQLite database in the app's private storage. */
class Store(private val ctx: Context, name: String = "spielraum.db") : SQLiteOpenHelper(ctx, name, null, 7) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE tx (id TEXT PRIMARY KEY, account TEXT, date TEXT, amount INTEGER, currency TEXT,
            counterparty TEXT, iban TEXT, purpose TEXT, booking TEXT, creditor TEXT, mandate TEXT, bankcat TEXT,
            balance INTEGER, sortkey INTEGER, category TEXT, flag TEXT)""")
        db.execSQL("""CREATE TABLE account (id TEXT PRIMARY KEY, name TEXT, iban TEXT, currency TEXT, balance INTEGER,
            balance_date TEXT, include INTEGER, manual INTEGER, bank TEXT, last_import TEXT)""")
        db.execSQL("""CREATE TABLE recurring (id TEXT PRIMARY KEY, key TEXT, sign INTEGER, cluster INTEGER, name TEXT,
            period TEXT, amount INTEGER, last_date TEXT, category TEXT, account TEXT, count INTEGER, active INTEGER,
            status TEXT, user_amount INTEGER, end_date TEXT)""")
        db.execSQL("CREATE TABLE budget (category TEXT PRIMARY KEY, amount INTEGER)")
        db.execSQL("CREATE TABLE rule (key TEXT PRIMARY KEY, category TEXT)")
        db.execSQL("CREATE TABLE setting (key TEXT PRIMARY KEY, value TEXT)")
        createPlanned(db)
        createAssets(db)
    }

    private fun createAssets(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE asset (id TEXT PRIMARY KEY, name TEXT, kind TEXT, value INTEGER, as_of TEXT, note TEXT)")
        db.execSQL("CREATE TABLE asset_value (asset_id TEXT, date TEXT, value INTEGER, PRIMARY KEY (asset_id, date))")
    }

    private fun createPlanned(db: SQLiteDatabase) =
        db.execSQL("""CREATE TABLE planned (id TEXT PRIMARY KEY, name TEXT, amount INTEGER, date TEXT, start TEXT,
            save_up INTEGER, hint TEXT, category TEXT, done INTEGER, skip TEXT, origin TEXT, matched TEXT, closed TEXT, account TEXT)""")

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE account ADD COLUMN bank TEXT")
            db.execSQL("ALTER TABLE account ADD COLUMN last_import TEXT")
            db.execSQL("CREATE TABLE setting (key TEXT PRIMARY KEY, value TEXT)")
            db.execSQL("ALTER TABLE recurring ADD COLUMN end_date TEXT")
        }
        if (oldVersion < 3) db.execSQL("ALTER TABLE tx ADD COLUMN flag TEXT")
        if (oldVersion < 4) createPlanned(db)
        if (oldVersion < 5) createAssets(db)
        if (oldVersion in 4..5) for (c in listOf("origin", "matched", "closed")) db.execSQL("ALTER TABLE planned ADD COLUMN $c TEXT")
        if (oldVersion in 4..6) db.execSQL("ALTER TABLE planned ADD COLUMN account TEXT")
    }

    private fun Cursor.str(i: Int): String = if (isNull(i)) "" else getString(i)
    private fun Cursor.longOrNull(i: Int): Long? = if (isNull(i)) null else getLong(i)
    private fun Cursor.dateOrNull(i: Int): LocalDate? = if (isNull(i)) null else LocalDate.parse(getString(i))
    private inline fun <T> query(sql: String, row: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, null).use { c -> val out = ArrayList<T>(); while (c.moveToNext()) out.add(row(c)); out }

    @Synchronized
    fun load(): Data {
        val txs = query("SELECT id, account, date, amount, currency, counterparty, iban, purpose, booking, creditor, mandate, bankcat, balance, sortkey, category, flag FROM tx") { c ->
            Tx(c.str(0), c.str(1), LocalDate.parse(c.getString(2)), c.getLong(3), c.str(4), c.str(5), c.str(6), c.str(7),
                c.str(8), c.str(9), c.str(10), c.str(11), c.longOrNull(12), c.getLong(13), if (c.isNull(14)) null else c.getString(14),
                if (c.isNull(15)) null else try { Treat.valueOf(c.getString(15)) } catch (_: Exception) { null })
        }
        val accounts = query("SELECT id, name, iban, currency, balance, balance_date, include, manual, bank, last_import FROM account ORDER BY name") { c ->
            Account(c.str(0), c.str(1), c.str(2), c.str(3), c.longOrNull(4), c.dateOrNull(5), c.getInt(6) != 0, c.getInt(7) != 0, c.str(8), c.dateOrNull(9))
        }
        val recs = query("SELECT id, key, sign, cluster, name, period, amount, last_date, category, account, count, active, status, user_amount, end_date FROM recurring") { c ->
            RecItem(c.str(0), c.str(1), c.getInt(2), c.longOrNull(3), c.str(4), Period.valueOf(c.getString(5)), c.getLong(6),
                LocalDate.parse(c.getString(7)), c.str(8), c.str(9), c.getInt(10), c.getInt(11) != 0,
                RecStatus.valueOf(c.getString(12)), c.longOrNull(13), c.dateOrNull(14))
        }
        val rules = query("SELECT key, category FROM rule") { it.str(0) to it.str(1) }.toMap()
        val budgets = query("SELECT category, amount FROM budget") { it.str(0) to it.getLong(1) }.toMap()
        val plans = query("SELECT id, name, amount, date, start, save_up, hint, category, done, skip, origin, matched, closed, account FROM planned ORDER BY date") { c ->
            Planned(c.str(0), c.str(1), c.getLong(2), LocalDate.parse(c.getString(3)), LocalDate.parse(c.getString(4)), c.getInt(5) != 0,
                c.str(6), c.str(7), c.getInt(8) != 0, c.str(9).split(',').filter { it.isNotBlank() }.toSet(),
                c.str(10), c.str(11).split(',').filter { it.isNotBlank() }, c.dateOrNull(12), c.str(13))
        }
        val assets = query("SELECT id, name, kind, value, as_of, note FROM asset ORDER BY name") { c ->
            Asset(c.str(0), c.str(1), try { AssetKind.valueOf(c.getString(2)) } catch (_: Exception) { AssetKind.SECURITIES },
                c.getLong(3), LocalDate.parse(c.getString(4)), c.str(5))
        }
        val values = query("SELECT asset_id, date, value FROM asset_value") { c -> AssetValue(c.str(0), LocalDate.parse(c.getString(1)), c.getLong(2)) }
        return Data(accounts, txs, rules, budgets, recs, plans, assets, values)
    }

    /** @return number of new transactions (the rest were already there) */
    @Synchronized
    fun addImport(r: ImportResult): Int {
        val db = writableDatabase
        var added = 0
        db.beginTransaction()
        try {
            for (t in r.txs) {
                val v = ContentValues().apply {
                    put("id", t.id); put("account", t.account); put("date", t.date.toString()); put("amount", t.amount)
                    put("currency", t.currency); put("counterparty", t.counterparty); put("iban", t.iban); put("purpose", t.purpose)
                    put("booking", t.bookingText); put("creditor", t.creditorId); put("mandate", t.mandateRef); put("bankcat", t.bankCategory)
                    if (t.balanceAfter != null) put("balance", t.balanceAfter) else putNull("balance")
                    put("sortkey", t.sortKey)
                }
                if (db.insertWithOnConflict("tx", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1L) added++
            }
            val existing = query("SELECT id, name, iban, currency, balance, balance_date, include, manual, bank, last_import FROM account") { c ->
                Account(c.str(0), c.str(1), c.str(2), c.str(3), c.longOrNull(4), c.dateOrNull(5), c.getInt(6) != 0, c.getInt(7) != 0, c.str(8), c.dateOrNull(9))
            }.associateBy { it.id }
            for (a in r.accounts) {
                val old = existing[a.id]
                val merged = if (old == null) a else Importers.newer(old, a.copy(include = old.include, name = old.name))
                saveAccount(db, merged.copy(lastImport = LocalDate.now()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added
    }

    private fun saveAccount(db: SQLiteDatabase, a: Account) {
        val v = ContentValues().apply {
            put("id", a.id); put("name", a.name); put("iban", a.iban); put("currency", a.currency)
            if (a.balance != null) put("balance", a.balance) else putNull("balance")
            if (a.balanceDate != null) put("balance_date", a.balanceDate.toString()) else putNull("balance_date")
            put("include", if (a.include) 1 else 0); put("manual", if (a.manualBalance) 1 else 0)
            put("bank", a.bank)
            if (a.lastImport != null) put("last_import", a.lastImport.toString()) else putNull("last_import")
        }
        db.insertWithOnConflict("account", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized fun saveAccount(a: Account) = saveAccount(writableDatabase, a)

    @Synchronized
    fun deleteAccount(id: String) {
        writableDatabase.delete("tx", "account = ?", arrayOf(id))
        writableDatabase.delete("account", "id = ?", arrayOf(id))
    }

    @Synchronized
    fun saveRecs(recs: List<RecItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("recurring", null, null)
            for (r in recs) {
                val v = ContentValues().apply {
                    put("id", r.id); put("key", r.key); put("sign", r.sign)
                    if (r.cluster != null) put("cluster", r.cluster) else putNull("cluster")
                    put("name", r.name); put("period", r.period.name); put("amount", r.amount); put("last_date", r.lastDate.toString())
                    put("category", r.category); put("account", r.account); put("count", r.count); put("active", if (r.active) 1 else 0)
                    put("status", r.status.name)
                    if (r.userAmount != null) put("user_amount", r.userAmount) else putNull("user_amount")
                    if (r.endDate != null) put("end_date", r.endDate.toString()) else putNull("end_date")
                }
                db.insert("recurring", null, v)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun setRec(id: String, status: RecStatus, userAmount: Long?) {
        val v = ContentValues().apply { put("status", status.name); if (userAmount != null) put("user_amount", userAmount) else putNull("user_amount") }
        writableDatabase.update("recurring", v, "id = ?", arrayOf(id))
    }

    /** one recurring payment (made by hand); the next computation keeps it */
    @Synchronized
    fun addRec(r: RecItem) {
        val v = ContentValues().apply {
            put("id", r.id); put("key", r.key); put("sign", r.sign)
            if (r.cluster != null) put("cluster", r.cluster) else putNull("cluster")
            put("name", r.name); put("period", r.period.name); put("amount", r.amount); put("last_date", r.lastDate.toString())
            put("category", r.category); put("account", r.account); put("count", r.count); put("active", if (r.active) 1 else 0)
            put("status", r.status.name)
            if (r.userAmount != null) put("user_amount", r.userAmount) else putNull("user_amount")
            if (r.endDate != null) put("end_date", r.endDate.toString()) else putNull("end_date")
        }
        writableDatabase.insertWithOnConflict("recurring", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** a booking entered by hand */
    @Synchronized
    fun addManualTx(t: Tx) {
        val v = ContentValues().apply {
            put("id", t.id); put("account", t.account); put("date", t.date.toString()); put("amount", t.amount)
            put("currency", t.currency); put("counterparty", t.counterparty); put("iban", t.iban); put("purpose", t.purpose)
            put("booking", t.bookingText); put("creditor", ""); put("mandate", ""); put("bankcat", ""); putNull("balance")
            put("sortkey", t.sortKey)
            if (t.categoryOverride != null) put("category", t.categoryOverride) else putNull("category")
        }
        writableDatabase.insertWithOnConflict("tx", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun deleteTx(id: String) { writableDatabase.delete("tx", "id = ?", arrayOf(id)) }

    @Synchronized
    fun setRecEnd(id: String, end: LocalDate?) {
        val v = ContentValues().apply { if (end != null) put("end_date", end.toString()) else putNull("end_date") }
        writableDatabase.update("recurring", v, "id = ?", arrayOf(id))
    }

    @Synchronized
    fun savePlan(p: Planned) {
        val v = ContentValues().apply {
            put("id", p.id); put("name", p.name); put("amount", p.amount); put("date", p.date.toString()); put("start", p.start.toString())
            put("save_up", if (p.saveUp) 1 else 0); put("hint", p.hint); put("category", p.category); put("done", if (p.done) 1 else 0)
            put("skip", p.skip.joinToString(",")); put("origin", p.origin); put("matched", p.matched.joinToString(","))
            if (p.closed != null) put("closed", p.closed.toString()) else putNull("closed")
            put("account", p.account)
        }
        writableDatabase.insertWithOnConflict("planned", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** saves an asset and records its value for that day (one value per day) */
    @Synchronized
    fun saveAsset(a: Asset) {
        val db = writableDatabase
        db.insertWithOnConflict("asset", null, ContentValues().apply {
            put("id", a.id); put("name", a.name); put("kind", a.kind.name); put("value", a.value); put("as_of", a.asOf.toString()); put("note", a.note)
        }, SQLiteDatabase.CONFLICT_REPLACE)
        db.insertWithOnConflict("asset_value", null, ContentValues().apply {
            put("asset_id", a.id); put("date", a.asOf.toString()); put("value", a.value)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun deleteAsset(id: String) {
        writableDatabase.delete("asset", "id = ?", arrayOf(id))
        writableDatabase.delete("asset_value", "asset_id = ?", arrayOf(id))
    }

    @Synchronized
    fun deletePlan(id: String) { writableDatabase.delete("planned", "id = ?", arrayOf(id)) }

    @Synchronized
    fun setTxFlag(id: String, flag: Treat?) {
        val v = ContentValues().apply { if (flag != null) put("flag", flag.name) else putNull("flag") }
        writableDatabase.update("tx", v, "id = ?", arrayOf(id))
    }

    @Synchronized
    fun setTxCategory(id: String, category: String?) {
        val v = ContentValues().apply { if (category != null) put("category", category) else putNull("category") }
        writableDatabase.update("tx", v, "id = ?", arrayOf(id))
    }

    @Synchronized
    fun setRule(key: String, category: String?) {
        if (category == null) writableDatabase.delete("rule", "key = ?", arrayOf(key))
        else writableDatabase.insertWithOnConflict("rule", null, ContentValues().apply { put("key", key); put("category", category) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun setBudget(category: String, amount: Long?) {
        if (amount == null) writableDatabase.delete("budget", "category = ?", arrayOf(category))
        else writableDatabase.insertWithOnConflict("budget", null, ContentValues().apply { put("category", category); put("amount", amount) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun wipe() {
        for (t in listOf("tx", "account", "recurring", "budget", "rule", "planned", "asset", "asset_value")) writableDatabase.delete(t, null, null)
    }

    /** removes a user category: its bookings, rules and budget go back to automatic / none */
    @Synchronized
    fun deleteCategory(id: String) {
        val db = writableDatabase
        db.update("tx", ContentValues().apply { putNull("category") }, "category = ?", arrayOf(id))
        db.delete("rule", "category = ?", arrayOf(id))
        db.delete("budget", "category = ?", arrayOf(id))
        db.delete("setting", "key = ? OR key = ?", arrayOf("cat:$id", "cattreat:$id"))
    }

    @Synchronized
    fun settings(): Map<String, String> = query("SELECT key, value FROM setting") { it.str(0) to it.str(1) }.toMap()

    @Synchronized
    fun setSetting(key: String, value: String?) {
        if (value == null) writableDatabase.delete("setting", "key = ?", arrayOf(key))
        else writableDatabase.insertWithOnConflict("setting", null, ContentValues().apply { put("key", key); put("value", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** the whole database file (closed first, so the write-ahead log is merged into it) */
    @Synchronized
    fun snapshot(): ByteArray {
        close()
        return ctx.getDatabasePath(databaseName).readBytes()
    }

    /** replaces the database with [bytes] (a file from [snapshot]); checks it first */
    @Synchronized
    fun restore(bytes: ByteArray) {
        if (bytes.size < 100 || String(bytes, 0, 15, Charsets.ISO_8859_1) != "SQLite format 3") throw IllegalArgumentException("Not a Spielraum backup")
        val path = ctx.getDatabasePath(databaseName)
        val tmp = java.io.File(path.parentFile, "restore.tmp")
        tmp.writeBytes(bytes)
        try {
            SQLiteDatabase.openDatabase(tmp.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT count(*) FROM tx", null).use { it.moveToFirst() }
                val format = db.rawQuery("SELECT value FROM setting WHERE key = ?", arrayOf(app.spielraum.core.DataFormat.KEY)).use { if (it.moveToFirst()) it.getString(0) else null }
                if (app.spielraum.core.DataFormat.tooNew(if (format != null) mapOf(app.spielraum.core.DataFormat.KEY to format) else emptyMap())) throw app.spielraum.core.TooNewData()
            }
        } catch (e: app.spielraum.core.TooNewData) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            tmp.delete()
            throw IllegalArgumentException("Not a Spielraum backup (${e.message})")
        }
        close()
        for (suffix in listOf("", "-wal", "-shm", "-journal")) java.io.File(path.path + suffix).delete()
        if (!tmp.renameTo(path)) { tmp.copyTo(path, overwrite = true); tmp.delete() }
        writableDatabase // reopen (and upgrade an older backup)
    }
}
