import { type D, MIN_DATE, daysBetween, isAfter, isBefore, plusDays } from './dates'
import { Categories, TRANSFER, notSpending } from './categories'
import { type Cycle, type Source, Sources } from './cycle'
import { type Account, type RecItem, type Treat, type Tx, effAmount, endsBefore, monthly, period, stepPeriod } from './model'
import { type PlanState, type Planned, countedAmounts, isRefund, matchPlans, psOpen, psShortfall, psRemaining, savingIn } from './planned'
import { matches } from './recurring'

export type DueState = 'PAID' | 'OPEN' | 'NOT_FOUND' | 'SKIPPED' | 'ASSUMED'
/** whether a due counts in the Spielraum (OPEN: expected later or overdue; NOT_FOUND: export covers the date, no booking) */
export const stateCounted = (s: DueState) => s === 'OPEN' || s === 'NOT_FOUND'

export type Bucket = 'MONEY_IN' | 'FIXED_PAID' | 'BUDGET' | 'VARIABLE' | 'TRANSFER' | 'PLANNED_PAID' | 'EXCLUDED'
export const BUCKET_LABEL: Record<Bucket, string> = {
  MONEY_IN: 'Income received', FIXED_PAID: 'Fixed costs paid', BUDGET: 'Spending in budgets', VARIABLE: 'Other variable spending',
  TRANSFER: 'Transfers', PLANNED_PAID: 'Planned, paid', EXCLUDED: 'Not in the Spielraum',
}

export interface Due { item: RecItem; date: D; state: DueState; amount: number; tx: Tx | null }

/** A budget covers everything of its category, recurring payments included. */
export interface BudgetLine {
  category: string; limit: number; spent: number
  /** the category's recurring payments still due this cycle (positive), already in "fixed costs still due" */
  fixedOpen: number
  /** carried from previous cycles: < 0 an overrun to make up, > 0 a leftover */
  carry: number
  effLimit: number
  /** money still set aside for this budget */
  reserve: number
}
const budgetLine = (category: string, limit: number, spent: number, fixedOpen: number, carry: number): BudgetLine => ({
  category, limit, spent, fixedOpen, carry, effLimit: limit + carry, reserve: Math.max(0, limit + carry - spent - fixedOpen),
})

export interface Forecast {
  today: D; cycle: Cycle; balance: number; accounts: Account[]; sources: Source[]; dues: Due[]
  openOut: number; openIn: number; budgets: BudgetLine[]
  moneyIn: number; fixedPaid: number; variableSpent: number; transfers: number; excluded: number
  /** the part of [variableSpent] in categories with a budget (bucket BUDGET; the rest is bucket VARIABLE) */
  budgetSpent: number
  refundsOpen: number; refundShortfall: number; countedPart: Map<string, number>
  plannedPaid: number; plannedOpen: number; plannedOpenSaveUp: number; savings: number
  plans: PlanState[]; buckets: Map<string, Bucket>; spendByCategory: Map<string, number>
  fixedMonthlyOut: number; fixedMonthlyIn: number; lowBalance: number; lowDate: D
  /** NEW: money of this cycle's bookings put aside (reserved), kept out of the Spielraum; positive cents */
  setAside: number
  /** NEW: money still expected that is set aside on arrival (plans with setAside): not income of the Spielraum */
  plannedOpenAside: number
  /** NEW: money taken out of a reserve and released into this cycle's Spielraum (positive) */
  reserveReleased: number
  /** NEW: repayment of the year's deficit in this cycle (negative) */
  deficitRepay: number
  /** deposits into pots in this cycle (positive), out of the Spielraum */
  potDeposits: number
  /** spent beyond what pots could pay in this cycle (positive), in the Spielraum */
  potOverflow: number
  // derived
  start: D; end: D; startBalance: number; available: number; budgetReserve: number; endBalance: number
  budgetOverruns: number; budgetLeftover: number
  /** Spielraum: what can still be spent freely until the cycle's end without ending below the start balance */
  free: number
  income: number; fixedCosts: number; daysLeft: number; perDay: number; asOf: D | null
}

