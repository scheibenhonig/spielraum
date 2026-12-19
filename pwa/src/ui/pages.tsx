import { t as T, tr as TR } from '../i18n'
import { type ComponentChildren } from 'preact'
import { useEffect, useState } from 'preact/hooks'
import { type D, daysBetween, minusDays, plusDays, plusMonths } from '../core/dates'
import { Categories, Keys, OTHER, notSpending } from '../core/categories'
import { Carry, CARRY_LABEL, type CarryMode, type BudgetKind, type CycleRow, KIND_LABEL, KIND_SHORT, budgetHistory, startPot } from '../core/carry'
import { goalsOver, planGoals } from '../core/pots'
import { History } from '../core/cycle'
import { type Bucket, stateCounted } from '../core/forecast'
import { CASH, isManual } from '../core/manual'
import { type RecItem, type Tx, TREAT_LABEL, TREAT_SHORT, effAmount, endsBefore, monthly, period, recGroup, recNextDate } from '../core/model'
import { type PlanState, candidates, isRefund, psOpen, psRemaining, psReceived, psShortfall, savedBy, savingIn, totalDays } from '../core/planned'
import { computeProjection, monthEnds, recurringMonthly } from '../core/projection'
import { RecState, UNLINKED, canSplit, keyMatches, matches } from '../core/recurring'
import { searchMatches, amountMatches } from '../core/search'
import { Text } from '../core/text'
import { assetKinds, wealthHistory, wealthSummary, ASSET_LABEL } from './wealthui'
import { isDue } from '../core/reminders'
import { type State, K, cycleText } from '../data/compute'
import { A, back, notify, open, goTab, write, replacePage } from './ctx'
import { Btn, BarChart, PotChart, type Bar, Card, Chip, Chips, Divider, LineChart, type Marker, Note, Progress, Row, Section, amountClass, choose, confirmDialog, form, message, toast } from './kit'
import { accountLabel, date, day, money, moneyShort, monthLong, monthName, monthShort } from './format'
import * as X from './actions'
import { DueRow } from './tabs1'

const abs = Math.abs

/** page frame: back arrow + title */
export function PageFrame(p: { title: string; children?: ComponentChildren }) {
  return (
    <div class="col">
      <div class="pagehead"><button class="back" aria-label={T('Back')} id="back" onClick={back}>←</button><h2>{p.title}</h2></div>
      {p.children}
    </div>
  )
}

export function Header(p: { title: string; amount: number; sub: string }) {
  return <Card><div class="sub big">{p.title}</div><div class={`big-amount mono ${amountClass(p.amount)}`}>{money(p.amount, true)}</div><div class="sub big">{p.sub}</div></Card>
}

export const ActionRow = (p: { label: string; sub?: string | null; color?: string; onClick: () => void }) =>
  <Row label={<span class={p.color ?? 'accent'}>{p.label}</span>} sub={p.sub ?? undefined} value="›" color={p.color ?? 'accent'} onClick={p.onClick} />

export function ChartCard(p: { title: string; pts: [D, number][]; color?: string; zero?: boolean; dots?: boolean; markers?: Marker[] }) {
  if (p.pts.length < 2) return null
  return <><Section>{p.title}</Section><Card><LineChart points={p.pts} color={p.color} zero={p.zero} dots={p.dots} markers={p.markers} /></Card></>
}

export function TxList(p: { s: State; title: string; txs: Tx[]; except?: string }) {
  const list = p.txs.filter((t) => t.id !== p.except)
  if (!list.length) return null
  return <><Section>{p.title} ({list.length})</Section><Card>
    {list.slice(0, 40).map((t) => <Row label={date(t.date)} value={money(t.amount, true)} color={amountClass(t.amount)}
      sub={[p.s.fc.countedPart.has(t.id) ? T`counts ${money(p.s.fc.countedPart.get(t.id)!, true)} (money back)` : '', p.s.accountName.get(t.account) ?? '', t.purpose.slice(0, 60)].filter(Boolean).join(' · ')} onClick={() => open({ t: 'booking', id: t.id })} />)}
    {list.length > 40 && <div class="sub">{T`… and ${list.length - 40} more`}</div>}</Card></>
}

/** a search field and a list of bookings that refills on every change */
export function SearchableTxList(p: { s: State; hint: string; empty: string; list: (q: string) => Tx[]; sub: (t: Tx) => string; onPick: (t: Tx) => void }) {
  const [q, setQ] = useState(A.pageQuery)
  const items = p.list(q.trim())
  return <>
    <div style="padding:6px 12px 4px"><input type="search" id="page-search" placeholder={p.hint} value={q} onInput={(e) => { const v = (e.target as HTMLInputElement).value; A.pageQuery = v; setQ(v) }} /></div>
    {items.length === 0 ? <div class="sub big" style="padding:8px 16px">{q.trim() === '' ? p.empty : T('Nothing found.')}</div> :
      <Card>{items.slice(0, 150).map((t) => <Row label={Keys.display(t)} value={money(t.amount, true)} color={amountClass(t.amount)} sub={p.sub(t)} onClick={() => p.onPick(t)} />)}
        {items.length > 150 && <div class="sub">{T`… and ${items.length - 150} more — search to narrow it down`}</div>}</Card>}
  </>
}

