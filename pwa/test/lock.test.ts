import { beforeEach, describe, expect, it, vi } from 'vitest'
import { pinHash, validPin, waitLeft, waitMs } from '../src/core/lock'
import { checkPin, clearLock, lockEnabled, lockWait, setPin } from '../src/data/applock'

describe('PIN lock', () => {
  beforeEach(() => { localStorage.clear(); vi.useRealTimers() })
  it('accepts 4 to 12 digits', () => {
    expect(['1234', '123456789012'].every(validPin)).toBe(true)
    expect(['123', '1234567890123', '12a4', '', ' 1234', '١٢٣٤'].some(validPin)).toBe(false)
  })
  it('hash: same as Android (core/Lock.kt)', async () => {
    expect(await pinHash('1234', 'salt', 1000)).toBe('fef292d231f6e6f5e787b22db128b0e50d2e75d0c3d7f2989e77f7202646717b')
  })
  it('waits longer after wrong tries; a changed clock cannot make it longer', () => {
    expect([0, 4, 5, 6, 7, 50].map(waitMs)).toEqual([0, 0, 30_000, 60_000, 120_000, 900_000])
    expect(waitLeft(5, 1000, 11_000)).toBe(20_000)
    expect(waitLeft(5, 1000, 40_000)).toBe(0)
    expect(waitLeft(5, 9e12, 1000)).toBe(30_000)
  })
  it('sets, checks and removes a PIN; never stores it in plain text', async () => {
    expect(lockEnabled()).toBe(false)
    await setPin('246810')
    expect(lockEnabled()).toBe(true)
    expect(Object.values({ ...localStorage }).join()).not.toContain('246810')
    expect(await checkPin('1111')).toBe(false)
    expect(await checkPin('246810')).toBe(true)
    for (let i = 0; i < 5; i++) await checkPin('1111')
    expect(lockWait()).toBeGreaterThan(20_000)
    expect(await checkPin('246810')).toBe(false) // even the right one has to wait
    clearLock()
    expect(lockEnabled()).toBe(false)
  })
})