const sum = (xs: number[]) => xs.reduce((a, b) => a + b, 0)

export interface ForecastInput {
  today: D; cycle: Cycle; accounts: Account[]; txs: Tx[]; recs: RecItem[]; budgets: Record<string, number>
  category: (t: Tx) => string
  treat?: (t: Tx) => Treat
  plans?: Planned[]
  /** recurring id → dates the user confirmed as skipped */
  skipped?: Record<string, D[]>
  /** category → budget carried from previous cycles (signed) */
  carries?: Record<string, number>
  /** booking id → part of it (positive cents) put aside in a reserve: kept out of the Spielraum */
  aside?: Record<string, number>
  /** released from reserves into this cycle (positive) */
  release?: number
  /** deficit repayment due in this cycle (negative) */
  repay?: number
  /** deposits into pots in this cycle (positive): out of the Spielraum */
  potDeposits?: number
  /** spent beyond what pots could pay (positive): in the Spielraum */
  potOverflow?: number
}

export function computeForecast(inp: ForecastInput): Forecast {
  const { today, cycle, accounts, txs, recs, budgets, category } = inp
  const treat = inp.treat ?? (() => 'COUNT' as Treat)
  const plans = inp.plans ?? []
  const skipped = inp.skipped ?? {}
  const carries = inp.carries ?? {}
  const aside = inp.aside ?? {}
  const release = inp.release ?? 0
  const repay = inp.repay ?? 0
  const potDeposits = inp.potDeposits ?? 0
  const potOverflow = inp.potOverflow ?? 0
  const start = cycle.start, end = cycle.end
  const counted = accounts.filter((a) => a.include && a.currency === 'EUR')
  const countedIds = new Set(counted.map((a) => a.id))
  const sources = Sources.all(accounts, txs)
  const asOfMap = Sources.asOfByAccount(sources)
  const dataEnd = (acc: string): D => asOfMap.get(acc) ?? MIN_DATE
  const inCycle = (d: D) => !isBefore(d, start) && !isAfter(d, end)

  const dues: Due[] = []
  for (const r of recs) {
    if (r.status !== 'CONFIRMED' || !countedIds.has(r.account)) continue
    const matching = txs.filter((t) => matches(t, r) && treat(t) === 'COUNT')
    for (const t of matching) if (inCycle(t.date)) dues.push({ item: r, date: t.date, state: 'PAID', amount: t.amount, tx: t })
    let mx: D | null = null
    for (const t of matching) if (mx === null || t.date > mx) mx = t.date
    const anchor = mx !== null && isAfter(mx, r.lastDate) ? mx : r.lastDate
    const acc = accounts.find((a) => a.id === r.account)
    const manualDate = acc?.manualBalance ? acc.balanceDate : null
    const per = period(r.period)
    let k = 1
    for (;;) {
      const d = stepPeriod(per, anchor, k++)
      if (isAfter(d, end) || endsBefore(r, d)) break
      if (isBefore(d, start)) continue
      let state: DueState
      if (skipped[r.id]?.includes(d)) state = 'SKIPPED'
      else if (manualDate && !isAfter(d, manualDate)) state = 'ASSUMED'
      else if (isBefore(plusDays(d, per.slack), dataEnd(r.account))) state = 'NOT_FOUND'
      else state = 'OPEN'
      dues.push({ item: r, date: d, state, amount: effAmount(r), tx: null })
    }
  }
  const sortedDues = dues.map((d, i) => [d, i] as const).sort((a, b) => (a[0].date < b[0].date ? -1 : a[0].date > b[0].date ? 1 : a[1] - b[1])).map((x) => x[0])
  const open = sortedDues.filter((d) => stateCounted(d.state))
  const paidIds = new Set(sortedDues.filter((d) => d.tx).map((d) => d.tx!.id))

  const fixedRecs = recs.filter((r) => r.status === 'CONFIRMED')
  const byId = new Map(txs.map((t) => [t.id, t]))
  const planStates = plans.length === 0 ? [] :
    matchPlans(plans, txs.filter((t) => countedIds.has(t.account) && !fixedRecs.some((r) => matches(t, r))), txs)
  const planTx = new Map<string, Planned>()
  for (const ps of planStates) if (!isRefund(ps.plan)) for (const t of ps.txs) planTx.set(t.id, ps.plan)
  const part = countedAmounts(planStates, byId)
  // a plan on an account that is not counted stays out
  const planCounted = (ps: PlanState) => ps.plan.account === '' || countedIds.has(ps.plan.account)
  const openPlans = planStates.filter((ps) => !isRefund(ps.plan) && psOpen(ps) && !isAfter(ps.plan.date, end) && !isBefore(ps.plan.date, start) && planCounted(ps))
  const openRefunds = planStates.filter((ps) => isRefund(ps.plan) && psOpen(ps))
  const cycleTxs = txs.filter((t) => countedIds.has(t.account) && inCycle(t.date))
  let budgetSpent = 0
  let moneyIn = 0, fixedPaid = 0, variable = 0, transfers = 0, excluded = 0, plannedPaid = 0, setAsideSum = 0
  const spend = new Map<string, number>()
  const buckets = new Map<string, Bucket>()
  for (const t of cycleTxs) {
    const plan = planTx.get(t.id)
    if (treat(t) !== 'COUNT' || plan?.saveUp === true) { excluded += t.amount; buckets.set(t.id, 'EXCLUDED'); continue }
    if (plan) { plannedPaid += t.amount; buckets.set(t.id, 'PLANNED_PAID'); continue }
    // money expected back: only the part that does not come back counts, the money back not at all
    let a = part.get(t.id) ?? t.amount
    if (a !== t.amount) excluded += t.amount - a
    // money put aside in a reserve: stays in the balance, out of the Spielraum
    const asideNow = a > 0 ? Math.min(aside[t.id] ?? 0, a) : 0
    if (asideNow > 0) { a -= asideNow; excluded += asideNow; setAsideSum += asideNow }
    if (a === 0) { buckets.set(t.id, 'EXCLUDED'); continue }
    const c = category(t)
    if (c === TRANSFER) { transfers += a; buckets.set(t.id, 'TRANSFER') }
    else if (a > 0) { moneyIn += a; buckets.set(t.id, 'MONEY_IN') }
    else if (paidIds.has(t.id)) { fixedPaid += a; buckets.set(t.id, 'FIXED_PAID') }
    else if (c in budgets) { variable += a; budgetSpent += a; buckets.set(t.id, 'BUDGET') }
    else { variable += a; buckets.set(t.id, 'VARIABLE') }
    // budgets cover all spending of their category (recurring payments too); refunds reduce them
    if (!notSpending.has(c)) spend.set(c, (spend.get(c) ?? 0) - a)
  }
  const catIndex = (id: string) => Categories.all.findIndex((c) => c.id === id)
  const budgetLines = Object.entries(budgets).map((e, i) => [e, i] as const).sort((a, b) => catIndex(a[0][0]) - catIndex(b[0][0]) || a[1] - b[1]).map((x) => x[0])
    .map(([c, limit]) => budgetLine(c, limit, spend.get(c) ?? 0, -sum(open.filter((d) => d.amount < 0 && d.item.category === c).map((d) => d.amount)), carries[c] ?? 0))
  const balance = sum(counted.map((a) => a.balance ?? 0))

  // liquidity: walk the days to the cycle's end; open items on their day (overdue ones today), budget reserves spread evenly
  const days = Math.max(1, daysBetween(today, end) + 1)
  const reserve = sum(budgetLines.map((b) => b.reserve))
  const byDay = new Map<D, number>()
  const addDay = (d: D, v: number) => byDay.set(d, (byDay.get(d) ?? 0) + v)
  for (const d of open) addDay(isBefore(d.date, today) ? today : d.date, d.amount)
  for (const ps of openPlans) addDay(isBefore(ps.plan.date, today) ? today : ps.plan.date, psRemaining(ps))
  for (const ps of openRefunds) if (!isBefore(ps.plan.date, today) && !isAfter(ps.plan.date, end)) addDay(ps.plan.date, psRemaining(ps))
  let bal = balance, low = balance, lowDate = today
  for (let i = 0; i < days; i++) {
    const d = plusDays(today, i)
    bal += byDay.get(d) ?? 0
    bal -= Math.trunc((reserve * (i + 1)) / days) - Math.trunc((reserve * i) / days)
    if (bal < low) { low = bal; lowDate = d }
  }

  const confirmed = recs.filter((r) => r.status === 'CONFIRMED' && r.active && countedIds.has(r.account) && !endsBefore(r, today))
  const openOut = sum(open.filter((d) => d.amount < 0).map((d) => d.amount))
  const openIn = sum(open.filter((d) => d.amount > 0).map((d) => d.amount))
  const plannedOpen = sum(openPlans.filter((ps) => !ps.plan.saveUp && !(ps.plan.setAside && ps.plan.amount > 0)).map(psRemaining))
  const plannedOpenAside = sum(openPlans.filter((ps) => ps.plan.setAside && ps.plan.amount > 0).map(psRemaining))
  const plannedOpenSaveUp = sum(openPlans.filter((ps) => ps.plan.saveUp).map(psRemaining))
  const savings = sum(planStates.filter((ps) => psOpen(ps) && ps.plan.saveUp && ps.plan.amount < 0 && planCounted(ps)).map((ps) => savingIn(ps.plan, start, end)))
  const refundShortfall = 0 - sum(planStates.filter((ps) => ps.plan.closed !== null && inCycle(ps.plan.closed)).map(psShortfall))
  const spendByCategory = new Map([...spend].filter(([, v]) => v !== 0))
  const countedPart = new Map([...part].filter(([id, v]) => { const t = byId.get(id); return !!t && t.amount !== v }))
  const budgetReserve = reserve
  const available = balance + openIn + openOut
  const budgetOverruns = sum(budgetLines.filter((b) => b.carry < 0).map((b) => b.carry))
  const budgetLeftover = sum(budgetLines.filter((b) => b.carry > 0).map((b) => b.carry))
  const free = moneyIn + openIn + fixedPaid + openOut + variable + transfers + plannedPaid + plannedOpen - budgetReserve - savings + refundShortfall + budgetOverruns + budgetLeftover + release + repay - potDeposits - potOverflow
  const daysLeft = Math.max(1, daysBetween(today, end) + 1)
  const srcAsOf = sources.filter((s) => s.accounts.some((a) => counted.some((c) => c.id === a.id))).map((s) => s.asOf).filter((x): x is D => x !== null)
  return {
    today, cycle, balance, accounts: counted, sources, dues: sortedDues, openOut, openIn, budgets: budgetLines,
    moneyIn, fixedPaid, variableSpent: variable, budgetSpent, transfers, excluded, plannedPaid, plannedOpen, plannedOpenSaveUp, savings,
    plans: planStates, buckets, refundsOpen: sum(openRefunds.map(psRemaining)), refundShortfall, countedPart, spendByCategory,
    fixedMonthlyOut: sum(confirmed.filter((r) => r.sign < 0).map(monthly)), fixedMonthlyIn: sum(confirmed.filter((r) => r.sign > 0).map(monthly)),
    lowBalance: low, lowDate, setAside: setAsideSum, plannedOpenAside, reserveReleased: release, deficitRepay: repay, potDeposits, potOverflow,
    start, end, startBalance: balance - moneyIn - fixedPaid - variable - transfers - excluded - plannedPaid, available, budgetReserve,
    endBalance: available + plannedOpen + plannedOpenSaveUp + plannedOpenAside - budgetReserve, budgetOverruns, budgetLeftover, free,
    income: moneyIn + openIn, fixedCosts: fixedPaid + openOut, daysLeft, perDay: free > 0 ? Math.trunc(free / daysLeft) : 0,
    asOf: srcAsOf.length ? srcAsOf.reduce((a, b) => (a < b ? a : b)) : null,
  }
}
