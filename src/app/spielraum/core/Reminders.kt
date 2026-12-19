package app.spielraum.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * How many days until a reminder chip shows, per bank (old data), investment (old value) and for the
 * backup. Stored as settings (so they travel with backups and sync; same keys as the web app);
 * "0" = no reminder.
 */
object Reminders {
    const val SOURCE = 7
    const val ASSET = 30
    const val BACKUP = 7
    fun sourceKey(id: String) = "remind_src:$id"
    fun assetKey(id: String) = "remind_asset:$id"
    const val BACKUP_KEY = "remind_backup"

    /** days for a reminder, or null if turned off */
    fun days(settings: Map<String, String>, key: String, def: Int): Int? {
        val v = settings[key]?.trim()
        if (v.isNullOrEmpty()) return def
        val n = v.toIntOrNull() ?: return def
        if (n < 0) return def
        return if (n == 0) null else n
    }

    /** is something last updated on [asOf] due for a reminder on [today]? (null asOf = never: due) */
    fun isDue(asOf: LocalDate?, today: LocalDate, days: Int?): Boolean {
        if (days == null) return false
        return asOf == null || ChronoUnit.DAYS.between(asOf, today) > days
    }
}
