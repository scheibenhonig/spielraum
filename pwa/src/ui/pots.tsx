import { t as T } from '../i18n'
import { type D, isBefore, plusDays, plusMonths } from '../core/dates'
import { useState } from 'preact/hooks'
import { Categories, Keys, notSpending } from '../core/categories'
import { type Tx } from '../core/model'
import { type Pot, type PotRow, cyclesUntil, monthsToGoal, perCycleFor, potAhead, potKey, potValue } from '../core/pots'
import { searchMatches } from '../core/search'
import { Text } from '../core/text'
import { type State } from '../data/compute'
import { A, back, open, write } from './ctx'
import { Btn, Card, Dialog, Divider, Note, PotChart, Progress, Row, Section, choose, confirmDialog, form, needs, showDialog, toast } from './kit'
import { date, eurosInput, money, monthName, monthShort } from './format'
import { ActionRow, PageFrame, SearchableTxList, TxList } from './pages'

const abs = Math.abs

// ---------------------------------------------------------------- what a pot looks like now
export interface PotNow {
  pot: Pot
  rows: PotRow[]
  /** this cycle's row (deposit, spent …) */
  cur: PotRow | null
  /** in the pot now (with this cycle; below zero: advanced) */
  balance: number
  /** put in so far */
  funded: number
  /** the date is before the running cycle */
  over: boolean
  cycleStart: D
}
export function potNow(s: State, p: Pot): PotNow {
  const rows = s.potRows.get(p.id) ?? []
  const cur = rows.find((r) => r.start === s.fc.cycle.start) ?? null
  const last = rows.length ? rows[rows.length - 1] : null
  const balance = last ? last.balance : p.initial, funded = last ? last.funded : p.initial
  return { pot: p, rows, cur, balance, funded, over: p.date !== null && isBefore(p.date, s.fc.cycle.start), cycleStart: s.fc.cycle.start }
}

/** one line about where the pot stands */
function status(n: PotNow): string {
  const p = n.pot, dep = n.cur?.deposit ?? 0
  if (p.closed) return T`closed on ${date(p.closed)}`
  if (n.over) return n.balance > 0 ? T`goal over · ${money(n.balance)} left, you can close it` : T('goal over · used up, you can close it')
  if (p.from !== undefined) return n.balance < 0 ? (p.from ? T`overrun of ${Categories.name(p.from)} · made up by ${date(p.date ?? n.cycleStart)}` : T`deficit · made up by ${date(p.date ?? n.cycleStart)}`) : T('made up · closes by itself')
  if (p.date && p.goal !== null) {
    const adv = n.balance < 0 ? T` · ${money(-n.balance)} advanced` : ''
    return T`until ${date(p.date)} · ${money(dep)} this cycle${n.cur?.fixed ? T(' (set by you)') : ''}${adv}`
  }
  return dep > 0 ? T`${money(dep)} per cycle` : T('no regular deposit')
}

// ---------------------------------------------------------------- the tab
export function PotsTab({ s }: { s: State }) {
  const open_ = s.pots.filter((p) => p.closed === null)
  // closed balancing pots are of no interest after a month
  const closed = s.pots.filter((p) => p.closed !== null && !(p.from !== undefined && p.closed < plusDays(s.fc.today, -30)))
  return (
    <div class="col">
      <Section>{T('Pots')}</Section>
      {open_.length > 0 && s.recs.some((r) => r.status === 'CONFIRMED' && r.sign < 0 && r.category === 'transfer') && s.fc.transfers < 0 &&
        <Note>{T('Do you save for a pot by standing order onto a savings account? Then let that account count in the Spielraum (⋮ → Accounts & balances), otherwise the money is taken off twice: as a transfer and as a deposit.')}</Note>}
      {open_.length === 0 && <Note>{T('A pot saves up for something — a holiday, a bike, presents — or keeps money you put aside, e.g. a gift. Its deposits come out of the Spielraum bit by bit; what you pay from it does not.')}</Note>}
      {open_.map((p) => { const n = potNow(s, p); return (
        <Card onClick={() => open({ t: 'pot', id: p.id })} class="budget" id={`pot-${p.id}`}>
          <div class="row"><div class="l" style="font-size:16px;font-weight:600">💰 {p.name}</div>
            <div class="v big">{p.goal !== null ? T`${money(n.funded)} of ${money(p.goal)}` : money(n.balance)}</div></div>
          {p.goal !== null && <Progress value={Math.max(0, n.funded)} max={p.goal} color="var(--accent)" />}
          <div class="sub big">{status(n)}</div>
        </Card>) })}
      <Btn block id="new-pot" onClick={() => potForm(s, null)}>{T('＋ New pot')}</Btn>
      {s.fc.potDeposits > 0 && <div class="sub" style="padding:6px 16px">{T`Into pots this cycle: ${money(s.fc.potDeposits)} — out of the Spielraum.`}</div>}
      {closed.length > 0 && <><Section>{T('Closed')}</Section><Card>{closed.map((p, k) => <>{k > 0 && <Divider />}
        <Row label={`💰 ${p.name}`} value={money(potNow(s, p).balance)} color="muted" sub={status(potNow(s, p))} onClick={() => open({ t: 'pot', id: p.id })} /></>)}</Card></>}
    </div>
  )
}

