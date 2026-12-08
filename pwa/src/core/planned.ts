import { type D, daysBetween, isAfter, isBefore, maxD, minusDays, plusDays } from './dates'
import { Keys, OTHER } from './categories'
import { type Tx } from './model'
import { Text } from './text'

/**
 * Something expected on a date: a planned payment, expected income, or money expected back for a
 * booking ([origin], a refund). With [saveUp] the amount is set aside bit by bit from [start] to [date].
 */
export interface Planned {
  id: string
  name: string
  /** signed cents: negative = payment, positive = income / money back */
  amount: number
  date: D
  /** saving starts here (the day it was planned) */
  start: D
  saveUp: boolean
  hint: string
  category: string
  done: boolean
  skip: string[]
  origin: string
  matched: string[]
  closed: D | null
  account: string
  /** NEW: money that arrived as a gift etc. and is put aside virtually (not part of the Spielraum) */
  setAside?: boolean
}

export function planned(p: Partial<Planned> & Pick<Planned, 'id' | 'name' | 'amount' | 'date' | 'start'>): Planned {
  return { saveUp: false, hint: '', category: OTHER, done: false, skip: [], origin: '', matched: [], closed: null, account: '', ...p }
}

export const isRefund = (p: Planned) => p.origin !== ''
export const totalDays = (p: Planned) => Math.max(1, daysBetween(p.start, p.date) + 1)

/** what should be set aside by [day] (positive cents) */
export function savedBy(p: Planned, day: D): number {
  if (!p.saveUp || isBefore(day, p.start)) return 0
  const d = Math.min(daysBetween(p.start, day) + 1, totalDays(p))
  return Math.trunc((Math.abs(p.amount) * d) / totalDays(p))
}
/** the share set aside within [from]..[to] (positive cents) */
export const savingIn = (p: Planned, from: D, to: D): number => (!p.saveUp ? 0 : Math.max(0, savedBy(p, to) - savedBy(p, minusDays(from, 1))))

export type PlanStatus = 'open' | 'overdue' | 'partly received' | 'done' | 'matched' | 'closed short'

export interface PlanState { plan: Planned; txs: Tx[] }
export const psTx = (s: PlanState): Tx | null => s.txs[0] ?? null
export const psReceived = (s: PlanState) => s.txs.reduce((a, t) => a + t.amount, 0)
export const psPartial = (s: PlanState) => s.plan.matched.length > 0 && Math.abs(psReceived(s)) * 100 < Math.abs(s.plan.amount) * 95
export const psOpen = (s: PlanState) => !s.plan.done && s.plan.closed === null && (s.txs.length === 0 || psPartial(s))
export const psRemaining = (s: PlanState) => (psOpen(s) ? s.plan.amount - psReceived(s) : 0)
export const psShortfall = (s: PlanState) => (isRefund(s.plan) && s.plan.closed !== null && !s.plan.done ? Math.max(0, s.plan.amount - psReceived(s)) : 0)
export function psStatus(s: PlanState, today: D): PlanStatus {
  if (s.plan.closed !== null && !s.plan.done) return 'closed short'
  if (s.plan.done) return 'done'
  if (psPartial(s)) return 'partly received'
  if (s.txs.length > 0) return 'matched'
  if (isBefore(s.plan.date, today)) return 'overdue'
  return 'open'
}

/** booking that fulfils a plan: same direction, amount within ±15 % (at least 5 €), from three weeks before its date to 30 days after. */
export function fits(p: Planned, t: Tx, origin: Tx | null = null): boolean {
  if (p.skip.includes(t.id) || t.id === p.origin || t.amount < 0 !== p.amount < 0) return false
  if (p.account !== '' && t.account !== p.account) return false
  if (Math.abs(Math.abs(t.amount) - Math.abs(p.amount)) > Math.max(500, Math.trunc((Math.abs(p.amount) * 15) / 100))) return false
  if (isRefund(p)) {
    if (isBefore(t.date, origin?.date ?? p.start) || isAfter(t.date, plusDays(p.date, 60))) return false
  } else if (isBefore(t.date, maxD(minusDays(p.start, 7), minusDays(p.date, 21))) || isAfter(t.date, plusDays(p.date, 30))) return false
  return hintFits(p, t)
}

