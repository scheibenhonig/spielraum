import { t as T, tr as TR } from '../i18n'
import { type D, daysBetween, minusDays, plusMonths } from '../core/dates'
import { Categories, Keys } from '../core/categories'
import { cumulative, cycleNets, deficitMonths, type CycleNet, type DeficitPlan, deficitValue, repaidSoFar, savingIdeas } from '../core/deficit'
import { isManual } from '../core/manual'
import { type Tx } from '../core/model'
import { matches } from '../core/recurring'
import { type Reserve, reserveKey, reserveLeft, reserveValue, released, totalReserved } from '../core/reserve'
import { Text } from '../core/text'
import { type State, K } from '../data/compute'
import { A, appToday, open, write, back } from './ctx'
import { needs, Btn, Card, Chip, Divider, Row, Section, amountClass, choose, confirmDialog, form, message, toast, Note } from './kit'
import { date, day, eurosInput, money, monthShort } from './format'
import { ActionRow, PageFrame } from './pages'
import { askAmount, showTx } from './actions'
import { potsSpendingIn } from '../core/pots'
import { BETA } from '../channel'
import { potWizard } from './pots'
import { monthName } from './format'

const abs = Math.abs

// ---------------------------------------------------------------- put money aside
const MIN_CANDIDATE = 50000

/** a booking of money that came in, which is not salary, a transfer or money back */
export function isAsideCandidate(s: State, t: Tx): boolean {
  if (t.amount < MIN_CANDIDATE) return false
  const c = s.cat.of(t)
  if (c === 'transfer' || c === 'reimbursement' || c === 'taxrefund') return false
  if (s.treat.of(t) !== 'COUNT') return false
  if (s.fc.countedPart.has(t.id) || s.planOf.has(t.id)) return false
  if (s.reserves.some((r) => r.tx === t.id)) return false
  if (s.recs.some((r) => r.status === 'CONFIRMED' && matches(t, r))) return false
  return true
}

/** "Plan this money…": put all or a part of an incoming booking aside, so it does not raise the Spielraum */
export async function planMoney(s: State, t: Tx) {
  const existing = s.reserves.find((r) => r.tx === t.id)
  const r = await form(existing ? T('Change the money put aside') : T('Plan this money'), [
    { key: 'amount', label: T('Put aside (€)'), type: 'number', value: eurosInput(existing?.amount ?? t.amount), hint: T`of ${money(t.amount)} — the rest counts as income of this cycle` },
    { key: 'name', label: T('What for / from whom'), value: existing?.name ?? Keys.display(t) },
    { key: 'note', label: T('Note (optional)'), value: existing?.note ?? '' },
  ], { ok: existing ? T('Save') : T('Put aside'), neutral: existing ? T('Count it again') : T('Count as income'),
    text: T`${Keys.display(t)} · ${money(t.amount, true)} on ${date(t.date)}\n\nMoney put aside stays in your balance, but not in the Spielraum — as if it were not there. Release parts of it later, whenever you want to use them.`,
    validate: (v) => { const c = Text.cents(v.amount as string); return c === null || c <= 0 ? { amount: T('Please enter an amount.') } : c > t.amount ? { amount: T`At most ${money(t.amount)}.` } : null } })
  if (!r) return
  if ('neutral' in r) {
    if (existing) await write(() => A.store.setSetting(reserveKey(existing.id), null))
    else await write(() => A.store.setSetting(`aside_skip:${t.id}`, '1'))
    return
  }
  const amount = Math.min(abs(Text.cents(r.amount as string)!), t.amount)
  const rs: Reserve = existing ? { ...existing, amount, name: (r.name as string).trim() || existing.name, note: (r.note as string).trim() }
    : { id: `r${Date.now().toString(36)}`, name: (r.name as string).trim() || Keys.display(t), amount, date: t.date, tx: t.id, plan: '', note: (r.note as string).trim(), releases: [] }
  await write(() => A.store.setSetting(reserveKey(rs.id), reserveValue(rs)))
  toast(T`${money(amount)} put aside`)
}

