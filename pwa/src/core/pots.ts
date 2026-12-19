import { type D, isAfter, isBefore, plusDays, plusMonths } from './dates'

/**
 * Pots ("Töpfe"): money saved up for something, out of the Spielraum. A pot has a name, optionally a goal
 * (amount and date) and its own category: bookings in it are paid from the pot (not from the Spielraum).
 *
 * - Deposits: each cycle a deposit counts in the Spielraum like spending. With a date it is automatic
 *   (what is still missing, spread over the cycles left), and it can be changed for single cycles; without
 *   a date it is the fixed [monthly] amount. After the date a pot below zero is paid back automatically
 *   over 3 cycles. Finished cycles keep their deposit ([dep], written when a cycle ends).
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
}

export const POT_PREFIX = 'pot:'
export const potKey = (id: string) => POT_PREFIX + id
export function potValue(p: Pot): string {
  return JSON.stringify({ name: p.name, cat: p.cat, goal: p.goal, date: p.date, monthly: p.monthly, created: p.created, closed: p.closed, initial: p.initial, dep: p.dep, adds: p.adds, outs: p.outs })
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
      })
    } catch { /* ignore a damaged entry */ }
  }
  return out.sort((a, b) => (a.closed !== null) !== (b.closed !== null) ? (a.closed ? 1 : -1) : (a.date ?? '9999') < (b.date ?? '9999') ? -1 : 1)
}

/** cycles from the running one (starting [cycleStart]) to the one holding [date]: 0 = this one (monthly cycles) */
export function cyclesUntil(cycleStart: D, date: D): number {
  let k = 0
  while (k < 240 && !isAfter(plusMonths(cycleStart, k + 1), date)) k++
  return k
}

const euros = (c: number) => Math.ceil(c / 100) * 100
export const REPAY_CYCLES = 3

/** the automatic deposit of a cycle starting [start], with [before] in the pot (before this cycle's deposit) */
export function autoDeposit(p: Pot, before: number, start: D): number {
  if (p.closed !== null && isAfter(start, p.closed)) return 0
  if (p.date === null || p.goal === null) return p.monthly ?? 0
  if (!isBefore(p.date, start)) {
    const n = cyclesUntil(start, p.date) + 1
    return euros(Math.max(0, p.goal - before) / n)
  }
  // after the goal: a pot below zero is paid back over REPAY_CYCLES cycles
  if (before >= 0) return 0
  // k-th cycle after the one holding the date (1, 2, 3 …)
  const k = 1 + cyclesUntil(p.date, plusDays(start, -1))
  return euros(-before / Math.max(1, REPAY_CYCLES - (k - 1)))
}

export interface Cyc { start: D; end: D }
export interface PotRow {
  start: D; end: D
  deposit: number
  /** the deposit was set by hand (or kept), not automatic */
  fixed: boolean
  adds: number
  /** paid from the pot (positive) */
  spent: number
  outs: number
  /** in the pot at the end of the cycle */
  balance: number
}

/**
 * The pot cycle by cycle, oldest first, from the cycle it was created in up to the running one (the last
 * of [cycles]). [spentIn]: what was paid from the pot in a cycle (positive cents).
 */
export function potTimeline(p: Pot, cycles: Cyc[], spentIn: (c: Cyc) => number): PotRow[] {
  const mine = cycles.filter((c) => !isBefore(c.end, p.created) && (p.closed === null || !isAfter(c.start, p.closed)))
  let bal = p.initial
  return mine.map((c) => {
    const inC = (d: D) => !isBefore(d, c.start) && !isAfter(d, c.end)
    const fixed = c.start in p.dep
    const deposit = fixed ? p.dep[c.start] : autoDeposit(p, bal, c.start)
    const adds = p.adds.filter((a) => inC(a.date)).reduce((s, a) => s + a.amount, 0)
    const outs = p.outs.filter((a) => inC(a.date)).reduce((s, a) => s + a.amount, 0)
    const spent = spentIn(c)
    bal = bal + deposit + adds - outs - spent
    return { start: c.start, end: c.end, deposit, fixed, adds, spent, outs, balance: bal }
  })
}

/** what the pot does to the running cycle's Spielraum */
export interface PotEffect {
  /** deposits and money put in from the Spielraum: out of the Spielraum (positive) */
  deposits: number
  /** booking id → part of it put into a pot (kept out of the Spielraum) */
  aside: Record<string, number>
  /** taken out into the Spielraum (positive) */
  release: number
}
export function potEffect(pots: Pot[], rows: Map<string, PotRow[]>, cycle: Cyc): PotEffect {
  const e: PotEffect = { deposits: 0, aside: {}, release: 0 }
  for (const p of pots) {
    const now = rows.get(p.id)?.find((r) => r.start === cycle.start)
    if (now) e.deposits += now.deposit
    for (const a of p.adds) {
      if (isBefore(a.date, cycle.start) || isAfter(a.date, cycle.end)) continue
      if (a.tx) e.aside[a.tx] = (e.aside[a.tx] ?? 0) + a.amount; else e.deposits += a.amount
    }
    for (const o of p.outs) if (!isBefore(o.date, cycle.start) && !isAfter(o.date, cycle.end)) e.release += o.amount
  }
  return e
}

/** look ahead: the pot at the end of each coming cycle up to its date (with automatic deposits) */
export function potAhead(p: Pot, nowBalance: number, cycleStart: D, upTo = 24): { start: D; balance: number; goal: boolean }[] {
  if (p.date === null || p.goal === null || isBefore(p.date, cycleStart)) return []
  const n = Math.min(upTo, cyclesUntil(cycleStart, p.date))
  const out: { start: D; balance: number; goal: boolean }[] = []
  let bal = nowBalance
  for (let k = 1; k <= n; k++) {
    const start = plusMonths(cycleStart, k)
    bal += autoDeposit(p, bal, start)
    out.push({ start, balance: bal, goal: k === n })
  }
  return out
}
