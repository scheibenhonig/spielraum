import { t as T, tr as TR } from '../i18n'
import { K } from '../data/compute'
import { readDatabase } from '../data/sqlite'
import { type Data, Profiles, profileDb } from '../data/store'
import { readZip, WrongPassword } from '../core/securezip'
import { TOO_NEW_SYNC, tooNew } from '../core/dataformat'
import { type Local, type Outcome, type SyncConfig, SyncError, dataHash, emptyConfig, fetchHttp, fileUrl, keepLocal, keepRemote, syncOnce } from '../data/sync'
import { BETA } from '../channel'
import { A, notify, reload, afterReload } from './ctx'
import { Dialog, form, message, onDialogOpen, showDialog, toast } from './kit'
import { activeProfile, askNewPassword, makeBackup } from './actions'

// ---------------------------------------------------------------- settings of this device (per profile)
const key = () => `spielraum-sync:${profileDb(Profiles.active())}`
export function config(): SyncConfig {
  try { const v = localStorage.getItem(key()); return v ? { ...emptyConfig(), ...JSON.parse(v) } : emptyConfig() } catch { return emptyConfig() }
}
function save(c: SyncConfig) { try { localStorage.setItem(key(), JSON.stringify(c)) } catch { /* ignore */ } notify() }
// the beta never syncs by itself and never uploads: it only loads the real data when asked (betaDialog)
export const active = () => { const c = config(); return !BETA && c.on && c.url.trim() !== '' && !activeProfile().demo }

// ---------------------------------------------------------------- the app's side
/** the data in a downloaded file */
export async function open(bytes: Uint8Array, pw: string): Promise<Data> {
  let files
  try { files = readZip(bytes, pw) } catch (e) {
    if (e instanceof WrongPassword) throw new SyncError('The file on the server has another password than this device’s backup password. Enter the same backup password on all devices.')
    throw e
  }
  const db = files.get('spielraum.db')
  if (!db) throw new SyncError('The file on the server is not a Spielraum backup.')
  const data = await readDatabase(db)
  if (tooNew(data.settings)) throw new SyncError(TOO_NEW_SYNC)
  return data
}

function local(pw: string): Local {
  return {
    hash: async () => dataHash(await A.store.load()),
    empty: async () => { const d = await A.store.load(); return d.txs.length === 0 && d.accounts.length === 0 },
    export: async () => {
      const data = await A.store.load()
      const { bytes } = await makeBackup(pw)
      return { bytes, hash: dataHash(data) }
    },
    hashOf: async (bytes) => dataHash(await open(bytes, pw)),
    replace: async (bytes) => {
      await A.store.replaceAll(await open(bytes, pw))
      await A.store.setSetting(K.BACKUP_PW, pw)
      return dataHash(await A.store.load())
    },
  }
}

// ---------------------------------------------------------------- running
let busy = false
let timer = 0
/** conflicts already shown in this session (by server version), so a background sync does not ask again and again */
const asked = new Set<string>()

/** one sync now; [interactive]: started by the user (shows the result and asks on a conflict again) */
export async function syncNow(interactive = false): Promise<Outcome['t'] | 'off' | 'error' | 'busy'> {
  clearTimeout(timer)
  if (!active()) return 'off'
  if (busy) return 'busy'
  const pw = A.s?.settings[K.BACKUP_PW]
  let c = config()
  if (!pw) { save({ ...c, error: 'Set a backup password first (⋮ → Back up data).' }); if (interactive) await message(T('Sync'), T('Set a backup password first (⋮ → Back up data).')); return 'error' }
  busy = true
  const L = local(pw)
  try {
    const [o, nc] = await syncOnce(c, L, fetchHttp)
    c = nc; save(c)
    if (o.t === 'downloaded') { await reload(); toast(T('Sync: data from the server taken over')) }
    else if (o.t === 'uploaded' && interactive) toast(T('Sync: saved on the server'))
    else if (o.t === 'unchanged' && interactive) toast(T('Sync: everything up to date'))
    else if (o.t === 'conflict') {
      const tag = o.etag ?? String(o.remote.length)
      if (!interactive && asked.has(tag)) return 'conflict'
      asked.add(tag)
      const choice = await showDialog<string>((close) => (
        <Dialog title={T('Sync: changed on two devices')} buttons={<><button onClick={() => close(undefined)}>{T('Later')}</button><button id="sync-remote" onClick={() => close('remote')}>{T('Take the server’s')}</button><button id="sync-local" onClick={() => close('local')}>{T('Keep this device’s')}</button></>}>
          {T('The data on the server was changed on another device, and the data here was changed too. Spielraum cannot combine them. Which one should be kept? The other one’s changes since the last sync are lost.\n\nTip: make a backup first (⋮ → Back up data) if you are unsure.')}
        </Dialog>))
      if (choice === 'local') { c = await keepLocal(c, L, fetchHttp, o.etag); save(c); toast(T('Sync: saved on the server')) }
      else if (choice === 'remote') { c = await keepRemote(c, L, o.remote, o.etag); save(c); await reload(); toast(T('Sync: data from the server taken over')) }
    }
    return o.t
  } catch (e) {
    const msg = e instanceof SyncError ? e.message : (e as Error).message ?? String(e)
    save({ ...config(), error: msg })
    if (interactive) await message(T('Sync failed'), TR(msg))
    return 'error'
  } finally { busy = false }
}

/** sync a few seconds after a change (changes come in bursts) */
function schedule() {
  if (busy || !active()) return
  clearTimeout(timer)
  timer = window.setTimeout(() => { syncNow() }, 4000)
}

/** a quick look at the server, at most every 30 s (dialogs open often) */
let lastLook = 0
function look() {
  if (busy || !active() || document.hidden || Date.now() - lastLook < 30_000) return
  lastLook = Date.now()
  syncNow()
}

