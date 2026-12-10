import { type D, minD } from './dates'
import { Categories, OTHER } from './categories'
import { CASH, manualBooking, MANUAL_PREFIX } from './manual'
import { type Account, type Tx } from './model'
import { type Planned, planned } from './planned'
import { Text } from './text'

export const SCHEME = 'spielraum'

export type LinkAction = { kind: 'plan'; plan: Planned; summary: string } | { kind: 'booking'; tx: Tx; summary: string }
export interface LinkResult { actions: LinkAction[]; errors: string[]; warnings: string[] }

/** the format, for the help page and to give to an AI assistant */
export const LINK_FORMAT = `
Spielraum links add entries after you confirm them. One link per entry; several links in one text are fine.

Planned payment or expected income:
spielraum://plan?name=Bike&amount=-1000&date=2027-04-01
  name     what it is (required)
  amount   in euros, negative = payment, positive = income or money back (required)
  date     when it is due, YYYY-MM-DD (required)
  saveup   1 = save up for it until the date (payments only)
  hint     a word the booking will contain (shop name), for matching
  category a category name, e.g. Groceries, Shopping, Travel
  account  the account's name or IBAN it is expected on (optional)

Booking that is not in a bank export yet (e.g. cash):
spielraum://booking?date=2026-10-18&amount=-23.50&name=Bakery&category=Groceries
  date, amount, name as above; note (optional text); account=cash (default) or the account's name

Write spaces as %20 or +. Amounts may use a comma or a dot for cents.
`.trim()

const linkRe = () => /spielraum:\/\/[^\s<>"'`)\]]+/gi

export const findLinks = (text: string): string[] => (text.match(linkRe()) ?? []).map((s) => s.replace(/[.,;!?]+$/, ''))
export const hasLinks = (text: string | null | undefined): boolean => !!text && linkRe().test(text)

/** category id for a name or id (case-insensitive, with or without the icon); null if unknown */
export function categoryByName(raw: string): string | null {
  const q = Text.fold(raw.trim())
  if (q === '') return null
  const all = Categories.all
  return (all.find((c) => Text.fold(c.id) === q || Text.fold(c.name) === q || Text.fold(`${c.icon} ${c.name}`) === q)
    ?? all.find((c) => Text.fold(c.name).startsWith(q)))?.id ?? null
}

/** 2027-03-01 → 01.03.2027, as the app shows dates */
const dmy = (d: D) => `${d.slice(8, 10)}.${d.slice(5, 7)}.${d.slice(0, 4)}`

const dec = (s: string) => { try { return decodeURIComponent(s.replace(/\+/g, ' ')) } catch { return s } }

export function parseLinks(text: string, today: D, accounts: Account[] = [], idBase: number = Date.now()): LinkResult {
  const actions: LinkAction[] = [], errors: string[] = [], warnings: string[] = []
  findLinks(text).forEach((link, i) => {
    try {
      const rest = link.slice(SCHEME.length + 3)
      const kind = Text.fold(rest.split('?')[0].replace(/^\/+|\/+$/g, '').trim())
      const q: Record<string, string> = {}
      const qs = rest.includes('?') ? rest.slice(rest.indexOf('?') + 1) : ''
      for (const part of qs.split('&')) if (part.includes('=')) q[Text.fold(part.slice(0, part.indexOf('=')))] = dec(part.slice(part.indexOf('=') + 1)).trim()
      const isPlan = kind === 'plan' || kind === 'expect' || kind === 'expected'
      if (!isPlan && kind !== 'booking') throw new Error(`unknown kind “${kind}” (plan or booking)`)
      const need = (k: string): string => { const v = q[k]; if (!v) throw new Error(`“${k}” is missing`); return v }
      const name = need('name')
      const amount = Text.cents(need('amount'))
      if (amount === null || amount === 0) throw new Error(`amount “${q['amount']}” is not a number`)
      const date = Text.date(need('date'))
      if (!date) throw new Error(`date “${q['date']}” is not a date`)
      let cat: string | null = null
      if (q['category']) cat = categoryByName(q['category']) ?? (warnings.push(`${name}: category “${q['category']}” is unknown, using Other`), OTHER)
      const findAcc = (a: string) => accounts.find((x) => Text.fold(x.name) === Text.fold(a) || x.id === a || x.iban === a.replace(/ /g, ''))?.id
      if (isPlan) {
        const sv = q['saveup']
        const save = !!sv && (sv === '1' || Text.fold(sv) === 'true' || Text.fold(sv) === 'yes') && amount < 0
        let acc = ''
        if (q['account']) acc = findAcc(q['account']) ?? (warnings.push(`${name}: account “${q['account']}” not found, any account`), '')
        const p = planned({ id: `p${idBase}_${i}`, name, amount, date, start: minD(today, date), saveUp: save, hint: q['hint'] ?? '', category: cat ?? OTHER, account: acc })
        actions.push({ kind: 'plan', plan: p, summary: `${amount < 0 ? 'Plan' : 'Expected'}: ${name} ${Text.euro(amount)} on ${dmy(date)}` + (save ? ' (save up)' : '') })
      } else {
        const raw = q['account']
        let acc: string
        if (!raw || Text.fold(raw) === 'cash') acc = CASH
        else acc = findAcc(raw) ?? (warnings.push(`${name}: account “${raw}” not found, using Cash`), CASH)
        const t = { ...manualBooking(acc, date, amount, name, q['note'] ?? '', cat), id: MANUAL_PREFIX + idBase + '_' + i }
        actions.push({ kind: 'booking', tx: t, summary: `Booking: ${name} ${Text.euro(amount)} on ${dmy(date)}` + (acc === CASH ? ' (cash)' : '') })
      }
    } catch (e) {
      errors.push(`Link ${i + 1}: ${(e as Error).message}`)
    }
  })
  return { actions, errors, warnings }
}