// ---------------------------------------------------------------- a pot
export function PotPage({ s, id }: { s: State; id: string }) {
  const p = s.pots.find((x) => x.id === id)
  if (!p) return <PageFrame title={T('Pot')}><div class="sub big" style="padding:12px">{T('This pot is gone.')}</div></PageFrame>
  const n = potNow(s, p)
  const counted = new Set(s.fc.accounts.map((a) => a.id))
  const paid = s.txs.filter((t) => counted.has(t.account) && s.cat.of(t) === p.cat)
  const ahead = p.closed ? [] : potAhead(p, { funded: n.funded, balance: n.balance }, s.fc.cycle.start)
  const overflows = n.rows.filter((r) => r.overflow > 0)
  const past = n.rows.slice(-6)
  const bars = [...past.map((r) => ({ label: monthShort(plusDays(r.start, 14)), value: r.balance, current: r.start === s.fc.cycle.start })),
    ...ahead.map((a) => ({ label: (a.goal ? '🎯' : '') + monthShort(plusDays(a.start, 14)), value: a.balance }))]
  const dep = n.cur?.deposit ?? 0
  return (
    <PageFrame title={`💰 ${p.name}`}>
      <Card>
        {p.goal !== null ? <>
          <Row label={p.from !== undefined ? T('Made up') : T('Saved')} bold value={T`${money(n.funded)} of ${money(p.goal)}`} />
          <Progress value={Math.max(0, n.funded)} max={p.goal} color="var(--accent)" />
          <Row label={n.balance < 0 ? T('Advanced') : T('In the pot')} value={money(Math.abs(n.balance))} color=''
            sub={n.balance < 0 ? T`paid ahead from the pot; the deposits until ${date(p.date!)} make it up` : n.funded > n.balance ? T`${money(n.funded - n.balance)} paid from it so far` : undefined} />
        </> : <Row label={T('In the pot')} bold value={money(n.balance)} />}
        <div class="sub big">{status(n)}</div>
        {!p.closed && !(p.advance && n.cur?.start === p.created) && <ActionRow label={T`This cycle: ${money(dep)} into the pot`} sub={n.cur?.fixed ? T('set by you · tap to change') : p.date ? T('automatic: what is missing, spread over the cycles left · tap to change for this cycle') : T('tap to change for this cycle')}
          onClick={() => depositDialog(s, p, n)} />}
        {!p.closed && n.over && <div style="display:flex;gap:8px;margin-top:8px"><Btn onClick={() => closePot(s, p, n.balance)}>{T('Close the pot')}</Btn></div>}
      </Card>
      {bars.length >= 2 && <Card><PotChart bars={bars} />
        <div class="sub">{ahead.length ? T('In the pot at the end of each cycle, with the look ahead to the goal (🎯).') : T('In the pot at the end of each cycle.')}{n.balance < 0 ? ' ' + T('Below zero: paid ahead; the next deposits make it up.') : ''}</div></Card>}
      {overflows.length > 0 && <Card>{overflows.map((r) => <Row label={T`More than in the pot · ${monthShort(plusDays(r.start, 14))}`} value={money(-r.overflow, true)} color="red"
        sub={T('spent beyond what the pot could pay: counts in the Spielraum of that cycle')} />)}</Card>}
      {!p.closed && <Card>
        {p.from === undefined && <ActionRow label={T('＋ Pay a booking from the pot')} sub={T('e.g. the flight or the hotel; it then does not count in the Spielraum')} onClick={() => open({ t: 'potAdd', id: p.id })} />}
        <ActionRow label={T('＋ Put money in')} sub={T('from this cycle’s Spielraum')} onClick={() => moneyDialog(s, p, 'in')} />
        {n.balance > 0 && <ActionRow label={T('Take money out')} sub={T('into this cycle’s Spielraum')} onClick={() => moneyDialog(s, p, 'out', n.balance)} />}
        <ActionRow label={T('Edit…')} sub={p.goal !== null ? T`goal ${money(p.goal)}${p.date ? T` on ${date(p.date)}` : ''}` : T('name, goal, date')} onClick={() => potForm(s, p)} />
        {!n.over && <ActionRow label={T('Close the pot')} sub={n.balance > 0 ? T`${money(n.balance)} go back into the Spielraum` : n.balance < 0 ? T`the ${money(-n.balance)} advanced come out of this cycle’s Spielraum` : T('nothing left in it')} onClick={() => closePot(s, p, n.balance)} />}
      </Card>}
      <TxList s={s} title={T`Paid from the pot`} txs={paid} />
      {paid.length === 0 && <div class="sub big" style="padding:4px 16px">{T('Nothing paid from it yet. Open a booking and choose “Pay from a pot”, or book into the category of the pot.')}</div>}
      {(p.adds.length > 0 || p.outs.length > 0) && <><Section>{T('Put in and taken out')}</Section><Card>
        {p.adds.map((a) => { const t = a.tx ? s.data.txs.find((x) => x.id === a.tx) : null; return <Row label={t ? T`From ${Keys.display(t)}` : T('Put in')} value={money(a.amount, true)} color="green" sub={date(a.date)} onClick={t ? () => open({ t: 'booking', id: t.id }) : undefined} /> })}
        {p.outs.map((o) => <Row label={T('Taken out')} value={money(-o.amount, true)} color="red" sub={date(o.date)} />)}
      </Card></>}
      {p.closed && <Card><Btn ghost onClick={async () => { if (await confirmDialog(T`Delete ${p.name}?`, T('The pot goes; its bookings stay and count in the Spielraum again.'), T('Delete'), true)) { await write(async () => { await A.store.setSetting(potKey(p.id), null) }); back() } }}>{T('Delete the pot')}</Btn></Card>}
    </PageFrame>
  )
}