// ---------------------------------------------------------------- booking
export function BookingPage({ s, t }: { s: State; t: Tx }) {
  const name = Keys.display(t)
  const cat = s.cat.of(t)
  const how = t.categoryOverride !== null ? T('set by you for this booking') : s.cat.pattern(t) ? T`text rule “${s.cat.pattern(t)!.pattern}”` : Keys.group(t) in s.data.rules ? T`your rule for “${name}”` : T('automatic')
  const tr = s.treat.of(t)
  const rec = s.recs.find((r) => r.status !== 'REJECTED' && matches(t, r))
  const link = RecState.links[t.id]
  const ps = s.planOf.get(t.id)
  const same = s.txs.filter((x) => Keys.group(x) === Keys.group(t) && x.amount < 0 === t.amount < 0)
  const details: [string, string][] = [[T('Counterparty'), t.counterparty], ['IBAN', t.iban], [T('Type'), isManual(t) ? T('added by hand') : t.bookingText], [T('Purpose'), t.purpose], [T('Bank\'s category'), t.bankCategory], [T('Creditor ID'), t.creditorId], [T('Mandate'), t.mandateRef], [T('Currency'), t.currency !== 'EUR' ? t.currency : '']]
  const openMoney = s.fc.plans.filter((p) => psOpen(p) && p.plan.amount > 0)
  return (
    <PageFrame title={name}>
      <Header title={name} amount={t.amount} sub={`${date(t.date)} · ${s.accountName.get(t.account) ?? t.account}`} />
      <Card>
        <ActionRow label={Categories.name(cat)} sub={T`category · ${how} · tap to change`} color="" onClick={() => X.changeCategory(t)} />
        <ActionRow label={(tr === 'COUNT' ? '' : TREAT_SHORT[tr] + ' ') + TR(TREAT_LABEL[tr])} sub={T`${TR(s.treat.source(t))} · tap to change`} color={tr === 'COUNT' ? '' : 'accent'} onClick={() => X.treatDialog(s, t)} />
        {rec ? <>
          <ActionRow label={T`Recurring: ${rec.name}`} sub={`${TR(period(rec.period).label)} · ${rec.status === 'CONFIRMED' ? T('confirmed') : T('to review')}${link === rec.id ? ' · ' + T('added by you') : ''}`} onClick={() => open({ t: 'rec', id: rec.id })} />
          <ActionRow label={T`Not part of ${rec.name}`} sub={T('take this booking out of the recurring payment')} color="muted" onClick={() => write(() => A.store.setSetting(`rlink:${t.id}`, UNLINKED))} />
        </> : <>
          <ActionRow label={T('Make recurring…')} sub={T('a new recurring payment from this booking')} onClick={() => X.makeRecurring(s, t)} />
          <ActionRow label={T('＋ Add to a recurring payment…')} sub={link === UNLINKED ? T('taken out by you') : T('e.g. a booking that was not recognised')} onClick={() => X.linkToRecurring(s, t)} />
          {link === UNLINKED && <ActionRow label={T('Undo “not part of”')} color="muted" onClick={() => write(() => A.store.setSetting(`rlink:${t.id}`, null))} />}
        </>}
        {ps && ps.plan.origin === t.id ? <ActionRow label={T`↺ ${money(ps.plan.amount)} of ${money(abs(t.amount))} expected back`} sub={X.planStatusText(ps, s.fc.today)} onClick={() => open({ t: 'plan', id: ps.plan.id })} />
          : ps ? <ActionRow label={(isRefund(ps.plan) ? T('↺ Money back for: ') : T('📅 Planned: ')) + ps.plan.name} sub={X.planStatusText(ps, s.fc.today)} onClick={() => open({ t: 'plan', id: ps.plan.id })} />
          : t.amount < 0 ? <ActionRow label={T('Expect money back…')} sub={T('all or part: deposit, returned goods, friends paying their share')} onClick={() => X.expectBackForm(s, t, null)} />
          : openMoney.length > 0 ? <ActionRow label={T('This is money back / expected…')} sub={T`match it to ${openMoney.length === 1 ? openMoney[0].plan.name : T`one of ${openMoney.length} open entries`}`} onClick={async () => {
              const i = await choose(T('Money for …'), openMoney.map((o) => T`${o.plan.name} · ${money(psRemaining(o))} open`)); if (i === undefined) return
              const p = openMoney[i].plan, keep = p.matched.length === 0 ? openMoney[i].txs.map((x) => x.id) : p.matched
              await write(() => A.store.savePlan({ ...p, matched: [...new Set([...keep, t.id])], skip: p.skip.filter((x) => x !== t.id) }))
            }} /> : null}
        {t.amount > 0 && cat !== 'transfer' && <X.PlanMoneyRow s={s} t={t} />}
        {s.fc.countedPart.has(t.id) && <div class="sub">{T`Counts in the Spielraum: ${money(s.fc.countedPart.get(t.id)!, true)}`}</div>}
        {isManual(t) && <ActionRow label={T('Edit this booking…')} sub={T('added by hand')} onClick={() => X.manualBookingForm(s, t)} />}
        {isManual(t) && <ActionRow label={T('Delete this booking')} sub={T('added by hand')} color="red" onClick={async () => { if (await confirmDialog(T('Delete this booking?'), '', T('Delete'), true)) { A.pages.pop(); await write(() => A.store.deleteTx(t.id)) } }} />}
      </Card>
      <ChartCard title={T('Amounts over time')} pts={same.slice().reverse().map((x) => [x.date, abs(x.amount)] as [D, number])} color={t.amount < 0 ? 'var(--red)' : 'var(--green)'} />
      {details.some(([, v]) => v.trim() !== '') && <><Section>{T('Details')}</Section><Card>{details.filter(([, v]) => v.trim() !== '').map(([l, v]) => <div style="padding-bottom:8px"><div class="sub">{l}</div><div style="user-select:text;overflow-wrap:anywhere">{v}</div></div>)}</Card></>}
      <TxList s={s} title={T`Other bookings from ${name}`} txs={same} except={t.id} />
    </PageFrame>
  )
}

// ---------------------------------------------------------------- recurring page
export function RecPage({ s, r }: { s: State; r: RecItem }) {
  const txs = s.txs.filter((t) => matches(t, r))
  const isMain = r.id === s.fc.cycle.salary?.id
  const per = period(r.period)
  const status = r.status === 'CONFIRMED' ? T('confirmed') : r.status === 'SUGGESTED' ? T('suggested — please review') : T('not recurring')
  const myDues = s.fc.dues.filter((d) => d.item.id === r.id && d.state !== 'PAID')
  const prof = RecState.profiles.get(r.id)
  const parts = prof ? [prof.amount !== null ? T`amount ${money(prof.amount)}` : null, prof.day !== null ? (r.period === 'MONTHLY' ? T`one a month around day ${prof.day}` : T`one per period around day ${prof.day}`) : null, prof.word ? T`text “${prof.word}”` : null].filter(Boolean) : []
  return (
    <PageFrame title={r.name}>
      <Header title={(isMain ? T('★ main income · ') : '') + TR(per.label)} amount={effAmount(r)} sub={T`≈ ${money(monthly(r), true)} per month · ${status}`} />
      <div style="display:flex;gap:8px;padding:4px 12px">
        {r.status !== 'CONFIRMED' && <Btn id="rec-confirm" onClick={() => write(() => A.store.setRec(r.id, 'CONFIRMED', r.userAmount))}>{T('✓ Confirm')}</Btn>}
        {r.status !== 'REJECTED' && <Btn ghost onClick={() => write(() => A.store.setRec(r.id, 'REJECTED', r.userAmount))}>{T('✕ Not recurring')}</Btn>}
      </div>
      {myDues.length > 0 && <><Section>{T('This cycle')}</Section><Card>{myDues.map((d, i) => <>{i > 0 && <Divider />}<DueRow s={s} d={d} /></>)}</Card></>}
      <ChartCard title={T('Amounts over time')} pts={txs.slice().reverse().map((x) => [x.date, abs(x.amount)] as [D, number])} color={r.sign < 0 ? 'var(--red)' : 'var(--green)'} />
      <Section>{T('Details')}</Section>
      <Card>
        <ActionRow label={Categories.name(r.category)} sub={T('category of this payment and all its bookings · tap to change')} color="" onClick={async () => {
          const c = await X.pickCategory(T`Category of ${r.name}`, false); if (!c) return
          await write(async () => { await A.store.setSetting(`reccat:${r.id}`, c); for (const t of s.data.txs) if (t.categoryOverride !== null && matches(t, r)) await A.store.setTxCategory(t.id, null) })
        }} />
        <Row label={T('Account')} value={s.accountName.get(r.account) ?? r.account} />
        <Row label={T('Last booking')} value={date(r.lastDate)} />
        <Row label={T('Next expected')} value={endsBefore(r, recNextDate(r)) ? T('ended') : r.active ? `≈ ${date(recNextDate(r))}` : T('overdue — ended?')} color={!r.active && r.status === 'CONFIRMED' ? 'red' : ''} />
        <Row label={T('Ends')} value={r.endDate ? date(r.endDate) : T('open-ended')} />
        {parts.length > 0 && <Row label={T('Recognised by')} sub={parts.join(' · ') + T(' — learned from its bookings')} />}
        {r.userAmount !== null && <Row label={T('Last booked amount')} value={money(r.amount, true)} color="muted" />}
      </Card>
      <Section>{T('Change')}</Section>
      <Card>
        <ActionRow label={T('＋ Add a missing booking')} sub={T('a booking that was not recognised as part of it')} onClick={() => open({ t: 'recAdd', id: r.id })} />
        <ActionRow label={T('Set expected amount…')} sub={T('used for the next payments')} onClick={async () => { const c = await X.askAmount(T('Expected amount'), abs(effAmount(r)), T`Used for the next payments of ${r.name}.`); if (typeof c === 'number') await write(() => A.store.setRec(r.id, r.status, r.sign * abs(c))) }} />
        {r.userAmount !== null && <ActionRow label={T('Use the amount of the bookings')} onClick={() => write(() => A.store.setRec(r.id, r.status, null))} />}
        <ActionRow label={r.endDate ? T('Change end date …') : T('End by …')} sub={T('no payments expected after this day (contract cancelled, loan paid off)')} onClick={async () => {
          const f = await form(T('End date'), [{ key: 'd', label: T('Last day a payment is expected'), type: 'date', value: r.endDate ?? recNextDate(r) }]); if (f && 'd' in f && f.d) await write(() => A.store.setRecEnd(r.id, f.d as string))
        }} />
        {r.endDate && <ActionRow label={T('Remove end date')} onClick={() => write(() => A.store.setRecEnd(r.id, null))} />}
        {r.sign > 0 && !isMain && <ActionRow label={T('Use as main income')} sub={T('the cycle starts with it')} onClick={() => write(async () => { if (r.status !== 'CONFIRMED') await A.store.setRec(r.id, 'CONFIRMED', r.userAmount); await A.store.setSetting(K.MAIN_INCOME, r.id); await A.store.setSetting(K.CYCLE_MODE, 'SALARY') })} />}
        {isMain && s.settings[K.MAIN_INCOME] === r.id && <ActionRow label={T('Choose the main income automatically')} onClick={() => write(() => A.store.setSetting(K.MAIN_INCOME, null))} />}
        {canSplit(r, s.data.txs) && <ActionRow label={T('Split into two')} sub={T('e.g. two contracts with the same company: the bookings are divided by amount')} onClick={async () => { if (await confirmDialog(T`Split ${r.name}?`, T('The bookings are divided into two series by amount. Both keep the status of this item.'), T('Split'))) { A.pages.pop(); await write(() => A.store.setSetting(`split:${recGroup(r)}`, '1')) } }} />}
        {r.cluster !== null && `split:${recGroup(r)}` in s.settings && <ActionRow label={T('Merge with the other part again')} onClick={() => { A.pages.pop(); return write(() => A.store.setSetting(`split:${recGroup(r)}`, null)) }} />}
      </Card>
      <RecBookings s={s} r={r} txs={txs} />
    </PageFrame>
  )
}

