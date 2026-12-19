package app.spielraum.core

import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Sync with a WebDAV folder of your own (the same file and rules as the web app, pwa/src/data/sync.ts):
 * one file holds the whole profile, encrypted with the backup password (the backup ZIP). No merging:
 * - server unchanged, data here changed → upload
 * - server changed, data here unchanged → download and replace
 * - both changed → same data? nothing to do; else the user picks which one to keep
 * - nothing on the server → upload; a fresh device without data takes the server's data
 * - all data deleted here → ask instead of emptying the server
 */
data class SyncConfig(
    val on: Boolean = false,
    val url: String = "",
    val user: String = "",
    val pass: String = "",
    val file: String = "spielraum.zip",
    /** server version (ETag) and data hash as of the last sync */
    val etag: String? = null,
    val hash: String? = null,
    /** fingerprint of the server file as of the last sync (for servers without ETags) */
    val rhash: String? = null,
    val last: String? = null,
    val error: String? = null,
)

class SyncError(msg: String) : Exception(msg)

class HttpResult(val status: Int, val etag: String?, val body: ByteArray)

fun interface SyncHttp {
    /** throws on network errors */
    fun call(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpResult
}

/** what the app provides: its data now, the backup file, replacing the data */
interface SyncLocal {
    fun hash(): String
    /** hash of the data in a downloaded file */
    fun hashOf(bytes: ByteArray): String
    /** no accounts and no bookings yet (a fresh device) */
    fun empty(): Boolean
    /** the encrypted backup file of the data now, and the hash of that data */
    fun export(): Pair<ByteArray, String>
    /** replace the data with a downloaded file; returns the hash of the new data */
    fun replace(bytes: ByteArray): String
}

sealed class SyncOutcome {
    object Unchanged : SyncOutcome()
    object Uploaded : SyncOutcome()
    object Downloaded : SyncOutcome()
    class Conflict(val remote: ByteArray, val etag: String?) : SyncOutcome()
}

object Sync {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun sha256(b: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(b))

    /** settings that differ per device and change often; they don't make the data "changed" */
    private val LOCAL_KEYS = setOf("last_backup", "last_auto_backup")

    /**
     * Fingerprint of the data, independent of row order. Recurring items count only with what the user
     * decided (amounts, dates and counts are recomputed on every start), accounts without the import day.
     */
    fun dataHash(
        accounts: List<Account>, txs: List<Tx>, rules: Map<String, String>, budgets: Map<String, Long>, recs: List<RecItem>,
        plans: List<Planned>, assets: List<Asset>, values: List<AssetValue>, settings: Map<String, String>,
    ): String {
        val sb = StringBuilder()
        fun part(name: String, lines: List<String>) { sb.append("#").append(name).append('\n'); lines.sorted().forEach { sb.append(it).append('\n') } }
        part("accounts", accounts.map { it.copy(lastImport = null).toString() })
        part("txs", txs.map { it.toString() })
        part("rules", rules.map { "${it.key}=${it.value}" })
        part("budgets", budgets.map { "${it.key}=${it.value}" })
        part("recs", recs.map { listOf(it.id, it.key, it.sign, it.cluster, it.status, it.userAmount, it.endDate, it.tol).joinToString("|") })
        part("plans", plans.map { it.toString() })
        part("assets", assets.map { it.toString() })
        part("values", values.map { it.toString() })
        part("settings", settings.filterKeys { it !in LOCAL_KEYS }.map { "${it.key}=${it.value}" })
        return sha256(sb.toString().toByteArray())
    }

    fun fileUrl(c: SyncConfig): String {
        val base = c.url.trim().trimEnd('/')
        val name = c.file.trim().ifEmpty { "spielraum.zip" }
        return "$base/" + URLEncoder.encode(name, "UTF-8").replace("+", "%20")
    }

    private fun auth(c: SyncConfig): Map<String, String> =
        if (c.user.isEmpty() && c.pass.isEmpty()) emptyMap()
        else mapOf("Authorization" to "Basic " + java.util.Base64.getEncoder().encodeToString("${c.user}:${c.pass}".toByteArray()))

    private fun check(status: Int, what: String) {
        // the login worked (reading did), but the server may not write: rclone answers 405, others 403 or 507
        if (what == "Upload" && (status == 403 || status == 405 || status == 507))
            throw SyncError("Upload: the server does not let Spielraum write ($status). Check on the server that the folder is writable (owner and rights) and has space.")
        if (status == 401 || status == 403) throw SyncError("$what: access denied ($status). Check user name and password.")
        if (status == 404) throw SyncError("$what: folder not found (404). Check the address.")
        if (status !in 200..299) throw SyncError("$what: the server answered $status.")
    }

    /** upload; [etag]: only over that version; [isNew]: only if there is no file yet (else, without an ETag, unconditional) */
    private fun upload(c: SyncConfig, http: SyncHttp, bytes: ByteArray, etag: String?, isNew: Boolean = false): String? {
        val h = HashMap(auth(c)); h["Content-Type"] = "application/zip"
        if (etag != null) h["If-Match"] = etag else if (isNew) h["If-None-Match"] = "*"
        val r = http.call("PUT", fileUrl(c), h, bytes)
        if (r.status == 412) throw SyncError("The file on the server was changed meanwhile. Please sync again.")
        check(r.status, "Upload")
        if (r.etag != null) return r.etag
        val head = http.call("HEAD", fileUrl(c), auth(c), null)
        return if (head.status in 200..299) head.etag else null
    }

    private fun get(c: SyncConfig, http: SyncHttp, headers: Map<String, String>): HttpResult =
        try { http.call("GET", fileUrl(c), headers, null) } catch (e: SyncError) { throw e } catch (e: Exception) {
            throw SyncError("Server not reachable (${e.message ?: e}). Check the address and the connection.")
        }

    /** one sync run; [now] = ISO time for [SyncConfig.last] */
    fun once(c: SyncConfig, local: SyncLocal, http: SyncHttp, now: String): Pair<SyncOutcome, SyncConfig> {
        if (c.url.isBlank()) throw SyncError("No server address set.")
        val headers = HashMap(auth(c)); c.etag?.let { headers["If-None-Match"] = it }
        val r = get(c, http, headers)
        val hashNow = local.hash()
        val changedHere = hashNow != c.hash
        if (r.status == 404) {
            val (bytes, hash) = local.export()
            val etag = upload(c, http, bytes, null, isNew = true)
            return SyncOutcome.Uploaded to c.copy(etag = etag, hash = hash, rhash = sha256(bytes), last = now, error = null)
        }
        var remote: ByteArray? = null
        if (r.status != 304) { check(r.status, "Download"); remote = r.body }
        val serverSame = r.status == 304 || (c.etag != null && r.etag == c.etag) || (remote != null && c.rhash != null && sha256(remote) == c.rhash)
        if (serverSame) {
            if (!changedHere) return SyncOutcome.Unchanged to c.copy(etag = r.etag ?: c.etag, last = now, error = null)
            if (local.empty()) {
                val full = remote ?: get(c, http, auth(c)).body
                return SyncOutcome.Conflict(full, r.etag ?: c.etag) to c
            }
            val (bytes, hash) = local.export()
            val etag = upload(c, http, bytes, r.etag ?: c.etag)
            return SyncOutcome.Uploaded to c.copy(etag = etag, hash = hash, rhash = sha256(bytes), last = now, error = null)
        }
        val body = remote ?: throw SyncError("Download: no data.")
        if (!changedHere || (c.etag == null && c.hash == null && local.empty())) {
            val hash = local.replace(body)
            return SyncOutcome.Downloaded to c.copy(etag = r.etag, hash = hash, rhash = sha256(body), last = now, error = null)
        }
        val same = try { local.hashOf(body) == hashNow } catch (_: Exception) { false }
        if (same) return SyncOutcome.Unchanged to c.copy(etag = r.etag, hash = hashNow, rhash = sha256(body), last = now, error = null)
        return SyncOutcome.Conflict(body, r.etag) to c
    }

    /** after a conflict: keep this device's data (upload over the server's version) */
    fun keepLocal(c: SyncConfig, local: SyncLocal, http: SyncHttp, remoteEtag: String?, now: String): SyncConfig {
        val (bytes, hash) = local.export()
        val etag = upload(c, http, bytes, remoteEtag)
        return c.copy(etag = etag, hash = hash, rhash = sha256(bytes), last = now, error = null)
    }

    /** after a conflict: take the server's data */
    fun keepRemote(c: SyncConfig, local: SyncLocal, remote: ByteArray, remoteEtag: String?, now: String): SyncConfig {
        val hash = local.replace(remote)
        return c.copy(etag = remoteEtag, hash = hash, rhash = sha256(remote), last = now, error = null)
    }
}
