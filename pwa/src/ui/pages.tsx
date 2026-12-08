import { type ComponentChildren } from 'preact'
import { useEffect, useState } from 'preact/hooks'
import { type D, daysBetween, minusDays, plusMonths } from '../core/dates'
import { Categories, Keys, OTHER, notSpending } from '../core/categories'
import { Carry, CARRY_LABEL, type CarryMode } from '../core/carry'
import { History } from '../core/cycle'
import { type Bucket, stateCounted } from '../core/forecast'
import { CASH, isManual } from '../core/manual'
import { type RecItem, type Tx, TREAT_LABEL, TREAT_SHORT, effAmount, endsBefore, monthly, period, recGroup, recNextDate } from '../core/model'
import { type PlanState, candidates, isRefund, psOpen, psRemaining, psReceived, psShortfall, savedBy, savingIn, totalDays } from '../core/planned'
import { computeProjection, monthEnds, recurringMonthly } from '../core/projection'
import { RecState, UNLINKED, canSplit, keyMatches, matches } from '../core/recurring'
import { searchMatches, amountMatches } from '../core/search'
import { Text } from '../core/text'
import { assetKinds, wealthHistory, wealthSummary, ASSET_LABEL, STALE_DAYS as ASSET_STALE } from './wealthui'
import { type State, K, cycleText } from '../data/compute'
import { A, back, notify, open, goTab, write, replacePage } from './ctx'
import { Btn, BarChart, type Bar, Card, Chip, Chips, Divider, LineChart, type Marker, Note, Progress, Row, Section, amountClass, choose, confirmDialog, form, message, toast } from './kit'
import { date, day, money, moneyShort, monthName, monthShort } from './format'
import * as X from './actions'
import { DueRow } from './tabs1'

const abs = Math.abs

/** page frame: back arrow + title */
export function PageFrame(p: { title: string; children?: ComponentChildren }) {
  return (
    <div class="col">
      <div class="pagehead"><button class="back" aria-label="Back" id="back" onClick={back}>←</button><h2>{p.title}</h2></div>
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
      sub={[p.s.fc.countedPart.has(t.id) ? `counts ${money(p.s.fc.countedPart.get(t.id)!, true)} (money back)` : '', p.s.accountName.get(t.account) ?? '', t.purpose.slice(0, 60)].filter(Boolean).join(' · ')} onClick={() => open({ t: 'booking', id: t.id })} />)}
    {list.length > 40 && <div class="sub">… and {list.length - 40} more</div>}</Card></>
}

/** a search field and a list of bookings that refills on every change */
export function SearchableTxList(p: { s: State; hint: string; empty: string; list: (q: string) => Tx[]; sub: (t: Tx) => string; onPick: (t: Tx) => void }) {
  const [q, setQ] = useState(A.pageQuery)
  const items = p.list(q.trim())
  return <>
    <div style="padding:6px 12px 4px"><input type="search" id="page-search" placeholder={p.hint} value={q} onInput={(e) => { const v = (e.target as HTMLInputElement).value; A.pageQuery = v; setQ(v) }} /></div>
    {items.length === 0 ? <div class="sub big" style="padding:8px 16px">{q.trim() === '' ? p.empty : 'Nothing found.'}</div> :
      <Card>{items.slice(0, 150).map((t) => <Row label={Keys.display(t)} value={money(t.amount, true)} color={amountClass(t.amount)} sub={p.sub(t)} onClick={() => p.onPick(t)} />)}
        {items.length > 150 && <div class="sub">… and {items.length - 150} more — search to narrow it down</div>}</Card>}
  </>
}

