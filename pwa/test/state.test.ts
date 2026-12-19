import 'fake-indexeddb/auto'
import { describe, expect, it } from 'vitest'
import { Store } from '../src/data/store'
import { seedDemo } from '../src/data/seed'
import { computeState } from '../src/data/compute'
import { plusMonths } from '../src/core/dates'
import { potKey, potValue } from '../src/core/pots'
import { planned } from '../src/core/planned'

describe('state from the demo profile (IndexedDB)', () => {
  it('seeds, detects, confirms and computes', async () => {
    const store = await new Store('t1').open()
    await seedDemo(store, '2026-10-18')
    const s = await computeState(store, '2026-10-18')
    expect(s.data.txs.length).toBeGreaterThan(50)
    expect(s.recs.filter((r) => r.status === 'CONFIRMED').length).toBeGreaterThanOrEqual(4)
    // the "save up" plan (bike) became a pot on first start, next to the demo's holiday and emergency pots
    expect(s.fc.plans.length).toBe(3)
    expect(s.pots.map((p) => p.name).sort()).toEqual(['Bike', 'Emergency fund', 'Holiday'])
    expect(s.settings['migrated_pots4']).toBe('1')
    expect(s.settings['data_format']).toBe('2')
    expect(s.fc.refundsOpen).toBe(12190)
    console.log('demo state: free', s.fc.free, 'cycle', s.fc.cycle.mode, s.fc.start, s.fc.end, 'recs', s.recs.length)
  })

  it('migrates a carried budget result only once (a pot budget keeps it, no extra "Rest" pot)', async () => {
    const store = await new Store('t2').open()
    await seedDemo(store, '2026-10-18')
    const s0 = await computeState(store, '2026-10-18')
    // a 1.10 state: leisure carries both ways (becomes a pot budget), shopping only overruns
    const prev = plusMonths(s0.fc.cycle.start, -1)
    for (const k of ['migrated_pots2', 'migrated_pots3', 'migrated_pots4']) await store.setSetting(k, null)
    await store.setBudget('leisure', 6000); await store.setSetting('carrycat:leisure', 'BOTH')
    await store.setSetting(`carry:leisure:${prev}`, '2500|1')
    await store.setBudget('shopping', 8000); await store.setSetting('carrycat:shopping', 'OVERRUNS')
    await store.setSetting(`carry:shopping:${prev}`, '-1200|1')
    const s = await computeState(store, '2026-10-18')
    const names = s.pots.map((p) => p.name)
    expect(names.filter((n) => n.includes('Rest'))).toEqual([])
    expect(s.pots.find((p) => p.id === 'b_leisure')?.initial).toBe(2500)
    expect(names.some((n) => n.startsWith('Ausgleich'))).toBe(true)
  })
  it('settles with many pots from earlier cycles (e.g. a restored backup): their deposits are kept in one round', async () => {
    const store = await new Store('t3').open()
    await seedDemo(store, '2026-10-18')
    await computeState(store, '2026-10-18')
    for (let i = 0; i < 30; i++) await store.setSetting(potKey('x' + i), potValue({ id: 'x' + i, name: 'Topf ' + i, cat: 'x' + i, goal: 100000, date: '2027-06-30', monthly: null, created: '2026-05-01', closed: null, initial: 0, dep: {}, adds: [], outs: [] }))
    const s = await computeState(store, '2026-10-18')
    expect(s.pots.filter((p) => p.id.startsWith('x')).length).toBe(30)
    expect(Object.keys(s.pots.find((p) => p.id === 'x0')!.dep).length).toBeGreaterThanOrEqual(5)
  })
  it('income put into a pot on arrival, its booking already there: one pot, and it settles (no reserve made again)', async () => {
    const store = await new Store('t4').open()
    await seedDemo(store, '2026-10-18')
    const s0 = await computeState(store, '2026-10-18')
    const t = s0.data.txs.filter((x) => x.amount > 0).sort((a, b) => b.amount - a.amount)[0]
    await store.savePlan(planned({ id: 'gift', name: 'Geschenk', amount: t.amount, date: t.date, start: '2026-08-01', setAside: true, matched: [t.id] }))
    const s = await computeState(store, '2026-10-18')
    expect(s.pots.filter((p) => p.name === 'Geschenk').length).toBe(1)
    expect(s.reserves.length).toBe(0)
  })
})
