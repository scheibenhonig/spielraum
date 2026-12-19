import { type D, isAfter, isBefore, plusMonths } from './dates'

/**
 * Pots ("Töpfe"): money saved up for something, out of the Spielraum. A pot has a name, optionally a goal
 * (amount and date) and its own category: bookings in it are paid from the pot (not from the Spielraum).
 *
 * - Deposits: each cycle a deposit counts in the Spielraum like spending. With a goal and a date it is
 *   automatic: what is still missing of the goal (goal − everything put in so far), spread over the cycles
 *   up to the date; it can be changed for single cycles. Without a date it is the fixed [monthly] amount.
 *   Finished cycles keep their deposit ([dep], written when a cycle ends).
 * - Paying from a pot: up to its date a pot may advance money (go below zero), but never more than its
 *   goal; after the date (and without a goal) it pays only what is in it. What goes beyond ("more than
 *   in the pot") counts in the Spielraum of its cycle.
 * - [adds]: money put in once — from a booking (part of an income, "put aside") or from the Spielraum.
 * - [outs]: money taken out into the Spielraum of its cycle.
 * - [initial]: what was in it when it was created by a migration (already out of the Spielraum then).
 * Stored as settings `pot:<id>` = JSON, so backups and sync carry them.
 */
export interface Pot {
  id: string
  name: string
  /** its category (own one, or an existing category for a migrated budget) */
  cat: string
  /** goal: amount (positive cents) and date; both null = no goal */
  goal: number | null
  date: D | null
  /** deposit per cycle without a date (positive cents) */
  monthly: number | null
  created: D
  closed: D | null
  initial: number
  /** deposit per cycle start: changed by hand, or kept when the cycle ended */
  dep: Record<D, number>
  adds: { date: D; amount: number; tx: string }[]
  outs: { date: D; amount: number }[]
  /** a pot that makes up a budget overrun: it advanced [advance] in its first cycle (for budget [from]) and
   * closes by itself once paid back */
  advance?: number
  from?: string
  /** a balancing pot: the amount the user confirmed; it follows the overrun down, never above this */
  cap?: number
}

export const POT_PREFIX = 'pot:'
export const potKey = (id: string) => POT_PREFIX + id
export function potValue(p: Pot): string {
  return JSON.stringify({ name: p.name, cat: p.cat, goal: p.goal, date: p.date, monthly: p.monthly, created: p.created, closed: p.closed, initial: p.initial, dep: p.dep, adds: p.adds, outs: p.outs, ...(p.from !== undefined ? { advance: p.advance ?? 0, from: p.from, cap: p.cap ?? p.advance ?? 0 } : {}) })
}
const isD = (x: unknown): x is D => typeof x === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(x)
const num = (x: unknown): number | null => (typeof x === 'number' && Number.isFinite(x) ? Math.round(x) : null)

export function parsePots(settings: Record<string, string>): Pot[] {
  const out: Pot[] = []
  for (const [k, v] of Object.entries(settings)) {
    if (!k.startsWith(POT_PREFIX)) continue
    try {
      const o = JSON.parse(v)
      if (typeof o.name !== 'string' || typeof o.cat !== 'string' || !isD(o.created)) continue
      const dep: Record<D, number> = {}
      for (const [d, a] of Object.entries(o.dep ?? {})) if (isD(d) && num(a) !== null) dep[d] = num(a)!
      out.push({
        id: k.slice(POT_PREFIX.length), name: o.name, cat: o.cat, goal: num(o.goal), date: isD(o.date) ? o.date : null, monthly: num(o.monthly),
        created: o.created, closed: isD(o.closed) ? o.closed : null, initial: num(o.initial) ?? 0, dep,
        adds: (Array.isArray(o.adds) ? o.adds : []).filter((a: any) => isD(a?.date) && num(a?.amount) !== null).map((a: any) => ({ date: a.date, amount: num(a.amount)!, tx: String(a.tx ?? '') })),
        outs: (Array.isArray(o.outs) ? o.outs : []).filter((a: any) => isD(a?.date) && num(a?.amount) !== null).map((a: any) => ({ date: a.date, amount: num(a.amount)! })),
        ...(typeof o.from === 'string' ? { advance: num(o.advance) ?? 0, from: o.from, cap: num(o.cap) ?? num(o.advance) ?? 0 } : {}),
      })
    } catch { /* ignore a damaged entry */ }
  }
  // open before closed, then by date (none last), name and id: the same order as core/Pots.kt
  const cmp = (x: string, y: string) => (x < y ? -1 : x > y ? 1 : 0)
  return out.sort((a, b) => Number(a.closed !== null) - Number(b.closed !== null) || cmp(a.date ?? '9999', b.date ?? '9999') || cmp(a.name, b.name) || cmp(a.id, b.id))
}