/** booking page: income that can be planned */
export function PlanMoneyRow({ s, t }: { s: State; t: Tx }) {
  const rs = s.reserves.find((r) => r.tx === t.id)
  if (t.amount <= 0 || isManual(t) && false) return null
  return rs
    ? <ActionRow label={T`💰 ${money(rs.amount)} put aside: ${rs.name}`} sub={T`${money(reserveLeft(rs))} still set aside · tap to change`} onClick={() => planMoney(s, t)} />
    : <ActionRow label={T('💰 Plan this money…')} sub={T('put it aside so it does not raise this cycle\'s Spielraum')} onClick={() => planMoney(s, t)} />
}

export function reserveTodo(s: State): [string, () => void] | null {
  const cands = s.txs.filter((t) => t.date >= minusDays(s.fc.today, 30) && isAsideCandidate(s, t) && s.settings[`aside_skip:${t.id}`] === undefined)
  if (!cands.length) return null
  const t = cands[0]
  return [T`💰 ${money(t.amount)} came in: plan it`, () => planMoney(s, t)]
}

// ---------------------------------------------------------------- overview cards
const netCache = new WeakMap<State, CycleNet[]>()
export function netsOf(s: State): CycleNet[] {
  let n = netCache.get(s)
  if (!n) {
    const year = s.today.slice(0, 4)
    const dataEnd = s.fc.asOf
    const day0 = parseInt(s.settings[K.CYCLE_DAY] ?? '1', 10) || 1
    const aside = Object.fromEntries(s.reserves.filter((r) => r.tx).map((r) => [r.tx, r.amount]))
    n = cycleNets({ accounts: s.accounts, txs: s.data.txs, recs: s.recs, category: s.cat.of, treat: s.treat.of, plans: s.data.plans, aside }, s.fc.cycle, day0, `${year}-01-01`, dataEnd,
      (c) => potsSpendingIn(s.pots, s.potRows, c.start))
    netCache.set(s, n)
  }
  return n
}

export function ReserveOverview({ s }: { s: State }) {
  const total = totalReserved(s.reserves)
  const nets = netsOf(s)
  const done = nets.filter((n) => !n.running)
  const cum = cumulative(nets)
  const plansLeft = s.deficitPlans.length
  const aside = s.fc.plannedOpenAside
  if (!total && !s.fc.setAside && !aside && done.length === 0 && !plansLeft) return null
  return (
    <div>
      <Section>{T('Set aside & deficit')}</Section>
      <Card id="reserve-card" onClick={() => open({ t: 'reserve' })}>
        <Row label={T('💰 Set aside')} value={money(total)} sub={total === 0 ? T('nothing put aside — gifts and one-off money can wait here') : T`not in the Spielraum${s.fc.reserveReleased ? T` · ${money(s.fc.reserveReleased)} released this cycle` : ''}${aside ? T` · ${money(aside)} expected` : ''}`} />
        {done.length > 0 && <Row label={T('📉 Result this year')} value={money(cum, true)} color={cum < 0 ? 'red' : 'green'} sub={T`${done.length} complete cycle${done.length === 1 ? '' : 's'} · income against spending`} onClick={() => open({ t: 'deficit' })} />}
        {s.fc.deficitRepay !== 0 && <Row label={T('Deficit repayment')} value={money(s.fc.deficitRepay, true)} color="red" sub={T('part of this cycle\'s Spielraum goes to pay the deficit back')} onClick={() => open({ t: 'deficit' })} />}
      </Card>
    </div>
  )
}

