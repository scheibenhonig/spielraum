import 'fake-indexeddb/auto'
import { describe, expect, it } from 'vitest'
import { Store } from '../src/data/store'
import { seedDemo } from '../src/data/seed'
import { computeState } from '../src/data/compute'
import { plusDays, plusMonths } from '../src/core/dates'
import { potKey, potValue, type Pot } from '../src/core/pots'
import { planned } from '../src/core/planned'
import { Carry } from '../src/core/carry'
import { deficitValue } from '../src/core/deficit'
import { reserveKey, reserveValue } from '../src/core/reserve'
import { CASH, manualBooking } from '../src/core/manual'

/**
 * The state must settle: computeState may write (migrations, pots, reserves) but a second start must not
 * write anything again. A loop here showed as "state did not settle" after an update or a restore
 * (1.11: income put into a pot on arrival, many older pots), and an old app version could not be left.
 */
const WRITES = ['setSetting', 'setBudget', 'savePlan', 'deletePlan', 'setTxCategory', 'setTxFlag', 'setRule', 'setRec', 'addManualTx', 'deleteTx'] as const

async function writesOfAnotherStart(store: Store, today: string): Promise<string[]> {
  const out: string[] = []
  const s = store as unknown as Record<string, (...a: unknown[]) => Promise<unknown>>
  const orig = Object.fromEntries(WRITES.filter((m) => typeof s[m] === 'function').map((m) => [m, s[m]]))
  for (const [m, f] of Object.entries(orig)) s[m] = (...a: unknown[]) => { out.push(`${m} ${JSON.stringify(a).slice(0, 160)}`); return f.apply(store, a) }
  try { await computeState(store, today) } finally { Object.assign(s, orig) }
  return out
}

/** starts on [days] after each other: each settles, and the next start on the same day writes nothing */
async function expectSettles(store: Store, days: string[]) {
  for (const d of days) {
    await computeState(store, d)
    expect(await writesOfAnotherStart(store, d), `second start on ${d}`).toEqual([])
  }
}

const TODAY = '2026-10-18'
const later = [TODAY, plusDays(TODAY, 1), plusMonths(TODAY, 1), plusMonths(TODAY, 3)]

describe('the state settles (no endless loop after an update or a restore)', () => {
  it('demo', async () => {
    const store = await new Store('settle1').open()
    await seedDemo(store, TODAY)
    await expectSettles(store, later)
  })

  it('data of 1.10: carry-over, deficit plan, money set aside, save-up plans, gifts put aside on arrival', async () => {
    const store = await new Store('settle2').open()
    await seedDemo(store, TODAY)
    await store.setSetting(Carry.PER_CATEGORY + 'leisure', 'BOTH')
    await store.setSetting(Carry.MODE, 'OVERRUNS')
    await store.setSetting(Carry.key('shopping', '2026-09-15'), Carry.value(-4000, 1))
    await store.setSetting(Carry.key('groceries', '2026-09-15'), Carry.value(2500, 1))
    await store.setSetting('deficit:d1', deficitValue({ id: 'd1', name: 'Deficit', amount: 60000, from: '2026-09-15', cycles: 3 }))
    await store.setSetting(reserveKey('r1'), reserveValue({ id: 'r1', name: 'Gift', amount: 30000, date: '2026-08-02', tx: '', plan: '', note: '', releases: [{ date: '2026-09-20', amount: 5000 }] }))
    // two gifts expected and put aside on arrival; both arrived (the loop of 1.11.0)
    for (const [i, d, a] of [[1, '2026-10-10', 2500000], [2, '2026-10-12', 15000]] as const) {
      await store.addManualTx({ ...manualBooking(CASH, d, a, `Schenkung ${i}`, '', null), id: `man:gift${i}` })
      await store.savePlan(planned({ id: `p_gift${i}`, name: `Schenkung ${i}`, amount: a, date: d, start: '2026-10-01', setAside: true, hint: `schenkung ${i}` }))
    }
    await expectSettles(store, later)
    const s = await computeState(store, TODAY)
    expect(s.pots.filter((p) => p.name.startsWith('Schenkung')).length).toBe(2)
  })

  it('many older pots (a restored backup)', async () => {
    const store = await new Store('settle3').open()
    await seedDemo(store, TODAY)
    for (let i = 0; i < 9; i++) {
      const id = `c_old${i}`
      const p: Pot = { id, name: `Old ${i}`, cat: id, goal: 100000 + i * 10000, date: i % 2 ? plusMonths(TODAY, i) : null, monthly: i % 2 ? null : 5000,
        created: plusMonths(TODAY, -10 + i), closed: null, initial: 0, dep: {}, adds: [], outs: [] }
      await store.setSetting('cat:' + id, '💰|' + p.name)
      await store.setSetting(potKey(id), potValue(p))
    }
    await expectSettles(store, later)
  })
})
