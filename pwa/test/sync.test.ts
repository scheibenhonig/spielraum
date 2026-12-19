import { describe, expect, it } from 'vitest'
import { type Http, type Local, type SyncConfig, SyncError, dataHash, emptyConfig, keepLocal, keepRemote, syncOnce } from '../src/data/sync'
import { emptyData } from '../src/data/store'
import { tx } from '../src/core/model'

/** an in-memory WebDAV server: one file per URL, ETags count up, honours If-Match / If-None-Match */
function server(user = 'u', pass = 'p') {
  const files = new Map<string, { bytes: Uint8Array; etag: string }>()
  let n = 0
  const log: string[] = []
  const http: Http = async (url, init) => {
    log.push(`${init.method}${init.headers['If-Match'] ? ' if-match' : ''}${init.headers['If-None-Match'] ? ' if-none-match' : ''}`)
    const ok = init.headers.Authorization === 'Basic ' + btoa(`${user}:${pass}`)
    const res = (status: number, f?: { bytes: Uint8Array; etag: string }) => ({ status, etag: f?.etag ?? null, body: async () => f?.bytes ?? new Uint8Array() })
    if (!ok) return res(401)
    const f = files.get(url)
    if (init.method === 'GET' || init.method === 'HEAD') {
      if (!f) return res(404)
      if (init.headers['If-None-Match'] === f.etag) return res(304, f)
      return res(200, f)
    }
    if (init.headers['If-Match'] && (!f || f.etag !== init.headers['If-Match'])) return res(412)
    if (init.headers['If-None-Match'] === '*' && f) return res(412)
    const nf = { bytes: init.body!, etag: `"${++n}"` }
    files.set(url, nf)
    return res(f ? 204 : 201, nf)
  }
  return { http, files, log }
}

/** a device: its data is a list of booking ids; the "backup" is the ids as text */
function device(ids: string[]) {
  const d = { ids: [...ids] }
  const data = () => ({ ...emptyData(), txs: d.ids.map((id) => tx({ id, account: 'a', date: '2026-12-01', amount: -100 })), settings: { backup_pw: 'secret1' } })
  const local: Local = {
    hash: async () => dataHash(data()),
    empty: async () => d.ids.length === 0,
    hashOf: async (b) => { const t = new TextDecoder().decode(b); return dataHash({ ...emptyData(), txs: (t ? t.split(',') : []).map((id) => tx({ id, account: 'a', date: '2026-12-01', amount: -100 })), settings: { backup_pw: 'secret1' } }) },
    export: async () => ({ bytes: new TextEncoder().encode(d.ids.join(',')), hash: dataHash(data()) }),
    replace: async (b) => { const s = new TextDecoder().decode(b); d.ids = s ? s.split(',') : []; return dataHash(data()) },
  }
  return { d, local }
}

const cfg = (): SyncConfig => ({ ...emptyConfig(), on: true, url: 'https://dav.example/spielraum/', user: 'u', pass: 'p' })

