import { type IDBPDatabase, openDB } from 'idb'
import type { Account, ImportResult, RecItem, RecStatus, Treat, Tx } from '../core/model'
import { newerAccount } from '../core/importers'
import type { Planned } from '../core/planned'
import type { Asset, AssetValue } from '../core/wealth'
import { ns } from '../channel'
import type { D } from '../core/dates'

export interface Data {
  accounts: Account[]
  txs: Tx[]
  /** counterparty group key → category */
  rules: Record<string, string>
  /** category → monthly limit (cents) */
  budgets: Record<string, number>
  recs: RecItem[]
  plans: Planned[]
  assets: Asset[]
  assetValues: AssetValue[]
  settings: Record<string, string>
}

export const emptyData = (): Data => ({ accounts: [], txs: [], rules: {}, budgets: {}, recs: [], plans: [], assets: [], assetValues: [], settings: {} })

/** IndexedDB object stores, one per table of the Android app's SQLite database (same names). */
const STORES: [string, string | string[]][] = [
  ['tx', 'id'], ['account', 'id'], ['recurring', 'id'], ['budget', 'category'], ['rule', 'key'], ['setting', 'key'],
  ['planned', 'id'], ['asset', 'id'], ['asset_value', ['assetId', 'date']],
]

/**
 * All data stays in the browser, in one IndexedDB database per profile. The tables mirror the
 * Android app's SQLite tables, so backups are exchangeable (see sqlite.ts).
 */
export class Store {
  private db!: IDBPDatabase

  constructor(readonly name: string) {}

  async open(): Promise<this> {
    this.db = await openDB(this.name, 1, {
      upgrade(db) { for (const [n, key] of STORES) db.createObjectStore(n, { keyPath: key }) },
    })
    return this
  }

  close() { this.db.close() }

