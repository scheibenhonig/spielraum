/** Calendar dates as ISO strings "YYYY-MM-DD" (sortable as text) and months as "YYYY-MM". */
export type D = string
export type YM = string

const MS = 86400000
export const epoch = (d: D): number => {
  const y = +d.slice(0, 4), m = +d.slice(5, 7), day = +d.slice(8, 10)
  return Math.round(Date.UTC(y, m - 1, day) / MS)
}
export const fromEpoch = (n: number): D => new Date(n * MS).toISOString().slice(0, 10)
export const MIN_DATE: D = '0000-01-01'
export const MAX_DATE: D = '9999-12-31'

export const isLeap = (y: number) => (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0
export const lengthOfMonthYM = (y: number, m: number) => [31, isLeap(y) ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31][m - 1]
export const pad = (n: number, w = 2) => String(n).padStart(w, '0')
export const make = (y: number, m: number, d: number): D => `${pad(y, 4)}-${pad(m)}-${pad(d)}`

export const year = (d: D) => +d.slice(0, 4)
export const month = (d: D) => +d.slice(5, 7)
export const dayOfMonth = (d: D) => +d.slice(8, 10)
export const lengthOfMonth = (d: D) => lengthOfMonthYM(year(d), month(d))
export const withDayOfMonth = (d: D, day: number): D => make(year(d), month(d), day)
export const ymOf = (d: D): YM => d.slice(0, 7)
export const atDay = (ym: YM, day: number): D => make(+ym.slice(0, 4), +ym.slice(5, 7), day)

export const plusDays = (d: D, n: number): D => fromEpoch(epoch(d) + n)
export const minusDays = (d: D, n: number): D => plusDays(d, -n)
/** like java ChronoUnit.DAYS.between(a, b) */
export const daysBetween = (a: D, b: D): number => epoch(b) - epoch(a)
export const isBefore = (a: D, b: D) => a < b
export const isAfter = (a: D, b: D) => a > b
export const maxD = (a: D, b: D) => (a >= b ? a : b)
export const minD = (a: D, b: D) => (a <= b ? a : b)

/** java LocalDate.plusMonths: the day is kept where possible, else the last day of the month */
export const plusMonths = (d: D, n: number): D => {
  const idx = year(d) * 12 + (month(d) - 1) + n
  const y = Math.floor(idx / 12), m = idx - y * 12 + 1
  return make(y, m, Math.min(dayOfMonth(d), lengthOfMonthYM(y, m)))
}
export const minusMonths = (d: D, n: number) => plusMonths(d, -n)

export const plusMonthsYM = (ym: YM, n: number): YM => {
  const idx = +ym.slice(0, 4) * 12 + (+ym.slice(5, 7) - 1) + n
  const y = Math.floor(idx / 12)
  return `${pad(y, 4)}-${pad(idx - y * 12 + 1)}`
}
export const monthsBetweenYM = (a: YM, b: YM): number => (+b.slice(0, 4) - +a.slice(0, 4)) * 12 + (+b.slice(5, 7) - +a.slice(5, 7))
export const lengthOfYM = (ym: YM) => lengthOfMonthYM(+ym.slice(0, 4), +ym.slice(5, 7))
export const isValid = (y: number, m: number, d: number) => m >= 1 && m <= 12 && d >= 1 && d <= lengthOfMonthYM(y, m)

export const today = (): D => {
  const n = new Date()
  return make(n.getFullYear(), n.getMonth() + 1, n.getDate())
}
/** day of week 1 = Monday … 7 = Sunday */
export const dow = (d: D): number => ((epoch(d) + 3) % 7 + 7) % 7 + 1