// ---------------------------------------------------------------- booking
export function BookingPage({ s, t }: { s: State; t: Tx }) {
  const name = Keys.display(t)
  const cat = s.cat.of(t)
  const how = t.categoryOverride !== null ? 'set by you for this booking' : s.cat.pattern(t) ? `text rule “${s.cat.pattern(t)!.pattern}”` : Keys.group(t) in s.data.rules ? `your rule for “${name}”` : 'automatic'
  const tr = s.treat.of(t)
  const rec = s.recs.find((r) => r.status !== 'REJECTED' && matches(t, r))
  const link = RecState.links[t.id]
  const ps = s.planOf.get(t.id)
  const same = s.txs.filter((x) => Keys.group(x) === Keys.group(t) && x.amount < 0 === t.amount < 0)
  const details: [string, string][] = [['Counterparty', t.counterparty], ['IBAN', t.iban], ['Type', t.bookingText], ['Purpose', t.purpose], ['Bank\'s category', t.bankCategory], ['Creditor ID', t.creditorId], ['Mandate', t.mandateRef], ['Currency', t.currency !== 'EUR' ? t.currency : '']]
  const openMoney = s.fc.plans.filter((p) => psOpen(p) && p.plan.amount > 0)
  return (
    <PageFrame title={name}>
      <Header title={name} amount={t.amount} sub={`${date(t.date)} · ${s.accountName.get(t.account) ?? t.account}`} />
      <Card>
        <ActionRow label={Categories.name(cat)} sub={`category · ${how} · tap to change`} color="" onClick={() => X.changeCategory(t)} />
        <ActionRow label={(tr === 'COUNT' ? '' : TREAT_SHORT[tr] + ' ') + TREAT_LABEL[tr]} sub={`${s.treat.source(t)} · tap to change`} color={tr === 'COUNT' ? '' : 'accent'} onClick={() => X.treatDialog(s, t)} />
        {rec ? <>
          <ActionRow label={`Recurring: ${rec.name}`} sub={`${period(rec.period).label} · ${rec.status === 'CONFIRMED' ? 'confirmed' : 'to review'}${link === rec.id ? ' · added by you' : ''}`} onClick={() => open({ t: 'rec', id: rec.id })} />
          <ActionRow label={`Not part of ${rec.name}`} sub="take this booking out of the recurring payment" color="muted" onClick={() => write(() => A.store.setSetting(`rlink:${t.id}`, UNLINKED))} />
        </> : <>
          <ActionRow label="Make recurring…" sub="a new recurring payment from this booking" onClick={() => X.makeRecurring(s, t)} />
          <ActionRow label="＋ Add to a recurring payment…" sub={link === UNLINKED ? 'taken out by you' : 'e.g. a booking that was not recognised'} onClick={() => X.linkToRecurring(s, t)} />
          {link === UNLINKED && <ActionRow label="Undo “not part of”" color="muted" onClick={() => write(() => A.store.setSetting(`rlink:${t.id}`, null))} />}
        </>}
        {ps && ps.plan.origin === t.id ? <ActionRow label={`↺ ${money(ps.plan.amount)} of ${money(abs(t.amount))} expected back`} sub={X.planStatusText(ps, s.fc.today)} onClick={() => open({ t: 'plan', id: ps.plan.id })} />
          : ps ? <ActionRow label={(isRefund(ps.plan) ? '↺ Money back for: ' : '📅 Planned: ') + ps.plan.name} sub={X.planStatusText(ps, s.fc.today)} onClick={() => open({ t: 'plan', id: ps.plan.id })} />
          : t.amount < 0 ? <ActionRow label="Expect money back…" sub="all or part: deposit, returned goods, friends paying their share" onClick={() => X.expectBackForm(s, t, null)} />
          : openMoney.length > 0 ? <ActionRow label="This is money back / expected…" sub={`match it to ${openMoney.length === 1 ? openMoney[0].plan.name : `one of ${openMoney.length} open entries`}`} onClick={async () => {
              const i = await choose('Money for …', openMoney.map((o) => `${o.plan.name} · ${money(psRemaining(o))} open`)); if (i === undefined) return
              const p = openMoney[i].plan, keep = p.matched.length === 0 ? openMoney[i].txs.map((x) => x.id) : p.matched
              await write(() => A.store.savePlan({ ...p, matched: [...new Set([...keep, t.id])], skip: p.skip.filter((x) => x !== t.id) }))
            }} /> : null}
        {t.amount > 0 && cat !== 'transfer' && <X.PlanMoneyRow s={s} t={t} />}
        {s.fc.countedPart.has(t.id) && <div class="sub">Counts in the Spielraum: {money(s.fc.countedPart.get(t.id)!, true)}</div>}
        {isManual(t) && <ActionRow label="Edit this booking…" sub="added by hand" onClick={() => X.manualBookingForm(s, t)} />}
        {isManual(t) && <ActionRow label="Delete this booking" sub="added by hand" color="red" onClick={async () => { if (await confirmDialog('Delete this booking?', '', 'Delete', true)) { A.pages.pop(); await write(() => A.store.deleteTx(t.id)) } }} />}
      </Card>
      <ChartCard title="Amounts over time" pts={same.slice().reverse().map((x) => [x.date, abs(x.amount)] as [D, number])} color={t.amount < 0 ? 'var(--red)' : 'var(--green)'} />
      {details.some(([, v]) => v.trim() !== '') && <><Section>Details</Section><Card>{details.filter(([, v]) => v.trim() !== '').map(([l, v]) => <div style="padding-bottom:8px"><div class="sub">{l}</div><div style="user-select:text;overflow-wrap:anywhere">{v}</div></div>)}</Card></>}
      <TxList s={s} title={`Other bookings from ${name}`} txs={same} except={t.id} />
    </PageFrame>
  )
}

