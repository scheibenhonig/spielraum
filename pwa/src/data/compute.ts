import { plusMonths, minusDays, type D, daysBetween, isAfter, isBefore, today as todayFn } from '../core/dates'
import { OTHER, Categorizer, Categories, type Category, Keys, type PatternRule, Treatment } from '../core/categories'
import { Carry, type CarryMode, type CarryResult } from '../core/carry'
import { CYCLE_LABEL, type Cycle, type CycleMode, Cycles, History, Sources } from '../core/cycle'
import { type Forecast, computeForecast } from '../core/forecast'
import { effectiveAccounts, isManual, toPlan } from '../core/manual'
import { type Account, type RecItem, type Tx, type Treat } from '../core/model'
import { type PlanState, fromReimbursable, isRefund } from '../core/planned'
import { type Reserve, asideByTx, parseReserves, releasedIn, reserveKey, reserveValue } from '../core/reserve'
import { repaidSoFar, type DeficitPlan, parseDeficitPlans, repaymentNow } from '../core/deficit'
import { averageSpending } from '../core/projection'
import { RecState, applyProfiles, detect, merge, withCategories } from '../core/recurring'
import type { Data, Store } from './store'
import { type Pot, type PotRow, balancingDone, parsePots, potEffect, potKey, potTimeline, potValue } from '../core/pots'
import { savedBy } from '../core/planned'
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
  /** pots (core/pots.ts) and their cycles, oldest first (the last one is the running cycle) */
  pots: Pot[]
  potRows: Map<string, PotRow[]>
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

