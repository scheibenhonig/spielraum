import { type D, daysBetween, plusDays, plusMonths } from './dates'

export type Treat = 'COUNT' | 'IGNORE' | 'REIMBURSABLE'
export const TREAT_LABEL: Record<Treat, string> = { COUNT: 'Counts in the Spielraum', IGNORE: 'Not in the Spielraum', REIMBURSABLE: 'Reimbursable' }
export const TREAT_SHORT: Record<Treat, string> = { COUNT: '', IGNORE: '⊘', REIMBURSABLE: '↺' }

/** One booked transaction. [amount] in cents, negative = money going out. */
export interface Tx {
  id: string
  account: string
  date: D
  amount: number
  currency: string
  counterparty: string
  iban: string
  purpose: string
  bookingText: string
  creditorId: string
  mandateRef: string
  bankCategory: string
  balanceAfter: number | null
  sortKey: number
  categoryOverride: string | null
  flag: Treat | null
}

export function tx(p: Partial<Tx> & Pick<Tx, 'id' | 'account' | 'date' | 'amount'>): Tx {
  return {
    currency: 'EUR', counterparty: '', iban: '', purpose: '', bookingText: '', creditorId: '', mandateRef: '', bankCategory: '',
    balanceAfter: null, sortKey: 0, categoryOverride: null, flag: null, ...p,
  }
}

export interface Account {
  id: string
  name: string
  iban: string
  currency: string
  balance: number | null
  balanceDate: D | null
  include: boolean
  manualBalance: boolean
  bank: string
  lastImport: D | null
}

export function account(p: Partial<Account> & Pick<Account, 'id' | 'name'>): Account {
  return { iban: '', currency: 'EUR', balance: null, balanceDate: null, include: true, manualBalance: false, bank: '', lastImport: null, ...p }
}

export interface ImportResult { format: string; accounts: Account[]; txs: Tx[]; skipped: number }
export class ImportError extends Error {}

export type RecStatus = 'SUGGESTED' | 'CONFIRMED' | 'REJECTED'
export type PeriodName = 'WEEKLY' | 'BIWEEKLY' | 'MONTHLY' | 'BIMONTHLY' | 'QUARTERLY' | 'HALFYEARLY' | 'YEARLY'

export interface PeriodDef {
  name: PeriodName; label: string; months: number; days: number
  /** interval (days) between two payments that still counts as this period */
  min: number; max: number
  /** occurrences needed before a suggestion */
  minCount: number
  /** days around an expected date in which a booking counts as that payment */
  slack: number
}
const P = (name: PeriodName, label: string, months: number, days: number, min: number, max: number, minCount: number, slack: number): PeriodDef =>
  ({ name, label, months, days, min, max, minCount, slack })
export const PERIODS: PeriodDef[] = [
  P('WEEKLY', 'weekly', 0, 7, 6, 8, 4, 2),
  P('BIWEEKLY', 'every 2 weeks', 0, 14, 12, 16, 4, 4),
  P('MONTHLY', 'monthly', 1, 0, 25, 36, 3, 8),
  P('BIMONTHLY', 'every 2 months', 2, 0, 55, 68, 3, 12),
  P('QUARTERLY', 'quarterly', 3, 0, 82, 100, 3, 15),
  P('HALFYEARLY', 'every 6 months', 6, 0, 170, 195, 2, 20),
  P('YEARLY', 'yearly', 12, 0, 350, 380, 2, 25),
]
export const period = (n: PeriodName): PeriodDef => PERIODS.find((p) => p.name === n)!
export const approxDays = (p: PeriodDef) => (p.months > 0 ? p.months * 30.44 : p.days)
/** [k]-th date after [anchor] (k may be negative); months keep the anchor's day where possible */
export const stepPeriod = (p: PeriodDef, anchor: D, k: number): D => (p.months > 0 ? plusMonths(anchor, p.months * k) : plusDays(anchor, p.days * k))

/**
 * A recurring payment or income: transactions with the same counterparty [key] and direction
 * ([sign]), optionally narrowed to an amount [cluster] (cents, absolute).
 */
export interface RecItem {
  id: string
  key: string
  sign: number
  cluster: number | null
  name: string
  period: PeriodName
  amount: number
  lastDate: D
  category: string
  account: string
  count: number
  active: boolean
  status: RecStatus
  userAmount: number | null
  endDate: D | null
  tol: number | null
  /** the name from the bookings, when the user gave it a name of their own (setting recname:<id>) */
  nameAuto?: string
}

export function rec(p: Partial<RecItem> & Pick<RecItem, 'id' | 'key' | 'sign' | 'name' | 'period' | 'amount' | 'lastDate' | 'category' | 'account'>): RecItem {
  return { cluster: null, count: 1, active: true, status: 'SUGGESTED', userAmount: null, endDate: null, tol: null, ...p }
}

export const MANDATE = '#m:'
export const recGroup = (r: RecItem) => `${r.key}|${r.sign}`
export const recBaseGroup = (r: RecItem) => `${r.key.includes(MANDATE) ? r.key.slice(0, r.key.indexOf(MANDATE)) : r.key}|${r.sign}`
export const recShape = (r: RecItem): [boolean, boolean] => [r.key.includes(MANDATE), r.cluster !== null]
export const sameShape = (a: RecItem, b: RecItem) => { const x = recShape(a), y = recShape(b); return x[0] === y[0] && x[1] === y[1] }
export const endsBefore = (r: RecItem, d: D) => r.endDate !== null && d > r.endDate
export const effAmount = (r: RecItem) => r.userAmount ?? r.amount
export const recNextDate = (r: RecItem): D => stepPeriod(period(r.period), r.lastDate, 1)
/** average per month, signed cents */
export const monthly = (r: RecItem) => Math.round((effAmount(r) * 30.44) / approxDays(period(r.period)))

export const dayDiff = daysBetween
