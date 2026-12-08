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
import { Btn, Card, Chip, Divider, Row, Section, amountClass, choose, confirmDialog, form, message, toast, Note } from './kit'
import { date, day, eurosInput, money, monthShort } from './format'
import { ActionRow, PageFrame } from './pages'
import { askAmount, showTx } from './actions'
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
  const r = await form(existing ? 'Change the money put aside' : 'Plan this money', [
    { key: 'amount', label: 'Put aside (€)', type: 'number', value: eurosInput(existing?.amount ?? t.amount), hint: `of ${money(t.amount)} — the rest counts as income of this cycle` },
    { key: 'name', label: 'What for / from whom', value: existing?.name ?? Keys.display(t) },
    { key: 'note', label: 'Note (optional)', value: existing?.note ?? '' },
  ], { ok: existing ? 'Save' : 'Put aside', neutral: existing ? 'Count it again' : 'Count as income',
    text: `${Keys.display(t)} · ${money(t.amount, true)} on ${date(t.date)}\n\nMoney put aside stays in your balance, but not in the Spielraum — as if it were not there. Release parts of it later, whenever you want to use them.`,
    validate: (v) => { const c = Text.cents(v.amount as string); return c === null || c <= 0 ? 'Please enter an amount.' : c > t.amount ? `At most ${money(t.amount)}.` : null } })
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
  toast(`${money(amount)} put aside`)
}

/** booking page: income that can be planned */
export function PlanMoneyRow({ s, t }: { s: State; t: Tx }) {
  const rs = s.reserves.find((r) => r.tx === t.id)
  if (t.amount <= 0 || isManual(t) && false) return null
  return rs
    ? <ActionRow label={`💰 ${money(rs.amount)} put aside: ${rs.name}`} sub={`${money(reserveLeft(rs))} still set aside · tap to change`} onClick={() => planMoney(s, t)} />
    : <ActionRow label="💰 Plan this money…" sub="put it aside so it does not raise this cycle's Spielraum" onClick={() => planMoney(s, t)} />
}

export function reserveTodo(s: State): [string, () => void] | null {
  const cands = s.txs.filter((t) => t.date >= minusDays(s.fc.today, 30) && isAsideCandidate(s, t) && s.settings[`aside_skip:${t.id}`] === undefined)
  if (!cands.length) return null
  const t = cands[0]
  return [`💰 ${money(t.amount)} came in: plan it`, () => planMoney(s, t)]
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
    n = cycleNets({ accounts: s.accounts, txs: s.data.txs, recs: s.recs, category: s.cat.of, treat: s.treat.of, plans: s.data.plans, aside }, s.fc.cycle, day0, `${year}-01-01`, dataEnd)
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
      <Section>Set aside &amp; deficit</Section>
      <Card id="reserve-card" onClick={() => open({ t: 'reserve' })}>
        <Row label="💰 Set aside" value={money(total)} sub={total === 0 ? 'nothing put aside — gifts and one-off money can wait here' : `not in the Spielraum${s.fc.reserveReleased ? ` · ${money(s.fc.reserveReleased)} released this cycle` : ''}${aside ? ` · ${money(aside)} expected` : ''}`} />
        {done.length > 0 && <Row label="📉 Result this year" value={money(cum, true)} color={cum < 0 ? 'red' : 'green'} sub={`${done.length} complete cycle${done.length === 1 ? '' : 's'} · income against spending`} onClick={() => open({ t: 'deficit' })} />}
        {s.fc.deficitRepay !== 0 && <Row label="Deficit repayment" value={money(s.fc.deficitRepay, true)} color="red" sub="part of this cycle's Spielraum goes to pay the deficit back" onClick={() => open({ t: 'deficit' })} />}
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
    <PageFrame title="Set aside">
      <Card id="reserve-total">
        <div class="sub big">Put aside virtually</div>
        <div class={`big-amount mono`}>{money(total)}</div>
        <div class="sub big">{total === 0 ? 'Nothing yet.' : 'Still in your balance, but not part of the Spielraum.'} Gifts and one-off money can wait here, so a single big booking does not make a single month look rich.</div>
        {s.fc.setAside > 0 && <Row label="Put aside from this cycle's bookings" value={money(s.fc.setAside)} color="muted" />}
        {s.fc.reserveReleased > 0 && <Row label="Released into this cycle" value={money(s.fc.reserveReleased, true)} color="green" sub="raises this cycle's Spielraum" />}
      </Card>
      {s.reserves.length > 0 && <><Section>Your reserves ({s.reserves.length})</Section><Card>
        {s.reserves.map((r, i) => {
          const t = byId.get(r.tx)
          return <>{i > 0 && <Divider />}<Row label={`💰 ${r.name}`} value={money(reserveLeft(r))} color={reserveLeft(r) > 0 ? '' : 'muted'}
            sub={`${money(r.amount)} put aside on ${date(r.date)}${released(r) > 0 ? ` · ${money(released(r))} released` : ''}${t ? ` · from ${Keys.display(t)}` : ''}${r.note ? ` · ${r.note}` : ''}`} onClick={() => reserveOptions(s, r)} /></>
        })}</Card></>}
      {planned.length > 0 && <><Section>Expected, to be put aside</Section><Card>
        {planned.map((p) => <Row label={`📅 ${p.plan.name}`} value={money(p.plan.amount, true)} color="green" sub={`due ${date(p.plan.date)} · put aside automatically when it arrives`} onClick={() => open({ t: 'plan', id: p.plan.id })} />)}</Card></>}
      {cands.length > 0 && <><Section>Money that came in</Section><Card>
        {cands.map((t) => <Row label={Keys.display(t)} value={money(t.amount, true)} color="green" sub={`${date(t.date)} · tap to put it aside`} onClick={() => planMoney(s, t)} />)}</Card></>}
      <Card>
        <ActionRow label="＋ Expect money to put aside" sub="e.g. a gift of 10.000 € that is coming: it will not raise the Spielraum" onClick={() => planExpectedGift(s)} />
        <ActionRow label="Result this year & deficit" sub="income against spending, and paying a deficit back" onClick={() => open({ t: 'deficit' })} />
      </Card>
    </PageFrame>
  )
}

