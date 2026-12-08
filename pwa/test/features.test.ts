import { describe, expect, it } from 'vitest'
import { make as D, minusDays } from '../src/core/dates'
import { Categorizer } from '../src/core/categories'
import { Cycles } from '../src/core/cycle'
import { computeForecast } from '../src/core/forecast'
import { detect, merge } from '../src/core/recurring'
import { readImport } from '../src/core/importers'
import { volksbankCsv, revolutCsv } from '../src/core/demo'
import { tx } from '../src/core/model'
import { planned } from '../src/core/planned'
import { asideByTx, parseReserves, reserveKey, reserveValue, reserveLeft, releasedIn, totalReserved } from '../src/core/reserve'
import { cumulative, cycleNets, deficitMonths, parseDeficitPlans, deficitValue, repaymentNow, repaidSoFar } from '../src/core/deficit'

const today = D(2026, 10, 18)
const vb = readImport(volksbankCsv(D(2026, 10, 15)), 'a.csv')
const rv = readImport(revolutCsv(D(2026, 10, 18)), 'b.csv')
const all = [...vb.txs, ...rv.txs]
const accounts = [...vb.accounts, ...rv.accounts]
const cat = new Categorizer({}, new Set(['DE44500105175407324931']))
const end: Record<string, string> = {}
for (const t of all) if (!end[t.account] || t.date > end[t.account]) end[t.account] = t.date
const found = detect(all, cat.of, (a) => end[a] ?? today).map((r) => ({ ...r, status: 'CONFIRMED' as const }))
const recs = merge(found, found, all)
const base = { today, cycle: Cycles.calendar(today), accounts, txs: all, recs, budgets: {}, category: cat.of }
const accId = vb.accounts[0].id

describe('money set aside (reserve)', () => {
  it('a gift put aside stays in the balance but not in the Spielraum', () => {
    const gift = tx({ id: 'gift1', account: accId, date: D(2026, 10, 10), amount: 100000, counterparty: 'Oma', purpose: 'Schenkung', bookingText: 'Gutschrift' })
    const accs = accounts.map((a) => (a.id === accId ? { ...a, balance: a.balance! + 100000 } : a))
    const withGift = { ...base, accounts: accs, txs: [...all, gift] }
    const open = computeForecast(withGift)
    const none = computeForecast(base)
    expect(open.free).toBe(none.free + 100000) // without a reserve the gift raises the Spielraum
    const aside = computeForecast({ ...withGift, aside: { gift1: 100000 } })
    expect(aside.free).toBe(none.free)
    expect(aside.setAside).toBe(100000)
    expect(aside.balance).toBe(open.balance)
    expect(aside.startBalance + aside.moneyIn + aside.fixedPaid + aside.variableSpent + aside.transfers + aside.excluded + aside.plannedPaid).toBe(aside.balance)
    // only a part put aside
    expect(computeForecast({ ...withGift, aside: { gift1: 60000 } }).free).toBe(none.free + 40000)
    // releasing 250 € into the cycle raises the Spielraum by exactly that
    expect(computeForecast({ ...withGift, aside: { gift1: 100000 }, release: 25000 }).free).toBe(none.free + 25000)
    // never more than the booking
    expect(computeForecast({ ...withGift, aside: { gift1: 999999 } }).setAside).toBe(100000)
  })
  it('expected income that is set aside on arrival is not Spielraum income', () => {
    const plan = planned({ id: 'p1', name: 'Gift Oma', amount: 1000000, date: D(2026, 10, 25), start: D(2026, 10, 1), setAside: true })
    const plain = { ...plan, setAside: false }
    const a = computeForecast({ ...base, plans: [plan] }), b = computeForecast({ ...base, plans: [plain] }), n = computeForecast(base)
    expect(b.free).toBe(n.free + 1000000)
    expect(a.free).toBe(n.free)
    expect(a.plannedOpenAside).toBe(1000000)
    expect(a.endBalance).toBe(n.endBalance + 1000000) // the money will be there
  })
  it('settings round trip and release bookkeeping', () => {
    const r = { id: 'x1', name: 'Gift', amount: 100000, date: D(2026, 10, 10), tx: 'gift1', plan: '', note: 'for the roof', releases: [{ date: D(2026, 11, 3), amount: 20000 }] }
    const back = parseReserves({ [reserveKey('x1')]: reserveValue(r), 'reserve:bad': '{not json', other: 'x' })
    expect(back).toEqual([r])
    expect(reserveLeft(r)).toBe(80000)
    expect(totalReserved(back)).toBe(80000)
    expect(asideByTx(back)).toEqual({ gift1: 100000 })
    expect(releasedIn(back, D(2026, 11, 1), D(2026, 11, 30))).toBe(20000)
    expect(releasedIn(back, D(2026, 10, 1), D(2026, 10, 31))).toBe(0)
  })
})

describe('deficit', () => {
  it('cycle results, cumulative deficit and repayment over cycles', () => {
    const cyc = Cycles.calendar(today)
    const nets = cycleNets({ accounts, txs: all, recs, category: cat.of }, cyc, 1, D(2026, 1, 1), D(2026, 10, 15))
    expect(nets.length).toBeGreaterThanOrEqual(3)
    expect(nets[nets.length - 1].running).toBe(true)
    const done = nets.filter((n) => !n.running)
    // every complete cycle's net is income − spending of exactly that cycle
    for (const n of done) {
      const fc = computeForecast({ ...base, today: n.cycle.end, cycle: n.cycle })
      expect(n.net).toBe(fc.moneyIn + fc.fixedPaid + fc.variableSpent + fc.plannedPaid)
    }
    expect(cumulative(nets)).toBe(done.reduce((s, n) => s + n.net, 0))
    expect(deficitMonths(nets)).toBe(done.filter((n) => n.net < 0).reduce((s, n) => s - n.net, 0))
    // the running cycle is not part of the cumulative result
    expect(done.every((n) => !n.running)).toBe(true)
  })
  it('paying a deficit back over 3 cycles', () => {
    const p = { id: 'd1', name: 'Deficit 2026', amount: 100000, from: D(2026, 11, 1), cycles: 3 }
    expect(parseDeficitPlans({ 'deficit:d1': deficitValue(p) })).toEqual([p])
    const starts = (cur: string, ...prev: string[]) => [cur, ...prev]
    expect(repaymentNow([p], starts(D(2026, 10, 1)))).toBe(0) // not started yet
    expect(repaymentNow([p], starts(D(2026, 11, 1), D(2026, 10, 1)))).toBe(-33333)
    expect(repaymentNow([p], starts(D(2026, 12, 1), D(2026, 11, 1), D(2026, 10, 1)))).toBe(-33333)
    expect(repaymentNow([p], starts(D(2027, 1, 1), D(2026, 12, 1), D(2026, 11, 1)))).toBe(-33334) // the rounding rest
    expect(repaymentNow([p], starts(D(2027, 2, 1), D(2027, 1, 1), D(2026, 12, 1), D(2026, 11, 1)))).toBe(0) // done
    expect(repaidSoFar(p, starts(D(2026, 12, 1), D(2026, 11, 1)))).toBe(66666)
    // repaying makes the Spielraum smaller by the share, the balance stays
    const n = computeForecast(base), r = computeForecast({ ...base, repay: -33333 })
    expect(r.free).toBe(n.free - 33333)
    expect(r.balance).toBe(n.balance)
    expect(minusDays(today, 1)).toBe(D(2026, 10, 17))
  })
})
