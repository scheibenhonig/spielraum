import { unzipSync } from 'fflate'
import { type D, daysBetween } from './dates'
import { type Account, ImportError, type ImportResult, type Tx, account, tx } from './model'
import { Text } from './text'

const squashId = Text.squash

/** Stable transaction ids: the same booking gets the same id in overlapping exports. */
export class Ids {
  private seen = new Map<string, number>()
  next(acc: string, date: D, amount: number, ...parts: string[]): string {
    const base = `${acc}|${date}|${amount}|` + parts.map((p) => squashId(p)).join('|')
    const n = this.seen.get(base) ?? 0
    this.seen.set(base, n + 1)
    return Text.sha1(`${base}|${n}`)
  }
}

export function newerAccount(a: Account, b: Account): Account {
  const da = a.balanceDate, db = b.balanceDate
  const bWins = a.balance === null || (b.balance !== null && db !== null && (da === null || db >= da))
  return bWins
    ? { ...a, balance: b.balance, balanceDate: b.balanceDate, manualBalance: b.manualBalance, name: a.name.trim() ? a.name : b.name, iban: a.iban.trim() ? a.iban : b.iban, bank: a.bank.trim() ? a.bank : b.bank }
    : { ...a, bank: a.bank.trim() ? a.bank : b.bank }
}

export function mergeImports(parts: ImportResult[]): ImportResult {
  const accounts = new Map<string, Account>()
  for (const a of parts.flatMap((p) => p.accounts)) { const old = accounts.get(a.id); accounts.set(a.id, old ? newerAccount(old, a) : a) }
  const seen = new Set<string>(); const txs: Tx[] = []
  for (const t of parts.flatMap((p) => p.txs)) if (!seen.has(t.id)) { seen.add(t.id); txs.push(t) }
  return { format: [...new Set(parts.map((p) => p.format))].join(', '), accounts: [...accounts.values()], txs, skipped: parts.reduce((s, p) => s + p.skipped, 0) }
}

/** latest balance per account from rows with a balance (by date, then sortKey) */
function balances(accounts: Map<string, Account>, txs: Tx[]): Account[] {
  return [...accounts.values()].map((a) => {
    let last: Tx | null = null
    for (const t of txs) if (t.account === a.id && t.balanceAfter !== null && (last === null || t.date > last.date || (t.date === last.date && t.sortKey >= last.sortKey))) last = t
    return last === null || a.balance !== null ? a : { ...a, balance: last.balanceAfter, balanceDate: last.date }
  })
}

/** column index by header aliases (folded, letters only); -1 if none */
function col(header: string[], ...names: string[]): number {
  const keys = header.map(Text.headerKey)
  for (const n of names) { const i = keys.indexOf(n); if (i >= 0) return i }
  return -1
}
const at = (r: string[], i: number) => (i >= 0 && i < r.length ? r[i].trim() : '')

/** sortKey for row [idx]: later bookings higher, whichever order the file uses */
function rowOrder(dates: (D | null)[]): (i: number) => number {
  const d = dates.filter((x): x is D => x !== null)
  const descending = d.length >= 2 && d[0] > d[d.length - 1]
  const n = dates.length
  return (i) => (descending ? n - i : i)
}

