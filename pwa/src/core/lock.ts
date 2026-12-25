import { pbkdf2Async } from '@noble/hashes/pbkdf2.js'
import { sha256 } from '@noble/hashes/sha2.js'

/**
 * PIN lock, the rules shared with Android (core/Lock.kt). The PIN locks the screen; it does not encrypt the data.
 * Only a salted hash is stored, on this device and outside of the database, so it is never part of a backup or sync.
 */
export const PIN_MIN = 4
export const PIN_MAX = 12
/** back from the background after more than this: ask again */
export const RELOCK_MS = 5 * 60_000
export const PIN_ITER = 100_000
const FREE_TRIES = 5
const WAIT_MAX_MS = 15 * 60_000

export const validPin = (s: string): boolean => new RegExp(`^[0-9]{${PIN_MIN},${PIN_MAX}}$`).test(s)

/** the wait after [fails] wrong PINs in a row: none for the first ones, then 30 s, doubling up to 15 minutes */
export const waitMs = (fails: number): number => (fails < FREE_TRIES ? 0 : Math.min(WAIT_MAX_MS, 30_000 * 2 ** Math.min(20, fails - FREE_TRIES)))

/** still to wait at [now]; never more than the wait itself (the clock may have been changed) */
export const waitLeft = (fails: number, lastFail: number, now: number): number => {
  const w = waitMs(fails)
  return Math.max(0, Math.min(w, lastFail + w - now))
}

const hex = (b: Uint8Array) => Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('')
export async function pinHash(pin: string, salt: string, iter = PIN_ITER): Promise<string> {
  const enc = new TextEncoder()
  return hex(await pbkdf2Async(sha256, enc.encode(pin), enc.encode(salt), { c: iter, dkLen: 32 }))
}
export const newSalt = (): string => hex(crypto.getRandomValues(new Uint8Array(16)))
