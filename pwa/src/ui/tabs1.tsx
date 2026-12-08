import { useEffect, useState } from 'preact/hooks'
import { daysBetween, minusDays, plusMonths } from '../core/dates'
import { Categories, OTHER, notSpending } from '../core/categories'
import { Carry, CARRY_LABEL } from '../core/carry'
import { cycleLiquiditySeries, recurringMonthly } from '../core/projection'
import { type Due, BUCKET_LABEL, stateCounted } from '../core/forecast'
import { type RecItem, effAmount, endsBefore, monthly, period, recNextDate } from '../core/model'
import { type Planned, psOpen, psRemaining, psStatus, savedBy, isRefund } from '../core/planned'
import { wealthSummary } from '../core/wealth'
import { type State, K, cycleText, modeOf } from '../data/compute'
import { A, goTab, notify, open, write } from './ctx'
import { Btn, Card, Chip, Chips, Divider, LineChart, Note, Progress, Ring, Row, Section, amountClass, choose, confirmDialog, message, showDialog, Dialog } from './kit'
import { date, day, money, moneyShort, monthName } from './format'
import { EXPLAIN, HELP, STALE_DAYS } from './texts'
import * as X from './actions'

export const planIcon = (p: Planned) => (isRefund(p) ? '↺ ' : p.saveUp ? '🐷 ' : '📅 ')

