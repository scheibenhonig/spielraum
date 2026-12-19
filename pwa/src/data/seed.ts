import { type D } from '../core/dates'
import { demoFiles, demoSetup } from '../core/demo'
import { readImport } from '../core/importers'
import { cashAccount, manualBooking, MANUAL_PREFIX, CASH } from '../core/manual'
import { minusDays, plusMonths } from '../core/dates'
import { type Pot, potKey, potValue } from '../core/pots'
import { BETA } from '../channel'
import type { Store } from './store'

/** fills [store] (empty) with the demo data for [today]; [tr] gives the names of its plans in the user's language */
export async function seedDemo(store: Store, today: D, tr?: (s: string) => string) {
  await store.wipe()
  for (const [name, bytes] of demoFiles(today)) await store.addImport(readImport(bytes, name), today)
  const setup = demoSetup(today, (await store.load()).txs, tr)
  for (const [c, v] of Object.entries(setup.budgets)) await store.setBudget(c, v)
  for (const p of setup.plans) await store.savePlan(p)
  if (setup.manual.length > 0) await store.saveAccount(cashAccount())
  for (const t of setup.manual) await store.addManualTx(t)
  if (BETA) {
    // a realistic overrun to try "make it up later": a winter coat in a 90 € shopping budget
    await store.addManualTx({ ...manualBooking(CASH, minusDays(today, 4), -17900, tr ? tr('Winter coat') : 'Winter coat', '', 'shopping'), id: MANUAL_PREFIX + 'demo-coat' })
    // pots: a holiday with a date (part saved already) and an emergency fund without a date
    const pot = (id: string, name: string, o: Partial<Pot>): Pot => ({ id, name, cat: id, goal: null, date: null, monthly: null, created: today, closed: null, initial: 0, dep: {}, adds: [], outs: [], ...o })
    const pots = [
      pot('c_demo_holiday', tr ? tr('Holiday') : 'Holiday', { goal: 180000, date: plusMonths(today, 7), initial: 60000 }),
      pot('c_demo_emergency', tr ? tr('Emergency fund') : 'Emergency fund', { goal: 300000, monthly: 10000, initial: 120000 }),
    ]
    for (const p of pots) { await store.setSetting('cat:' + p.cat, '💰|' + p.name); await store.setSetting(potKey(p.id), potValue(p)) }
  }
  await store.setSetting('demo_confirm', '1')
}
