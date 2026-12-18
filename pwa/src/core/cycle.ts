import { type D, MIN_DATE, atDay, daysBetween, isAfter, isBefore, lengthOfMonth, minusDays, minusMonths, plusMonthsYM, plusDays, withDayOfMonth, ymOf, lengthOfYM } from './dates'
import { matches } from './recurring'
import { type Account, type RecItem, type Tx, effAmount, period, stepPeriod } from './model'
import { CASH, MANUAL_PREFIX } from './manual'
import type { Treat } from './model'

export type CycleMode = 'SALARY' | 'CALENDAR' | 'DAY'
export const CYCLE_LABEL: Record<CycleMode, string> = { SALARY: 'Salary to salary', CALENDAR: 'Calendar month', DAY: 'Fixed start day' }

export interface Cycle { start: D; end: D; mode: CycleMode; salary: RecItem | null }
export const cycleDays = (c: Cycle) => daysBetween(c.start, c.end) + 1

/** smallest monthly income that is taken as the main income automatically */
export const MIN_SALARY = 100_000

export const Cycles = {
  /** the item chosen by the user, else the largest confirmed monthly income of at least 1 000 € */
  mainIncome(recs: RecItem[], mainId: string | null): RecItem | null {
    if (mainId) { const m = recs.find((r) => r.id === mainId && r.sign > 0 && r.status !== 'REJECTED'); if (m) return m }
    let best: RecItem | null = null
    for (const r of recs) if (r.sign > 0 && r.status === 'CONFIRMED' && r.period === 'MONTHLY' && effAmount(r) >= MIN_SALARY && (best === null || effAmount(r) > effAmount(best))) best = r
    return best
  },
  calendar(today: D): Cycle { return { start: withDayOfMonth(today, 1), end: withDayOfMonth(today, lengthOfMonth(today)), mode: 'CALENDAR', salary: null } },
  fixedDay(today: D, day: number): Cycle {
    const startIn = (ym: string) => atDay(ym, Math.min(Math.min(31, Math.max(1, day)), lengthOfYM(ym)))
    let ym = ymOf(today)
    let s = startIn(ym)
    if (isAfter(s, today)) { ym = plusMonthsYM(ym, -1); s = startIn(ym) }
    return { start: s, end: minusDays(startIn(plusMonthsYM(ym, 1)), 1), mode: 'DAY', salary: null }
  },
  /** Starts at the latest main-income booking; if the next one is already due the new cycle starts at its expected date. */
  salary(today: D, main: RecItem, txs: Tx[]): Cycle {
    let booked: D | null = null
    for (const t of txs) if (!isAfter(t.date, today) && matches(t, main) && (booked === null || t.date > booked)) booked = t.date
    const cands = [booked, !isAfter(main.lastDate, today) ? main.lastDate : null].filter((x): x is D => x !== null)
    if (cands.length === 0) return Cycles.calendar(today)
    const last = cands.reduce((a, b) => (a > b ? a : b))
    const per = period(main.period)
    let k = 0
    while (!isAfter(stepPeriod(per, last, k + 1), today)) k++
    return { start: stepPeriod(per, last, k), end: minusDays(stepPeriod(per, last, k + 1), 1), mode: 'SALARY', salary: main }
  },
  current(today: D, mode: CycleMode, day: number, recs: RecItem[], txs: Tx[], mainId: string | null): Cycle {
    if (mode === 'CALENDAR') return Cycles.calendar(today)
    if (mode === 'DAY') return Cycles.fixedDay(today, day)
    const m = Cycles.mainIncome(recs, mainId)
    return m ? Cycles.salary(today, m, txs) : Cycles.calendar(today)
  },
}

/** One bank the data comes from (all Revolut accounts are one source, a Volksbank's accounts another, Trade Republic a third). */
export interface Source { id: string; name: string; accounts: Account[]; asOf: D | null }