// ---------------------------------------------------------------- overview
export function Overview({ s }: { s: State }) {
  const fc = s.fc
  if (s.data.txs.length === 0) {
    return (
      <div class="col">
        <Card>
          <div style="font-size:20px;font-weight:600">Welcome to Spielraum</div>
          <p class="sub big" style="margin:12px 0">Import an export of your account transactions (Volksbank CSV, Revolut CSV or CAMT XML). Spielraum finds your recurring payments, you confirm them, and it shows how much you can still spend in this cycle.</p>
          <p class="sub big" style="margin:0 0 12px">Tip: export 6–12 months so recurring payments can be recognised.</p>
          <div style="display:grid;gap:8px">
            <Btn id="welcome-import" onClick={X.importFiles}>Import bank export</Btn>
            <Btn ghost onClick={() => message('How to export', HELP)}>How to export from my bank</Btn>
            <Btn ghost onClick={X.restoreBackup}>Restore a backup</Btn>
            <Btn ghost id="welcome-demo" onClick={X.createDemo}>Try with demo data</Btn>
          </div>
          <div class="sub" style="padding-top:8px">The demo opens as a separate profile; your own data stays apart (⋮ → Profiles).</div>
        </Card>
      </div>
    )
  }
  const cyc = fc.cycle
  const cycleLabel = cyc.mode === 'SALARY' ? `salary to salary (${cyc.salary?.name})` : cyc.mode === 'CALENDAR' ? (modeOf(s.settings) === 'SALARY' ? 'calendar month (no main income yet)' : 'calendar month') : `from day ${+cyc.start.slice(8)}`
  const series = cycleLiquiditySeries(fc, s.recs, s.data.txs, s.data.budgets)
  const planMarkers = fc.plans.filter((ps) => psOpen(ps) && ps.plan.date >= fc.today && ps.plan.date <= fc.end).map((ps) => ({ date: ps.plan.date, label: ps.plan.name }))
  const refunds = fc.plans.filter((p) => isRefund(p.plan) && psOpen(p))
  const plans = fc.plans.filter((ps) => psOpen(ps) || ps.txs.some((t) => t.date >= cyc.start) || ((ps.plan.done || ps.plan.closed !== null) && ps.plan.date >= cyc.start)).sort((a, b) => (a.plan.date < b.plan.date ? -1 : 1))
  const Line = (p: { label: string; v: number; sub?: string; onClick?: () => void }) =>
    <Row label={p.label} value={money(p.v, true)} color={p.v === 0 ? 'muted' : amountClass(p.v)} sub={p.sub} onClick={p.onClick} />
  return (
    <div class="col wide">
      <div class="full"><TodoStrip s={s} /></div>
      <Card class="hero full" onClick={() => message('The Spielraum', EXPLAIN)} id="hero">
        <div class="sub big">Spielraum until {day(fc.end)}</div>
        <Ring free={fc.free} income={fc.income} />
        <div style="font-weight:600" class={fc.free > 0 ? '' : 'red'}>{fc.free > 0 ? `≈ ${money(fc.perDay)} per day for ${fc.daysLeft} days` : 'This cycle costs more than it brings in'}</div>
        <div class="sub" style="margin-top:6px">What you can still spend and end the cycle no poorer than you started it.</div>
      </Card>

      <div>
        <Section>How it is calculated · {cycleText(cyc)}</Section>
        <Card id="calc">
          <Line label="Income received" v={fc.moneyIn} sub="salary, refunds, other money in" onClick={() => X.showBucket('MONEY_IN')} />
          <Line label="Income still expected" v={fc.openIn} sub="confirmed recurring income" onClick={() => { A.recDue = 1; goTab(1) }} />
          <Line label="Fixed costs paid" v={fc.fixedPaid} onClick={() => X.showBucket('FIXED_PAID')} />
          <Line label="Fixed costs still due" v={fc.openOut} onClick={() => { A.recDue = -1; goTab(1) }} />
          <Line label="Variable spending so far" v={fc.variableSpent} onClick={() => X.showBucket('VARIABLE')} />
          {fc.plannedPaid !== 0 && <Line label="Planned, paid" v={fc.plannedPaid} onClick={() => X.showBucket('PLANNED_PAID')} />}
          {fc.plannedOpen !== 0 && <Line label="Planned, still due" v={fc.plannedOpen} />}
          {fc.savings !== 0 && <Line label="Saving up" v={-fc.savings} sub="share of this cycle for planned purchases" />}
          {fc.transfers !== 0 && <Line label="Transfers to other accounts" v={fc.transfers} sub="accounts not counted, e.g. savings" onClick={() => X.showBucket('TRANSFER')} />}
          {fc.refundShortfall !== 0 && <Line label="Money back that did not come" v={fc.refundShortfall} sub="refunds closed with less than expected" onClick={() => X.showPlans(2)} />}
          {fc.budgetOverruns !== 0 && <Line label="Budget overruns" v={fc.budgetOverruns} sub={`made up from earlier cycles: ${fc.budgets.filter((b) => b.carry < 0).map((b) => Categories.name(b.category)).join(', ')}`} onClick={() => goTab(2)} />}
          {fc.budgetLeftover !== 0 && <Line label="Budget leftover" v={fc.budgetLeftover} sub={`carried from earlier cycles: ${fc.budgets.filter((b) => b.carry > 0).map((b) => Categories.name(b.category)).join(', ')}`} onClick={() => goTab(2)} />}
          {fc.budgets.length > 0 && <Line label="Set aside for budgets" v={-fc.budgetReserve} sub="what is left of your budgets" onClick={() => goTab(2)} />}
          <Divider />
          <Row label="Spielraum" value={money(fc.free, true)} color={fc.free < 0 ? 'red' : ''} bold class="spielraum" />
          {fc.excluded !== 0 && <div class="sub click" style="margin-top:4px" onClick={() => X.showBucket('EXCLUDED')}>Not in the Spielraum: {money(fc.excluded, true)} (tax refunds, money expected back) — still in the balance.</div>}
          <div class="sub click" style="margin-top:4px" onClick={X.cycleDialog}>Cycle: {cycleLabel}</div>
        </Card>
      </div>

      <div>
        <Section>Liquidity</Section>
        <Card id="liquidity">
          {series.length >= 2 && <LineChart id="liq-chart" points={series.map((p) => [p.date, p.balance])} color={series.some((p) => p.balance < 0) ? 'var(--red)' : 'var(--accent)'} dots={false} zero height={150} today={fc.today} markers={planMarkers} />}
          <Row label="Balance at cycle start" value={money(fc.startBalance)} color={fc.startBalance < 0 ? 'red' : ''} sub={`on ${day(cyc.start)}, before its bookings`} />
          <Row label="Balance today" value={money(fc.balance)} color={fc.balance < 0 ? 'red' : ''} sub={`${fc.accounts.length} account${fc.accounts.length === 1 ? '' : 's'} · data as of ${date(fc.asOf)}`} onClick={X.accountsDialog} />
          <Row label="Lowest point" value={money(fc.lowBalance)} color={fc.lowBalance < 0 ? 'red' : ''} sub={`on ${day(fc.lowDate)} · with fixed costs and budgets`} />
          <Row label="Expected at cycle end" value={money(fc.endBalance)} color={fc.endBalance < 0 ? 'red' : ''} sub="if you spend nothing beyond fixed costs and budgets" />
          {fc.excluded !== 0 && <Row label="Not in the Spielraum" value={money(fc.excluded, true)} color={amountClass(fc.excluded)} sub="this cycle: tax refunds, money expected back" />}
          {refunds.length > 0 && <Row label="Still to come back" value={money(fc.refundsOpen)} color="green" sub={refunds.sort((a, b) => (a.plan.date < b.plan.date ? -1 : 1)).map((r) => `${r.plan.name} ${money(psRemaining(r))}`).join(' · ')} onClick={() => X.showPlans(1)} />}
          <Divider />
          <Row label="Forecast for 6 months" value="›" color="accent" bold sub="balance with recurring payments and budgets" onClick={() => open({ t: 'liquidity' })} />
        </Card>
      </div>
      <WealthCard s={s} />
      {fc.lowBalance < 0 && <Note>Your balance is expected to go below zero on {date(fc.lowDate)}, before money comes in. The Spielraum may be positive, but there is not enough money on the account at that time.</Note>}
      <ReserveCards s={s} />

      {s.data.plans.length > 0 && <div>
        <Section onClick={() => X.showPlans(3)}>Planned &amp; expected · all ›</Section>
        {plans.length > 0 && <Card id="plans">{plans.map((ps) =>
          <Row label={planIcon(ps.plan) + ps.plan.name} value={money(ps.plan.amount, true)} color={psOpen(ps) ? amountClass(ps.plan.amount) : 'muted'}
            sub={psStatus(ps, fc.today) + (ps.plan.saveUp && psOpen(ps) ? ` · ${money(savedBy(ps.plan, fc.today))} set aside` : '')} onClick={() => open({ t: 'plan', id: ps.plan.id })} />)}</Card>}
      </div>}

      <div class="full">
        <Section>Fixed costs &amp; income this cycle</Section>
        <Card id="dues">
          {fc.dues.length === 0 && <div class="sub big">{s.recs.some((r) => r.status === 'CONFIRMED') ? 'Nothing in this cycle.' : 'No confirmed recurring payments yet.'}</div>}
          {fc.dues.map((d) => <DueRow s={s} d={d} />)}
        </Card>
      </div>
    </div>
  )
}

