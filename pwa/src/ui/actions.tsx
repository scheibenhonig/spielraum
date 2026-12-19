import { t as T, tr as TR, browserLang, lang, langPref, setLangPref, type LangPref } from '../i18n'
import { type VNode } from 'preact'
import { useState } from 'preact/hooks'
import { type D, daysBetween, minusDays, plusMonths, withDayOfMonth } from '../core/dates'
import { Categories, type Category, Keys, OTHER, Patterns, type PatternRule, Treatment, patternMatches, notSpending } from '../core/categories'
import { Carry, CARRY_LABEL, type CarryMode, type BudgetKind, KIND_LABEL } from '../core/carry'
import { type Goal, cyclesUntil, goalKey, goalValue } from '../core/pots'
import { CYCLE_LABEL, Cycles, type Source } from '../core/cycle'
import { type Bucket, BUCKET_LABEL, type Due } from '../core/forecast'
import { readImport } from '../core/importers'
import { CASH, cashAccount, duplicates, isManual, manualBooking, toPlan } from '../core/manual'
import { type Account, ImportError, PERIODS, type PeriodName, type RecItem, type Treat, type Tx, TREAT_LABEL, TREAT_SHORT, effAmount, period, recGroup, stepPeriod } from '../core/model'
import { type Planned, type PlanState, planned, isRefund, psRemaining } from '../core/planned'
import { suggestBudgets, recurringMonthly } from '../core/projection'
import { fromBooking, series, withoutBooking, UNLINKED } from '../core/recurring'
import { exportReview, parseReview, reviewItems } from '../core/review'
import { LINK_FORMAT, LINK_FORMAT_DE, hasLinks, parseLinks } from '../core/links'
import { ASSET_HINT, ASSET_LABEL, type Asset, type AssetKind } from '../core/wealth'
import { Text } from '../core/text'
import { type Reserve, reserveKey, reserveLeft, reserveValue, totalReserved } from '../core/reserve'
import { type State, K, cycleText, modeOf } from '../data/compute'
import { isEncrypted, readZip, writeZip, WrongPassword } from '../core/securezip'
import { readDatabase, writeDatabase } from '../data/sqlite'
import { type Profile, Profiles, MAIN, profileDb, Store } from '../data/store'
import { seedDemo } from '../data/seed'
import * as AB from '../data/autobackup'
import { A, appToday, notify, open, openStore, reload, resetFilters, write, back, goTab, replacePage } from './ctx'
import { needs, Btn, Card, Chip, Chips, Dialog, Divider, Row, Section, amountClass, askText, choose, confirmDialog, form, hideToast, message, showDialog, toast, type Field } from './kit'
import { accountLabel, date, day, eurosInput, money, monthName, num, profileLabel } from './format'
import { explain, help } from './texts'
import { DEFAULT_DAYS, RemindKey, isDue, remindDays } from '../core/reminders'

export const activeProfile = (): Profile => Profiles.active()
const abs = Math.abs

// ---------------------------------------------------------------- navigation shortcuts
export function showTx(cat: string | null, from: D, to: D, label: string) {
  A.tx = { sort: 0, query: '', cat, range: [from, to], rangeLabel: label, dir: 0, treat: 0, bucket: null, plans: 0 }
  goTab(3)
}
export function showBucket(b: Bucket) {
  const c = A.s?.fc.cycle; if (!c) return
  showTx(null, c.start, c.end, T('This cycle')); A.tx.bucket = b; notify()
}
export function showPlans(v: number) { A.tx = { sort: 0, query: '', cat: null, range: null, rangeLabel: '', dir: 0, treat: 0, bucket: null, plans: v }; goTab(3) }
export function showTreat(v: number) { A.tx = { sort: 0, query: '', cat: null, range: null, rangeLabel: '', dir: 0, treat: v, bucket: null, plans: 0 }; goTab(3) }

export const staleSources = (s: State): Source[] => s.fc.sources.filter((src) =>
  src.accounts.some((a) => s.fc.accounts.some((c) => c.id === a.id)) && isDue(src.asOf, s.fc.today, remindDays(s.settings, RemindKey.source(src.id), DEFAULT_DAYS.source)))
export const assetDays = (s: State, a: Asset) => remindDays(s.settings, RemindKey.asset(a.id), DEFAULT_DAYS.asset)
export const staleAssets = (s: State): Asset[] => s.data.assets.filter((a) => isDue(a.asOf, s.fc.today, assetDays(s, a)))
export const backupDue = (s: State, last: D | undefined): boolean => isDue(last ?? null, s.fc.today, remindDays(s.settings, RemindKey.backup, DEFAULT_DAYS.backup))

// ---------------------------------------------------------------- files: import, restore, backup
function pickFiles(accept: string, multiple: boolean): Promise<File[]> {
  return new Promise((resolve) => {
    const input = document.createElement('input')
    input.type = 'file'; input.multiple = multiple; if (accept) input.accept = accept
    input.style.display = 'none'; input.id = 'file-picker'
    document.body.appendChild(input)
    input.addEventListener('change', () => { resolve(Array.from(input.files ?? [])); input.remove() })
    input.addEventListener('cancel', () => { resolve([]); input.remove() })
    input.click()
  })
}

export async function importFiles() { const files = await pickFiles('', true); if (files.length) await importFileList(files) }

export async function importFileList(files: File[]) {
  const known = new Set((await A.store.load()).accounts.map((a) => a.id))
  const lines: string[] = []
  let total = 0
  const manualDups: string[] = []
  for (const f of files) {
    try {
      if (f.size > 50 << 20) throw new ImportError(T`${f.name} is larger than 50 MB.`)
      const bytes = new Uint8Array(await f.arrayBuffer())
      if (isEncrypted(bytes)) throw new ImportError(T`${f.name} is an encrypted ZIP — to restore a backup use ⋮ → Restore backup.`)
      const r = readImport(bytes, f.name)
      const added = await A.store.addImport(r, appToday())
      const dups = duplicates((await A.store.load()).txs.filter(isManual), r.txs)
      manualDups.push(...dups.keys())
      total += added
      const dates = r.txs.map((t) => t.date).sort()
      lines.push(T`${f.name}\n${r.format}: ${r.txs.length} booking${r.txs.length === 1 ? '' : 's'}, ${added} new` + (r.txs.length > added ? T` (${r.txs.length - added} already there)` : '') +
        (r.skipped > 0 ? T`, ${r.skipped} pending/declined skipped` : '') + (dates.length ? `\n${date(dates[0])} – ${date(dates[dates.length - 1])}` : ''))
    } catch (e) {
      lines.push(`${f.name}\n✕ ${e instanceof ImportError ? TR(e.message) : T('Could not read the file: ') + ((e as Error).message ?? e)}`)
    }
  }
  const s = await reload()
  if (total > 0) autoBackup()
  if (manualDups.length) {
    const n = manualDups.length
    if (await confirmDialog(T('Bookings added by hand'), (n === 1 ? T`A booking you added by hand is now in the import. Replace it with the imported one? (Otherwise it counts twice.)` : T`${n} bookings you added by hand are now in the import. Replace them with the imported ones? (Otherwise they count twice.)`), T('Replace')))
      await write(async () => { for (const id of manualDups) await A.store.deleteTx(id) })
  }
  const sugg = s ? s.recs.filter((r) => r.status === 'SUGGESTED' && r.active).length : 0
  let msg = lines.join('\n\n')
  if (total > 0 && sugg > 0) msg += T`\n\n${sugg} possible recurring payment${sugg === 1 ? '' : 's'} to review.`
  const r = await showDialog<string>((close) => <Dialog title={total > 0 ? T('Imported') : T('Import')} buttons={<>{total > 0 && sugg > 0 && <button onClick={() => close('review')}>{T('Review')}</button>}<button id="dlg-ok" onClick={() => close('ok')}>OK</button></>}>{msg}</Dialog>)
  for (const a of (s?.data.accounts ?? []).filter((x) => !known.has(x.id) && x.currency === 'EUR')) await askAccountUse(a)
  if (r === 'review') goTab(1)
  const st = A.s
  if (total > 0 && st && st.settings[K.BACKUP_PW] && !activeProfile().demo) { /* a reminder chip shows when a backup is due */ }
}

/** a new account from an import: everyday account (counts) or saving / investing (doesn't count)? */
export async function askAccountUse(a: Account) {
  const hint = a.id.startsWith('traderepublic:') ? '\n\n' + T('Trade Republic: if you pay with its card or get your salary there, choose “everyday account”. The portfolio value is not in the export; add it under Wealth & liquidity (＋ Add investment or savings) if you like.') : ''
  const i = await choose(T`New account: ${accountLabel(a)}`, [T('Everyday account — counts in the Spielraum'), T('Saving or investing — doesn’t count'), T('Decide later')], {
    text: T('How do you use this account?\n\n• Everyday account (current account, card account): its income and spending decide what you can still spend.\n• Saving or investing (call money, broker, pockets): not part of the Spielraum. Money you move there leaves the Spielraum as saved; its balance shows under Wealth & liquidity.\n\nYou can change this any time under ⋮ → Accounts & balances.') + hint })
  if (i === 0 || i === 1) await write(() => A.store.saveAccount({ ...a, include: i === 0 }))
}

const stamp = () => { const n = new Date(); const p = (x: number) => String(x).padStart(2, '0'); return `${n.getFullYear()}${p(n.getMonth() + 1)}${p(n.getDate())}-${p(n.getHours())}${p(n.getMinutes())}` }