/** start: sync now, after changes, when the app comes back, before it goes to the background, every 2 minutes
 * while it is in the foreground, and when a dialog opens (so another device's change is here before an edit) */
export function startSync() {
  afterReload.push(schedule)
  onDialogOpen.push(look)
  window.setInterval(() => { if (!document.hidden) { lastLook = 0; look() } }, 120_000)
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) { if (timer) syncNow() } else syncNow()
  })
  window.addEventListener('online', () => { syncNow() })
  syncNow()
}

// ---------------------------------------------------------------- settings dialog
export async function syncDialog() {
  if (BETA) return betaDialog()
  if (activeProfile().demo) return message(T('Sync'), T('The demo profile is not synced.'))
  let c = config()
  if (!A.s?.settings[K.BACKUP_PW]) {
    await message(T('Sync'), T('The data on the server is encrypted with your backup password. Choose one now — on your other devices, enter the same password.'))
    if (!(await askNewPassword())) return
  }
  const status = c.last ? T`Last sync: ${new Date(c.last).toLocaleString()}` : T('Not synced yet.')
  const r = await form(T('Sync with your own server (WebDAV)'), [
    { key: 'on', label: T('Sync this profile'), type: 'checkbox', value: c.on },
    { key: 'url', label: T('Folder address (WebDAV), e.g. https://dav.example.org/spielraum/'), value: c.url },
    { key: 'user', label: T('User name'), value: c.user },
    { key: 'pass', label: T('Password (of the server)'), type: 'password', value: c.pass },
    { key: 'file', label: T('File name (the same on all devices)'), value: c.file },
  ], {
    ok: T('Save and sync'),
    text: T('Keeps your devices in step through a file on your own WebDAV server (e.g. Nextcloud or rclone). The file is the encrypted backup (backup password), the server cannot read it. Without merging: if two devices changed something before syncing, you choose which one to keep. Settings here apply to this device only.') + '\n\n' + status + (c.error ? '\n⚠ ' + TR(c.error) : ''),
    validate: (v) => (v.on && !/^https:\/\//i.test((v.url as string).trim()) ? T('Please enter an https:// address.') : null),
  })
  if (!r || !('url' in r)) return
  const changedServer = r.url !== c.url || r.file !== c.file || r.user !== c.user
  c = { ...c, on: r.on as boolean, url: (r.url as string).trim(), user: (r.user as string).trim(), pass: r.pass as string, file: (r.file as string).trim() || 'spielraum.zip', error: null }
  if (changedServer) c = { ...c, etag: null, hash: null, rhash: null, last: null }
  save(c)
  if (c.on) await syncNow(true)
}

/** to-do chip when the last sync failed */
export function syncTodo(): [string, () => void] | null {
  if (!active()) return null
  const c = config()
  return c.error ? [T('⚠ Sync failed'), () => { syncNow(true) }] : null
}

// ---------------------------------------------------------------- beta: load the real data (read only)

/** the normal app's sync settings of its main profile (same origin, so the beta can read them) */
function appConfig(): SyncConfig | null {
  try { const v = localStorage.getItem('spielraum-sync:spielraum'); return v ? { ...emptyConfig(), ...JSON.parse(v) } : null } catch { return null }
}

/** beta: load the data from the server into the beta (replaces the beta's data; never uploads) */
export async function betaDialog() {
  let c = config()
  const app = appConfig()
  if (!c.url && app?.url) c = { ...c, url: app.url, user: app.user, pass: app.pass, file: app.file }
  const r = await form(T('Beta: load your real data'), [
    { key: 'url', label: T('Folder address (WebDAV), e.g. https://dav.example.org/spielraum/'), value: c.url, required: true },
    { key: 'user', label: T('User name'), value: c.user },
    { key: 'pass', label: T('Password (of the server)'), type: 'password', value: c.pass },
    { key: 'file', label: T('File name (the same on all devices)'), value: c.file },
    { key: 'pw', label: T('Backup password'), type: 'password', value: A.s?.settings[K.BACKUP_PW] ?? '', required: true },
  ], {
    ok: T('Load into the beta'),
    text: T('The beta has its own data. Here it loads a copy of your data from your server; your app, your other devices and the server stay untouched — the beta never uploads anything. Load again at any time to start over with the current data.') + (app?.url ? '\n\n' + T('The connection was taken from your app.') : ''),
  })
  if (!r || !('url' in r)) return
  c = { ...c, url: (r.url as string).trim(), user: (r.user as string).trim(), pass: r.pass as string, file: (r.file as string).trim() || 'spielraum.zip', on: false }
  save(c)
  const pw = r.pw as string
  try {
    const res = await fetchHttp(fileUrl(c), { method: 'GET', headers: c.user || c.pass ? { Authorization: 'Basic ' + btoa(String.fromCharCode(...new TextEncoder().encode(`${c.user}:${c.pass}`))) } : {} })
    if (res.status === 401 || res.status === 403) throw new SyncError(`Download: access denied (${res.status}). Check user name and password.`)
    if (res.status === 404) throw new SyncError('Download: folder not found (404). Check the address.')
    if (res.status < 200 || res.status >= 300) throw new SyncError(`Download: the server answered ${res.status}.`)
    const bytes = await res.body()
    await A.store.replaceAll(await open(bytes, pw))
    await A.store.setSetting(K.BACKUP_PW, pw)
    save({ ...c, last: new Date().toISOString(), error: null })
    await reload()
    toast(T('Beta: your data is loaded'))
  } catch (e) {
    await message(T('Sync failed'), TR(e instanceof SyncError ? e.message : (e as Error).message ?? String(e)))
  }
}