/** a hook point so the set-aside and deficit cards (new features) can be added next to the Spielraum */
function ReserveCards({ s }: { s: State }) { return <X.ReserveOverview s={s} /> }

// ---------------------------------------------------------------- to do strip
export function TodoStrip({ s }: { s: State }) {
  const fc = s.fc
  const [folderChip, setFolderChip] = useState<[string, () => void] | null>(null)
  useEffect(() => { let on = true; X.backupFolderTodo().then((c) => { if (on) setFolderChip(c) }); return () => { on = false } }, [s])
  const chips: [string, () => void][] = []
  for (const src of X.staleSources(s)) {
    const days = src.asOf ? daysBetween(src.asOf, fc.today) : null
    chips.push([days === null ? `⤓ ${src.name}: no data` : `⤓ ${src.name} ${days} days old`, X.importFiles])
  }
  const sugg = s.recs.filter((r) => r.status === 'SUGGESTED' && r.active).length
  if (sugg > 0) chips.push([`↻ ${sugg} to confirm`, () => { A.recDue = 0; goTab(1) }])
  const nf = fc.dues.filter((d) => d.state === 'NOT_FOUND').length
  if (nf > 0) chips.push([`? ${nf} not found`, () => { A.recDue = 2; goTab(1) }])
  const others = s.txs.filter((t) => s.cat.of(t) === OTHER).length
  if (others > 0) chips.push([`🏷 ${others} in Other`, () => open({ t: 'review' })])
  for (const a of wealthSummary(s.accounts, s.data.assets, fc.today).stale) chips.push([`📈 Update ${a.name}`, () => X.updateAsset(a)])
  if (s.carryPending.length) chips.push([`◔ Budgets of ${monthName(s.carryPending[0].start, plusMonths)}: decide`, () => open({ t: 'carryReview' })])
  const rd = fc.plans.filter((p) => isRefund(p.plan) && psOpen(p) && p.plan.date < fc.today).length
  if (rd > 0) chips.push([`↺ ${rd} refund${rd === 1 ? '' : 's'} overdue`, () => X.showPlans(1)])
  if (fc.accounts.some((a) => a.balance === null)) chips.push(['€ Balance missing', X.accountsDialog])
  if (modeOf(s.settings) === 'SALARY' && fc.cycle.mode !== 'SALARY') chips.push(['💶 Main income?', X.cycleDialog])
  const lb = s.settings[K.LAST_BACKUP] ?? s.settings[K.LAST_AUTO_BACKUP]
  const prof = X.activeProfile()
  if (!prof.demo && (!lb || lb < minusDays(fc.today, 7))) chips.push(['🔒 Back up', X.backupDialog])
  const rr = X.reserveTodo(s)
  if (rr) chips.push(rr)
  if (folderChip) chips.push(folderChip)
  return (
    <div class="stripe" id="todo">
      {chips.length === 0 && <button class="todo ok">All up to date ✓</button>}
      {chips.map(([l, f]) => <button class="todo accent" style="color:var(--accent)" onClick={f}>{l}</button>)}
      {prof.demo && <button class="todo" style="color:var(--sub)" onClick={X.profilesDialog}>🧪 Demo data of {prof.demoDate}</button>}
    </div>
  )
}