/** pick a booking to pay from the pot */
export function PotAddPage({ s, id }: { s: State; id: string }) {
  const p = s.pots.find((x) => x.id === id)
  if (!p) return null
  const counted = new Set(s.fc.accounts.map((a) => a.id))
  const cand = s.txs.filter((t) => counted.has(t.account) && t.amount < 0 && s.cat.of(t) !== p.cat && !notSpending.has(s.cat.of(t))).slice(0, 400)
  return <PageFrame title={T`Pay from ${p.name}`}>
    <div class="sub big" style="padding:4px 16px">{T`Tap a booking to pay it from the pot ${p.name}: it then does not count in the Spielraum.`}</div>
    <SearchableTxList s={s} hint={T('Search name, purpose, amount')} empty={T('Nothing to add.')} list={(q) => (q === '' ? cand : cand.filter((t) => searchMatches(t, q, Categories.name(s.cat.of(t)))))}
      sub={(t) => `${date(t.date)} · ${Categories.name(s.cat.of(t))}`} onPick={(t) => { write(() => A.store.setTxCategory(t.id, p.cat)); toast(T`Paid from ${p.name}`) }} />
  </PageFrame>
}

// ---------------------------------------------------------------- dialogs
function newId(name: string) { return Categories.newId('pot ' + name) }

