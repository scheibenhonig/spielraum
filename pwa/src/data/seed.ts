import { type D } from '../core/dates'
import { demoFiles, demoSetup } from '../core/demo'
import { readImport } from '../core/importers'
import { cashAccount } from '../core/manual'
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
  await store.setSetting('demo_confirm', '1')
}