// ---------------------------------------------------------------- due rows
export const dueText = (d: Due, today: string): string => {
  switch (d.state) {
    case 'PAID': return `booked ${day(d.date)}`
    case 'OPEN': return d.date < today ? `overdue since ${day(d.date)} · not in the data yet` : `due ${day(d.date)}`
    case 'NOT_FOUND': return `${day(d.date)} · not found in the data — still counted`
    case 'SKIPPED': return `${day(d.date)} · skipped (confirmed)`
    case 'ASSUMED': return `${day(d.date)} · assumed in your balance`
  }
}

export function DueRow({ s, d }: { s: State; d: Due }) {
  const counted = stateCounted(d.state)
  return (
    <div class="row" style="padding:0">
      <div style="flex:1;min-width:0">
        <div class="row click" onClick={() => open({ t: 'rec', id: d.item.id })}>
          <div class="l"><div class={`t ${counted ? '' : 'muted'}`}>{d.item.name}</div>
            <div class={`sub ${d.state === 'NOT_FOUND' ? 'red' : ''}`}>{dueText(d, s.fc.today)}</div></div>
          <div class={`v mono ${counted ? amountClass(d.amount) : 'muted'}`}>{money(d.amount, true)}</div>
        </div>
      </div>
      {(d.state === 'NOT_FOUND' || (d.state === 'OPEN' && d.date < s.fc.today)) && <Chip onClick={() => X.skipDue(s, d, true)}>Skipped</Chip>}
      {d.state === 'SKIPPED' && <Chip onClick={() => X.skipDue(s, d, false)}>Undo</Chip>}
    </div>
  )
}

// ---------------------------------------------------------------- wealth card
export function WealthCard({ s }: { s: State }) {
  const w = wealthSummary(s.accounts, s.data.assets, s.fc.today)
  return (
    <div>
      <Section>Wealth &amp; liquidity</Section>
      <Card onClick={() => open({ t: 'wealth' })} id="wealth-card">
        <Row label="Available today" value={money(w.availableToday)} sub="bank accounts and cash at brokers" />
        {(w.withinDays !== 0 || s.data.assets.length > 0) && <Row label="Within days" value={money(w.withinDays)} sub="stocks, ETFs, funds" />}
        {w.longTerm !== 0 && <Row label="Long-term" value={money(w.longTerm)} />}
        <Divider />
        <Row label="Total" value={money(w.total)} bold sub="never part of the Spielraum" />
      </Card>
    </div>
  )
}

