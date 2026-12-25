import { describe, expect, it } from 'vitest'
import { type Pot, autoDeposit, balancingDone, cyclesUntil, monthsToGoal, parsePots, perCycleFor, potAhead, potEffect, potKey, potReleaseIn, potTimeline, potValue } from '../src/core/pots'

const pot = (o: Partial<Pot>): Pot => ({ id: 'p1', name: 'Urlaub', cat: 'c_urlaub', goal: 200000, date: '2027-07-10', monthly: null, created: '2026-12-01', closed: null, initial: 0, dep: {}, adds: [], outs: [], ...o })
const months = (from: string, n: number) => Array.from({ length: n }, (_, i) => { const d = new Date(from + 'T00:00:00Z'); d.setUTCMonth(d.getUTCMonth() + i); const s = d.toISOString().slice(0, 10); const e = new Date(d); e.setUTCMonth(e.getUTCMonth() + 1); e.setUTCDate(0); return { start: s, end: e.toISOString().slice(0, 10) } })
const cs = months('2026-12-01', 10) // Dec … Sep
const spend = (m: Record<string, number>) => (c: { start: string }) => m[c.start] ?? 0

describe('pots', () => {
  it('are stored as settings and read back', () => {
    const p = pot({ dep: { '2026-12-01': 15000 }, adds: [{ date: '2026-12-05', amount: 5000, tx: 't1' }], outs: [{ date: '2026-12-06', amount: 1000 }] })
    expect(parsePots({ [potKey('p1')]: potValue(p), 'pot:broken': '{' })).toEqual([p])
  })
  it('deposit with a date: what is missing of the goal over the cycles left (whole euros)', () => {
    expect(cyclesUntil('2026-12-01', '2027-07-10')).toBe(7)
    expect(autoDeposit(pot({}), 0, '2026-12-01')).toBe(25000)
    expect(autoDeposit(pot({}), 40000, '2026-12-01')).toBe(20000)
    expect(autoDeposit(pot({}), 0, '2027-08-01')).toBe(0)
    expect(autoDeposit(pot({ date: null, goal: null, monthly: 5000 }), 0, '2026-12-01')).toBe(5000)
  })
  it('less this month, more in the next ones — the goal is still reached', () => {
    const rows = potTimeline(pot({ dep: { '2026-12-01': 5000 } }), cs.slice(0, 8), () => 0)
    expect(rows[0].deposit).toBe(5000)
    expect(rows.at(-1)!.funded).toBeGreaterThanOrEqual(200000)
  })
  it('holiday costs 2,300 €: 2,000 € from the pot, 300 € in July’s Spielraum, nothing after', () => {
    const rows = potTimeline(pot({}), cs, spend({ '2027-07-01': 230000 }))
    const july = rows.find((r) => r.start === '2027-07-01')!
    expect(july.overflow).toBe(30000)
    expect(july.balance).toBe(0)
    expect(rows.filter((r) => r.start > '2027-07-01').map((r) => r.deposit)).toEqual([0, 0])
  })
  it('flight paid early (640 € in March with 400 € in the pot): advanced, not in the Spielraum, deposits unchanged', () => {
    const plain = potTimeline(pot({}), cs, () => 0)
    const rows = potTimeline(pot({}), cs, spend({ '2027-03-01': 64000 }))
    const march = rows.find((r) => r.start === '2027-03-01')!
    expect(march.overflow).toBe(0)
    expect(march.balance).toBe(march.funded - 64000)
    expect(rows.map((r) => r.deposit)).toEqual(plain.map((r) => r.deposit))
    expect(rows.find((r) => r.start === '2027-07-01')!.balance).toBe(200000 - 64000)
  })
  it('more than the whole goal before the date: the part beyond the goal counts in the Spielraum', () => {
    const rows = potTimeline(pot({}), cs, spend({ '2027-03-01': 250000 }))
    expect(rows.find((r) => r.start === '2027-03-01')!.overflow).toBe(50000)
  })
  it('without a goal: no advance', () => {
    const rows = potTimeline(pot({ goal: null, date: null, monthly: 5000 }), cs.slice(0, 2), spend({ '2027-01-01': 12000 }))
    expect(rows[1].overflow).toBe(2000)
    expect(rows[1].balance).toBe(0)
  })
  it('effect on the running cycle: deposit and overflow out, booking part aside, taken out back in', () => {
    const p = pot({ adds: [{ date: '2026-12-03', amount: 20000, tx: 'gift' }, { date: '2026-12-04', amount: 1000, tx: '' }], outs: [{ date: '2026-12-20', amount: 3000 }] })
    const c = cs[0]
    const rows = new Map([[p.id, potTimeline(p, [c], () => 0)]])
    const e = potEffect([p], rows, c)
    expect(e.deposits).toBe(rows.get('p1')![0].deposit + 1000)
    expect(e.aside).toEqual({ gift: 20000 })
    expect(e.release).toBe(3000)
    expect(e.overflow).toBe(0)
  })
  it('looks ahead to the goal', () => {
    const a = potAhead(pot({}), { funded: 25000, balance: 25000 }, '2026-12-01')
    expect(a.length).toBe(7)
    expect(a.at(-1)!.goal).toBe(true)
    expect(a.at(-1)!.balance).toBeGreaterThanOrEqual(200000)
  })
})