export const Sources = {
  id(a: Account): string {
    if (a.id.startsWith('revolut:')) return 'revolut'
    if (a.id.startsWith('traderepublic:')) return 'traderepublic'
    if (a.iban.length >= 12 && a.iban.startsWith('DE')) return 'blz:' + a.iban.slice(4, 12)
    return a.id
  },
  /** asOf: newest booking, imported balance date or import day of any of its accounts */
  all(accounts: Account[], txs: Tx[]): Source[] {
    const newest = new Map<string, D>()
    for (const t of txs) { if (t.id.startsWith(MANUAL_PREFIX)) continue; const d = newest.get(t.account); if (d === undefined || t.date > d) newest.set(t.account, t.date) }
    const groups = new Map<string, Account[]>()
    for (const a of accounts) { if (a.id === CASH) continue; const id = Sources.id(a); (groups.get(id) ?? groups.set(id, []).get(id)!).push(a) }
    const out: Source[] = []
    for (const [sid, accs] of groups) {
      const ds: D[] = []
      for (const a of accs) { const n = newest.get(a.id); if (n) ds.push(n); if (!a.manualBalance && a.balanceDate) ds.push(a.balanceDate); if (a.lastImport) ds.push(a.lastImport) }
      const asOf = ds.length ? ds.reduce((x, y) => (x > y ? x : y)) : null
      const name = accs.map((a) => a.bank).find((b) => b.trim() !== '') ?? (sid === 'revolut' ? 'Revolut' : accs.map((a) => a.name).join(', '))
      out.push({ id: sid, name, accounts: accs, asOf })
    }
    return out.sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
  },
  asOfByAccount(sources: Source[]): Map<string, D> {
    const m = new Map<string, D>()
    for (const s of sources) if (s.asOf) for (const a of s.accounts) m.set(a.id, s.asOf)
    return m
  },
}

export interface Spent { fixed: number; variable: number; total: number }

/** Past cycles and what was spent in them (budget history). */
export const History = {
  previous(c: Cycle, txs: Tx[], day: number): Cycle {
    let start: D
    if (c.mode === 'CALENDAR') start = withDayOfMonth(minusMonths(c.start, 1), 1)
    else if (c.mode === 'DAY') start = Cycles.fixedDay(minusDays(c.start, 1), day).start
    else {
      const sal = c.salary!
      let latest: D | null = null
      for (const t of txs) if (matches(t, sal) && isBefore(t.date, minusDays(c.start, 14)) && (latest === null || t.date > latest)) latest = t.date
      start = latest !== null && isAfter(latest, minusDays(c.start, 50)) ? latest : stepPeriod(period(sal.period), c.start, -1)
    }
    return { start, end: minusDays(c.start, 1), mode: c.mode, salary: c.salary }
  },
  /** [n] previous cycles, oldest first */
  cycles(current: Cycle, txs: Tx[], day: number, n: number): Cycle[] {
    const out: Cycle[] = []
    let c = current
    for (let i = 0; i < n; i++) { c = History.previous(c, txs, day); out.unshift(c) }
    return out
  },
  /** what was spent in [cat] in [c]: bookings of recurring payments are the fixed part, the rest variable */
  split(c: Cycle, cat: string, txs: Tx[], recs: RecItem[], counted: Set<string>, category: (t: Tx) => string, treat: (t: Tx) => Treat,
        amountOf: (t: Tx) => number = (t) => t.amount): Spent {
    const fixedRecs = recs.filter((r) => r.status !== 'REJECTED')
    let f = 0, v = 0
    for (const t of txs) {
      if (!counted.has(t.account) || isBefore(t.date, c.start) || isAfter(t.date, c.end) || category(t) !== cat || treat(t) !== 'COUNT') continue
      if (fixedRecs.some((r) => matches(t, r))) f -= amountOf(t); else v -= amountOf(t)
    }
    return { fixed: f, variable: v, total: f + v }
  },
  spent(c: Cycle, cat: string, txs: Tx[], recs: RecItem[], counted: Set<string>, category: (t: Tx) => string, treat: (t: Tx) => Treat): number {
    return History.split(c, cat, txs, recs, counted, category, treat).variable
  },
}
export { MIN_DATE, plusDays }