export function download(name: string, bytes: Uint8Array, mime = 'application/zip') {
  const url = URL.createObjectURL(new Blob([bytes as BlobPart], { type: mime }))
  const a = document.createElement('a')
  a.href = url; a.download = name; document.body.appendChild(a); a.click(); a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 10000)
}

/** the backup file: an AES-256 ZIP with the Android app's SQLite database (spielraum.db) */
export async function makeBackup(pw: string): Promise<{ name: string; bytes: Uint8Array }> {
  const data = await A.store.load()
  const db = await writeDatabase(data)
  const prof = activeProfile()
  const st = stamp()
  const name = prof.id === MAIN ? T`spielraum-backup-${st}.zip` : T`spielraum-${Text.squash(prof.name, 20)}-backup-${st}.zip`
  const readme = new TextEncoder().encode(`Spielraum (PWA) backup of ${st}. Restore: Spielraum ⋮ → Restore backup (also works in the Android app).\n`)
  return { name, bytes: writeZip([['spielraum.db', db], ['README.txt', readme]], pw) }
}

export async function askNewPassword(): Promise<string | undefined> {
  const r = await form(T('Backup password'), [
    { key: 'a', label: T('Password'), type: 'password' }, { key: 'b', label: T('Repeat password'), type: 'password' }], {
    text: T('Backups are encrypted with this password (AES-256). Keep it safe: without it a backup cannot be opened. It is stored on this device so backups can use it.'),
    validate: (v) => ((v.a as string).length < 6 ? T('Please use at least 6 characters.') : v.a !== v.b ? T('The two passwords differ.') : null) })
  if (!r || !('a' in r)) return undefined
  await A.store.setSetting(K.BACKUP_PW, r.a as string)
  await reload()
  return r.a as string
}

export async function backupDialog() {
  const s = A.s; if (!s) return
  let pw: string | undefined = s.settings[K.BACKUP_PW]
  if (!pw) { pw = (await askNewPassword()) ?? undefined; if (!pw) return }
  const choice = await showDialog<string>((close) => (
    <Dialog title={T('Backup')} plain buttons={<><button onClick={() => close('pw')}>{T('Change password')}</button><span class="sp" /><button onClick={() => close(undefined)}>{T('Close')}</button><button id="backup-now" onClick={() => close('now')}>{T('Back up now')}</button></>}>
      {T('Saves all data of this profile as an AES-encrypted ZIP download. It opens here (⋮ → Restore backup), in the Android app, or in 7-Zip with your backup password.')}
      {A.s?.settings[K.LAST_BACKUP] && <div class="sub" style="margin-top:8px">{T`Last backup: ${date(A.s.settings[K.LAST_BACKUP])}`}</div>}
    </Dialog>))
  if (choice === 'pw') { await askNewPassword(); return }
  if (choice !== 'now') return
  try {
    const { name, bytes } = await makeBackup(pw)
    download(name, bytes)
    await A.store.setSetting(K.LAST_BACKUP, appToday())
    await reload()
    toast(T`Backup saved: ${name}`)
  } catch (e) { await message(T('Backup failed'), (e as Error).message ?? String(e)) }
}

export async function restoreBackup() {
  const [f] = await pickFiles('.zip,application/zip', false)
  if (!f) return
  try {
    const bytes = new Uint8Array(await f.arrayBuffer())
    let pw: string | null = null
    if (isEncrypted(bytes)) {
      const saved = A.s?.settings[K.BACKUP_PW]
      let ok = false
      if (saved) { try { readZip(bytes, saved); ok = true; pw = saved } catch (e) { if (!(e instanceof WrongPassword)) throw e } }
      if (!ok) {
        const r = await form(T('Password of the backup'), [{ key: 'pw', label: T('Backup password'), type: 'password' }], { ok: 'OK' })
        if (!r || !('pw' in r)) return
        pw = r.pw as string
      }
    }
    const files = readZip(bytes, pw)
    const db = files.get('spielraum.db')
    if (!db) throw new Error(T('This ZIP is not a Spielraum backup.'))
    if (!(await confirmDialog(T('Restore backup?'), T('All data in this profile is replaced by the backup.'), T('Restore'), true))) return
    const data = await readDatabase(db)
    await A.store.replaceAll(data)
    if (pw) await A.store.setSetting(K.BACKUP_PW, pw)
    await reload()
    toast(T('Backup restored'))
  } catch (e) {
    if (e instanceof WrongPassword) await message(T('Restore'), T('Wrong password.'))
    else await message(T('Restore failed'), TR((e as Error).message ?? String(e)))
  }
}

// ---------------------------------------------------------------- profiles
export async function switchProfile(p: Profile, then?: () => Promise<void>) {
  A.s = null; A.loading = true; A.pages = []; A.tab = 0; resetFilters(); notify()
  Profiles.setActive(p.id)
  await openStore()
  if (then) await then()
  await reload()
}

export async function createDemo() {
  const today = appToday()
  const existing = Profiles.list().find((p) => p.demo)
  if (existing) {
    if (await confirmDialog(T('Demo profile'), T('There is a demo profile already. Switch to it and reset its data to today?'), T('Reset and open'))) await resetDemo(existing)
    return
  }
  const p = Profiles.add(T('Demo'), true, today)
  toast(T('Creating demo data …'))
  await switchProfile(p, async () => { await seedDemo(A.store, today, T) })
  hideToast()
}

export async function resetDemo(p: Profile) {
  const today = appToday()
  const np = { ...p, demoDate: today }
  Profiles.update(np)
  A.s = null; notify()
  A.store?.close?.()
  await new Promise<void>((res) => { const r = indexedDB.deleteDatabase(profileDb(np)); r.onsuccess = r.onerror = r.onblocked = () => res() })
  await switchProfile(np, async () => { await seedDemo(A.store, today, T) })
}

export async function profilesDialog() {
  const list = Profiles.list(), act = Profiles.active()
  const labels = [...list.map((p) => (p.id === act.id ? '● ' : '○ ') + profileLabel(p) + (p.demo && p.name !== 'Demo' && p.name !== T('Demo') ? T('  (demo)') : '')), T('＋ New empty profile…'), T('＋ Demo profile (test data)')]
  const i = await choose(T('Profiles'), labels, { neutral: T('Help') })
  if (i === -1) return message(T('Profiles'), T('Each profile has its own data (bookings, decisions, budgets, plans, backup password). The demo profile is filled with test data relative to the day it was made; “Reset demo data” makes it current again. Use it to try things out, or to describe a problem so it can be reproduced. Your own data is never touched.'))
  if (i === undefined) return
  if (i < list.length) return profileOptions(list[i], list[i].id === act.id)
  if (i === list.length) { const n = await askText(T('New profile'), T('Name, e.g. Household')); if (n) await switchProfile(Profiles.add(n, false)); return }
  await createDemo()
}

async function profileOptions(p: Profile, active: boolean) {
  const acts: [string, () => Promise<void>][] = []
  if (!active) acts.push([T`Switch to ${profileLabel(p)}`, () => switchProfile(p)])
  acts.push([T('Rename…'), async () => { const n = await askText(T('Rename'), T('Name'), profileLabel(p)); if (n) { Profiles.update({ ...p, name: n }); notify() } }])
  if (p.demo) acts.push([T('Reset demo data to today'), () => resetDemo(p)])
  if (p.id !== MAIN) acts.push([T('Delete…'), async () => {
    if (!(await confirmDialog(T`Delete the profile ${profileLabel(p)}?`, T('All its data is deleted from this device.'), T('Delete'), true))) return
    if (active) await switchProfile(Profiles.list().find((x) => x.id === MAIN)!, async () => { await Profiles.remove(p.id) })
    else { await Profiles.remove(p.id); notify() }
  }])
  const i = await choose(profileLabel(p), acts.map((a) => a[0]))
  if (i !== undefined) await acts[i][1]()
}

// ---------------------------------------------------------------- cycle, accounts
export async function cycleDialog() {
  const s = A.s; if (!s) return
  const incomes = s.recs.filter((r) => r.sign > 0 && r.status === 'CONFIRMED').sort((a, b) => effAmount(b) - effAmount(a))
  const main = Cycles.mainIncome(s.recs, s.settings[K.MAIN_INCOME] ?? null)
  const cur = modeOf(s.settings)
  const i = await choose(T('Cycle'), [
    (cur === 'SALARY' ? '● ' : '○ ') + T('Salary to salary — ') + (main ? `${main.name} (${money(effAmount(main))})` : T('no main income yet')),
    (cur === 'CALENDAR' ? '● ' : '○ ') + T('Calendar month (1st to last day)'),
    (cur === 'DAY' ? '● ' : '○ ') + T('Fixed start day') + (cur === 'DAY' ? T` (day ${s.settings[K.CYCLE_DAY] ?? 1})` : '') + '…'])
  if (i === undefined) return
  if (i === 0) {
    if (incomes.length <= 1) return write(() => A.store.setSetting(K.CYCLE_MODE, 'SALARY'))
    const k = await choose(T('Main income'), [T`Automatic: largest monthly income ≥ ${money(Cycles.mainIncome === undefined ? 0 : 100000)}`, ...incomes.map((r) => `${r.name}  ${money(effAmount(r))}`)])
    if (k === undefined) return
    return write(async () => { await A.store.setSetting(K.CYCLE_MODE, 'SALARY'); await A.store.setSetting(K.MAIN_INCOME, k === 0 ? null : incomes[k - 1].id) })
  }
  if (i === 1) return write(() => A.store.setSetting(K.CYCLE_MODE, 'CALENDAR'))
  const r = await form(T('Fixed start day'), [{ key: 'd', label: T('Day of the month the cycle starts (1–31)'), type: 'number', value: s.settings[K.CYCLE_DAY] ?? '1' }])
  if (!r || !('d' in r)) return
  const d = Math.min(31, Math.max(1, parseInt(r.d as string, 10) || 1))
  await write(async () => { await A.store.setSetting(K.CYCLE_MODE, 'DAY'); await A.store.setSetting(K.CYCLE_DAY, String(d)) })
}