function RecBookings({ s, r, txs }: { s: State; r: RecItem; txs: Tx[] }) {
  const sel = A.recSel
  const picked = txs.filter((t) => sel?.has(t.id))
  const need = (f: (l: Tx[]) => void) => { if (!picked.length) toast(T('Select bookings first')); else f(picked) }
  const byId = new Map(s.data.txs.map((t) => [t.id, t]))
  const leftOut: [Tx, string][] = [...[...(RecState.profiles.get(r.id)?.left ?? new Map()).entries()].map(([id, why]) => [byId.get(id), why] as [Tx | undefined, string]).filter((x): x is [Tx, string] => !!x[0]),
    ...s.data.txs.filter((t) => RecState.links[t.id] === UNLINKED && keyMatches(t, r.key) && t.amount < 0 === r.sign < 0).map((t) => [t, T('taken out by you')] as [Tx, string])]
    .filter(([t]) => !s.recs.some((o) => o.id !== r.id && matches(t, o)))
    .filter(([t], i, a) => a.findIndex((x) => x[0].id === t.id) === i).sort((a, b) => (a[0].date < b[0].date ? 1 : -1))
  return <>
    <div class="row" style="padding:14px 16px 4px"><div class="l sub" style="font-weight:600">{T`Bookings (${txs.length})`}</div>
      {txs.length > 0 && <Chip onClick={() => { A.recSel = sel ? null : new Set(); notify() }}>{sel ? T('Done') : T('Select')}</Chip>}</div>
    {sel && <Card>
      <div class="sub big" id="sel-count">{sel.size === 0 ? T('Tap bookings to select them.') : T`${sel.size} selected · ${money(picked.reduce((a, t) => a + t.amount, 0), true)}`}</div>
      <div style="display:flex;gap:6px;margin-top:6px"><Btn ghost onClick={() => need((l) => { A.recSel = null; write(async () => { for (const t of l) await A.store.setSetting(`rlink:${t.id}`, UNLINKED) }) })}>{T('Remove')}</Btn>
        <Btn ghost onClick={() => need((l) => X.moveBookings(s, r, l))}>{T('Move to…')}</Btn></div>
      <div style="margin-top:6px"><Btn ghost onClick={() => need((l) => X.newRecFrom(s, l))}>{T('New recurring payment from them…')}</Btn></div>
      <div class="sub" style="margin-top:6px">{T`Removing only takes them out of ${r.name} (they stay as normal bookings); the recognition learns from it.`}</div></Card>}
    {sel ? <Card>{txs.map((t, i) => <>{i > 0 && <Divider />}<label class="row click" style="cursor:pointer"><input type="checkbox" style="width:18px;height:18px" checked={sel.has(t.id)} onChange={() => { if (!sel.delete(t.id)) sel.add(t.id); notify() }} />
        <div class="l"><div class="t">{date(t.date)}</div><div class="sub">{t.purpose.slice(0, 60)}</div></div><div class={`v mono ${amountClass(t.amount)}`}>{money(t.amount, true)}</div></label></>)}</Card>
      : txs.length > 0 && <Card>{txs.slice(0, 60).map((t) => <Row label={date(t.date)} value={money(t.amount, true)} color={amountClass(t.amount)} sub={[RecState.links[t.id] === r.id ? T('added by you') : '', t.purpose.slice(0, 60)].filter(Boolean).join(' · ')} onClick={() => open({ t: 'booking', id: t.id })} />)}{txs.length > 60 && <div class="sub">{T`… and ${txs.length - 60} more`}</div>}</Card>}
    {leftOut.length > 0 && <><Section>{T`Left out (${leftOut.length}) — other bookings from ${r.name}`}</Section><Card>
      {leftOut.slice(0, 40).map(([t, why], i) => <>{i > 0 && <Divider />}<div class="row" style="padding:0"><Row class="" label={date(t.date)} value={money(t.amount, true)} color="muted" sub={TR(why) + (t.purpose.trim() ? ` · ${t.purpose.slice(0, 40)}` : '')} onClick={() => open({ t: 'booking', id: t.id })} />
        <Chip onClick={() => write(() => A.store.setSetting(`rlink:${t.id}`, r.id))}>{T('＋ Add')}</Chip></div></>)}</Card>
      <div class="sub" style="padding:2px 16px">{T('Left out: a different amount than usual, a second booking in the same period, another day than usual, or a text without the word its bookings share. They count as normal spending.')}</div></>}
  </>
}

export function RecAddPage({ s, r }: { s: State; r: RecItem }) {
  const since = minusDays(s.fc.today, 400)
  const active = s.recs.filter((x) => x.status !== 'REJECTED')
  const sameDir = (t: Tx) => t.amount < 0 === r.sign < 0
  return <PageFrame title={T`Add to ${r.name}`}>
    <div class="sub" style="padding:4px 16px">{T('Bookings in the same direction that belong to no recurring payment yet, closest amount first. Search to find any booking (also one now counted for another recurring payment). Tap one to add it.')}</div>
    <SearchableTxList s={s} hint={T('Search name, purpose, amount')} empty={T('Nothing to add — search for the booking.')} list={(q) => q === ''
      ? s.txs.filter((t) => sameDir(t) && t.date > since && !active.some((x) => matches(t, x))).sort((a, b) => abs(abs(a.amount) - abs(effAmount(r))) - abs(abs(b.amount) - abs(effAmount(r))) || (a.date < b.date ? 1 : -1)).slice(0, 100)
      : s.txs.filter((t) => sameDir(t) && !matches(t, r) && searchMatches(t, q, Categories.name(s.cat.of(t))))}
      sub={(t) => date(t.date) + (active.find((x) => x.id !== r.id && matches(t, x)) ? T` · now part of ${active.find((x) => x.id !== r.id && matches(t, x))!.name}` : '') + (t.purpose.trim() ? ` · ${t.purpose.slice(0, 50)}` : '')}
      onPick={(t) => write(() => A.store.setSetting(`rlink:${t.id}`, r.id))} />
  </PageFrame>
}

