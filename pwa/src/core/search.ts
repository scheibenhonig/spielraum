import { Keys } from './categories'
import { Text } from './text'
import type { Tx } from './model'

const amountLike = /^[-+−]?\d{1,3}(?:[.,]?\d{3})*(?:[.,]\d{1,2})?$|^[-+−]?\d+(?:[.,]\d{1,2})?$/

/** Free-text search over bookings: name, purpose, booking text, category, or an amount. */
export function searchMatches(t: Tx, query: string, categoryName = ''): boolean {
  const q = Text.fold(query.trim())
  if (q === '') return true
  if (Text.fold(Keys.display(t) + ' ' + t.counterparty + ' ' + t.purpose + ' ' + t.bookingText + ' ' + categoryName).includes(q)) return true
  return amountMatches(t.amount, query)
}

/** "45" matches 45,00 € and −45,xx €; "45,5" matches 45,50; "-45" only payments, "+45" only money in. */
export function amountMatches(amount: number, query: string): boolean {
  const s = query.trim().replace(/ /g, '').replace(/€/g, '')
  if (!amountLike.test(s)) return false
  if ((s.startsWith('-') || s.startsWith('−')) && amount >= 0) return false
  if (s.startsWith('+') && amount < 0) return false
  const body = s.replace(/^[-+−]+/, '')
  const q = Text.cents(body)
  if (q === null) return false
  const a = Math.abs(amount)
  const i = Math.max(body.lastIndexOf(','), body.lastIndexOf('.'))
  const dec = i >= 0 && body.length - i - 1 >= 1 && body.length - i - 1 <= 2 ? body.length - i - 1 : 0
  if (dec === 0) return Math.trunc(a / 100) === Math.trunc(q / 100)
  if (dec === 1) return Math.trunc(a / 10) === Math.trunc(q / 10)
  return a === q
}
