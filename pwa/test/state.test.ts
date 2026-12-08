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
    expect(s.fc.plans.length).toBe(4)
    expect(s.fc.refundsOpen).toBe(12190)
    console.log('demo state: free', s.fc.free, 'cycle', s.fc.cycle.mode, s.fc.start, s.fc.end, 'recs', s.recs.length)
  })
})
