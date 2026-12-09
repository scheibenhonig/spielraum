import { lang } from '../i18n'
import { type D } from '../core/dates'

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