export function LinkRecPage({ s, t }: { s: State; t: Tx }) {
  const [q, setQ] = useState(A.pageQuery)
  const sign = t.amount < 0 ? -1 : 1
  const cands = s.recs.filter((r) => r.status !== 'REJECTED' && r.sign === sign).sort((a, b) => Number(a.key.split('#m:')[0] !== Keys.group(t)) - Number(b.key.split('#m:')[0] !== Keys.group(t)) || abs(abs(effAmount(a)) - abs(t.amount)) - abs(abs(effAmount(b)) - abs(t.amount)))
  const items = cands.filter((r) => q.trim() === '' || Text.fold(r.name + ' ' + Categories.name(r.category)).includes(Text.fold(q.trim())) || amountMatches(effAmount(r), q))
  return <PageFrame title={T('Add to a recurring payment')}>
    <div class="sub big" style="padding:4px 16px">{T`${Keys.display(t)} · ${money(t.amount, true)} on ${date(t.date)}`}</div>
    <div style="padding:6px 12px 4px"><input type="search" id="page-search" placeholder={T('Search name, category, amount')} value={q} onInput={(e) => { const v = (e.target as HTMLInputElement).value; A.pageQuery = v; setQ(v) }} /></div>
    {items.length === 0 ? <div class="sub big" style="padding:8px 16px">{T('Nothing found.')}</div> : <Card>{items.map((r) => <Row label={r.name} value={money(effAmount(r), true)} color={amountClass(effAmount(r))} sub={`${TR(period(r.period).label)} · ${Categories.name(r.category)} · ${r.status === 'CONFIRMED' ? T('confirmed') : T('to review')}`}
      onClick={() => { A.pages.pop(); write(() => A.store.setSetting(`rlink:${t.id}`, r.id)) }} />)}</Card>}
  </PageFrame>
}

export function PickBookingPage({ s }: { s: State }) {
  const active = s.recs.filter((r) => r.status !== 'REJECTED')
  const cand = s.txs.filter((t) => t.date > minusDays(s.fc.today, 400) && s.cat.of(t) !== 'transfer' && !active.some((r) => matches(t, r)))
  return <PageFrame title={T('Make a booking recurring')}>
    <div class="sub" style="padding:4px 16px">{T('Bookings of the last 13 months that are not part of a recurring payment, newest first.')}</div>
    <SearchableTxList s={s} hint={T('Search name, purpose, amount')} empty={T('Nothing to choose from.')} list={(q) => (q === '' ? cand : cand.filter((t) => searchMatches(t, q, Categories.name(s.cat.of(t)))))}
      sub={(t) => `${date(t.date)} · ${Categories.name(s.cat.of(t))}`} onPick={(t) => { A.pages.pop(); X.makeRecurring(s, t) }} />
  </PageFrame>
}

// ---------------------------------------------------------------- plan pages
export function PlanPage({ s, ps }: { s: State; ps: PlanState }) {
  const p = ps.plan, today = s.fc.today
  const origin = isRefund(p) ? s.data.txs.find((t) => t.id === p.origin) : undefined
  const received = psReceived(ps)
  const saved = savedBy(p, today)
  return (
    <PageFrame title={p.name}>
      <Header title={(isRefund(p) ? T('money expected back') : p.saveUp ? T('saving up') : p.setAside ? T('expected, to be put aside') : p.amount > 0 ? T('expected income') : T('planned payment')) + ' · ' + Categories.name(p.category)} amount={p.amount} sub={X.planStatusText(ps, today)} />
      {p.account !== '' && <div class="sub big" style="padding:2px 16px">{T`Expected on ${s.accountName.get(p.account) ?? p.account} — only bookings there match.${(!s.fc.accounts.some((a) => a.id === p.account)) ? T(' This account is not counted, so it is not in the Spielraum.') : ''}`}</div>}
      {isRefund(p) && <Card>
        {origin && <ActionRow label={T`For: ${Keys.display(origin)}`} sub={`${date(origin.date)} · ${money(origin.amount, true)}`} color="" onClick={() => open({ t: 'booking', id: origin.id })} />}
        <Row label={T('Expected back')} value={money(p.amount)} /><Row label={T('Received')} value={money(received)} color={received > 0 ? 'green' : 'muted'} />
        <Progress value={received} max={p.amount} color="var(--green)" />
        {origin && <div class="sub big" style="margin-top:6px">{T`Counts in the Spielraum: ${money(abs(origin.amount + p.amount))} of ${money(abs(origin.amount))} (the part that does not come back).${(psShortfall(ps) > 0) ? T` Did not come back: ${money(psShortfall(ps))}, counted in the cycle of ${date(p.closed)}.` : ''}`}</div>}
      </Card>}
      {p.saveUp && psOpen(ps) && <><Section>{T('Saving up')}</Section><Card>
        <Row label={T('Set aside by today')} value={T`${money(saved)} of ${money(abs(p.amount))}`} /><Progress value={saved} max={abs(p.amount)} color="var(--green)" />
        <div class="sub big">{T`≈ ${money(Math.trunc((abs(p.amount) * 3044) / 100 / totalDays(p)))} per month from ${date(p.start)} to ${date(p.date)}. This cycle: ${money(savingIn(p, s.fc.start, s.fc.end))} less Spielraum.`}</div></Card></>}
      {ps.txs.length > 0 && <><Section>{ps.txs.length === 1 ? T('Matched booking') : T`Matched bookings (${ps.txs.length})`}</Section><Card>
        {ps.txs.map((t, i) => <>{i > 0 && <Divider />}<div class="row" style="padding:0"><Row label={Keys.display(t)} value={money(t.amount, true)} color={amountClass(t.amount)} sub={date(t.date) + (p.matched.includes(t.id) ? T(' · matched by you') : T(' · found automatically'))} onClick={() => open({ t: 'booking', id: t.id })} />
          <Chip onClick={() => write(() => A.store.savePlan(p.matched.includes(t.id) ? { ...p, matched: p.matched.filter((x) => x !== t.id) } : { ...p, skip: [...p.skip, t.id] }))}>{T('✕ Not this')}</Chip></div></>)}</Card></>}
      <Card>
        {!p.done && p.closed === null && <ActionRow label={ps.txs.length === 0 ? T('Match a booking…') : T('＋ Match another booking…')} sub={T`bookings within 5 % of ${money(abs(psOpen(ps) ? psRemaining(ps) : p.amount))} first, or search`} onClick={() => open({ t: 'planMatch', id: p.id })} />}
        {(isRefund(p) || p.amount > 0) && <>
          {p.closed === null && !p.done && psOpen(ps) && <ActionRow label={T('Close — no more is coming')} sub={isRefund(p) ? T('what did not come back counts in this cycle') : T('stop expecting it')} onClick={() => write(() => A.store.savePlan({ ...p, closed: today }))} />}
          {p.closed !== null && <ActionRow label={T('Reopen')} sub={T('still expecting money')} onClick={() => write(() => A.store.savePlan({ ...p, closed: null }))} />}</>}
        {isRefund(p) && origin ? <ActionRow label={T('Edit…')} onClick={() => X.expectBackForm(s, origin, p)} /> : <ActionRow label={T('Edit…')} onClick={() => X.planForm(p)} />}
        {!isRefund(p) && <ActionRow label={p.done ? T('Not done yet') : T('Mark as done')} sub={p.done ? null : T('without a matching booking (e.g. paid in cash)')} onClick={() => write(() => A.store.savePlan({ ...p, done: !p.done }))} />}
        <ActionRow label={T('Delete')} sub={isRefund(p) ? T('the whole payment counts again') : null} color="red" onClick={async () => { if (await confirmDialog(T`Delete ${p.name}?`, '', T('Delete'), true)) { A.pages.pop(); await write(() => A.store.deletePlan(p.id)) } }} />
      </Card>
    </PageFrame>
  )
}