export async function askAmount(title: string, initial: number | null, extra?: string, neutral?: string): Promise<number | 'neutral' | undefined> {
  const r = await form(title, [{ key: 'a', label: T('Amount (€)'), type: 'number', value: initial !== null ? eurosInput(initial) : '', placeholder: '0,00' }], {
    text: extra, neutral, validate: (v) => needs(v, { a: 'amount' }) })
  if (!r) return undefined
  if ('neutral' in r) return 'neutral'
  return Text.cents(r.a as string)!
}

export async function accountsDialog() {
  const s = A.s; if (!s) return
  const accs = s.data.accounts
  if (!accs.length) return message(T('Accounts'), T('No accounts yet. Import a bank export first.'))
  const sourceOf = new Map<string, Source>()
  for (const src of s.fc.sources) for (const a of src.accounts) sourceOf.set(a.id, src)
  const items = accs.map((a) => { const src = sourceOf.get(a.id); return `${accountLabel(a)}\n${a.balance !== null ? money(a.balance) : T('no balance')}${a.manualBalance ? T` · set by you ${date(a.balanceDate)}` : ''}${src ? T` · ${src.name} data as of ${date(src.asOf)}` : ''}${!a.include ? T(' · not counted') : ''}${a.currency !== 'EUR' ? ` · ${a.currency}` : ''}` })
  const i = await choose(T('Accounts & balances'), items)
  if (i !== undefined) await accountOptions(accs[i])
}

export async function accountOptions(a: Account) {
  const i = await choose(accountLabel(a), [T('Set today\'s balance'), a.include ? T('Don\'t count in Spielraum') : T('Count in Spielraum'), T('Rename'), T('Delete account and its bookings')])
  if (i === undefined) return
  if (i === 0) { const c = await askAmount(T('Balance today'), a.balance, T`Current balance of ${accountLabel(a)} (negative with a minus). Payments expected before today are then assumed to be in it.`); if (typeof c === 'number') await write(() => A.store.saveAccount({ ...a, balance: c, balanceDate: appToday(), manualBalance: true })) }
  else if (i === 1) await write(() => A.store.saveAccount({ ...a, include: !a.include }))
  else if (i === 2) { const n = await askText(T('Rename'), T('Name'), accountLabel(a)); if (n) await write(() => A.store.saveAccount({ ...a, name: n })) }
  else if (await confirmDialog(T`Delete ${accountLabel(a)}?`, T('Its bookings are removed from Spielraum. You can import them again later.'), T('Delete'), true)) await write(() => A.store.deleteAccount(a.id))
}

// ---------------------------------------------------------------- recurring: skip, by hand
export function skipDue(s: State, d: Due, skip: boolean) {
  const cur = (s.settings[`skip:${d.item.id}`] ?? '').split(',').filter(Boolean)
  const next = skip ? [...new Set([...cur, d.date])] : cur.filter((x) => x !== d.date)
  const go = () => write(() => A.store.setSetting(`skip:${d.item.id}`, next.sort().join(',') || null))
  if (!skip) return go()
  confirmDialog(T`${d.item.name}: skipped on ${date(d.date)}?`, T('This payment will not come for this date; it is no longer counted. Later dates are still expected. If it was booked under another name, open the item and use “＋ Add a missing booking” instead.'), T('Skip')).then((ok) => { if (ok) go() })
}

export const pickPeriod = async (): Promise<PeriodName | undefined> => {
  const i = await choose(T('How often?'), PERIODS.map((p) => TR(p.label)))
  return i === undefined ? undefined : PERIODS[i].name
}

export async function makeRecurring(s: State, t: Tx) {
  const p = await pickPeriod(); if (!p) return
  const per = period(p)
  const a = await askAmount(`${Keys.display(t)} · ${TR(per.label)}`, abs(t.amount), T`Expected amount (next date ≈ ${date(stepPeriod(per, t.date, 1))}).`)
  if (typeof a !== 'number') return
  await write(() => A.store.addRec(fromBooking(t, p, abs(a), s.cat.of(t))))
}

export async function addRecurringDialog(s: State) {
  const i = await choose(T('New recurring payment'), [T('From a booking…'), T('Without a booking yet (e.g. rent of a new flat)…')])
  if (i === 0) open({ t: 'pickBooking' }); else if (i === 1) await recurringForm(s)
}

export async function recurringForm(s: State) {
  const accounts = s.fc.accounts
  const defAcc = accounts.find((a) => a.id.startsWith('iban:'))?.id ?? accounts[0]?.id ?? CASH
  const first: string = plusMonths(withDayOfMonth(s.today, 1), 1)
  const r = await form(T('Recurring payment without a booking'), [
    { key: 'name', label: T('Name, e.g. Rent new flat') }, { key: 'hint', label: T('Name in the booking (to find it later), e.g. Wohnbau') },
    { key: 'amount', label: T('Amount (€)'), type: 'number' },
    { key: 'kind', label: T('Kind'), type: 'select', value: 'out', options: [['out', T('Payment')], ['in', T('Money in')]] },
    { key: 'per', label: T('How often'), type: 'select', value: 'MONTHLY', options: PERIODS.map((p) => [p.name, TR(p.label)]) },
    { key: 'first', label: T('First date'), type: 'date', value: first },
    { key: 'cat', label: T('Category'), type: 'select', value: OTHER, options: Categories.all.map((c) => [c.id, Categories.name(c.id)]) },
    { key: 'acc', label: T('Account'), type: 'select', value: defAcc, options: [...accounts.filter((a) => a.id !== CASH).map((a) => [a.id, accountLabel(a)] as [string, string]), [CASH, T('Cash')]] },
  ], { ok: T('Save'), validate: (v) => needs(v, { name: 'text', amount: 'amount' }) })
  if (!r || !('name' in r)) return
  const a = abs(Text.cents(r.amount as string)!)
  const item = withoutBooking((r.name as string).trim(), r.hint as string, r.kind === 'in' ? a : -a, r.per as PeriodName, (r.first as string) || first, r.cat as string, r.acc as string)
  await write(() => A.store.addRec(item))
}

export async function manualBookingForm(s: State, existing?: Tx) {
  const accounts = [...s.data.accounts.filter((a) => a.currency === 'EUR' && a.id !== CASH), cashAccount()]
  const r = await form(existing ? T('Edit booking') : T('New booking'), [
    { key: 'who', label: T('Who / where, e.g. Bäckerei'), value: existing?.counterparty ?? '' },
    { key: 'amount', label: T('Amount (€)'), type: 'number', value: existing ? eurosInput(abs(existing.amount)) : '' },
    { key: 'kind', label: T('Kind'), type: 'select', value: (existing?.amount ?? -1) > 0 ? 'in' : 'out', options: [['out', T('Payment')], ['in', T('Money in')]] },
    { key: 'date', label: T('Date'), type: 'date', value: existing?.date ?? s.today },
    { key: 'purpose', label: T('Note (optional)'), value: existing?.purpose ?? '' },
    { key: 'cat', label: T('Category'), type: 'select', value: existing?.categoryOverride ?? '', options: [['', T('Automatic')], ...Categories.all.map((c) => [c.id, Categories.name(c.id)] as [string, string])] },
    { key: 'acc', label: T('Account'), type: 'select', value: existing?.account ?? CASH, options: accounts.map((a) => [a.id, accountLabel(a)]) },
  ], { ok: T('Save'), text: T('On a bank account: for a booking that is not in the export yet; when an import contains it, Spielraum offers to replace yours. Cash: the cash withdrawal itself already counts as spending (category Cash). A date in the future makes it an expected entry (in the forecast on its date, not in today\'s balance).'),
    validate: (v) => ((v.who as string).trim() === '' || !Text.cents(v.amount as string) ? T('Please enter who / where and an amount.') : null) })
  if (!r || !('who' in r)) return
  const a = abs(Text.cents(r.amount as string)!)
  const cat = (r.cat as string) || null
  let t = manualBooking(r.acc as string, (r.date as string) || s.today, r.kind === 'in' ? a : -a, (r.who as string).trim(), (r.purpose as string).trim(), cat)
  if (existing) t = { ...t, id: existing.id }
  if (t.date > appToday()) {
    const p = toPlan(t, appToday(), cat ?? s.cat.of(t))
    toast(T('In the future: added as an expected entry (📅 Planned)'))
    if (existing) A.pages.pop()
    await write(async () => { await A.store.savePlan(p); if (existing) await A.store.deleteTx(existing.id) })
    return
  }
  await write(async () => {
    if (t.account === CASH && !s.data.accounts.some((x) => x.id === CASH)) await A.store.saveAccount(cashAccount())
    await A.store.addManualTx(t)
  })
}