// ---------------------------------------------------------------- reserve page
export function ReservePage({ s }: { s: State }) {
  const total = totalReserved(s.reserves)
  const byId = new Map(s.data.txs.map((t) => [t.id, t]))
  const cands = s.txs.filter((t) => isAsideCandidate(s, t) && t.date >= minusDays(s.fc.today, 120)).slice(0, 6)
  const planned = s.fc.plans.filter((p) => p.plan.setAside && p.plan.amount > 0 && !p.txs.length)
  return (
    <PageFrame title={T('Set aside')}>
      <Card id="reserve-total">
        <div class="sub big">{T('Put aside virtually')}</div>
        <div class={`big-amount mono`}>{money(total)}</div>
        <div class="sub big">{T`${total === 0 ? T('Nothing yet.') : T('Still in your balance, but not part of the Spielraum.')} Gifts and one-off money can wait here, so a single big booking does not make a single month look rich.`}</div>
        {s.fc.setAside > 0 && <Row label={T('Put aside from this cycle\'s bookings')} value={money(s.fc.setAside)} color="muted" />}
        {s.fc.reserveReleased > 0 && <Row label={T('Released into this cycle')} value={money(s.fc.reserveReleased, true)} color="green" sub={T('raises this cycle\'s Spielraum')} />}
      </Card>
      {s.reserves.length > 0 && <><Section>{T`Your reserves (${s.reserves.length})`}</Section><Card>
        {s.reserves.map((r, i) => {
          const t = byId.get(r.tx)
          return <>{i > 0 && <Divider />}<Row label={`💰 ${r.name}`} value={money(reserveLeft(r))} color={reserveLeft(r) > 0 ? '' : 'muted'}
            sub={T`${money(r.amount)} put aside on ${date(r.date)}${released(r) > 0 ? T` · ${money(released(r))} released` : ''}${t ? T` · from ${Keys.display(t)}` : ''}${r.note ? ` · ${r.note}` : ''}`} onClick={() => reserveOptions(s, r)} /></>
        })}</Card></>}
      {planned.length > 0 && <><Section>{T('Expected, to be put aside')}</Section><Card>
        {planned.map((p) => <Row label={`📅 ${p.plan.name}`} value={money(p.plan.amount, true)} color="green" sub={T`due ${date(p.plan.date)} · put aside automatically when it arrives`} onClick={() => open({ t: 'plan', id: p.plan.id })} />)}</Card></>}
      {cands.length > 0 && <><Section>{T('Money that came in')}</Section><Card>
        {cands.map((t) => <Row label={Keys.display(t)} value={money(t.amount, true)} color="green" sub={T`${date(t.date)} · tap to put it aside`} onClick={() => planMoney(s, t)} />)}</Card></>}
      <Card>
        <ActionRow label={T('＋ Expect money to put aside')} sub={T('e.g. a gift of 10.000 € that is coming: it will not raise the Spielraum')} onClick={() => planExpectedGift(s)} />
        <ActionRow label={T('Result this year & deficit')} sub={T('income against spending, and paying a deficit back')} onClick={() => open({ t: 'deficit' })} />
      </Card>
    </PageFrame>
  )
}

async function planExpectedGift(s: State) {
  const { planForm } = await import('./actions')
  // a fresh income plan that is put aside on arrival
  const r = await form(T('Expect money to put aside'), [
    { key: 'name', label: T('What, e.g. Gift from Oma') }, { key: 'amount', label: T('Amount (€)'), type: 'number' },
    { key: 'date', label: T('Expected by'), type: 'date', value: plusMonths(s.today, 1) }], {
    ok: T('Save'), text: T('It shows up as expected money and in the liquidity forecast, but never raises the Spielraum. When a matching booking arrives it is put aside automatically.'),
    validate: (v) => needs(v, { name: 'text', amount: 'amount' }) })
  if (!r || !('name' in r)) return
  const { planned } = await import('../core/planned')
  const d = (r.date as string) || plusMonths(s.today, 1)
  await write(() => A.store.savePlan(planned({ id: `p${Date.now()}`, name: (r.name as string).trim(), amount: abs(Text.cents(r.amount as string)!), date: d, start: appToday() < d ? appToday() : d, setAside: true })))
  void planForm
}

