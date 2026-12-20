import { t as T, tr as TR } from '../i18n'
import { HelpDot } from './helpcenter'
import { useEffect, useState } from 'preact/hooks'
import { daysBetween, minusDays, plusMonths } from '../core/dates'
import { Categories, OTHER, notSpending } from '../core/categories'
import { KIND_SHORT, Carry, CARRY_LABEL } from '../core/carry'
import { potReleaseIn } from '../core/pots'
import { cycleLiquiditySeries, recurringMonthly } from '../core/projection'
import { type BudgetLine, type Due, BUCKET_LABEL, stateCounted } from '../core/forecast'
import { type RecItem, effAmount, endsBefore, monthly, period, recNextDate } from '../core/model'
import { type Planned, psOpen, psRemaining, psStatus, savedBy, isRefund } from '../core/planned'
import { wealthSummary } from '../core/wealth'
import { type State, K, cycleText, modeOf } from '../data/compute'
import { A, goTab, notify, open, write } from './ctx'
import { Btn, Card, Chip, Chips, Divider, LineChart, Note, Progress, Ring, Row, Section, amountClass, choose, confirmDialog, message, showDialog, Dialog } from './kit'
import { date, day, money, moneyShort, monthName } from './format'
import { explain, help, STALE_DAYS } from './texts'
import { syncDialog, syncTodo } from './sync'
import { newsTodo } from './whatsnew'
import { BETA } from '../channel'
import * as X from './actions'

export const planIcon = (p: Planned) => (isRefund(p) ? '↺ ' : p.saveUp ? '🐷 ' : '📅 ')

