import { type D, daysBetween } from './dates'

/**
 * How many days until a reminder chip shows, per bank (old data), investment (old value) and for the
 * backup. Stored as settings (so they travel with backups and sync); "0" = no reminder.
 */
export const DEFAULT_DAYS = { source: 7, asset: 30, backup: 7 }
export const RemindKey = {
  source: (id: string) => `remind_src:${id}`,
  asset: (id: string) => `remind_asset:${id}`,
  backup: 'remind_backup',
}

/** days for a reminder, or null if turned off */
export function remindDays(settings: Record<string, string>, key: string, def: number): number | null {
  const v = settings[key]
  if (v === undefined || v.trim() === '') return def
  const n = parseInt(v, 10)
  if (!Number.isFinite(n) || n < 0) return def
  return n === 0 ? null : n
}

/** is something last updated on [asOf] due for a reminder on [today]? (null asOf = never: due) */
export function isDue(asOf: D | null, today: D, days: number | null): boolean {
  if (days === null) return false
  return asOf === null || daysBetween(asOf, today) > days
}