// ---------------------------------------------------------------- categories
export const catOptions = (withAuto = false, extra: [string, string][] = []): [string, string][] => [...(withAuto ? [['', T('↺ Automatic')] as [string, string]] : []), ...extra, ...Categories.all.map((c) => [c.id, Categories.name(c.id)] as [string, string])]

/** pick a category; null = "Automatic" (only when [withAuto]) */
export async function pickCategory(title: string, withAuto: boolean): Promise<string | null | undefined> {
  const cats = Categories.all
  const names = [...(withAuto ? [T('↺ Automatic')] : []), ...cats.map((c) => Categories.name(c.id)), T('＋ New category…')]
  const i = await choose(title, names)
  if (i === undefined) return undefined
  const k = i - (withAuto ? 1 : 0)
  if (withAuto && i === 0) return null
  if (k === cats.length) return (await newCategory()) ?? undefined
  return cats[k].id
}

export async function newCategory(): Promise<string | null> {
  const r = await form(T('New category'), [{ key: 'name', label: T('Name, e.g. Hobby') }, { key: 'icon', label: T('Symbol or emoji (optional)') }], { ok: T('Create'),
    validate: (v) => needs(v, { name: 'text' }) })
  if (!r || !('name' in r)) return null
  const n = (r.name as string).trim(), ic = (Array.from(r.icon as string).slice(0, 4).join('') || '🏷')
  const id = Categories.newId(n)
  await A.store.setSetting(`cat:${id}`, `${ic}|${n}`)
  Categories.setCustom([...Categories.custom, { id, name: n, icon: ic, keywords: [] }])
  return id
}

const treatHelp = () => T('Not in the Spielraum: e.g. a tax refund — it stays in your balance, but does not raise what you can spend.\n\nMoney you lay out and get back (deposit, business trip, returned goods, friends paying their share): open the payment → “Expect money back…”. The part that comes back stays out of the Spielraum, and so does the money when it comes.\n\nMoney that came in as a gift: open the booking → “Plan this money…” to put it aside.')
const treats: Treat[] = ['COUNT', 'IGNORE']

export async function treatDialog(s: State, t: Tx) {
  const cur = s.treat.of(t)
  const i = await choose(T('In the Spielraum'), [...treats.map((x) => (x === cur ? '● ' : '○ ') + TR(TREAT_LABEL[x])), T('↺ Default (category / rule)')], { neutral: T('Help') })
  if (i === -1) return message(T('In the Spielraum'), treatHelp())
  if (i === undefined) return
  const chosen = treats[i] ?? null
  const dir = t.amount < 0 ? T('payments to') : T('money from')
  const k = await choose(chosen ? TR(TREAT_LABEL[chosen]) : T('Default'), [T('Only this booking'), T`All ${dir} “${Keys.display(t)}” (also future ones)`])
  if (k === undefined) return
  await write(async () => {
    if (k === 0) await A.store.setTxFlag(t.id, chosen)
    else { await A.store.setSetting('treat:' + Treatment.ruleKey(t), chosen); await A.store.setTxFlag(t.id, null) }
  })
}

export async function categoriesDialog() {
  const s = A.s; if (!s) return
  const cats = Categories.all
  const items = cats.map((c) => { const tr = s.treat.byCategory[c.id]; return Categories.name(c.id) + (tr && tr !== 'COUNT' ? `   ${TREAT_SHORT[tr]} ${TR(TREAT_LABEL[tr])}` : '') + (c.id.startsWith('c_') ? T('   (yours)') : '') })
  const i = await choose(T('Categories'), items, { neutral: T('Text rules…') })
  if (i === -1) return textRulesDialog()
  if (i === undefined) return
  await categoryOptions(s, cats[i])
}

async function categoryOptions(s: State, c: Category) {
  const cur = s.treat.byCategory[c.id] ?? 'COUNT'
  const acts: [string, () => Promise<void>][] = treats.map((tr) => [(tr === cur ? '● ' : '○ ') + TR(TREAT_LABEL[tr]), () => write(() => A.store.setSetting(`cattreat:${c.id}`, (Treatment.DEFAULTS[c.id] ?? 'COUNT') === tr ? null : tr))])
  if (c.id.startsWith('c_')) {
    acts.push([T('Rename…'), async () => {
      const r = await form(T('Rename'), [{ key: 'n', label: T('Name'), value: c.name }, { key: 'i', label: T('Symbol'), value: c.icon }])
      if (r && 'n' in r) await write(() => A.store.setSetting(`cat:${c.id}`, `${(r.i as string).trim() || c.icon}|${(r.n as string).trim() || c.name}`))
    }])
    acts.push([T('Delete'), async () => { if (await confirmDialog(T`Delete ${c.name}?`, T('Its bookings go back to automatic categories; rules and budgets for it are removed.'), T('Delete'), true)) await write(() => A.store.deleteCategory(c.id)) }])
  }
  const i = await choose(Categories.name(c.id), acts.map((a) => a[0]), { neutral: T('Help') })
  if (i === -1) return message(T('In the Spielraum'), treatHelp())
  if (i !== undefined) await acts[i][1]()
}

export async function changeCategory(t: Tx) {
  const c = await pickCategory(T('Category'), true)
  if (c === undefined) return
  if (c === null) return write(async () => { await A.store.setTxCategory(t.id, null); await A.store.setRule(Keys.group(t), null) })
  await applyCategory(t, c)
}

/** set category [c] for this booking, all from its counterparty, or all similar ones (text rule) */
export async function applyCategory(t: Tx, c: string) {
  const i = await choose(Categories.name(c), [T('Only this booking'), T`All bookings from “${Keys.display(t)}” (also future ones)`, T('All similar bookings (text rule)…')])
  if (i === undefined) return
  if (i === 0) return write(() => A.store.setTxCategory(t.id, c))
  if (i === 1) return write(async () => { await A.store.setRule(Keys.group(t), c); await A.store.setTxCategory(t.id, null) })
  if (A.s) await patternDialog(A.s, c, t, null)
}

/** create or edit a text rule: a pattern (suggested from [sample]) with a live count and preview */
export async function patternDialog(s: State, category: string, sample: Tx | null, existing: PatternRule | null) {
  const init = existing?.pattern ?? (sample ? Patterns.suggest(sample, s.data.txs) : '')
  const initSign = existing?.sign ?? (sample ? (sample.amount < 0 ? -1 : 1) : 0)
  const r = await showDialog<{ p: string; sign: number } | 'delete'>((close) => <PatternBody s={s} category={category} init={init} initSign={initSign} existing={existing} close={close} />)
  if (!r) return
  if (r === 'delete') return write(() => A.store.setSetting(`prule:${existing!.id}`, null))
  const id = existing?.id ?? `r${Date.now()}`
  await write(async () => { await A.store.setSetting(`prule:${id}`, `${category}\t${r.sign}\t${r.p}`); if (sample) await A.store.setTxCategory(sample.id, null) })
}
function PatternBody(p: { s: State; category: string; init: string; initSign: number; existing: PatternRule | null; close: (v?: any) => void }) {
  const [pat, setPat] = useState(p.init), [sign, setSign] = useState(p.initSign)
  const err = Patterns.error(pat)
  const hits = err ? [] : p.s.txs.filter((t) => patternMatches({ id: 'x', pattern: pat, category: p.category, sign }, t))
  return (
    <>
      <h3>{T`Similar bookings → ${Categories.name(p.category)}`}</h3>
      <div class="body plain">
        <div class="sub big">{T`Bookings whose counterparty, purpose or type match this pattern get ${Categories.name(p.category)} — also future ones. Ignores case; “.*” = anything in between, “a|b” = a or b; umlauts can be written as ae / oe / ue.`}</div>
        <input id="pattern-input" type="text" value={pat} onInput={(e) => setPat((e.target as HTMLInputElement).value)} style="margin-top:8px" />
        <div style="margin:8px 0"><Chip onClick={() => setSign(sign === -1 ? 1 : sign === 1 ? 0 : -1)}>{sign === -1 ? T('Payments only ⇄') : sign === 1 ? T('Incoming only ⇄') : T('Both directions ⇄')}</Chip></div>
        <div class={err ? 'red' : ''} id="pattern-preview" style="white-space:pre-wrap">{err ? patternError(err) : T`${hits.length} booking${hits.length === 1 ? '' : 's'} match${hits.length ? ':\n' : ''}${hits.slice(0, 6).map((t) => `${day(t.date)}  ${Keys.display(t).slice(0, 22)}  ${money(t.amount, true)}`).join('\n')}${hits.length > 6 ? '\n…' : ''}`}</div>
      </div>
      <div class="btns">{p.existing && <button onClick={() => p.close('delete')}>{T('Delete')}</button>}<span class="sp" /><button onClick={() => p.close()}>{T('Cancel')}</button>
        <button id="dlg-ok" onClick={() => { if (Patterns.error(pat)) return; p.close({ p: pat.trim(), sign }) }}>{T('Save')}</button></div>
    </>
  )
}

/** what is wrong with a pattern, in the user's language (the browser's message is English) */
function patternError(err: string): string {
  if (err === 'empty') return T('Please enter a pattern.')
  const hint = /unterminated group|unterminated parenthetical|missing \)/i.test(err) ? T('a “(” is not closed')
    : /unmatched|parenthes/i.test(err) ? T('a “)” without “(”')
    : /nothing to repeat/i.test(err) ? T('nothing before “*”, “+” or “?”')
    : /character class|missing \]/i.test(err) ? T('a “[” is not closed')
    : /at end of pattern/i.test(err) ? T('“\\” at the end')
    : null
  return hint ? T`Invalid pattern: ${hint}` : T('Invalid pattern')
}

