import { sha256 } from '@noble/hashes/sha2.js'
import { bytesToHex } from '@noble/hashes/utils.js'
import type { Data } from './store'

/**
 * Sync with a WebDAV folder of your own: one file holds the whole profile, encrypted with the backup
 * password (the backup ZIP, so it also opens in the Android app and in 7-Zip). The server only sees
 * encrypted bytes.
 *
 * Simple, no merging: the device remembers the server version (ETag) and its own data (hash) as of the
 * last sync.
 * - server unchanged, data here changed → upload
 * - server changed, data here unchanged → download and replace
 * - both changed → conflict: the user picks which one to keep
 */

/** per device and profile, kept in localStorage (not in the data, not in backups) */
export interface SyncConfig {
  on: boolean
  url: string
  user: string
  pass: string
  /** file name in the folder */
  file: string
  /** server version and data hash as of the last sync */
  etag: string | null
  hash: string | null
  /** fingerprint of the server file as of the last sync (for servers without ETags) */
  rhash: string | null
  /** ISO time of the last successful sync, and the last error */
  last: string | null
  error: string | null
}

export const emptyConfig = (): SyncConfig => ({ on: false, url: '', user: '', pass: '', file: 'spielraum.zip', etag: null, hash: null, rhash: null, last: null, error: null })

/** settings that differ per device and change often; they don't make the data "changed" */
const LOCAL_KEYS = new Set(['last_backup', 'last_auto_backup'])

/** fingerprint of the data, independent of the order IndexedDB returns rows in */
export function dataHash(d: Data): string {
  const by = <T,>(xs: T[], k: (x: T) => string) => [...xs].sort((a, b) => (k(a) < k(b) ? -1 : k(a) > k(b) ? 1 : 0))
  const settings = Object.fromEntries(Object.entries(d.settings).filter(([k]) => !LOCAL_KEYS.has(k)).sort(([a], [b]) => (a < b ? -1 : 1)))
  const sortObj = (o: Record<string, unknown>) => Object.fromEntries(Object.entries(o).sort(([a], [b]) => (a < b ? -1 : 1)))
  const canon = {
    accounts: by(d.accounts, (a) => a.id).map((a) => ({ ...a, lastImport: null })),
    txs: by(d.txs, (t) => t.id), plans: by(d.plans, (p) => p.id),
    // recurring items: only what the user decided; amounts, dates and counts are recomputed on every start
    recs: by(d.recs, (r) => r.id).map((r) => ({ id: r.id, key: r.key, sign: r.sign, cluster: r.cluster, status: r.status, userAmount: r.userAmount, endDate: r.endDate, tol: r.tol })),
    assets: by(d.assets, (a) => a.id), assetValues: by(d.assetValues, (v) => `${v.assetId}|${v.date}`),
    rules: sortObj(d.rules), budgets: sortObj(d.budgets), settings,
  }
  return bytesToHex(sha256(new TextEncoder().encode(JSON.stringify(canon, (_k, v) => (v && typeof v === 'object' && !Array.isArray(v) ? sortObj(v) : v)))))
}

const fp = (b: Uint8Array) => bytesToHex(sha256(b))

export class SyncError extends Error {}

export interface Http {
  (url: string, init: { method: string; headers: Record<string, string>; body?: Uint8Array }): Promise<{ status: number; etag: string | null; body: () => Promise<Uint8Array> }>
}

/** browser fetch as [Http]; needs CORS on the server (see docs/sync.md) */
export const fetchHttp: Http = async (url, init) => {
  const r = await fetch(url, { method: init.method, headers: init.headers, body: init.body as BodyInit | undefined, cache: 'no-store', credentials: 'omit' })
  return { status: r.status, etag: r.headers.get('ETag') ?? r.headers.get('Last-Modified'), body: async () => new Uint8Array(await r.arrayBuffer()) }
}

export function fileUrl(c: Pick<SyncConfig, 'url' | 'file'>): string {
  const base = c.url.trim().replace(/\/+$/, '')
  return `${base}/${encodeURIComponent(c.file.trim() || 'spielraum.zip')}`
}

const auth = (c: SyncConfig): Record<string, string> =>
  c.user || c.pass ? { Authorization: 'Basic ' + btoa(String.fromCharCode(...new TextEncoder().encode(`${c.user}:${c.pass}`))) } : {}

/** what the app has to provide: its data now, the backup file, and replacing the data */
export interface Local {
  hash(): Promise<string>
  /** the encrypted backup file of the data now, and the hash of that data */
  export(): Promise<{ bytes: Uint8Array; hash: string }>
  /** hash of the data in a downloaded file (to see that two devices ended up with the same data) */
  hashOf(bytes: Uint8Array): Promise<string>
  /** no accounts and no bookings yet (a fresh device) */
  empty(): Promise<boolean>
  /** replace the data with a downloaded file; returns the hash of the new data */
  replace(bytes: Uint8Array): Promise<string>
}

export type Outcome =
  | { t: 'unchanged' } | { t: 'uploaded' } | { t: 'downloaded' }
  | { t: 'conflict'; remote: Uint8Array; etag: string | null }