async function reserveOptions(s: State, r: Reserve) {
  const t = s.data.txs.find((x) => x.id === r.tx)
  const opts = [T('Release into this cycle…'), T('Rename / note…'), ...(t ? [T('Open the booking')] : []), T('Count it as income again (delete)')]
  const i = await choose(`💰 ${r.name}`, opts, { text: T`${money(reserveLeft(r))} of ${money(r.amount)} still set aside.` })
  if (i === undefined) return
  const o = i === 0 ? 'release' : i === 1 ? 'rename' : t && i === 2 ? 'open' : 'delete'
  if (o === 'release') {
    const left = reserveLeft(r)
    if (left <= 0) return message(T('Release'), T('Nothing left to release.'))
    const a = await askAmount(T('Release into this cycle'), left, T`Up to ${money(left)}. The amount raises this cycle's Spielraum (it is then money you may spend).`)
    if (typeof a !== 'number') return
    const amt = Math.min(abs(a), left)
    if (amt <= 0) return
    await write(() => A.store.setSetting(reserveKey(r.id), reserveValue({ ...r, releases: [...r.releases, { date: s.today, amount: amt }] })))
    toast(T`${money(amt)} released into this cycle`)
  } else if (o === 'rename') {
    const f = await form(T('Reserve'), [{ key: 'name', label: T('Name'), value: r.name }, { key: 'note', label: T('Note'), value: r.note }])
    if (f && 'name' in f) await write(() => A.store.setSetting(reserveKey(r.id), reserveValue({ ...r, name: (f.name as string).trim() || r.name, note: (f.note as string).trim() })))
  } else if (o === 'open') open({ t: 'booking', id: r.tx })
  else if (await confirmDialog(T('Delete this reserve?'), T`The ${money(r.amount)} count as income of ${date(r.date)} again (in the cycle it came in).`, T('Delete'), true)) {
    await write(async () => { await A.store.setSetting(reserveKey(r.id), null); if (r.tx) await A.store.setSetting(`aside_skip:${r.tx}`, '1') })
  }
}

// ---------------------------------------------------------------- deficit page
function NetBars({ nets }: { nets: CycleNet[] }) {
  const W = 640, H = 170, top = 18, bottom = H - 22, mid = (top + bottom) / 2
  const max = Math.max(1, ...nets.map((n) => abs(n.net)))
  const slot = W / Math.max(nets.length, 1)
  let c = 0
  const cum = nets.map((n) => (n.running ? null : (c += n.net)))
  const cmax = Math.max(1, ...cum.map((v) => abs(v ?? 0)))
  const yv = (v: number) => mid - ((mid - top) * v) / max
  const yc = (v: number) => mid - ((mid - top) * v) / Math.max(max, cmax)
  const path = cum.map((v, i) => (v === null ? null : `${i && cum[i - 1] !== null ? 'L' : 'M'}${slot * i + slot / 2} ${yc(v)}`)).filter(Boolean).join(' ')
  return (
    <svg class="chart" viewBox={`0 0 ${W} ${H}`} id="net-chart" role="img" aria-label={T('Result per cycle')}>
      <line x1="0" x2={W} y1={mid} y2={mid} stroke="var(--line)" />
      {nets.map((n, i) => {
        const x0 = slot * i + slot * 0.2, w = slot * 0.6
        const y = yv(n.net)
        return <g>
          <rect x={x0} y={n.net >= 0 ? y : mid} width={w} height={Math.max(1, abs(y - mid))} rx="3" fill={n.net >= 0 ? 'var(--green)' : 'var(--red)'} opacity={n.running ? 0.45 : 1} />
          <text x={x0 + w / 2} y={H - 6} text-anchor="middle" font-size="10.5" fill="var(--sub)">{monthShort(n.cycle.start)}</text>
          <text x={x0 + w / 2} y={n.net >= 0 ? y - 3 : Math.min(y + 12, H - 19)} text-anchor="middle" font-size="10" fill="var(--text)">{money(n.net).replace(',00', '')}</text></g>
      })}
      {path && <path d={path} fill="none" stroke="var(--accent)" stroke-width="2" stroke-dasharray="5 3" />}
    </svg>
  )
}

