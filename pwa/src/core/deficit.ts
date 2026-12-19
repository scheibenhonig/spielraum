import type { D } from './dates'
import { Carry } from './carry'
import { type Cycle, History } from './cycle'
import { type Forecast, type ForecastInput, computeForecast } from './forecast'
import type { Tx } from './model'

/** A cycle's result: what came in against what was spent (transfers, money put aside and money expected back are left out). */
export interface CycleNet { cycle: Cycle; income: number; spending: number; net: number; running: boolean }

export const netOf = (fc: Forecast) => ({ income: fc.moneyIn, spending: -(fc.fixedPaid + fc.variableSpent + fc.plannedPaid) })

/** The results of the cycles since [from] (oldest first), complete cycles first, the running one last. */
export function cycleNets(base: Omit<ForecastInput, 'today' | 'cycle' | 'budgets' | 'carries' | 'skipped' | 'release' | 'repay'>, current: Cycle, day: number, from: D, dataEnd: D | null,
  /** what pots took out of a cycle (deposits etc., positive): saving counts as spending, paying from a pot not */ potsIn: (c: Cycle) => number = () => 0): CycleNet[] {
  const txs: Tx[] = base.txs
  const first = txs.reduce<D | null>((m, t) => (m === null || t.date < m ? t.date : m), null)
  const out: CycleNet[] = []
  if (first === null) return out
  const past = History.cycles(current, txs, day, 24).filter((c) => c.end >= from && c.start >= first.slice(0, 8) + '01' && (dataEnd === null || c.end <= dataEnd))
  for (const c of past) {
    const fc = computeForecast({ ...base, today: c.end, cycle: c, budgets: {} })
    const n = netOf(fc), sp = n.spending + potsIn(c)
    out.push({ cycle: c, income: n.income, spending: sp, net: n.income - sp, running: false })
  }
  const fc = computeForecast({ ...base, today: current.end, cycle: current, budgets: {} })
  const n = netOf(fc), sp = n.spending + potsIn(current)
  out.push({ cycle: current, income: n.income, spending: sp, net: n.income - sp, running: true })
  return out
}

/** cumulative result of the complete cycles (running one excluded) */
export function cumulative(nets: CycleNet[]): number { return nets.filter((n) => !n.running).reduce((s, n) => s + n.net, 0) }
/** sum of the deficit cycles only (positive cents) */
export function deficitMonths(nets: CycleNet[]): number { return nets.filter((n) => !n.running && n.net < 0).reduce((s, n) => s - n.net, 0) }

/** Paying the deficit back over the next cycles ("abstottern"): like a carry-over of the whole deficit. Stored as setting "deficit:<id>". */
export interface DeficitPlan { id: string; name: string; /** total to pay back (positive cents) */ amount: number; /** first cycle that pays (its start) */ from: D; cycles: number }
export const DEFICIT_PREFIX = 'deficit:'
export const deficitValue = (p: DeficitPlan) => JSON.stringify({ name: p.name, amount: p.amount, from: p.from, cycles: p.cycles })
export function parseDeficitPlans(settings: Record<string, string>): DeficitPlan[] {
  const out: DeficitPlan[] = []
  for (const [k, v] of Object.entries(settings)) {
    if (!k.startsWith(DEFICIT_PREFIX)) continue
    try {
      const o = JSON.parse(v)
      if (typeof o.amount !== 'number' || o.amount <= 0 || typeof o.from !== 'string') continue
      out.push({ id: k.slice(DEFICIT_PREFIX.length), name: String(o.name ?? 'Deficit'), amount: o.amount, from: o.from, cycles: Math.min(24, Math.max(1, Math.round(o.cycles ?? 1))) })
    } catch { /* ignore */ }
  }
  return out.sort((a, b) => (a.from < b.from ? -1 : 1))
}

/** The repayment due in the current cycle (negative): [startsNewestFirst] = starts of [current, previous, …] */
export function repaymentNow(plans: DeficitPlan[], startsNewestFirst: D[]): number {
  let sum = 0
  for (const p of plans) {
    const j = startsNewestFirst.findIndex((d) => Math.abs(daysBetweenStr(d, p.from)) <= 7)
    if (j < 0) continue
    sum -= Carry.share({ category: '', from: p.from, amount: p.amount, cycles: p.cycles }, j + 1)
  }
  return sum
}
const daysBetweenStr = (a: D, b: D) => Math.round((Date.UTC(+b.slice(0, 4), +b.slice(5, 7) - 1, +b.slice(8, 10)) - Date.UTC(+a.slice(0, 4), +a.slice(5, 7) - 1, +a.slice(8, 10))) / 86400000)

/** how much of a plan is paid back so far (cycles with a share up to the current one), and what is left */
export function repaidSoFar(p: DeficitPlan, startsNewestFirst: D[]): number {
  const j = startsNewestFirst.findIndex((d) => Math.abs(daysBetweenStr(d, p.from)) <= 7)
  if (j < 0) return 0
  let s = 0
  for (let k = 1; k <= Math.min(j + 1, p.cycles); k++) s += Carry.share({ category: '', from: p.from, amount: p.amount, cycles: p.cycles }, k)
  return s
}

/** ideas to save: the biggest variable categories with what a cut of [pct] % would bring per month */
export interface SavingIdea { category: string; avg: number; budget: number | null; cutPct: number; saves: number }
export function savingIdeas(avg: Record<string, number>, budgets: Record<string, number>, fixedCats: Set<string>, pct = 10, n = 6): SavingIdea[] {
  return Object.entries(avg).filter(([c, v]) => v >= 3000 && !fixedCats.has(c)).sort((a, b) => b[1] - a[1]).slice(0, n)
    .map(([c, v]) => ({ category: c, avg: v, budget: budgets[c] ?? null, cutPct: pct, saves: Math.round((v * pct) / 100) }))
}
