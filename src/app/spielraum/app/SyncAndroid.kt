package app.spielraum.app

import android.content.Context
import app.spielraum.core.DataFormat
import app.spielraum.core.HttpResult
import app.spielraum.core.SecureZip
import app.spielraum.core.Sync
import app.spielraum.core.SyncConfig
import app.spielraum.core.SyncError
import app.spielraum.core.SyncHttp
import app.spielraum.core.SyncLocal
import app.spielraum.core.TooNewData
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * The Android side of the WebDAV sync (logic in core/Sync.kt, the same as the web app): settings per
 * device and profile (SharedPreferences, not in the data or backups), the backup file as the sync file,
 * and HTTP with HttpURLConnection. Everything here runs on the background thread.
 */
object SyncAndroid {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private fun key(ctx: Context) = "cfg:" + Profiles.active(ctx).dbName

    fun config(ctx: Context): SyncConfig {
        val s = prefs(ctx).getString(key(ctx), null) ?: return SyncConfig()
        return try {
            val j = JSONObject(s)
            fun str(k: String): String? = if (j.isNull(k) || !j.has(k)) null else j.getString(k)
            SyncConfig(j.optBoolean("on"), j.optString("url"), j.optString("user"), j.optString("pass"), j.optString("file", "spielraum.zip"),
                str("etag"), str("hash"), str("rhash"), str("last"), str("error"))
        } catch (_: Exception) { SyncConfig() }
    }

    fun save(ctx: Context, c: SyncConfig) {
        val j = JSONObject().put("on", c.on).put("url", c.url).put("user", c.user).put("pass", c.pass).put("file", c.file)
            .put("etag", c.etag ?: JSONObject.NULL).put("hash", c.hash ?: JSONObject.NULL).put("rhash", c.rhash ?: JSONObject.NULL)
            .put("last", c.last ?: JSONObject.NULL).put("error", c.error ?: JSONObject.NULL)
        prefs(ctx).edit().putString(key(ctx), j.toString()).apply()
    }

    fun active(ctx: Context): Boolean { val c = config(ctx); return c.on && c.url.isNotBlank() && !Profiles.active(ctx).demo }

    private fun hashOf(store: Store): String {
        val d = store.load()
        return Sync.dataHash(d.accounts, d.txs, d.rules, d.budgets, d.recs, d.plans, d.assets, d.assetValues, store.settings())
    }

    /** the database file inside a downloaded sync file */
    private fun unpack(bytes: ByteArray, pw: String): ByteArray {
        val files = try { SecureZip.read(bytes, pw) } catch (_: SecureZip.WrongPassword) {
            throw SyncError("The file on the server has another password than this device’s backup password. Enter the same backup password on all devices.")
        }
        return files["spielraum.db"] ?: throw SyncError("The file on the server is not a Spielraum backup.")
    }

    fun local(ctx: Context, store: Store, pw: String): SyncLocal = object : SyncLocal {
        override fun hash() = hashOf(store)
        override fun empty(): Boolean { val d = store.load(); return d.txs.isEmpty() && d.accounts.isEmpty() }
        override fun export(): Pair<ByteArray, String> {
            val h = hashOf(store)
            val zip = SecureZip.write(listOf("spielraum.db" to store.snapshot(),
                "README.txt" to "Spielraum sync file (a backup). Restore: Spielraum ⋮ → Restore backup.\n".toByteArray()), pw)
            return zip to h
        }
        override fun hashOf(bytes: ByteArray): String {
            val db = unpack(bytes, pw)
            val name = "sync-check.db"
            val path = ctx.getDatabasePath(name)
            path.parentFile?.mkdirs()
            for (suffix in listOf("", "-wal", "-shm", "-journal")) java.io.File(path.path + suffix).delete()
            path.writeBytes(db)
            val tmp = Store(ctx, name)
            try {
                if (DataFormat.tooNew(tmp.settings())) throw SyncError(DataFormat.TOO_NEW_SYNC)
                return hashOf(tmp)
            } finally {
                tmp.close()
                for (suffix in listOf("", "-wal", "-shm", "-journal")) java.io.File(path.path + suffix).delete()
            }
        }
        override fun replace(bytes: ByteArray): String {
            try { store.restore(unpack(bytes, pw)) } catch (_: TooNewData) { throw SyncError(DataFormat.TOO_NEW_SYNC) }
            store.setSetting(Keys2.BACKUP_PW, pw)
            return hashOf(store)
        }
    }

    val http = SyncHttp { method, url, headers, body ->
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000; c.readTimeout = 30000
            c.useCaches = false
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
            val status = c.responseCode
            val etag = c.getHeaderField("ETag") ?: c.getHeaderField("Last-Modified")
            val data = if (method == "HEAD" || status == 304) ByteArray(0)
                else (if (status >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() } ?: ByteArray(0)
            HttpResult(status, etag, data)
        } finally { c.disconnect() }
    }
}