export function DeficitPage({ s }: { s: State }) {
  const nets = netsOf(s)
  const done = nets.filter((n) => !n.running)
  const run = nets.find((n) => n.running)
  const cum = cumulative(nets), defM = deficitMonths(nets)
  const startsNow = [s.fc.cycle.start, ...s.prevStarts]
  const fixedCats = new Set(s.recs.filter((r) => r.status === 'CONFIRMED' && r.sign < 0).map((r) => r.category))
  const ideas = savingIdeas(s.avg, s.data.budgets, new Set(['housing', 'insurance']), 10)
  const monthlySave = ideas.reduce((a, i) => a + i.saves, 0)
  const deficit = Math.max(0, -cum)
  const active = s.deficitPlans
  const open_ = active.reduce((a, p) => a + (p.amount - repaidSoFar(p, startsNow)), 0)
  /** the part of the deficit no repayment plan covers yet */
  const unplanned = Math.max(0, deficit - open_)
  // beta: deficit pots instead of repayment plans
  const deficitPots = s.pots.filter((p) => p.from === '' && p.closed === null)
  const deficitLeft = Math.max(0, deficit - deficitPots.reduce((a, p) => a + (p.goal ?? 0), 0))
  return (
    <PageFrame title={T('Result this year')}>
      <Card id="deficit-summary">
        <div class="sub big">{T`Since 1 January · ${done.length} complete cycle${done.length === 1 ? '' : 's'}`}</div>
        <div class={`big-amount mono ${cum < 0 ? 'red' : 'green'}`} id="deficit-total">{money(cum, true)}</div>
        <div class="sub big">{done.length === 0 ? T('Not enough complete cycles yet.') : cum < 0 ? T`More spent than earned: a deficit of ${money(deficit)}${defM > deficit ? T` (deficit cycles alone: ${money(defM)}; the good ones made up ${money(defM - deficit)})` : ''}.` : T('More earned than spent so far — no deficit.')}</div>
        <div class="sub" style="margin-top:4px">{(BETA ? T('Income against spending per cycle, without transfers and money expected back. Deposits into pots count as spending; what you pay from a pot does not.') : T('Income against spending per cycle, without transfers, money put aside and money expected back.'))}</div>
      </Card>
      {nets.length > 0 && <><Section>{T('Result per cycle')}</Section><Card><NetBars nets={nets} /><div class="sub">{T('Bars: result of the cycle · dashed line: running total · pale bar: the cycle that is still running.')}</div></Card></>}
      {nets.length > 0 && <Card id="deficit-table">
        <div class="row"><div class="l sub" style="font-weight:600">{T('Cycle')}</div><div class="sub v dcol" style="font-weight:600">{T('income')}</div><div class="sub v dcol" style="font-weight:600">{T('spending')}</div><div class="sub v dcol" style="font-weight:600">{T('result')}</div></div>
        {nets.map((n) => <div class="row click" style="padding:6px 0" onClick={() => showTx(null, n.cycle.start, n.cycle.end, monthName(n.cycle.start, plusMonths))}>
          <div class="l"><div class="t month">{monthName(n.cycle.start, plusMonths)}</div><div class="sub">{day(n.cycle.start)} – {day(n.cycle.end)}{n.running && <span class="tag">{T('running')}</span>}</div></div>
          <div class="v mono sub big dcol">{money(n.income)}</div><div class="v mono sub big dcol">{money(n.spending)}</div>
          <div class={`v mono dcol ${amountClass(n.net)}`} style="font-weight:600">{money(n.net, true)}</div></div>)}
        <Divider /><Row label={T('Total (complete cycles)')} value={money(cum, true)} color={cum < 0 ? 'red' : 'green'} bold />
      </Card>}
      {run && <div class="sub" style="padding:2px 16px">{T`The running cycle so far: ${money(run.net, true)} (income ${money(run.income)}, spending ${money(run.spending)}).`}</div>}

      {BETA ? <>
        <Section>{T('Make the deficit up')}</Section>
        <Card id="deficit-plans">
          {deficitPots.map((p) => <Row label={`💰 ${p.name}`} value={money(p.goal ?? 0)} sub={T('a pot · tap to open')} onClick={() => open({ t: 'pot', id: p.id })} />)}
          {deficitPots.length === 0 && <div class="sub big">{deficit > 0 ? T('Spread the deficit over the next cycles with a pot: each cycle pays a part into it until the deficit is made up.') : T('No deficit to make up.')}</div>}
          {deficitLeft >= 100 && <div style="margin-top:8px"><Btn id="deficit-plan" onClick={() => potWizard(s, { name: T('Make up the deficit'), goal: deficitLeft, from: '' })}>{T`Make up ${money(deficitLeft)}…`}</Btn></div>}
        </Card>
      </> : <>
      <Section>{T('Pay the deficit back')}</Section>
      <Card id="deficit-plans">
        {active.length === 0 && <div class="sub big">{deficit > 0 ? T`Spread the deficit over the next cycles: every cycle's Spielraum is smaller by its share, so the account recovers step by step.` : T('No repayment plan.')}</div>}
        {active.map((p) => { const paid = repaidSoFar(p, startsNow)
          return <><Row label={p.name} value={money(p.amount)} sub={T`${p.cycles} cycle${p.cycles === 1 ? '' : 's'} from ${date(p.from)} · ${money(paid)} paid back so far`} onClick={() => deficitOptions(s, p)} /></> })}
        {active.length > 0 && <div class="sub big">{T`Still to pay back: ${money(open_)}`}</div>}
        <div style="margin-top:8px"><Btn id="deficit-plan" onClick={() => planRepayment(s, unplanned)}>{unplanned > 0 ? T`Pay back ${money(unplanned)}…` : T('New repayment…')}</Btn></div>
      </Card>

      </>}
      <Section>{T('Ideas to save')}</Section>
      <Card id="saving-ideas">
        {ideas.length === 0 && <div class="sub big">{T('Not enough spending data yet — import a few months first.')}</div>}
        {ideas.map((i) => <div class="row idea" style="padding:0"><Row label={Categories.name(i.category)} value={T`−${money(i.saves)} / month`} color="green" sub={T`Ø ${money(i.avg)} / month${i.budget !== null ? T` · budget ${money(i.budget)}` : T(' · no budget')} · ${i.cutPct} % less`} onClick={() => open({ t: 'budget', cat: i.category })} />
          <Chip onClick={() => cutBudget(s, i.category, i.avg, i.cutPct)}>{T('Set budget')}</Chip></div>)}
        {ideas.length > 0 && <><Divider /><Row label={T`All ${ideas.length} cut by 10 %`} value={T`−${money(monthlySave)} / month`} color="green" bold
          sub={deficit > 0 && monthlySave > 0 ? T`the deficit of ${money(deficit)} would be gone in about ${Math.ceil(deficit / monthlySave)} month${Math.ceil(deficit / monthlySave) === 1 ? '' : 's'}` : T('and then stays in your account')} />
          <div style="margin-top:6px"><Btn ghost id="cut-all" onClick={() => cutAll(s, ideas.map((i) => [i.category, i.avg] as [string, number]))}>{T('Set all these budgets…')}</Btn></div></>}
        <div class="sub" style="margin-top:6px">{T`Fixed costs (${[...fixedCats].map((c) => Categories.plain(c)).slice(0, 4).join(', ')}${fixedCats.size > 4 ? ' …' : ''}) are not suggested — they change with a contract, not with a budget.`}</div>
      </Card>
    </PageFrame>
  )
}