export async function textRulesDialog() {
  const s = A.s; if (!s) return
  const rules = s.cat.patterns
  if (!rules.length) return message(T('Text rules'), T('No text rules yet. Change a booking\'s category and choose “All similar bookings” to create one.'))
  const items = rules.map((r) => { const n = s.txs.filter((t) => patternMatches(r, t)).length; return T`“${r.pattern}”\n→ ${Categories.name(r.category)} · ${r.sign === -1 ? T('payments') : r.sign === 1 ? T('incoming') : T('both')} · ${n} booking${n === 1 ? '' : 's'}` })
  const i = await choose(T('Text rules (first match wins)'), items)
  if (i !== undefined) await patternDialog(s, rules[i].category, null, rules[i])
}

// ---------------------------------------------------------------- budgets
export async function carrySettings(s: State) {
  const kinds: BudgetKind[] = ['OVERRUNS', 'OFF', 'BOTH']
  const cur = Carry.mode(s.settings)
  const i = await choose(T('Budgets without their own kind'), kinds.map((m) => (m === cur ? '● ' : '○ ') + TR(KIND_LABEL[m])), {
    text: T('Each budget can have its own kind: open it and tap “Kind”. This is for all budgets that have none.') })
  if (i === undefined) return
  await write(async () => { await A.store.setSetting(Carry.MODE, kinds[i]); await A.store.setSetting(Carry.SPREAD, null) })
}

export async function takeOverBudgets(s: State) {
  const sugg = suggestBudgets(s.fc.today, s.data.txs, s.recs, new Set(s.fc.accounts.map((a) => a.id)), s.cat.of, 3, s.treat.of, (t) => s.fc.countedPart.get(t.id) ?? t.amount)
  if (!Object.keys(sugg).length) return message(T('Budgets'), T('Not enough data: the last three complete months are needed.'))
  const lines = Object.entries(sugg).sort((a, b) => b[1] - a[1]).map(([c, v]) => `${Categories.name(c)}   ${money(v)}` + (s.data.budgets[c] !== undefined ? T` (now ${money(s.data.budgets[c])})` : '')).join('\n')
  const r = await showDialog<string>((close) => <Dialog title={T('Average spending per month')} buttons={<><button onClick={() => close(undefined)}>{T('Cancel')}</button><button id="budget-replace" onClick={() => close('replace')}>{T('Replace all')}</button><button id="budget-add" onClick={() => close('add')}>{T('Add missing')}</button></>}>
    {T`Last 3 complete months, recurring payments included (without transfers). Categories with only recurring payments (rent, insurance …) get no budget here; set one by hand if you want.\n\n${lines}`}</Dialog>)
  if (r === 'add') await write(async () => { for (const [c, v] of Object.entries(sugg)) if (!(c in s.data.budgets)) await A.store.setBudget(c, v) })
  if (r === 'replace') await write(async () => { for (const [c, v] of Object.entries(sugg)) await A.store.setBudget(c, v) })
}

export async function addBudget(s: State) {
  const cats = Categories.all.filter((c) => !notSpending.has(c.id) && !(c.id in s.data.budgets))
  const i = await choose(T('Budget for …'), cats.map((c) => Categories.name(c.id) + (s.avg[c.id] !== undefined ? `   (Ø ${money(s.avg[c.id])})` : '')))
  if (i !== undefined) await budgetDialog(s, cats[i].id)
}

/** create / change / delete the budget of [cat]: suggestions (average, this cycle), custom amount, slider, −/+ 10 % */
export async function budgetDialog(s: State, cat: string) {
  const avg = s.avg[cat] ?? null
  const cur = (s.fc.spendByCategory.get(cat) ?? 0) > 0 ? s.fc.spendByCategory.get(cat)! : null
  const existing = s.data.budgets[cat] ?? null
  const rec = recurringMonthly(cat, s.recs, s.fc.today)
  const r = await showDialog<{ v: number } | 'delete' | 'bookings'>((close) => <BudgetBody cat={cat} avg={avg} cur={cur} existing={existing} rec={rec} close={close} />)
  if (!r) return
  if (r === 'delete') return write(() => A.store.setBudget(cat, null))
  if (r === 'bookings') return showTx(cat, s.fc.start, s.fc.end, T('This cycle'))
  const v = r.v
  if (v < rec) {
    const i = await choose(T('Budget below the recurring payments'), [T`Set ${money(v)}`, T`Use ${money(rec)}`], { text: T`${Categories.name(cat)} has ${money(rec)} / month in confirmed recurring payments. A budget of ${money(v)} will be exceeded every cycle.` })
    if (i === undefined) return
    return write(() => A.store.setBudget(cat, i === 0 ? v : rec))
  }
  await write(() => A.store.setBudget(cat, v))
}
function BudgetBody(p: { cat: string; avg: number | null; cur: number | null; existing: number | null; rec: number; close: (v?: any) => void }) {
  const initial = p.existing ?? (p.avg !== null ? Math.ceil(p.avg / 1000) * 1000 : null)
  const [txt, setTxt] = useState(initial !== null ? eurosInput(initial) : '')
  const val = (() => { const c = Text.cents(txt); return c === null ? null : abs(c) })()
  const top = Math.max(p.avg ?? 0, p.cur ?? 0, p.existing ?? 0, p.rec, 30000)
  const max = Math.max(Math.ceil((top * 3) / 2 / 5000) * 5000, val !== null ? Math.ceil((val * 5) / 4 / 5000) * 5000 : 0)
  const set = (c: number) => setTxt(eurosInput(c))
  return (
    <>
      <h3>{Categories.name(p.cat)}</h3>
      <div class="body plain">
        <div class="sub big" style="white-space:pre-wrap">{T`Average: ${p.avg !== null ? money(p.avg) + T(' / month') : '–'}\nThis cycle so far: ${money(p.cur ?? 0)}${p.rec > 0 ? T`\nRecurring payments: ${money(p.rec)} / month` : ''}${p.existing !== null ? T`\nCurrent budget: ${money(p.existing)}` : ''}`}</div>
        <Chips wrap>{p.avg !== null && <Chip onClick={() => set(p.avg!)}>Ø {money(p.avg)}</Chip>}{p.cur !== null && <Chip onClick={() => set(p.cur!)}>{T`This cycle ${money(p.cur)}`}</Chip>}</Chips>
        <input class="slider" id="budget-slider" type="range" min="0" max={max} step={max > 200000 ? 1000 : 500} value={val ?? 0} onInput={(e) => set(+(e.target as HTMLInputElement).value)} />
        <div class="sub">{p.rec > 0 && T`recurring ${money(p.rec)} · `}{p.avg !== null && `Ø ${money(p.avg)} · `}{p.cur !== null && T`now ${money(p.cur)}`}</div>
        <input id="budget-amount" type="text" inputMode="decimal" placeholder={T('Amount per cycle, e.g. 250')} value={txt} onInput={(e) => setTxt((e.target as HTMLInputElement).value)} />
        <Chips><Chip onClick={() => { const b = val ?? p.avg; if (b !== null) set(Math.round(b * 0.9)) }}>−10 %</Chip><Chip onClick={() => { const b = val ?? p.avg; if (b !== null) set(Math.round(b * 1.1)) }}>+10 %</Chip></Chips>
      </div>
      <div class="btns">{p.existing !== null ? <button onClick={() => p.close('delete')}>{T('Delete')}</button> : <button onClick={() => p.close('bookings')}>{T('Bookings')}</button>}<span class="sp" />
        <button onClick={() => p.close()}>{T('Cancel')}</button><button id="dlg-ok" onClick={() => { if (!val) { message(T('Budget'), T('Please enter an amount like 250.')); return } p.close({ v: val }) }}>{T('Save')}</button></div>
    </>
  )
}

// ---------------------------------------------------------------- plans
export function planIcon(p: Planned) { return isRefund(p) ? '↺ ' : p.saveUp ? '🐷 ' : '📅 ' }

export function planStatusText(ps: PlanState, today: D): string {
  const p = ps.plan
  const received = ps.txs.reduce((a, t) => a + t.amount, 0)
  const st = ps.plan.closed !== null && !ps.plan.done ? 'closed short' : ps.plan.done ? 'done' : (p.matched.length > 0 && abs(received) * 100 < abs(p.amount) * 95) ? 'partly received' : ps.txs.length > 0 ? 'matched' : p.date < today ? 'overdue' : 'open'
  switch (st) {
    case 'closed short': return T`closed · ${money(abs(received))} of ${money(abs(p.amount))} came`
    case 'done': return T('done')
    case 'partly received': return T`${money(abs(received))} of ${money(abs(p.amount))} ${isRefund(p) || p.amount > 0 ? T('received') : T('booked')} · ${money(abs(psRemaining(ps)))} open`
    case 'matched': return ps.txs.length === 1 ? T`booked ${date(ps.txs[0].date)} · ${money(ps.txs[0].amount, true)}` : T`${ps.txs.length} bookings · ${money(received, true)}`
    case 'overdue': return isRefund(p) ? T`expected back by ${date(p.date)} — overdue` : T`overdue since ${date(p.date)} — not in the data yet`
    default: return isRefund(p) ? T`expected back by ${date(p.date)}` : T`due ${date(p.date)}`
  }
}