/** new pot or change one: name, goal amount and date (both optional), deposit without a date */
/** new pot (the wizard) or change one: name, goal, date or deposit per cycle */
export async function potForm(s: State, p: Pot | null): Promise<string | undefined> {
  if (!p) return potWizard(s)
  const r = await form(T`Edit ${p.name}`, [
    { key: 'name', label: T('What for, e.g. Holiday'), value: p.name, required: true },
    { key: 'goal', label: T('Goal (€)'), type: 'number', value: p.goal != null ? eurosInput(p.goal) : '' },
    { key: 'date', label: T('By when (empty: not fixed yet)'), type: 'date', value: p.date ?? '' },
    { key: 'monthly', label: T('Without a date: per cycle (€)'), type: 'number', value: p.monthly != null ? eurosInput(p.monthly) : '' },
  ], { ok: T('Save'),
    text: T('With a date the deposit is automatic: what is missing, spread over the cycles until then. Without a date you put a fixed amount in each cycle until the goal is reached.')
      + (p.date && p.date <= s.fc.cycle.end ? '\n\n' + T('The date is in this cycle: raising the goal now comes out of this cycle’s Spielraum at once. To spread it, move the date later.') : ''),
    validate: (v): Record<string, string> | null => {
      const d = String(v.date ?? '').trim(), m = String(v.monthly ?? '').trim()
      const bad = needs(v, { goal: 'amount' }); if (bad) return bad
      if (m && Text.cents(m) === null) return { monthly: T('Please enter an amount like 12,50.') }
      if (!d && !m) return { monthly: T('Without a date, choose how much goes in per cycle.') }
      return null
    } })
  if (!r || 'neutral' in r) return
  const date_ = String(r.date ?? '').trim() || null
  const monthly = !date_ && String(r.monthly ?? '').trim() ? abs(Text.cents(r.monthly as string)!) : null
  await write(() => A.store.setSetting(potKey(p.id), potValue({ ...p, name: (r.name as string).trim(), goal: abs(Text.cents(r.goal as string)!), date: date_, monthly })))
  return p.id
}

/** the wizard for a new pot: what for and how much → is the date fixed? → per cycle (live) → create */
interface Preset { name: string; goal: number; from: string }
export function potWizard(s: State, preset?: Preset): Promise<string | undefined> {
  return showDialog<string>((close) => <PotWizard s={s} close={close} preset={preset} />).then(async (r) => {
    if (!r) return undefined
    const o = JSON.parse(r) as { name: string; goal: number; date: D | null; monthly: number | null }
    const id = newId(o.name)
    const np: Pot = { id, name: o.name, cat: id, goal: o.goal, date: o.date, monthly: o.monthly, created: s.fc.cycle.start, closed: null, initial: 0, dep: {}, adds: [], outs: [],
      ...(preset ? { advance: preset.goal, from: preset.from, cap: preset.goal, dep: preset.from ? { [s.fc.cycle.start]: 0 } : {} } : {}) }
    await write(async () => { await A.store.setSetting('cat:' + id, '💰|' + o.name); await A.store.setSetting(potKey(id), potValue(np)) })
    open({ t: 'pot', id })
    return id
  })
}