export function PlanMatchPage({ s, ps }: { s: State; ps: PlanState }) {
  const p = ps.plan
  const want = abs(psOpen(ps) && psRemaining(ps) !== 0 ? psRemaining(ps) : p.amount)
  const used = new Set(s.fc.plans.filter((o) => o.plan.id !== p.id).flatMap((o) => [...o.txs.map((t) => t.id), o.plan.origin]))
  return <PageFrame title={T`Match: ${p.name}`}>
    <div class="sub big" style="padding:4px 16px">{p.amount < 0 ? T`Suggestions: payments within 5 % of ${money(want)} around ${date(p.date)}. Search to find any other booking. Several bookings can be matched (e.g. friends paying back one by one).`
      : T`Suggestions: money in within 5 % of ${money(want)} around ${date(p.date)}. Search to find any other booking. Several bookings can be matched (e.g. friends paying back one by one).`}</div>
    <SearchableTxList s={s} hint={T('Search name, purpose, amount')} empty={T('No booking within 5 % — search for it.')} list={(q) => q === '' ? candidates(ps, s.txs, used)
      : s.txs.filter((t) => t.amount < 0 === p.amount < 0 && t.id !== p.origin && !p.matched.includes(t.id) && searchMatches(t, q, Categories.name(s.cat.of(t))))}
      sub={(t) => date(t.date) + (s.planOf.get(t.id) ? T` · now in ${s.planOf.get(t.id)!.plan.name}` : '') + ' · ' + t.purpose.slice(0, 40)}
      onPick={(t) => { const keep = p.matched.length === 0 ? ps.txs.map((x) => x.id) : p.matched; A.pages.pop(); write(() => A.store.savePlan({ ...p, matched: [...new Set([...keep, t.id])], skip: p.skip.filter((x) => x !== t.id) })) }} />
  </PageFrame>
}

