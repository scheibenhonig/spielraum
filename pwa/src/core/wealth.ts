import { type D, daysBetween, isBefore, plusDays } from './dates'
import type { Account, Tx } from './model'

export type AssetKind = 'CASH' | 'SECURITIES' | 'LONG_TERM'
export const ASSET_LABEL: Record<AssetKind, string> = { CASH: 'Available today', SECURITIES: 'Within days', LONG_TERM: 'Long-term' }
export const ASSET_HINT: Record<AssetKind, string> = {
  CASH: 'cash or call money you can withdraw on the day',
  SECURITIES: 'stocks, ETFs, funds — selling takes a few days',
  LONG_TERM: 'fixed-term deposits, pension, building savings …',
}
export interface Asset { id: string; name: string; kind: AssetKind; value: number; asOf: D; note: string }
export interface AssetValue { assetId: string; date: D; value: number }

export const STALE_DAYS = 30
export interface WealthSummary {
  counted: number; otherAccounts: number; byKind: Partial<Record<AssetKind, number>>; stale: Asset[]
  availableToday: number; withinDays: number; longTerm: number; total: number
}
const sum = (xs: number[]) => xs.reduce((a, b) => a + b, 0)

export function wealthSummary(accounts: Account[], assets: Asset[], today: D): WealthSummary {
  const eur = accounts.filter((a) => a.currency === 'EUR')
  const byKind: Partial<Record<AssetKind, number>> = {}
  for (const a of assets) byKind[a.kind] = (byKind[a.kind] ?? 0) + a.value
  const counted = sum(eur.filter((a) => a.include).map((a) => a.balance ?? 0))
  const otherAccounts = sum(eur.filter((a) => !a.include).map((a) => a.balance ?? 0))
  const availableToday = counted + otherAccounts + (byKind.CASH ?? 0)
  const withinDays = byKind.SECURITIES ?? 0, longTerm = byKind.LONG_TERM ?? 0
  return { counted, otherAccounts, byKind, stale: assets.filter((a) => daysBetween(a.asOf, today) > STALE_DAYS), availableToday, withinDays, longTerm, total: availableToday + withinDays + longTerm }
}

/** total of the assets over time: on each day a value was entered, the latest value of every asset */
export function wealthHistory(values: AssetValue[]): [D, number][] {
  const byAsset = new Map<string, AssetValue[]>()
  for (const v of values) (byAsset.get(v.assetId) ?? byAsset.set(v.assetId, []).get(v.assetId)!).push(v)
  for (const l of byAsset.values()) l.sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0))
  return [...new Set(values.map((v) => v.date))].sort().map((d) => [d, sum([...byAsset.values()].map((l) => { const x = l.filter((v) => v.date <= d); return x.length ? x[x.length - 1].value : 0 }))] as [D, number])
}

/**
 * Total wealth over the whole time of the data: the euro accounts, worked back from today's balance with their
 * bookings, plus the investments with their entered values (before the first one: that one, so entering a value
 * does not look like a gain). One point every [step] days and today.
 */
export function wealthTimeline(accounts: Account[], txs: Tx[], assets: Asset[], values: AssetValue[], today: D, step = 7): [D, number][] {
  const accs = new Set(accounts.filter((a) => a.currency === 'EUR' && a.balance !== null).map((a) => a.id))
  const now = sum(accounts.filter((a) => accs.has(a.id)).map((a) => a.balance ?? 0))
  const mine = txs.filter((t) => accs.has(t.account) && !isBefore(today, t.date)).sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : 0))
  if (!mine.length) return []
  const hist = new Map<string, AssetValue[]>()
  for (const a of assets) hist.set(a.id, [...values.filter((v) => v.assetId === a.id), { assetId: a.id, date: a.asOf, value: a.value }].sort((x, y) => (x.date < y.date ? -1 : x.date > y.date ? 1 : 0)))
  const assetsAt = (d: D) => sum([...hist.values()].map((l) => { const x = l.filter((v) => v.date <= d); return x.length ? x[x.length - 1].value : l[0].value }))
  const first = mine[mine.length - 1].date
  const days: D[] = []
  for (let d = today; !isBefore(d, first); d = plusDays(d, -step)) days.push(d)
  if (days[days.length - 1] !== first) days.push(first)
  // walk back from today: the balance at the end of day d is today's minus everything booked after d
  let i = 0, after = 0
  const out: [D, number][] = []
  for (const d of days) {
    while (i < mine.length && mine[i].date > d) after += mine[i++].amount
    out.push([d, now - after + assetsAt(d)])
  }
  return out.reverse()
}