function PotWizard({ s, close, preset }: { s: State; close: (v?: string) => void; preset?: Preset }) {
  // balancing an overrun: the deposits start with the next cycle (this one is relieved)
  const start = preset?.from ? plusMonths(s.fc.cycle.start, 1) : s.fc.cycle.start
  const [step, setStep] = useState(preset ? 1 : 0)
  const [name, setName] = useState(preset?.name ?? '')
  const [amount, setAmount] = useState(preset ? eurosInput(preset.goal) : '')
  const [fixed, setFixed] = useState<boolean | null>(preset ? true : null)
  const [date_, setDate] = useState<D>(plusMonths(s.fc.cycle.end, preset ? 1 : 6))
  const goal = Text.cents(amount) !== null ? abs(Text.cents(amount)!) : 0
  const maxMonthly = Math.max(100000, Math.ceil(goal / 300) * 100)
  const [monthly, setMonthly] = useState(preset ? Math.max(1000, Math.ceil(preset.goal / 2 / 1000) * 1000) : 0)
  const [err, setErr] = useState('')
  const per = fixed && goal > 0 ? perCycleFor(goal, start, date_) : 0
  const months = fixed ? cyclesUntil(start, date_) + 1 : monthsToGoal(goal, 0, monthly)
  const reach = !fixed && months ? plusMonths(start, months - 1) : null
  const next = () => {
    if (step === 0) {
      if (!name.trim()) return setErr(T('Please fill in what you save for.'))
      if (goal <= 0) return setErr(T('Please enter an amount like 2000.'))
      setErr(''); if (!monthly) setMonthly(Math.min(maxMonthly, Math.max(1000, Math.ceil(goal / 12 / 1000) * 1000))); return setStep(1)
    }
    if (step === 1) {
      if (fixed && date_ <= s.fc.today) return setErr(T('Please choose a day in the future.'))
      setErr(''); return setStep(2)
    }
    close(JSON.stringify({ name: name.trim(), goal, date: fixed ? date_ : null, monthly: fixed ? null : monthly }))
  }
  const shift = (n: number) => { const d = plusMonths(date_, n); if (d > s.fc.today) setDate(d) }
  return <Dialog title={T('New pot')} buttons={<>
    <button type="button" onClick={() => (step === (preset ? 1 : 0) ? close(undefined) : setStep(step - 1))}>{step === (preset ? 1 : 0) ? T('Cancel') : T('Back')}</button>
    <span class="sp" />
    <button type="button" id="dlg-ok" disabled={step === 1 && fixed === null} onClick={next}>{step === 2 ? T('Create') : T('Next')}</button></>}>
    <div class="wizard">
      {!preset && <div class="sub" style="margin-bottom:8px">{T`Step ${step + 1} of 3`}</div>}
      {step === 0 && <>
        <label class="f">{T('I save for …')}</label>
        <input data-k="name" value={name} placeholder={T('e.g. Holiday, bike, emergency fund')} onInput={(e) => setName((e.target as HTMLInputElement).value)} autocomplete="off" />
        <label class="f">{T('Amount (€)')}</label>
        <input data-k="amount" inputMode="decimal" value={amount} placeholder="2000" onInput={(e) => setAmount((e.target as HTMLInputElement).value)} autocomplete="off" />
      </>}
      {step === 1 && <>
        <div style="font-weight:600;margin-bottom:6px">{preset ? (preset.from ? T`${Categories.name(preset.from)}: make up ${money(goal)} by when?` : T`Deficit: make up ${money(goal)} by when?`) : T`When will you spend the ${money(goal)}?`}</div>
        {preset && <div class="sub" style="margin-bottom:8px">{preset.from ? T('A balancing pot pays the overrun now, so this cycle’s Spielraum is not hit; from the next cycle on you pay it back. If a corrected booking makes the overrun smaller, the pot follows; it closes by itself when done.') : T('Each cycle a deposit goes into this pot until the deficit is made up; it closes by itself when done.')}</div>}
        <div class="seg" style="margin:0 0 10px">
          <button type="button" class={fixed === true ? 'on' : ''} data-k="fixed" onClick={() => setFixed(true)}>{preset ? T('By a date') : T('Date is fixed')}</button>
          <button type="button" class={fixed === false ? 'on' : ''} data-k="open" onClick={() => setFixed(false)}>{preset ? T('Amount per cycle') : T('Not fixed yet')}</button>
        </div>
        {fixed === true && <>
          <div style="display:flex;gap:6px;align-items:center">
            <button type="button" class="chip" onClick={() => shift(-1)} aria-label={T('a month earlier')}>◀</button>
            <input data-k="date" type="date" value={date_} onInput={(e) => { const v = (e.target as HTMLInputElement).value; if (v) setDate(v) }} style="flex:1" />
            <button type="button" class="chip" onClick={() => shift(1)} aria-label={T('a month later')}>▶</button>
          </div>
          <div class="wiz-result" id="wiz-result">{T`${money(per)} per cycle`}<span class="sub">{T` · ${months} cycle${months === 1 ? '' : 's'} until ${date(date_)}`}</span></div>
        </>}
        {fixed === false && <>
          <label class="f">{T('Put aside per cycle')}</label>
          <input data-k="monthly" type="range" min="1000" max={maxMonthly} step="1000" value={monthly} onInput={(e) => setMonthly(+(e.target as HTMLInputElement).value)} style="width:100%" />
          <div class="wiz-result" id="wiz-result">{T`${money(monthly)} per cycle`}<span class="sub">{reach ? T` · goal reached in ${monthName(reach, plusMonths)} (${months} cycles)` : ''}</span></div>
        </>}
      </>}
      {step === 2 && <>
        <div style="font-size:18px;font-weight:600">💰 {name.trim()}</div>
        <div class="sub big" style="margin:6px 0">{fixed ? T`${money(goal)} by ${date(date_)} · ${money(per)} per cycle, automatic` : T`${money(goal)} · ${money(monthly)} per cycle · reached about ${monthName(reach!, plusMonths)}`}</div>
        <div class="sub">{preset ? T('This cycle’s Spielraum is relieved by the overrun; from the next cycle on the deposits pay it back. You can change a single cycle’s deposit at any time.') : T('The deposits come out of the Spielraum each cycle. What you pay from the pot does not count in it: open a booking and choose “Pay from a pot”. You can change the deposit for a single cycle at any time.')}</div>
      </>}
      {err && <div class="f-err" role="alert" style="margin-top:8px">{err}</div>}
    </div>
  </Dialog>
}

