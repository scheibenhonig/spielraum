import { describe, expect, it } from 'vitest'
import { make as D } from '../src/core/dates'
import { Cycles } from '../src/core/cycle'
import { computeForecast } from '../src/core/forecast'
import { account, rec, tx } from '../src/core/model'
import { planned } from '../src/core/planned'
import { Categorizer } from '../src/core/categories'
import { type Pot, autoDeposit, potTimeline, potEffect, balancingDone } from '../src/core/pots'

// invariants from the reviews (2026-12-19), adapted to Spielraum's rules
const today = D(2026, 11, 20)
const cycle = Cycles.calendar(today)
const giro = account({ id: 'giro', name: 'Giro', balance: 200000, balanceDate: today })
const savings = account({ id: 'sav', name: 'Tagesgeld', balance: 500000, balanceDate: today, include: false })
const cat = new Categorizer({}, new Set(['DE11', 'DE22']))
const base = { today, cycle, accounts: [giro, savings], recs: [], budgets: {}, category: cat.of }
const t = (id: string, day: number, amount: number, o: object = {}) => tx({ id, account: 'giro', date: D(2026, 11, day), amount, ...o })
const pot = (o: Partial<Pot>): Pot => ({ id: 'p', name: 'Urlaub', cat: 'c_u', goal: 200000, date: '2027-03-10', monthly: null, created: '2026-11-01', closed: null, initial: 0, dep: {}, adds: [], outs: [], ...o })
const months = (from: string, n: number) => Array.from({ length: n }, (_, i) => { const d = new Date(from + 'T00:00:00Z'); d.setUTCMonth(d.getUTCMonth() + i); const s = d.toISOString().slice(0, 10); const e = new Date(d); e.setUTCMonth(e.getUTCMonth() + 1); e.setUTCDate(0); return { start: s, end: e.toISOString().slice(0, 10) } })