// ---------------------------------------------------------------- recurring tab
export function RecurringTab({ s }: { s: State }) {
  const fc = s.fc
  const group = s.settings['rec_group'] ?? 'FLOW'
  const ended = s.recs.filter((r) => r.status !== 'REJECTED' && endsBefore(r, fc.today)).sort((a, b) => ((b.endDate ?? '') < (a.endDate ?? '') ? -1 : 1))
  const shown = s.recs.filter((r) => ((r.status === 'SUGGESTED' && r.active) || r.status === 'CONFIRMED') && !endsBefore(r, fc.today))
  const rej = s.recs.filter((r) => r.status === 'REJECTED').sort((a, b) => (a.name.toLowerCase() < b.name.toLowerCase() ? -1 : 1))
  const order = (a: RecItem, b: RecItem) => (a.status !== 'SUGGESTED' ? 1 : 0) - (b.status !== 'SUGGESTED' ? 1 : 0) || Math.abs(monthly(b)) - Math.abs(monthly(a))
  const setGroup = async (id: string) => { await A.store.setSetting('rec_group', id); A.s = { ...s, settings: { ...s.settings, rec_group: id } }; notify() }
  const dueChip = A.recDue === -1 ? 'Due this cycle: payments ▾' : A.recDue === 1 ? 'Due this cycle: income ▾' : A.recDue === 2 ? 'Due this cycle ▾' : 'Due this cycle'
  const header = (
    <>
      <Card><Row label="Recurring income" value={money(fc.fixedMonthlyIn, true) + ' / month'} color="green" />
        <Row label="Fixed costs" value={money(fc.fixedMonthlyOut) + ' / month'} color="red" /><Divider />
        <Row label="Left after fixed costs" value={money(fc.fixedMonthlyIn + fc.fixedMonthlyOut, true) + ' / month'} color={amountClass(fc.fixedMonthlyIn + fc.fixedMonthlyOut)} bold /></Card>
      <Chips><span class="sub">Group by</span>{[['FLOW', 'Income / spending'], ['STATUS', 'Status'], ['CATEGORY', 'Category']].map(([id, l]) => <Chip on={id === group} onClick={() => setGroup(id)}>{l}</Chip>)}</Chips>
      <Chips>
        {A.recDue !== 0 && <Chip kind="accent" onClick={() => { A.recDue = 0; notify() }}>✕ Clear all</Chip>}
        <Chip on={A.recDue !== 0} onClick={async () => {
          const i = await choose(`Due this cycle (until ${day(fc.end)})`, ['Payments and income', 'Payments only', 'Income only', 'Off'])
          if (i !== undefined) { A.recDue = [2, -1, 1, 0][i]; notify() }
        }}>{dueChip}</Chip>
      </Chips>
    </>
  )
  if (A.recDue !== 0) {
    const due = fc.dues.filter((d) => d.state !== 'PAID' && d.state !== 'ASSUMED' && (A.recDue === 2 || A.recDue < 0 === d.amount < 0))
    const counted = due.filter((d) => stateCounted(d.state)).sort((a, b) => (a.date < b.date ? -1 : 1))
    const other = due.filter((d) => !stateCounted(d.state)).sort((a, b) => (a.date < b.date ? -1 : 1))
    return (
      <div class="col">{header}
        <Section>Due until {day(fc.end)} ({counted.length}) · {money(counted.reduce((a, d) => a + d.amount, 0), true)}</Section>
        <Card>{counted.length === 0 && <div class="sub big">Nothing still due in this cycle.</div>}
          {counted.map((d, i) => <>{i > 0 && <Divider />}<DueRow s={s} d={d} /></>)}</Card>
        {other.length > 0 && <><Section>Not counted ({other.length})</Section><Card>{other.map((d, i) => <>{i > 0 && <Divider />}<DueRow s={s} d={d} /></>)}</Card></>}
        <div class="sub" style="padding:6px 16px">Overdue: the date has passed but the bank's newest export does not reach it yet. Not found: the export covers the date, but no booking is there — still counted until it is booked or you confirm it was skipped.</div>
      </div>
    )
  }
  const sugg = shown.filter((r) => r.status === 'SUGGESTED').length
  let sections: [string, RecItem[]][]
  if (group === 'STATUS') sections = [
    ['To review', shown.filter((r) => r.status === 'SUGGESTED').sort((a, b) => (a.name.toLowerCase() < b.name.toLowerCase() ? -1 : 1))],
    ['Confirmed income', shown.filter((r) => r.status === 'CONFIRMED' && r.sign > 0).sort(order)],
    ['Confirmed spending', shown.filter((r) => r.status === 'CONFIRMED' && r.sign < 0).sort(order)]]
  else if (group === 'CATEGORY') {
    const g = new Map<string, RecItem[]>()
    for (const r of shown) (g.get(r.category) ?? g.set(r.category, []).get(r.category)!).push(r)
    sections = [...g.entries()].sort((a, b) => Categories.all.findIndex((c) => c.id === a[0]) - Categories.all.findIndex((c) => c.id === b[0])).map(([c, l]) => [Categories.name(c), l.sort(order)])
  } else sections = [['Income', shown.filter((r) => r.sign > 0).sort(order)], ['Spending', shown.filter((r) => r.sign < 0).sort(order)]]
  const list = (items: RecItem[]) => <Card>{items.map((r, i) => <>{i > 0 && <Divider />}<RecRow r={r} s={s} /></>)}</Card>
  return (
    <div class="col">{header}
      {s.recs.length === 0 && <Note>No recurring payments recognised yet. They need at least 3 monthly bookings (2 for yearly ones) — import a longer period (6–12 months).</Note>}
      {sugg > 0 && <div class="sub" style="padding:6px 16px">{sugg} new item{sugg === 1 ? '' : 's'} to review (✓ confirm, ✕ not recurring). Only confirmed items count.</div>}
      {sections.map(([title, items]) => {
        if (!items.length) return null
        const cm = items.filter((r) => r.status === 'CONFIRMED').reduce((a, r) => a + monthly(r), 0)
        return <><Section>{title} ({items.length}){cm !== 0 ? ` · ${money(cm, true)} / month` : ''}</Section>{list(items)}</>
      })}
      {ended.length > 0 && <><Section onClick={() => { A.showEnded = !A.showEnded; notify() }}>Ended ({ended.length}){A.showEnded ? '  ▴' : '  ▾'}</Section>{A.showEnded && list(ended)}</>}
      {rej.length > 0 && <><Section onClick={() => { A.showRejected = !A.showRejected; notify() }}>Not recurring ({rej.length}){A.showRejected ? '  ▴' : '  ▾'}</Section>{A.showRejected && list(rej)}</>}
    </div>
  )
}

