import { describe, expect, it } from 'vitest'
import { make as D } from '../src/core/dates'
import { Categorizer } from '../src/core/categories'
import { Sources } from '../src/core/cycle'
import { readImport } from '../src/core/importers'

const H = '"datetime","date","account_type","category","type","asset_class","name","symbol","shares","price","amount","fee","tax","currency","original_amount","original_currency","fx_rate","description","transaction_id","counterparty_name","counterparty_iban","payment_reference","mcc_code"'
const rows = [
  '"2026-01-01T12:00:00.000Z","2026-01-01","DEFAULT","TRADING","BUY","CRYPTO","Bitcoin","BTC","0.0001000000","50000.0000000000","-5.00","-1.00","","EUR","","","","Buy trade XF000BTC0000 Bitcoin, quantity: 0.0001","00000000-0000-0000-0000-000000000001","","","",""',
  '"2026-01-02T08:00:00.000Z","2026-01-02","DEFAULT","CASH","CUSTOMER_INBOUND","","","","","","500.00","","","EUR","","","","Incoming transfer from Max Mustermann","00000000-0000-0000-0000-000000000002","Max Mustermann","DE44500105175407324931","Sparen",""',
  '"2026-01-03T18:30:00.000Z","2026-01-03","DEFAULT","CASH","CARD_TRANSACTION","","REWE Markt","","","","-23.45","","","EUR","","","","REWE Markt GmbH","00000000-0000-0000-0000-000000000003","REWE Markt","","","5411"',
  '"2026-01-04T10:00:00.000Z","2026-01-04","DEFAULT","CASH","CARD_TRANSACTION_INTERNATIONAL","","Shop NYC","","","","-9.20","","","EUR","-10.00","USD","0.92","Shop NYC","00000000-0000-0000-0000-000000000004","Shop NYC","","","5999"',
  '"2026-01-05T00:00:00.000Z","2026-01-05","DEFAULT","CASH","DIVIDEND","STOCK","Apple","US0378331005","","","2.87","","-0.76","EUR","3.12","USD","0.919872","Dividend","00000000-0000-0000-0000-000000000005","","","",""',
  '"2026-01-31T23:00:00.000Z","2026-02-01","DEFAULT","CASH","INTEREST_PAYMENT","","","","","","4.12","","-1.09","EUR","","","","Interest payment Booking","00000000-0000-0000-0000-000000000006","","","",""',
  '"2026-02-02T09:00:00.000Z","2026-02-02","DEFAULT","CORPORATE_ACTION","SPLIT","STOCK","Apple","US0378331005","4.0000000000","","","","","EUR","","","","Split","00000000-0000-0000-0000-000000000007","","","",""',
  '"2026-02-03T09:00:00.000Z","2026-02-03","DEFAULT","CASH","TAX_OPTIMIZATION","","","","","","0.00","","0.42","EUR","","","","Steueroptimierung","00000000-0000-0000-0000-000000000008","","","",""',
  '"2026-02-04T09:00:00.000Z","2026-02-04","DEFAULT","CASH","CARD_TRANSACTION","","Shop","","","","-1.00","","","USD","","","","Other currency","00000000-0000-0000-0000-000000000009","","","",""',
]
const csv = (r: string[]) => new TextEncoder().encode([H, ...r].join('\n') + '\n')

describe('Trade Republic CSV', () => {
  const r = readImport(csv(rows), 'transactions.csv')
  it('is recognised and reads only euro cash flows', () => {
    expect(r.format).toBe('Trade Republic CSV')
    expect(r.accounts.map((a) => a.id)).toEqual(['traderepublic:EUR'])
    expect(r.accounts[0].bank).toBe('Trade Republic')
    expect(r.txs.length).toBe(7)
    expect(r.skipped).toBe(2) // split without money, USD row
  })
  it('nets fee and tax into the amount', () => {
    const amounts = r.txs.map((t) => t.amount)
    expect(amounts).toEqual([-600, 50000, -2345, -920, 211, 303, 42])
    expect(r.txs[0].counterparty).toBe('Bitcoin')
    expect(r.txs[1].counterparty).toBe('Max Mustermann')
    expect(r.txs[1].iban).toBe('DE44500105175407324931')
    expect(r.txs[1].purpose).toBe('Sparen')
    expect(r.txs[5].date).toBe(D(2026, 2, 1))
  })
  it('orders bookings by time and gives stable ids', () => {
    for (let i = 1; i < r.txs.length; i++) expect(r.txs[i].sortKey).toBeGreaterThan(r.txs[i - 1].sortKey)
    const again = readImport(csv([...rows].reverse()), 'again.csv')
    expect(new Set(again.txs.map((t) => t.id))).toEqual(new Set(r.txs.map((t) => t.id)))
  })
  it('categorises trades, income, taxes, cards and own transfers', () => {
    const cat = new Categorizer({}, new Set(['DE44500105175407324931']))
    expect(r.txs.map((t) => cat.of(t))).toEqual(['transfer', 'transfer', 'groceries', 'other', 'income', 'income', 'taxrefund'])
  })
  it('is its own source', () => {
    expect(Sources.id(r.accounts[0])).toBe('traderepublic')
    expect(Sources.all(r.accounts, r.txs)[0].name).toBe('Trade Republic')
  })
  it('is not taken for a Revolut or bank CSV', () => {
    expect(readImport(new TextEncoder().encode('Type,Product,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance\nCARD_PAYMENT,Current,2026-01-01 10:00:00,2026-01-01 10:00:01,Shop,-1.00,0.00,EUR,COMPLETED,10.00\n'), 'r.csv').format).toBe('Revolut CSV')
  })
})