describe('invariants', () => {
  it('own transfers are neutral; money from an account that does not count raises the Spielraum (symmetric)', () => {
    const salary = t('s', 1, 300000, { counterparty: 'ACME Gehalt', purpose: 'Gehalt' })
    const freeBase = computeForecast({ ...base, txs: [salary] }).free
    const out = t('o', 5, -100000, { iban: 'DE22', counterparty: 'Ich' })
    const back = t('b', 6, 100000, { iban: 'DE22', counterparty: 'Ich' })
    expect(computeForecast({ ...base, txs: [salary, out] }).free).toBe(freeBase - 100000)
    expect(computeForecast({ ...base, txs: [salary, out, back] }).free).toBe(freeBase)
  })

  it('a budget is never counted twice: open recurring payments and spending of its category take at most the budget', () => {
    const r = rec({ id: 'r1', key: 'bahn', sign: -1, name: 'Deutsche Bahn', period: 'MONTHLY', amount: -4900, lastDate: D(2026, 10, 25), category: 'transport', account: 'giro', status: 'CONFIRMED', count: 4 })
    const fuel = t('f', 3, -12000, { counterparty: 'Aral Tankstelle' })
    const without = computeForecast({ ...base, txs: [fuel], recs: [r] })
    const withBudget = computeForecast({ ...base, txs: [fuel], recs: [r], budgets: { transport: 25000, car: 25000 } })
    // car: 250 € budget, 120 € fuel → 130 € reserve; transport: 250 € budget, 49 € open recurring → 201 € reserve
    expect(withBudget.budgetReserve).toBe(13000 + 20100)
    expect(without.free - withBudget.free).toBe(13000 + 20100)
  })

  it('planned payments stay outside budgets (a planned sofa does not use the shopping budget, open or paid)', () => {
    const sofa = planned({ id: 'sofa', name: 'Sofa', amount: -39000, date: D(2026, 11, 25), start: D(2026, 11, 1), category: 'shopping' })
    const open = computeForecast({ ...base, txs: [], plans: [sofa], budgets: { shopping: 9000 } })
    expect(open.budgetReserve).toBe(9000)
    expect(open.plannedOpen).toBe(-39000)
    const paidTx = t('ikea', 22, -39000, { counterparty: 'IKEA' })
    const paid = computeForecast({ ...base, txs: [paidTx], plans: [{ ...sofa, matched: ['ikea'] }], budgets: { shopping: 9000 } })
    expect(paid.budgetReserve).toBe(9000)
    expect(paid.free).toBe(open.free)
  })

  it('pot balance = initial + deposits + put in − taken out − what the pot paid; never below −goal before the date, never below 0 after', () => {
    const p = pot({ adds: [{ date: '2026-12-05', amount: 5000, tx: '' }], outs: [{ date: '2027-01-10', amount: 2000 }] })
    const cs = months('2026-11-01', 7)
    const spend: Record<string, number> = { '2026-12-01': 64000, '2027-03-01': 250000, '2027-04-01': 9000 }
    const rows = potTimeline(p, cs, (c) => spend[c.start] ?? 0)
    let bal = p.initial
    for (const r of rows) {
      bal += r.deposit + r.adds - r.outs - (r.spent - r.overflow)
      expect(r.balance).toBe(bal)
      expect(r.overflow).toBeGreaterThanOrEqual(0)
      if (r.start <= '2027-03-01') expect(r.balance).toBeGreaterThanOrEqual(-p.goal!)
      else expect(r.balance).toBeGreaterThanOrEqual(0)
    }
  })

  it('the deposits reach the goal exactly (no rounding overshoot, cents included)', () => {
    const p = pot({ goal: 10050, date: '2027-01-15' })
    const rows = potTimeline(p, months('2026-11-01', 3), () => 0)
    expect(rows.map((r) => r.deposit)).toEqual([3400, 3400, 3250])
    expect(rows.at(-1)!.funded).toBe(10050)
    expect(autoDeposit(p, 10050, '2027-01-01')).toBe(0)
  })

  it('a balancing pot is zero over its life, also when a correction makes the overrun smaller', () => {
    // overrun 120 € in November, made up over Dec + Jan; in December (40 € paid) a correction leaves 30 €
    const created = pot({ name: 'Ausgleich', goal: 12000, date: '2027-01-31', advance: 12000, cap: 12000, from: 'groceries', dep: { '2026-11-01': 0, '2026-12-01': 4000 } })
    const corrected = { ...created, advance: 3000, goal: 3000 }
    const rows = potTimeline(corrected, months('2026-11-01', 2), () => 0)
    expect(balancingDone(corrected, rows)).toBe(true)
    const rest = rows.at(-1)!.balance           // paid in beyond the overrun → back into the Spielraum when it closes
    const relief = potEffect([corrected], new Map([[corrected.id, rows]]), months('2026-11-01', 1)[0]).release
    expect(relief - 4000 + rest).toBe(0)
  })

  it('money expected back: over its life it costs exactly what did not come back', () => {
    // 200 € paid, 150 € expected back → 50 € count; 100 € come back and it is closed → the missing 50 € count then
    const pay = t('concert', 3, -20000, { counterparty: 'Eventim' })
    const refund = planned({ id: 'rf', name: 'Freunde', amount: 15000, date: D(2026, 11, 30), start: D(2026, 11, 3), origin: 'concert' })
    const fc1 = computeForecast({ ...base, txs: [pay], plans: [refund] })
    const nothing = computeForecast({ ...base, txs: [] })
    expect(nothing.free - fc1.free).toBe(5000)
    const back1 = t('a1', 10, 5000, { counterparty: 'Anna' }), back2 = t('a2', 11, 5000, { counterparty: 'Ben' })
    const closed = { ...refund, matched: ['a1', 'a2'], closed: D(2026, 11, 20) }
    const fc2 = computeForecast({ ...base, txs: [pay, back1, back2], plans: [closed] })
    expect(nothing.free - fc2.free).toBe(20000 - 10000)
  })
})