// ---------------------------------------------------------------- overview
export function Overview({ s }: { s: State }) {
  const fc = s.fc
  if (s.data.txs.length === 0) {
    return (
      <div class="col">
        <Card>
          <div style="font-size:20px;font-weight:600">{T('Welcome to Spielraum')}</div>
          <p class="sub big" style="margin:12px 0">{T('Import an export of your account transactions (Volksbank CSV, Revolut CSV, Trade Republic CSV or CAMT XML). Spielraum finds your recurring payments, you confirm them, and it shows how much you can still spend in this cycle.')}</p>
          <p class="sub big" style="margin:0 0 12px">{T('Tip: export 6–12 months so recurring payments can be recognised.')}</p>
          <div style="display:grid;gap:8px">
            <Btn id="welcome-import" onClick={X.importFiles}>{T('Import bank export')}</Btn>
            <Btn ghost onClick={() => open({ t: 'helpTopic', id: 'import' })}>{T('How to export from your bank')}</Btn>
            <Btn ghost onClick={X.restoreBackup}>{T('Restore a backup')}</Btn>
            <Btn ghost={!BETA} id="welcome-sync" onClick={() => { syncDialog() }}>{BETA ? T('Beta: load your real data') : T('Sync from your server (WebDAV)')}</Btn>
            <Btn ghost id="welcome-demo" onClick={X.createDemo}>{T('Try with demo data')}</Btn>
          </div>
          <div class="sub" style="padding-top:8px">{T('The demo opens as a separate profile; your own data stays apart (⋮ → Profiles).')}</div>
        </Card>
      </div>
    )
  }
  const cyc = fc.cycle
  const cycleLabel = cyc.mode === 'SALARY' ? T`salary to salary (${cyc.salary?.name})` : cyc.mode === 'CALENDAR' ? (modeOf(s.settings) === 'SALARY' ? T('calendar month (no main income yet)') : T('calendar month')) : T`from day ${+cyc.start.slice(8)}`
  const series = cycleLiquiditySeries(fc, s.recs, s.data.txs, s.data.budgets)
  const planMarkers = fc.plans.filter((ps) => psOpen(ps) && ps.plan.date >= fc.today && ps.plan.date <= fc.end).map((ps) => ({ date: ps.plan.date, label: ps.plan.name }))
  const refunds = fc.plans.filter((p) => isRefund(p.plan) && psOpen(p))
  const plans = fc.plans.filter((ps) => psOpen(ps) || ps.txs.some((t) => t.date >= cyc.start) || ((ps.plan.done || ps.plan.closed !== null) && ps.plan.date >= cyc.start)).sort((a, b) => (a.plan.date < b.plan.date ? -1 : 1))
  const Line = (p: { label: string; v: number; sub?: string; onClick?: () => void; onValue?: () => void }) =>
    <Row label={p.label} value={money(p.v, true)} color={p.v === 0 ? 'muted' : amountClass(p.v)} sub={p.sub} onClick={p.onClick} onValue={p.onValue} />
  return (
    <div class="col wide">
      <div class="full"><TodoStrip s={s} /></div>
      <Card class="hero full" onClick={() => open({ t: 'viz' })} id="hero">
        <div class="sub big">{T`Spielraum until ${day(fc.end)}`}</div>
        <Ring free={fc.free} income={fc.income} />
        <div style="font-weight:600" class={fc.free > 0 ? '' : 'red'}>{fc.free > 0 ? T`≈ ${money(fc.perDay)} per day for ${fc.daysLeft} day${fc.daysLeft === 1 ? '' : 's'}` : T('This cycle costs more than it brings in')}</div>
        <div class="sub" style="margin-top:6px">{T('What you can still spend and end the cycle no poorer than you started it.')}</div>
      </Card>

      <div>
        <Section>{T`How it is calculated · ${cycleText(cyc)}`}<HelpDot id="spielraum" /></Section>
        <Card id="calc">
          <Line label={T('Income received')} v={fc.moneyIn} sub={T('salary, refunds, other money in')} onClick={() => X.showBucket('MONEY_IN')} />
          <Line label={T('Income still expected')} v={fc.openIn} sub={T('confirmed recurring income')} onClick={() => { A.recDue = 1; goTab(1) }} />
          <Line label={T('Fixed costs paid')} v={fc.fixedPaid} onClick={() => X.showBucket('FIXED_PAID')} />
          <Line label={T('Fixed costs still due')} v={fc.openOut} onClick={() => { A.recDue = -1; goTab(1) }} />
          {fc.budgets.length > 0 && <Line label={T('Spending in budgets')} v={fc.budgetSpent} sub={budgetsOver(fc.budgets)} onClick={() => goTab(2)} onValue={() => X.showBucket('BUDGET')} />}
          {fc.budgets.length > 0 && <Line label={T('Still free in budgets')} v={-fc.budgetReserve} sub={budgetsFree(fc.budgets)} onClick={() => goTab(2)} />}
          <Line label={fc.budgets.length > 0 ? T('Other variable spending') : T('Variable spending so far')} v={fc.variableSpent - fc.budgetSpent} sub={fc.budgets.length > 0 ? T('spending in categories without a budget') : undefined} onClick={() => X.showBucket('VARIABLE')} onValue={() => X.showBucket('VARIABLE')} />
          {fc.plannedPaid !== 0 && <Line label={T('Planned, paid')} v={fc.plannedPaid} onClick={() => X.showBucket('PLANNED_PAID')} />}
          {fc.plannedOpen !== 0 && <Line label={T('Planned, still due')} v={fc.plannedOpen} />}
          {fc.savings !== 0 && <Line label={T('Saving up')} v={-fc.savings} sub={T('share of this cycle for planned purchases')} />}
          {fc.transfers !== 0 && <Line label={T('Transfers to other accounts')} v={fc.transfers} sub={T('accounts not counted, e.g. savings')} onClick={() => X.showBucket('TRANSFER')} />}
          {fc.refundShortfall !== 0 && <Line label={T('Money back that did not come')} v={fc.refundShortfall} sub={T('refunds closed with less than expected')} onClick={() => X.showPlans(2)} />}
          {fc.budgetOverruns !== 0 && <Line label={T('Budget overruns')} v={fc.budgetOverruns} sub={T`made up from earlier cycles: ${fc.budgets.filter((b) => b.carry < 0).map((b) => Categories.name(b.category)).join(', ')}`} onClick={() => goTab(2)} />}
          {fc.budgetLeftover !== 0 && <Line label={T('Budget leftover')} v={fc.budgetLeftover} sub={T`carried from earlier cycles: ${fc.budgets.filter((b) => b.carry > 0).map((b) => Categories.name(b.category)).join(', ')}`} onClick={() => goTab(2)} />}
          {fc.potDeposits !== 0 && <Line label={T('Deposits into pots')} v={-fc.potDeposits} sub={s.pots.map((p) => { const d = s.potRows.get(p.id)?.find((r) => r.start === fc.cycle.start)?.deposit ?? 0; return d > 0 ? `${p.name} ${money(d)}` : '' }).filter(Boolean).join(' · ')} onClick={() => goTab(4)} />}
          {fc.potOverflow !== 0 && <Line label={T('More than in the pot')} v={-fc.potOverflow} sub={T`spent beyond what ${s.pots.filter((p) => (s.potRows.get(p.id)?.at(-1)?.overflow ?? 0) > 0).map((p) => p.name).join(', ')} could pay`} onClick={() => goTab(4)} />}
          {fc.reserveReleased !== 0 && <Line label={T('From pots')} v={fc.reserveReleased} sub={s.pots.map((p) => { const r = potReleaseIn(p, fc.cycle); return r > 0 ? `${p.name} ${money(r)}` : '' }).filter(Boolean).join(' · ')} onClick={() => goTab(4)} />}
          <Divider />
          <Row label={T('Spielraum')} value={money(fc.free, true)} color={fc.free < 0 ? 'red' : ''} bold class="spielraum" />
          {fc.excluded !== 0 && <div class="sub click" style="margin-top:4px" onClick={() => X.showBucket('EXCLUDED')}>{T`Not in the Spielraum: ${money(fc.excluded, true)} (tax refunds, money expected back, paid from pots) — still in the balance.`}</div>}
          <div class="sub click" style="margin-top:4px" onClick={X.cycleDialog}>{T`Cycle: ${cycleLabel}`}</div>
        </Card>
      </div>

      <div>
        <Section>{T('Liquidity')}</Section>
        <Card id="liquidity">
          {series.length >= 2 && <LineChart id="liq-chart" points={series.map((p) => [p.date, p.balance])} color={series.some((p) => p.balance < 0) ? 'var(--red)' : 'var(--accent)'} dots={false} zero height={150} today={fc.today} markers={planMarkers} />}
          <Row label={T('Balance at cycle start')} value={money(fc.startBalance)} color={fc.startBalance < 0 ? 'red' : ''} sub={T`on ${day(cyc.start)}, before its bookings`} />
          <Row label={T('Balance today')} value={money(fc.balance)} color={fc.balance < 0 ? 'red' : ''} sub={T`${fc.accounts.length} account${fc.accounts.length === 1 ? '' : 's'} · data as of ${date(fc.asOf)}`} onClick={X.accountsDialog} />
          <Row label={T('Lowest point')} value={money(fc.lowBalance)} color={fc.lowBalance < 0 ? 'red' : ''} sub={T`on ${day(fc.lowDate)} · with fixed costs and budgets`} />
          <Row label={T('Expected at cycle end')} value={money(fc.endBalance)} color={fc.endBalance < 0 ? 'red' : ''} sub={T('if you spend nothing beyond fixed costs and budgets')} />
          {fc.excluded !== 0 && <Row label={T('Not in the Spielraum')} value={money(fc.excluded, true)} color={amountClass(fc.excluded)} sub={T('this cycle: tax refunds, money expected back, paid from pots')} />}
          {refunds.length > 0 && <Row label={T('Still to come back')} value={money(fc.refundsOpen)} color="green" sub={refunds.sort((a, b) => (a.plan.date < b.plan.date ? -1 : 1)).map((r) => `${r.plan.name} ${money(psRemaining(r))}`).join(' · ')} onClick={() => X.showPlans(1)} />}
          <Divider />
          <Row label={T('Forecast for 6 months')} value="›" color="accent" bold sub={T('balance with recurring payments and budgets')} onClick={() => open({ t: 'liquidity' })} />
        </Card>
      </div>
      <WealthCard s={s} />
      {fc.lowBalance < 0 && <Note>{T`Your balance is expected to go below zero on ${date(fc.lowDate)}, before money comes in. The Spielraum may be positive, but there is not enough money on the account at that time.`}</Note>}

      {s.data.plans.length > 0 && <div>
        <Section onClick={() => X.showPlans(3)}>{T('Planned & expected · all ›')}<HelpDot id="plan" /></Section>
        {plans.length > 0 && <Card id="plans">{plans.map((ps) =>
          <Row label={planIcon(ps.plan) + ps.plan.name} value={money(ps.plan.amount, true)} color={psOpen(ps) ? amountClass(ps.plan.amount) : 'muted'}
            sub={TR(psStatus(ps, fc.today)) + (ps.plan.saveUp && psOpen(ps) ? T` · ${money(savedBy(ps.plan, fc.today))} set aside` : '')} onClick={() => open({ t: 'plan', id: ps.plan.id })} />)}</Card>}
      </div>}

      <div class="full">
        <Section>{T('Fixed costs & income this cycle')}</Section>
        <Card id="dues">
          {fc.dues.length === 0 && <div class="sub big">{s.recs.some((r) => r.status === 'CONFIRMED') ? T('Nothing in this cycle.') : T('No confirmed recurring payments yet.')}</div>}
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
  const news = newsTodo()
  if (news) chips.push(news)
  for (const src of X.staleSources(s)) {
    const days = src.asOf ? daysBetween(src.asOf, fc.today) : null
    chips.push([days === null ? T`⤓ ${src.name}: no data` : T`⤓ ${src.name} ${days} days old`, X.importFiles])
  }
  const sugg = s.recs.filter((r) => r.status === 'SUGGESTED' && r.active).length
  if (sugg > 0) chips.push([T`↻ ${sugg} to confirm`, () => { A.recDue = 0; goTab(1) }])
  const nf = fc.dues.filter((d) => d.state === 'NOT_FOUND').length
  if (nf > 0) chips.push([T`? ${nf} not found`, () => { A.recDue = 2; goTab(1) }])
  const others = s.txs.filter((t) => s.cat.of(t) === OTHER).length
  if (others > 0) chips.push([T`🏷 ${others} in Other`, () => open({ t: 'review' })])
  for (const a of X.staleAssets(s)) chips.push([T`📈 Update ${a.name}`, () => X.updateAsset(a)])
  if (s.carryPending.length) chips.push([T`◔ Budgets of ${monthName(s.carryPending[0].start, plusMonths)}: decide`, () => open({ t: 'carryReview' })])
  const rd = fc.plans.filter((p) => isRefund(p.plan) && psOpen(p) && p.plan.date < fc.today).length
  if (rd > 0) chips.push([T`↺ ${rd} refund${rd === 1 ? '' : 's'} overdue`, () => X.showPlans(1)])
  if (fc.accounts.some((a) => a.balance === null)) chips.push([T('€ Balance missing'), X.accountsDialog])
  if (modeOf(s.settings) === 'SALARY' && fc.cycle.mode !== 'SALARY') chips.push([T('💶 Main income?'), X.cycleDialog])
  const lb = s.settings[K.LAST_BACKUP] ?? s.settings[K.LAST_AUTO_BACKUP]
  const prof = X.activeProfile()
  if (!prof.demo && X.backupDue(s, lb)) chips.push([T('🔒 Back up'), X.backupDialog])
  const rr = X.reserveTodo(s)
  if (rr) chips.push(rr)
  if (folderChip) chips.push(folderChip)
  // pots that advanced money while the account runs low before the cycle's end
  const advanced = -s.pots.filter((p) => p.closed === null).reduce((a, p) => a + Math.min(0, s.potRows.get(p.id)?.at(-1)?.balance ?? 0), 0)
  if (advanced > 0 && fc.lowBalance < 0) chips.push([T`⚠ ${money(advanced)} advanced from pots, the account gets tight`, () => open({ t: 'liquidity' })])
  const sy = syncTodo()
  if (sy) chips.push(sy)
  return (
    <div class="stripe" id="todo">
      {chips.length === 0 && <button class="todo ok">{T('All up to date ✓')}</button>}
      {chips.map(([l, f]) => <button class="todo accent" style="color:var(--accent)" onClick={f}>{l}</button>)}
      {prof.demo && <button class="todo" style="color:var(--sub)" onClick={X.profilesDialog}>{T`🧪 Demo data of ${date(prof.demoDate)}`}</button>}
    </div>
  )
}

// ---------------------------------------------------------------- due rows
export const dueText = (d: Due, today: string): string => {
  switch (d.state) {
    case 'PAID': return T`booked ${day(d.date)}`
    case 'OPEN': return d.date < today ? T`overdue since ${day(d.date)} · not in the data yet` : T`due ${day(d.date)}`
    case 'NOT_FOUND': return T`${day(d.date)} · not found in the data — still counted`
    case 'SKIPPED': return T`${day(d.date)} · skipped (confirmed)`
    case 'ASSUMED': return T`${day(d.date)} · assumed in your balance`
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
      {(d.state === 'NOT_FOUND' || (d.state === 'OPEN' && d.date < s.fc.today)) && <Chip onClick={() => X.skipDue(s, d, true)}>{T('Skip')}</Chip>}
      {d.state === 'SKIPPED' && <Chip onClick={() => X.skipDue(s, d, false)}>{T('Undo')}</Chip>}
    </div>
  )
}

// ---------------------------------------------------------------- wealth card
export function WealthCard({ s }: { s: State }) {
  const w = wealthSummary(s.accounts, s.data.assets, s.fc.today)
  return (
    <div>
      <Section>{T('Wealth & liquidity')}</Section>
      <Card onClick={() => open({ t: 'wealth' })} id="wealth-card">
        <Row label={T('Available today')} value={money(w.availableToday)} sub={T('bank accounts and cash at brokers')} />
        {(w.withinDays !== 0 || s.data.assets.length > 0) && <Row label={T('Within days')} value={money(w.withinDays)} sub={T('stocks, ETFs, funds')} />}
        {w.longTerm !== 0 && <Row label={T('Long-term')} value={money(w.longTerm)} />}
        <Divider />
        <Row label={T('Total')} value={money(w.total)} bold sub={T('never part of the Spielraum')} />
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
  const dueChip = A.recDue === -1 ? T('Due this cycle: payments ▾') : A.recDue === 1 ? T('Due this cycle: income ▾') : A.recDue === 2 ? T('Due this cycle ▾') : T('Due this cycle')
  const header = (
    <>
      <Section>{T('Per month')}<HelpDot id="recurring" /></Section>
      <Card><Row label={T('Recurring income')} value={money(fc.fixedMonthlyIn, true) + T(' / month')} color="green" />
        <Row label={T('Fixed costs')} value={money(fc.fixedMonthlyOut) + T(' / month')} color="red" /><Divider />
        <Row label={T('Left after fixed costs')} value={money(fc.fixedMonthlyIn + fc.fixedMonthlyOut, true) + T(' / month')} color={amountClass(fc.fixedMonthlyIn + fc.fixedMonthlyOut)} bold /></Card>
      <Chips><span class="sub">{T('Group by')}</span>{[['FLOW', T('Income / spending')], ['STATUS', T('Status')], ['CATEGORY', T('Category')]].map(([id, l]) => <Chip on={id === group} onClick={() => setGroup(id)}>{l}</Chip>)}</Chips>
      <Chips>
        {A.recDue !== 0 && <Chip kind="accent" onClick={() => { A.recDue = 0; notify() }}>{T('✕ Clear all')}</Chip>}
        <Chip on={A.recDue !== 0} onClick={async () => {
          const i = await choose(T`Due this cycle (until ${day(fc.end)})`, [T('Payments and income'), T('Payments only'), T('Income only'), T('Off')])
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
        <Section>{T`Due until ${day(fc.end)} (${counted.length}) · ${money(counted.reduce((a, d) => a + d.amount, 0), true)}`}</Section>
        <Card>{counted.length === 0 && <div class="sub big">{T('Nothing still due in this cycle.')}</div>}
          {counted.map((d, i) => <>{i > 0 && <Divider />}<DueRow s={s} d={d} /></>)}</Card>
        {other.length > 0 && <><Section>{T`Not counted (${other.length})`}</Section><Card>{other.map((d, i) => <>{i > 0 && <Divider />}<DueRow s={s} d={d} /></>)}</Card></>}
        <div class="sub" style="padding:6px 16px">{T('Overdue: the date has passed but the bank\'s newest export does not reach it yet. Not found: the export covers the date, but no booking is there — still counted until it is booked or you confirm it was skipped.')}</div>
      </div>
    )
  }
  const sugg = shown.filter((r) => r.status === 'SUGGESTED').length
  let sections: [string, RecItem[]][]
  if (group === 'STATUS') sections = [
    [T('To review'), shown.filter((r) => r.status === 'SUGGESTED').sort((a, b) => (a.name.toLowerCase() < b.name.toLowerCase() ? -1 : 1))],
    [T('Confirmed income'), shown.filter((r) => r.status === 'CONFIRMED' && r.sign > 0).sort(order)],
    [T('Confirmed spending'), shown.filter((r) => r.status === 'CONFIRMED' && r.sign < 0).sort(order)]]
  else if (group === 'CATEGORY') {
    const g = new Map<string, RecItem[]>()
    for (const r of shown) (g.get(r.category) ?? g.set(r.category, []).get(r.category)!).push(r)
    sections = [...g.entries()].sort((a, b) => Categories.all.findIndex((c) => c.id === a[0]) - Categories.all.findIndex((c) => c.id === b[0])).map(([c, l]) => [Categories.name(c), l.sort(order)])
  } else sections = [[T('Income'), shown.filter((r) => r.sign > 0).sort(order)], [T('Spending'), shown.filter((r) => r.sign < 0).sort(order)]]
  const list = (items: RecItem[]) => <Card>{items.map((r, i) => <>{i > 0 && <Divider />}<RecRow r={r} s={s} /></>)}</Card>
  return (
    <div class="col">{header}
      {s.recs.length === 0 && <Note>{T('No recurring payments recognised yet. They need at least 3 monthly bookings (2 for yearly ones) — import a longer period (6–12 months).')}</Note>}
      {sugg > 0 && <div class="sub" style="padding:6px 16px">{T`${sugg} new item${sugg === 1 ? '' : 's'} to review (✓ confirm, ✕ not recurring). Only confirmed items count.`}</div>}
      {sections.map(([title, items]) => {
        if (!items.length) return null
        const cm = items.filter((r) => r.status === 'CONFIRMED').reduce((a, r) => a + monthly(r), 0)
        return <><Section>{title} ({items.length}){cm !== 0 ? T` · ${money(cm, true)} / month` : ''}</Section>{list(items)}</>
      })}
      {ended.length > 0 && <><Section onClick={() => { A.showEnded = !A.showEnded; notify() }}>{T`Ended (${ended.length})${A.showEnded ? '  ▴' : '  ▾'}`}</Section>{A.showEnded && list(ended)}</>}
      {rej.length > 0 && <><Section onClick={() => { A.showRejected = !A.showRejected; notify() }}>{T`Not recurring (${rej.length})${A.showRejected ? '  ▴' : '  ▾'}`}</Section>{A.showRejected && list(rej)}</>}
    </div>
  )
}

export function RecRow({ r, s }: { r: RecItem; s: State }) {
  const isNew = r.status === 'SUGGESTED'
  const mainId = s.fc.cycle.salary?.id
  const per = period(r.period)
  const info = r.id === mainId ? T`★ main income · ${TR(per.label)} · next ≈ ${day(recNextDate(r))}`
    : r.endDate && endsBefore(r, s.fc.today) ? T`${TR(per.label)} · ended ${date(r.endDate)}`
    : r.endDate ? T`${TR(per.label)} · ends ${date(r.endDate)} · next ≈ ${day(recNextDate(r))}`
    : !r.active && r.status !== 'REJECTED' ? T`${TR(per.label)} · last ${date(r.lastDate)} — ended? set an end date`
    : T`${TR(per.label)} · ${Categories.name(r.category)} · next ≈ ${day(recNextDate(r))}`
  return (
    <div class="row" style="padding:0" data-rec={r.name}>
      <div class="row click" style="flex:1;padding:4px 0" onClick={() => open({ t: 'rec', id: r.id })}>
        <div class="l"><div class={`t ${r.status === 'REJECTED' ? 'muted' : ''}`} style="font-weight:600">{isNew ? '● ' : ''}{r.name}</div>
          <div class={`sub ${!r.active && r.status === 'CONFIRMED' ? 'red' : ''}`}>{info}</div></div>
        <div class={`v mono ${r.status === 'REJECTED' ? 'muted' : amountClass(effAmount(r))}`}>{r.userAmount === null ? '' : '✎ '}{money(effAmount(r), true)}</div>
      </div>
      {isNew && <><Chip kind="ok" title={T('confirm')} onClick={() => write(() => A.store.setRec(r.id, 'CONFIRMED', r.userAmount))}>✓</Chip>
        <Chip kind="no" title={T('not recurring')} onClick={() => write(() => A.store.setRec(r.id, 'REJECTED', r.userAmount))}>✕</Chip></>}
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
      <Section>{T('Budgets this cycle')}<HelpDot id="budgets" /></Section>
      {s.carryPending.length > 0 && <Note action={T('Decide')} onClick={() => open({ t: 'carryReview' })}>
        {T`Budgets of ${monthName(s.carryPending[0].start, plusMonths)}: ${s.carryPending.filter((r) => r.limit - r.spent < 0).length} over, ${s.carryPending.filter((r) => r.limit - r.spent > 0).length} with money left. Carry into the next cycles?`}</Note>}
      <Btn block ghost onClick={() => X.takeOverBudgets(s)}>{T('Use average spending as budgets')}</Btn>
      {fc.budgets.length === 0 && <Note>{T('Budgets are limits per cycle and category (e.g. 400 € for groceries). What is left of them is set aside in the Spielraum. Tap a category below to set one.')}</Note>}
      {fc.budgets.map((b) => {
        const over = b.spent > b.effLimit
        const left = b.effLimit - b.spent
        let info = over ? T`${money(-left)} over` : T`${money(left)} left`
        if (b.fixedOpen > 0) info += T` · ${money(b.fixedOpen)} of it for recurring payments still due`
        const rm = recurringMonthly(b.category, s.recs, fc.today)
        if (rm > b.limit) info += T` · ⚠ recurring ${money(rm)} / month is more`
        if (s.avg[b.category] !== undefined) info += T` · Ø ${money(s.avg[b.category])} / month`
        return (
          <Card onClick={() => open({ t: 'budget', cat: b.category })} class="budget" id={`budget-${b.category}`}>
            <div class="row"><div class="l" style="font-size:16px;font-weight:600">{Categories.name(b.category)}</div><div class="v sub big">{T`${money(b.spent)} of ${money(b.effLimit)}`}</div></div>
            <Progress value={b.spent} max={b.effLimit} color={over ? 'var(--red)' : b.spent * 100 > b.effLimit * 85 ? 'var(--amber)' : 'var(--green)'} />
            {b.carry !== 0 && <div class="sub accent">{b.carry < 0 ? T`${money(b.limit)} − ${money(-b.carry)} overrun from earlier cycles` : T`${money(b.limit)} + ${money(b.carry)} left over from earlier cycles`}</div>}
            <div class={`sub big ${over ? 'red' : ''}`}>{info}</div>
          </Card>
        )
      })}
      <Section>{T('Spending by category')}</Section>
      <Card>
        <div class="row"><div class="l" /><div class="sub v" style="width:90px;font-weight:600">{T('Ø month')}</div><div class="sub v" style="width:90px;font-weight:600">{T('this cycle')}</div></div>
        {cats.length === 0 && <div class="sub big">{T('No spending in the data yet.')}</div>}
        {cats.map((c) => {
          const budget = s.data.budgets[c]
          const cur = fc.spendByCategory.get(c) ?? 0
          return <div class="row click" style="padding:6px 0" onClick={() => open({ t: 'budget', cat: c })}>
            <div class="l"><div class="t">{Categories.name(c)}</div><div class={`sub ${budget === undefined ? 'accent' : ''}`}>{budget !== undefined ? T`budget ${money(budget)}` : T('no budget · tap to set')}</div></div>
            <div class="v mono sub big" style="width:90px">{s.avg[c] !== undefined ? money(s.avg[c]) : '–'}</div>
            <div class={`v mono ${budget !== undefined && cur > budget ? 'red' : ''}`} style="width:90px;font-weight:600">{money(cur)}</div>
          </div>
        })}
      </Card>
      <div class="sub" style="padding:4px 16px">{T`Ø month: average of the last 3 complete months. Both columns include recurring payments, like the budgets. This cycle: ${cycleText(fc.cycle)}`}</div>
    </div>
  )
}

/** overview: only the budgets over their limit (the others are fine) */
function budgetsOver(bs: BudgetLine[]): string {
  const over = bs.filter((b) => b.spent > b.effLimit)
  return over.length ? over.map((b) => T`⚠ ${Categories.plain(b.category)} ${money(b.spent - b.effLimit)} over`).join(' · ') : T('no budget over its limit')
}

/** overview: the budgets with money left, most first (these add up to the line) */
function budgetsFree(bs: BudgetLine[]): string {
  const left = bs.filter((b) => b.reserve > 0).sort((a, b) => b.reserve - a.reserve)
  if (!left.length) return T('all budgets used up')
  const shown = left.slice(0, 5).map((b) => `${Categories.plain(b.category)} ${money(b.reserve)}`).join(' · ')
  return left.length > 5 ? shown + T` + ${left.length - 5} more` : shown
}