// ---------------------------------------------------------------- recurring page
export function RecPage({ s, r }: { s: State; r: RecItem }) {
  const txs = s.txs.filter((t) => matches(t, r))
  const isMain = r.id === s.fc.cycle.salary?.id
  const per = period(r.period)
  const status = r.status === 'CONFIRMED' ? 'confirmed' : r.status === 'SUGGESTED' ? 'suggested — please review' : 'not recurring'
  const myDues = s.fc.dues.filter((d) => d.item.id === r.id && d.state !== 'PAID')
  const prof = RecState.profiles.get(r.id)
  const parts = prof ? [prof.amount !== null ? `amount ${money(prof.amount)}` : null, prof.day !== null ? (r.period === 'MONTHLY' ? `one a month around day ${prof.day}` : `one per period around day ${prof.day}`) : null, prof.word ? `text “${prof.word}”` : null].filter(Boolean) : []
  return (
    <PageFrame title={r.name}>
      <Header title={(isMain ? '★ main income · ' : '') + per.label} amount={effAmount(r)} sub={`≈ ${money(monthly(r), true)} per month · ${status}`} />
      <div style="display:flex;gap:8px;padding:4px 12px">
        {r.status !== 'CONFIRMED' && <Btn id="rec-confirm" onClick={() => write(() => A.store.setRec(r.id, 'CONFIRMED', r.userAmount))}>✓ Confirm</Btn>}
        {r.status !== 'REJECTED' && <Btn ghost onClick={() => write(() => A.store.setRec(r.id, 'REJECTED', r.userAmount))}>✕ Not recurring</Btn>}
      </div>
      {myDues.length > 0 && <><Section>This cycle</Section><Card>{myDues.map((d, i) => <>{i > 0 && <Divider />}<DueRow s={s} d={d} /></>)}</Card></>}
      <ChartCard title="Amounts over time" pts={txs.slice().reverse().map((x) => [x.date, abs(x.amount)] as [D, number])} color={r.sign < 0 ? 'var(--red)' : 'var(--green)'} />
      <Section>Details</Section>
      <Card>
        <ActionRow label={Categories.name(r.category)} sub="category of this payment and all its bookings · tap to change" color="" onClick={async () => {
          const c = await X.pickCategory(`Category of ${r.name}`, false); if (!c) return
          await write(async () => { await A.store.setSetting(`reccat:${r.id}`, c); for (const t of s.data.txs) if (t.categoryOverride !== null && matches(t, r)) await A.store.setTxCategory(t.id, null) })
        }} />
        <Row label="Account" value={s.accountName.get(r.account) ?? r.account} />
        <Row label="Last booking" value={date(r.lastDate)} />
        <Row label="Next expected" value={endsBefore(r, recNextDate(r)) ? 'ended' : r.active ? `≈ ${date(recNextDate(r))}` : 'overdue — ended?'} color={!r.active && r.status === 'CONFIRMED' ? 'red' : ''} />
        <Row label="Ends" value={r.endDate ? date(r.endDate) : 'open-ended'} />
        {parts.length > 0 && <Row label="Recognised by" sub={parts.join(' · ') + ' — learned from its bookings'} />}
        {r.userAmount !== null && <Row label="Last booked amount" value={money(r.amount, true)} color="muted" />}
      </Card>
      <Section>Change</Section>
      <Card>
        <ActionRow label="＋ Add a missing booking" sub="a booking that was not recognised as part of it" onClick={() => open({ t: 'recAdd', id: r.id })} />
        <ActionRow label="Set expected amount…" sub="used for the next payments" onClick={async () => { const c = await X.askAmount('Expected amount', abs(effAmount(r)), `Used for the next payments of ${r.name}.`); if (typeof c === 'number') await write(() => A.store.setRec(r.id, r.status, r.sign * abs(c))) }} />
        {r.userAmount !== null && <ActionRow label="Use the amount of the bookings" onClick={() => write(() => A.store.setRec(r.id, r.status, null))} />}
        <ActionRow label={r.endDate ? 'Change end date …' : 'End by …'} sub="no payments expected after this day (contract cancelled, loan paid off)" onClick={async () => {
          const f = await form('End date', [{ key: 'd', label: 'Last day a payment is expected', type: 'date', value: r.endDate ?? recNextDate(r) }]); if (f && 'd' in f && f.d) await write(() => A.store.setRecEnd(r.id, f.d as string))
        }} />
        {r.endDate && <ActionRow label="Remove end date" onClick={() => write(() => A.store.setRecEnd(r.id, null))} />}
        {r.sign > 0 && !isMain && <ActionRow label="Use as main income" sub="the cycle starts with it" onClick={() => write(async () => { if (r.status !== 'CONFIRMED') await A.store.setRec(r.id, 'CONFIRMED', r.userAmount); await A.store.setSetting(K.MAIN_INCOME, r.id); await A.store.setSetting(K.CYCLE_MODE, 'SALARY') })} />}
        {isMain && s.settings[K.MAIN_INCOME] === r.id && <ActionRow label="Choose the main income automatically" onClick={() => write(() => A.store.setSetting(K.MAIN_INCOME, null))} />}
        {canSplit(r, s.data.txs) && <ActionRow label="Split into two" sub="e.g. two contracts with the same company: the bookings are divided by amount" onClick={async () => { if (await confirmDialog(`Split ${r.name}?`, 'The bookings are divided into two series by amount. Both keep the status of this item.', 'Split')) { A.pages.pop(); await write(() => A.store.setSetting(`split:${recGroup(r)}`, '1')) } }} />}
        {r.cluster !== null && `split:${recGroup(r)}` in s.settings && <ActionRow label="Merge with the other part again" onClick={() => { A.pages.pop(); return write(() => A.store.setSetting(`split:${recGroup(r)}`, null)) }} />}
      </Card>
      <RecBookings s={s} r={r} txs={txs} />
    </PageFrame>
  )
}