/** German bank CSV: header row with "Buchungstag" and "Betrag"/"Umsatz" (Volksbank, Sparkasse-like). */
function germanCsv(rows: string[][]): ImportResult | null {
  const h = rows.findIndex((r) => {
    const k = r.map(Text.headerKey)
    return (k.includes('buchungstag') || k.includes('buchungsdatum')) && k.some((x) => x === 'betrag' || x === 'umsatz' || x === 'betrageur' || x === 'umsatzineur')
  })
  if (h < 0) return null
  const head = rows[h]
  const iDate = col(head, 'buchungstag', 'buchungsdatum')
  const iName = col(head, 'namezahlungsbeteiligter', 'beguenstigterzahlungspflichtiger', 'empfaengerzahlungspflichtiger', 'zahlungsempfaengerin', 'zahlungsempfaenger', 'auftraggeberzahlungsempfaenger', 'name', 'empfaenger')
  const iIban = col(head, 'ibanzahlungsbeteiligter', 'kontonummeriban', 'iban', 'kontonummer')
  const iOwnIban = col(head, 'ibanauftragskonto', 'auftragskonto')
  const iOwnName = col(head, 'bezeichnungauftragskonto')
  const iBank = col(head, 'banknameauftragskonto', 'bankname')
  const iBooking = col(head, 'buchungstext', 'vorgang', 'umsatzart')
  const iPurpose = col(head, 'verwendungszweck', 'vorgangverwendungszweck')
  const iAmount = col(head, 'betrag', 'umsatz', 'betrageur', 'umsatzineur')
  const iCur = col(head, 'waehrung', 'whrung')
  const iBal = col(head, 'saldonachbuchung', 'saldo')
  const iCat = col(head, 'kategorie')
  const iCred = col(head, 'glaeubigerid', 'glaeubigeridentifikation', 'glaeubigeridentifikationsnummer')
  const iMandate = col(head, 'mandatsreferenz')
  const data = rows.slice(h + 1).filter((r) => Text.date(r[iDate] ?? '') !== null)
  // older format: a column after the amount with S (Soll, debit) / H (Haben, credit)
  const shCol = iAmount + 1
  const iSH = data.length > 0 && data.every((r) => ['S', 'H'].includes((r[shCol] ?? '').trim().toUpperCase())) ? shCol : -1
  // own IBAN from the rows above the header (older format)
  let preIban: string | null = null
  for (const r of rows.slice(0, h)) for (const c of r) { const i = Text.findIban(c); if (i && !preIban) preIban = i }
  const ids = new Ids()
  const order = rowOrder(data.map((r) => Text.date(r[iDate])))
  const accounts = new Map<string, Account>()
  const txs: Tx[] = []
  data.forEach((r, idx) => {
    const date = Text.date(at(r, iDate))
    if (!date) return
    let amount = Text.cents(at(r, iAmount))
    if (amount === null) return
    if (iSH >= 0 && at(r, iSH).toUpperCase() === 'S' && amount > 0) amount = -amount
    const ownIban = at(r, iOwnIban).replace(/ /g, '') || (preIban ?? '')
    const accId = ownIban ? `iban:${ownIban}` : 'csv:girokonto'
    if (!accounts.has(accId)) {
      const label = at(r, iOwnName) || 'Girokonto'
      accounts.set(accId, account({ id: accId, name: ownIban.length > 4 ? `${label} …${ownIban.slice(-4)}` : label, iban: ownIban, currency: at(r, iCur) || 'EUR', bank: at(r, iBank) }))
    }
    const name = at(r, iName), purpose = at(r, iPurpose).replace(/\s+/g, ' ')
    txs.push(tx({
      id: ids.next(accId, date, amount, name, purpose), account: accId, date, amount, currency: at(r, iCur) || 'EUR', counterparty: name,
      iban: at(r, iIban).replace(/ /g, ''), purpose, bookingText: at(r, iBooking), creditorId: at(r, iCred), mandateRef: at(r, iMandate),
      bankCategory: at(r, iCat), balanceAfter: iBal >= 0 ? Text.cents(at(r, iBal)) : null, sortKey: order(idx),
    }))
  })
  if (txs.length === 0 && data.length === 0) return { format: 'Bank CSV', accounts: [...accounts.values()], txs, skipped: 0 }
  return { format: 'Bank CSV', accounts: balances(accounts, txs), txs, skipped: 0 }
}

