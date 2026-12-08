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