export function RecRow({ r, s }: { r: RecItem; s: State }) {
  const isNew = r.status === 'SUGGESTED'
  const mainId = s.fc.cycle.salary?.id
  const per = period(r.period)
  const info = r.id === mainId ? `★ main income · ${per.label} · next ≈ ${day(recNextDate(r))}`
    : r.endDate && endsBefore(r, s.fc.today) ? `${per.label} · ended ${date(r.endDate)}`
    : r.endDate ? `${per.label} · ends ${date(r.endDate)} · next ≈ ${day(recNextDate(r))}`
    : !r.active && r.status !== 'REJECTED' ? `${per.label} · last ${date(r.lastDate)} — ended? set an end date`
    : `${per.label} · ${Categories.name(r.category)} · next ≈ ${day(recNextDate(r))}`
  return (
    <div class="row" style="padding:0" data-rec={r.name}>
      <div class="row click" style="flex:1;padding:4px 0" onClick={() => open({ t: 'rec', id: r.id })}>
        <div class="l"><div class={`t ${r.status === 'REJECTED' ? 'muted' : ''}`} style="font-weight:600">{isNew ? '● ' : ''}{r.name}</div>
          <div class={`sub ${!r.active && r.status === 'CONFIRMED' ? 'red' : ''}`}>{info}</div></div>
        <div class={`v mono ${r.status === 'REJECTED' ? 'muted' : amountClass(effAmount(r))}`}>{r.userAmount === null ? '' : '✎ '}{money(effAmount(r), true)}</div>
      </div>
      {isNew && <><Chip kind="ok" title="confirm" onClick={() => write(() => A.store.setRec(r.id, 'CONFIRMED', r.userAmount))}>✓</Chip>
        <Chip kind="no" title="not recurring" onClick={() => write(() => A.store.setRec(r.id, 'REJECTED', r.userAmount))}>✕</Chip></>}
    </div>
  )
}