describe('WebDAV sync', () => {
  it('uploads first, then only when something changed', async () => {
    const srv = server(); const a = device(['t1'])
    let [o, c] = await syncOnce(cfg(), a.local, srv.http)
    expect(o.t).toBe('uploaded')
    expect(srv.files.has('https://dav.example/spielraum/spielraum.zip')).toBe(true)
    ;[o, c] = await syncOnce(c, a.local, srv.http)
    expect(o.t).toBe('unchanged')
    a.d.ids.push('t2')
    ;[o, c] = await syncOnce(c, a.local, srv.http)
    expect(o.t).toBe('uploaded')
    expect(new TextDecoder().decode(srv.files.get('https://dav.example/spielraum/spielraum.zip')!.bytes)).toBe('t1,t2')
    expect(srv.log.filter((l) => l.startsWith('PUT'))).toEqual(['PUT if-none-match', 'PUT if-match'])
  })

  it('a second device takes the data, and changes travel both ways', async () => {
    const srv = server(); const a = device(['t1', 't2']); const b = device([])
    let [, ca] = await syncOnce(cfg(), a.local, srv.http)
    let [o, cb] = await syncOnce(cfg(), b.local, srv.http)
    expect(o.t).toBe('downloaded')
    expect(b.d.ids).toEqual(['t1', 't2'])
    b.d.ids.push('t3')
    ;[o, cb] = await syncOnce(cb, b.local, srv.http)
    expect(o.t).toBe('uploaded')
    ;[o, ca] = await syncOnce(ca, a.local, srv.http)
    expect(o.t).toBe('downloaded')
    expect(a.d.ids).toEqual(['t1', 't2', 't3'])
    ;[o] = await syncOnce(ca, a.local, srv.http)
    expect(o.t).toBe('unchanged')
    expect(cb.hash).toBe(ca.hash)
  })

  it('changes on both devices are a conflict; either side can win', async () => {
    const srv = server(); const a = device(['t1']); const b = device([])
    let [, ca] = await syncOnce(cfg(), a.local, srv.http)
    let [, cb] = await syncOnce(cfg(), b.local, srv.http)
    a.d.ids.push('from-a'); b.d.ids.push('from-b')
    ;[, cb] = await syncOnce(cb, b.local, srv.http)
    const [o, same] = await syncOnce(ca, a.local, srv.http)
    expect(o.t).toBe('conflict')
    expect(same).toEqual(ca)
    if (o.t !== 'conflict') return
    // keep the server's version on a
    const c1 = await keepRemote(ca, a.local, o.remote, o.etag)
    expect(a.d.ids).toEqual(['t1', 'from-b'])
    expect((await syncOnce(c1, a.local, srv.http))[0].t).toBe('unchanged')
    // or keep a's own: upload over it, b then downloads
    a.d.ids = ['t1', 'from-a']
    const [o2] = await syncOnce(c1, a.local, srv.http)
    expect(o2.t).toBe('uploaded')
    ca = c1
    const [o3] = await syncOnce(cb, b.local, srv.http)
    expect(o3.t).toBe('downloaded')
    expect(b.d.ids).toEqual(['t1', 'from-a'])
  })

  it('a first sync of a device that has data asks instead of overwriting', async () => {
    const srv = server(); const a = device(['t1']); const b = device(['x'])
    await syncOnce(cfg(), a.local, srv.http)
    const [o, cb] = await syncOnce(cfg(), b.local, srv.http)
    expect(o.t).toBe('conflict')
    if (o.t !== 'conflict') return
    const c2 = await keepLocal(cb, b.local, srv.http, o.etag)
    expect(new TextDecoder().decode(srv.files.get('https://dav.example/spielraum/spielraum.zip')!.bytes)).toBe('x')
    expect(c2.hash).toBe(await b.local.hash())
  })

  it('uploads only over the version it has seen', async () => {
    const srv = server(); const a = device(['t1'])
    const [, ca] = await syncOnce(cfg(), a.local, srv.http)
    // a new ETag but the same content (e.g. the server was moved): safe to upload, with the new ETag
    a.d.ids.push('t2')
    const [o] = await syncOnce({ ...ca, etag: '"old"' }, a.local, srv.http)
    expect(o.t).toBe('uploaded')
    expect(srv.log[srv.log.length - 1]).toBe('PUT if-match')
    // a changed file on the server is never overwritten without asking
    srv.files.set('https://dav.example/spielraum/spielraum.zip', { bytes: new TextEncoder().encode('t1,other'), etag: '"x"' })
    a.d.ids.push('t3')
    const [o2] = await syncOnce(ca, a.local, srv.http)
    expect(o2.t).toBe('conflict')
  })

  it('a device whose data was deleted asks before emptying the server', async () => {
    const srv = server(); const a = device(['t1'])
    const [, ca] = await syncOnce(cfg(), a.local, srv.http)
    a.d.ids = []
    const [o] = await syncOnce(ca, a.local, srv.http)
    expect(o.t).toBe('conflict')
    if (o.t === 'conflict') expect(new TextDecoder().decode(o.remote)).toBe('t1')
  })

  it('two devices that made the same change are not a conflict', async () => {
    const srv = server(); const a = device(['t1']); const b = device([])
    let [, ca] = await syncOnce(cfg(), a.local, srv.http)
    let [, cb] = await syncOnce(cfg(), b.local, srv.http)
    a.d.ids.push('same'); b.d.ids.push('same')
    ;[, ca] = await syncOnce(ca, a.local, srv.http)
    const [o, cb2] = await syncOnce(cb, b.local, srv.http)
    expect(o.t).toBe('unchanged')
    expect((await syncOnce(cb2, b.local, srv.http))[0].t).toBe('unchanged')
    void ca
  })

  it('works with a server that sends no ETags', async () => {
    const srv = server(); const a = device(['t1']); const b = device([])
    // a server without ETags: answers without them, ignores If-Match (it never sent one), but honours If-None-Match: *
    const noTags: Http = async (u, i) => { const { ['If-Match']: _y, ...h } = i.headers; const r = await srv.http(u, { ...i, headers: h['If-None-Match'] === '*' ? h : (({ ['If-None-Match']: _x, ...rest }) => rest)(h) }); return { ...r, etag: null } }
    let [, ca] = await syncOnce(cfg(), a.local, noTags)
    let [o, cb] = await syncOnce(cfg(), b.local, noTags)
    expect(o.t).toBe('downloaded')
    ;[o, cb] = await syncOnce(cb, b.local, noTags)
    expect(o.t).toBe('unchanged')
    a.d.ids.push('t2')
    ;[o, ca] = await syncOnce(ca, a.local, noTags)
    expect(o.t).toBe('uploaded')
    ;[o, cb] = await syncOnce(cb, b.local, noTags)
    expect(o.t).toBe('downloaded')
    expect(b.d.ids).toEqual(['t1', 't2'])
    expect((await syncOnce(cb, b.local, noTags))[0].t).toBe('unchanged')
  })

  it('explains wrong logins and addresses', async () => {
    const srv = server(); const a = device(['t1'])
    await expect(syncOnce({ ...cfg(), pass: 'wrong' }, a.local, srv.http)).rejects.toThrow(/access denied/)
    await expect(syncOnce({ ...cfg(), url: '' }, a.local, srv.http)).rejects.toBeInstanceOf(SyncError)
    const down: Http = async () => { throw new TypeError('Failed to fetch') }
    await expect(syncOnce(cfg(), a.local, down)).rejects.toThrow(/not reachable/)
  })

  it('the data hash ignores row order and device-only settings', () => {
    const d = { ...emptyData(), txs: [tx({ id: 'a', account: 'x', date: '2026-01-01', amount: 1 }), tx({ id: 'b', account: 'x', date: '2026-01-02', amount: 2 })], settings: { cycle_mode: 'SALARY', last_backup: '2026-12-01' } }
    const e = { ...d, txs: [...d.txs].reverse(), settings: { last_backup: '2026-12-19', cycle_mode: 'SALARY' } }
    expect(dataHash(d)).toBe(dataHash(e))
    expect(dataHash(d)).not.toBe(dataHash({ ...d, settings: { cycle_mode: 'CALENDAR' } }))
  })
})