describe('pots, simplified', () => {
  it('without a date: a fixed deposit until the goal is reached, then nothing', () => {
    const p = pot({ name: 'Notgroschen', goal: 30000, date: null, monthly: 10000 })
    const rows = potTimeline(p, cs.slice(0, 5), () => 0)
    expect(rows.map((r) => r.deposit)).toEqual([10000, 10000, 10000, 0, 0])
    expect(rows.at(-1)!.balance).toBe(30000)
  })
  it('a balancing pot: it advances the budget overrun in its cycle, the next cycles pay it back, then it is done', () => {
    const p = pot({ name: 'Ausgleich Lebensmittel', goal: 8000, date: '2027-01-31', advance: 8000, from: 'groceries', dep: { '2026-12-01': 0 } })
    const rows = potTimeline(p, cs.slice(0, 3), () => 0)
    expect(rows[0].balance).toBe(-8000)
    expect(rows.map((r) => r.deposit)).toEqual([0, 8000, 0])
    expect(rows[1].balance).toBe(0)
    const e = potEffect([p], new Map([[p.id, rows.slice(0, 1)]]), cs[0])
    expect(e.release).toBe(8000)
    expect(e.deposits).toBe(0)
    expect(balancingDone(p, rows.slice(0, 2))).toBe(true)
  })
  it('the wizard: months to the goal, and per cycle for a date', () => {
    expect(monthsToGoal(200000, 0, 15000)).toBe(14)
    expect(monthsToGoal(200000, 0, 0)).toBeNull()
    expect(perCycleFor(200000, '2026-12-01', '2027-07-10')).toBe(25000)
    expect(perCycleFor(200000, '2026-12-01', '2027-08-10')).toBe(22300)
  })
})

describe('data format', () => {
  it('refuses data from a newer version', async () => {
    const { tooNew, formatOf, DATA_FORMAT } = await import('../src/core/dataformat')
    expect(formatOf({})).toBe(1)
    expect(tooNew({})).toBe(false)
    expect(tooNew({ data_format: String(DATA_FORMAT) })).toBe(false)
    expect(tooNew({ data_format: String(DATA_FORMAT + 1) })).toBe(true)
  })
  it('gives back into the Spielraum: a balancing pot in its first cycle, money taken out in its cycle', () => {
    const dec = cs[0], jan = cs[1]
    const bal = pot({ goal: 5251, date: '2027-01-31', advance: 5251, from: 'groceries', cap: 5251 })
    expect(potReleaseIn(bal, dec)).toBe(5251)
    expect(potReleaseIn(bal, jan)).toBe(0)
    expect(potReleaseIn(pot({ advance: 60000, from: '' }), dec)).toBe(0) // a deficit pot gives no relief
    const out = pot({ outs: [{ date: '2026-12-06', amount: 1000 }, { date: '2027-01-02', amount: 300 }] })
    expect(potReleaseIn(out, dec)).toBe(1000)
    expect(potEffect([bal, out], new Map(), dec).release).toBe(6251)
  })
})

describe('wealth over time', () => {
  it('works the accounts back from today and keeps the first investment value before it was entered', async () => {
    const { wealthTimeline } = await import('../src/core/wealth')
    const { account, tx } = await import('../src/core/model')
    const accs = [account({ id: 'a', name: 'A', currency: 'EUR', include: true, balance: 100000 }), account({ id: 'b', name: 'B', currency: 'EUR', include: false, balance: 50000 })]
    const txs = [tx({ id: '1', account: 'a', date: '2026-10-01', amount: 200000 }), tx({ id: '2', account: 'a', date: '2026-10-10', amount: -50000 }), tx({ id: '3', account: 'b', date: '2026-10-12', amount: 20000 })]
    const assets = [{ id: 'x', name: 'ETF', kind: 'SECURITIES' as const, value: 300000, asOf: '2026-10-15', note: '' }]
    const pts = wealthTimeline(accs, txs, assets, [{ assetId: 'x', date: '2026-10-05', value: 250000 }], '2026-10-18')
    const at = (d: string) => pts.find((p) => p[0] === d)?.[1]
    expect(pts[0][0]).toBe('2026-10-01')
    expect(at('2026-10-18')).toBe(100000 + 50000 + 300000)
    // on 1 Oct: A had 150000 (before −500 € later), B 30000 (before +200 € later), the ETF its first value
    expect(at('2026-10-01')).toBe(150000 + 30000 + 250000)
    expect(at('2026-10-11')).toBe(100000 + 30000 + 250000)
  })
})
