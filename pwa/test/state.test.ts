import 'fake-indexeddb/auto'
import { describe, expect, it } from 'vitest'
import { Store } from '../src/data/store'
import { seedDemo } from '../src/data/seed'
import { computeState } from '../src/data/compute'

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
})
