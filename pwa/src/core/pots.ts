import { type D, daysBetween, isAfter, isBefore, plusMonths } from './dates'
import type { Tx } from './model'
import { type Planned, savedBy } from './planned'

/**
 * Goals of a pot (a budget of kind "pot"): planned spending with an amount and a date, e.g. "Holiday,
 * July 2027, 2,000 €". The pot's deposit is the budget amount per cycle, its balance the carried amount
 * (core/carry.ts). A goal can take bookings of further categories within a time window into the pot.
 * Stored as settings `potgoal:<pot category>:<id>` = JSON, so backups and sync carry them.
 */
export interface Goal {
  id: string
  /** the pot (its category) */
  cat: string
  name: string
  /** positive cents */
  amount: number
  date: D
  /** further categories whose bookings in [from]..[to] go to the pot */
  cats: string[]
  from: D | null
  to: D | null
}

export const GOAL_PREFIX = 'potgoal:'
export const goalKey = (g: Pick<Goal, 'cat' | 'id'>) => `${GOAL_PREFIX}${g.cat}:${g.id}`
export const goalValue = (g: Goal) => JSON.stringify({ name: g.name, amount: g.amount, date: g.date, cats: g.cats, from: g.from, to: g.to })

export function parseGoals(settings: Record<string, string>): Goal[] {
  const out: Goal[] = []
  for (const [k, v] of Object.entries(settings)) {
    if (!k.startsWith(GOAL_PREFIX)) continue
    const rest = k.slice(GOAL_PREFIX.length), i = rest.lastIndexOf(':')
    if (i <= 0) continue
    try {
      const o = JSON.parse(v)
      if (typeof o.name !== 'string' || !Number.isInteger(o.amount) || !/^\d{4}-\d{2}-\d{2}$/.test(o.date)) continue
      out.push({ id: rest.slice(i + 1), cat: rest.slice(0, i), name: o.name, amount: o.amount, date: o.date, cats: Array.isArray(o.cats) ? o.cats.filter((c: unknown) => typeof c === 'string') : [], from: o.from ?? null, to: o.to ?? null })
    } catch { /* ignore a broken entry */ }
  }
  return out.sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0))
}

/** the window in which a goal takes bookings of its further categories (default: the goal's month) */
export function goalWindow(g: Goal): [D, D] {
  const from = g.from ?? `${g.date.slice(0, 8)}01`
  const to = g.to ?? plusMonths(from, 1).slice(0, 8) + '01'
  return [from, g.to ?? (isAfter(to, from) ? daysBefore(to) : to)]
}
const daysBefore = (d: D): D => { const x = new Date(d + 'T00:00:00Z'); x.setUTCDate(x.getUTCDate() - 1); return x.toISOString().slice(0, 10) }

/** category with the goals applied: a booking of a goal's further category in its window goes to the pot (not if chosen by hand) */
export function withGoals(goals: Goal[], base: (t: Tx) => string): (t: Tx) => string {
  const active = goals.filter((g) => g.cats.length > 0).map((g) => ({ g, w: goalWindow(g) }))
  if (!active.length) return base
  return (t: Tx) => {
    const c = base(t)
    if (t.categoryOverride !== null) return c
    for (const { g, w } of active) if (g.cats.includes(c) && !isBefore(t.date, w[0]) && !isAfter(t.date, w[1])) return g.cat
    return c
  }
}

/** number of cycles from the running one ([cycleStart]) to the one holding [date]: 0 = this cycle (monthly cycles) */
export function cyclesUntil(cycleStart: D, date: D): number {
  let k = 0
  while (k < 120 && !isAfter(plusMonths(cycleStart, k + 1), date)) k++
  return k
}

export interface GoalPlan {
  /** per goal: pot when it is due (after its deposits, before its spending), and the shortfall */
  goals: { goal: Goal; k: number; potThen: number; short: number }[]
  /** deposit per cycle that reaches every goal (≥ the current one), null if nothing is short */
  needed: number | null
  /** the pot after each coming cycle (k = 0 is the running one), goals taken out in their cycle */
  path: { k: number; start: D; pot: number; goal: Goal | null }[]
}

/**
 * Looking ahead: [potNow] is in the pot now (with this cycle's deposit, minus what was spent), each next
 * cycle adds [deposit], each goal takes its amount in its cycle.
 */
export function planGoals(goals: Goal[], potNow: number, deposit: number, cycleStart: D, today: D): GoalPlan {
  const open = goals.filter((g) => !isBefore(g.date, today) || cyclesUntil(cycleStart, g.date) >= 0).filter((g) => !isBefore(g.date, cycleStart))
  const ks = open.map((g) => cyclesUntil(cycleStart, g.date))
  const last = Math.max(0, ...ks)
  let need = 0
  const out: GoalPlan['goals'] = []
  let due = 0
  open.forEach((g, i) => {
    const k = ks[i]
    due += g.amount
    const potThen = potNow + deposit * k - (due - g.amount)
    out.push({ goal: g, k, potThen, short: Math.max(0, g.amount - potThen) })
    if (k > 0) need = Math.max(need, Math.ceil((due - potNow) / k))
  })
  const path: GoalPlan['path'] = []
  let pot = potNow
  for (let k = 0; k <= Math.min(last + 1, 36); k++) {
    if (k > 0) pot += deposit
    const g = open.find((x, i) => ks[i] === k) ?? null
    pot -= open.filter((x, i) => ks[i] === k).reduce((a, x) => a + x.amount, 0)
    path.push({ k, start: plusMonths(cycleStart, k), pot, goal: g })
  }
  return { goals: out, needed: out.some((g) => g.short > 0) && need > deposit ? need : null, path }
}

/** a goal is over when its date is before the running cycle (then the pot can end) */
export const goalsOver = (goals: Goal[], cycleStart: D) => goals.length > 0 && goals.every((g) => isBefore(g.date, cycleStart))

/**
 * Migration: a planned payment that is saved up for ("Dafür ansparen") becomes a pot with one goal.
 * Returns what to write; the caller creates the category, budget, settings, moves the matched bookings and
 * removes the plan. [prevStart]: start of the last finished cycle (the saved part is carried from it).
 */
export function potFromPlan(p: Planned, catId: string, cycleStart: D, prevStart: D) {
  const total = Math.abs(p.amount)
  const days = Math.max(1, daysBetween(p.start, p.date) + 1)
  const deposit = Math.max(100, Math.round((total * 30.44) / days))
  const saved = savedBy(p, daysBefore(cycleStart))
  const goal: Goal = { id: 'g1', cat: catId, name: p.name, amount: total, date: p.date, cats: [], from: null, to: null }
  return { deposit, saved, goal, prevStart }
}