/** cycles from the running one (starting [cycleStart]) to the one holding [date]: 0 = this one (monthly cycles) */
export function cyclesUntil(cycleStart: D, date: D): number {
  let k = 0
  while (k < 240 && !isAfter(plusMonths(cycleStart, k + 1), date)) k++
  return k
}

const euros = (c: number) => Math.ceil(c / 100) * 100

/** the automatic deposit of a cycle starting [start], with [funded] put in so far (before this cycle) */
export function autoDeposit(p: Pot, funded: number, start: D): number {
  if (p.closed !== null && isAfter(start, p.closed)) return 0
  if (p.date === null) return p.goal !== null ? Math.max(0, Math.min(p.monthly ?? 0, p.goal - funded)) : p.monthly ?? 0
  if (p.goal === null || isBefore(p.date, start)) return 0
  const missing = Math.max(0, p.goal - funded)
  const n = cyclesUntil(start, p.date) + 1
  // whole euros per cycle, the last one exactly what is left (never more than is missing)
  return n <= 1 ? missing : Math.min(missing, euros(missing / n))
}

export interface Cyc { start: D; end: D }
export interface PotRow {
  start: D; end: D
  deposit: number
  /** the deposit was set by hand (or kept), not automatic */
  fixed: boolean
  adds: number
  outs: number
  /** spent in the pot's category (positive) */
  spent: number
  /** the part of it that was more than the pot could pay: counts in the Spielraum */
  overflow: number
  /** put in so far, after this cycle */
  funded: number
  /** in the pot at the end of the cycle (below zero: advanced) */
  balance: number
}

/**
 * The pot cycle by cycle, oldest first, from the cycle it was created in up to the running one (the last
 * of [cycles]). [spentIn]: what was spent in the pot's category in a cycle (positive cents).
 */
export function potTimeline(p: Pot, cycles: Cyc[], spentIn: (c: Cyc) => number): PotRow[] {
  const mine = cycles.filter((c) => !isBefore(c.end, p.created) && (p.closed === null || !isAfter(c.start, p.closed)))
  let funded = p.initial, covered = 0
  return mine.map((c, i) => {
    const inC = (d: D) => !isBefore(d, c.start) && !isAfter(d, c.end)
    const fixed = c.start in p.dep
    const deposit = fixed ? p.dep[c.start] : autoDeposit(p, funded, c.start)
    const adds = p.adds.filter((a) => inC(a.date)).reduce((s, a) => s + a.amount, 0)
    const outs = p.outs.filter((a) => inC(a.date)).reduce((s, a) => s + a.amount, 0)
    funded += deposit + adds - outs
    // a balancing pot paid the budget overrun in its first cycle
    const spent = spentIn(c) + (i === 0 && p.advance ? p.advance : 0)
    // how much the pot can pay in total: up to the goal while it is still being filled, else what is in it
    const canAdvance = p.goal !== null && p.date !== null && !isBefore(p.date, c.start)
    const limit = canAdvance ? Math.max(p.goal!, funded) : funded
    const pay = Math.max(0, Math.min(spent, limit - covered))
    covered += pay
    return { start: c.start, end: c.end, deposit, fixed, adds, outs, spent, overflow: Math.max(0, spent - pay), funded, balance: funded - covered }
  })
}