/** form to create or edit a planned payment / expected income */
export async function planForm(existing: Planned | null) {
  const s = A.s; if (!s) return
  const accs = s.data.accounts.filter((a) => a.currency === 'EUR')
  const r = await form(existing ? T('Edit plan') : T('Plan a payment'), [
    { key: 'name', label: T('What, e.g. Bike'), value: existing?.name ?? '' },
    { key: 'amount', label: T('Amount (€)'), type: 'number', value: existing ? eurosInput(abs(existing.amount)) : '' },
    { key: 'kind', label: T('Kind'), type: 'select', value: (existing?.amount ?? -1) > 0 ? 'in' : 'out', options: [['out', T('Payment')], ['in', T('Expected income')]] },
    { key: 'date', label: T('Due on'), type: 'date', value: existing?.date ?? plusMonths(s.today, 1) },
    { key: 'cat', label: T('Category'), type: 'select', value: existing?.category ?? OTHER, options: catOptions() },
    { key: 'acc', label: T('Expected on account'), type: 'select', value: existing?.account ?? '', options: [['', T('Any account')], ...accs.map((a) => [a.id, accountLabel(a)] as [string, string])] },
    { key: 'save', label: T('Save up for it (set aside a share every day until the date) — payments only'), type: 'checkbox', value: existing?.saveUp ?? false },
    { key: 'aside', label: T('Put the money aside when it arrives (gift, bonus …) — income only, see Set aside'), type: 'checkbox', value: existing?.setAside ?? false },
    { key: 'hint', label: T('Shop / name in the booking (optional, for matching)'), value: existing?.hint ?? '' },
  ], { ok: T('Save'), text: T('It counts in the Spielraum of the cycle it is due in, until a booking with a similar amount around the date is found. Saving up spreads it over the time until the date instead; the purchase is then paid from the savings. Money set aside on arrival never raises the Spielraum.'),
    validate: (v) => needs(v, { name: 'text', amount: 'amount' }) })
  if (!r || !('name' in r)) return
  const a = abs(Text.cents(r.amount as string)!)
  const income = r.kind === 'in'
  const d = (r.date as string) || plusMonths(s.today, 1)
  const base: Planned = existing ?? planned({ id: `p${Date.now()}`, name: '', amount: 0, date: d, start: appToday() < d ? appToday() : d })
  const p: Planned = { ...base, name: (r.name as string).trim(), amount: income ? a : -a, date: d, saveUp: !!r.save && !income, setAside: !!r.aside && income, hint: (r.hint as string).trim(), category: r.cat as string, account: r.acc as string }
  await write(() => A.store.savePlan(p))
}

/** a payment with money expected back (all or part): deposit, returned goods, friends paying their share */
export async function expectBackForm(s: State, t: Tx, existing: Planned | null) {
  const r = await form(T('Expect money back'), [
    { key: 'amount', label: T('Amount expected back (€)'), type: 'number', value: eurosInput(existing?.amount ?? abs(t.amount)) },
    { key: 'date', label: T('Expected by'), type: 'date', value: existing?.date ?? plusMonths(t.date, 1) },
    { key: 'hint', label: T('From whom / name in the booking (optional)'), value: existing?.hint ?? '' },
  ], { ok: T('Save'), text: T`${Keys.display(t)} · ${money(t.amount, true)} on ${date(t.date)}\n\nThe part you get back stays out of the Spielraum, and so does the money when it comes. The rest counts as spending. Money that comes back is matched automatically when one booking fits (±15 %); several bookings can be matched by hand. If less comes back, close it: the missing part then counts.`,
    validate: (v) => (!Text.cents(v.amount as string) ? T('Please enter the amount you expect back.') : null) })
  if (!r || !('amount' in r)) return
  const a = Math.min(abs(Text.cents(r.amount as string)!), abs(t.amount))
  const base = existing ?? planned({ id: `rf:${t.id}`, name: T`Back: ${Keys.display(t)}`, amount: a, date: r.date as string, start: t.date, origin: t.id, category: s.cat.of(t) })
  await write(() => A.store.savePlan({ ...base, amount: a, date: (r.date as string) || base.date, hint: (r.hint as string).trim() }))
}

// ---------------------------------------------------------------- assets
export async function updateAsset(a: Asset) {
  const v = await askAmount(T`${a.name} today`, a.value, T('Current value, e.g. from the broker\'s app.'))
  if (typeof v === 'number') await write(() => A.store.saveAsset({ ...a, value: v, asOf: appToday() }))
}
// ---------------------------------------------------------------- reminders
/** the number field of a reminder: its current days ("0" = off) */
const daysValue = (s: State, key: string, def: number) => String(remindDays(s.settings, key, def) ?? 0)
const daysValid = (v: Record<string, string | boolean>) =>
  Object.values(v).some((x) => typeof x === 'string' && !/^\s*\d{1,3}\s*$/.test(x)) ? T('Please enter whole days (0–999).') : null
async function saveDays(entries: [string, string, number][]) {
  await write(async () => {
    for (const [key, raw, def] of entries) { const n = parseInt(raw, 10); await A.store.setSetting(key, n === def ? null : String(n)) }
  })
}

export async function remindersDialog() {
  const s = A.s; if (!s) return
  const items: [string, string, number][] = []
  for (const src of s.fc.sources) items.push([RemindKey.source(src.id), T`⤓ ${src.name}: bank data older than … days`, DEFAULT_DAYS.source])
  for (const a of s.data.assets) items.push([RemindKey.asset(a.id), T`📈 ${a.name}: value older than … days`, DEFAULT_DAYS.asset])
  items.push([RemindKey.backup, T('🔒 Backup older than … days'), DEFAULT_DAYS.backup])
  const r = await form(T('Reminders'), items.map(([key, label, def], i) => ({ key: 'f' + i, label, type: 'number' as const, value: daysValue(s, key, def) })), {
    text: T('When something is older than this, a reminder shows at the top of the overview. 0 = no reminder.'), validate: daysValid })
  if (!r || 'neutral' in r) return
  await saveDays(items.map(([key, , def], i) => [key, r['f' + i] as string, def]))
}

async function assetReminder(a: Asset) {
  const s = A.s; if (!s) return
  const key = RemindKey.asset(a.id)
  const r = await form(T`Reminder: ${a.name}`, [{ key: 'd', label: T('Remind me when the value is older than … days'), type: 'number', value: daysValue(s, key, DEFAULT_DAYS.asset) }], {
    text: T('A reminder shows at the top of the overview. 0 = no reminder.'), validate: daysValid })
  if (!r || 'neutral' in r) return
  await saveDays([[key, r.d as string, DEFAULT_DAYS.asset]])
}

export async function assetOptions(a: Asset) {
  const s = A.s
  const d = s ? assetDays(s, a) : DEFAULT_DAYS.asset
  const i = await choose(a.name, [T('Update value (today)…'), T('Edit…'), d === null ? T('Reminder: off…') : T`Reminder: after ${d} days…`, T('Delete')])
  if (i === 0) await updateAsset(a)
  else if (i === 1) await assetForm(a)
  else if (i === 2) await assetReminder(a)
  else if (i === 3 && await confirmDialog(T`Delete ${a.name}?`, T('Its value history is deleted too.'), T('Delete'), true)) await write(() => A.store.deleteAsset(a.id))
}
export async function assetForm(existing: Asset | null) {
  const kinds = Object.keys(ASSET_LABEL) as AssetKind[]
  const r = await form(existing ? T`Edit ${existing.name}` : T('Add investment or savings'), [
    { key: 'name', label: T('Name, e.g. Scalable portfolio'), value: existing?.name ?? '' },
    { key: 'value', label: T('Current value (€), e.g. 8400'), type: 'number', value: existing ? eurosInput(existing.value) : '' },
    { key: 'kind', label: T('Available …'), type: 'select', value: existing?.kind ?? 'SECURITIES', options: kinds.map((k) => [k, T`${TR(ASSET_LABEL[k])} — ${TR(ASSET_HINT[k])}`]) },
    { key: 'note', label: T('Note (optional), e.g. Tagesgeld 2.5 %'), value: existing?.note ?? '' },
  ], { ok: T('Save'), validate: (v) => needs(v, { name: 'text', value: 'amount' }) })
  if (!r || !('name' in r)) return
  const v = Text.cents(r.value as string)!
  const changed = !existing || existing.value !== v
  await write(() => A.store.saveAsset({ id: existing?.id ?? `a${Date.now()}`, name: (r.name as string).trim(), kind: r.kind as AssetKind, value: v, asOf: changed ? appToday() : existing!.asOf, note: (r.note as string).trim() }))
}

