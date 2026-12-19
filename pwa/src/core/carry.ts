import { type D, daysBetween, isValid } from './dates'

export type CarryMode = 'OFF' | 'OVERRUNS' | 'BOTH'
export const CARRY_LABEL: Record<CarryMode, string> = { OFF: 'Off', OVERRUNS: 'Overruns only', BOTH: 'Overruns and leftovers' }

/** A budget result carried into the following cycles: amount < 0 an overrun to make up, > 0 a leftover; spread over [cycles] cycles. */
export interface CarryEntry { category: string; from: D; amount: number; cycles: number }

export const Carry = {
  PREFIX: 'carry:', MODE: 'carry_mode', SPREAD: 'carry_spread', PER_CATEGORY: 'carrycat:',
  key: (cat: string, from: D) => `carry:${cat}:${from}`,
  value: (amount: number, cycles: number) => `${amount}|${cycles}`,

  parse(settings: Record<string, string>): CarryEntry[] {
    const out: CarryEntry[] = []
    for (const [k, v] of Object.entries(settings)) {
      if (!k.startsWith(Carry.PREFIX)) continue
      const rest = k.slice(Carry.PREFIX.length)
      const i = rest.lastIndexOf(':')
      const cat = rest.slice(0, i), from = rest.slice(i + 1)
      if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !isValid(+from.slice(0, 4), +from.slice(5, 7), +from.slice(8, 10))) continue
      const j = v.indexOf('|')
      const a = Number(j < 0 ? v : v.slice(0, j))
      if (!Number.isInteger(a)) continue
      const c = j < 0 ? 1 : parseInt(v.slice(j + 1), 10)
      out.push({ category: cat, from, amount: a, cycles: Number.isNaN(c) ? 1 : Math.min(12, Math.max(0, c)) })
    }
    return out
  },

  mode(settings: Record<string, string>, cat?: string): CarryMode {
    const raw = (cat ? settings[Carry.PER_CATEGORY + cat] : undefined) ?? settings[Carry.MODE]
    return raw === 'OVERRUNS' || raw === 'BOTH' ? raw : 'OFF'
  },
  spread(settings: Record<string, string>): number {
    const n = parseInt(settings[Carry.SPREAD] ?? '', 10)
    return Number.isNaN(n) ? 1 : Math.min(3, Math.max(1, n))
  },

  /** share of [e] in its [k]-th cycle after the source cycle (the last share takes the rounding rest) */
  share(e: CarryEntry, k: number): number {
    if (e.cycles <= 0 || k < 1 || k > e.cycles) return 0
    const base = Math.trunc(e.amount / e.cycles)
    return k === e.cycles ? e.amount - base * (e.cycles - 1) : base
  },

  /** Carried amount per category for a cycle whose previous cycles start at [prevStarts] (newest first). */
  applied(entries: CarryEntry[], prevStarts: D[]): Record<string, number> {
    const out: Record<string, number> = {}
    for (const e of entries) {
      const k = prevStarts.findIndex((d) => Math.abs(daysBetween(d, e.from)) <= 7) + 1
      if (k <= 0) continue
      const v = Carry.share(e, k)
      if (v !== 0) out[e.category] = (out[e.category] ?? 0) + v
    }
    return out
  },

  /** what the global / budget setting carries of a cycle's [result] (limit after carry − spent); null = nothing */
  proposal(mode: CarryMode, result: number): number | null {
    if (Math.abs(result) < 100) return null
    if (result < 0 && mode !== 'OFF') return result
    if (result > 0 && mode === 'BOTH') return result
    return null
  },
}

/** a budget's result in a finished cycle */
export interface CarryResult { category: string; start: D; end: D; limit: number; spent: number }
export const carryResultValue = (r: CarryResult) => r.limit - r.spent

/**
 * The kind of a budget, stored as its carry mode (same settings as before, so Android and older backups
 * keep working): a monthly budget whose overruns are made up in the next cycle (OVERRUNS), one where
 * nothing is carried (OFF), or a pot (BOTH): leftovers and overruns stay in it, it may go negative.
 */
export type BudgetKind = CarryMode
export const KIND_LABEL: Record<BudgetKind, string> = {
  OVERRUNS: 'Monthly budget — overruns are made up next cycle', OFF: 'Monthly budget — nothing carried', BOTH: 'Pot — leftovers stay, may go negative',
}
export const KIND_SHORT: Record<BudgetKind, string> = { OVERRUNS: 'Monthly budget, overruns made up', OFF: 'Monthly budget', BOTH: 'Pot' }

/** one finished cycle of a budget */
export interface CycleRow {
  start: D; end: D
  /** budget available in the cycle (limit + what was carried in) */
  avail: number
  spent: number
  /** avail − spent: < 0 over, > 0 left */
  result: number
  /** what of the result goes on (into the next cycle / stays in the pot); 0 = nothing; null = not decided */
  carried: number | null
  /** spread over more than one cycle (older decisions) */
  spread: number
  /** pot only: the pot after this cycle */
  pot: number
}

/**
 * The finished cycles of budget [cat] with base [limit], oldest first. [cycles] oldest first, [spentOf]
 * what was spent in a cycle. Carried amounts come from the stored entries (as in the forecast).
 */
export function budgetHistory(cat: string, limit: number, cycles: { start: D; end: D }[], entries: CarryEntry[], spentOf: (c: { start: D; end: D }) => number): CycleRow[] {
  const mine = entries.filter((e) => e.category === cat)
  return cycles.map((c, j) => {
    const before = cycles.slice(0, j).map((x) => x.start).reverse()
    const carriedIn = Carry.applied(mine, before)[cat] ?? 0
    const avail = limit + carriedIn
    const spent = spentOf(c)
    const e = mine.find((x) => Math.abs(daysBetween(x.from, c.start)) <= 7) ?? null
    const upTo = cycles.slice(0, j + 1).map((x) => x.start).reverse()
    // the pot after this cycle = what is carried into the next one
    const pot = Carry.applied(mine, upTo)[cat] ?? 0
    return { start: c.start, end: c.end, avail, spent, result: avail - spent, carried: e ? (e.cycles === 0 ? 0 : e.amount) : null, spread: e?.cycles ?? 0, pot }
  })
}

/**
 * Settings that start a pot for budget [cat]: with [fromStart] every finished cycle (oldest first) adds its
 * result to the pot, one after the other, as if it had been a pot all along; else the pot starts empty with
 * the running cycle (the finished cycles carry nothing). Returns setting key → value for all [cycles].
 */
export function startPot(cat: string, limit: number, cycles: { start: D; end: D }[], entries: CarryEntry[], spentOf: (c: { start: D; end: D }) => number, fromStart: boolean): Record<string, string> {
  const out: Record<string, string> = {}
  let es = entries.filter((e) => e.category !== cat)
  for (let j = 0; j < cycles.length; j++) {
    const rows = budgetHistory(cat, limit, cycles.slice(0, j + 1), es, spentOf)
    const r = rows[j]
    const amount = fromStart ? r.result : 0
    const v = Carry.value(amount, amount === 0 ? 0 : 1)
    out[Carry.key(cat, r.start)] = v
    es = [...es, { category: cat, from: r.start, amount, cycles: amount === 0 ? 0 : 1 }]
  }
  return out
}
