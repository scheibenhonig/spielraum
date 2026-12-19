import { describe, expect, it } from 'vitest'
import { type Goal, goalKey, goalValue, parseGoals, planGoals, withGoals, cyclesUntil, goalsOver, potFromPlan } from '../src/core/pots'
import { tx } from '../src/core/model'
import { planned } from '../src/core/planned'

const g = (o: Partial<Goal>): Goal => ({ id: 'g1', cat: 'c_holiday', name: 'Urlaub', amount: 200000, date: '2027-07-10', cats: [], from: null, to: null, ...o })

describe('pot goals', () => {
  it('are stored as settings and read back', () => {
    const a = g({ cats: ['dining', 'travel'], from: '2027-07-01', to: '2027-07-14' })
    const back = parseGoals({ [goalKey(a)]: goalValue(a), 'potgoal:x:broken': '{' })
    expect(back).toEqual([a])
  })
  it('count cycles to the goal', () => {
    expect(cyclesUntil('2026-12-01', '2026-12-20')).toBe(0)
    expect(cyclesUntil('2026-12-01', '2027-07-10')).toBe(7)
  })
  it('the example: 400 € now, 150 € per cycle, 2,000 € in 7 cycles → 1,450 €, 229 € needed', () => {
    const p = planGoals([g({})], 40000, 15000, '2026-12-01', '2026-12-19')
    expect(p.goals[0].potThen).toBe(145000)
    expect(p.goals[0].short).toBe(55000)
    expect(p.needed).toBe(22858)
    expect(p.path.at(-2)!.goal?.name).toBe('Urlaub')
    expect(p.path.find((x) => x.k === 7)!.pot).toBe(145000 - 200000)
  })
  it('enough deposit: nothing needed', () => {
    expect(planGoals([g({})], 40000, 25000, '2026-12-01', '2026-12-19').needed).toBeNull()
  })
  it('take bookings of further categories in the window, not hand-picked ones', () => {
    const goals = [g({ cats: ['dining'], from: '2027-07-01', to: '2027-07-14' })]
    const of = withGoals(goals, () => 'dining')
    expect(of(tx({ id: 'a', account: 'x', date: '2027-07-05', amount: -3000 }))).toBe('c_holiday')
    expect(of(tx({ id: 'b', account: 'x', date: '2027-07-20', amount: -3000 }))).toBe('dining')
    expect(of(tx({ id: 'c', account: 'x', date: '2027-07-05', amount: -3000, categoryOverride: 'dining' }))).toBe('dining')
  })
  it('without a window: the goal month', () => {
    const of = withGoals([g({ cats: ['travel'] })], () => 'travel')
    expect(of(tx({ id: 'a', account: 'x', date: '2027-07-31', amount: -1 }))).toBe('c_holiday')
    expect(of(tx({ id: 'b', account: 'x', date: '2027-08-01', amount: -1 }))).toBe('travel')
  })
  it('a pot can end once its goals are over', () => {
    expect(goalsOver([g({ date: '2027-07-10' })], '2027-08-01')).toBe(true)
    expect(goalsOver([g({ date: '2027-07-10' })], '2027-07-01')).toBe(false)
  })
  it('migration: a plan saved up for becomes a pot with one goal', () => {
    const p = planned({ id: 'p', name: 'Fahrrad', amount: -120000, date: '2027-06-30', start: '2026-07-01', saveUp: true })
    const m = potFromPlan(p, 'c_fahrrad', '2026-12-01', '2026-11-01')
    expect(m.goal).toMatchObject({ cat: 'c_fahrrad', name: 'Fahrrad', amount: 120000, date: '2027-06-30' })
    expect(m.deposit).toBeGreaterThan(9000); expect(m.deposit).toBeLessThan(11000)
    expect(m.saved).toBeGreaterThan(45000); expect(m.saved).toBeLessThan(55000)
  })
})