// ---------------------------------------------------------------- AI review, links
const linkFormat = () => (lang === 'de' ? LINK_FORMAT_DE : LINK_FORMAT)
export async function shareForAi(s: State) {
  const items = reviewItems(s.txs, s.cat.of)
  if (!items.length) return message(T('Review'), T('Nothing in “Other”.'))
  const [text, n] = exportReview(items, Categories.all, lang === 'de')
  const r = await showDialog<string>((close) => <Dialog title={T('Categorise with an AI')} plain buttons={<><button onClick={() => close(undefined)}>{T('Close')}</button><button id="ai-copy" onClick={() => close('copy')}>{T('Copy text')}</button></>}>
    <div class="sub big">{T`Shares ${n < items.length ? T`the ${n} largest of ${items.length}` : T`all ${n}`} counterparties in “Other” as text: names, short purposes (without IBANs and reference numbers) and amounts, plus the answer format. Paste it into your AI app (e.g. Claude or Gemini). Then copy its answer and use “Import AI answer”.`}</div>
    <textarea readOnly style="margin-top:8px;min-height:140px;font-size:12px" value={text} /></Dialog>)
  if (r === 'copy') { try { await navigator.clipboard.writeText(text); toast(T('Copied')) } catch { toast(T('Copy failed — select the text and copy it by hand')) } }
}
export async function importAiAnswer(prefill?: string) {
  let text = prefill
  if (text === undefined) {
    const r = await form(T('Import AI answer'), [{ key: 't', label: T('Paste the AI\'s answer (JSON) here'), type: 'area' }], { ok: T('Check'), neutral: T('Paste') })
    if (!r) return
    if ('neutral' in r) { try { text = await navigator.clipboard.readText() } catch { return message(T('Paste'), T('The clipboard could not be read — paste the text into the field instead.')) } }
    else text = r.t as string
  }
  const s = A.s; if (!s) return
  const items = new Map(reviewItems(s.txs, s.cat.of).map((i) => [i.id, i]))
  let ans
  try { ans = parseReview(text!, items, new Set(Categories.all.map((c) => c.id))) } catch (e) { return message(T('Import AI answer'), T`The answer could not be read: ${TR((e as Error).message)}`) }
  if (!Object.keys(ans.assignments).length) return message(T('Import AI answer'), T('No usable assignments.') + ans.problems.slice(0, 5).map((p) => '\n' + TR(p)).join(''))
  const byKey = new Map([...items.values()].map((i) => [i.key, i]))
  const newNames = new Map(ans.newCategories.map((c) => [c.id, `${c.icon} ${c.name}`]))
  const entries = Object.entries(ans.assignments)
  const lines = entries.slice(0, 40).map(([k, c]) => `${byKey.get(k)?.name.slice(0, 28) ?? k} → ${newNames.get(c) ?? Categories.name(c)}`).join('\n')
  const msg = (ans.newCategories.length ? T`New categories: ${ans.newCategories.map((c) => `${c.icon} ${c.name}`).join(', ')}\n\n` : '') + lines + (entries.length > 40 ? T`\n… and ${entries.length - 40} more` : '') +
    (ans.problems.length ? T('\n\nSkipped: ') + ans.problems.slice(0, 5).map(TR).join('; ') : '') + T('\n\nEach applies to all bookings of that counterparty, also future ones.')
  if (!(await confirmDialog(T`Apply ${entries.length} categories?`, msg, T('Apply')))) return
  await write(async () => {
    for (const c of ans.newCategories) await A.store.setSetting(`cat:${c.id}`, `${c.icon}|${c.name}`)
    for (const [k, c] of entries) await A.store.setRule(k, c)
  })
}

export async function linksHelp() {
  const r = await showDialog<string>((close) => <Dialog title={T('Links for AI assistants')} buttons={<><button onClick={() => close(undefined)}>{T('Close')}</button><button onClick={() => close('copy')}>{T('Copy format')}</button></>}>
    {T('Give this description to your AI assistant:\n\n') + linkFormat() + T('\n\nOpen such a link in this app (the address bar of the installed app, or paste text with links via ⋮ → Add from a link), and you always see what will be added first. In the PWA the links look like https://<this site>/#add=spielraum%3A%2F%2Fplan%3F… — or use the “spielraum://” text as it is.')}</Dialog>)
  if (r === 'copy') { try { await navigator.clipboard.writeText(linkFormat()); toast(T('Copied')) } catch { /* ignore */ } }
}
export async function pasteLinks() {
  const r = await form(T('Add from a link'), [{ key: 't', label: T('Paste text with spielraum:// links'), type: 'area' }], { ok: T('Check') })
  if (r && 't' in r) await confirmLinks(r.t as string)
}
/** entries from spielraum:// links: shown first, added only after "Add" */
export async function confirmLinks(text: string) {
  const s = A.s; if (!s) return
  const r = parseLinks(text, appToday(), s.data.accounts)
  const msg = r.actions.map((a) => '• ' + TR(a.summary)).join('\n') + (r.warnings.length ? '\n\n' + r.warnings.map(TR).join('\n') : '') + (r.errors.length ? T('\n\nNot added:\n') + r.errors.map(TR).join('\n') : '')
  if (!r.actions.length) return message(T('Spielraum link'), T('Nothing to add.\n\n') + msg.trim())
  const profiles = Profiles.list()
  if (!(await confirmDialog(profiles.length > 1 ? T`Add to “${profileLabel(Profiles.active())}”?` : T('Add from the link?'), msg.trim(), r.actions.length === 1 ? T('Add') : T`Add all ${r.actions.length}`))) return
  await write(async () => {
    for (const a of r.actions) {
      if (a.kind === 'plan') await A.store.savePlan(a.plan)
      else { if (a.tx.account === CASH && !(await A.store.load()).accounts.some((x) => x.id === CASH)) await A.store.saveAccount(cashAccount()); await A.store.addManualTx(a.tx) }
    }
  })
}

// ---------------------------------------------------------------- recurring bookings
export async function linkToRecurring(s: State, t: Tx) {
  const sign = t.amount < 0 ? -1 : 1
  if (!s.recs.some((r) => r.status !== 'REJECTED' && r.sign === sign)) return message(T('Recurring payments'), (sign < 0 ? T`There are no recurring payments yet.` : T`There are no recurring incomes yet.`))
  open({ t: 'linkRec', txId: t.id })
}
export async function moveBookings(s: State, from: RecItem, l: Tx[]) {
  const cands = s.recs.filter((r) => r.id !== from.id && r.status !== 'REJECTED' && r.sign === from.sign).sort((a, b) => (a.name.toLowerCase() < b.name.toLowerCase() ? -1 : 1))
  if (!cands.length) return message(T('Move'), T('There is no other recurring payment in this direction. Use “New recurring payment from them…”.'))
  const i = await choose(T`Move ${l.length} booking${l.length === 1 ? '' : 's'} to …`, cands.map((r) => `${r.name} · ${money(effAmount(r), true)} ${TR(period(r.period).label)}`))
  if (i === undefined) return
  A.recSel = null
  await write(async () => { for (const t of l) await A.store.setSetting(`rlink:${t.id}`, cands[i].id) })
}
export async function newRecFrom(s: State, l: Tx[]) {
  const sorted = l.slice().sort((a, b) => (a.date < b.date ? -1 : 1))
  const last = sorted[sorted.length - 1]
  const guess = sorted.length >= 2 ? series(sorted, s.cat.of) : null
  let per: PeriodName | undefined
  if (guess) {
    const i = await choose(T('New recurring payment'), [TR(guess.label), T('Other period…')], { text: T`${l.length} bookings, ${TR(guess.label)}. Use this period?` })
    if (i === undefined) return
    per = i === 0 ? guess.name : await pickPeriod()
  } else per = await pickPeriod()
  if (!per) return
  const pd = period(per)
  const a = await askAmount(`${Keys.display(last)} · ${TR(pd.label)}`, abs(last.amount), T`Expected amount (next date ≈ ${date(stepPeriod(pd, last.date, 1))}).`)
  if (typeof a !== 'number') return
  const nr = fromBooking(last, per, abs(a), s.cat.of(last))
  A.recSel = null
  await write(async () => { await A.store.addRec(nr); for (const t of l) await A.store.setSetting(`rlink:${t.id}`, nr.id) })
}

// ---------------------------------------------------------------- automatic backup into a folder
const profilePrefix = () => { const p = activeProfile(); return p.id === MAIN ? 'spielraum-backup' : T`spielraum-${Text.squash(p.name, 20)}-backup` }

/** a backup into the chosen folder, at most once a day (after an import, and when the app starts) */
export async function autoBackup(force = false): Promise<boolean> {
  const s = A.s; if (!s || activeProfile().demo) return false
  const pw = s.settings[K.BACKUP_PW]; if (!pw) return false
  if (!force && s.settings[K.LAST_AUTO_BACKUP] === appToday()) return false
  const h = await AB.folder()
  if ((await AB.permission(h)) !== 'granted') return false
  try {
    const { bytes } = await makeBackup(pw)
    await AB.writeBackup(h!, profilePrefix(), appToday(), bytes)
    await A.store.setSetting(K.LAST_AUTO_BACKUP, appToday()); await A.store.setSetting(K.LAST_BACKUP, appToday())
    A.s = { ...s, settings: { ...s.settings, [K.LAST_AUTO_BACKUP]: appToday(), [K.LAST_BACKUP]: appToday() } }; notify()
    return true
  } catch (e) { console.warn('auto backup failed', e); return false }
}

