import { describe, expect, it } from 'vitest'
import { Carry, budgetHistory, startPot } from '../src/core/carry'

// the example of the comparison: budget 300 €, spent 250, 420, 280, 300, 150, 360
const cycles = ['2026-10-01', '2026-11-01', '2026-12-01', '2027-01-01', '2027-02-01', '2027-03-01'].map((s) => ({ start: s, end: s.slice(0, 8) + '28' }))
const spent = [25000, 42000, 28000, 30000, 15000, 36000]
const spentOf = (c: { start: string }) => spent[cycles.findIndex((x) => x.start === c.start)]

/** decide the cycles one after the other, as the app does at each cycle end */
function run(mode: 'OFF' | 'OVERRUNS' | 'BOTH') {
  const settings: Record<string, string> = {}
  for (let j = 0; j < cycles.length; j++) {
    const rows = budgetHistory('food', 30000, cycles.slice(0, j + 1), Carry.parse(settings), spentOf)
    const r = rows[j], amount = Carry.proposal(mode, r.result)
    settings[Carry.key('food', r.start)] = Carry.value(amount ?? 0, amount === null ? 0 : 1)
  }
  return budgetHistory('food', 30000, cycles, Carry.parse(settings), spentOf)
}

describe('budget history', () => {
  it('monthly budget, overruns made up: the cascade of the example', () => {
    const h = run('OVERRUNS')
    expect(h.map((r) => r.avail)).toEqual([30000, 30000, 18000, 20000, 20000, 30000])
    expect(h.map((r) => r.result)).toEqual([5000, -12000, -10000, -10000, 5000, -6000])
    expect(h.map((r) => r.carried)).toEqual([0, -12000, -10000, -10000, 0, -6000])
  })
  it('monthly budget, nothing carried', () => {
    const h = run('OFF')
    expect(h.every((r) => r.avail === 30000)).toBe(true)
    expect(h.map((r) => r.carried)).toEqual([0, 0, 0, 0, 0, 0])
  })
  it('pot: leftovers stay, it goes negative and fills up again', () => {
    const h = run('BOTH')
    expect(h.map((r) => r.pot)).toEqual([5000, -7000, -5000, -5000, 10000, 4000])
    expect(h[h.length - 1].pot).toBe(6 * 30000 - spent.reduce((a, b) => a + b, 0))
  })
  it('an exception set by hand changes the following cycles', () => {
    const settings: Record<string, string> = { [Carry.key('food', cycles[1].start)]: Carry.value(0, 0) }
    const h = budgetHistory('food', 30000, cycles.slice(0, 3), Carry.parse(settings), spentOf)
    expect(h[1].carried).toBe(0)
    expect(h[2].avail).toBe(30000)
  })
})

describe('starting a pot', () => {
  it('with all earlier cycles: the pot is the sum of all results', () => {
    const w = startPot('food', 30000, cycles, [], spentOf, true)
    const h = budgetHistory('food', 30000, cycles, Carry.parse(w), spentOf)
    expect(h.map((r) => r.pot)).toEqual([5000, -7000, -5000, -5000, 10000, 4000])
  })
  it('from now: the pot starts at zero, earlier decisions are replaced', () => {
    const old = { [Carry.key('food', cycles[5].start)]: Carry.value(-6000, 1) }
    const w = startPot('food', 30000, cycles, Carry.parse(old), spentOf, false)
    const h = budgetHistory('food', 30000, cycles, Carry.parse({ ...old, ...w }), spentOf)
    expect(h[h.length - 1].pot).toBe(0)
    expect(Object.keys(w).length).toBe(6)
  })
})