function RecBookings({ s, r, txs }: { s: State; r: RecItem; txs: Tx[] }) {
  const sel = A.recSel
  const picked = txs.filter((t) => sel?.has(t.id))
  const need = (f: (l: Tx[]) => void) => { if (!picked.length) toast('Select bookings first'); else f(picked) }
  const byId = new Map(s.data.txs.map((t) => [t.id, t]))
  const leftOut: [Tx, string][] = [...[...(RecState.profiles.get(r.id)?.left ?? new Map()).entries()].map(([id, why]) => [byId.get(id), why] as [Tx | undefined, string]).filter((x): x is [Tx, string] => !!x[0]),
    ...s.data.txs.filter((t) => RecState.links[t.id] === UNLINKED && keyMatches(t, r.key) && t.amount < 0 === r.sign < 0).map((t) => [t, 'taken out by you'] as [Tx, string])]
    .filter(([t]) => !s.recs.some((o) => o.id !== r.id && matches(t, o)))
    .filter(([t], i, a) => a.findIndex((x) => x[0].id === t.id) === i).sort((a, b) => (a[0].date < b[0].date ? 1 : -1))
  return <>
    <div class="row" style="padding:14px 16px 4px"><div class="l sub" style="font-weight:600">Bookings ({txs.length})</div>
      {txs.length > 0 && <Chip onClick={() => { A.recSel = sel ? null : new Set(); notify() }}>{sel ? 'Done' : 'Select'}</Chip>}</div>
    {sel && <Card>
      <div class="sub big" id="sel-count">{sel.size === 0 ? 'Tap bookings to select them.' : `${sel.size} selected · ${money(picked.reduce((a, t) => a + t.amount, 0), true)}`}</div>
      <div style="display:flex;gap:6px;margin-top:6px"><Btn ghost onClick={() => need((l) => { A.recSel = null; write(async () => { for (const t of l) await A.store.setSetting(`rlink:${t.id}`, UNLINKED) }) })}>Remove</Btn>
        <Btn ghost onClick={() => need((l) => X.moveBookings(s, r, l))}>Move to…</Btn></div>
      <div style="margin-top:6px"><Btn ghost onClick={() => need((l) => X.newRecFrom(s, l))}>New recurring payment from them…</Btn></div>
      <div class="sub" style="margin-top:6px">Removing only takes them out of {r.name} (they stay as normal bookings); the recognition learns from it.</div></Card>}
    {sel ? <Card>{txs.map((t, i) => <>{i > 0 && <Divider />}<label class="row click" style="cursor:pointer"><input type="checkbox" style="width:18px;height:18px" checked={sel.has(t.id)} onChange={() => { if (!sel.delete(t.id)) sel.add(t.id); notify() }} />
        <div class="l"><div class="t">{date(t.date)}</div><div class="sub">{t.purpose.slice(0, 60)}</div></div><div class={`v mono ${amountClass(t.amount)}`}>{money(t.amount, true)}</div></label></>)}</Card>
      : txs.length > 0 && <Card>{txs.slice(0, 60).map((t) => <Row label={date(t.date)} value={money(t.amount, true)} color={amountClass(t.amount)} sub={[RecState.links[t.id] === r.id ? 'added by you' : '', t.purpose.slice(0, 60)].filter(Boolean).join(' · ')} onClick={() => open({ t: 'booking', id: t.id })} />)}{txs.length > 60 && <div class="sub">… and {txs.length - 60} more</div>}</Card>}
    {leftOut.length > 0 && <><Section>Left out ({leftOut.length}) — other bookings from {r.name}</Section><Card>
      {leftOut.slice(0, 40).map(([t, why], i) => <>{i > 0 && <Divider />}<div class="row" style="padding:0"><Row class="" label={date(t.date)} value={money(t.amount, true)} color="muted" sub={why + (t.purpose.trim() ? ` · ${t.purpose.slice(0, 40)}` : '')} onClick={() => open({ t: 'booking', id: t.id })} />
        <Chip onClick={() => write(() => A.store.setSetting(`rlink:${t.id}`, r.id))}>＋ Add</Chip></div></>)}</Card>
      <div class="sub" style="padding:2px 16px">Left out: a different amount than usual, a second booking in the same period, another day than usual, or a text without the word its bookings share. They count as normal spending.</div></>}
  </>
}

export function RecAddPage({ s, r }: { s: State; r: RecItem }) {
  const since = minusDays(s.fc.today, 400)
  const active = s.recs.filter((x) => x.status !== 'REJECTED')
  const sameDir = (t: Tx) => t.amount < 0 === r.sign < 0
  return <PageFrame title={`Add to ${r.name}`}>
    <div class="sub" style="padding:4px 16px">Bookings in the same direction that belong to no recurring payment yet, closest amount first. Search to find any booking (also one now counted for another recurring payment). Tap one to add it.</div>
    <SearchableTxList s={s} hint="Search name, purpose, amount" empty="Nothing to add — search for the booking." list={(q) => q === ''
      ? s.txs.filter((t) => sameDir(t) && t.date > since && !active.some((x) => matches(t, x))).sort((a, b) => abs(abs(a.amount) - abs(effAmount(r))) - abs(abs(b.amount) - abs(effAmount(r))) || (a.date < b.date ? 1 : -1)).slice(0, 100)
      : s.txs.filter((t) => sameDir(t) && !matches(t, r) && searchMatches(t, q, Categories.name(s.cat.of(t))))}
      sub={(t) => date(t.date) + (active.find((x) => x.id !== r.id && matches(t, x)) ? ` · now part of ${active.find((x) => x.id !== r.id && matches(t, x))!.name}` : '') + ` · ${t.purpose.slice(0, 50)}`}
      onPick={(t) => write(() => A.store.setSetting(`rlink:${t.id}`, r.id))} />
  </PageFrame>
}

export function LinkRecPage({ s, t }: { s: State; t: Tx }) {
  const [q, setQ] = useState(A.pageQuery)
  const sign = t.amount < 0 ? -1 : 1
  const cands = s.recs.filter((r) => r.status !== 'REJECTED' && r.sign === sign).sort((a, b) => Number(a.key.split('#m:')[0] !== Keys.group(t)) - Number(b.key.split('#m:')[0] !== Keys.group(t)) || abs(abs(effAmount(a)) - abs(t.amount)) - abs(abs(effAmount(b)) - abs(t.amount)))
  const items = cands.filter((r) => q.trim() === '' || Text.fold(r.name + ' ' + Categories.name(r.category)).includes(Text.fold(q.trim())) || amountMatches(effAmount(r), q))
  return <PageFrame title="Add to a recurring payment">
    <div class="sub big" style="padding:4px 16px">{Keys.display(t)} · {money(t.amount, true)} on {date(t.date)}</div>
    <div style="padding:6px 12px 4px"><input type="search" id="page-search" placeholder="Search name, category, amount" value={q} onInput={(e) => { const v = (e.target as HTMLInputElement).value; A.pageQuery = v; setQ(v) }} /></div>
    {items.length === 0 ? <div class="sub big" style="padding:8px 16px">Nothing found.</div> : <Card>{items.map((r) => <Row label={r.name} value={money(effAmount(r), true)} color={amountClass(effAmount(r))} sub={`${period(r.period).label} · ${Categories.name(r.category)} · ${r.status === 'CONFIRMED' ? 'confirmed' : 'to review'}`}
      onClick={() => { A.pages.pop(); write(() => A.store.setSetting(`rlink:${t.id}`, r.id)) }} />)}</Card>}
  </PageFrame>
}

