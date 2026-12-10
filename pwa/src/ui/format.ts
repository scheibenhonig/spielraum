import { lang, t as T } from '../i18n'
import { type D } from '../core/dates'
import { hasDefaultCashName } from '../core/manual'
import { MAIN } from '../data/store'

/** "−1.000,50 €" like the Android app (de-DE) */
export function money(c: number, plus = false): string {
  const a = Math.abs(Math.round(c))
  const body = String(Math.floor(a / 100)).replace(/\B(?=(\d{3})+(?!\d))/g, '.') + ',' + String(a % 100).padStart(2, '0') + ' €'
  return c < 0 ? '−' + body : (plus && c > 0 ? '+' : '') + body
}
export const moneyShort = (c: number) => money(c).replace(',00', '')
/** dd.MM. */
export const day = (d: D) => `${d.slice(8, 10)}.${d.slice(5, 7)}.`
/** dd.MM.yyyy */
export const date = (d: D | null | undefined) => (d ? `${d.slice(8, 10)}.${d.slice(5, 7)}.${d.slice(0, 4)}` : '–')
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
const MONATE = ['Jan', 'Feb', 'Mär', 'Apr', 'Mai', 'Jun', 'Jul', 'Aug', 'Sep', 'Okt', 'Nov', 'Dez']
export const monthShort = (d: D) => (lang === 'de' ? MONATE : MONTHS)[+d.slice(5, 7) - 1]
/** "Sep" or "Sep/Oct" for cycles that start late in a month */
export const monthName = (d: D, plusMonth: (d: D, n: number) => D) => monthShort(d) + (+d.slice(8, 10) > 15 ? '/' + monthShort(plusMonth(d, 1)) : '')
export const eurosInput = (c: number) => (c / 100).toFixed(2).replace('.', ',')
/** "October" in the current language (m = 1 … 12) */
export const monthLong = (m: number) => [T('January'), T('February'), T('March'), T('April'), T('May'), T('June'), T('July'), T('August'), T('September'), T('October'), T('November'), T('December')][m - 1]
/** a number with [digits] decimals as written in the current language: 1,3 / 1.3, 10.241 / 10,241 */
export const num = (x: number, digits = 0) => x.toLocaleString(lang === 'de' ? 'de-DE' : 'en-GB', { minimumFractionDigits: digits, maximumFractionDigits: digits })
/** an account's name; the cash account's default name ("Cash" in the data) in the current language */
export const accountLabel = (a: { id: string; name: string }) => (hasDefaultCashName(a) ? T('Cash') : a.name)
/** a profile's name; the main profile's default name ("My data" in the data) in the current language */
export const profileLabel = (p: { id: string; name: string }) => (p.id === MAIN && p.name === 'My data' ? T('My data') : p.name)
