import initSqlJs, { type Database, type SqlJsStatic } from 'sql.js'
import type { Account, PeriodName, RecItem, RecStatus, Treat, Tx } from '../core/model'
import { ImportError } from '../core/model'
import type { Planned } from '../core/planned'
import type { Asset, AssetKind } from '../core/wealth'
import { type Data, emptyData } from './store'

/** Reads and writes the Android app's SQLite database file (schema version 7) with sql.js, so backups are exchangeable. */
let sqlP: Promise<SqlJsStatic> | null = null
export function loadSql(wasmUrl?: string): Promise<SqlJsStatic> {
  if (!sqlP) sqlP = initSqlJs(wasmUrl ? { locateFile: () => wasmUrl } : undefined)
  return sqlP
}
let wasmLocation: string | undefined
export const setWasmUrl = (u: string) => { wasmLocation = u }

const SCHEMA = [
  `CREATE TABLE tx (id TEXT PRIMARY KEY, account TEXT, date TEXT, amount INTEGER, currency TEXT, counterparty TEXT, iban TEXT, purpose TEXT, booking TEXT, creditor TEXT, mandate TEXT, bankcat TEXT, balance INTEGER, sortkey INTEGER, category TEXT, flag TEXT)`,
  `CREATE TABLE account (id TEXT PRIMARY KEY, name TEXT, iban TEXT, currency TEXT, balance INTEGER, balance_date TEXT, include INTEGER, manual INTEGER, bank TEXT, last_import TEXT)`,
  `CREATE TABLE recurring (id TEXT PRIMARY KEY, key TEXT, sign INTEGER, cluster INTEGER, name TEXT, period TEXT, amount INTEGER, last_date TEXT, category TEXT, account TEXT, count INTEGER, active INTEGER, status TEXT, user_amount INTEGER, end_date TEXT)`,
  `CREATE TABLE budget (category TEXT PRIMARY KEY, amount INTEGER)`,
  `CREATE TABLE rule (key TEXT PRIMARY KEY, category TEXT)`,
  `CREATE TABLE setting (key TEXT PRIMARY KEY, value TEXT)`,
  `CREATE TABLE planned (id TEXT PRIMARY KEY, name TEXT, amount INTEGER, date TEXT, start TEXT, save_up INTEGER, hint TEXT, category TEXT, done INTEGER, skip TEXT, origin TEXT, matched TEXT, closed TEXT, account TEXT)`,
  `CREATE TABLE asset (id TEXT PRIMARY KEY, name TEXT, kind TEXT, value INTEGER, as_of TEXT, note TEXT)`,
  `CREATE TABLE asset_value (asset_id TEXT, date TEXT, value INTEGER, PRIMARY KEY (asset_id, date))`,
]
const USER_VERSION = 7

type Row = Record<string, string | number | null | Uint8Array>
function rows(db: Database, table: string): Row[] {
  let st
  try { st = db.prepare(`SELECT * FROM ${table}`) } catch { return [] }
  const out: Row[] = []
  while (st.step()) out.push(st.getAsObject() as Row)
  st.free()
  return out
}
const s = (v: unknown) => (v === null || v === undefined ? '' : String(v))
const n = (v: unknown) => (v === null || v === undefined ? null : Number(v))
const d = (v: unknown) => (v === null || v === undefined || v === '' ? null : String(v))
const list = (v: unknown) => s(v).split(',').filter((x) => x.trim() !== '')

