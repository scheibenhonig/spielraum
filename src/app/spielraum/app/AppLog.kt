package app.spielraum.app

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * App log for bug reports: events, counts, timings, errors and crashes go to files/log.txt (kept
 * across starts, trimmed to ~1 MB) and to logcat. No transaction contents are logged (names,
 * IBANs, amounts stay out), only counts and error messages.
 * "Share log" saves it (plus this process' logcat) to Download/Spielraum and opens the share sheet.
 */
object AppLog {
    private const val TAG = "spielraum"
    private const val MAX = 1 shl 20
    private var file: File? = null
    private val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT)

    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "log.txt")
        if (f.length() > MAX) {
            val keep = f.readBytes().let { it.copyOfRange(it.size - MAX / 2, it.size) }
            f.writeBytes(keep)
        }
        file = f
        val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Exception) { "?" }
        i("=== start Spielraum $version on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            e("CRASH in thread ${t.name}", e)
            prev?.uncaughtException(t, e)
        }
    }

    @Synchronized
    private fun write(level: String, msg: String) {
        val line = "${time.format(Date())} $level [${Thread.currentThread().name}] $msg\n"
        try { file?.appendText(line) } catch (_: Exception) {}
    }

    fun i(msg: String) { Log.i(TAG, msg); write("I", msg) }

    fun w(msg: String) { Log.w(TAG, msg); write("W", msg) }

    fun e(msg: String, t: Throwable? = null) {
        Log.e(TAG, msg, t)
        write("E", if (t == null) msg else "$msg\n" + StringWriter().also { t.printStackTrace(PrintWriter(it)) })
    }

    /** Run [block], log its duration (and failure). */
    inline fun <T> timed(what: String, block: () -> T): T {
        val t0 = System.nanoTime()
        try {
            return block().also { i("$what: ${(System.nanoTime() - t0) / 1_000_000} ms") }
        } catch (e: Throwable) {
            e("$what failed after ${(System.nanoTime() - t0) / 1_000_000} ms", e)
            throw e
        }
    }

    /** Save the log (+ logcat of this process) to Download/Spielraum; returns its URI. */
    fun export(ctx: Context): Uri {
        val sb = StringBuilder()
        sb.append(try { file?.readText() } catch (_: Exception) { null } ?: "")
        sb.append("\n=== logcat (this process) ===\n")
        try {
            val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "--pid=${android.os.Process.myPid()}"))
            sb.append(p.inputStream.bufferedReader().readText().takeLast(MAX))
        } catch (e: Exception) {
            sb.append("(logcat not available: ${e.message})\n")
        }
        val name = "spielraum-log-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) + ".txt"
        val cr = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Spielraum")
        }
        val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw java.io.IOException("cannot create $name")
        cr.openOutputStream(uri, "w")!!.use { it.write(sb.toString().toByteArray()) }
        i("log exported: Download/Spielraum/$name")
        return uri
    }

    fun share(act: Activity) {
        Ui.bg.execute {
            try {
                val uri = export(act)
                act.runOnUiThread {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "Spielraum log")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    act.startActivity(Intent.createChooser(send, "Share Spielraum log"))
                }
            } catch (e: Throwable) {
                e("log export failed", e)
                act.runOnUiThread { Ui.error(act, "Could not export the log", e) }
            }
        }
    }
}
