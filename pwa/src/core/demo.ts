import { type D, dayOfMonth, lengthOfMonth, make, minusDays, minusMonths, month, plusDays, plusMonths, withDayOfMonth, year, daysBetween, pad } from './dates'
import { CASH, MANUAL_PREFIX, manualBooking } from './manual'
import type { Tx } from './model'
import { type Planned, planned } from './planned'

export const DEMO_VERSION = 1
/** names of the recurring payments the demo confirms */
export const DEMO_CONFIRM = ['Hausverwaltung', 'ACME', 'Disney', 'Telekom', 'Spotify']

const day = (m: D, d: number): D => withDayOfMonth(m, Math.min(d, lengthOfMonth(m)))
const money = (c: number) => (c / 100).toFixed(2).replace('.', ',')

interface R { d: D; name: string; iban: string; text: string; purpose: string; amount: number; cat: string; cred: string; mandate: string }
const r = (d: D, name: string, iban: string, text: string, purpose: string, amount: number, cat = '', cred = '', mandate = ''): R => ({ d, name, iban, text, purpose, amount, cat, cred, mandate })
const dmy = (d: D) => `${pad(dayOfMonth(d))}.${pad(month(d))}.${pad(year(d), 4)}`

/** Volksbank (Atruvia) CSV, newest first: six months before [today] up to [today]. */
export function volksbankCsv(today: D, extras = false): Uint8Array {
  const rows: R[] = []
  const from = withDayOfMonth(minusMonths(today, 6), 1)
  let m = from
  while (m <= today) {
    rows.push(r(withDayOfMonth(m, 1), 'Hausverwaltung Berger GmbH', 'DE00123456789012345678', 'Dauerauftrag', 'Miete Wohnung 2 OG', -78000))
    if (withDayOfMonth(m, 28) <= today) rows.push(r(withDayOfMonth(m, 28), 'ACME Software GmbH', 'DE00234567890123456789', 'Lohn/Gehalt', `GEHALT ${month(m)}/${year(m)}`, 285000))
    rows.push(r(day(m, 12), 'PayPal Europe S.a.r.l. et Cie S.C.A', 'LU89751000135104200E', 'Basislastschrift',
      'PP.4711.PP . Disney Plus, Ihr Einkauf bei Disney Plus', -899, '', 'LU96ZZZ0000000000000000058', 'DEMO-MANDATE-001'))
    rows.push(r(withDayOfMonth(m, 3), 'Telekom Deutschland GmbH', 'DE00345678901234567890', 'Basislastschrift', 'Kd-Nr 5678 Rechnung', month(m) === month(plusMonths(from, 4)) ? -4795 : -4495, '', 'DE00ZZZ00000012345', 'TK-1'))
    for (const w of [2, 9, 16, 23]) {
      const d = withDayOfMonth(m, w)
      if (d <= today) rows.push(r(d, 'REWE Markt GmbH-Zw', '', 'Kartenzahlung', 'REWE SAGT DANKE 1234', -(2400 + ((w * 617 + month(m) * 811) % 5200)), 'Lebensmittel / Getränke'))
    }
    rows.push(r(withDayOfMonth(m, 3), 'Revolut Bank UAB', 'LT123250000000000000', 'Überweisung', 'Top-up Revolut', -15000))
    m = plusMonths(m, 1)
  }
  rows.push(r(withDayOfMonth(plusMonths(from, 1), 20), 'Allianz Versicherungs-AG', 'DE00456789012345678901', 'Basislastschrift', `Kfz-Versicherung ${year(from)}`, -41230))
  rows.push(r(withDayOfMonth(plusMonths(from, 3), 9), 'Saturn', '', 'Kartenzahlung', 'Saturn Fil 21', -11499))
  rows.push(r(withDayOfMonth(plusMonths(from, 5), 9), 'Saturn', '', 'Kartenzahlung', 'Saturn Fil 21', -11499)) // twice, two months apart: no suggestion
  if (extras) {
    rows.push(r(minusDays(today, 12), 'Zalando Payments GmbH', 'DE00567890123456789012', 'Lastschrift', 'Bestellung 4711 Retoure', -8990))
    rows.push(r(minusDays(today, 9), 'Gasthaus Zur Linde', '', 'Kartenzahlung', 'Geburtstagsessen', -9600))
    rows.push(r(minusDays(today, 7), 'Anna Beispiel', 'DE00678901234567890123', 'Gutschrift', 'Wero Geburtstagsessen', 3200))
  }
  const sorted = rows.filter((x) => x.d <= today).map((x, i) => [x, i] as const).sort((a, b) => (a[0].d > b[0].d ? -1 : a[0].d < b[0].d ? 1 : a[1] - b[1])).map((x) => x[0])
  let bal = 412055
  const balances = new Map<R, number>()
  for (const x of sorted) { balances.set(x, bal); bal -= x.amount }
  let sb = 'Bezeichnung Auftragskonto;IBAN Auftragskonto;BIC Auftragskonto;Bankname Auftragskonto;Buchungstag;Valutadatum;Name Zahlungsbeteiligter;IBAN Zahlungsbeteiligter;BIC (SWIFT-Code) Zahlungsbeteiligter;Buchungstext;Verwendungszweck;Betrag;Waehrung;Saldo nach Buchung;Bemerkung;Kategorie;Steuerrelevant;Glaeubiger ID;Mandatsreferenz\r\n'
  for (const x of sorted) {
    const d = dmy(x.d)
    sb += `Girokonto;DE44500105175407324931;GENODEF1XXX;Volksbank Testtal eG;${d};${d};${x.name};${x.iban};;${x.text};"${x.purpose}";${money(x.amount)};EUR;${money(balances.get(x)!)};;${x.cat};;${x.cred};${x.mandate}\r\n`
  }
  return new TextEncoder().encode(sb) // UTF-8 (the importer also reads Windows-1252)
}