/** what the pots do to the running cycle's Spielraum */
export interface PotEffect {
  /** deposits and money put in from the Spielraum: out of the Spielraum (positive) */
  deposits: number
  /** spent beyond what the pots could pay: in the Spielraum (positive) */
  overflow: number
  /** booking id → part of it put into a pot (kept out of the Spielraum) */
  aside: Record<string, number>
  /** taken out into the Spielraum, or a budget overrun a balancing pot pays this cycle (positive) */
  release: number
}
/** what [p] gives back into the Spielraum of [cycle]: money taken out, or the overrun a balancing pot pays (core/Pots.kt releaseIn) */
export function potReleaseIn(p: Pot, cycle: Cyc): number {
  const inC = (d: D) => !isBefore(d, cycle.start) && !isAfter(d, cycle.end)
  // a balancing pot relieves the cycle of its overrun (a deficit pot, [from] '', makes up a past result: no relief)
  let r = p.advance && p.from && inC(p.created) ? p.advance : 0
  for (const o of p.outs) if (inC(o.date)) r += o.amount
  return r
}
export function potEffect(pots: Pot[], rows: Map<string, PotRow[]>, cycle: Cyc): PotEffect {
  const e: PotEffect = { deposits: 0, overflow: 0, aside: {}, release: 0 }
  for (const p of pots) {
    const now = rows.get(p.id)?.find((r) => r.start === cycle.start)
    if (now) { e.deposits += now.deposit; e.overflow += now.overflow }
    e.release += potReleaseIn(p, cycle)
    for (const a of p.adds) {
      if (isBefore(a.date, cycle.start) || isAfter(a.date, cycle.end)) continue
      if (a.tx) e.aside[a.tx] = (e.aside[a.tx] ?? 0) + a.amount; else e.deposits += a.amount
    }
  }
  return e
}

/** look ahead: the pot at the end of each coming cycle up to its date (automatic deposits, nothing more spent) */
export function potAhead(p: Pot, now: { funded: number; balance: number }, cycleStart: D, upTo = 24): { start: D; balance: number; goal: boolean }[] {
  if (p.date === null || p.goal === null || isBefore(p.date, cycleStart)) return []
  const n = Math.min(upTo, cyclesUntil(cycleStart, p.date))
  const out: { start: D; balance: number; goal: boolean }[] = []
  let funded = now.funded, bal = now.balance
  for (let k = 1; k <= n; k++) {
    const start = plusMonths(cycleStart, k)
    const d = autoDeposit(p, funded, start)
    funded += d; bal += d
    out.push({ start, balance: bal, goal: k === n })
  }
  return out
}

/** months it takes to reach [goal] from [funded] with [monthly] per cycle (null: never) */
export function monthsToGoal(goal: number, funded: number, monthly: number): number | null {
  if (funded >= goal) return 0
  if (monthly <= 0) return null
  return Math.ceil((goal - funded) / monthly)
}

/** automatic deposit for a goal by [date], from the running cycle on (what the wizard shows) */
export const perCycleFor = (goal: number, cycleStart: D, date: D) => { const n = cyclesUntil(cycleStart, date) + 1; return n <= 1 ? goal : Math.ceil(goal / n / 100) * 100 }

/** a balancing pot is done when it is paid back (it closes by itself) */
export const balancingDone = (p: Pot, rows: PotRow[]) => p.from !== undefined && p.advance !== undefined && (p.advance === 0 || (rows.length > 1 && rows[rows.length - 1].funded >= (p.goal ?? 0) && rows[rows.length - 1].balance >= 0))

/** what the pots took out of the Spielraum in cycle [start] for the year result: deposits, money put in and
 * spending beyond the pot, minus money taken out — regular pots only (a balancing or deficit pot only
 * moves an overrun or a deficit that the year result already shows) */
export function potsSpendingIn(pots: Pot[], rows: Map<string, PotRow[]>, start: D): number {
  let s = 0
  for (const p of pots) {
    if (p.from !== undefined) continue
    const r = rows.get(p.id)?.find((x) => x.start === start)
    if (r) s += r.deposit + r.adds - r.outs + r.overflow
  }
  return s
}