// ---------------------------------------------------------------- budgets tab
export function BudgetsTab({ s }: { s: State }) {
  const fc = s.fc
  const mode = Carry.mode(s.settings)
  const spread = Carry.spread(s.settings)
  const cats = [...new Set([...Object.keys(s.avg), ...fc.spendByCategory.keys()])].filter((c) => !notSpending.has(c))
    .sort((a, b) => Math.max(s.avg[b] ?? 0, fc.spendByCategory.get(b) ?? 0) - Math.max(s.avg[a] ?? 0, fc.spendByCategory.get(a) ?? 0))
  return (
    <div class="col">
      <Card onClick={() => X.carrySettings(s)} id="carry-banner">
        <Row label={`Carry-over: ${CARRY_LABEL[mode]}${mode !== 'OFF' ? ` · over ${spread} cycle${spread === 1 ? '' : 's'}` : ''}`} value="▾" color="accent"
          sub={mode === 'OFF' ? 'results are offered at the end of each cycle to carry by hand' : 'applied automatically when a new cycle starts'} />
      </Card>
      {s.carryPending.length > 0 && <Note action="Decide" onClick={() => open({ t: 'carryReview' })}>
        Budgets of {monthName(s.carryPending[0].start, plusMonths)}: {s.carryPending.filter((r) => r.limit - r.spent < 0).length} over, {s.carryPending.filter((r) => r.limit - r.spent > 0).length} with money left. Carry into the next cycles?</Note>}
      <Btn block ghost onClick={() => X.takeOverBudgets(s)}>Use average spending as budgets</Btn>
      {fc.budgets.length === 0 && <Note>Budgets are limits per cycle and category (e.g. 400 € for groceries). What is left of them is set aside in the Spielraum. Tap a category below to set one.</Note>}
      {fc.budgets.map((b) => {
        const over = b.spent > b.effLimit
        const left = b.effLimit - b.spent
        let info = over ? `${money(-left)} over` : `${money(left)} left`
        if (b.fixedOpen > 0) info += ` · ${money(b.fixedOpen)} of it for recurring payments still due`
        const rm = recurringMonthly(b.category, s.recs, fc.today)
        if (rm > b.limit) info += ` · ⚠ recurring ${money(rm)} / month is more`
        if (s.avg[b.category] !== undefined) info += ` · Ø ${money(s.avg[b.category])} / month`
        return (
          <Card onClick={() => open({ t: 'budget', cat: b.category })} class="budget" id={`budget-${b.category}`}>
            <div class="row"><div class="l" style="font-size:16px;font-weight:600">{Categories.name(b.category)}</div><div class="v sub big">{money(b.spent)} of {money(b.effLimit)}</div></div>
            <Progress value={b.spent} max={b.effLimit} color={over ? 'var(--red)' : b.spent * 100 > b.effLimit * 85 ? 'var(--amber)' : 'var(--green)'} />
            {b.carry !== 0 && <div class="sub accent">{money(b.limit)} {b.carry < 0 ? '−' : '+'} {money(Math.abs(b.carry))} {b.carry < 0 ? 'overrun' : 'left over'} from before</div>}
            <div class={`sub big ${over ? 'red' : ''}`}>{info}</div>
          </Card>
        )
      })}
      <Section>Spending by category</Section>
      <Card>
        <div class="row"><div class="l" /><div class="sub v" style="width:90px;font-weight:600">Ø month</div><div class="sub v" style="width:90px;font-weight:600">this cycle</div></div>
        {cats.length === 0 && <div class="sub big">No spending in the data yet.</div>}
        {cats.map((c) => {
          const budget = s.data.budgets[c]
          const cur = fc.spendByCategory.get(c) ?? 0
          return <div class="row click" style="padding:6px 0" onClick={() => open({ t: 'budget', cat: c })}>
            <div class="l"><div class="t">{Categories.name(c)}</div><div class={`sub ${budget === undefined ? 'accent' : ''}`}>{budget !== undefined ? `budget ${money(budget)}` : 'no budget · tap to set'}</div></div>
            <div class="v mono sub big" style="width:90px">{s.avg[c] !== undefined ? money(s.avg[c]) : '–'}</div>
            <div class={`v mono ${budget !== undefined && cur > budget ? 'red' : ''}`} style="width:90px;font-weight:600">{money(cur)}</div>
          </div>
        })}
      </Card>
      <div class="sub" style="padding:4px 16px">Ø month: average of the last 3 complete months. Both columns include recurring payments, like the budgets. This cycle: {cycleText(fc.cycle)}.</div>
    </div>
  )
}
