import { t as T, lang } from '../i18n'
import { useState } from 'preact/hooks'
import type { State } from '../data/compute'
import { Card, Section } from './kit'
import { PageFrame } from './pages'
import { money } from './format'
import { open } from './ctx'
import { HelpDot } from './helpcenter'

/**
 * PROTOTYPE: the Spielraum as blocks. The cycle's income is cut into blocks of 100 € (200 € or more for big incomes);
 * each block is coloured by where the money goes. Filled = already happened, outlined = still to come.
 * Colours: categorical slots validated for adjacent order in light and dark mode (blue, orange, violet, magenta, green);
 * “other” is neutral grey and always labelled.
 */
interface Seg { id: string; label: string; amount: number; color: string; hollow?: boolean }

const pos = (v: number) => Math.max(0, v)

export function segments(s: State): { segs: Seg[]; income: number } {
  const fc = s.fc
  const income = pos(fc.moneyIn) + pos(fc.openIn)
  const fixPaid = pos(-fc.fixedPaid), fixOpen = pos(-fc.openOut)
  const variable = pos(-(fc.variableSpent - fc.budgetSpent)), budgetSpent = pos(-fc.budgetSpent)
  const plannedPaid = pos(-fc.plannedPaid), plannedOpen = pos(-fc.plannedOpen) + pos(fc.savings)
  const budgets = pos(fc.budgetReserve)
  const pots = pos(fc.potDeposits) + pos(fc.potOverflow)
  const free = fc.free
  const known = fixPaid + fixOpen + budgetSpent + variable + plannedPaid + plannedOpen + budgets + pots + pos(free)
  const other = pos(income - known)
  const segs: Seg[] = [
    { id: 'fixPaid', label: T('Fixed costs paid'), amount: fixPaid, color: 'var(--v1)' },
    { id: 'fixOpen', label: T('Fixed costs still due'), amount: fixOpen, color: 'var(--v1)', hollow: true },
    { id: 'budgetSpent', label: T('Spending in budgets'), amount: budgetSpent, color: 'var(--v4)' },
    { id: 'budgets', label: T('Still free in budgets'), amount: budgets, color: 'var(--v4)', hollow: true },
    { id: 'variable', label: fc.budgets.length > 0 ? T('Other variable spending') : T('Variable spending so far'), amount: variable, color: 'var(--v2)' },
    { id: 'plannedPaid', label: T('Planned, paid'), amount: plannedPaid, color: 'var(--v3)' },
    { id: 'plannedOpen', label: fc.savings ? T('Planned & saving up') : T('Planned, still due'), amount: plannedOpen, color: 'var(--v3)', hollow: true },
    { id: 'pots', label: T('Deposits into pots'), amount: pots, color: 'var(--v6)' },
    { id: 'other', label: T('Other (transfers)'), amount: other, color: 'var(--v0)' },
    { id: 'free', label: T('Spielraum'), amount: pos(free), color: 'var(--v5)' },
  ]
  if (free < 0) segs.push({ id: 'over', label: T('More than came in'), amount: -free, color: 'var(--red)', hollow: true })
  return { segs: segs.filter((x) => x.amount > 0), income }
}

/** block size: 100 € up to 8.000 € income, then 200 €, 500 € … so that there are at most ~80 blocks */
export function unitFor(total: number): number {
  for (const u of [10000, 20000, 50000, 100000]) if (total / u <= 80) return u
  return 200000
}

/** blocks per segment by the largest remainder, so the blocks add up to the rounded total */
export function blocks(amounts: number[], unit: number): number[] {
  const exact = amounts.map((a) => a / unit)
  const n = exact.map(Math.floor)
  const target = Math.round(exact.reduce((a, b) => a + b, 0))
  const order = exact.map((e, i) => [e - Math.floor(e), i] as const).sort((a, b) => b[0] - a[0])
  for (let k = 0; n.reduce((a, b) => a + b, 0) < target && k < order.length; k++) n[order[k][1]]++
  return n
}

export function SpielraumViz({ s }: { s: State }) {
  const { segs, income } = segments(s)
  const total = segs.reduce((a, x) => a + x.amount, 0)
  const unit = unitFor(total)
  const counts = blocks(segs.map((x) => x.amount), unit)
  const [sel, setSel] = useState<string | null>(null)
  const cells: { seg: Seg; i: number }[] = []
  segs.forEach((seg, k) => { for (let i = 0; i < counts[k]; i++) cells.push({ seg, i: cells.length }) })
  const pick = (id: string) => setSel(sel === id ? null : id)
  const freeSeg = segs.find((x) => x.id === 'free')
  return (
    <PageFrame title={T('Where your money goes')}>
      <Card class="viz-card">
        <div class="viz-head">
          <div><div class="sub big">{T('Spielraum')}</div>
            <div class="viz-free">{money(freeSeg ? freeSeg.amount : 0)}</div>
            <div class="sub">{T`of ${money(income)} income`}</div></div>
          <div class="viz-unit"><span class="viz-cell hollow" style="--c:var(--sub)" />{T`= ${(unit / 100).toLocaleString(lang === 'de' ? 'de-DE' : 'en-GB')} €`}</div>
        </div>
        <div class="viz-grid" id="viz-grid" role="img" aria-label={T('Blocks for the income of this cycle, coloured by where the money goes. The list below has the amounts.')}>
          {cells.map(({ seg, i }) => (
            <button class={`viz-cell ${seg.hollow ? 'hollow' : ''} ${sel && sel !== seg.id ? 'dim' : ''}`} style={`--c:${seg.color};--d:${Math.min(i, 80) * 12}ms`}
              title={`${seg.label}: ${money(seg.amount)}`} aria-label={`${seg.label}: ${money(seg.amount)}`} onClick={() => pick(seg.id)} />
          ))}
        </div>
        <div class="sub viz-hint">{T('Filled = already paid or received · outlined = still to come. Tap a colour to highlight it.')}</div>
      </Card>
      <Section>{T('Amounts')}<HelpDot id="spielraum" /></Section>
      <Card id="viz-legend">
        {segs.map((seg, k) => (
          <button class={`viz-row ${sel === seg.id ? 'on' : ''} ${sel && sel !== seg.id ? 'dim' : ''}`} id={`viz-${seg.id}`} onClick={() => pick(seg.id)}>
            <span class={`viz-cell ${seg.hollow ? 'hollow' : ''}`} style={`--c:${seg.color}`} aria-hidden="true" />
            <span class="l">{seg.label}</span>
            <span class="n sub">{T`${counts[k]} ×`}</span>
            <span class={`v ${seg.id === 'free' ? 'bold' : ''}`}>{money(seg.amount)}</span>
          </button>
        ))}
      </Card>
      <div class="sub" style="padding:6px 16px">
        <span class="click accent" onClick={() => open({ t: 'helpTopic', id: 'spielraum' })}>{T('How the Spielraum is calculated')} ›</span>
      </div>
    </PageFrame>
  )
}