async function depositDialog(s: State, p: Pot, n: PotNow) {
  const start = s.fc.cycle.start
  const r = await form(T`${p.name}: this cycle`, [{ key: 'a', label: T('Into the pot this cycle (€)'), type: 'number', value: eurosInput(n.cur?.deposit ?? 0) }], {
    text: p.date ? T('Only for this cycle. The next cycles adjust by themselves: less now means a bit more later, so the goal is still reached.') : T('Only for this cycle.'),
    neutral: n.cur?.fixed ? T('Automatic again') : undefined, validate: (v) => needs(v, { a: 'amount' }) })
  if (!r) return
  const dep = { ...p.dep }
  if ('neutral' in r) delete dep[start]; else dep[start] = abs(Text.cents(r.a as string)!)
  await write(() => A.store.setSetting(potKey(p.id), potValue({ ...p, dep })))
}

async function moneyDialog(s: State, p: Pot, dir: 'in' | 'out', max = 0) {
  const r = await form(dir === 'in' ? T`Put money into ${p.name}` : T`Take money out of ${p.name}`, [{ key: 'a', label: T('Amount (€)'), type: 'number' }], {
    text: dir === 'in' ? T('It comes out of this cycle’s Spielraum, once.') : T`Up to ${money(max)}. It goes into this cycle’s Spielraum.`,
    validate: (v) => needs(v, { a: 'amount' }) ?? (dir === 'out' && abs(Text.cents(v.a as string)!) > max ? { a: T`At most ${money(max)}.` } : null) })
  if (!r || 'neutral' in r) return
  const a = abs(Text.cents(r.a as string)!)
  const today = s.fc.today
  const np = dir === 'in' ? { ...p, adds: [...p.adds, { date: today, amount: a, tx: '' }] } : { ...p, outs: [...p.outs, { date: today, amount: a }] }
  await write(() => A.store.setSetting(potKey(p.id), potValue(np)))
}

async function closePot(s: State, p: Pot, balance: number) {
  const text = balance > 0 ? T`${money(balance)} are left: they go back into this cycle’s Spielraum (like income). The bookings paid from it stay paid from it.`
    : balance < 0 ? T`${money(-balance)} were advanced and not saved yet: they come out of this cycle’s Spielraum. The bookings paid from it stay paid from it.`
    : T('The bookings paid from it stay paid from it.')
  if (!(await confirmDialog(T`Close ${p.name}?`, text, T('Close the pot')))) return
  const today = s.fc.today
  const np = balance > 0 ? { ...p, outs: [...p.outs, { date: today, amount: balance }] } : balance < 0 ? { ...p, adds: [...p.adds, { date: today, amount: -balance, tx: '' }] } : p
  await write(() => A.store.setSetting(potKey(p.id), potValue({ ...np, closed: today })))
}

/** budget page: make an overrun of this cycle up later — a balancing pot pays it now, the next cycles pay it back */
export async function balanceOverrun(s: State, cat: string, over: number) {
  const id = await potWizard(s, { name: T`Make up ${Categories.plain(cat)}`, goal: over, from: cat })
  if (id) toast(T`${money(over)} are made up later`)
}