async function planRepayment(s: State, deficit: number) {
  const r = await form(T('Pay the deficit back'), [
    { key: 'amount', label: T('Amount to pay back (€)'), type: 'number', value: eurosInput(deficit || 0) },
    { key: 'cycles', label: T('Over how many cycles (1–24)'), type: 'number', value: '3' },
    { key: 'from', label: T('Start with'), type: 'select', value: 'next', options: [['this', T`this cycle (${day(s.fc.start)})`], ['next', T`the next cycle (${day(plusDays1(s.fc.end))})`]] },
    { key: 'name', label: T('Name'), value: T`Deficit ${s.today.slice(0, 4)}` },
  ], { ok: T('Start'), text: T('Each cycle a share is subtracted from the Spielraum (line “Deficit repayment”) — like carrying an overrun over several cycles. Nothing is booked: you just plan to spend less.'),
    validate: (v): Record<string, string> | null => { const c = Text.cents(v.amount as string); const n = parseInt(v.cycles as string, 10); return c === null || c <= 0 ? { amount: T('Please enter an amount.') } : !(n >= 1 && n <= 24) ? { cycles: T('Cycles: 1 to 24.') } : null } })
  if (!r || !('amount' in r)) return
  const p: DeficitPlan = { id: `d${Date.now().toString(36)}`, name: (r.name as string).trim() || T('Deficit'), amount: abs(Text.cents(r.amount as string)!), from: r.from === 'this' ? s.fc.start : plusDays1(s.fc.end), cycles: parseInt(r.cycles as string, 10) }
  await write(() => A.store.setSetting(`deficit:${p.id}`, deficitValue(p)))
}
const plusDays1 = (d: D) => { const x = new Date(Date.UTC(+d.slice(0, 4), +d.slice(5, 7) - 1, +d.slice(8, 10) + 1)); return x.toISOString().slice(0, 10) }

