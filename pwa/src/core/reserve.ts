import type { D } from './dates'

/**
 * Money put aside virtually ("reserve"): a gift or any other one-off money that came in and should
 * not raise this cycle's Spielraum. It stays in the balance; the Spielraum ignores [amount] of the
 * booking [tx]. Parts can be released into a later cycle's Spielraum. Stored as a setting
 * "reserve:<id>" (JSON), so the Android app's backup format carries it along untouched.
 */
export interface Reserve {
  id: string
  name: string
  /** total put aside (positive cents) */
  amount: number
  /** the day it was put aside */
  date: D
  /** booking it was taken from ('' = none) */
  tx: string
  /** expected income (plan) it came from ('' = none) */
  plan: string
  note: string
  /** parts released into the Spielraum of the cycle containing [date] */
  releases: { date: D; amount: number }[]
}

export const RESERVE_PREFIX = 'reserve:'
export const reserveKey = (id: string) => RESERVE_PREFIX + id
export const reserveValue = (r: Reserve) => JSON.stringify({ name: r.name, amount: r.amount, date: r.date, tx: r.tx, plan: r.plan, note: r.note, rel: r.releases.map((x) => [x.date, x.amount]) })

export function parseReserves(settings: Record<string, string>): Reserve[] {
  const out: Reserve[] = []
  for (const [k, v] of Object.entries(settings)) {
    if (!k.startsWith(RESERVE_PREFIX)) continue
    try {
      const o = JSON.parse(v)
      if (typeof o.amount !== 'number' || o.amount <= 0 || typeof o.date !== 'string') continue
      out.push({ id: k.slice(RESERVE_PREFIX.length), name: String(o.name ?? ''), amount: o.amount, date: o.date, tx: String(o.tx ?? ''), plan: String(o.plan ?? ''),
        note: String(o.note ?? ''), releases: (Array.isArray(o.rel) ? o.rel : []).filter((x: unknown) => Array.isArray(x) && typeof x[0] === 'string' && typeof x[1] === 'number').map((x: [string, number]) => ({ date: x[0], amount: x[1] })) })
    } catch { /* ignore a damaged entry */ }
  }
  return out.sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : a.id < b.id ? -1 : 1))
}

export const released = (r: Reserve) => r.releases.reduce((s, x) => s + x.amount, 0)
/** still set aside (positive cents) */
export const reserveLeft = (r: Reserve) => Math.max(0, r.amount - released(r))
export const totalReserved = (rs: Reserve[]) => rs.reduce((s, r) => s + reserveLeft(r), 0)

/** booking id → part of it put aside (the Spielraum ignores it) */
export function asideByTx(rs: Reserve[]): Record<string, number> {
  const out: Record<string, number> = {}
  for (const r of rs) if (r.tx) out[r.tx] = (out[r.tx] ?? 0) + r.amount
  return out
}

/** what was released into the cycle [start]..[end] (positive) */
export const releasedIn = (rs: Reserve[], start: D, end: D) => rs.reduce((s, r) => s + r.releases.filter((x) => x.date >= start && x.date <= end).reduce((a, x) => a + x.amount, 0), 0)
