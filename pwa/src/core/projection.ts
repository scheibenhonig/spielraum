import { type D, type YM, daysBetween, isAfter, isBefore, lengthOfYM, minusMonths, plusDays, plusMonthsYM, ymOf } from './dates'
import { Categories, notSpending } from './categories'
import { type Forecast, stateCounted } from './forecast'
import { type RecItem, type Treat, type Tx, effAmount, endsBefore, monthly, period, stepPeriod } from './model'
import { isRefund, psOpen, psRemaining } from './planned'
import { matches } from './recurring'

export interface Point { date: D; balance: number }
export interface ProjectionResult { points: Point[]; low: Point; monthlyBudgets: number }

/** balance on the last day of each month */
export function monthEnds(r: ProjectionResult): Point[] {
  const m = new Map<YM, Point>()
  for (const p of r.points) m.set(ymOf(p.date), p)
  return [...m.values()]
}

/** Liquidity projection for the next months. */
/** [skip]: categories left out (the wealth forecast skips transfers: the money stays in the wealth) */
export function computeProjection(fc: Forecast, recs: RecItem[], txs: Tx[], budgets: Record<string, number>, days = 183, skip: (category: string) => boolean = () => false): ProjectionResult {
  const today = fc.today
  const last = plusDays(today, days - 1)
  const counted = new Set(fc.accounts.map((a) => a.id))
  const delta = new Map<D, number>()
  const add = (d: D, v: number) => delta.set(d, (delta.get(d) ?? 0) + v)
  // the current cycle: exactly the open items of the forecast (overdue ones today)
  for (const d of fc.dues) if (stateCounted(d.state) && !skip(d.item.category)) add(isBefore(d.date, today) ? today : d.date, d.amount)
  // later: every confirmed item on its expected days
  for (const r of recs) {
    if (r.status !== 'CONFIRMED' || !counted.has(r.account) || skip(r.category)) continue
    let mx: D | null = null
    for (const t of txs) if (matches(t, r) && (mx === null || t.date > mx)) mx = t.date
    const anchor = mx !== null && isAfter(mx, r.lastDate) ? mx : r.lastDate
    const per = period(r.period)
    let k = 1
    for (;;) {
      const d = stepPeriod(per, anchor, k++)
      if (isAfter(d, last) || endsBefore(r, d)) break
      if (!isAfter(d, fc.end)) continue
      add(d, effAmount(r))
    }
  }
  // planned payments not booked yet (overdue ones today)
  for (const ps of fc.plans) {
    if (!(psOpen(ps) && !isAfter(ps.plan.date, last) && (ps.plan.account === '' || counted.has(ps.plan.account)))) continue
    // money expected back: only when its date is still ahead (overdue refunds are uncertain)
    if (isRefund(ps.plan)) { if (!isBefore(ps.plan.date, today)) add(ps.plan.date, psRemaining(ps)) }
    else add(isBefore(ps.plan.date, today) ? today : ps.plan.date, psRemaining(ps))
  }
  // budgets include their category's recurring payments, which are already on their days above
  let monthlyB = 0
  for (const [c, v] of Object.entries(budgets)) monthlyB += Math.max(0, v - recurringMonthly(c, recs, today))
  const cycleDays = Math.max(1, daysBetween(today, fc.end) + 1)
  const reserve = fc.budgetReserve
  const perDayLater = (monthlyB * 12.0) / 365.0
  const points: Point[] = []
  let bal = fc.balance
  let acc = 0.0
  let low: Point = { date: today, balance: bal }
  for (let i = 0; i < days; i++) {
    const d = plusDays(today, i)
    bal += delta.get(d) ?? 0
    if (i < cycleDays) bal -= Math.trunc((reserve * (i + 1)) / cycleDays) - Math.trunc((reserve * i) / cycleDays)
    else { acc += perDayLater; const whole = Math.trunc(acc); bal -= whole; acc -= whole }
    points.push({ date: d, balance: bal })
    if (bal < low.balance) low = { date: d, balance: bal }
  }
  return { points, low, monthlyBudgets: monthlyB }
}

/** Balance over the whole cycle: the real one up to yesterday, the projection from today. */
export function cycleLiquiditySeries(fc: Forecast, recs: RecItem[], txs: Tx[], budgets: Record<string, number>): Point[] {
  const counted = new Set(fc.accounts.map((a) => a.id))
  const byDay = new Map<D, number>()
  for (const t of txs) if (counted.has(t.account) && !isBefore(t.date, fc.start) && isBefore(t.date, fc.today)) byDay.set(t.date, (byDay.get(t.date) ?? 0) + t.amount)
  const out: Point[] = []
  let bal = fc.startBalance
  let d = fc.start
  while (isBefore(d, fc.today)) { bal += byDay.get(d) ?? 0; out.push({ date: d, balance: bal }); d = plusDays(d, 1) }
  out.push(...computeProjection(fc, recs, txs, budgets, fc.daysLeft).points)
  return out
}

/** confirmed recurring payments of [cat] per month (positive cents): a budget below this cannot be kept */
export function recurringMonthly(cat: string, recs: RecItem[], today: D): number {
  return -recs.filter((r) => r.status === 'CONFIRMED' && r.sign < 0 && r.category === cat && r.active && !endsBefore(r, today)).reduce((s, r) => s + monthly(r), 0)
}

/** average spending per month and category (cents), last [months] complete calendar months */
export function averageSpending(today: D, txs: Tx[], recs: RecItem[], counted: Set<string>, category: (t: Tx) => string, months = 3,
  treat: (t: Tx) => Treat = () => 'COUNT', amountOf: (t: Tx) => number = (t) => t.amount, withRecurring = true): Record<string, number> {
  const to = plusMonthsYM(ymOf(today), -1)
  const from = plusMonthsYM(to, -(months - 1))
  const fixed = recs.filter((r) => r.status !== 'REJECTED')
  const sums: Record<string, number> = {}
  for (const t of txs) {
    if (!counted.has(t.account) || treat(t) !== 'COUNT') continue
    const ym = ymOf(t.date)
    if (ym < from || ym > to) continue
    const c = category(t)
    if (notSpending.has(c)) continue
    if (!withRecurring && fixed.some((r) => matches(t, r))) continue
    sums[c] = (sums[c] ?? 0) - amountOf(t)
  }
  const out: Record<string, number> = {}
  for (const [c, v] of Object.entries(sums)) { const a = Math.trunc(v / months); if (a > 0) out[c] = a }
  return out
}

/** Budget suggestion per category: the average of the last months, rounded up to 10 €. */
export function suggestBudgets(today: D, txs: Tx[], recs: RecItem[], counted: Set<string>, category: (t: Tx) => string, months = 3,
  treat: (t: Tx) => Treat = () => 'COUNT', amountOf: (t: Tx) => number = (t) => t.amount): Record<string, number> {
  const variable = averageSpending(today, txs, recs, counted, category, months, treat, amountOf, false)
  const avg = averageSpending(today, txs, recs, counted, category, months, treat, amountOf)
  const out: Record<string, number> = {}
  for (const [c, v] of Object.entries(avg)) if (c !== 'other' && (variable[c] ?? 0) >= 1000) out[c] = Math.trunc((v + 999) / 1000) * 1000
  return out
}
export { lengthOfYM, minusMonths }
