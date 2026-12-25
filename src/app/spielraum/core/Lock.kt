package app.spielraum.core

import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN lock, the rules shared with the web app (core/lock.ts). The PIN locks the screen; it does not encrypt the data.
 * Only a salted hash is stored, on this device and outside of the database, so it is never part of a backup or sync.
 */
object Lock {
    const val PIN_MIN = 4
    const val PIN_MAX = 12
    /** back from the background after more than this: ask again */
    const val RELOCK_MS = 5 * 60_000L
    const val ITER = 100_000
    private const val FREE_TRIES = 5
    private const val WAIT_MAX_MS = 15 * 60_000L

    fun validPin(s: String) = s.length in PIN_MIN..PIN_MAX && s.all { it in '0'..'9' }

    /** the wait after [fails] wrong PINs in a row: none for the first ones, then 30 s, doubling up to 15 minutes */
    fun waitMs(fails: Int): Long = if (fails < FREE_TRIES) 0 else minOf(WAIT_MAX_MS, 30_000L shl minOf(20, fails - FREE_TRIES))

    /** still to wait at [now]; never more than the wait itself (the clock may have been changed) */
    fun waitLeft(fails: Int, lastFail: Long, now: Long): Long { val w = waitMs(fails); return (lastFail + w - now).coerceIn(0, w) }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun hash(pin: String, salt: String, iter: Int = ITER): String =
        hex(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt.toByteArray(), iter, 256)).encoded)
    fun newSalt(): String = hex(ByteArray(16).also { SecureRandom().nextBytes(it) })
}