async function deficitOptions(s: State, p: DeficitPlan) {
  const i = await choose(p.name, [T('Stop this repayment'), T('Change the number of cycles…')])
  if (i === 0 && await confirmDialog(T('Stop the repayment?'), T('The Spielraum is not reduced any more.'), T('Stop'), true)) await write(() => A.store.setSetting(`deficit:${p.id}`, null))
  if (i === 1) {
    const f = await form(T('Cycles'), [{ key: 'n', label: T('Over how many cycles (1–24)'), type: 'number', value: String(p.cycles) }])
    const n = f && 'n' in f ? parseInt(f.n as string, 10) : NaN
    if (n >= 1 && n <= 24) await write(() => A.store.setSetting(`deficit:${p.id}`, deficitValue({ ...p, cycles: n })))
  }
}

async function cutBudget(s: State, cat: string, avg: number, pct: number) {
  const v = Math.max(1000, Math.round((avg * (100 - pct)) / 100 / 1000) * 1000)
  const cur = s.data.budgets[cat]
  if (cur !== undefined && cur <= v) return message(T('Budget'), T`The budget ${money(cur)} is already below ${money(v)}.`)
  if (await confirmDialog(T`Budget for ${Categories.name(cat)}`, T`Set the budget to ${money(v)} per cycle (${pct} % under the average of ${money(avg)}).${cur !== undefined ? T` Now: ${money(cur)}.` : ''}`, T('Set budget'))) await write(() => A.store.setBudget(cat, v))
}
async function cutAll(s: State, items: [string, number][]) {
  if (!(await confirmDialog(T('Set budgets'), items.map(([c, a]) => `${Categories.name(c)}  ${money(Math.max(1000, Math.round((a * 0.9) / 1000) * 1000))}`).join('\n') + T('\n\n10 % under the average of the last 3 months (rounded to 10 €). Existing budgets that are lower stay.'), T('Set budgets')))) return
  await write(async () => { for (const [c, a] of items) { const v = Math.max(1000, Math.round((a * 0.9) / 1000) * 1000); const cur = s.data.budgets[c]; if (cur === undefined || cur > v) await A.store.setBudget(c, v) } })
}
export { back, Note, daysBetween }