// ---------------------------------------------------------------- budget pages
export function BudgetPage({ s, cat }: { s: State; cat: string }) {
  const fc = s.fc
  const b = fc.budgets.find((x) => x.category === cat)
  const spent = fc.spendByCategory.get(cat) ?? 0
  const counted = new Set(fc.accounts.map((a) => a.id))
  const part = (t: Tx) => fc.countedPart.get(t.id) ?? t.amount
  const fixedNow = -s.txs.filter((t) => fc.buckets.get(t.id) === 'FIXED_PAID' && s.cat.of(t) === cat).reduce((a, t) => a + part(t), 0)
  const recM = recurringMonthly(cat, s.recs, fc.today)
  const day0 = parseInt(s.settings[K.CYCLE_DAY] ?? '1', 10) || 1
  const kind = Carry.mode(s.settings, cat)
  const first = s.data.txs.reduce<D | null>((m, t) => (m === null || t.date < m ? t.date : m), null)
  // finished cycles with data, oldest first (up to a year), and what happened with each result
  const done = History.cycles(fc.cycle, s.data.txs, day0, 12).filter((c) => first !== null && c.end >= first)
  const split = (c: { start: D; end: D }) => History.split({ ...fc.cycle, ...c }, cat, s.data.txs, s.recs, counted, s.cat.of, s.treat.of, part)
  const rows = b ? budgetHistory(cat, b.limit, done, Carry.parse(s.settings), (c) => split(c).total) : []
  // the chosen cycle (a bar tapped); null = the running one
  const sel = A.budgetCycle[cat] && done.some((c) => c.start === A.budgetCycle[cat]) ? A.budgetCycle[cat] : null
  const pick = (start: D | null) => { A.budgetCycle[cat] = start; notify() }
  const shown = done.slice(-6)
  const bars: Bar[] = [...shown.map((c) => {
    const sp = split(c), r = rows.find((x) => x.start === c.start)
    return { label: monthShort(c.start), value: sp.variable, current: false, fixed: sp.fixed, limit: kind === 'BOTH' ? null : r?.avail ?? null, selected: sel === c.start }
  }), { label: T('now'), value: spent - fixedNow, current: true, fixed: fixedNow, limit: kind === 'BOTH' ? null : b?.effLimit ?? null, selected: sel === null }]
  const selCycle = sel ? done.find((c) => c.start === sel)! : null
  const inBudget = selCycle
    ? s.txs.filter((t) => counted.has(t.account) && t.date >= selCycle.start && t.date <= selCycle.end && s.cat.of(t) === cat)
    : s.txs.filter((t) => { const bk = fc.buckets.get(t.id); return (bk === 'VARIABLE' || bk === 'MONEY_IN' || bk === 'FIXED_PAID') && s.cat.of(t) === cat })
  const selRow = sel ? rows.find((r) => r.start === sel) ?? null : null
  const selName = sel ? monthName(sel, plusMonths) : ''
  const byId = new Map(s.data.txs.map((t) => [t.id, t]))
  const refunds = fc.plans.filter((ps) => { const o = byId.get(ps.plan.origin); return isRefund(ps.plan) && o && s.cat.of(o) === cat && (psOpen(ps) || o.date >= fc.start || ps.txs.some((t) => t.date >= fc.start) || (ps.plan.closed !== null && ps.plan.closed >= fc.start)) })
    .sort((a, b) => (byId.get(a.plan.origin)!.date < byId.get(b.plan.origin)!.date ? 1 : -1))
  const over = b ? spent > b.effLimit : false
  const potNow = b ? b.effLimit - b.limit : 0
  const status = (r: CycleRow): string => {
    if (kind === 'BOTH' && r.carried !== null && r.carried !== 0) return T`in the pot afterwards ${money(r.pot, true)}`
    if (r.carried === null || r.carried === 0) return r.result < 0 ? T('not made up') : r.result > 0 ? T('leftover lapsed') : T('exactly used')
    return (r.carried < 0 ? T`${money(-r.carried)} made up next cycle` : T`${money(r.carried)} carried into the next cycle`) + (r.spread > 1 ? T` (over ${r.spread} cycles)` : '')
  }
  const exception = async (r: CycleRow) => {
    if (kind === 'BOTH' || Math.abs(r.result) < 100) return
    const label = r.result < 0 ? T`${money(-r.result)} over` : T`${money(r.result)} left`
    const i = await choose(T`${monthName(r.start, plusMonths)}: ${label}`, [r.result < 0 ? T('Make it up in the next cycle') : T('Carry it into the next cycle'), r.result < 0 ? T('Don’t make it up') : T('Let it lapse')],
      { text: T('An exception for this cycle only. It changes the budget of the cycle after it (and so the following ones).') })
    if (i === undefined) return
    await write(() => A.store.setSetting(Carry.key(cat, r.start), i === 0 ? Carry.value(r.result, 1) : Carry.value(0, 0)))
  }
  // pots: goals, look ahead, end
  const goals = s.goals.filter((g) => g.cat === cat)
  const potIncl = b ? b.effLimit - spent : 0
  const gp = b && kind === 'BOTH' ? planGoals(goals, potIncl, b.limit, fc.cycle.start, fc.today) : null
  const over2 = kind === 'BOTH' && goalsOver(goals, fc.cycle.start)
  const tabs = [sel ? selName : T('This cycle'), T('History'), ...(kind === 'BOTH' ? [T`Goals${goals.length ? ` (${goals.length})` : ''}`] : [])]
  const tab = Math.min(A.budgetTab[cat] ?? (kind === 'BOTH' && goals.length ? 2 : 0), tabs.length - 1)
  const setTab = (k: number) => { A.budgetTab[cat] = k; notify() }
  return (
    <PageFrame title={Categories.name(cat)}>
      <Card>
        <Row label={kind === 'BOTH' ? T('In the pot now') : T('Spent this cycle')} bold
          value={kind === 'BOTH' && b ? money(potIncl, true) : money(spent) + (b ? T` of ${money(b.effLimit)}` : '')}
          color={kind === 'BOTH' && potIncl < 0 ? 'red' : ''}
          sub={kind === 'BOTH' && b ? T`before this cycle ${money(potNow, true)} · this cycle +${money(b.limit)} paid in, ${money(spent)} spent` : fixedNow !== 0 ? T`recurring payments ${money(fixedNow)} · other ${money(spent - fixedNow)}` : undefined} />
        {b && kind !== 'BOTH' && <>
          <Progress value={spent} max={b.effLimit} color={over ? 'var(--red)' : spent * 100 > b.effLimit * 85 ? 'var(--amber)' : 'var(--green)'} />
          <div class={`sub big ${over ? 'red' : ''}`}>{over ? T`${money(spent - b.effLimit)} over` : T`${money(b.effLimit - spent)} left`}{b.fixedOpen > 0 && T` · ${money(b.fixedOpen)} of it for recurring payments still due`}</div>
          {potNow !== 0 && <div class="sub big">{T`Budget ${money(b.limit)} ${money(potNow, true)} carried from before`}</div>}
        </>}
        {!b && <div class="sub big">{T('No budget for this category yet.')}</div>}
        {b && recM > b.limit && <div class="sub big red">{T`⚠ The recurring payments of this category (${money(recM)} / month) are more than the budget.`}</div>}
        {gp?.needed != null && <div class="sub big red">{T`⚠ Not enough for the goals: ${money(gp.needed)} per cycle needed (now ${money(b!.limit)}).`}</div>}
        {b && <ActionRow label={T`Kind: ${TR(KIND_SHORT[kind])}`} sub={kind === 'BOTH' ? T`deposit ${money(b.limit)} per cycle` : T('what happens to an overrun or a leftover at the end of a cycle')} onClick={async () => {
          const kinds: BudgetKind[] = ['OVERRUNS', 'OFF', 'BOTH']
          const i = await choose(T`Kind of ${Categories.name(cat)}`, kinds.map((k) => (k === kind ? '● ' : '○ ') + TR(KIND_LABEL[k])), {
            text: T('Monthly budget: a leftover lapses at the end of the cycle; an overrun can be made up in the next one.\nPot: leftovers stay in the pot and add up, e.g. for holidays or presents; an overrun takes from it, it may go negative and fills up again with the next leftovers.\n\nApplies to every cycle end not decided yet (also the cycle that just ended). Exceptions per cycle: tap a row under “History”.') })
          if (i === undefined) return
          if (kinds[i] === 'BOTH' && kind !== 'BOTH' && done.length > 0) {
            const settle = (all: boolean) => startPot(cat, b.limit, done, Carry.parse(s.settings), (c) => split(c).total, all)
            const potOf = (w: Record<string, string>) => (budgetHistory(cat, b.limit, done, Carry.parse({ ...s.settings, ...w }), (c) => split(c).total).at(-1)?.pot ?? 0) + b.limit - spent
            const all = settle(true), now = settle(false)
            const k = await choose(T('Start the pot'), [T`With all earlier cycles (${done.length}) — in the pot now ${money(potOf(all), true)}`, T`From this cycle — in the pot now ${money(potOf(now), true)}`],
              { text: T('With all earlier cycles, every leftover and overrun since then goes into the pot, as if it had always been one. From this cycle, the pot starts empty with this cycle’s budget.') })
            if (k === undefined) return
            await write(async () => { await A.store.setSetting(Carry.PER_CATEGORY + cat, 'BOTH'); for (const [key, v] of Object.entries(k === 0 ? all : now)) await A.store.setSetting(key, v) })
            return
          }
          await write(() => A.store.setSetting(Carry.PER_CATEGORY + cat, kinds[i]))
        }} />}
        <div style="display:flex;gap:8px;margin-top:8px"><Btn id="budget-change" onClick={() => X.budgetDialog(s, cat)}>{b ? (kind === 'BOTH' ? T('Change deposit') : T('Change amount')) : T('Set budget')}</Btn>
          {b && <Btn ghost onClick={async () => { if (await confirmDialog(T('Delete the budget?'), '', T('Delete'), true)) await write(() => A.store.setBudget(cat, null)) }}>{T('Delete')}</Btn>}</div>
      </Card>
      {over2 && b && <Card><Row label={potIncl >= 0 ? T('The goal is over') : T`The goal is over — the pot is ${money(-potIncl)} short`} bold
        sub={potIncl >= 0 ? T`End the pot: ${money(potIncl)} go back into the Spielraum. Or add a new goal.` : T('The deposits go on until it is back at zero; then you can end it.')} />
        {potIncl >= 0 && <Btn onClick={() => X.endPot(s, cat, potIncl)}>{T('End the pot')}</Btn>}</Card>}
      <div class="seg" role="tablist">{tabs.map((t, k) => <button role="tab" class={k === tab ? 'on' : ''} aria-selected={k === tab} onClick={() => setTab(k)}>{t}</button>)}</div>

      {tab === 0 && <>
        {selRow && <Card><Row label={T`${selName}: spent ${money(selRow.spent)} of ${money(selRow.avail)}`} bold value={selRow.result < 0 ? T`${money(-selRow.result)} over` : T`${money(selRow.result)} left`} color={selRow.result < 0 ? 'red' : 'green'}
          sub={status(selRow) + (kind !== 'BOTH' && Math.abs(selRow.result) >= 100 ? T(' · tap to change') : '')} onClick={() => exception(selRow)} />
          <Chip onClick={() => pick(null)}>{T('Back to this cycle')}</Chip></Card>}
        <Card><ActionRow label={T('＋ Add bookings to this budget')} sub={sel ? T`move bookings of ${selName} from other categories here` : T('move bookings of this cycle from other categories here')}
          onClick={() => open(selCycle ? { t: 'budgetAdd', cat, from: selCycle.start, to: selCycle.end } : { t: 'budgetAdd', cat })} />
          <ActionRow label={T('All bookings of this category')} sub={T('in Transactions, over all cycles')} onClick={() => X.showTx(cat, first ?? fc.start, fc.today, T('all cycles'))} /></Card>
        <TxList s={s} title={sel ? T`In the budget · ${selName}` : T('In the budget this cycle')} txs={inBudget} />
        {inBudget.length > 0 ? <div class="sub" style="padding:2px 16px">{T('Tap a booking to move it to another category (or to a recurring payment).')}</div> : <div class="sub big" style="padding:8px 16px">{sel ? T`No bookings in this category in ${selName}.` : T('No bookings in this category in this cycle yet.')}</div>}
        {!sel && refunds.length > 0 && <><Section>{T`Money back (${refunds.length}) · ${money(refunds.reduce((a, r) => a + psReceived(r), 0), true)} received`}</Section><Card>
          {refunds.map((ps) => { const o = byId.get(ps.plan.origin)!; return <Row label={'↺ ' + Keys.display(o)} value={T`${money(psReceived(ps))} of ${money(ps.plan.amount)}`} color={psOpen(ps) ? 'green' : 'muted'}
            sub={T`paid ${money(o.amount, true)} on ${date(o.date)} · counts ${money(o.amount + ps.plan.amount, true)} · ${X.planStatusText(ps, fc.today)}`} onClick={() => open({ t: 'plan', id: ps.plan.id })} /> })}</Card>
          <div class="sub" style="padding:2px 16px">{T('The part that comes back is not in the budget, nor is the money when it comes. Open one to match or close it.')}</div></>}
      </>}

      {tab === 1 && <>
        {bars.length >= 2 && <Card><BarChart bars={bars} limit={b?.limit} onPick={(i) => { pick(i < shown.length ? shown[i].start : null); setTab(0) }} />
          <div class="sub">{T`${bars.some((x) => (x.fixed ?? 0) !== 0) ? T('Grey: recurring payments · colour: other spending. ') : ''}${b ? (kind === 'BOTH' ? '' : T('Line: the budget of that cycle; red: above it. ')) : T('No budget set. ')}Tap a bar to see its bookings.`}</div></Card>}
        {b && kind === 'BOTH' && rows.length > 0 && <Card>
          <PotChart bars={[...rows.slice(-6).map((r) => ({ label: monthShort(r.start), value: r.pot, selected: sel === r.start })), { label: T('now'), value: potIncl, current: true, selected: sel === null }]}
            onPick={(i) => { const last = rows.slice(-6); pick(i < last.length ? last[i].start : null); setTab(0) }} />
          <div class="sub">{T`In the pot after each cycle; “now” with this cycle (+${money(b.limit)} paid in, minus what is spent). Below zero: taken in advance; the next leftovers fill it up again.`}</div></Card>}
        {b && rows.length > 0 && <Card>
          {rows.slice().reverse().map((r, k) => <>{k > 0 && <Divider />}<Row label={monthName(r.start, plusMonths)} value={r.result < 0 ? T`${money(-r.result)} over` : T`${money(r.result)} left`} color={r.result < 0 ? 'red' : r.result > 0 ? 'green' : 'muted'}
            sub={T`spent ${money(r.spent)} of ${money(r.avail)} · ${status(r)}`} onClick={() => { pick(r.start); exception(r) }} /></>)}
        </Card>}
        <div class="sub" style="padding:2px 16px">{kind === 'BOTH' ? T('The pot carries every result on by itself.') : T('Tap a cycle to make an exception (carry it or not).')}</div>
        <Card><Row label={T('Average per month')} value={s.avg[cat] !== undefined ? money(s.avg[cat]) : '–'} color="muted" sub={T('last 3 complete months, recurring payments included')} />
          {recM > 0 && <Row label={T('Recurring payments')} value={T`${money(recM)} / month`} color="muted" sub={T('confirmed, in this category')} />}
          <Row label={T('Cycle')} value={cycleText(fc.cycle)} color="muted" /></Card>
      </>}

      {tab === 2 && b && gp && <>
        {goals.length === 0 && <Note>{T('No goal yet. A goal is spending the pot saves up for, e.g. a holiday in July: Spielraum then shows whether the deposit is enough.')}</Note>}
        {goals.length > 0 && <Card>{gp.goals.map((x, k) => <>{k > 0 && <Divider />}<Row label={`🎯 ${x.goal.name}`} value={money(x.goal.amount)} bold
          color={x.short > 0 ? 'red' : 'green'}
          sub={T`${date(x.goal.date)} · ${x.k === 0 ? T('this cycle') : T`in ${x.k} cycles`} · in the pot then ${money(x.potThen, true)}${x.short > 0 ? T` · ${money(x.short)} short` : T(' · enough')}${x.goal.cats.length ? T` · also ${x.goal.cats.map((c) => Categories.name(c)).join(', ')}` : ''}`}
          onClick={() => X.goalOptions(x.goal)} /></>)}
          {goals.filter((g) => !gp.goals.some((x) => x.goal === g)).map((g) => <><Divider /><Row label={`✓ ${g.name}`} value={money(g.amount)} color="muted" sub={T`${date(g.date)} · over`} onClick={() => X.goalOptions(g)} /></>)}
        </Card>}
        {gp.needed != null && <Card><Row label={T`${money(gp.needed)} per cycle would be enough`} bold sub={T`now ${money(b.limit)} — the difference comes out of the Spielraum each cycle`} />
          <Btn onClick={() => write(() => A.store.setBudget(cat, gp.needed!))}>{T`Set the deposit to ${money(gp.needed)}`}</Btn></Card>}
        {gp.path.length > 1 && <><Section>{T('Looking ahead')}</Section><Card>
          <PotChart bars={gp.path.map((x) => ({ label: (x.goal ? '🎯' : '') + monthShort(plusDays(x.start, 14)), value: x.pot, current: x.k === 0 }))} />
          <div class="sub">{T`In the pot at the end of each cycle: +${money(b.limit)} each cycle, the goals taken out in their month. Below zero: the goal costs more than saved; the following deposits pay it back.`}</div></Card></>}
        <Card><ActionRow label={T('＋ Add a goal')} sub={T('e.g. holiday in July, 2,000 €')} onClick={() => X.goalForm(cat, null)} /></Card>
      </>}
    </PageFrame>
  )
}