/** Revolut statement CSV (English or German headers). Only completed transactions are taken. */
function revolutCsv(rows: string[][]): ImportResult | null {
  if (rows.length === 0) return null
  const head = rows[0]
  const iStart = col(head, 'starteddate', 'startdatum', 'datumdesbeginns', 'beginn')
  const iDesc = col(head, 'description', 'beschreibung')
  if (iStart < 0 || iDesc < 0) return null
  const iType = col(head, 'type', 'art', 'typ')
  const iProduct = col(head, 'product', 'produkt')
  const iDone = col(head, 'completeddate', 'abschlussdatum', 'datumdesabschlusses', 'abgeschlossenam')
  const iAmount = col(head, 'amount', 'betrag')
  const iFee = col(head, 'fee', 'gebuehr', 'gebuehren')
  const iCur = col(head, 'currency', 'waehrung')
  const iState = col(head, 'state', 'status')
  const iBal = col(head, 'balance', 'saldo', 'kontostand')
  if (iAmount < 0) return null
  const ids = new Ids()
  const accounts = new Map<string, Account>()
  const txs: Tx[] = []
  let skipped = 0
  rows.slice(1).forEach((r) => {
    const state = Text.fold(at(r, iState))
    if (iState >= 0 && !['completed', 'abgeschlossen', 'ausgefuehrt', 'erledigt'].includes(state)) { skipped++; return }
    const whenStr = at(r, iDone) || at(r, iStart)
    const date = Text.date(whenStr)
    if (!date) { skipped++; return }
    const am = Text.cents(at(r, iAmount))
    if (am === null) { skipped++; return }
    const amount = am - (Text.cents(at(r, iFee)) ?? 0)
    const cur = at(r, iCur) || 'EUR'
    const product = at(r, iProduct) || 'Current'
    const accId = `revolut:${Text.squash(product)}:${cur}`
    if (!accounts.has(accId)) accounts.set(accId, account({ id: accId, name: `Revolut ${product} (${cur})`, currency: cur, include: cur === 'EUR', bank: 'Revolut' }))
    const desc = at(r, iDesc)
    txs.push(tx({
      id: ids.next(accId, date, amount, at(r, iStart), desc), account: accId, date, amount, currency: cur, counterparty: desc,
      bookingText: at(r, iType), balanceAfter: iBal >= 0 ? Text.cents(at(r, iBal)) : null, sortKey: daysBetween('1970-01-01', date) * 100000 + Text.seconds(whenStr),
    }))
  })
  return { format: 'Revolut CSV', accounts: balances(accounts, txs), txs, skipped }
}

/** Trade Republic transaction export (app: profile → Kontoauszüge → Transaktionsexport). Only EUR cash flows are taken. */
export const TR_PREFIX = 'traderepublic:'
function tradeRepublicCsv(rows: string[][]): ImportResult | null {
  if (rows.length === 0) return null
  const head = rows[0]
  const iTxId = col(head, 'transactionid'), iAccType = col(head, 'accounttype'), iAsset = col(head, 'assetclass')
  const iDate = col(head, 'date'), iAmount = col(head, 'amount')
  if (iTxId < 0 || iAccType < 0 || iAsset < 0 || iDate < 0 || iAmount < 0) return null
  const iTime = col(head, 'datetime')
  const iType = col(head, 'type'), iName = col(head, 'name'), iFee = col(head, 'fee'), iTax = col(head, 'tax')
  const iCur = col(head, 'currency'), iDesc = col(head, 'description'), iCp = col(head, 'counterpartyname')
  const iIban = col(head, 'counterpartyiban'), iRef = col(head, 'paymentreference')
  // plain decimal point numbers ("-122.55", "-6.400000"), no thousands separators
  const num = (s: string): number | null => { if (s === '') return null; const v = Number(s); return Number.isFinite(v) ? Math.round(v * 100) : null }
  const accId = `${TR_PREFIX}EUR`
  const accounts = new Map<string, Account>()
  const ids = new Ids()
  const txs: Tx[] = []
  let skipped = 0
  rows.slice(1).forEach((r) => {
    const cur = at(r, iCur) || 'EUR'
    const date = Text.date(at(r, iDate))
    const am = num(at(r, iAmount)), fee = num(at(r, iFee)), tax = num(at(r, iTax))
    // other currencies, unreadable rows and rows without money (splits, deliveries) are left out
    if (cur !== 'EUR' || !date || (am === null && fee === null && tax === null)) { skipped++; return }
    const amount = (am ?? 0) + (fee ?? 0) + (tax ?? 0)
    if (amount === 0) { skipped++; return }
    if (!accounts.has(accId)) accounts.set(accId, account({ id: accId, name: 'Trade Republic (EUR)', currency: 'EUR', bank: 'Trade Republic' }))
    const desc = at(r, iDesc).replace(/\s+/g, ' ')
    const cp = at(r, iCp) || at(r, iName) || desc
    const t = /T(\d{2}):(\d{2}):(\d{2})/.exec(at(r, iTime))
    txs.push(tx({
      id: ids.next(accId, date, amount, at(r, iTxId) || desc), account: accId, date, amount, currency: 'EUR', counterparty: cp,
      iban: at(r, iIban).replace(/ /g, '').toUpperCase(), purpose: at(r, iRef).replace(/\s+/g, ' ') || desc, bookingText: at(r, iType),
      sortKey: daysBetween('1970-01-01', date) * 100000 + (t ? +t[1] * 3600 + +t[2] * 60 + +t[3] : 0),
    }))
  })
  return { format: 'Trade Republic CSV', accounts: [...accounts.values()], txs, skipped }
}