export async function backupFolderDialog() {
  const s = A.s; if (!s) return
  if (!AB.supported()) return message(T('Backup folder'), T('This browser cannot write into a folder of your choice (Chrome and Edge can). Use ⋮ → Back up data to download a backup file.'))
  let h = await AB.folder()
  const perm = await AB.permission(h)
  const choice = await choose(T('Automatic backup into a folder'), [h ? T`Folder: ${h.name} (${perm === 'granted' ? T('allowed') : T('needs your permission')})` : T('Choose a folder…'), ...(h ? [T('Back up now'), T('Stop using this folder')] : [])],
    { text: T('The app saves an encrypted backup into this folder once a day (after an import and when it starts), and keeps the last 10 days. Put the folder in a synced place (e.g. a cloud drive) to have an off-device copy. Needs a backup password (⋮ → Back up data).') })
  if (choice === undefined) return
  if (choice === 0) {
    if (!h || perm !== 'granted') {
      h = (h && (await AB.permission(h, true)) === 'granted') ? h : await AB.chooseFolder()
      if (!h) return
    } else { h = await AB.chooseFolder() ?? h }
  }
  if (!s.settings[K.BACKUP_PW]) { if (!(await askNewPassword())) return }
  if (choice === 2) { await AB.forgetFolder(); toast(T('Folder forgotten')); notify(); return }
  if (activeProfile().demo) { toast(T('There are no automatic backups in the demo profile.')); return }
  const ok = await autoBackup(true)
  toast(ok ? T`Backup saved in ${h!.name}` : T('Backup could not be written'))
}

/** to-do chip when the folder needs permission again */
export async function backupFolderTodo(): Promise<[string, () => void] | null> {
  const h = await AB.folder()
  if (!h) return null
  if ((await AB.permission(h)) === 'granted') return null
  return [T('🔒 Allow the backup folder'), async () => { if ((await AB.permission(h, true)) === 'granted') { await autoBackup(true); toast(T('Backup saved')) } }]
}

// ---------------------------------------------------------------- menu
export async function deleteAllData() { if (await confirmDialog(T('Delete all data?'), T('All imported transactions, accounts, budgets, plans and decisions are deleted from this device. Settings and the backup password stay.'), T('Delete'), true)) await write(() => A.store.wipe()) }

/** language: the browser's, or chosen (stored on this device); the page reloads to apply it */
export async function languageDialog() {
  const cur = langPref()
  const auto = browserLang() === 'de' ? T('Deutsch') : T('English')
  const opts: LangPref[] = ['auto', 'de', 'en']
  const labels = [T`Automatic (browser: ${auto})`, T('Deutsch'), T('English')].map((l, i) => (opts[i] === cur ? '● ' : '○ ') + l)
  const i = await choose(T('Language'), labels)
  if (i === undefined || opts[i] === cur) return
  setLangPref(opts[i])
  notify()
}

declare const __APP_VERSION__: string
export async function about() {
  const full = typeof __APP_VERSION__ !== 'undefined' ? __APP_VERSION__ : '?'
  const v = full.split(' · ')[0]
  const persisted = (await navigator.storage?.persisted?.().catch(() => false)) ? T('yes') : T('not (yet) — install the app to your home screen / desktop to keep it safe')
  let usage = ''
  try { const e = await navigator.storage.estimate(); usage = T`\nStorage used: ${num((e.usage ?? 0) / 1048576, 1)} MB of ${num((e.quota ?? 0) / 1048576)} MB` } catch { /* ignore */ }
  await message(T`Spielraum ${v} (web)`, T`Version ${full}\n\n` + T`Tracks your fixed costs and shows how much you can still spend in this cycle.\n\nAll data stays in this browser (IndexedDB on this device). Nothing is sent anywhere: the app has no server. Data comes only from bank exports you import (Volksbank CSV, Revolut CSV, Trade Republic CSV, CAMT XML).\n\nStorage is protected from automatic clean-up: ${persisted}.${usage}\n\nBackups: ⋮ → Back up data (password-protected ZIP, the same format as the Android app). Make one regularly — a browser can lose its data (cleared site data, a lost device).` + T('\n\nSync between devices (⋮ → Sync, off unless you turn it on): the encrypted backup file on your own WebDAV server.'))
}

// ---------------------------------------------------------------- set aside & deficit: see reserve.tsx
export { ReserveOverview, reserveTodo, PlanMoneyRow } from './reserve'
export type { VNode }


// ---------------------------------------------------------------- pots with goals (core/pots.ts)

/** add or change a goal of the pot [cat] */
export async function goalForm(cat: string, existing: Goal | null) {
  const r = await form(existing ? T`Goal: ${existing.name}` : T('New goal'), [
    { key: 'name', label: T('What, e.g. Holiday'), value: existing?.name ?? '', required: true },
    { key: 'amount', label: T('Amount (€)'), type: 'number', value: existing ? eurosInput(existing.amount) : '', placeholder: '2000' },
    { key: 'date', label: T('When'), type: 'date', value: existing?.date ?? '', required: true },
    { key: 'from', label: T('Bookings of further categories from (optional)'), type: 'date', value: existing?.from ?? '' },
    { key: 'to', label: T('… until (optional)'), type: 'date', value: existing?.to ?? '' },
  ], { ok: T('Save'), text: T('A goal is spending the pot saves up for. Spielraum shows whether the deposit is enough by then. Further categories (e.g. eating out on holiday) can be added after saving; their bookings in the period above (default: the month of the goal) are paid from the pot.'),
    validate: (v) => needs(v, { amount: 'amount' }) ?? ((v.from as string) && (v.to as string) && (v.to as string) < (v.from as string) ? { to: T('Before the start.') } : null) })
  if (!r || 'neutral' in r) return
  const g: Goal = { id: existing?.id ?? 'g' + Date.now().toString(36), cat, name: (r.name as string).trim(), amount: Math.abs(Text.cents(r.amount as string)!), date: r.date as string,
    cats: existing?.cats ?? [], from: (r.from as string) || null, to: (r.to as string) || null }
  await write(() => A.store.setSetting(goalKey(g), goalValue(g)))
}

export async function goalOptions(g: Goal) {
  const names = g.cats.map((c) => Categories.name(c)).join(', ')
  const i = await choose(g.name, [T('Edit…'), names ? T`Further categories: ${names}…` : T('＋ Further categories…'), T('Delete')])
  if (i === 0) await goalForm(g.cat, g)
  else if (i === 1) await goalCategories(g)
  else if (i === 2 && await confirmDialog(T`Delete the goal ${g.name}?`, T('The pot and its money stay.'), T('Delete'), true)) await write(() => A.store.setSetting(goalKey(g), null))
}

/** choose the further categories of a goal (tap to switch one on or off) */
async function goalCategories(g: Goal) {
  let cats = [...g.cats]
  const all = Categories.all.filter((c) => !notSpending.has(c.id) && c.id !== g.cat)
  for (;;) {
    const i = await choose(T`Further categories of ${g.name}`, all.map((c) => (cats.includes(c.id) ? '● ' : '○ ') + Categories.name(c.id)), {
      text: T('Their bookings in the goal’s period are paid from the pot. Tap to switch on or off.'), neutral: T('Done') })
    if (i === undefined || i === -1) break
    const id = all[i].id
    cats = cats.includes(id) ? cats.filter((c) => c !== id) : [...cats, id]
  }
  if (cats.join() !== g.cats.join()) await write(() => A.store.setSetting(goalKey(g), goalValue({ ...g, cats })))
}

/** a new pot for a purpose: its own category, a deposit per cycle and a goal */
export async function newPotDialog() {
  const s = A.s; if (!s) return
  const r = await form(T('New savings pot'), [
    { key: 'name', label: T('What, e.g. Holiday'), required: true },
    { key: 'amount', label: T('Goal (€), e.g. 2000'), type: 'number', placeholder: '2000' },
    { key: 'date', label: T('When'), type: 'date', required: true },
  ], { ok: T('Create'), text: T('A pot with its own category. Each cycle a deposit goes in (you can change it); Spielraum shows whether it is enough for the goal. Book the spending into its category, or let it take further categories in the goal’s period.'),
    validate: (v) => needs(v, { amount: 'amount' }) ?? ((v.date as string) <= s.fc.today ? { date: T('Please choose a day in the future.') } : null) })
  if (!r || 'neutral' in r) return
  const name = (r.name as string).trim(), amount = Math.abs(Text.cents(r.amount as string)!)
  const id = Categories.newId(name)
  const k = Math.max(1, cyclesUntil(s.fc.cycle.start, r.date as string) + 1)
  const g: Goal = { id: 'g1', cat: id, name, amount, date: r.date as string, cats: [], from: null, to: null }
  await write(async () => {
    await A.store.setSetting('cat:' + id, '🏦|' + name)
    await A.store.setBudget(id, Math.ceil(amount / k / 100) * 100)
    await A.store.setSetting(Carry.PER_CATEGORY + id, 'BOTH')
    // a new pot starts empty: the cycle that just ended carries nothing into it
    if (s.prevStarts[0]) await A.store.setSetting(Carry.key(id, s.prevStarts[0]), Carry.value(0, 0))
    await A.store.setSetting(goalKey(g), goalValue(g))
  })
  open({ t: 'budget', cat: id })
}

/** end a pot whose goals are over: the budget goes, what is left returns to the Spielraum */
export async function endPot(s: State, cat: string, left: number) {
  if (!(await confirmDialog(T`End the pot ${Categories.name(cat)}?`, left > 0 ? T`${money(left)} are left: they go back into the Spielraum of this cycle (like income). The bookings stay in their category.` : T('The bookings stay in their category.'), T('End the pot')))) return
  await write(async () => {
    await A.store.setBudget(cat, null)
    await A.store.setSetting(Carry.PER_CATEGORY + cat, null)
    for (const g of s.goals.filter((x) => x.cat === cat)) await A.store.setSetting(goalKey(g), null)
  })
  back()
}