describe('sync file = backup', () => {
  it('the data hash survives the backup file (SQLite in an AES ZIP), recurring items included', async () => {
    const { createRequire } = await import('node:module')
    const { setWasmUrl, writeDatabase, readDatabase } = await import('../src/data/sqlite')
    const { writeZip, readZip } = await import('../src/core/securezip')
    const { demoFiles, demoSetup } = await import('../src/core/demo')
    const { readImport } = await import('../src/core/importers')
    const { detect } = await import('../src/core/recurring')
    const { Categorizer } = await import('../src/core/categories')
    setWasmUrl(createRequire(import.meta.url).resolve('sql.js/dist/sql-wasm.wasm'))
    const parts = demoFiles('2026-10-18').map(([n, b]) => readImport(b, n))
    const d = emptyData()
    d.txs = parts.flatMap((p) => p.txs); d.accounts = parts.flatMap((p) => p.accounts)
    const ds = demoSetup('2026-10-18', d.txs)
    d.plans = ds.plans; d.budgets = ds.budgets; d.settings = { cycle_mode: 'CALENDAR', backup_pw: 'secret1' }
    d.rules = { 'rewe markt': 'dining' }
    const cat = new Categorizer({}, new Set())
    d.recs = detect(d.txs, cat.of, () => '2026-10-18').map((r, i) => ({ ...r, status: i % 2 ? 'CONFIRMED' as const : 'SUGGESTED' as const }))
    expect(d.recs.length).toBeGreaterThan(3)
    const zip = writeZip([['spielraum.db', await writeDatabase(d)]], 'secret1')
    const back = await readDatabase(readZip(zip, 'secret1').get('spielraum.db')!)
    expect(dataHash(back)).toBe(dataHash(d))
    // recomputed amounts and dates of recurring items don't count as a change
    expect(dataHash({ ...d, recs: d.recs.map((r) => ({ ...r, amount: r.amount + 1, lastDate: '2026-12-01', count: r.count + 1 })) })).toBe(dataHash(d))
    expect(dataHash({ ...d, recs: d.recs.map((r, i) => (i === 0 ? { ...r, status: 'REJECTED' as const } : r)) })).not.toBe(dataHash(d))
  })
})
