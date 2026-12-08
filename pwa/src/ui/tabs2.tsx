import { useState } from 'preact/hooks'
import { Categories, Keys, OTHER } from '../core/categories'
import { BUCKET_LABEL } from '../core/forecast'
import { TREAT_SHORT, type Tx } from '../core/model'
import { type PlanState, isRefund, psOpen, psRemaining, psStatus } from '../core/planned'
import { amountMatches, searchMatches } from '../core/search'
import { Text } from '../core/text'
import { type State, cycleText } from '../data/compute'
import { A, notify, open } from './ctx'
import { Card, Chip, Chips, Row, amountClass, choose } from './kit'
import { date, money } from './format'
import * as X from './actions'

const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December']
const SORTS = ['Newest first', 'Oldest first', 'Amount: lowest first', 'Amount: highest first', 'Name A–Z', 'Name Z–A']

export function TransactionsTab({ s }: { s: State }) {
  const f = A.tx
  const [limit, setLimit] = useState(150)
  const set = (p: Partial<typeof f>) => { A.tx = { ...A.tx, ...p }; setLimit(150); notify() }
  const any = f.cat !== null || f.dir !== 0 || f.treat !== 0 || f.bucket !== null || f.range !== null || f.query.trim() !== '' || f.plans !== 0
  const others = s.txs.filter((t) => s.cat.of(t) === OTHER).length
  const head = (
    <>
      <div style="padding:6px 12px 4px"><input type="search" id="tx-search" placeholder="Search name, purpose, amount" value={f.query} onInput={(e) => set({ query: (e.target as HTMLInputElement).value })} /></div>
      <Chips>
        <Chip on={f.cat !== null} onClick={async () => { if (f.cat !== null) set({ cat: null }); else { const c = await X.pickCategory('Show category', false); if (c) set({ cat: c }) } }}>{f.cat === null ? 'Category ▾' : `✕ ${Categories.name(f.cat)}`}</Chip>
        {any && <Chip kind="accent" onClick={() => set({ cat: null, dir: 0, treat: 0, bucket: null, range: null, query: '', plans: 0, rangeLabel: '' })}>✕ Clear all</Chip>}
        <Chip onClick={async () => { const i = await choose('Sort', SORTS); if (i !== undefined) set({ sort: i }) }}>⇅ {SORTS[f.sort]}</Chip>
        {f.bucket && <Chip kind="accent" onClick={() => set({ bucket: null })}>✕ {BUCKET_LABEL[f.bucket]}</Chip>}
        <Chip on={f.dir !== 0} onClick={async () => { if (f.dir !== 0) set({ dir: 0 }); else { const i = await choose('Show', ['Incoming payments', 'Outgoing payments']); if (i !== undefined) set({ dir: i === 0 ? 1 : -1 }) } }}>{f.dir === 1 ? '✕ Incoming' : f.dir === -1 ? '✕ Outgoing' : 'In / out ▾'}</Chip>
        <Chip on={f.plans !== 0} onClick={async () => { if (f.plans !== 0) set({ plans: 0 }); else { const i = await choose('Planned & expected (all dates)', ['Open (still expected)', 'Matched, done or closed', 'All']); if (i !== undefined) set({ plans: i + 1 }) } }}>{['📅 Planned ▾', '✕ Planned: open', '✕ Planned: matched / done', '✕ Planned & expected'][f.plans]}</Chip>
        <Chip on={f.treat !== 0} onClick={async () => { if (f.treat !== 0) set({ treat: 0 }); else { const i = await choose('Show', ['Counted in the Spielraum', 'Not in the Spielraum (ignored, money expected back, put aside)', 'Money back: expected for or received']); if (i !== undefined) set({ treat: i + 1 }) } }}>{['Spielraum ▾', '✕ In the Spielraum', '✕ Not in the Spielraum', '✕ Money back'][f.treat]}</Chip>
        <Chip on={f.range !== null} onClick={async () => {
          if (f.range) return set({ range: null })
          const months = [...new Set(s.txs.map((t) => t.date.slice(0, 7)))]
          const labels = [`This cycle (${cycleText(s.fc.cycle)})`, ...months.map((m) => `${MONTHS[+m.slice(5) - 1]} ${m.slice(0, 4)}`)]
          const i = await choose('Period', labels); if (i === undefined) return
          if (i === 0) set({ range: [s.fc.cycle.start, s.fc.cycle.end], rangeLabel: 'This cycle' })
          else { const m = months[i - 1]; const y = +m.slice(0, 4), mo = +m.slice(5); const last = new Date(y, mo, 0).getDate(); set({ range: [`${m}-01`, `${m}-${String(last).padStart(2, '0')}`], rangeLabel: labels[i] }) }
        }}>{f.range ? `✕ ${f.rangeLabel}` : 'Period ▾'}</Chip>
        {others > 0 && <Chip kind="accent" onClick={() => open({ t: 'review' })}>Review “Other” ({others})</Chip>}
      </Chips>
    </>
  )
  if (f.plans !== 0) return <PlansList s={s} head={head} />
  const refundIds = new Set(s.fc.plans.filter((p) => isRefund(p.plan)).flatMap((p) => [...p.txs.map((t) => t.id), p.plan.origin]))
  let items = s.txs.filter((t) =>
    (f.cat === null || s.cat.of(t) === f.cat) && (f.dir === 1 ? t.amount > 0 : f.dir === -1 ? t.amount < 0 : true) &&
    (f.treat === 1 ? s.treat.of(t) === 'COUNT' && s.fc.countedPart.get(t.id) !== 0 && !s.fc.buckets.has('~') : f.treat === 2 ? s.treat.of(t) !== 'COUNT' || s.fc.countedPart.has(t.id) || s.fc.buckets.get(t.id) === 'EXCLUDED' : f.treat === 3 ? refundIds.has(t.id) : true) &&
    (f.bucket === null || s.fc.buckets.get(t.id) === f.bucket) && (f.range === null || (t.date >= f.range[0] && t.date <= f.range[1])) && searchMatches(t, f.query, Categories.name(s.cat.of(t))))
  if (f.sort === 1) items = items.slice().reverse()
  else if (f.sort === 2) items = items.slice().sort((a, b) => a.amount - b.amount)
  else if (f.sort === 3) items = items.slice().sort((a, b) => b.amount - a.amount)
  else if (f.sort === 4 || f.sort === 5) { const k = (t: Tx) => Text.fold(Keys.display(t)); items = items.slice().sort((a, b) => (k(a) < k(b) ? -1 : k(a) > k(b) ? 1 : 0) * (f.sort === 4 ? 1 : -1)) }
  return (
    <div class="col">{head}
      <div class="sub" style="padding:2px 16px 4px" id="tx-summary">{items.length} bookings · sum {money(items.reduce((a, t) => a + t.amount, 0), true)}</div>
      <Card id="tx-list">{items.length === 0 && <div class="sub big">No bookings.</div>}
        {items.slice(0, limit).map((t) => {
          const cat = s.cat.of(t), ps = s.planOf.get(t.id), tr = s.treat.of(t)
          return <div class="row click" data-tx={t.id} onClick={() => open({ t: 'booking', id: t.id })} style="padding:7px 0">
            <div class="l"><div class="t" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis">{Keys.display(t)}</div>
              <div class="sub" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis">{(TREAT_SHORT[tr] ? TREAT_SHORT[tr] + ' ' : '') + (ps ? X.planIcon(ps.plan) + ps.plan.name + ' · ' : '')}{date(t.date)} · {Categories.name(cat)} · {s.accountName.get(t.account) ?? t.account}</div></div>
            <div class={`v mono ${cat === 'transfer' ? 'muted' : amountClass(t.amount)}`}>{money(t.amount, true)}</div></div>
        })}
        {items.length > limit && <button class="chip" style="margin:8px auto;display:block" onClick={() => setLimit(limit + 300)}>Show more ({items.length - limit})</button>}
      </Card>
    </div>
  )
}

