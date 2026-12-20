import { describe, expect, it } from 'vitest'
import { zipSync, strToU8 } from 'fflate'
import { make as ld, plusDays, minusDays, daysBetween, plusMonths } from '../src/core/dates'
import { Text } from '../src/core/text'
import { readImport } from '../src/core/importers'
import { Categories, Categorizer, Keys, Patterns, Treatment, TRANSFER } from '../src/core/categories'
import * as Rec from '../src/core/recurring'
import { RecState } from '../src/core/recurring'
import { account, rec, tx, type RecItem, type Tx, type Treat, recGroup, period as per } from '../src/core/model'
import { Cycles, Sources, History } from '../src/core/cycle'
import { computeForecast } from '../src/core/forecast'
import { Carry } from '../src/core/carry'
import { averageSpending, suggestBudgets, computeProjection, cycleLiquiditySeries, recurringMonthly } from '../src/core/projection'
import { planned, matchPlans, candidates, fromReimbursable, fits, savingIn, savedBy, psStatus, psTx } from '../src/core/planned'
import { CASH, effectiveAccounts, duplicates, manualBooking, isManual, toPlan, cashAccount } from '../src/core/manual'
import { searchMatches, amountMatches } from '../src/core/search'
import { parseLinks, hasLinks, LINK_FORMAT } from '../src/core/links'
import { reviewItems, exportReview, parseReview } from '../src/core/review'
import { volksbankCsv, revolutCsv, demoFiles, demoSetup, DEMO_CONFIRM } from '../src/core/demo'
import { wealthSummary, wealthHistory } from '../src/core/wealth'
import type { Planned } from '../src/core/planned'

const D = ld
const sorted = (a: number[]) => a.slice().sort((x, y) => x - y)
const camt = `<?xml version="1.0" encoding="UTF-8"?>
<Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.02"><BkToCstmrStmt><GrpHdr><MsgId>1</MsgId></GrpHdr>
<Stmt><Id>1</Id><Acct><Id><IBAN>DE44500105175407324931</IBAN></Id><Ccy>EUR</Ccy></Acct>
<Bal><Tp><CdOrPrtry><Cd>OPBD</Cd></CdOrPrtry></Tp><Amt Ccy="EUR">100.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>2026-10-01</Dt></Dt></Bal>
<Bal><Tp><CdOrPrtry><Cd>CLBD</Cd></CdOrPrtry></Tp><Amt Ccy="EUR">50.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Dt><Dt>2026-10-02</Dt></Dt></Bal>
<Ntry><Amt Ccy="EUR">150.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Sts>BOOK</Sts><BookgDt><Dt>2026-10-02</Dt></BookgDt><ValDt><Dt>2026-10-02</Dt></ValDt>
<AddtlNtryInf>Basislastschrift</AddtlNtryInf><NtryDtls><TxDtls><Refs><MndtId>M-77</MndtId></Refs>
<RltdPties><Cdtr><Nm>Stadtwerke Testtal</Nm></Cdtr><CdtrAcct><Id><IBAN>DE11111111111111111111</IBAN></Id></CdtrAcct></RltdPties>
<RmtInf><Ustrd>Abschlag Strom</Ustrd><Ustrd>Oktober</Ustrd></RmtInf></TxDtls></NtryDtls></Ntry>
<Ntry><Amt Ccy="EUR">5.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Sts>PDNG</Sts><BookgDt><Dt>2026-10-02</Dt></BookgDt></Ntry>
</Stmt></BkToCstmrStmt></Document>`

const enc = (s: string) => new TextEncoder().encode(s)

