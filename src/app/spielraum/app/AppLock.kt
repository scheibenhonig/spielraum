package app.spielraum.app

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import app.spielraum.core.Lock

/** The PIN lock of this phone (all profiles). In its own preferences, never in the database: backups and sync don't contain it. */
object AppLock {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("applock", Context.MODE_PRIVATE)

    /** unlocked since the process started (survives a new activity, e.g. after a change to dark mode) */
    private var unlocked = false
    private var leftAt = 0L

    fun enabled(ctx: Context) = prefs(ctx).contains("hash")
    fun locked(ctx: Context) = enabled(ctx) && !unlocked
    fun unlock() { unlocked = true; leftAt = 0 }
    /** the app was closed: the next start asks again */
    fun closed() { unlocked = false }
    fun toBackground() { leftAt = SystemClock.elapsedRealtime() }
    fun toForeground() { if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > Lock.RELOCK_MS) unlocked = false; leftAt = 0 }

    /** slow on purpose (hash): not on the main thread */
    fun setPin(ctx: Context, pin: String) {
        val salt = Lock.newSalt()
        prefs(ctx).edit().putString("hash", Lock.hash(pin, salt)).putString("salt", salt).putInt("iter", Lock.ITER).putInt("fails", 0).putLong("lastFail", 0).commit()
        unlocked = true
    }

    /** the lock is off (also after restoring a backup) */
    fun clear(ctx: Context) { prefs(ctx).edit().remove("hash").remove("salt").remove("iter").remove("fails").remove("lastFail").remove("bio").commit() }

    /** ms until the next try is allowed */
    fun wait(ctx: Context): Long = prefs(ctx).let { Lock.waitLeft(it.getInt("fails", 0), it.getLong("lastFail", 0), System.currentTimeMillis()) }

    /** slow on purpose (hash): not on the main thread */
    @Synchronized fun check(ctx: Context, pin: String): Boolean {
        val p = prefs(ctx)
        val hash = p.getString("hash", null) ?: return true
        if (wait(ctx) > 0) return false
        val ok = Lock.hash(pin, p.getString("salt", "") ?: "", p.getInt("iter", Lock.ITER)) == hash
        if (ok) resetTries(ctx) else p.edit().putInt("fails", p.getInt("fails", 0) + 1).putLong("lastFail", System.currentTimeMillis()).commit()
        return ok
    }
    private fun resetTries(ctx: Context) { prefs(ctx).edit().putInt("fails", 0).putLong("lastFail", 0).commit() }

    /** has this phone been asked once whether it wants a PIN? */
    fun asked(ctx: Context) = prefs(ctx).getBoolean("asked", false)
    fun setAsked(ctx: Context) { prefs(ctx).edit().putBoolean("asked", true).apply() }

    // ---------------------------------------------------------------- fingerprint / face (BiometricPrompt of the system)

    fun bioEnabled(ctx: Context) = prefs(ctx).getBoolean("bio", false)
    fun setBio(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("bio", on).apply() }

    /** the phone has a fingerprint or face set up */
    fun bioAvailable(ctx: Context): Boolean {
        val m = ctx.getSystemService(BiometricManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 30) m.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) else m.canAuthenticate()
        return r == BiometricManager.BIOMETRIC_SUCCESS
    }

    /** shows the system's prompt; [done] on the main thread: true only after a match */
    fun askBio(ctx: Context, title: String, cancelLabel: String, done: (Boolean) -> Unit): CancellationSignal {
        val signal = CancellationSignal()
        val b = BiometricPrompt.Builder(ctx).setTitle(title).setNegativeButton(cancelLabel, ctx.mainExecutor) { _, _ -> done(false) }
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        b.setConfirmationRequired(false)
        b.build().authenticate(signal, ctx.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { resetTries(ctx); done(true) }
            override fun onAuthenticationError(code: Int, msg: CharSequence?) { AppLog.i("biometric prompt closed ($code)"); done(false) }
        })
        return signal
    }
}