export function BudgetAddPage({ s, cat, from, to }: { s: State; cat: string; from?: D; to?: D }) {
  const counted = new Set(s.fc.accounts.map((a) => a.id))
  const cand = from && to
    ? s.txs.filter((t) => counted.has(t.account) && t.date >= from && t.date <= to && t.amount < 0 && s.cat.of(t) !== cat && !notSpending.has(s.cat.of(t)))
    : s.txs.filter((t) => { const b = s.fc.buckets.get(t.id); return (b === 'VARIABLE' || b === 'FIXED_PAID') && s.cat.of(t) !== cat })
  return <PageFrame title={T`Add to ${Categories.name(cat)}`}>
    <div class="sub big" style="padding:4px 16px">{(from ? T`Bookings of ${monthName(from, plusMonths)} from other categories.` : T('Bookings of this cycle from other categories.')) + ' ' + T`Tap one to move it into ${Categories.name(cat)}.`}</div>
    <SearchableTxList s={s} hint={T('Search name, purpose, amount')} empty={T('Nothing to add.')} list={(q) => (q === '' ? cand : cand.filter((t) => searchMatches(t, q, Categories.name(s.cat.of(t)))))}
      sub={(t) => `${date(t.date)} · ${Categories.name(s.cat.of(t))}`} onPick={(t) => X.applyCategory(t, cat)} />
  </PageFrame>
}

export function CarryReviewPage({ s }: { s: State }) {
  return <PageFrame title={T('Budgets of the last cycle')}>
    {s.carryPending.length === 0 ? <div class="sub big" style="padding:8px 16px">{T('Nothing to decide.')}</div> : <>
      <div class="sub big" style="padding:4px 16px">{T`Cycle ${cycleText({ start: s.carryPending[0].start, end: s.carryPending[0].end, mode: 'SALARY', salary: null })}: an overrun carried makes the next budgets smaller and is made up in the Spielraum; a leftover carried makes them bigger.`}</div>
      <Card>{s.carryPending.map((r) => {
        const result = r.limit - r.spent, over = result < 0
        return <Row label={Categories.name(r.category)} value={over ? T`${money(-result)} over` : T`${money(result)} left`} color={over ? 'red' : 'green'} sub={T`spent ${money(r.spent)} of ${money(r.limit)} · tap to decide`} onClick={async () => {
          const k = await choose(T`${Categories.name(r.category)}: ${over ? T`${money(-result)} over` : T`${money(result)} left`}`, [T('Carry into the next cycle'), T('Spread over the next 2 cycles'), T('Spread over the next 3 cycles'), T('Don\'t carry')])
          if (k !== undefined) await write(() => A.store.setSetting(Carry.key(r.category, r.start), k === 3 ? Carry.value(0, 0) : Carry.value(result, k + 1)))
        }} />
      })}</Card>
      <Btn block ghost onClick={() => write(async () => { for (const r of s.carryPending) await A.store.setSetting(Carry.key(r.category, r.start), Carry.value(0, 0)) })}>{T('Don\'t carry any')}</Btn></>}
  </PageFrame>
}