// ---- CAMT (ISO 20022)
const els = (n: Element): Element[] => Array.from(n.children)
const ln = (e: Element) => e.localName || e.nodeName.split(':').pop()!
const child = (e: Element, name: string) => els(e).find((c) => ln(c) === name) ?? null
const children = (e: Element, name: string) => els(e).filter((c) => ln(c) === name)
const ctext = (e: Element | null, ...path: string[]): string => {
  let cur: Element | null = e
  for (const p of path) { if (!cur) return ''; cur = child(cur, p) }
  return cur ? (cur.textContent ?? '').trim() : ''
}
const first = (e: Element, name: string): Element | null => { for (const c of els(e)) { if (ln(c) === name) return c; const f = first(c, name); if (f) return f } return null }
const leaf = (e: Element): string => { let c = e; for (;;) { const n = els(c)[0]; if (!n) return (c.textContent ?? '').trim(); c = n } }
const all = (e: Element, name: string): Element[] => { const out: Element[] = []; const walk = (x: Element) => { for (const c of els(x)) { if (ln(c) === name) out.push(c); else walk(c) } }; walk(e); return out }

function camt(xml: string): ImportResult {
  const doc = new DOMParser().parseFromString(xml, 'application/xml')
  if (doc.getElementsByTagName('parsererror').length > 0) throw new ImportError('XML file could not be read: ' + (doc.getElementsByTagName('parsererror')[0].textContent ?? '').split('\n')[0])
  const root = doc.documentElement
  const stmts = [...all(root, 'Stmt'), ...all(root, 'Rpt'), ...all(root, 'Ntfctn')]
  if (stmts.length === 0) throw new ImportError('XML file is not a CAMT bank statement.')
  const ids = new Ids()
  const accounts = new Map<string, Account>()
  const txs: Tx[] = []
  let skipped = 0, seq = 0
  for (const st of stmts) {
    const acct = child(st, 'Acct')
    const iban = ctext(acct, 'Id', 'IBAN')
    const cur = ctext(acct, 'Ccy') || 'EUR'
    const accId = iban ? `iban:${iban}` : 'camt:' + (ctext(acct, 'Id', 'Othr', 'Id') || 'konto')
    const name = ctext(acct, 'Nm') || 'Girokonto'
    let acc = accounts.get(accId) ?? account({ id: accId, name: iban.length > 4 ? `${name} …${iban.slice(-4)}` : name, iban, currency: cur, bank: ctext(acct, 'Svcr', 'FinInstnId', 'Nm') })
    // balance: closing booked (CLBD), else interim booked (ITBD), else any; the latest date wins
    const bals: [string, D, number][] = []
    for (const b of children(st, 'Bal')) {
      const code = ctext(b, 'Tp', 'CdOrPrtry', 'Cd')
      const am = ctext(child(b, 'Amt')) ? Text.cents(ctext(child(b, 'Amt'))) : null
      if (am === null) continue
      const signed = ctext(b, 'CdtDbtInd') === 'DBIT' ? -am : am
      const d = Text.date(ctext(b, 'Dt', 'Dt') || ctext(b, 'Dt', 'DtTm'))
      if (!d) continue
      bals.push([code, d, signed])
    }
    const pick = (f: (b: [string, D, number]) => boolean) => bals.filter(f).reduce<[string, D, number] | null>((a, b) => (a === null || b[1] > a[1] ? b : a), null)
    const bal = pick((b) => b[0] === 'CLBD') ?? pick((b) => b[0] === 'ITBD' || b[0] === 'CLAV')
    if (bal) acc = newerAccount(acc, { ...acc, balance: bal[2], balanceDate: bal[1] })
    accounts.set(accId, acc)
    for (const e of children(st, 'Ntry')) {
      const sts = ctext(e, 'Sts') || ctext(e, 'Sts', 'Cd')
      if (sts !== '' && sts !== 'BOOK') { skipped++; continue }
      const date = Text.date(ctext(e, 'BookgDt', 'Dt') || ctext(e, 'BookgDt', 'DtTm') || ctext(e, 'ValDt', 'Dt'))
      if (!date) { skipped++; continue }
      const amtEl = child(e, 'Amt')
      const amt = amtEl ? Text.cents(amtEl.textContent ?? '') : null
      if (amt === null) { skipped++; continue }
      const debit = ctext(e, 'CdtDbtInd') === 'DBIT'
      const amount = debit ? -amt : amt
      const txd = first(e, 'TxDtls')
      const party = debit ? 'Cdtr' : 'Dbtr'
      const parties = txd ? first(txd, 'RltdPties') : null
      const pe = parties ? child(parties, party) : null
      const cp = pe ? ctext(pe, 'Nm') || ctext(pe, 'Pty', 'Nm') : ''
      const cpIban = parties ? ctext(parties, party + 'Acct', 'Id', 'IBAN') : ''
      const rmt = txd ? first(txd, 'RmtInf') : null
      const purpose = (rmt ? children(rmt, 'Ustrd').map((u) => (u.textContent ?? '').trim()).join(' ') : '').replace(/\s+/g, ' ').trim()
      const mandate = txd ? (first(txd, 'MndtId')?.textContent ?? '').trim() : ''
      const sch = txd ? first(txd, 'CdtrSchmeId') : null
      const sid = sch ? first(sch, 'Id') : null
      const creditor = sid ? leaf(sid) : ''
      const booking = ctext(e, 'AddtlNtryInf') || (txd ? ctext(txd, 'AddtlTxInf') : '')
      txs.push(tx({
        id: ids.next(accId, date, amount, cp, purpose), account: accId, date, amount, currency: amtEl?.getAttribute('Ccy') || cur,
        counterparty: cp, iban: cpIban, purpose, bookingText: booking, creditorId: creditor, mandateRef: mandate, sortKey: seq++,
      }))
    }
  }
  return { format: 'CAMT XML', accounts: [...accounts.values()], txs, skipped }
}