describe('core port of CoreTest.kt', () => {
  it('text helpers', () => {
    expect(Text.cents('-1.234,56')).toBe(-123456)
    expect(Text.cents('1,234.56')).toBe(123456)
    expect(Text.cents('-12.5')).toBe(-1250)
    expect(Text.cents('12,34-')).toBe(-1234)
    expect(Text.cents('1.000')).toBe(100000)
    expect(Text.cents('0.0')).toBe(0)
    expect(Text.date('31.01.24')).toBe(D(2024, 1, 31))
    expect(Text.date('2024-01-31 14:03:22')).toBe(D(2024, 1, 31))
    expect(Text.parseCsv('a;"b;""c""\nd";e\r\nx;y\n', ';')).toEqual([['a', 'b;"c"\nd', 'e'], ['x', 'y']])
    expect(Text.sha1('abc')).toBe('a9993e364706816aba3e25717850c26c9cd0d89d'.slice(0, 24))
  })

  const today = D(2026, 10, 18)
  const vb = readImport(volksbankCsv(D(2026, 10, 15)), 'Umsaetze.csv')
  const rv = readImport(revolutCsv(D(2026, 10, 18)), 'account-statement.csv')
  const all: Tx[] = [...vb.txs, ...rv.txs]
  const accounts = [...vb.accounts, ...rv.accounts]
  const ownIbans = new Set(['DE44500105175407324931'])
  const cat = new Categorizer({}, ownIbans)
  const accId = vb.accounts[0].id
  const end: Record<string, string> = {}
  for (const t of all) if (!end[t.account] || t.date > end[t.account]) end[t.account] = t.date
  const found = Rec.detect(all, cat.of, (a) => end[a] ?? today)
  const names = new Map(found.map((r) => [r.name, r]))
  const confirmed = found.map((r) => (r.name === 'Café Glück' ? { ...r, status: 'REJECTED' as const } : { ...r, status: 'CONFIRMED' as const }))
  const merged = Rec.merge(confirmed, found, all)
  const cal = Cycles.calendar(today)
  const fcOf = (o: Partial<Parameters<typeof computeForecast>[0]> = {}) => computeForecast({ today, cycle: cal, accounts, txs: all, recs: merged, budgets: {}, category: cat.of, ...o })

  it('imports', () => {
    expect(vb.format).toBe('Bank CSV')
    expect(vb.accounts.length).toBe(1)
    expect(vb.accounts[0].id).toBe('iban:DE44500105175407324931')
    expect(vb.accounts[0].balance).toBe(412055)
    expect(vb.accounts[0].balanceDate).toBe(D(2026, 10, 12))
    expect(vb.txs.some((t) => t.counterparty === 'Hausverwaltung Berger GmbH')).toBe(true)
    expect(new Set(vb.txs.map((t) => t.id)).size).toBe(vb.txs.length)
    const vb2 = readImport(volksbankCsv(D(2026, 10, 15)), 'again.csv')
    expect(new Set(vb2.txs.map((t) => t.id))).toEqual(new Set(vb.txs.map((t) => t.id)))
    expect(rv.format).toBe('Revolut CSV')
    expect(rv.skipped).toBe(1)
    expect(rv.accounts[0].id).toBe('revolut:current:EUR')
    expect(rv.txs.find((t) => t.bookingText === 'ATM')!.amount).toBe(-4200)
    expect(rv.accounts[0].balance).toBe(rv.txs.reduce((s, t) => s + t.amount, 0))
    // windows-1252 file (older exports)
    const latin = new Uint8Array([...'Buchungstag;Betrag;Name Zahlungsbeteiligter\n'].map((c) => c.charCodeAt(0)).concat(...[...'01.10.2026;-5,00;M'].map((c) => [c.charCodeAt(0)]), [0xfc], ...[...'ller\n'].map((c) => [c.charCodeAt(0)])))
    expect(readImport(latin, 'x.csv').txs[0].counterparty).toBe('Müller')
  })

  it('camt (also zipped)', () => {
    const z = zipSync({ 'camt/2026-10-02.xml': strToU8(camt) })
    const cm = readImport(z, 'camt.zip')
    expect(cm.format).toBe('CAMT XML')
    expect(cm.skipped).toBe(1)
    const ct = cm.txs[0]
    expect(cm.txs.length).toBe(1)
    expect(ct.amount).toBe(-15000)
    expect(ct.counterparty).toBe('Stadtwerke Testtal')
    expect(ct.purpose).toBe('Abschlag Strom Oktober')
    expect(ct.mandateRef).toBe('M-77')
    expect(cm.accounts[0].balance).toBe(-5000)
  })

  it('categories', () => {
    const catOf = (n: string) => cat.of(all.find((t) => Keys.display(t).startsWith(n))!)
    expect(catOf('REWE')).toBe('groceries')
    expect(catOf('Hausverwaltung')).toBe('housing')
    expect(catOf('ACME')).toBe('income')
    expect(catOf('Disney')).toBe('subscriptions')
    expect(catOf('Telekom')).toBe('utilities')
    expect(catOf('Revolut Bank')).toBe('transfer')
    expect(catOf('Top-Up')).toBe('transfer')
    expect(catOf('Café')).toBe('dining')
    expect(catOf('Cash at')).toBe('cash')
    const wero = tx({ id: 'w1', account: 'iban:X', date: today, amount: 2350, counterparty: 'Max Mustermann', purpose: 'Wero Pizza Freitag', bookingText: 'Gutschrift' })
    expect(cat.of(wero)).toBe('reimbursement')
    expect(cat.of({ ...wero, id: 'w2', amount: -2350 })).toBe('dining')
    const wero2 = tx({ id: 'w4', account: 'iban:X', date: today, amount: 1500, counterparty: 'Kolle', purpose: 'Wero: Kolle EREF: 01a1393ab6c772469b7a8d1b5584604f', bookingText: 'Gutschrift' })
    expect(cat.of(wero2)).toBe('reimbursement')
    expect(cat.of({ ...wero, id: 'w3', purpose: 'Lohn Oktober', bookingText: 'Gutschrift' })).toBe('income')
    Categories.setCustom([{ id: 'c_hobby_1', name: 'Hobby', icon: '🎨', keywords: [] }])
    expect(Categories.all[Categories.all.length - 1].id).toBe('other')
    expect(Categories.byId.has('c_hobby_1')).toBe(true)
    Categories.setCustom([])
    expect(Keys.group(all.find((t) => Keys.display(t).startsWith('REWE'))!)).toBe('rewe markt')
    expect(Keys.display(all.find((t) => t.purpose.includes('Disney'))!)).toBe('Disney Plus')
    const rules = new Categorizer({ 'rewe markt': 'dining' }, ownIbans)
    expect(rules.of(all.find((t) => Keys.display(t).startsWith('REWE'))!)).toBe('dining')
  })

  it('recurring detection', () => {
    const get = (n: string) => names.get(n)
    expect(get('Hausverwaltung Berger GmbH')?.period).toBe('MONTHLY')
    expect(get('ACME Software GmbH')?.period).toBe('MONTHLY')
    expect(get('Disney Plus')?.period).toBe('MONTHLY')
    expect(get('Telekom Deutschland GmbH')?.amount).toBe(-4495)
    expect(get('Spotify')?.period).toBe('MONTHLY')
    expect(found.some((r) => r.name.startsWith('REWE'))).toBe(false)
    expect(found.some((r) => r.name.startsWith('Saturn'))).toBe(false)
    expect(found.some((r) => r.name.startsWith('Revolut') || r.name.startsWith('Top-Up'))).toBe(false)
    expect(found.some((r) => r.name.startsWith('Café') && r.period !== 'MONTHLY')).toBe(false)
    expect(merged.filter((r) => r.status === 'CONFIRMED').length).toBe(found.length - (names.has('Café Glück') ? 1 : 0))
  })

  const fc = fcOf({ budgets: { groceries: 40000, dining: 2000 } })
  it('forecast', () => {
    expect(fc.balance).toBe(412055 + rv.accounts[0].balance!)
    expect(fc.openIn).toBe(285000)
    expect(fc.openOut).toBe(0)
    expect(fc.dues.some((d) => d.item.name === 'Hausverwaltung Berger GmbH' && d.state === 'PAID')).toBe(true)
    const g = fc.budgets.find((b) => b.category === 'groceries')!
    expect(g.spent > 0 && g.reserve === 40000 - g.spent).toBe(true)
    expect(fc.endBalance).toBe(fc.balance + 285000 - fc.budgetReserve)
    expect(fc.free).toBe(fc.endBalance - fc.startBalance)
    expect(fc.free).toBe(fc.moneyIn + fc.openIn + fc.fixedPaid + fc.openOut + fc.variableSpent + fc.transfers - fc.budgetReserve)
    expect(fc.daysLeft).toBe(14)
    const nov = D(2026, 11, 2)
    const fc2 = computeForecast({ today: nov, cycle: Cycles.calendar(nov), accounts, txs: all, recs: merged, budgets: {}, category: cat.of })
    expect(fc2.dues.some((d) => d.item.name === 'Hausverwaltung Berger GmbH' && d.state === 'OPEN' && d.date === D(2026, 11, 1))).toBe(true)
    expect(fc2.openIn).toBe(285000)
    expect(fc.startBalance + fc.moneyIn + fc.fixedPaid + fc.variableSpent + fc.transfers).toBe(fc.balance)
    expect(fc.fixedPaid).toBe(-(78000 + 4495 + 899 + 1199 + 2680))
    expect(fc.variableSpent < 0).toBe(true)
    expect(fc.lowBalance < fc.endBalance && fc.lowDate < D(2026, 10, 28)).toBe(true)
  })

  it('sources and cycles', () => {
    const pocket = account({ id: 'revolut:savings:EUR', name: 'Revolut Savings (EUR)', balance: 100, balanceDate: D(2026, 8, 14), bank: 'Revolut' })
    const srcs = Sources.all([...accounts, pocket], all)
    expect(srcs.length).toBe(2)
    expect(srcs.find((s) => s.id === 'revolut')!.asOf).toBe(D(2026, 10, 16))
    expect(srcs.find((s) => s.id === 'blz:50010517')!.asOf).toBe(D(2026, 10, 12))
    const salary = Cycles.mainIncome(merged, null)!
    expect(salary.name).toBe('ACME Software GmbH')
    const sc = Cycles.salary(today, salary, all)
    expect([sc.start, sc.end]).toEqual([D(2026, 9, 28), D(2026, 10, 27)])
    const sc2 = Cycles.salary(D(2026, 10, 30), salary, all)
    expect([sc2.start, sc2.end]).toEqual([D(2026, 10, 28), D(2026, 11, 27)])
    expect(computeForecast({ today: D(2026, 10, 30), cycle: sc2, accounts, txs: all, recs: merged, budgets: {}, category: cat.of }).openIn).toBe(285000)
    const fcs1 = computeForecast({ today, cycle: sc, accounts, txs: all, recs: merged, budgets: {}, category: cat.of })
    expect(fcs1.openIn).toBe(0)
    expect(fcs1.moneyIn).toBe(285000)
    const f25 = Cycles.fixedDay(D(2026, 10, 18), 25)
    expect([f25.start, f25.end]).toEqual([D(2026, 9, 25), D(2026, 10, 24)])
    const f31 = Cycles.fixedDay(D(2026, 3, 1), 31)
    expect([f31.start, f31.end]).toEqual([D(2026, 2, 28), D(2026, 3, 30)])
  })

  it('split, end date, budgets, projection', () => {
    const two: Tx[] = []
    for (let mo = 4; mo <= 10; mo++) [-999, -2999].forEach((amt, i) => two.push(tx({ id: `v${mo}${i}`, account: 'iban:X', date: D(2026, mo, 3), amount: amt + (mo === 9 && i === 1 ? -100 : 0), counterparty: 'Telekom Deutschland GmbH' })))
    expect(sorted(Rec.detect(two, () => 'utilities', () => D(2026, 10, 15)).map((r) => r.amount))).toEqual([-2999, -999])
    const alt: Tx[] = []
    for (let mo = 4; mo <= 10; mo++) alt.push(tx({ id: `a${mo}`, account: 'iban:X', date: D(2026, mo, 1), amount: -4000, counterparty: 'Stadtwerke' }), tx({ id: `b${mo}`, account: 'iban:X', date: D(2026, mo, 20), amount: -1500, counterparty: 'Stadtwerke' }))
    expect(Rec.detect(alt, () => 'utilities', () => D(2026, 10, 25)).every((r) => r.cluster !== null)).toBe(true)
    const group = Keys.group(alt[0])
    const parent = rec({ id: `r:${group}:out`, key: group, sign: -1, cluster: null, name: 'Stadtwerke', period: 'MONTHLY', amount: -1500, lastDate: D(2026, 10, 20), category: 'utilities', account: 'iban:X', count: 14, status: 'CONFIRMED' })
    expect(Rec.canSplit(parent, alt)).toBe(true)
    const parts = Rec.detect(alt, () => 'utilities', () => D(2026, 10, 25), new Set([recGroup(parent)]))
    expect(sorted(parts.map((r) => r.amount))).toEqual([-4000, -1500])
    const mp = Rec.merge([parent], parts, alt)
    expect(mp.length === 2 && mp.every((r) => r.status === 'CONFIRMED')).toBe(true)

    const ended = merged.map((r) => (r.name === 'ACME Software GmbH' ? { ...r, endDate: D(2026, 10, 1) } : r))
    expect(fcOf({ recs: ended }).openIn).toBe(0)

    const counted = new Set(accounts.map((a) => a.id))
    const sugg = suggestBudgets(today, all, merged, counted, cat.of)
    expect((sugg['groceries'] ?? 0) >= 10000 && (sugg['groceries'] ?? 0) <= 40000).toBe(true)
    const avg = averageSpending(today, all, merged, counted, cat.of)
    expect(avg['groceries'] <= sugg['groceries'] && sugg['groceries'] - avg['groceries'] < 1000).toBe(true)
    expect('housing' in sugg).toBe(false)
    expect('other' in sugg).toBe(false)
    expect(avg['housing']).toBe(78000)
    const hb = fcOf({ budgets: { housing: 170000 } }).budgets[0]
    expect([hb.spent, hb.reserve]).toEqual([78000, 92000])
    const nov = D(2026, 11, 2)
    const hn = computeForecast({ today: nov, cycle: Cycles.calendar(nov), accounts, txs: all, recs: merged, budgets: { housing: 170000 }, category: cat.of }).budgets[0]
    expect([hn.spent, hn.fixedOpen, hn.reserve]).toEqual([0, 78000, 92000])
    expect(recurringMonthly('housing', merged, today)).toBe(78000)
    expect(computeProjection(fc, merged, all, { housing: 100000 }).monthlyBudgets).toBe(22000)
    const onlySuggested = merged.map((r) => (r.name.startsWith('Hausverwaltung') ? { ...r, status: 'SUGGESTED' as const } : r))
    expect('housing' in suggestBudgets(today, all, onlySuggested, counted, cat.of)).toBe(false)
    expect(fc.spendByCategory.get('housing')).toBe(78000)
    const proj = computeProjection(fc, merged, all, { groceries: 40000, dining: 2000 })
    expect(proj.points.length).toBe(183)
    const perMonth = merged.filter((r) => r.status === 'CONFIRMED').reduce((s, r) => s + Math.round((r.userAmount ?? r.amount) * 30.44 / (per(r.period).months ? per(r.period).months * 30.44 : per(r.period).days)), 0) - 42000
    const drift = proj.points[proj.points.length - 1].balance - proj.points[30].balance
    expect(Math.abs(drift - (perMonth * 152) / 30.44)).toBeLessThan(60000)
  })

  it('carry-over', () => {
    const sep = D(2026, 9, 1)
    const over = { category: 'groceries', from: sep, amount: -10000, cycles: 2 }
    expect([1, 2, 3].map((k) => Carry.share(over, k))).toEqual([-5000, -5000, 0])
    expect(Carry.share({ category: 'x', from: sep, amount: -10001, cycles: 3 }, 3)).toBe(-3335)
    const octPrev = [D(2026, 9, 1), D(2026, 8, 1)]
    expect(Carry.applied([over], octPrev)).toEqual({ groceries: -5000 })
    expect(Carry.applied([over], [D(2026, 10, 1), ...octPrev])).toEqual({ groceries: -5000 })
    expect(Carry.applied([over], [D(2026, 11, 1), D(2026, 10, 1), ...octPrev])).toEqual({})
    expect([Carry.proposal('OVERRUNS', 8000), Carry.proposal('BOTH', 8000)]).toEqual([null, 8000])
    expect(Carry.proposal('OVERRUNS', -10000)).toBe(-10000)
    const gNo = fcOf({ budgets: { groceries: 40000 } })
    const gOver = fcOf({ budgets: { groceries: 40000 }, carries: { groceries: -5000 } })
    const gLeft = fcOf({ budgets: { groceries: 40000 }, carries: { groceries: 8000 } })
    expect([gOver.budgets[0].effLimit, gOver.budgetOverruns]).toEqual([35000, -5000])
    expect(gOver.free).toBe(gNo.free)
    expect([gLeft.budgets[0].effLimit, gLeft.budgetLeftover]).toEqual([48000, 8000])
    expect(gLeft.free).toBe(gNo.free)
    expect(Carry.parse({ [Carry.key('c_x_1', sep)]: Carry.value(-10000, 2) })[0]).toEqual({ category: 'c_x_1', from: sep, amount: -10000, cycles: 2 })
  })

  it('learned profiles (Deutsche Bahn)', () => {
    const dbT: Tx[] = []
    for (let mo = 3; mo <= 10; mo++) dbT.push(tx({ id: `db${mo}`, account: accId, date: D(2026, mo, 1), amount: mo >= 8 ? -6800 : -6300, counterparty: 'DB Vertrieb GmbH', purpose: `Deutschlandticket Abo ${mo}/2026 Kd 4711` }))
    dbT.push(tx({ id: 'dbt1', account: accId, date: D(2026, 4, 2), amount: -5600, counterparty: 'DB Vertrieb GmbH', purpose: 'Fahrkarte Hamburg 0815' }))
    dbT.push(tx({ id: 'dbt2', account: accId, date: D(2026, 5, 17), amount: -6300, counterparty: 'DB Vertrieb GmbH', purpose: 'Fahrkarte Berlin 4711' }))
    dbT.push(tx({ id: 'dbt3', account: accId, date: D(2026, 6, 30), amount: -5600, counterparty: 'DB Vertrieb GmbH', purpose: 'Fahrkarte Kiel' }))
    dbT.push(tx({ id: 'dbt4', account: accId, date: D(2026, 9, 1), amount: -6300, counterparty: 'DB Vertrieb GmbH', purpose: 'Fahrkarte Bonn 77' }))
    const i6 = dbT.findIndex((t) => t.id === 'db6'); dbT.splice(i6, 1)
    dbT.push(tx({ id: 'dbt5', account: accId, date: D(2026, 6, 1), amount: -2990, counterparty: 'DB Vertrieb GmbH', purpose: 'Fahrkarte Lübeck' }))
    const dbRec = rec({ id: 'r:db', key: Keys.group(dbT[0]), sign: -1, name: 'DB Vertrieb GmbH', period: 'MONTHLY', amount: -5600, lastDate: D(2026, 9, 1), category: 'transport', account: accId, count: 12, status: 'CONFIRMED' })
    const applied = Rec.applyProfiles([dbRec], dbT)[0]
    const prof = RecState.profiles.get(dbRec.id)!
    expect([...prof.members].sort()).toEqual([3, 4, 5, 7, 8, 9, 10].map((n) => `db${n}`).sort())
    expect(prof.word).toBe('deutschlandticket')
    expect([applied.amount, applied.lastDate]).toEqual([-6800, D(2026, 10, 1)])
    expect(Rec.matches(tx({ id: 'x', account: accId, date: D(2026, 11, 1), amount: -6800, counterparty: 'DB Vertrieb GmbH', purpose: 'Fahrkarte' }), applied)).toBe(false)
    expect(Rec.matches(tx({ id: 'y', account: accId, date: D(2026, 11, 1), amount: -6800, counterparty: 'DB Vertrieb GmbH', purpose: 'Deutschlandticket Abo 11' }), applied)).toBe(true)
    RecState.links = { db5: Rec.UNLINKED }
    Rec.applyProfiles([dbRec], dbT)
    expect(!Rec.matches(dbT.find((t) => t.id === 'db5')!, dbRec) && RecState.profiles.get(dbRec.id)!.members.size === 6).toBe(true)
    RecState.links = {}; RecState.profiles = new Map()

    const vf = merged.find((r) => r.name.startsWith('Telekom'))!
    const vfTxs = all.filter((t) => Rec.matches(t, vf))
    const [ctx, crecs] = Rec.withCategories(all.map((t) => (t.id === vfTxs[0].id ? { ...t, categoryOverride: 'fees' } : t)), merged, { [vf.id]: 'subscriptions' })
    expect(crecs.find((r) => r.id === vf.id)!.category).toBe('subscriptions')
    expect(new Set(ctx.filter((t) => vfTxs.some((v) => v.id === t.id)).map((t) => t.categoryOverride))).toEqual(new Set(['fees', 'subscriptions']))
    expect(ctx.filter((t) => !vfTxs.some((v) => v.id === t.id)).every((t) => t.categoryOverride === null)).toBe(true)
  })

  const trip = tx({ id: 'bt1', account: accId, date: D(2026, 10, 6), amount: -45000, counterparty: 'Lufthansa', purpose: 'Flug Hamburg' })
  const tripBack = tx({ id: 'bt2', account: accId, date: D(2026, 10, 14), amount: 30000, counterparty: 'ACME Software GmbH', purpose: 'Reisekosten 09/2026' })
  const refund = tx({ id: 'tr1', account: accId, date: D(2026, 10, 10), amount: 84000, counterparty: 'Finanzamt Testtal', purpose: 'Erstattung ESt 2025' })

  it('treatment, refunds, partial refunds', () => {
    const withExtra = [...all, refund, trip, tripBack]
    const acc2 = accounts.map((a) => (a.id === accId ? { ...a, balance: a.balance! + 84000 - 45000 + 30000 } : a))
    const cat2 = new Categorizer({}, ownIbans)
    expect(cat2.of(refund)).toBe('taxrefund')
    const treat = new Treatment({ [Treatment.ruleKey(tripBack)]: 'REIMBURSABLE' }, {}, cat2.of)
    expect(treat.of(refund)).toBe('IGNORE')
    expect(treat.of(tripBack)).toBe('REIMBURSABLE')
    expect(treat.of(all.find((t) => t.counterparty === 'ACME Software GmbH')!)).toBe('REIMBURSABLE')
    const treat2 = new Treatment({}, {}, cat2.of)
    const base = fcOf()
    const tripPlan = planned({ id: 'rf1', name: 'Trip', amount: 45000, date: D(2026, 10, 30), start: trip.date, origin: 'bt1' })
    const fcT = (...p: Planned[]) => computeForecast({ today, cycle: cal, accounts: acc2, txs: withExtra, recs: merged, budgets: {}, category: cat2.of, treat: treat2.of, plans: p })
    const fx = fcT(tripPlan)
    expect(fx.free).toBe(base.free + 30000)
    expect(fx.excluded).toBe(84000 - 45000)
    expect(fx.refundsOpen).toBe(45000)
    expect(fx.startBalance + fx.moneyIn + fx.fixedPaid + fx.variableSpent + fx.transfers + fx.excluded).toBe(fx.balance)
    const fy = fcT({ ...tripPlan, matched: ['bt2'] })
    expect(fy.free).toBe(base.free)
    expect(fy.refundsOpen).toBe(15000)
    expect(psStatus(fy.plans[0], today)).toBe('partly received')
    expect(fy.buckets.get('bt2')).toBe('EXCLUDED')
    const fz = fcT({ ...tripPlan, amount: 30000, matched: ['bt2'] })
    expect(fz.free).toBe(base.free - 15000)
    expect(fz.refundsOpen).toBe(0)
    expect(fz.countedPart.get('bt1')).toBe(-15000)
    expect(fz.buckets.get('bt1')).toBe('VARIABLE')
    expect(fz.startBalance + fz.moneyIn + fz.fixedPaid + fz.variableSpent + fz.transfers + fz.excluded).toBe(fz.balance)
    const fc5 = fcT({ ...tripPlan, matched: ['bt2'], closed: today })
    expect(fc5.refundShortfall).toBe(-15000)
    expect(fc5.free).toBe(base.free - 15000)
    expect(fc5.refundsOpen).toBe(0)
    const fc6 = fcT({ ...tripPlan, matched: ['bt2'], closed: D(2026, 11, 3) })
    expect([fc6.free, fc6.refundShortfall]).toEqual([base.free, 0])
    const projR = computeProjection(fy, merged, withExtra, {})
    const p29 = projR.points.find((p) => p.date === D(2026, 10, 29))!.balance
    expect(projR.points.find((p) => p.date === D(2026, 10, 30))!.balance - p29).toBe(15000)

    const dinner = tx({ id: 'd1', account: accId, date: D(2026, 10, 9), amount: -12000, counterparty: 'Trattoria', purpose: 'Restaurant' })
    const f1 = tx({ id: 'd2', account: accId, date: D(2026, 10, 10), amount: 4000, counterparty: 'Anna', purpose: 'Wero Pizza' })
    const f2 = tx({ id: 'd3', account: accId, date: D(2026, 10, 12), amount: 4000, counterparty: 'Ben', purpose: 'Wero Pizza' })
    const dPlan = planned({ id: 'rf2', name: 'Dinner', amount: 8000, date: D(2026, 10, 23), start: dinner.date, origin: 'd1', matched: ['d2', 'd3'] })
    const acc4 = accounts.map((a) => (a.id === accId ? { ...a, balance: a.balance! - 4000 } : a))
    const mk = (plans: Planned[]) => computeForecast({ today, cycle: cal, accounts: acc4, txs: [...all, dinner, f1, f2], recs: merged, budgets: {}, category: cat.of, plans })
    const fd0 = mk([]), fd = mk([dPlan])
    expect(fd.free).toBe(fd0.free)
    expect(fd.spendByCategory.get('dining')).toBe((fd0.spendByCategory.get('dining') ?? 0) - 8000)
    expect(psStatus(fd.plans[0], today)).toBe('matched')
    const onlyAnna = mk([{ ...dPlan, matched: ['d2'] }])
    expect(onlyAnna.refundsOpen).toBe(4000)
    const cands = candidates(onlyAnna.plans[0], [f2, { ...f2, id: 'd4', amount: 4300 }, { ...f2, id: 'd5', amount: 4250 }], new Set())
    expect(cands.map((t) => t.id)).toEqual(['d3'])
    const mig = fromReimbursable(withExtra.map((t) => (t.id === 'bt1' || t.id === 'bt2' ? { ...t, flag: 'REIMBURSABLE' as Treat } : t)), (t) => t.flag === 'REIMBURSABLE', (t) => Keys.display(t), cat2.of)
    expect(mig.map((p) => [p.origin, p.amount, p.matched])).toEqual([['bt1', 45000, ['bt2']]])
  })

  it('planned payments', () => {
    const base = fcOf()
    const sofa = planned({ id: 'p1', name: 'Sofa', amount: -60000, date: D(2026, 10, 30), start: D(2026, 10, 1) })
    const bike = planned({ id: 'p2', name: 'Bike', amount: -100000, date: D(2027, 4, 30), start: D(2026, 10, 1), saveUp: true })
    const fp = fcOf({ plans: [sofa, bike] })
    expect(fp.plannedOpen).toBe(-60000)
    const share = savingIn(bike, cal.start, cal.end)
    expect(share).toBe(Math.trunc((100000 * 31) / 212))
    expect(fp.free).toBe(base.free - 60000 - share)
    expect(fp.endBalance).toBe(base.endBalance - 60000)
    const sofaTx = tx({ id: 's1', account: accId, date: D(2026, 10, 12), amount: -58900, counterparty: 'IKEA', purpose: 'Sofa' })
    const acc3 = accounts.map((a) => (a.id === accId ? { ...a, balance: a.balance! - 58900 } : a))
    const fp2 = computeForecast({ today, cycle: cal, accounts: acc3, txs: [...all, sofaTx], recs: merged, budgets: {}, category: cat.of, plans: [sofa, bike] })
    expect(psTx(fp2.plans.find((p) => p.plan.id === 'p1')!)?.id).toBe('s1')
    expect([fp2.plannedPaid, fp2.plannedOpen]).toEqual([-58900, 0])
    expect(fp2.free).toBe(base.free - 58900 - share)
    expect(fp2.startBalance + fp2.moneyIn + fp2.fixedPaid + fp2.variableSpent + fp2.transfers + fp2.excluded + fp2.plannedPaid).toBe(fp2.balance)
    expect(psTx(matchPlans([{ ...sofa, skip: ['s1'] }], [sofaTx])[0])).toBe(null)
    const april = D(2027, 4, 20)
    const bikeTx = tx({ id: 'b1', account: accId, date: D(2027, 4, 18), amount: -99900, counterparty: 'Radhaus', purpose: 'Fahrrad' })
    const fa = computeForecast({ today: april, cycle: Cycles.calendar(april), accounts: acc3, txs: [...all, bikeTx], recs: merged, budgets: {}, category: cat.of, plans: [bike] })
    expect(fa.excluded).toBe(-99900)
    expect(fa.savings).toBe(0)
    expect(savedBy(bike, D(2027, 4, 30))).toBe(100000)
    const projP = computeProjection(fp, merged, all, {})
    const projBase = computeProjection(base, merged, all, {})
    expect(projP.points[projP.points.length - 1].balance).toBe(projBase.points[projBase.points.length - 1].balance - 60000)
  })

  it('mandates, text rules, buckets', () => {
    const ins: Tx[] = []
    for (let mo = 4; mo <= 10; mo++) ins.push(tx({ id: `h${mo}-a`, account: 'iban:X', date: D(2026, mo, 1), amount: -3012, counterparty: 'HUK-COBURG', purpose: 'Hausrat 123', mandateRef: 'HR-1' }), tx({ id: `h${mo}-b`, account: 'iban:X', date: D(2026, mo, 1), amount: -3350, counterparty: 'HUK-COBURG', purpose: 'Haftpflicht 456', mandateRef: 'HP-2' }))
    const insFound = Rec.detect(ins, () => 'insurance', () => D(2026, 10, 15))
    expect(sorted(insFound.map((r) => r.amount))).toEqual([-3350, -3012])
    expect(insFound.every((r) => ins.filter((t) => Rec.matches(t, r)).length === 7)).toBe(true)
    const insNoM = ins.map((t) => ({ ...t, mandateRef: '' }))
    const insFound2 = Rec.detect(insNoM, () => 'insurance', () => D(2026, 10, 15))
    expect(sorted(insFound2.map((r) => r.amount))).toEqual([-3350, -3012])
    expect(insNoM.every((t) => insFound2.filter((r) => Rec.matches(t, r)).length === 1)).toBe(true)
    const three = [...insNoM, ...[4, 5, 6, 7, 8, 9, 10].map((mo) => tx({ id: `h${mo}-c`, account: 'iban:X', date: D(2026, mo, 1), amount: -9000, counterparty: 'HUK-COBURG', purpose: 'Kfz' }))]
    expect(Rec.detect(three, () => 'insurance', () => D(2026, 10, 15)).length).toBe(3)
    const whole = rec({ id: 'r:huk coburg:out', key: 'huk coburg', sign: -1, name: 'HUK-COBURG', period: 'MONTHLY', amount: -6362, lastDate: D(2026, 10, 1), category: 'insurance', account: 'iban:X', count: 7, status: 'CONFIRMED' })
    const mi = Rec.merge([whole], insFound, ins)
    expect(mi.length === 2 && mi.every((r) => r.status === 'CONFIRMED')).toBe(true)
    // text rules
    const sug = Patterns.suggest(ins[0], ins)
    expect(new RegExp(sug).test(Text.fold('HUK-COBURG Hausrat 123')) && !new RegExp(sug).test(Text.fold('HUK-COBURG Haftpflicht 456'))).toBe(true)
    const pc = new Categorizer({}, new Set(), [{ id: 'x', pattern: 'hausrat', category: 'housing', sign: -1 }])
    expect([pc.of(ins[0]), pc.of(ins[1])]).toEqual(['housing', 'insurance'])
    expect(Patterns.error('(unclosed')).not.toBe(null)
    // buckets add up
    for (const b of ['MONEY_IN', 'FIXED_PAID', 'BUDGET', 'VARIABLE', 'TRANSFER', 'PLANNED_PAID', 'EXCLUDED'] as const) {
      const s = all.filter((t) => fc.buckets.get(t.id) === b).reduce((a, t) => a + t.amount, 0)
      const line = { MONEY_IN: fc.moneyIn, FIXED_PAID: fc.fixedPaid, BUDGET: fc.budgetSpent, VARIABLE: fc.variableSpent - fc.budgetSpent, TRANSFER: fc.transfers, PLANNED_PAID: fc.plannedPaid, EXCLUDED: fc.excluded }[b]
      expect(s).toBe(line)
    }
    const cs = cycleLiquiditySeries(fc, merged, all, {})
    expect([cs[0].date, cs[cs.length - 1].date]).toEqual([fc.start, fc.end])
    const cids = new Set(fc.accounts.map((a) => a.id))
    expect(cs.find((p) => p.date === minusDays(today, 1))!.balance).toBe(fc.balance - all.filter((t) => t.date === today && cids.has(t.account)).reduce((s, t) => s + t.amount, 0))
  })

  it('AI review, links, search', () => {
    const otherTxs = [
      tx({ id: 'o1', account: 'iban:X', date: today, amount: -1999, counterparty: 'Bastelladen Meier', purpose: 'EREF+ABC123456789 Einkauf DE89370400440532013000' }),
      tx({ id: 'o2', account: 'iban:X', date: today, amount: -4500, counterparty: 'Vereinsheim', purpose: 'Mitglied 2026' }),
      tx({ id: 'o3', account: 'iban:X', date: today, amount: -500, counterparty: 'Bastelladen Meier', purpose: 'Pinsel' })]
    const ritems = reviewItems(otherTxs, () => 'other')
    expect(ritems.map((i) => i.name)).toEqual(['Vereinsheim', 'Bastelladen Meier'])
    const [rtext, rn] = exportReview(ritems, Categories.all)
    expect(rn).toBe(2)
    expect(rtext.includes('DE89370400440532013000') || rtext.includes('ABC123456789')).toBe(false)
    expect(rtext.includes(ritems[1].id)).toBe(true)
    const answer = 'Here you go:\n```json\n{"new_categories":[{"id":"crafts","name":"Crafts","icon":"✂"}],' +
      `"assignments":[{"id":"${ritems[1].id}","category":"crafts"},{"id":"${ritems[0].id}","category":"leisure"},{"id":"zzz","category":"leisure"}]}\n\`\`\``
    const parsed = parseReview(answer, new Map(ritems.map((i) => [i.id, i])), new Set(Categories.all.map((c) => c.id)))
    expect(parsed.newCategories.map((c) => c.name)).toEqual(['Crafts'])
    expect(parsed.assignments[ritems[0].key]).toBe('leisure')
    expect(parsed.assignments[ritems[1].key]).toBe(parsed.newCategories[0].id)
    expect(parsed.problems.length).toBe(1)

    const vf = merged.find((r) => r.name === 'Telekom Deutschland GmbH')!
    const odd = tx({ id: 'odd', account: accId, date: D(2026, 10, 15), amount: -4500, counterparty: 'Vodafone West', purpose: 'Nachzahlung' })
    expect(Rec.matches(odd, vf)).toBe(false)
    RecState.links = { odd: vf.id, [all.find((t) => t.counterparty === 'Telekom Deutschland GmbH')!.id]: Rec.UNLINKED }
    expect(Rec.matches(odd, vf)).toBe(true)
    expect(Rec.matches(all.find((t) => t.counterparty === 'Telekom Deutschland GmbH')!, vf)).toBe(false)
    RecState.links = {}

    const salary = Cycles.mainIncome(merged, null)!
    const sc3 = Cycles.salary(today, salary, all)
    const prev = History.cycles(sc3, all, 1, 3)
    expect(prev.map((c) => c.start)).toEqual([D(2026, 6, 28), D(2026, 7, 28), D(2026, 8, 28)])
    expect(prev[2].end).toBe(minusDays(sc3.start, 1))
    expect(History.previous(Cycles.calendar(today), all, 1).start).toBe(D(2026, 9, 1))
    const counted = new Set(accounts.map((a) => a.id))
    const sept = History.spent(Cycles.calendar(D(2026, 9, 10)), 'groceries', all, merged, counted, cat.of, () => 'COUNT')
    expect(sept).toBe(-all.filter((t) => t.date.slice(5, 7) === '09' && cat.of(t) === 'groceries').reduce((s, t) => s + t.amount, 0))
    expect(History.split(Cycles.calendar(D(2026, 9, 10)), 'housing', all, merged, counted, cat.of, () => 'COUNT')).toEqual({ fixed: 78000, variable: 0, total: 78000 })

    const rewe = all.find((t) => Keys.display(t).startsWith('REWE'))!
    expect(searchMatches(rewe, 'rewe') && searchMatches(rewe, 'Groceries', Categories.name('groceries'))).toBe(true)
    const rentTx = all.find((t) => t.counterparty.startsWith('Hausverwaltung'))!
    expect(['780', '780,00', '-780', '780.0'].every((q) => searchMatches(rentTx, q))).toBe(true)
    expect(['+780', '78', '780,5'].some((q) => searchMatches(rentTx, q))).toBe(false)
    expect(amountMatches(-4550, '45,5') && amountMatches(160000, '1.600') && amountMatches(160000, '1600')).toBe(true)

    const lr = parseLinks(`Here you go:
        spielraum://plan?name=Bike%20Rose&amount=-1000&date=2027-04-01&saveup=1&hint=rose&category=Leisure
        and spielraum://booking?date=18.10.2026&amount=-23,50&name=Bakery+Kamps&category=groceries.
        spielraum://plan?name=Deposit&amount=300&date=2026-11-02&category=Nonsense
        spielraum://plan?name=Broken&amount=abc&date=2026-11-02
        spielraum://delete?id=1`, today, accounts, 7)
    expect(lr.actions.length).toBe(3)
    const lp = (lr.actions[0] as any).plan as Planned
    expect([lp.name, lp.amount, lp.date, lp.saveUp, lp.hint, lp.category]).toEqual(['Bike Rose', -100000, D(2027, 4, 1), true, 'rose', 'leisure'])
    const lb = (lr.actions[1] as any).tx as Tx
    expect([lb.counterparty, lb.amount, lb.date, lb.account, lb.categoryOverride]).toEqual(['Bakery Kamps', -2350, D(2026, 10, 18), CASH, 'groceries'])
    expect(isManual(lb)).toBe(true)
    const l3 = (lr.actions[2] as any).plan as Planned
    expect([l3.amount, l3.category]).toEqual([30000, 'other'])
    expect(lr.warnings.length).toBe(1)
    expect(lr.errors.length).toBe(2)
    expect(lr.actions[0].summary).toBe('Plan: Bike Rose −1.000,00 € on 01.04.2027 (save up)')
    expect(lr.errors[1]).toBe('Link 5: unknown kind “delete” (plan or booking)')
    expect(parseLinks('spielraum://foo', today).errors).toEqual(['Link 1: unknown kind “foo” (plan or booking)'])
    expect(!hasLinks('nothing here') && hasLinks('x spielraum://plan?a=1')).toBe(true)
    expect(LINK_FORMAT.includes('spielraum://plan?') && LINK_FORMAT.includes('spielraum://booking?')).toBe(true)
  })

  it('demo, wealth, missing payments, manual', () => {
    const demoDay = D(2027, 2, 3)
    const files = demoFiles(demoDay)
    expect(files.map((f) => [...f[1]])).toEqual(demoFiles(demoDay).map((f) => [...f[1]]))
    const parts = files.map(([n, b]) => readImport(b, n))
    const demoTx = parts.flatMap((p) => p.txs), demoAcc = parts.flatMap((p) => p.accounts)
    expect(demoTx.every((t) => t.date <= demoDay) && demoTx.reduce((m, t) => (t.date < m ? t.date : m), '9999') === D(2026, 8, 1)).toBe(true)
    const ds = demoSetup(demoDay, demoTx)
    expect(new Set(ds.plans.map((p) => p.id))).toEqual(new Set(['demo-bike', 'demo-sofa', 'demo-return', 'demo-dinner']))
    const dcat = new Categorizer({}, new Set(['DE44500105175407324931']))
    const drecs = Rec.detect(demoTx, dcat.of, () => demoDay).map((r) => (DEMO_CONFIRM.some((n) => r.name.startsWith(n)) ? { ...r, status: 'CONFIRMED' as const } : r))
    expect(drecs.filter((r) => r.status === 'CONFIRMED').length).toBeGreaterThanOrEqual(4)
    const dtx = [...demoTx, ...ds.manual]
    const dfc = computeForecast({ today: demoDay, cycle: Cycles.calendar(demoDay), accounts: effectiveAccounts([...demoAcc, cashAccount()], dtx), txs: dtx, recs: drecs, budgets: ds.budgets, category: dcat.of, plans: ds.plans })
    expect(dfc.refundsOpen).toBe(8990 + 3200)
    const dApplied = Rec.applyProfiles(drecs, demoTx)
    for (const name of ['Hausverwaltung', 'ACME', 'Disney', 'Telekom']) {
      const r = dApplied.find((x) => x.name.startsWith(name))!
      const raw = demoTx.filter((t) => Keys.group(t) === r.key.split('#m:')[0] && t.amount < 0 === r.sign < 0).length
      expect(demoTx.filter((t) => Rec.matches(t, r)).length).toBe(raw)
    }
    RecState.profiles = new Map()

    const assets = [
      { id: 'a1', name: 'Scalable cash', kind: 'CASH' as const, value: 120000, asOf: minusDays(today, 3), note: '' },
      { id: 'a2', name: 'Scalable portfolio', kind: 'SECURITIES' as const, value: 840000, asOf: minusDays(today, 40), note: '' },
      { id: 'a3', name: 'Quirion', kind: 'SECURITIES' as const, value: 510000, asOf: minusDays(today, 10), note: '' }]
    const ws = wealthSummary([...accounts, account({ id: 'revolut:savings:EUR', name: 'Revolut Savings', balance: 30000, include: false })], assets, today)
    expect(ws.availableToday).toBe(fc.balance + 30000 + 120000)
    expect(ws.withinDays).toBe(1350000)
    expect(ws.stale.map((a) => a.name)).toEqual(['Scalable portfolio'])
    expect(wealthHistory([{ assetId: 'a1', date: D(2026, 9, 1), value: 100 }, { assetId: 'a2', date: D(2026, 9, 5), value: 1000 }, { assetId: 'a1', date: D(2026, 10, 1), value: 300 }]).map((x) => x[1])).toEqual([100, 1100, 1300])

    // a payment the export should contain but does not
    const noVf = all.filter((t) => !(t.counterparty === 'Telekom Deutschland GmbH' && t.date === D(2026, 10, 3)))
    const vfItem = { ...merged.find((r) => r.name === 'Telekom Deutschland GmbH')!, lastDate: D(2026, 9, 3) }
    const mNo = merged.map((r) => (r.id === vfItem.id ? vfItem : r))
    const fnf = fcOf({ txs: noVf, recs: mNo })
    const vfDue = fnf.dues.find((d) => d.item.id === vfItem.id)!
    expect(vfDue.state).toBe('NOT_FOUND')
    expect(fnf.openOut).toBe(-4495)
    const fsk = fcOf({ txs: noVf, recs: mNo, skipped: { [vfItem.id]: [vfDue.date] } })
    expect([fsk.dues.find((d) => d.item.id === vfItem.id)!.state, fsk.openOut]).toEqual(['SKIPPED', 0])

    // recurring made by hand
    const gym = tx({ id: 'gym1', account: accId, date: D(2026, 10, 2), amount: -2990, counterparty: 'FitX', purpose: 'Mitgliedschaft' })
    const manualRec = Rec.fromBooking(gym, 'MONTHLY', 2990, 'leisure')
    const withGym = [...all, gym]
    const fm = computeForecast({ today, cycle: Cycles.calendar(D(2026, 11, 5)), accounts, txs: withGym, recs: [...merged, manualRec], budgets: {}, category: cat.of })
    expect(fm.dues.some((d) => d.item.id === manualRec.id && d.date === D(2026, 11, 2))).toBe(true)
    const mm = Rec.merge([...merged, manualRec], Rec.detect(withGym, cat.of, () => today), withGym)
    expect(mm.some((r) => r.id === manualRec.id && r.status === 'CONFIRMED')).toBe(true)
    const gyms = [7, 8, 9].map((i) => ({ ...gym, id: `gym${i}`, date: D(2026, i, 2) })).concat(gym)
    const withGyms = [...all, ...gyms]
    const endSet = { ...manualRec, endDate: D(2027, 6, 30) }
    const m2 = Rec.merge([...merged, endSet], Rec.detect(withGyms, cat.of, () => today), withGyms)
    const gi = m2.filter((r) => r.name === 'FitX')
    expect(gi.length === 1 && !gi[0].id.startsWith('m:') && gi[0].endDate === D(2027, 6, 30) && gi[0].status === 'CONFIRMED').toBe(true)
    const rent = Rec.withoutBooking('New flat', 'Wohnbau Nord', -110000, 'MONTHLY', D(2026, 11, 1), 'housing', accId)
    expect(Rec.matches(tx({ id: 'w1', account: accId, date: D(2026, 11, 1), amount: -110000, counterparty: 'WOHNBAU NORD eG', purpose: 'Miete' }), rent)).toBe(true)
    expect(plusMonths(rent.lastDate, 1)).toBe(D(2026, 11, 1))

    // manual bookings
    const manualTx = manualBooking(accId, D(2026, 10, 17), -1250, 'Bäckerei Schmidt', 'Kuchen', 'dining')
    const eff = effectiveAccounts(accounts, [...all, manualTx])
    expect(eff.find((a) => a.id === accId)!.balance).toBe(accounts.find((a) => a.id === accId)!.balance! - 1250)
    const imported = tx({ id: 'imp1', account: accId, date: D(2026, 10, 18), amount: -1250, counterparty: 'BAECKEREI SCHMIDT', purpose: 'Kartenzahlung' })
    expect(duplicates([manualTx], [imported]).get(manualTx.id)?.id).toBe('imp1')
    const xmas = manualBooking(accId, D(2026, 12, 25), 20000, 'Oma', 'Weihnachten', null)
    expect(effectiveAccounts(accounts, [...all, xmas], today).find((a) => a.id === accId)!.balance).toBe(accounts.find((a) => a.id === accId)!.balance)
    const xp = toPlan(xmas, today, 'other')
    expect([xp.amount, xp.date, xp.account]).toEqual([20000, D(2026, 12, 25), accId])
    expect(fits(xp, tx({ id: 'xm', account: accId, date: D(2026, 12, 24), amount: 20000, counterparty: 'Oma' })) && !fits(xp, tx({ id: 'xr', account: 'revolut:current:EUR', date: D(2026, 12, 24), amount: 20000, counterparty: 'Oma' }))).toBe(true)
    expect(duplicates([manualTx], [{ ...imported, amount: -2500 }]).size).toBe(0)
    expect(Sources.all(accounts, [...all, { ...manualTx, date: D(2026, 12, 1) }]).find((s) => s.id === 'blz:50010517')!.asOf).toBe(D(2026, 10, 12))
    expect(daysBetween(plusDays(today, 3), today)).toBe(-3)
    expect(TRANSFER).toBe('transfer')
  })
})
