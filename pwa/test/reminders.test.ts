import { describe, expect, it } from 'vitest'
import { DEFAULT_DAYS, RemindKey, isDue, remindDays } from '../src/core/reminders'

describe('reminders', () => {
  it('defaults, own days, off', () => {
    const s = { [RemindKey.asset('scalable')]: '7', [RemindKey.source('revolut')]: '0', [RemindKey.backup]: 'x' }
    expect(remindDays(s, RemindKey.asset('scalable'), DEFAULT_DAYS.asset)).toBe(7)
    expect(remindDays(s, RemindKey.asset('other'), DEFAULT_DAYS.asset)).toBe(30)
    expect(remindDays(s, RemindKey.source('revolut'), DEFAULT_DAYS.source)).toBeNull()
    expect(remindDays(s, RemindKey.backup, DEFAULT_DAYS.backup)).toBe(7)
  })
  it('is due after the days have passed, never when off', () => {
    expect(isDue('2026-12-10', '2026-12-17', 7)).toBe(false)
    expect(isDue('2026-12-10', '2026-12-18', 7)).toBe(true)
    expect(isDue(null, '2026-12-18', 7)).toBe(true)
    expect(isDue('2020-01-01', '2026-12-18', null)).toBe(false)
  })
})
