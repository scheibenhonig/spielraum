import { describe, expect, it } from 'vitest'
import { type Pot, autoDeposit, cyclesUntil, parsePots, potAhead, potEffect, potKey, potTimeline, potValue } from '../src/core/pots'

const pot = (o: Partial<Pot>): Pot => ({ id: 'p1', name: 'Urlaub', cat: 'c_urlaub', goal: 200000, date: '2027-07-10', monthly: null, created: '2026-12-01', closed: null, initial: 0, dep: {}, adds: [], outs: [], ...o })
const months = (from: string, n: number) => Array.from({ length: n }, (_, i) => { const d = new Date(from + 'T00:00:00Z'); d.setUTCMonth(d.getUTCMonth() + i); const s = d.toISOString().slice(0, 10); const e = new Date(d); e.setUTCMonth(e.getUTCMonth() + 1); e.setUTCDate(0); return { start: s, end: e.toISOString().slice(0, 10) } })

describe('pots', () => {
  it('are stored as settings and read back', () => {
    const p = pot({ dep: { '2026-12-01': 15000 }, adds: [{ date: '2026-12-05', amount: 5000, tx: 't1' }], outs: [{ date: '2026-12-06', amount: 1000 }] })
    expect(parsePots({ [potKey('p1')]: potValue(p), 'pot:broken': '{' })).toEqual([p])
  })
  it('deposit with a date: what is missing over the cycles left (whole euros)', () => {
    expect(cyclesUntil('2026-12-01', '2027-07-10')).toBe(7)
    expect(autoDeposit(pot({}), 0, '2026-12-01')).toBe(25000)        // 2000 € / 8 cycles
    expect(autoDeposit(pot({}), 40000, '2026-12-01')).toBe(20000)    // 1600 € / 8
    expect(autoDeposit(pot({ date: null, goal: null, monthly: 5000 }), 0, '2026-12-01')).toBe(5000)
  })
  it('less this month, more in the next ones — the goal is still reached', () => {
    const p = pot({ dep: { '2026-12-01': 5000 } })               // only 50 € in December
    const rows = potTimeline(p, months('2026-12-01', 8), () => 0)
    expect(rows[0].deposit).toBe(5000)
    expect(rows[1].deposit).toBe(Math.ceil((200000 - 5000) / 7 / 100) * 100)
    expect(rows.at(-1)!.balance).toBeGreaterThanOrEqual(200000)
  })
  it('holiday costs 2,300 €: the pot goes to −300 € and is paid back over 3 cycles', () => {
    const p = pot({})
    const cs = months('2026-12-01', 11)
    const rows = potTimeline(p, cs, (c) => (c.start === '2027-07-01' ? 230000 : 0))
    const july = rows.find((r) => r.start === '2027-07-01')!
    expect(july.balance).toBe(-30000)
    const after = rows.filter((r) => r.start > '2027-07-01')
    expect(after.map((r) => r.deposit)).toEqual([10000, 10000, 10000])
    expect(after.at(-1)!.balance).toBe(0)
  })
  it('effect on the running cycle: deposit out, booking part aside, taken out back in', () => {
    const p = pot({ adds: [{ date: '2026-12-03', amount: 20000, tx: 'gift' }, { date: '2026-12-04', amount: 1000, tx: '' }], outs: [{ date: '2026-12-20', amount: 3000 }] })
    const c = months('2026-12-01', 1)[0]
    const rows = new Map([[p.id, potTimeline(p, [c], () => 0)]])
    const e = potEffect([p], rows, c)
    expect(e.deposits).toBe(rows.get('p1')![0].deposit + 1000)
    expect(e.aside).toEqual({ gift: 20000 })
    expect(e.release).toBe(3000)
  })
  it('looks ahead to the goal', () => {
    const a = potAhead(pot({}), 25000, '2026-12-01')
    expect(a.length).toBe(7)
    expect(a.at(-1)!.goal).toBe(true)
    expect(a.at(-1)!.balance).toBeGreaterThanOrEqual(200000)
  })
})