function PlansList({ s, head }: { s: State; head: preact.ComponentChildren }) {
  const f = A.tx, today = s.fc.today, q = f.query.trim()
  const items = s.fc.plans.filter((ps) => (f.plans === 1 ? psOpen(ps) : f.plans === 2 ? !psOpen(ps) : true) &&
    (q === '' || Text.fold(ps.plan.name + ' ' + ps.plan.hint + ' ' + Categories.name(ps.plan.category)).includes(Text.fold(q)) || amountMatches(ps.plan.amount, q)))
    .sort((a, b) => (f.plans === 1 ? (a.plan.date < b.plan.date ? -1 : 1) : (a.plan.date < b.plan.date ? 1 : -1)))
  const openN = items.filter(psOpen)
  return <div class="col">{head}
    <div class="sub" style="padding:2px 16px 4px">{items.length} planned &amp; expected · {openN.length} open{openN.length > 0 && ` · ${money(openN.reduce((a, p) => a + psRemaining(p), 0), true)} still expected`}</div>
    {items.length === 0 ? <div class="sub big" style="padding:8px 16px">Nothing here. Plan a payment with ＋ Plan on the overview, or open a payment → “Expect money back…”.</div> :
      <Card>{items.map((ps: PlanState) => { const st = psStatus(ps, today)
        return <Row label={X.planIcon(ps.plan) + ps.plan.name} value={money(ps.plan.amount, true)} color={psOpen(ps) ? amountClass(ps.plan.amount) : 'muted'}
          sub={<span class={st === 'overdue' || st === 'closed short' ? 'red' : ''}>{X.planStatusText(ps, today) + ' · ' + Categories.name(ps.plan.category)}</span>} onClick={() => open({ t: 'plan', id: ps.plan.id })} /> })}</Card>}
  </div>
}
