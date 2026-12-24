import { t as T } from '../i18n'
import { useEffect, useRef, useState } from 'preact/hooks'
import { PIN_MAX, PIN_MIN, RELOCK_MS, validPin } from '../core/lock'
import { bioAvailable, bioEnabled, checkBio, checkPin, clearLock, disableBio, enableBio, lockAsked, lockEnabled, lockWait, resetDevice, setLockAsked, setPin } from '../data/applock'
import { Profiles } from '../data/store'
import { A, notify } from './ctx'
import { choose, confirmDialog, form, message, toast } from './kit'

// ---------------------------------------------------------------- state: asked at the start and after a while in the background
let locked = lockEnabled()
export const isLocked = () => locked
function unlock() { locked = false; notify() }

let leftAt = 0
if (typeof document !== 'undefined') document.addEventListener('visibilitychange', () => {
  if (document.hidden) { leftAt = Date.now(); return }
  if (!locked && leftAt && Date.now() - leftAt > RELOCK_MS && lockEnabled()) { locked = true; notify() }
})

/** the wait after wrong PINs as text */
const waitText = (ms: number) => { const s = Math.ceil(ms / 1000); return T`Too many wrong tries. Try again in ${s >= 60 ? `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')} min` : `${s} s`}.` }

export function LockScreen() {
  const [pin, setPinText] = useState('')
  const [err, setErr] = useState('')
  const [wait, setWait] = useState(lockWait())
  const [busy, setBusy] = useState(false)
  const [forgot, setForgot] = useState(false)
  const input = useRef<HTMLInputElement>(null)
  const bio = bioEnabled()

  const askBio = async (signal?: AbortSignal) => { if (await checkBio(signal)) unlock() }
  useEffect(() => {
    if (!bio) { input.current?.focus(); return }
    // some browsers only show it after a tap: then the button is there
    const ctl = new AbortController()
    askBio(ctl.signal)
    return () => ctl.abort()
  }, [])
  useEffect(() => { if (wait <= 0) return; const h = setInterval(() => setWait(lockWait()), 500); return () => clearInterval(h) }, [wait > 0])

  const submit = async (e: Event) => {
    e.preventDefault()
    if (busy || wait > 0 || !pin) return
    setBusy(true)
    const ok = await checkPin(pin)
    setBusy(false); setPinText('')
    if (ok) { unlock(); return }
    setErr(T('Wrong PIN.')); setWait(lockWait()); input.current?.focus()
  }
  const reset = async () => { A.store?.close?.(); await resetDevice(); location.reload() }

  return (
    <div class="lock" id="lock" role="dialog" aria-modal="true" aria-label={T('Spielraum is locked')}>
      <div class="lock-in">
        <img src="icon.svg" alt="" class="welcome-logo" />
        {forgot ? <>
          <h1>{T('PIN forgotten?')}</h1>
          <p>{T('The PIN cannot be recovered. You can reset the app: all data of all profiles on this device is deleted, and the PIN with it. Then you can restore a backup.')}</p>
          <p>{T('Without a backup the data is gone for good.')}</p>
          <button class="btn danger" id="lock-reset" onClick={reset}>{T('Delete all data and reset')}</button>
          <button class="btn ghost" id="lock-back" onClick={() => setForgot(false)}>{T('Back')}</button>
        </> : <form onSubmit={submit}>
          <h1>{T('Enter PIN')}</h1>
          <input ref={input} id="lock-pin" type="password" inputMode="numeric" autocomplete="off" maxLength={PIN_MAX} aria-label="PIN" value={pin} disabled={wait > 0}
            onInput={(e) => { setPinText((e.target as HTMLInputElement).value); setErr('') }} />
          <div class="red lock-err" role="alert">{wait > 0 ? waitText(wait) : err}</div>
          <button class="btn" id="lock-ok" type="submit" disabled={busy || wait > 0}>{T('Unlock')}</button>
          {bio && <button class="btn ghost" id="lock-bio" type="button" onClick={() => askBio()}>{T('Use fingerprint or face')}</button>}
          <button class="lock-link" id="lock-forgot" type="button" onClick={() => setForgot(true)}>{T('PIN forgotten?')}</button>
        </form>}
      </div>
    </div>
  )
}

// ---------------------------------------------------------------- setting it up
async function askNewPin(): Promise<boolean> {
  const r = await form(T('Set a PIN'), [
    { key: 'a', label: T`PIN (${PIN_MIN} to ${PIN_MAX} digits)`, type: 'pin' }, { key: 'b', label: T('Repeat PIN'), type: 'pin' }], {
    text: T('Spielraum asks for the PIN when it starts and after 5 minutes in the background. It protects against curious eyes; it does not encrypt the data on this device.\n\nIf you forget the PIN, only resetting the app and restoring a backup helps. So keep a backup.'),
    validate: (v): Record<string, string> | null => (!validPin(v.a as string) ? { a: T`Please enter ${PIN_MIN} to ${PIN_MAX} digits.` } : v.a !== v.b ? { b: T('The two PINs differ.') } : null) })
  if (!r || !('a' in r)) return false
  try { await setPin(r.a as string) } catch (e) { await message(T('PIN lock'), T('The browser could not save the PIN.')); return false }
  setLockAsked()
  return true
}

async function turnOnBio() {
  if (await enableBio()) toast(T('Fingerprint or face is on'))
  else await message(T('Fingerprint or face'), T('That did not work. The PIN stays on; you can try again under ⋮ → PIN lock…'))
}

async function setUp() {
  if (!(await askNewPin())) return
  toast(T('PIN lock is on'))
  if (await bioAvailable() && await confirmDialog(T('Fingerprint or face'), T('Also unlock Spielraum with fingerprint, face or the screen lock of this device? The PIN keeps working.'), T('Turn on'), false, T('Not now'))) await turnOnBio()
}

/** the current PIN before the lock is changed (the device may lie around unlocked) */
async function confirmPin(): Promise<boolean> {
  if (lockWait() > 0) { await message(T('PIN lock'), waitText(lockWait())); return false }
  const r = await form(T('Current PIN'), [{ key: 'p', label: 'PIN', type: 'pin' }])
  if (!r || !('p' in r)) return false
  if (await checkPin(r.p as string)) return true
  await message(T('PIN lock'), T('Wrong PIN.'))
  return false
}

/** ⋮ → PIN lock… */
export async function lockDialog() {
  if (!lockEnabled()) return setUp()
  const bio = bioEnabled(), can = bio || await bioAvailable()
  const items: [string, () => Promise<unknown>][] = [
    [T('Change PIN…'), async () => { if (await askNewPin()) toast(T('PIN changed')) }],
    ...(can ? [[bio ? T('Turn off fingerprint or face') : T('Turn on fingerprint or face'), async () => { if (bio) { disableBio(); toast(T('Fingerprint or face is off')) } else await turnOnBio() }] as [string, () => Promise<unknown>]] : []),
    [T('Turn off PIN lock'), async () => { clearLock(); toast(T('PIN lock is off')) }],
  ]
  const i = await choose(T('PIN lock'), items.map((x) => x[0]), { text: bio ? T('The PIN lock is on, also with fingerprint or face.') : T('The PIN lock is on.') })
  if (i !== undefined && await confirmPin()) await items[i][1]()
}

/** once per device, after the first import of own data: a PIN? */
export async function offerLock() {
  if (lockAsked() || lockEnabled() || Profiles.active().demo) return
  setLockAsked()
  if (await confirmDialog(T('Set up a PIN lock?'), T('Your bookings are in Spielraum now. Should the app ask for a PIN when it starts?\n\nYou can change this any time under ⋮ → PIN lock…'), T('Set a PIN…'), false, T('Not now'))) await setUp()
}

/** after restoring a backup the lock is off: always ask again */
export async function lockAfterRestore() {
  const was = lockEnabled()
  clearLock(); setLockAsked()
  const text = (was ? T('Restoring the backup has turned the PIN lock off.') : T('A backup does not contain a PIN lock.')) + ' ' + T('Set a PIN for this device now?')
  if (await confirmDialog(T('Backup restored'), text, T('Set a PIN…'), false, T('Not now'))) await setUp()
}