  async load(): Promise<Data> {
    const t = this.db.transaction(STORES.map((s) => s[0]), 'readonly')
    const all = <T,>(n: string) => t.objectStore(n).getAll() as Promise<T[]>
    const [txs, accounts, recs, budgets, rules, settings, plans, assets, values] = await Promise.all([
      all<Tx>('tx'), all<Account>('account'), all<RecItem>('recurring'), all<{ category: string; amount: number }>('budget'),
      all<{ key: string; category: string }>('rule'), all<{ key: string; value: string }>('setting'), all<Planned>('planned'),
      all<Asset>('asset'), all<AssetValue>('asset_value'),
    ])
    accounts.sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
    plans.sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0))
    assets.sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
    return {
      accounts, txs, recs, plans, assets, assetValues: values,
      budgets: Object.fromEntries(budgets.map((b) => [b.category, b.amount])),
      rules: Object.fromEntries(rules.map((r) => [r.key, r.category])),
      settings: Object.fromEntries(settings.map((s) => [s.key, s.value])),
    }
  }

  async settings(): Promise<Record<string, string>> {
    const all = (await this.db.getAll('setting')) as { key: string; value: string }[]
    return Object.fromEntries(all.map((s) => [s.key, s.value]))
  }

  /** @returns number of new transactions (the rest were already there) */
  async addImport(r: ImportResult, today: D): Promise<number> {
    const tr = this.db.transaction(['tx', 'account'], 'readwrite')
    const txs = tr.objectStore('tx'), acc = tr.objectStore('account')
    let added = 0
    const have = new Set((await txs.getAllKeys()) as string[])
    for (const t of r.txs) if (!have.has(t.id)) { await txs.put(t); have.add(t.id); added++ }
    const existing = new Map(((await acc.getAll()) as Account[]).map((a) => [a.id, a]))
    for (const a of r.accounts) {
      const old = existing.get(a.id)
      const merged = old ? newerAccount(old, { ...a, include: old.include, name: old.name }) : a
      await acc.put({ ...merged, lastImport: today })
    }
    await tr.done
    return added
  }

  async put(store: string, v: unknown) { await this.db.put(store, v) }
  async putAll(store: string, vs: unknown[]) { const t = this.db.transaction(store, 'readwrite'); for (const v of vs) t.store.put(v); await t.done }
  async del(store: string, key: IDBValidKey) { await this.db.delete(store, key) }
  async clear(store: string) { await this.db.clear(store) }

  saveAccount(a: Account) { return this.put('account', a) }
  async deleteAccount(id: string) {
    const t = this.db.transaction(['tx', 'account'], 'readwrite')
    for (const x of (await t.objectStore('tx').getAll()) as Tx[]) if (x.account === id) t.objectStore('tx').delete(x.id)
    t.objectStore('account').delete(id)
    await t.done
  }
  async saveRecs(recs: RecItem[]) {
    const t = this.db.transaction('recurring', 'readwrite')
    await t.store.clear()
    for (const r of recs) t.store.put(r)
    await t.done
  }
  async setRec(id: string, status: RecStatus, userAmount: number | null) {
    const r = (await this.db.get('recurring', id)) as RecItem | undefined
    if (r) await this.db.put('recurring', { ...r, status, userAmount })
  }
  addRec(r: RecItem) { return this.put('recurring', r) }
  addManualTx(t: Tx) { return this.put('tx', t) }
  deleteTx(id: string) { return this.del('tx', id) }
  async setRecEnd(id: string, end: D | null) {
    const r = (await this.db.get('recurring', id)) as RecItem | undefined
    if (r) await this.db.put('recurring', { ...r, endDate: end })
  }
  savePlan(p: Planned) { return this.put('planned', p) }
  deletePlan(id: string) { return this.del('planned', id) }
  /** saves an asset and records its value for that day (one value per day) */
  async saveAsset(a: Asset) {
    const t = this.db.transaction(['asset', 'asset_value'], 'readwrite')
    t.objectStore('asset').put(a)
    t.objectStore('asset_value').put({ assetId: a.id, date: a.asOf, value: a.value })
    await t.done
  }
  async deleteAsset(id: string) {
    const t = this.db.transaction(['asset', 'asset_value'], 'readwrite')
    t.objectStore('asset').delete(id)
    for (const v of (await t.objectStore('asset_value').getAll()) as AssetValue[]) if (v.assetId === id) t.objectStore('asset_value').delete([v.assetId, v.date])
    await t.done
  }
  async setTxFlag(id: string, flag: Treat | null) {
    const t = (await this.db.get('tx', id)) as Tx | undefined
    if (t) await this.db.put('tx', { ...t, flag })
  }
  async setTxCategory(id: string, category: string | null) {
    const t = (await this.db.get('tx', id)) as Tx | undefined
    if (t) await this.db.put('tx', { ...t, categoryOverride: category })
  }
  async setRule(key: string, category: string | null) {
    if (category === null) await this.db.delete('rule', key)
    else await this.db.put('rule', { key, category })
  }
  async setBudget(category: string, amount: number | null) {
    if (amount === null) await this.db.delete('budget', category)
    else await this.db.put('budget', { category, amount })
  }
  async setSetting(key: string, value: string | null) {
    if (value === null) await this.db.delete('setting', key)
    else await this.db.put('setting', { key, value })
  }
  /** deletes the data like the Android app (settings and the backup password stay); [all] also clears the settings */
  async wipe(all = false) { for (const [n] of STORES) if (all || n !== 'setting') await this.db.clear(n) }

  /** removes a user category: its bookings, rules and budget go back to automatic / none */
  async deleteCategory(id: string) {
    const t = this.db.transaction(['tx', 'rule', 'budget', 'setting'], 'readwrite')
    for (const x of (await t.objectStore('tx').getAll()) as Tx[]) if (x.categoryOverride === id) t.objectStore('tx').put({ ...x, categoryOverride: null })
    for (const r of (await t.objectStore('rule').getAll()) as { key: string; category: string }[]) if (r.category === id) t.objectStore('rule').delete(r.key)
    t.objectStore('budget').delete(id)
    t.objectStore('setting').delete('cat:' + id)
    t.objectStore('setting').delete('cattreat:' + id)
    await t.done
  }

  /** replaces everything with [d] (a restored backup) */
  async replaceAll(d: Data) {
    await this.wipe(true)
    await this.putAll('tx', d.txs); await this.putAll('account', d.accounts); await this.putAll('recurring', d.recs)
    await this.putAll('budget', Object.entries(d.budgets).map(([category, amount]) => ({ category, amount })))
    await this.putAll('rule', Object.entries(d.rules).map(([key, category]) => ({ key, category })))
    await this.putAll('setting', Object.entries(d.settings).map(([key, value]) => ({ key, value })))
    await this.putAll('planned', d.plans); await this.putAll('asset', d.assets); await this.putAll('asset_value', d.assetValues)
  }
}

/** profiles: separate databases (your data, a demo). The list is small and lives in localStorage. */
export interface Profile { id: string; name: string; demo: boolean; demoDate: string }
export const MAIN = 'main'
const KEY = ns('spielraum.profiles'), ACTIVE = ns('spielraum.activeProfile')
export const profileDb = (p: Profile) => ns(p.id === MAIN ? 'spielraum' : `spielraum-${p.id}`)

export const Profiles = {
  list(): Profile[] {
    let stored: Profile[] = []
    try { stored = JSON.parse(localStorage.getItem(KEY) ?? '[]') } catch { /* ignore */ }
    return stored.some((p) => p.id === MAIN) ? stored : [{ id: MAIN, name: 'My data', demo: false, demoDate: '' }, ...stored]
  },
  save(l: Profile[]) { localStorage.setItem(KEY, JSON.stringify(l)) },
  active(): Profile { const id = localStorage.getItem(ACTIVE) ?? MAIN; const l = Profiles.list(); return l.find((p) => p.id === id) ?? l[0] },
  setActive(id: string) { localStorage.setItem(ACTIVE, id) },
  add(name: string, demo: boolean, demoDate = ''): Profile {
    const p = { id: 'p' + Date.now().toString(36), name, demo, demoDate }
    Profiles.save([...Profiles.list(), p]); return p
  },
  update(p: Profile) { Profiles.save(Profiles.list().map((x) => (x.id === p.id ? p : x))) },
  async remove(id: string) {
    if (id === MAIN) return
    const p = Profiles.list().find((x) => x.id === id)
    if (!p) return
    indexedDB.deleteDatabase(profileDb(p))
    Profiles.save(Profiles.list().filter((x) => x.id !== id))
  },
}
