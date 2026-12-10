import { type D, daysBetween, isAfter, MAX_DATE } from './dates'
import { Keys } from './categories'
import { type Account, type Tx, account, tx } from './model'
import { Text } from './text'
import { type Planned, planned } from './planned'

/** Bookings entered by hand (cash, or something the bank export does not contain yet). */
export const MANUAL_PREFIX = 'man:'
export const CASH = 'manual:cash'
export const isManual = (t: Tx) => t.id.startsWith(MANUAL_PREFIX)
/** the cash account's name in the data (shown in the user's language while it is not renamed) */
export const CASH_NAME = 'Cash'
export const cashAccount = (): Account => account({ id: CASH, name: CASH_NAME, currency: 'EUR', include: true })
export const hasDefaultCashName = (a: { id: string; name: string }) => a.id === CASH && a.name === CASH_NAME

/** accounts with their balance plus the manual bookings after it up to [today]; a booking dated later is not money yet */
export function effectiveAccounts(accounts: Account[], txs: Tx[], today: D = MAX_DATE): Account[] {
  const manual = txs.filter((t) => isManual(t) && !isAfter(t.date, today))
  if (manual.length === 0) return accounts
  return accounts.map((a) => {
    const add = manual.filter((t) => t.account === a.id && (a.balanceDate === null || isAfter(t.date, a.balanceDate))).reduce((s, t) => s + t.amount, 0)
    return add === 0 ? a : { ...a, balance: (a.balance ?? 0) + add }
  })
}

/** Manual bookings that an import now contains: same account, amount within 1 €, date within 3 days, same counterparty. */
export function duplicates(manual: Tx[], imported: Tx[]): Map<string, Tx> {
  const out = new Map<string, Tx>()
  const used = new Set<string>()
  for (const m of manual.filter(isManual)) {
    const name = Text.fold(Keys.display(m)).split(' ').find((w) => w.length >= 3)
    let hit: Tx | null = null, best = Infinity
    for (const t of imported) {
      if (isManual(t) || used.has(t.id) || t.account !== m.account || Math.abs(t.amount - m.amount) > 100) continue
      const dd = Math.abs(daysBetween(t.date, m.date))
      if (dd > 3) continue
      if (!(Keys.group(t) === Keys.group(m) || (name !== undefined && Text.fold(Keys.display(t) + ' ' + t.purpose).includes(name)))) continue
      if (dd < best) { best = dd; hit = t }
    }
    if (!hit) continue
    used.add(hit.id); out.set(m.id, hit)
  }
  return out
}

export const newManualId = (): string => MANUAL_PREFIX + Date.now() + Math.floor(Math.random() * 1000)

/** A manual booking dated in the future is an expected one: a planned payment / expected income on its date and account. */
export function toPlan(t: Tx, today: D, category: string): Planned {
  return planned({ id: 'p' + t.id.slice(MANUAL_PREFIX.length), name: Keys.display(t), amount: t.amount, date: t.date, start: today, hint: '', category, account: t.account === CASH ? '' : t.account })
}

export function manualBooking(acc: string, date: D, amount: number, counterparty: string, purpose: string, category: string | null): Tx {
  return tx({ id: newManualId(), account: acc, date, amount, counterparty, purpose, bookingText: 'added by hand', sortKey: Math.round(daysBetween('1970-01-01', date)) * 100000 + 86399, categoryOverride: category })
}
