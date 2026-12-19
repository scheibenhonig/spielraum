import { type D, daysBetween, isAfter, isBefore, today as todayFn } from '../core/dates'
import { OTHER, Categorizer, Categories, type Category, Keys, type PatternRule, Treatment } from '../core/categories'
import { Carry, type CarryMode, type CarryResult } from '../core/carry'
import { CYCLE_LABEL, type Cycle, type CycleMode, Cycles, History, Sources } from '../core/cycle'
import { type Forecast, computeForecast } from '../core/forecast'
import { effectiveAccounts, isManual, toPlan } from '../core/manual'
import { type Account, type RecItem, type Tx, type Treat } from '../core/model'
import { type PlanState, fromReimbursable, isRefund } from '../core/planned'
import { type Reserve, asideByTx, parseReserves, releasedIn, reserveKey, reserveValue } from '../core/reserve'
import { type DeficitPlan, parseDeficitPlans, repaymentNow } from '../core/deficit'
import { averageSpending } from '../core/projection'
import { RecState, applyProfiles, detect, merge, withCategories } from '../core/recurring'
import type { Data, Store } from './store'
import { type Goal, goalKey, goalValue, parseGoals, potFromPlan, withGoals } from '../core/pots'
import { BETA } from '../channel'
import { accountLabel } from '../ui/format'

/** Setting keys (table "setting"). */
export const K = { CYCLE_MODE: 'cycle_mode', CYCLE_DAY: 'cycle_day', MAIN_INCOME: 'main_income', BACKUP_PW: 'backup_pw', LAST_AUTO_BACKUP: 'last_auto_backup', LAST_BACKUP: 'last_backup' }

/** Everything computed from the database for one screen state. */
export interface State {
  data: Data
  settings: Record<string, string>
  cat: Categorizer
  recs: RecItem[]
  fc: Forecast
  /** average spending per month and category, recurring payments included (last 3 complete months) */
  avg: Record<string, number>
  treat: Treatment
  /** accounts with manual bookings after their imported balance */
  accounts: Account[]
  /** goals of pots (core/pots.ts) */
  goals: Goal[]
  /** budgets of the previous cycle with a result to decide on (carry-over off for them) */
  carryPending: CarryResult[]
  /** money put aside virtually, and the plans to pay a deficit back */
  reserves: Reserve[]
  deficitPlans: DeficitPlan[]
  /** starts of the previous cycles, newest first */
  prevStarts: D[]
  /** bookings, newest first */
  txs: Tx[]
  /** account names by id, for display */
  accountName: Map<string, string>
  planOf: Map<string, PlanState>
  today: D
}

export const modeOf = (settings: Record<string, string>): CycleMode => {
  const m = settings[K.CYCLE_MODE]
  return m === 'CALENDAR' || m === 'DAY' ? m : 'SALARY'
}
export const cycleDay = (settings: Record<string, string>) => { const n = parseInt(settings[K.CYCLE_DAY] ?? '', 10); return Number.isNaN(n) ? 1 : n }

const withPrefix = (settings: Record<string, string>, p: string) => Object.entries(settings).filter(([k]) => k.startsWith(p)).map(([k, v]) => [k.slice(p.length), v] as [string, string])

/** custom categories are stored as settings "cat:<id>" = "icon|name" */
export function customCategories(settings: Record<string, string>): Category[] {
  return withPrefix(settings, 'cat:').map(([id, v]) => ({ id, name: v.slice(v.indexOf('|') + 1), icon: v.slice(0, v.indexOf('|')), keywords: [] as string[] }))
    .sort((a, b) => (a.name.toLowerCase() < b.name.toLowerCase() ? -1 : 1))
}

export async function computeState(store: Store, today: D = todayFn()): Promise<State> {
  for (let round = 0; round < 6; round++) {
    const r = await computeOnce(store, today)
    if (r) return r
  }
  throw new Error('state did not settle')
}