export function PickBookingPage({ s }: { s: State }) {
  const active = s.recs.filter((r) => r.status !== 'REJECTED')
  const cand = s.txs.filter((t) => t.date > minusDays(s.fc.today, 400) && s.cat.of(t) !== 'transfer' && !active.some((r) => matches(t, r)))
  return <PageFrame title="Make a booking recurring">
    <div class="sub" style="padding:4px 16px">Bookings of the last 13 months that are not part of a recurring payment, newest first.</div>
    <SearchableTxList s={s} hint="Search name, purpose, amount" empty="Nothing to choose from." list={(q) => (q === '' ? cand : cand.filter((t) => searchMatches(t, q, Categories.name(s.cat.of(t)))))}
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
      <Header title={(isRefund(p) ? 'money expected back' : p.saveUp ? 'saving up' : p.setAside ? 'expected, to be put aside' : p.amount > 0 ? 'expected income' : 'planned payment') + ' · ' + Categories.name(p.category)} amount={p.amount} sub={X.planStatusText(ps, today)} />
      {p.account !== '' && <div class="sub big" style="padding:2px 16px">Expected on {s.accountName.get(p.account) ?? p.account} — only bookings there match.{!s.fc.accounts.some((a) => a.id === p.account) && ' This account is not counted, so it is not in the Spielraum.'}</div>}
      {isRefund(p) && <Card>
        {origin && <ActionRow label={`For: ${Keys.display(origin)}`} sub={`${date(origin.date)} · ${money(origin.amount, true)}`} color="" onClick={() => open({ t: 'booking', id: origin.id })} />}
        <Row label="Expected back" value={money(p.amount)} /><Row label="Received" value={money(received)} color={received > 0 ? 'green' : 'muted'} />
        <Progress value={received} max={p.amount} color="var(--green)" />
        {origin && <div class="sub big" style="margin-top:6px">Counts in the Spielraum: {money(abs(origin.amount + p.amount))} of {money(abs(origin.amount))} (the part that does not come back).{psShortfall(ps) > 0 && ` Did not come back: ${money(psShortfall(ps))}, counted in the cycle of ${date(p.closed)}.`}</div>}
      </Card>}
      {p.saveUp && psOpen(ps) && <><Section>Saving up</Section><Card>
        <Row label="Set aside by today" value={`${money(saved)} of ${money(abs(p.amount))}`} /><Progress value={saved} max={abs(p.amount)} color="var(--green)" />
        <div class="sub big">≈ {money(Math.trunc((abs(p.amount) * 3044) / 100 / totalDays(p)))} per month from {date(p.start)} to {date(p.date)}. This cycle: {money(savingIn(p, s.fc.start, s.fc.end))} less Spielraum.</div></Card></>}
      {ps.txs.length > 0 && <><Section>{ps.txs.length === 1 ? 'Matched booking' : `Matched bookings (${ps.txs.length})`}</Section><Card>
        {ps.txs.map((t, i) => <>{i > 0 && <Divider />}<div class="row" style="padding:0"><Row label={Keys.display(t)} value={money(t.amount, true)} color={amountClass(t.amount)} sub={date(t.date) + (p.matched.includes(t.id) ? ' · matched by you' : ' · found automatically')} onClick={() => open({ t: 'booking', id: t.id })} />
          <Chip onClick={() => write(() => A.store.savePlan(p.matched.includes(t.id) ? { ...p, matched: p.matched.filter((x) => x !== t.id) } : { ...p, skip: [...p.skip, t.id] }))}>✕ Not this</Chip></div></>)}</Card></>}
      <Card>
        {!p.done && p.closed === null && <ActionRow label={ps.txs.length === 0 ? 'Match a booking…' : '＋ Match another booking…'} sub={`bookings within 5 % of ${money(abs(psOpen(ps) ? psRemaining(ps) : p.amount))} first, or search`} onClick={() => open({ t: 'planMatch', id: p.id })} />}
        {(isRefund(p) || p.amount > 0) && <>
          {p.closed === null && !p.done && psOpen(ps) && <ActionRow label="Close — no more is coming" sub={isRefund(p) ? 'what did not come back counts in this cycle' : 'stop expecting it'} onClick={() => write(() => A.store.savePlan({ ...p, closed: today }))} />}
          {p.closed !== null && <ActionRow label="Reopen" sub="still expecting money" onClick={() => write(() => A.store.savePlan({ ...p, closed: null }))} />}</>}
        {isRefund(p) && origin ? <ActionRow label="Edit…" onClick={() => X.expectBackForm(s, origin, p)} /> : <ActionRow label="Edit…" onClick={() => X.planForm(p)} />}
        {!isRefund(p) && <ActionRow label={p.done ? 'Not done yet' : 'Mark as done'} sub={p.done ? null : 'without a matching booking (e.g. paid in cash)'} onClick={() => write(() => A.store.savePlan({ ...p, done: !p.done }))} />}
        <ActionRow label="Delete" sub={isRefund(p) ? 'the whole payment counts again' : null} color="red" onClick={async () => { if (await confirmDialog(`Delete ${p.name}?`, '', 'Delete', true)) { A.pages.pop(); await write(() => A.store.deletePlan(p.id)) } }} />
      </Card>
    </PageFrame>
  )
}