/** Opens a database file (the "spielraum.db" of a backup) and reads everything. */
export async function readDatabase(bytes: Uint8Array): Promise<Data> {
  if (bytes.length < 100 || new TextDecoder('latin1').decode(bytes.subarray(0, 15)) !== 'SQLite format 3') throw new ImportError('Not a Spielraum backup')
  const SQL = await loadSql(wasmLocation)
  const db = new SQL.Database(bytes)
  try {
    try { db.exec('SELECT count(*) FROM tx') } catch (e) { throw new ImportError(`Not a Spielraum backup (${(e as Error).message})`) }
    const out = emptyData()
    out.txs = rows(db, 'tx').map((r): Tx => ({
      id: s(r.id), account: s(r.account), date: s(r.date), amount: Number(r.amount), currency: s(r.currency) || 'EUR', counterparty: s(r.counterparty),
      iban: s(r.iban), purpose: s(r.purpose), bookingText: s(r.booking), creditorId: s(r.creditor), mandateRef: s(r.mandate), bankCategory: s(r.bankcat),
      balanceAfter: n(r.balance), sortKey: Number(r.sortkey ?? 0), categoryOverride: r.category === null || r.category === undefined ? null : String(r.category),
      flag: r.flag === 'COUNT' || r.flag === 'IGNORE' || r.flag === 'REIMBURSABLE' ? (r.flag as Treat) : null,
    }))
    out.accounts = rows(db, 'account').map((r): Account => ({
      id: s(r.id), name: s(r.name), iban: s(r.iban), currency: s(r.currency) || 'EUR', balance: n(r.balance), balanceDate: d(r.balance_date),
      include: Number(r.include) !== 0, manualBalance: Number(r.manual) !== 0, bank: s(r.bank), lastImport: d(r.last_import),
    }))
    out.recs = rows(db, 'recurring').map((r): RecItem => ({
      id: s(r.id), key: s(r.key), sign: Number(r.sign), cluster: n(r.cluster), name: s(r.name), period: s(r.period) as PeriodName, amount: Number(r.amount),
      lastDate: s(r.last_date), category: s(r.category), account: s(r.account), count: Number(r.count), active: Number(r.active) !== 0,
      status: s(r.status) as RecStatus, userAmount: n(r.user_amount), endDate: d(r.end_date), tol: null,
    }))
    out.budgets = Object.fromEntries(rows(db, 'budget').map((r) => [s(r.category), Number(r.amount)]))
    out.rules = Object.fromEntries(rows(db, 'rule').map((r) => [s(r.key), s(r.category)]))
    out.settings = Object.fromEntries(rows(db, 'setting').map((r) => [s(r.key), s(r.value)]))
    out.plans = rows(db, 'planned').map((r): Planned => ({
      id: s(r.id), name: s(r.name), amount: Number(r.amount), date: s(r.date), start: s(r.start), saveUp: Number(r.save_up) !== 0, hint: s(r.hint),
      category: s(r.category) || 'other', done: Number(r.done) !== 0, skip: list(r.skip), origin: s(r.origin), matched: list(r.matched), closed: d(r.closed), account: s(r.account),
    }))
    // plans set aside on arrival: the Android schema has no column, a setting carries the flag
    for (const p of out.plans) if (out.settings['plan_aside:' + p.id] === '1') p.setAside = true
    for (const k of Object.keys(out.settings)) if (k.startsWith('plan_aside:')) delete out.settings[k]
    out.assets = rows(db, 'asset').map((r): Asset => ({ id: s(r.id), name: s(r.name), kind: (s(r.kind) as AssetKind) || 'SECURITIES', value: Number(r.value), asOf: s(r.as_of), note: s(r.note) }))
    out.assetValues = rows(db, 'asset_value').map((r) => ({ assetId: s(r.asset_id), date: s(r.date), value: Number(r.value) }))
    return out
  } finally { db.close() }
}

/** Builds a database file in the Android app's format (user_version 7) from [data]. */
export async function writeDatabase(data: Data): Promise<Uint8Array> {
  const SQL = await loadSql(wasmLocation)
  const db = new SQL.Database()
  try {
    for (const q of SCHEMA) db.run(q)
    db.run('BEGIN')
    const ins = (table: string, cols: string[], vals: (string | number | null)[][]) => {
      const st = db.prepare(`INSERT OR REPLACE INTO ${table} (${cols.join(',')}) VALUES (${cols.map(() => '?').join(',')})`)
      for (const v of vals) st.run(v)
      st.free()
    }
    ins('tx', ['id', 'account', 'date', 'amount', 'currency', 'counterparty', 'iban', 'purpose', 'booking', 'creditor', 'mandate', 'bankcat', 'balance', 'sortkey', 'category', 'flag'],
      data.txs.map((t) => [t.id, t.account, t.date, t.amount, t.currency, t.counterparty, t.iban, t.purpose, t.bookingText, t.creditorId, t.mandateRef, t.bankCategory, t.balanceAfter, t.sortKey, t.categoryOverride, t.flag]))
    ins('account', ['id', 'name', 'iban', 'currency', 'balance', 'balance_date', 'include', 'manual', 'bank', 'last_import'],
      data.accounts.map((a) => [a.id, a.name, a.iban, a.currency, a.balance, a.balanceDate, a.include ? 1 : 0, a.manualBalance ? 1 : 0, a.bank, a.lastImport]))
    ins('recurring', ['id', 'key', 'sign', 'cluster', 'name', 'period', 'amount', 'last_date', 'category', 'account', 'count', 'active', 'status', 'user_amount', 'end_date'],
      data.recs.map((r) => [r.id, r.key, r.sign, r.cluster, r.name, r.period, r.amount, r.lastDate, r.category, r.account, r.count, r.active ? 1 : 0, r.status, r.userAmount, r.endDate]))
    ins('budget', ['category', 'amount'], Object.entries(data.budgets).map(([c, a]) => [c, a]))
    ins('rule', ['key', 'category'], Object.entries(data.rules).map(([k, c]) => [k, c]))
    const asideFlags = Object.fromEntries(data.plans.filter((p) => p.setAside).map((p) => ['plan_aside:' + p.id, '1']))
    ins('setting', ['key', 'value'], Object.entries({ ...data.settings, ...asideFlags }).map(([k, v]) => [k, v]))
    ins('planned', ['id', 'name', 'amount', 'date', 'start', 'save_up', 'hint', 'category', 'done', 'skip', 'origin', 'matched', 'closed', 'account'],
      data.plans.map((p) => [p.id, p.name, p.amount, p.date, p.start, p.saveUp ? 1 : 0, p.hint, p.category, p.done ? 1 : 0, p.skip.join(','), p.origin, p.matched.join(','), p.closed, p.account]))
    ins('asset', ['id', 'name', 'kind', 'value', 'as_of', 'note'], data.assets.map((a) => [a.id, a.name, a.kind, a.value, a.asOf, a.note]))
    ins('asset_value', ['asset_id', 'date', 'value'], data.assetValues.map((v) => [v.assetId, v.date, v.value]))
    db.run('COMMIT')
    db.run(`PRAGMA user_version = ${USER_VERSION}`)
    return db.export()
  } finally { db.close() }
}