/** Revolut statement CSV: six months before [today] up to [today], with a pending payment and an ATM fee */
export function revolutCsv(today: D): Uint8Array {
  let sb = 'Type,Product,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance\n'
  let bal = 0
  const row = (type: string, d: D, desc: string, amount: number, fee = 0, state = 'COMPLETED', cur = 'EUR') => {
    if (d > today) return
    if (state === 'COMPLETED') bal += amount - fee
    sb += `${type},Current,${d} 10:00:00,${state === 'COMPLETED' ? `${d} 10:00:05` : ''},${desc},${amount / 100},${fee / 100},${cur},${state},${state === 'COMPLETED' ? bal / 100 : ''}\n`
  }
  let m = withDayOfMonth(minusMonths(today, 6), 1)
  while (m <= today) {
    row('TOPUP', withDayOfMonth(m, 3), 'Top-Up by *7712', 15000)
    row('CARD_PAYMENT', withDayOfMonth(m, 7), 'Spotify', -1199)
    if (month(m) % 2 === 0) row('CARD_PAYMENT', withDayOfMonth(m, 12), 'Lidl', -2680)
    row('CARD_PAYMENT', withDayOfMonth(m, 13), 'Café Glück', -520)
    m = plusMonths(m, 1)
  }
  const now = withDayOfMonth(today, 1)
  row('CARD_PAYMENT', withDayOfMonth(now, 14), 'Amazon', -4200, 0, 'PENDING')
  row('ATM', withDayOfMonth(now, 16), 'Cash at Sparkasse', -4000, 200)
  return new TextEncoder().encode(sb)
}

export const demoFiles = (today: D): [string, Uint8Array][] => [['demo-volksbank.csv', volksbankCsv(today, true)], ['demo-revolut.csv', revolutCsv(today)]]

export interface DemoSetup { budgets: Record<string, number>; plans: Planned[]; manual: Tx[] }

/** names of the demo's plans and cash booking (English); [tr] gives them in the user's language */
export const DEMO_NAMES = ['Bike', 'Sofa', 'Return: Zalando', 'Birthday dinner: friends pay back', 'Flea market'] as const

/** budgets, plans and money expected back, for the imported demo bookings [txs]; names through [tr] (ids and amounts stay the same) */
export function demoSetup(today: D, txs: Tx[], tr: (s: string) => string = (s) => s): DemoSetup {
  const plans: Planned[] = []
  plans.push(planned({ id: 'demo-bike', name: tr('Bike'), amount: -85000, date: plusMonths(today, 6), start: minusDays(today, 20), saveUp: true, category: 'leisure' }))
  plans.push(planned({ id: 'demo-sofa', name: tr('Sofa'), amount: -39000, date: plusDays(today, 9), start: minusDays(today, 3), hint: 'ikea', category: 'shopping' }))
  const sixt = txs.find((t) => t.counterparty.startsWith('Zalando'))
  if (sixt) plans.push(planned({ id: 'demo-return', name: tr('Return: Zalando'), amount: 8990, date: plusDays(today, 10), start: sixt.date, origin: sixt.id, hint: 'zalando', category: 'shopping' }))
  const dinner = txs.find((t) => t.counterparty.startsWith('Gasthaus'))
  const anna = txs.find((t) => t.counterparty === 'Anna Beispiel')
  if (dinner) plans.push(planned({ id: 'demo-dinner', name: tr('Birthday dinner: friends pay back'), amount: 6400, date: plusDays(dinner.date, 14), start: dinner.date, origin: dinner.id, category: 'dining', matched: anna ? [anna.id] : [] }))
  const cash = { ...manualBooking(CASH, minusDays(today, 2), -850, tr('Flea market'), '', 'shopping'), id: MANUAL_PREFIX + 'demo-cash' }
  return { budgets: { groceries: 38000, dining: 7000, shopping: 9000 }, plans, manual: [cash] }
}
export { make, daysBetween }
