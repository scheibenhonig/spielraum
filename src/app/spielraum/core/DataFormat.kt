package app.spielraum.core

/**
 * The version of the stored data (setting `data_format`), the same as the web app's (pwa/src/core/dataformat.ts).
 * 1: up to 1.10 (no key). 2: 1.11, pots instead of saving up, carry-over, deficit plans and money set aside.
 * A backup or a sync file written by a newer version is refused: an older app would misread it (and could
 * upload its misreading over it).
 */
object DataFormat {
    const val VERSION = 2
    const val KEY = "data_format"
    const val TOO_NEW_BACKUP = "This backup comes from a newer Spielraum version. Please update the app first, then restore it."
    const val TOO_NEW_SYNC = "The data on the server comes from a newer Spielraum version. Please update the app on this device first; nothing was changed."

    fun of(settings: Map<String, String>): Int = settings[KEY]?.toIntOrNull()?.takeIf { it > 0 } ?: 1
    fun tooNew(settings: Map<String, String>) = of(settings) > VERSION
}

/** the data was written by a newer app version */
class TooNewData : Exception(DataFormat.TOO_NEW_BACKUP)