// ---------------------------------------------------------------- from a booking
/** booking page: pay a spending from a pot (or not any more) */
export async function payFromPot(s: State, t: Tx) {
  const inPot = s.pots.find((p) => p.cat === s.cat.of(t))
  if (inPot) {
    if (await confirmDialog(T`Paid from ${inPot.name}`, T('Take it out of the pot? It then counts in the Spielraum again, in its own category.'), T('Take out of the pot')))
      await write(() => A.store.setTxCategory(t.id, null))
    return
  }
  const pots = s.pots.filter((p) => p.closed === null)
  const i = await choose(T('Pay from which pot?'), [...pots.map((p) => `💰 ${p.name}`), T('＋ New pot…')])
  if (i === undefined) return
  const id = i < pots.length ? pots[i].cat : await potForm(s, null)
  if (id) await write(() => A.store.setTxCategory(t.id, id))
}

/** booking page: put (a part of) an income into a pot, so it does not raise the Spielraum; [offer]: asked from the
 * overview, with "count as income" to stop asking */
export async function incomeToPot(s: State, t: Tx, offer = false) {
  const holding = s.pots.find((p) => p.adds.some((a) => a.tx === t.id))
  const pots = s.pots.filter((p) => p.closed === null)
  let p = holding
  if (!p) {
    const i = await choose(T('Into which pot?'), [...pots.map((x) => `💰 ${x.name}`), T('＋ New pot…'), ...(offer ? [T('Count as income')] : [])], { text: T`${Keys.display(t)} · ${money(t.amount, true)}: what you put into a pot stays in your balance, but not in the Spielraum.` })
    if (i === undefined) return
    if (i === pots.length + 1) { await write(() => A.store.setSetting(`aside_skip:${t.id}`, '1')); return }
    if (i < pots.length) p = pots[i]
    else {
      const id = await potForm(s, null); if (!id) return
      const st = A.s; p = st?.pots.find((x) => x.id === id); if (!p) return
    }
  }
  const prev = p.adds.find((a) => a.tx === t.id)
  const r = await form(T`Into ${p.name}`, [{ key: 'a', label: T('Amount (€)'), type: 'number', value: eurosInput(prev?.amount ?? t.amount), hint: T`of ${money(t.amount)} — the rest counts as income of this cycle` }], {
    neutral: prev ? T('Take it out again') : undefined,
    validate: (v) => needs(v, { a: 'amount' }) ?? (abs(Text.cents(v.a as string)!) > t.amount ? { a: T`At most ${money(t.amount)}.` } : null) })
  if (!r) return
  const adds = p.adds.filter((a) => a.tx !== t.id)
  if (!('neutral' in r)) adds.push({ date: t.date, amount: abs(Text.cents(r.a as string)!), tx: t.id })
  const target = p
  await write(() => A.store.setSetting(potKey(target.id), potValue({ ...target, adds })))
}

/** the rows on a booking page */
export function PotRows({ s, t }: { s: State; t: Tx }) {
  const inPot = s.pots.find((p) => p.cat === s.cat.of(t))
  const holding = s.pots.find((p) => p.adds.some((a) => a.tx === t.id))
  if (t.amount < 0) return inPot
    ? <ActionRow label={T`💰 Paid from ${inPot.name}`} sub={T('not in the Spielraum · tap to take it out of the pot')} onClick={() => payFromPot(s, t)} />
    : <ActionRow label={T('💰 Pay from a pot…')} sub={T('e.g. holiday: it then does not count in the Spielraum')} onClick={() => payFromPot(s, t)} />
  const a = holding?.adds.find((x) => x.tx === t.id)
  return holding && a
    ? <ActionRow label={T`💰 ${money(a.amount)} in ${holding.name}`} sub={T('not in the Spielraum · tap to change')} onClick={() => incomeToPot(s, t)} />
    : <ActionRow label={T('💰 Put into a pot…')} sub={T('e.g. a gift: it does not raise this cycle’s Spielraum')} onClick={() => incomeToPot(s, t)} />
}

export type { D }
