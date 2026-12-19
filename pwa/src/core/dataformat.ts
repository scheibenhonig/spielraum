/**
 * The version of the stored data (settings key `data_format`), the same on the web and on Android.
 * 1: up to 1.10 (no key). 2: 1.11, pots instead of saving up, carry-over, deficit plans and money set aside.
 * A backup or a file on the sync server written by a newer version is refused: an older app would
 * misread it (and could upload its misreading over it).
 */
export const DATA_FORMAT = 2
export const FORMAT_KEY = 'data_format'

export function formatOf(settings: Record<string, string>): number {
  const v = parseInt(settings[FORMAT_KEY] ?? '1', 10)
  return Number.isFinite(v) && v > 0 ? v : 1
}

/** the data was written by a newer app version than this one */
export const tooNew = (settings: Record<string, string>) => formatOf(settings) > DATA_FORMAT

export const TOO_NEW_BACKUP = 'This backup comes from a newer Spielraum version. Please update the app first, then restore it.'
export const TOO_NEW_SYNC = 'The data on the server comes from a newer Spielraum version. Please update the app on this device first; nothing was changed.'