export function PlanMatchPage({ s, ps }: { s: State; ps: PlanState }) {
  const p = ps.plan
  const want = abs(psOpen(ps) && psRemaining(ps) !== 0 ? psRemaining(ps) : p.amount)
  const used = new Set(s.fc.plans.filter((o) => o.plan.id !== p.id).flatMap((o) => [...o.txs.map((t) => t.id), o.plan.origin]))
  return <PageFrame title={`Match: ${p.name}`}>
    <div class="sub big" style="padding:4px 16px">Suggestions: {p.amount < 0 ? 'payments' : 'money in'} within 5 % of {money(want)} around {date(p.date)}. Search to find any other booking. Several bookings can be matched (e.g. friends paying back one by one).</div>
    <SearchableTxList s={s} hint="Search name, purpose, amount" empty="No booking within 5 % — search for it." list={(q) => q === '' ? candidates(ps, s.txs, used)
      : s.txs.filter((t) => t.amount < 0 === p.amount < 0 && t.id !== p.origin && !p.matched.includes(t.id) && searchMatches(t, q, Categories.name(s.cat.of(t))))}
      sub={(t) => date(t.date) + (s.planOf.get(t.id) ? ` · now in ${s.planOf.get(t.id)!.plan.name}` : '') + ' · ' + t.purpose.slice(0, 40)}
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
  const prevStarts = History.cycles(fc.cycle, s.data.txs, day0, 4).reverse().map((c) => c.start)
  const entries = Carry.parse(s.settings).filter((e) => e.category === cat && e.amount !== 0)
  const first = s.data.txs.reduce<D | null>((m, t) => (m === null || t.date < m ? t.date : m), null)
  const bars: Bar[] = [...History.cycles(fc.cycle, s.data.txs, day0, 6).filter((c) => first !== null && c.end >= first).map((c) => {
    const sp = History.split(c, cat, s.data.txs, s.recs, counted, s.cat.of, s.treat.of, part)
    return { label: monthShort(c.start), value: sp.variable, current: false, fixed: sp.fixed }
  }), { label: 'now', value: spent - fixedNow, current: true, fixed: fixedNow }]
  const inBudget = s.txs.filter((t) => { const bk = fc.buckets.get(t.id); return (bk === 'VARIABLE' || bk === 'MONEY_IN' || bk === 'FIXED_PAID') && s.cat.of(t) === cat })
  const byId = new Map(s.data.txs.map((t) => [t.id, t]))
  const refunds = fc.plans.filter((ps) => { const o = byId.get(ps.plan.origin); return isRefund(ps.plan) && o && s.cat.of(o) === cat && (psOpen(ps) || o.date >= fc.start || ps.txs.some((t) => t.date >= fc.start) || (ps.plan.closed !== null && ps.plan.closed >= fc.start)) })
    .sort((a, b) => (byId.get(a.plan.origin)!.date < byId.get(b.plan.origin)!.date ? 1 : -1))
  const over = b ? spent > b.effLimit : false
  return (
    <PageFrame title={Categories.name(cat)}>
      <Card>
        <Row label="Spent this cycle" bold value={money(spent) + (b ? ` of ${money(b.effLimit)}` : '')} sub={fixedNow !== 0 ? `recurring payments ${money(fixedNow)} · other ${money(spent - fixedNow)}` : undefined} />
        {b ? <>
          <Progress value={spent} max={b.effLimit} color={over ? 'var(--red)' : spent * 100 > b.effLimit * 85 ? 'var(--amber)' : 'var(--green)'} />
          <div class={`sub big ${over ? 'red' : ''}`}>{over ? `${money(spent - b.effLimit)} over` : `${money(b.effLimit - spent)} left`}{b.fixedOpen > 0 && ` · ${money(b.fixedOpen)} of it for recurring payments still due`}</div>
          {recM > b.limit && <div class="sub big red">⚠ The recurring payments of this category ({money(recM)} / month) are more than the budget.</div>}
        </> : <div class="sub big">No budget for this category yet.</div>}
        {recM > 0 && <Row label="Recurring payments" value={`${money(recM)} / month`} color="muted" sub="confirmed, in this category" />}
        {b && <>
          {entries.map((e) => {
            const k = prevStarts.findIndex((d) => abs(daysBetween(d, e.from)) <= 7) + 1
            const share = Carry.share(e, k)
            if (share === 0) return null
            return <div class="row" style="padding:0"><Row label={e.amount < 0 ? `Overrun of ${monthName(e.from, plusMonths)}` : `Left over from ${monthName(e.from, plusMonths)}`} value={money(share, true)} color={amountClass(share)}
              sub={`${money(abs(e.amount))} ${e.amount < 0 ? 'over' : 'left'}${e.cycles > 1 ? ` · part ${k} of ${e.cycles}` : ''} · ${share < 0 ? 'budget smaller, made up in the Spielraum' : 'budget bigger, from that cycle'}`} />
              <Chip onClick={() => write(() => A.store.setSetting(Carry.key(cat, e.from), Carry.value(0, 0)))}>Undo</Chip></div>
          })}
          <ActionRow label={`Carry-over: ${s.settings[Carry.PER_CATEGORY + cat] ? CARRY_LABEL[Carry.mode(s.settings, cat)] : `as all budgets (${CARRY_LABEL[Carry.mode(s.settings)]})`}`} sub="what happens to an overrun or leftover at the end of a cycle" color="" onClick={async () => {
            const modes: CarryMode[] = ['OFF', 'OVERRUNS', 'BOTH']
            const i = await choose(`Carry-over for ${Categories.name(cat)}`, ['As all budgets', ...modes.map((m) => CARRY_LABEL[m])]); if (i === undefined) return
            await write(() => A.store.setSetting(Carry.PER_CATEGORY + cat, i === 0 ? null : modes[i - 1]))
          }} />
        </>}
        <Row label="Average per month" value={s.avg[cat] !== undefined ? money(s.avg[cat]) : '–'} color="muted" sub="last 3 complete months, recurring payments included" />
        <Row label="Cycle" value={cycleText(fc.cycle)} color="muted" />
        <div style="display:flex;gap:8px;margin-top:8px"><Btn id="budget-change" onClick={() => X.budgetDialog(s, cat)}>{b ? 'Change amount' : 'Set budget'}</Btn>
          {b && <Btn ghost onClick={async () => { if (await confirmDialog('Delete the budget?', '', 'Delete', true)) await write(() => A.store.setBudget(cat, null)) }}>Delete</Btn>}</div>
      </Card>
      {bars.length >= 2 && <><Section>Previous cycles</Section><Card><BarChart bars={bars} limit={b?.limit} />
        <div class="sub">{bars.some((x) => (x.fixed ?? 0) !== 0) ? 'Grey: recurring payments · colour: other spending. ' : ''}{b ? 'Bars over the dashed line: more than the current budget. ' : 'No budget set. '}“now” is the running cycle.</div></Card></>}
      <Card><ActionRow label="＋ Add bookings to this budget" sub="move bookings of this cycle from other categories here" onClick={() => open({ t: 'budgetAdd', cat })} /></Card>
      <TxList s={s} title="In the budget this cycle" txs={inBudget} />
      {inBudget.length > 0 ? <div class="sub" style="padding:2px 16px">Tap a booking to move it to another category (or to a recurring payment).</div> : <div class="sub big" style="padding:8px 16px">No bookings in this category in this cycle yet.</div>}
      {refunds.length > 0 && <><Section>Money back ({refunds.length}) · {money(refunds.reduce((a, r) => a + psReceived(r), 0), true)} received</Section><Card>
        {refunds.map((ps) => { const o = byId.get(ps.plan.origin)!; return <Row label={'↺ ' + Keys.display(o)} value={`${money(psReceived(ps))} of ${money(ps.plan.amount)}`} color={psOpen(ps) ? 'green' : 'muted'}
          sub={`paid ${money(o.amount, true)} on ${date(o.date)} · counts ${money(o.amount + ps.plan.amount, true)} · ${X.planStatusText(ps, fc.today)}`} onClick={() => open({ t: 'plan', id: ps.plan.id })} /> })}</Card>
        <div class="sub" style="padding:2px 16px">The part that comes back is not in the budget, nor is the money when it comes. Open one to match or close it.</div></>}
    </PageFrame>
  )
}

