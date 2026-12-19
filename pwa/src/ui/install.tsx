import { t as T } from '../i18n'
import { useEffect, useState } from 'preact/hooks'
import { ns } from '../channel'
import { Dialog, message, showDialog } from './kit'

/**
 * "Install as app": a floating pill at the bottom right.
 * Chrome / Edge / Android fire `beforeinstallprompt`; the event is kept and the pill shows the browser's prompt.
 * iOS has no prompt: the pill opens short instructions (Share → Add to Home Screen).
 * Other browsers without install support (Firefox desktop, Safari on the Mac) get no pill, nor does the installed app.
 * ✕ hides it for 30 days (localStorage).
 */
interface InstallPromptEvent extends Event {
  prompt: () => Promise<unknown>
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed'; platform?: string }>
}

const KEY = ns('spielraum.installHidden')
const HIDE_MS = 30 * 86400000

let deferred: InstallPromptEvent | null = null
let installed = false
let closed = false
const subs = new Set<() => void>()
const emit = () => subs.forEach((f) => f())

if (typeof window !== 'undefined') {
  window.addEventListener('beforeinstallprompt', (e) => { e.preventDefault(); deferred = e as InstallPromptEvent; emit() })
  window.addEventListener('appinstalled', () => { deferred = null; installed = true; emit() })
  // Chrome moves the tab into the app window after installing: display-mode changes
  try { matchMedia('(display-mode: standalone)').addEventListener?.('change', emit) } catch { /* ignore */ }
}

/** the app runs installed (home screen, app window), not in a browser tab */
export function standalone(): boolean {
  try {
    if ((navigator as { standalone?: boolean }).standalone === true) return true
    return ['standalone', 'fullscreen', 'minimal-ui', 'window-controls-overlay'].some((m) => matchMedia(`(display-mode: ${m})`).matches)
  } catch { return false }
}

/** iPhone, iPad (iPadOS says "Macintosh", but has a touch screen), iPod */
export const isIOS = (): boolean =>
  /iPhone|iPad|iPod/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)

function hiddenByUser(): boolean {
  if (closed) return true
  try { const t = Number(localStorage.getItem(KEY)); return t > 0 && Date.now() - t < HIDE_MS } catch { return false }
}

export type InstallWay = 'prompt' | 'ios' | null

/** how the app can be installed here, or null: no pill */
export function installWay(): InstallWay {
  if (installed || standalone() || hiddenByUser()) return null
  if (deferred) return 'prompt'
  return isIOS() ? 'ios' : null
}

export function useInstallWay(): InstallWay {
  const [, force] = useState(0)
  useEffect(() => { const f = () => force((n) => n + 1); subs.add(f); return () => { subs.delete(f) } }, [])
  return installWay()
}

/** the browser's install prompt; it can be shown only once, so the pill goes (a new event brings it back) */
async function prompt() {
  const e = deferred
  if (!e) return
  deferred = null
  emit()
  try {
    await e.prompt()
    if ((await e.userChoice).outcome === 'accepted') installed = true
  } catch {
    await message(T('Install Spielraum as an app'), T('Open the browser menu and choose “Install” or “Add to home screen”.'))
  }
  emit()
}

const ShareIcon = () => (
  <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M12 3.5v11M8 7.5l4-4 4 4" /><path d="M9 10H7a1.5 1.5 0 0 0-1.5 1.5v8A1.5 1.5 0 0 0 7 21h10a1.5 1.5 0 0 0 1.5-1.5v-8A1.5 1.5 0 0 0 17 10h-2" />
  </svg>)
const AddIcon = () => (
  <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <rect x="4" y="4" width="16" height="16" rx="4" /><path d="M12 8.5v7M8.5 12h7" />
  </svg>)

/** iOS: there is no install prompt, so explain the way through the Share menu */
export const iosHelp = () => showDialog<void>((close) =>
  <Dialog title={T('Install Spielraum as an app')} plain buttons={<button id="dlg-ok" onClick={() => close()}>OK</button>}>
    <ol class="install-steps" id="install-steps">
      <li><span class="ic"><ShareIcon /></span><span>{T('Tap the Share button in the browser bar (on newer iPhones you find it in the ⋯ menu).')}</span></li>
      <li><span class="ic"><AddIcon /></span><span>{T('Choose “Add to Home Screen”. If you don’t see it, scroll down.')}</span></li>
      <li><span class="ic">✓</span><span>{T('Tap “Add”. Spielraum is then on your home screen and opens like an app.')}</span></li>
    </ol>
    <div class="sub big">{T('As an app it runs without the browser bars, and Safari keeps its data even when you don’t open it for a while.')}</div>
  </Dialog>)

export function InstallPill({ way }: { way: Exclude<InstallWay, null> }) {
  const hide = () => { closed = true; try { localStorage.setItem(KEY, String(Date.now())) } catch { /* ignore */ } emit() }
  return (
    <div class="install-pill" id="install-pill">
      <button class="go" id="install-go" onClick={way === 'prompt' ? prompt : iosHelp}><span aria-hidden="true">📲</span>{T('Install as app')}</button>
      <button class="x" id="install-hide" onClick={hide} title={T('Hide for 30 days')} aria-label={T('Hide for 30 days')}>✕</button>
    </div>
  )
}