/** the reserve's name when it has none (migrated into a pot) */
const T_RESERVE = 'Zurückgelegt'
const mergeAside = (a: Record<string, number>, b: Record<string, number>) => { const o = { ...a }; for (const [k, v] of Object.entries(b)) o[k] = (o[k] ?? 0) + v; return o }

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
  // pots (core/pots.ts): bookings in a pot's category are paid from the pot, not from the Spielraum
  const pots = parsePots(settings)
  const asOf = Sources.asOfByAccount(Sources.all(data0.accounts, data0.txs))
  RecState.links = Object.fromEntries(withPrefix(settings, 'rlink:'))
  RecState.profiles = new Map()
  const split = new Set(withPrefix(settings, 'split:').map(([k]) => k))
  const asTreat = (v: string): Treat | null => (v === 'COUNT' || v === 'IGNORE' || v === 'REIMBURSABLE' ? v : null)
  const treat = new Treatment(
    Object.fromEntries(withPrefix(settings, 'treat:').map(([k, v]) => [k, asTreat(v)] as const).filter((e): e is [string, Treat] => e[1] !== null)),
    { ...Object.fromEntries(withPrefix(settings, 'cattreat:').map(([k, v]) => [k, asTreat(v)] as const).filter((e): e is [string, Treat] => e[1] !== null)),
      ...Object.fromEntries(pots.map((p) => [p.cat, 'IGNORE' as Treat])) },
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
  // beta: "save up" plans, pot budgets and money set aside become pots (the reserves also later, when
  // an expected income set aside arrives)
  if (BETA) {
    const prevStart = prevCycles[0]?.start ?? cycle.start  // newest first
    let changed = false
    const newPot = async (p: Pot, catName: string | null) => {
      if (catName !== null) await store.setSetting('cat:' + p.cat, '💰|' + catName)
      await store.setSetting(potKey(p.id), potValue(p)); changed = true
    }
    if (settings['migrated_pots2'] === undefined) {
      for (const k of Object.keys(settings)) if (k.startsWith('potgoal:')) await store.setSetting(k, null)
      for (const p of data0.plans.filter((x) => x.saveUp && x.amount < 0 && !x.done && x.closed === null && x.origin === '')) {
        const id = Categories.newId(p.name)
        await newPot({ id, name: p.name, cat: id, goal: Math.abs(p.amount), date: p.date, monthly: null, created: p.start, closed: null,
          initial: savedBy(p, minusDays(cycle.start, 1)), dep: {}, adds: [], outs: [] }, p.name)
        for (const t of p.matched) await store.setTxCategory(t, id)
        await store.deletePlan(p.id)
      }
      const before = Carry.applied(Carry.parse(settings), prevCycles.map((c) => c.start))
      for (const [c, limit] of Object.entries(data0.budgets)) {
        if (Carry.mode(settings, c) !== 'BOTH') continue
        await newPot({ id: 'b_' + c, name: Categories.plain(c), cat: c, goal: null, date: null, monthly: limit, created: cycle.start, closed: null,
          initial: before[c] ?? 0, dep: {}, adds: [], outs: [] }, null)
        await store.setBudget(c, null); await store.setSetting(Carry.PER_CATEGORY + c, null)
      }
      await store.setSetting('migrated_pots2', '1')
    }
    if (settings['migrated_pots3'] === undefined) {
      const into = Carry.applied(Carry.parse(settings), prevCycles.map((c) => c.start))
      for (const [c, v] of Object.entries(into)) {
        if (v === 0 || !(c in data0.budgets)) continue
        if (v > 0) {
          // a carried leftover stays put aside: a full pot (it is in the budget now, so the Spielraum does not change)
          const id = Categories.newId('Rest ' + Categories.plain(c))
          await newPot({ id, name: `Rest ${Categories.plain(c)}`, cat: id, goal: v, date: null, monthly: null, created: cycle.start, closed: null, initial: v, dep: {}, adds: [], outs: [] }, `Rest ${Categories.plain(c)}`)
          continue
        }
        const id = Categories.newId('Ausgleich ' + Categories.plain(c))
        await newPot({ id, name: `Ausgleich ${Categories.plain(c)}`, cat: id, goal: -v, date: cycle.end, monthly: null, created: prevStart, closed: null, initial: 0,
          dep: { [prevStart]: 0 }, adds: [], outs: [], advance: -v, from: c }, `Ausgleich ${Categories.plain(c)}`)
      }
      for (const k of Object.keys(settings)) if (k.startsWith(Carry.PREFIX) || k.startsWith(Carry.PER_CATEGORY) || k === Carry.MODE || k === Carry.SPREAD) await store.setSetting(k, null)
      await store.setSetting('migrated_pots3', '1')
    }
    if (settings['migrated_pots4'] === undefined) {
      // paying a deficit back is a pot too: it owes the deficit (no relief now) and its deposits pay it back
      const starts = [cycle.start, ...prevCycles.map((c) => c.start)]
      for (const d of parseDeficitPlans(settings)) {
        const paidBefore = repaidSoFar(d, starts.slice(1))
        const left = d.amount - paidBefore
        const k = starts.findIndex((x) => Math.abs(daysBetween(x, d.from)) <= 7)
        const cyclesLeft = Math.max(1, d.cycles - (k < 0 ? 0 : k))
        if (left > 0) {
          const id = Categories.newId('Defizit')
          await newPot({ id, name: d.name, cat: id, goal: left, date: plusMonths(cycle.end, cyclesLeft - 1), monthly: null, created: cycle.start, closed: null, initial: 0,
            dep: {}, adds: [], outs: [], advance: left, from: '', cap: left }, d.name)
        }
        await store.setSetting('deficit:' + d.id, null)
      }
      await store.setSetting('migrated_pots4', '1')
    }
    for (const r of parseReserves(settings)) {
      const id = Categories.newId(r.name || 'Topf')
      await newPot({ id, name: r.name || T_RESERVE, cat: id, goal: r.amount, date: null, monthly: null, created: r.date, closed: null, initial: 0, dep: {},
        adds: [{ date: r.date, amount: r.amount, tx: r.tx }], outs: r.releases.map((x) => ({ date: x.date, amount: x.amount })) }, r.name || T_RESERVE)
      await store.setSetting(reserveKey(r.id), null)
    }
    if (changed) return null
  }
  // pots, cycle by cycle since the oldest one; finished cycles keep their deposit
  const allCycles = [...History.cycles(cycle, data0.txs, day, 36), cycle]
  const potRows = new Map<string, PotRow[]>()
  const countedIds = new Set(accounts.filter((a) => a.include).map((a) => a.id))
  for (const p of pots) {
    const spentIn = (c: { start: D; end: D }) => -data0.txs.filter((t) => countedIds.has(t.account) && t.date >= c.start && t.date <= c.end && cat.of(t) === p.cat).reduce((a, t) => a + t.amount, 0)
    const rows = potTimeline(p, allCycles, spentIn)
    if (p.closed === null && balancingDone(p, rows)) {
      const rest = rows.length ? rows[rows.length - 1].balance : 0
      await store.setSetting(potKey(p.id), potValue({ ...p, closed: today, outs: rest > 0 ? [...p.outs, { date: today, amount: rest }] : p.outs }))
      return null
    }
    const keep = rows.filter((r) => r.start !== cycle.start && !r.fixed)
    if (keep.length) {
      const dep = { ...p.dep }; for (const r of keep) dep[r.start] = r.deposit
      await store.setSetting(potKey(p.id), potValue({ ...p, dep })); return null
    }
    potRows.set(p.id, rows)
  }
  const potFx = potEffect(pots, potRows, cycle)
  const entries = Carry.parse(settings)
  const carriesAll = Carry.applied(entries, prevCycles.map((c) => c.start))
  const carries = Object.fromEntries(Object.entries(carriesAll).filter(([c]) => c in data.budgets))
  const reserves = parseReserves(settings)
  const deficitPlans = parseDeficitPlans(settings)
  const startsAll = History.cycles(cycle, data.txs, day, 12).reverse().map((c) => c.start)
  const repay = repaymentNow(deficitPlans, [cycle.start, ...startsAll])
  const release = releasedIn(reserves, cycle.start, cycle.end)
  const fc = computeForecast({ today, cycle, accounts, txs: data.txs, recs, budgets: data.budgets, category: cat.of, treat: treat.of, plans: data.plans, skipped, carries,
    aside: mergeAside(asideByTx(reserves), potFx.aside), release: release + potFx.release, repay, potDeposits: potFx.deposits, potOverflow: potFx.overflow })
  // a balancing pot follows the overrun of its budget in its cycle when a booking is corrected (sums of a cycle
  // are never final), but only down to it: never above what the user confirmed (new spending is a new decision).
  // Several pots of one budget and cycle share the overrun in the order they were made. Same numbers as the budget page.
  const groups = new Map<string, Pot[]>()
  for (const p of pots) if (p.from && p.closed === null) (groups.get(p.from + '|' + p.created) ?? groups.set(p.from + '|' + p.created, []).get(p.from + '|' + p.created)!).push(p)
  for (const ps of groups.values()) {
    const p0 = ps[0], c = allCycles.find((x) => x.start <= p0.created && p0.created <= x.end)
    if (!c) continue
    const limit = data.budgets[p0.from!] ?? 0
    const spentC = c.start === cycle.start ? fc.spendByCategory.get(p0.from!) ?? 0
      : History.split({ ...cycle, ...c }, p0.from!, data.txs, recs, countedIds, cat.of, treat.of, (t) => fc.countedPart.get(t.id) ?? t.amount).total
    let left = Math.max(0, spentC - limit)
    for (const p of ps) {
      const take = Math.min(p.cap ?? p.advance ?? 0, left); left -= take
      if (take !== (p.advance ?? 0)) { await store.setSetting(potKey(p.id), potValue({ ...p, advance: take, goal: take })); return null }
    }
  }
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
  if (!BETA && complete && Object.keys(data.budgets).length > 0) {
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
  return { data, settings, cat, recs, fc, avg, treat, accounts, pots, potRows, carryPending: pending, reserves, deficitPlans, prevStarts: startsAll, txs, accountName: new AccountNames(data.accounts), planOf, today }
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