function hintFits(p: Planned, t: Tx): boolean {
  if (p.hint.trim() === '') return true
  const h = Text.fold(p.hint.trim())
  return Text.fold(Keys.display(t) + ' ' + t.counterparty + ' ' + t.purpose).includes(h)
}

/** Bookings matched by hand first; then each open plan gets the fitting booking closest to its date. A booking serves one plan only. */
export function matchPlans(plans: Planned[], txs: Tx[], all: Tx[] = txs): PlanState[] {
  const byId = new Map<string, Tx>()
  for (const t of all) byId.set(t.id, t)
  for (const t of txs) byId.set(t.id, t)
  const used = new Set<string>()
  for (const p of plans) { p.matched.forEach((m) => used.add(m)); if (p.origin !== '') used.add(p.origin) }
  const out = new Map<string, Tx[]>()
  for (const p of plans) if (p.matched.length > 0) out.set(p.id, p.matched.map((id) => byId.get(id)).filter((x): x is Tx => !!x))
  const todo = plans.filter((p) => !p.done && p.closed === null && p.matched.length === 0).map((p, i) => [p, i] as const)
    .sort((a, b) => (a[0].date < b[0].date ? -1 : a[0].date > b[0].date ? 1 : a[1] - b[1])).map((x) => x[0])
  for (const p of todo) {
    const origin = byId.get(p.origin) ?? null
    let best: Tx | null = null, bd = Infinity
    for (const t of txs) {
      if (used.has(t.id) || !fits(p, t, origin)) continue
      const dd = Math.abs(daysBetween(t.date, p.date))
      if (dd < bd) { bd = dd; best = t }
    }
    if (best) { used.add(best.id); out.set(p.id, [best]) }
  }
  return plans.map((p) => ({ plan: p, txs: out.get(p.id) ?? [] }))
}

/** suggestions to match by hand: same direction, amount within 5 % of what is still expected, 60 days before to 90 days after */
export function candidates(ps: PlanState, txs: Tx[], used: Set<string>): Tx[] {
  const p = ps.plan
  const want = Math.abs(psOpen(ps) && psRemaining(ps) !== 0 ? psRemaining(ps) : p.amount)
  return txs.filter((t) => !used.has(t.id) && t.id !== p.origin && !p.matched.includes(t.id) && t.amount < 0 === p.amount < 0 &&
    (p.account === '' || t.account === p.account) && Math.abs(Math.abs(t.amount) - want) * 100 <= want * 5 &&
    !isBefore(t.date, minusDays(p.date, 60)) && !isAfter(t.date, plusDays(p.date, 90)))
    .map((t, i) => [t, i] as const)
    .sort((a, b) => Math.abs(Math.abs(a[0].amount) - want) - Math.abs(Math.abs(b[0].amount) - want) ||
      Math.abs(daysBetween(a[0].date, p.date)) - Math.abs(daysBetween(b[0].date, p.date)) || a[1] - b[1]).map((x) => x[0])
}

/** How much of each booking counts (signed): an outlay with money expected back counts only the part that does not come back. */
export function countedAmounts(states: PlanState[], byId: Map<string, Tx>): Map<string, number> {
  const out = new Map<string, number>()
  for (const ps of states) {
    const p = ps.plan
    if (!isRefund(p)) continue
    const o = byId.get(p.origin)
    if (!o) continue
    out.set(o.id, (out.get(o.id) ?? o.amount) + p.amount)
    for (const t of ps.txs) out.set(t.id, 0)
  }
  return out
}

/** The old "reimbursable" treatment as refunds. */
export function fromReimbursable(txs: Tx[], isReimbursable: (t: Tx) => boolean, name: (t: Tx) => string, category: (t: Tx) => string): Planned[] {
  const flagged = txs.filter(isReimbursable).sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0))
  const plans = flagged.filter((t) => t.amount < 0).map((t) => planned({ id: 'rf:' + t.id, name: name(t), amount: -t.amount, date: plusDays(t.date, 30), start: t.date, origin: t.id, category: category(t) }))
  const left = new Map(plans.map((p) => [p.id, p.amount]))
  for (const t of flagged.filter((x) => x.amount > 0)) {
    const i = plans.findIndex((p) => (left.get(p.id) ?? 0) > 0 && !isAfter(p.start, t.date))
    if (i < 0) continue
    plans[i] = { ...plans[i], matched: [...plans[i].matched, t.id] }
    left.set(plans[i].id, left.get(plans[i].id)! - t.amount)
  }
  return plans
}