// ---------------------------------------------------------------- review "Other"
export function ReviewPage({ s }: { s: State }) {
  const other = s.txs.filter((t) => s.cat.of(t) === OTHER)
  const g = new Map<string, Tx[]>()
  for (const t of other) (g.get(Keys.group(t)) ?? g.set(Keys.group(t), []).get(Keys.group(t))!).push(t)
  const groups = [...g.entries()].sort((a, b) => b[1].reduce((s2, t) => s2 + abs(t.amount), 0) - a[1].reduce((s2, t) => s2 + abs(t.amount), 0))
  return <PageFrame title={T('Review “Other”')}>
    {other.length > 0 && <div style="display:flex;gap:8px;padding:4px 12px"><Btn ghost id="ai-share" onClick={() => X.shareForAi(s)}>{T('Share for AI…')}</Btn><Btn ghost id="ai-import" onClick={() => X.importAiAnswer()}>{T('Import AI answer')}</Btn></div>}
    <div class="sub big" style="padding:4px 16px 8px">{groups.length === 0 ? T('Nothing left in “Other”. 🎉') : T`${other.length} bookings from ${groups.length} counterparties. Tap one to choose a category for all its bookings (also future ones). To change a single booking, open it with ›.`}</div>
    {groups.length > 0 && <Card>{groups.map(([key, list], i) => {
      const latest = list[0], sum = list.reduce((a, t) => a + t.amount, 0)
      return <>{i > 0 && <Divider />}<div class="row" style="padding:0"><Row label={Keys.display(latest)} value={money(sum, true)} color={amountClass(sum)} sub={T`${list.length} booking${list.length === 1 ? '' : 's'} · last ${date(latest.date)}${latest.purpose.trim() ? ` · ${latest.purpose.slice(0, 40)}` : ''}`}
        onClick={async () => { const c = await X.pickCategory(T`Category for “${Keys.display(latest)}”`, false); if (c) await write(() => A.store.setRule(key, c)) }} />
        <button class="chip accent" style="font-size:20px" onClick={() => open({ t: 'booking', id: latest.id })}>›</button></div></>
    })}</Card>}
  </PageFrame>
}

// ---------------------------------------------------------------- wealth & liquidity
export function WealthPage({ s }: { s: State }) {
  const w = wealthSummary(s.accounts, s.data.assets, s.fc.today)
  const hist = wealthHistory(s.data.assetValues)
  return <PageFrame title={T('Wealth & liquidity')}>
    <Card><Row label={T('Total')} value={money(w.total)} bold /><div class="sub">{T('Not part of the Spielraum. Values of investments are entered by hand — update them when you look into the broker\'s app.')}</div></Card>
    {hist.length >= 2 && <ChartCard title={T('Investments & savings over time')} pts={hist} color="var(--green)" dots={hist.length <= 40} />}
    {assetKinds.map((kind) => {
      const assets = s.data.assets.filter((a) => a.kind === kind)
      const accs = kind === 'CASH' ? s.accounts.filter((a) => a.currency === 'EUR') : []
      if (!assets.length && !accs.length) return null
      const sum = assets.reduce((a, x) => a + x.value, 0) + accs.reduce((a, x) => a + (x.balance ?? 0), 0)
      return <><Section>{TR(ASSET_LABEL[kind])} · {money(sum)}</Section><Card>
        {accs.map((a) => <Row label={accountLabel(a)} value={a.balance !== null ? money(a.balance) : '–'} sub={T`account · ${a.include ? T('in the Spielraum') : T('not in the Spielraum')}${a.balanceDate ? T` · as of ${date(a.balanceDate)}` : ''}`} onClick={() => X.accountOptions(a)} />)}
        {assets.map((a) => { const old = isDue(a.asOf, s.fc.today, X.assetDays(s, a)); return <Row label={a.name} value={money(a.value)} sub={<span class={old ? 'red' : ''}>{T`as of ${date(a.asOf)}${old ? T(' · please update') : ''}${a.note.trim() ? ` · ${a.note}` : ''}`}</span>} onClick={() => X.assetOptions(a)} /> })}</Card></>
    })}
    <Card><ActionRow label={T('＋ Add investment or savings')} sub={T('e.g. Scalable cash, Scalable portfolio, Quirion')} onClick={() => X.assetForm(null)} /></Card>
  </PageFrame>
}

// ---------------------------------------------------------------- liquidity forecast
export function LiquidityPage({ s }: { s: State }) {
  const fc = s.fc
  const proj = computeProjection(fc, s.recs, s.data.txs, s.data.budgets)
  const last = proj.points[proj.points.length - 1]
  const markers = fc.plans.filter((p) => psOpen(p) && p.plan.date <= last.date).map((p) => ({ date: p.plan.date < fc.today ? fc.today : p.plan.date, label: p.plan.name }))
  const net = fc.fixedMonthlyIn + fc.fixedMonthlyOut - proj.monthlyBudgets
  return <PageFrame title={T('Liquidity forecast')}>
    <Card><Row label={T('Balance today')} value={money(fc.balance)} color={fc.balance < 0 ? 'red' : ''} sub={T`data as of ${date(fc.asOf)}`} />
      <Row label={T('Lowest point')} value={money(proj.low.balance)} color={proj.low.balance < 0 ? 'red' : ''} sub={T`on ${date(proj.low.date)}`} />
      <Row label={T('In 6 months')} value={money(last.balance)} color={amountClass(last.balance - fc.balance)} sub={date(last.date)} /></Card>
    <ChartCard title={T('Balance, next 6 months')} pts={proj.points.map((p) => [p.date, p.balance] as [D, number])} markers={markers} color={proj.low.balance < 0 ? 'var(--red)' : 'var(--accent)'} zero dots={false} />
    <Section>{T('Assumptions per month')}</Section>
    <Card><Row label={T('Recurring income')} value={money(fc.fixedMonthlyIn, true)} color="green" sub={T('confirmed, constant')} />
      <Row label={T('Fixed costs')} value={money(fc.fixedMonthlyOut, true)} color="red" sub={T('confirmed, until their end date')} />
      <Row label={T('Budgets')} value={money(-proj.monthlyBudgets, true)} color="red" sub={proj.monthlyBudgets === 0 ? T('none set — variable spending is missing') : T('beyond their recurring payments, spent evenly over the days')} /><Divider />
      <Row label={T('Per month')} value={money(net, true)} color={amountClass(net)} bold />
      <ActionRow label={T('Budgets')} sub={proj.monthlyBudgets === 0 ? T('tip: “Use average spending as budgets”') : T('change them')} onClick={() => goTab(2)} /></Card>
    <Section>{T('End of month')}</Section>
    <Card>{monthEnds(proj).map((p) => <Row label={`${monthLong(+p.date.slice(5, 7))} ${p.date.slice(0, 4)}`} value={money(p.balance)} color={p.balance < 0 ? 'red' : ''} sub={date(p.date)} />)}</Card>
    <div class="sub big" style="padding:8px 16px">{T('Only confirmed recurring items and your budgets are projected; other income and spending are not. Overdue items count today.')}</div>
  </PageFrame>
}