/** one pass; returns null when it changed something that needs a second pass */
async function computeOnce(store: Store, today: D): Promise<State | null> {
  const data0 = await store.load()
  const settings = data0.settings
  Categories.setCustom(customCategories(settings))
  const own = new Set(data0.accounts.map((a) => a.iban).filter((i) => i.trim() !== ''))
  const patterns: PatternRule[] = withPrefix(settings, 'prule:').map(([id, v]) => {
    const parts = v.split('\t')
    return parts.length < 3 ? null : { id, category: parts[0], sign: parseInt(parts[1], 10) || 0, pattern: parts.slice(2).join('\t') }
  }).filter((x): x is PatternRule => x !== null).sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))
  const cat = new Categorizer(data0.rules, own, patterns)
  // goals of pots take bookings of further categories in their window (core/pots.ts)
  const goals = parseGoals(settings)
  cat.of = withGoals(goals, cat.of)
  const asOf = Sources.asOfByAccount(Sources.all(data0.accounts, data0.txs))
  RecState.links = Object.fromEntries(withPrefix(settings, 'rlink:'))
  RecState.profiles = new Map()
  const split = new Set(withPrefix(settings, 'split:').map(([k]) => k))
  const asTreat = (v: string): Treat | null => (v === 'COUNT' || v === 'IGNORE' || v === 'REIMBURSABLE' ? v : null)
  const treat = new Treatment(
    Object.fromEntries(withPrefix(settings, 'treat:').map(([k, v]) => [k, asTreat(v)] as const).filter((e): e is [string, Treat] => e[1] !== null)),
    Object.fromEntries(withPrefix(settings, 'cattreat:').map(([k, v]) => [k, asTreat(v)] as const).filter((e): e is [string, Treat] => e[1] !== null)),
    cat.of)
  if (settings['migrated_reimbursable'] === undefined) {
    // 1.1: "reimbursable" became money expected back for a booking
    const plans = fromReimbursable(data0.txs, (t) => treat.of(t) === 'REIMBURSABLE', (t) => Keys.display(t), cat.of)
    for (const pl of plans) if (!data0.plans.some((p) => p.id === pl.id)) await store.savePlan(pl)
    for (const t of data0.txs) if (t.flag === 'REIMBURSABLE') await store.setTxFlag(t.id, null)
    for (const [k, v] of Object.entries(settings)) if (v === 'REIMBURSABLE') {
      if (k.startsWith('treat:') && k.endsWith('|1')) await store.setSetting(k, 'IGNORE'); else await store.setSetting(k, null)
    }
    await store.setSetting('migrated_reimbursable', '1')
    return null
  }
  // a booking added by hand with a date in the future is an expected one
  const future = data0.txs.filter((t) => isManual(t) && isAfter(t.date, today))
  if (future.length > 0) {
    for (const t of future) { await store.savePlan(toPlan(t, today, t.categoryOverride ?? cat.of(t))); await store.deleteTx(t.id) }
    return null
  }
  const detected = detect(data0.txs.filter((t) => treat.of(t) === 'COUNT'), cat.of, (a) => asOf.get(a) ?? today, split)
  // which bookings really belong to each item: usual amount, one per period, a shared word
  const merged = applyProfiles(merge(data0.recs, detected, data0.txs), data0.txs)
  await store.saveRecs(merged)
  if (await confirmDemo(store, settings, merged)) return null
  // a category chosen on a recurring payment applies to all its bookings
  const [catTxs, recs] = withCategories(data0.txs, merged, Object.fromEntries(withPrefix(settings, 'reccat:')))
  const data: Data = catTxs === data0.txs ? data0 : { ...data0, txs: catTxs }
  const day = cycleDay(settings)
  const cycle = Cycles.current(today, modeOf(settings), day, recs, data.txs, settings[K.MAIN_INCOME] ?? null)
  const accounts = effectiveAccounts(data.accounts, data.txs, today)
  const skipped: Record<string, D[]> = {}
  for (const [k, v] of withPrefix(settings, 'skip:')) skipped[k] = v.split(',').filter((x) => /^\d{4}-\d{2}-\d{2}$/.test(x))
  // budget carry-over: shares of earlier results, by the previous cycles' starts (newest first)
  const prevCycles = History.cycles(cycle, data.txs, day, 4).reverse()
  // beta: a planned payment saved up for becomes a pot with one goal (once)
  if (BETA && settings['migrated_pots'] === undefined) {
    const prevStart = prevCycles[0]?.start ?? cycle.start  // newest first
    for (const p of data0.plans.filter((x) => x.saveUp && x.amount < 0 && !x.done && x.closed === null && x.origin === '')) {
      const id = Categories.newId(p.name)
      const m = potFromPlan(p, id, cycle.start, prevStart)
      await store.setSetting('cat:' + id, '🏦|' + p.name)
      await store.setBudget(id, m.deposit)
      await store.setSetting(Carry.PER_CATEGORY + id, 'BOTH')
      if (m.saved > 0) await store.setSetting(Carry.key(id, prevStart), Carry.value(m.saved, 1))
      await store.setSetting(goalKey(m.goal), goalValue({ ...m.goal, cats: p.category && p.category !== OTHER ? [p.category] : [] }))
      for (const t of p.matched) await store.setTxCategory(t, id)
      await store.deletePlan(p.id)
    }
    await store.setSetting('migrated_pots', '1')
    return null
  }
  const entries = Carry.parse(settings)
  const carriesAll = Carry.applied(entries, prevCycles.map((c) => c.start))
  const carries = Object.fromEntries(Object.entries(carriesAll).filter(([c]) => c in data.budgets))
  const reserves = parseReserves(settings)
  const deficitPlans = parseDeficitPlans(settings)
  const startsAll = History.cycles(cycle, data.txs, day, 12).reverse().map((c) => c.start)
  const repay = repaymentNow(deficitPlans, [cycle.start, ...startsAll])
  const release = releasedIn(reserves, cycle.start, cycle.end)
  const fc = computeForecast({ today, cycle, accounts, txs: data.txs, recs, budgets: data.budgets, category: cat.of, treat: treat.of, plans: data.plans, skipped, carries,
    aside: asideByTx(reserves), release, repay })
  // expected income that is set aside on arrival: when its booking is there, the reserve is made (once)
  let madeReserve = false
  for (const ps of fc.plans) {
    if (!ps.plan.setAside || ps.plan.amount <= 0) continue
    for (const t of ps.txs) {
      if (t.amount <= 0 || reserves.some((r) => r.tx === t.id)) continue
      const r: Reserve = { id: `a${Math.abs(hashCode(ps.plan.id + t.id)).toString(36)}`, name: ps.plan.name, amount: t.amount, date: t.date, tx: t.id, plan: ps.plan.id, note: '', releases: [] }
      await store.setSetting(reserveKey(r.id), reserveValue(r)); madeReserve = true
    }
  }
  if (madeReserve) return null
  const avg = averageSpending(today, data.txs, recs, new Set(fc.accounts.map((a) => a.id)), cat.of, 3, treat.of, (t) => fc.countedPart.get(t.id) ?? t.amount)
  // the previous cycle's results, once its data is complete
  const prev = prevCycles[0]
  const first = data.txs.reduce<D | null>((m, t) => (m === null || t.date < m ? t.date : m), null)
  const complete = fc.asOf !== null && !isBefore(fc.asOf, prev.end) && first !== null && !isAfter(first, prev.start)
  const pending: CarryResult[] = []
  if (complete && Object.keys(data.budgets).length > 0) {
    const prevCarry = Carry.applied(entries, prevCycles.slice(1).map((c) => c.start))
    const counted = new Set(fc.accounts.map((a) => a.id))
    let decided = false
    for (const [c, limit] of Object.entries(data.budgets)) {
      if (entries.some((e) => e.category === c && Math.abs(daysBetween(e.from, prev.start)) <= 7)) continue
      const spent = History.split(prev, c, data.txs, recs, counted, cat.of, treat.of, (t) => fc.countedPart.get(t.id) ?? t.amount).total
      const r: CarryResult = { category: c, start: prev.start, end: prev.end, limit: limit + (prevCarry[c] ?? 0), spent }
      // the budget's kind decides (into the next cycle, no spreading); exceptions are set on the budget page
      const mode = Carry.mode(settings, c)
      if (mode !== 'OFF') {
        const amount = Carry.proposal(mode, r.limit - r.spent)
        await store.setSetting(Carry.key(c, prev.start), Carry.value(amount ?? 0, amount === null ? 0 : 1))
        decided = true
      }
    }
    if (decided) return null
  }
  const planOf = new Map<string, PlanState>()
  for (const ps of fc.plans) { for (const t of ps.txs) planOf.set(t.id, ps); if (isRefund(ps.plan)) planOf.set(ps.plan.origin, ps) }
  const txs = data.txs.slice().sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : b.sortKey - a.sortKey))
  return { data, settings, cat, recs, fc, avg, treat, accounts, goals, carryPending: pending, reserves, deficitPlans, prevStarts: startsAll, txs, accountName: new AccountNames(data.accounts), planOf, today }
}

