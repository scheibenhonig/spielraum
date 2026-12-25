import { ns } from '../channel'
import { PIN_ITER, newSalt, pinHash, waitLeft } from '../core/lock'
import { Profiles, profileDb } from './store'

/** The PIN lock of this device (all profiles). In localStorage, never in the database: backups and sync don't contain it. */
interface LockConfig { hash: string; salt: string; iter: number; fails: number; lastFail: number; /** WebAuthn credential id (fingerprint / face) */ bio?: string }
const KEY = ns('spielraum.lock'), ASKED = ns('spielraum.lock-asked')

function read(): LockConfig | null {
  try { const c = JSON.parse(localStorage.getItem(KEY) ?? 'null'); return c && typeof c.hash === 'string' ? c : null } catch { return null }
}
const save = (c: LockConfig) => localStorage.setItem(KEY, JSON.stringify(c))

export const lockEnabled = (): boolean => read() !== null
/** throws if the browser cannot store it */
export async function setPin(pin: string) {
  const salt = newSalt(), bio = read()?.bio
  save({ hash: await pinHash(pin, salt), salt, iter: PIN_ITER, fails: 0, lastFail: 0, ...(bio ? { bio } : {}) })
}
export function clearLock() { try { localStorage.removeItem(KEY) } catch { /* ignore */ } }

/** ms until the next try is allowed */
export const lockWait = (): number => { const c = read(); return c ? waitLeft(c.fails, c.lastFail, Date.now()) : 0 }

export async function checkPin(pin: string): Promise<boolean> {
  const c = read()
  if (!c) return true
  if (lockWait() > 0) return false
  const ok = (await pinHash(pin, c.salt, c.iter)) === c.hash
  // read again: another tab may have changed it meanwhile
  const now = read()
  if (now) save(ok ? { ...now, fails: 0, lastFail: 0 } : { ...now, fails: now.fails + 1, lastFail: Date.now() })
  return ok
}

/** has this device been asked once whether it wants a PIN? */
export const lockAsked = (): boolean => { try { return localStorage.getItem(ASKED) === '1' } catch { return true } }
export const setLockAsked = () => { try { localStorage.setItem(ASKED, '1') } catch { /* ignore */ } }

// ---------------------------------------------------------------- fingerprint / face (WebAuthn, on this device, no server)
const b64 = (b: ArrayBuffer) => btoa(String.fromCharCode(...new Uint8Array(b)))
const unb64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0))
const random = (n: number) => crypto.getRandomValues(new Uint8Array(n))

export async function bioAvailable(): Promise<boolean> {
  try { return (await window.PublicKeyCredential?.isUserVerifyingPlatformAuthenticatorAvailable?.()) === true } catch { return false }
}
export const bioEnabled = (): boolean => !!read()?.bio
export function disableBio() { const c = read(); if (c) { delete c.bio; save(c) } }

/** creates a key on this device that opens only with fingerprint, face or the device's own unlock; false: cancelled or not possible */
export async function enableBio(): Promise<boolean> {
  try {
    const cred = (await navigator.credentials.create({ publicKey: {
      challenge: random(32), rp: { name: 'Spielraum' }, user: { id: random(16), name: 'Spielraum', displayName: 'Spielraum' },
      pubKeyCredParams: [{ type: 'public-key', alg: -7 }, { type: 'public-key', alg: -257 }],
      authenticatorSelection: { authenticatorAttachment: 'platform', userVerification: 'required', residentKey: 'discouraged' },
      attestation: 'none', timeout: 60_000 } })) as PublicKeyCredential | null
    const c = read()
    if (!cred || !c) return false
    save({ ...c, bio: b64(cred.rawId) })
    return true
  } catch (e) { console.warn('biometric setup failed', e); return false }
}

/** asks for fingerprint / face; true only if the device has verified the user */
export async function checkBio(signal?: AbortSignal): Promise<boolean> {
  const id = read()?.bio
  if (!id) return false
  try {
    const r = (await navigator.credentials.get({ signal, publicKey: {
      challenge: random(32), allowCredentials: [{ type: 'public-key', id: unb64(id), transports: ['internal'] }], userVerification: 'required', timeout: 60_000 } })) as PublicKeyCredential | null
    if (!r || b64(r.rawId) !== id) return false
    const flags = new Uint8Array((r.response as AuthenticatorAssertionResponse).authenticatorData)[32]
    if ((flags & 0x04) === 0) return false // "user verified"
    const c = read()
    if (c) save({ ...c, fails: 0, lastFail: 0 })
    return true
  } catch { return false }
}

/** forgotten PIN: deletes everything the app has stored on this device (this channel only: app and beta share the origin) */
export async function resetDevice() {
  const dbs = [...Profiles.list().map(profileDb), ns('spielraum-meta')]
  const own = ns('spielraum'), beta = 'spielraum-beta'
  for (const k of Object.keys(localStorage)) if (k.startsWith(own) && (own === beta || !k.startsWith(beta))) localStorage.removeItem(k)
  await Promise.all(dbs.map((n) => new Promise<void>((res) => { const r = indexedDB.deleteDatabase(n); r.onsuccess = r.onerror = r.onblocked = () => res() })))
}