export function BudgetAddPage({ s, cat }: { s: State; cat: string }) {
  const cand = s.txs.filter((t) => { const b = s.fc.buckets.get(t.id); return (b === 'VARIABLE' || b === 'FIXED_PAID') && s.cat.of(t) !== cat })
  return <PageFrame title={`Add to ${Categories.name(cat)}`}>
    <div class="sub big" style="padding:4px 16px">Bookings of this cycle from other categories. Tap one to move it into {Categories.name(cat)} — only this booking, all from its counterparty, or all similar ones.</div>
    <SearchableTxList s={s} hint="Search name, purpose, amount" empty="Nothing to add." list={(q) => (q === '' ? cand : cand.filter((t) => searchMatches(t, q, Categories.name(s.cat.of(t)))))}
      sub={(t) => `${date(t.date)} · ${Categories.name(s.cat.of(t))}`} onPick={(t) => X.applyCategory(t, cat)} />
  </PageFrame>
}

export function CarryReviewPage({ s }: { s: State }) {
  return <PageFrame title="Budgets of the last cycle">
    {s.carryPending.length === 0 ? <div class="sub big" style="padding:8px 16px">Nothing to decide.</div> : <>
      <div class="sub big" style="padding:4px 16px">Cycle {cycleText({ start: s.carryPending[0].start, end: s.carryPending[0].end, mode: 'SALARY', salary: null })}. An overrun carried makes the next budgets smaller and is made up in the Spielraum; a leftover carried makes them bigger.</div>
      <Card>{s.carryPending.map((r) => {
        const result = r.limit - r.spent, over = result < 0
        return <Row label={Categories.name(r.category)} value={over ? `${money(-result)} over` : `${money(result)} left`} color={over ? 'red' : 'green'} sub={`spent ${money(r.spent)} of ${money(r.limit)} · tap to decide`} onClick={async () => {
          const k = await choose(`${Categories.name(r.category)}: ${over ? `${money(-result)} over` : `${money(result)} left`}`, ['Carry into the next cycle', 'Spread over the next 2 cycles', 'Spread over the next 3 cycles', 'Don\'t carry'])
          if (k !== undefined) await write(() => A.store.setSetting(Carry.key(r.category, r.start), k === 3 ? Carry.value(0, 0) : Carry.value(result, k + 1)))
        }} />
      })}</Card>
      <Btn block ghost onClick={() => write(async () => { for (const r of s.carryPending) await A.store.setSetting(Carry.key(r.category, r.start), Carry.value(0, 0)) })}>Don't carry any</Btn></>}
  </PageFrame>
}

// ---------------------------------------------------------------- review "Other"
export function ReviewPage({ s }: { s: State }) {
  const other = s.txs.filter((t) => s.cat.of(t) === OTHER)
  const g = new Map<string, Tx[]>()
  for (const t of other) (g.get(Keys.group(t)) ?? g.set(Keys.group(t), []).get(Keys.group(t))!).push(t)
  const groups = [...g.entries()].sort((a, b) => b[1].reduce((s2, t) => s2 + abs(t.amount), 0) - a[1].reduce((s2, t) => s2 + abs(t.amount), 0))
  return <PageFrame title="Review “Other”">
    {other.length > 0 && <div style="display:flex;gap:8px;padding:4px 12px"><Btn ghost id="ai-share" onClick={() => X.shareForAi(s)}>Share for AI…</Btn><Btn ghost id="ai-import" onClick={() => X.importAiAnswer()}>Import AI answer</Btn></div>}
    <div class="sub big" style="padding:4px 16px 8px">{groups.length === 0 ? 'Nothing left in “Other”. 🎉' : `${other.length} bookings from ${groups.length} counterparties. Tap one to choose a category for all its bookings (also future ones). To change a single booking, open it with ›.`}</div>
    {groups.length > 0 && <Card>{groups.map(([key, list], i) => {
      const latest = list[0], sum = list.reduce((a, t) => a + t.amount, 0)
      return <>{i > 0 && <Divider />}<div class="row" style="padding:0"><Row label={Keys.display(latest)} value={money(sum, true)} color={amountClass(sum)} sub={`${list.length} booking${list.length === 1 ? '' : 's'} · last ${date(latest.date)}${latest.purpose.trim() ? ` · ${latest.purpose.slice(0, 40)}` : ''}`}
        onClick={async () => { const c = await X.pickCategory(`Category for “${Keys.display(latest)}”`, false); if (c) await write(() => A.store.setRule(key, c)) }} />
        <button class="chip accent" style="font-size:20px" onClick={() => open({ t: 'booking', id: latest.id })}>›</button></div></>
    })}</Card>}
  </PageFrame>
}

// ---------------------------------------------------------------- wealth & liquidity
export function WealthPage({ s }: { s: State }) {
  const w = wealthSummary(s.accounts, s.data.assets, s.fc.today)
  const hist = wealthHistory(s.data.assetValues)
  return <PageFrame title="Wealth & liquidity">
    <Card><Row label="Total" value={money(w.total)} bold /><div class="sub">Not part of the Spielraum. Values of investments are entered by hand — update them when you look into the broker's app.</div></Card>
    {hist.length >= 2 && <ChartCard title="Investments & savings over time" pts={hist} color="var(--green)" dots={hist.length <= 40} />}
    {assetKinds.map((kind) => {
      const assets = s.data.assets.filter((a) => a.kind === kind)
      const accs = kind === 'CASH' ? s.accounts.filter((a) => a.currency === 'EUR') : []
      if (!assets.length && !accs.length) return null
      const sum = assets.reduce((a, x) => a + x.value, 0) + accs.reduce((a, x) => a + (x.balance ?? 0), 0)
      return <><Section>{ASSET_LABEL[kind]} · {money(sum)}</Section><Card>
        {accs.map((a) => <Row label={a.name} value={a.balance !== null ? money(a.balance) : '–'} sub={`bank account · ${a.include ? 'in the Spielraum' : 'not in the Spielraum'} · ${date(a.balanceDate)}`} onClick={() => X.accountOptions(a)} />)}
        {assets.map((a) => { const age = daysBetween(a.asOf, s.fc.today); return <Row label={a.name} value={money(a.value)} sub={<span class={age > ASSET_STALE ? 'red' : ''}>{`as of ${date(a.asOf)}${age > ASSET_STALE ? ' · please update' : ''}${a.note.trim() ? ` · ${a.note}` : ''}`}</span>} onClick={() => X.assetOptions(a)} /> })}</Card></>
    })}
    <Card><ActionRow label="＋ Add investment or savings" sub="e.g. Scalable cash, Scalable portfolio, Quirion" onClick={() => X.assetForm(null)} /></Card>
  </PageFrame>
}

// ---------------------------------------------------------------- liquidity forecast
export function LiquidityPage({ s }: { s: State }) {
  const fc = s.fc
  const proj = computeProjection(fc, s.recs, s.data.txs, s.data.budgets)
  const last = proj.points[proj.points.length - 1]
  const markers = fc.plans.filter((p) => psOpen(p) && p.plan.date <= last.date).map((p) => ({ date: p.plan.date < fc.today ? fc.today : p.plan.date, label: p.plan.name }))
  const net = fc.fixedMonthlyIn + fc.fixedMonthlyOut - proj.monthlyBudgets
  return <PageFrame title="Liquidity forecast">
    <Card><Row label="Balance today" value={money(fc.balance)} color={fc.balance < 0 ? 'red' : ''} sub={`data as of ${date(fc.asOf)}`} />
      <Row label="Lowest point" value={money(proj.low.balance)} color={proj.low.balance < 0 ? 'red' : ''} sub={`on ${date(proj.low.date)}`} />
      <Row label="In 6 months" value={money(last.balance)} color={amountClass(last.balance - fc.balance)} sub={date(last.date)} /></Card>
    <ChartCard title="Balance, next 6 months" pts={proj.points.map((p) => [p.date, p.balance] as [D, number])} markers={markers} color={proj.low.balance < 0 ? 'var(--red)' : 'var(--accent)'} zero dots={false} />
    <Section>Assumptions per month</Section>
    <Card><Row label="Recurring income" value={money(fc.fixedMonthlyIn, true)} color="green" sub="confirmed, constant" />
      <Row label="Fixed costs" value={money(fc.fixedMonthlyOut, true)} color="red" sub="confirmed, until their end date" />
      <Row label="Budgets" value={money(-proj.monthlyBudgets, true)} color="red" sub={proj.monthlyBudgets === 0 ? 'none set — variable spending is missing' : 'beyond their recurring payments, spent evenly over the days'} /><Divider />
      <Row label="Per month" value={money(net, true)} color={amountClass(net)} bold />
      <ActionRow label="Budgets" sub={proj.monthlyBudgets === 0 ? 'tip: “Use average spending as budgets”' : 'change them'} onClick={() => goTab(2)} /></Card>
    <Section>End of month</Section>
    <Card>{monthEnds(proj).map((p) => <Row label={`${['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'][+p.date.slice(5, 7) - 1]} ${p.date.slice(0, 4)}`} value={money(p.balance)} color={p.balance < 0 ? 'red' : ''} sub={date(p.date)} />)}</Card>
    <div class="sub big" style="padding:8px 16px">Only confirmed recurring items and your budgets are projected; other income and spending are not. Overdue items count today.</div>
  </PageFrame>
}