async function planExpectedGift(s: State) {
  const { planForm } = await import('./actions')
  // a fresh income plan that is put aside on arrival
  const r = await form('Expect money to put aside', [
    { key: 'name', label: 'What, e.g. Gift from Oma' }, { key: 'amount', label: 'Amount (€)', type: 'number' },
    { key: 'date', label: 'Expected by', type: 'date', value: plusMonths(s.today, 1) }], {
    ok: 'Save', text: 'It shows up as expected money and in the liquidity forecast, but never raises the Spielraum. When a matching booking arrives it is put aside automatically.',
    validate: (v) => ((v.name as string).trim() === '' || !Text.cents(v.amount as string) ? 'Please enter a name and an amount.' : null) })
  if (!r || !('name' in r)) return
  const { planned } = await import('../core/planned')
  const d = (r.date as string) || plusMonths(s.today, 1)
  await write(() => A.store.savePlan(planned({ id: `p${Date.now()}`, name: (r.name as string).trim(), amount: abs(Text.cents(r.amount as string)!), date: d, start: appToday() < d ? appToday() : d, setAside: true })))
  void planForm
}

async function reserveOptions(s: State, r: Reserve) {
  const t = s.data.txs.find((x) => x.id === r.tx)
  const opts = ['Release into this cycle…', 'Rename / note…', ...(t ? ['Open the booking'] : []), 'Count it as income again (delete)']
  const i = await choose(`💰 ${r.name}`, opts, { text: `${money(reserveLeft(r))} of ${money(r.amount)} still set aside.` })
  if (i === undefined) return
  const o = opts[i]
  if (o.startsWith('Release')) {
    const left = reserveLeft(r)
    if (left <= 0) return message('Release', 'Nothing left to release.')
    const a = await askAmount('Release into this cycle', left, `Up to ${money(left)}. The amount raises this cycle's Spielraum (it is then money you may spend).`)
    if (typeof a !== 'number') return
    const amt = Math.min(abs(a), left)
    if (amt <= 0) return
    await write(() => A.store.setSetting(reserveKey(r.id), reserveValue({ ...r, releases: [...r.releases, { date: s.today, amount: amt }] })))
    toast(`${money(amt)} released into this cycle`)
  } else if (o.startsWith('Rename')) {
    const f = await form('Reserve', [{ key: 'name', label: 'Name', value: r.name }, { key: 'note', label: 'Note', value: r.note }])
    if (f && 'name' in f) await write(() => A.store.setSetting(reserveKey(r.id), reserveValue({ ...r, name: (f.name as string).trim() || r.name, note: (f.note as string).trim() })))
  } else if (o.startsWith('Open')) open({ t: 'booking', id: r.tx })
  else if (await confirmDialog('Delete this reserve?', `The ${money(r.amount)} count as income of ${date(r.date)} again (in the cycle it came in).`, 'Delete', true)) {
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
    <svg class="chart" viewBox={`0 0 ${W} ${H}`} id="net-chart" role="img" aria-label="Result per cycle">
      <line x1="0" x2={W} y1={mid} y2={mid} stroke="var(--line)" />
      {nets.map((n, i) => {
        const x0 = slot * i + slot * 0.2, w = slot * 0.6
        const y = yv(n.net)
        return <g>
          <rect x={x0} y={n.net >= 0 ? y : mid} width={w} height={Math.max(1, abs(y - mid))} rx="3" fill={n.net >= 0 ? 'var(--green)' : 'var(--red)'} opacity={n.running ? 0.45 : 1} />
          <text x={x0 + w / 2} y={H - 6} text-anchor="middle" font-size="10.5" fill="var(--sub)">{monthShort(n.cycle.start)}</text>
          <text x={x0 + w / 2} y={n.net >= 0 ? y - 3 : y + 12} text-anchor="middle" font-size="10" fill="var(--text)">{money(n.net).replace(',00', '').replace(' €', '€')}</text></g>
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
  return (
    <PageFrame title="Result this year">
      <Card id="deficit-summary">
        <div class="sub big">Since 1 January · {done.length} complete cycle{done.length === 1 ? '' : 's'}</div>
        <div class={`big-amount mono ${cum < 0 ? 'red' : 'green'}`} id="deficit-total">{money(cum, true)}</div>
        <div class="sub big">{done.length === 0 ? 'Not enough complete cycles yet.' : cum < 0 ? `More spent than earned: a deficit of ${money(deficit)}${defM > deficit ? ` (deficit cycles alone: ${money(defM)}; the good ones made up ${money(defM - deficit)})` : ''}.` : 'More earned than spent so far — no deficit.'}</div>
        <div class="sub" style="margin-top:4px">Income against spending per cycle, without transfers, money put aside and money expected back.</div>
      </Card>
      {nets.length > 0 && <><Section>Result per cycle</Section><Card><NetBars nets={nets} /><div class="sub">Bars: result of the cycle · dashed line: running total · pale bar: the cycle that is still running.</div></Card></>}
      {nets.length > 0 && <Card id="deficit-table">
        <div class="row"><div class="l sub" style="font-weight:600">Cycle</div><div class="sub v" style="width:98px;font-weight:600">income</div><div class="sub v" style="width:98px;font-weight:600">spending</div><div class="sub v" style="width:98px;font-weight:600">result</div></div>
        {nets.map((n) => <div class="row click" style="padding:6px 0" onClick={() => showTx(null, n.cycle.start, n.cycle.end, monthName(n.cycle.start, plusMonths))}>
          <div class="l"><div class="t">{monthName(n.cycle.start, plusMonths)}{n.running && <span class="tag">running</span>}</div><div class="sub">{day(n.cycle.start)} – {day(n.cycle.end)}</div></div>
          <div class="v mono sub big" style="width:98px">{money(n.income)}</div><div class="v mono sub big" style="width:98px">{money(n.spending)}</div>
          <div class={`v mono ${amountClass(n.net)}`} style="width:98px;font-weight:600">{money(n.net, true)}</div></div>)}
        <Divider /><Row label="Total (complete cycles)" value={money(cum, true)} color={cum < 0 ? 'red' : 'green'} bold />
      </Card>}
      {run && <div class="sub" style="padding:2px 16px">The running cycle so far: {money(run.net, true)} (income {money(run.income)}, spending {money(run.spending)}).</div>}

      <Section>Pay the deficit back</Section>
      <Card id="deficit-plans">
        {active.length === 0 && <div class="sub big">{deficit > 0 ? `Spread the deficit over the next cycles: every cycle's Spielraum is smaller by its share, so the account recovers step by step.` : 'No repayment plan.'}</div>}
        {active.map((p) => { const paid = repaidSoFar(p, startsNow)
          return <><Row label={p.name} value={money(p.amount)} sub={`${p.cycles} cycle${p.cycles === 1 ? '' : 's'} from ${date(p.from)} · ${money(paid)} paid back so far`} onClick={() => deficitOptions(s, p)} /></> })}
        {active.length > 0 && <div class="sub big">Still to pay back: {money(open_)}</div>}
        <div style="margin-top:8px"><Btn id="deficit-plan" onClick={() => planRepayment(s, deficit)}>{deficit > 0 ? `Pay back ${money(deficit)}…` : 'New repayment…'}</Btn></div>
      </Card>

      <Section>Ideas to save</Section>
      <Card id="saving-ideas">
        {ideas.length === 0 && <div class="sub big">Not enough spending data yet — import a few months first.</div>}
        {ideas.map((i) => <div class="row" style="padding:0"><Row label={Categories.name(i.category)} value={`−${money(i.saves)} / month`} color="green" sub={`Ø ${money(i.avg)} / month${i.budget !== null ? ` · budget ${money(i.budget)}` : ' · no budget'} · ${i.cutPct} % less`} onClick={() => open({ t: 'budget', cat: i.category })} />
          <Chip onClick={() => cutBudget(s, i.category, i.avg, i.cutPct)}>Set budget</Chip></div>)}
        {ideas.length > 0 && <><Divider /><Row label={`All ${ideas.length} cut by 10 %`} value={`−${money(monthlySave)} / month`} color="green" bold
          sub={deficit > 0 && monthlySave > 0 ? `the deficit of ${money(deficit)} would be gone in about ${Math.ceil(deficit / monthlySave)} month${Math.ceil(deficit / monthlySave) === 1 ? '' : 's'}` : 'and then stays in your account'} />
          <div style="margin-top:6px"><Btn ghost id="cut-all" onClick={() => cutAll(s, ideas.map((i) => [i.category, i.avg] as [string, number]))}>Set all these budgets…</Btn></div></>}
        <div class="sub" style="margin-top:6px">Fixed costs ({[...fixedCats].map((c) => Categories.plain(c)).slice(0, 4).join(', ')}{fixedCats.size > 4 ? ' …' : ''}) are not suggested — they change with a contract, not with a budget.</div>
      </Card>
    </PageFrame>
  )
}

async function planRepayment(s: State, deficit: number) {
  const r = await form('Pay the deficit back', [
    { key: 'amount', label: 'Amount to pay back (€)', type: 'number', value: eurosInput(deficit || 0) },
    { key: 'cycles', label: 'Over how many cycles (1–24)', type: 'number', value: '3' },
    { key: 'from', label: 'Start with', type: 'select', value: 'next', options: [['this', `this cycle (${day(s.fc.start)})`], ['next', `the next cycle (${day(plusDays1(s.fc.end))})`]] },
    { key: 'name', label: 'Name', value: `Deficit ${s.today.slice(0, 4)}` },
  ], { ok: 'Start', text: 'Each cycle a share is subtracted from the Spielraum (line “Deficit repayment”) — like carrying an overrun over several cycles. Nothing is booked: you just plan to spend less.',
    validate: (v) => { const c = Text.cents(v.amount as string); const n = parseInt(v.cycles as string, 10); return c === null || c <= 0 ? 'Please enter an amount.' : !(n >= 1 && n <= 24) ? 'Cycles: 1 to 24.' : null } })
  if (!r || !('amount' in r)) return
  const p: DeficitPlan = { id: `d${Date.now().toString(36)}`, name: (r.name as string).trim() || 'Deficit', amount: abs(Text.cents(r.amount as string)!), from: r.from === 'this' ? s.fc.start : plusDays1(s.fc.end), cycles: parseInt(r.cycles as string, 10) }
  await write(() => A.store.setSetting(`deficit:${p.id}`, deficitValue(p)))
}
const plusDays1 = (d: D) => { const x = new Date(Date.UTC(+d.slice(0, 4), +d.slice(5, 7) - 1, +d.slice(8, 10) + 1)); return x.toISOString().slice(0, 10) }

async function deficitOptions(s: State, p: DeficitPlan) {
  const i = await choose(p.name, ['Stop this repayment', 'Change the number of cycles…'])
  if (i === 0 && await confirmDialog('Stop the repayment?', 'The Spielraum is not reduced any more.', 'Stop', true)) await write(() => A.store.setSetting(`deficit:${p.id}`, null))
  if (i === 1) {
    const f = await form('Cycles', [{ key: 'n', label: 'Over how many cycles (1–24)', type: 'number', value: String(p.cycles) }])
    const n = f && 'n' in f ? parseInt(f.n as string, 10) : NaN
    if (n >= 1 && n <= 24) await write(() => A.store.setSetting(`deficit:${p.id}`, deficitValue({ ...p, cycles: n })))
  }
}

async function cutBudget(s: State, cat: string, avg: number, pct: number) {
  const v = Math.max(1000, Math.round((avg * (100 - pct)) / 100 / 1000) * 1000)
  const cur = s.data.budgets[cat]
  if (cur !== undefined && cur <= v) return message('Budget', `The budget ${money(cur)} is already below ${money(v)}.`)
  if (await confirmDialog(`Budget for ${Categories.name(cat)}`, `Set the budget to ${money(v)} per cycle (${pct} % under the average of ${money(avg)}).${cur !== undefined ? ` Now: ${money(cur)}.` : ''}`, 'Set budget')) await write(() => A.store.setBudget(cat, v))
}
async function cutAll(s: State, items: [string, number][]) {
  if (!(await confirmDialog('Set budgets', items.map(([c, a]) => `${Categories.name(c)}  ${money(Math.max(1000, Math.round((a * 0.9) / 1000) * 1000))}`).join('\n') + '\n\n10 % under the average of the last 3 months (rounded to 10 €). Existing budgets that are lower stay.', 'Set budgets'))) return
  await write(async () => { for (const [c, a] of items) { const v = Math.max(1000, Math.round((a * 0.9) / 1000) * 1000); const cur = s.data.budgets[c]; if (cur === undefined || cur > v) await A.store.setBudget(c, v) } })
}
export { back, Note, daysBetween }