/** after the first computation of a fresh demo: confirm its usual recurring payments */
async function confirmDemo(store: Store, settings: Record<string, string>, recs: RecItem[]): Promise<boolean> {
  if (settings['demo_confirm'] !== '1') return false
  for (const r of recs) if (['Hausverwaltung', 'ACME', 'Disney', 'Telekom', 'Spotify'].some((n) => r.name.startsWith(n))) await store.setRec(r.id, 'CONFIRMED', null)
  await store.setSetting('demo_confirm', null)
  return true
}

/** account names by id; get() gives the name to show (the cash account's default name in the current language) */
class AccountNames extends Map<string, string> {
  constructor(accounts: Account[]) { super(accounts.map((a) => [a.id, a.name] as [string, string])) }
  override get(id: string): string | undefined { const n = super.get(id); return n === undefined ? n : accountLabel({ id, name: n }) }
}

export const cycleText = (c: Cycle) => `${c.start.slice(8)}.${c.start.slice(5, 7)}. – ${c.end.slice(8)}.${c.end.slice(5, 7)}.`
export { CYCLE_LABEL }
export type { CarryMode }

function hashCode(s: string): number { let h = 0; for (let i = 0; i < s.length; i++) h = (Math.imul(31, h) + s.charCodeAt(i)) | 0; return h }