/** Reads bank exports: Volksbank CSV, Revolut CSV, Trade Republic CSV, CAMT XML, also inside a ZIP. */
export function readImport(bytes: Uint8Array, name: string): ImportResult {
  if (bytes.length >= 4 && bytes[0] === 0x50 && bytes[1] === 0x4b) return readZip(bytes)
  if (bytes.length >= 4 && new TextDecoder('latin1').decode(bytes.subarray(0, 4)) === '%PDF')
    throw new ImportError(`${name} is a PDF. PDF statements cannot be read; please export CSV (or CAMT) instead.`)
  const text = Text.decode(bytes)
  const head = text.trimStart().slice(0, 2000)
  if (head.startsWith('<')) return camt(text)
  if (head.startsWith(':20:') || head.includes('\n:60F:')) throw new ImportError(`${name} looks like MT940. Please export CSV or CAMT instead.`)
  for (const d of [';', ',', '\t']) {
    const rows = Text.parseCsv(text, d)
    const r = tradeRepublicCsv(rows) ?? revolutCsv(rows) ?? germanCsv(rows)
    if (r) return r
  }
  throw new ImportError(`${name}: unknown format. Supported: Volksbank CSV, Revolut CSV, Trade Republic CSV, CAMT XML.`)
}

function readZip(bytes: Uint8Array): ImportResult {
  const parts: ImportResult[] = []
  const errors: string[] = []
  let files: Record<string, Uint8Array>
  try { files = unzipSync(bytes) } catch (e) { throw new ImportError('The ZIP file could not be read: ' + (e as Error).message) }
  for (const [n, data] of Object.entries(files)) {
    if (n.startsWith('xl/')) throw new ImportError('This is an Excel .xlsx file. Please export CSV instead.')
    const base = n.split('/').pop()!
    if (n.endsWith('/') || n.startsWith('__MACOSX') || base.startsWith('.')) continue
    try { parts.push(readImport(data, n)) } catch (x) { if (x instanceof ImportError) errors.push(x.message); else throw x }
  }
  if (parts.length === 0) throw new ImportError(errors[0] ?? 'The ZIP file contains no bank export.')
  return mergeImports(parts)
}