function check(status: number, what: string) {
  // the login worked (reading did), but the server may not write: rclone answers 405, others 403 or 507
  if (what === 'Upload' && (status === 403 || status === 405 || status === 507))
    throw new SyncError(`Upload: the server does not let Spielraum write (${status}). Check on the server that the folder is writable (owner and rights) and has space.`)
  if (status === 401 || status === 403) throw new SyncError(`${what}: access denied (${status}). Check user name and password.`)
  if (status === 404) throw new SyncError(`${what}: folder not found (404). Check the address.`)
  if (status < 200 || status >= 300) throw new SyncError(`${what}: the server answered ${status}.`)
}

/** upload; [etag]: only over that version; [isNew]: only if there is no file yet (else, without an ETag, unconditional) */
async function upload(c: SyncConfig, http: Http, bytes: Uint8Array, etag: string | null, isNew = false): Promise<string | null> {
  const headers: Record<string, string> = { ...auth(c), 'Content-Type': 'application/zip' }
  if (etag) headers['If-Match'] = etag
  else if (isNew) headers['If-None-Match'] = '*'
  const r = await http(fileUrl(c), { method: 'PUT', headers, body: bytes })
  if (r.status === 412) throw new SyncError('The file on the server was changed meanwhile. Please sync again.')
  check(r.status, 'Upload')
  if (r.etag) return r.etag
  // some servers send no ETag on PUT: ask for it
  const h = await http(fileUrl(c), { method: 'HEAD', headers: auth(c) })
  return h.status >= 200 && h.status < 300 ? h.etag : null
}

/** one sync run; returns the outcome and the config to keep (etag/hash) */
export async function syncOnce(c: SyncConfig, local: Local, http: Http): Promise<[Outcome, SyncConfig]> {
  if (!c.url.trim()) throw new SyncError('No server address set.')
  const headers: Record<string, string> = { ...auth(c) }
  if (c.etag) headers['If-None-Match'] = c.etag
  let r
  try { r = await http(fileUrl(c), { method: 'GET', headers }) } catch (e) {
    throw new SyncError(`Server not reachable (${(e as Error).message ?? e}). Check the address, the connection and CORS on the server.`)
  }
  const now = new Date().toISOString()
  const hashNow = await local.hash()
  const changedHere = hashNow !== c.hash
  if (r.status === 404) {
    // nothing on the server yet (or it was deleted): upload
    const ex = await local.export()
    const etag = await upload(c, http, ex.bytes, null, true)
    return [{ t: 'uploaded' }, { ...c, etag, hash: ex.hash, rhash: fp(ex.bytes), last: now, error: null }]
  }
  let remote: Uint8Array | null = null
  if (r.status !== 304) { check(r.status, 'Download'); remote = await r.body() }
  const serverSame = r.status === 304 || (c.etag !== null && r.etag === c.etag) || (remote !== null && c.rhash !== null && fp(remote) === c.rhash)
  if (serverSame) {
    if (!changedHere) return [{ t: 'unchanged' }, { ...c, etag: r.etag ?? c.etag, last: now, error: null }]
    // all data deleted here: never empty the server without asking
    if (await local.empty()) {
      const full = remote ?? await (await http(fileUrl(c), { method: 'GET', headers: auth(c) })).body()
      return [{ t: 'conflict', remote: full, etag: r.etag ?? c.etag }, c]
    }
    const ex = await local.export()
    const etag = await upload(c, http, ex.bytes, r.etag ?? c.etag)
    return [{ t: 'uploaded' }, { ...c, etag, hash: ex.hash, rhash: fp(ex.bytes), last: now, error: null }]
  }
  if (remote === null) throw new SyncError('Download: no data.')
  // nothing changed here, or the first sync of a device without data: take the server's data
  if (!changedHere || (c.etag === null && c.hash === null && await local.empty())) {
    const hash = await local.replace(remote)
    return [{ t: 'downloaded' }, { ...c, etag: r.etag, hash, rhash: fp(remote), last: now, error: null }]
  }
  // both changed, but to the same data (e.g. both recomputed the same thing): nothing to decide
  if (await local.hashOf(remote).catch(() => null) === hashNow) return [{ t: 'unchanged' }, { ...c, etag: r.etag, hash: hashNow, rhash: fp(remote), last: now, error: null }]
  return [{ t: 'conflict', remote, etag: r.etag }, c]
}

/** after a conflict: keep the data of this device (upload over the server's version) */
export async function keepLocal(c: SyncConfig, local: Local, http: Http, remoteEtag: string | null): Promise<SyncConfig> {
  const ex = await local.export()
  const etag = await upload(c, http, ex.bytes, remoteEtag)
  return { ...c, etag, hash: ex.hash, rhash: fp(ex.bytes), last: new Date().toISOString(), error: null }
}

/** after a conflict: take the server's data */
export async function keepRemote(c: SyncConfig, local: Local, remote: Uint8Array, remoteEtag: string | null): Promise<SyncConfig> {
  const hash = await local.replace(remote)
  return { ...c, etag: remoteEtag, hash, rhash: fp(remote), last: new Date().toISOString(), error: null }
}
