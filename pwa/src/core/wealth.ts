import { type D, daysBetween } from './dates'
import type { Account } from './model'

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
