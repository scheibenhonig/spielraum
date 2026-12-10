import { t as T, tr as TR } from '../i18n'
import { type ComponentChildren, type JSX, type VNode } from 'preact'
import { useEffect, useRef, useState } from 'preact/hooks'
import { type D, daysBetween, epoch } from '../core/dates'
import { date as fmtDate, moneyShort, money } from './format'

// ---- small building blocks
export const Card = (p: { children?: ComponentChildren; onClick?: () => void; class?: string; id?: string }) =>
  <div class={`card ${p.onClick ? 'click' : ''} ${p.class ?? ''}`} onClick={p.onClick} id={p.id}>{p.children}</div>

export const Section = (p: { children?: ComponentChildren; onClick?: () => void }) =>
  <div class={`section ${p.onClick ? 'click' : ''}`} onClick={p.onClick}>{p.children}</div>

export const Divider = () => <div class="divider" />

export function Row(p: { label: ComponentChildren; value?: ComponentChildren; color?: string; bold?: boolean; sub?: ComponentChildren; onClick?: () => void; right?: ComponentChildren; class?: string }) {
  return (
    <div class={`row ${p.onClick ? 'click' : ''} ${p.bold ? 'bold' : ''} ${p.class ?? ''}`} onClick={p.onClick ? (e) => { e.stopPropagation(); p.onClick!() } : undefined}>
      <div class="l"><div class="t">{p.label}</div>{p.sub != null && p.sub !== '' && <div class="sub">{p.sub}</div>}</div>
      {p.value != null && <div class={`v mono ${p.color ?? ''}`}>{p.value}</div>}
      {p.right}
    </div>
  )
}

export const Btn = (p: { children?: ComponentChildren; onClick?: () => void; ghost?: boolean; danger?: boolean; block?: boolean; disabled?: boolean; id?: string; type?: 'button' | 'submit' }) =>
  <button id={p.id} type={p.type ?? 'button'} disabled={p.disabled} class={`btn ${p.ghost ? 'ghost' : ''} ${p.danger ? 'danger' : ''} ${p.block ? 'block' : ''}`} onClick={p.onClick}>{p.children}</button>

export const Chip = (p: { children?: ComponentChildren; onClick?: () => void; on?: boolean; kind?: 'ok' | 'no' | 'accent'; title?: string }) =>
  <button class={`chip ${p.on ? 'on' : ''} ${p.kind ?? ''}`} title={p.title} onClick={p.onClick}>{p.children}</button>

export const Chips = (p: { children?: ComponentChildren; wrap?: boolean }) => <div class={`chips ${p.wrap ? 'wrap' : ''}`}>{p.children}</div>

export function Note(p: { children?: ComponentChildren; action?: string; onClick?: () => void }) {
  return <div class={`card note ${p.onClick ? 'click' : ''}`} onClick={p.onClick}><div style="flex:1">{p.children}</div>{p.action && <div class="act">{p.action}</div>}</div>
}

export function Progress(p: { value: number; max: number; color: string }) {
  const pct = p.max <= 0 ? 100 : Math.max(0, Math.min(100, (p.value * 100) / p.max))
  return <div class="progress"><div style={`width:${pct}%;background:${p.color}`} /></div>
}

export const amountClass = (c: number) => (c < 0 ? 'red' : c > 0 ? 'green' : 'muted')

// ---- dialogs (promise based, rendered by <DialogHost/>)
interface Dlg { id: number; render: (close: (v?: any) => void) => VNode; resolve: (v: any) => void }
let dialogs: Dlg[] = []
let nextId = 1
const subs = new Set<() => void>()
const emit = () => subs.forEach((f) => f())

/** Opens a dialog whose content is [render]; resolves with what it passes to `close`. */
export function showDialog<T = void>(render: (close: (v?: T) => void) => VNode): Promise<T | undefined> {
  return new Promise((resolve) => {
    const d: Dlg = { id: nextId++, render, resolve }
    dialogs = [...dialogs, d]
    emit()
  })
}
function closeDialog(d: Dlg, v?: unknown) { dialogs = dialogs.filter((x) => x !== d); emit(); d.resolve(v) }

export function DialogHost() {
  const [, force] = useState(0)
  useEffect(() => { const f = () => force((n) => n + 1); subs.add(f); return () => { subs.delete(f) } }, [])
  return <>{dialogs.map((d) => (
    <div class="overlay" key={d.id} onMouseDown={(e) => { if (e.target === e.currentTarget) closeDialog(d, undefined) }}>
      <div class="dialog" role="dialog" aria-modal="true">{d.render((v) => closeDialog(d, v))}</div>
    </div>))}</>
}

export interface DBtn { label: string; value?: unknown; side?: boolean }

export const Dialog = (p: { title?: string; children?: ComponentChildren; plain?: boolean; buttons?: ComponentChildren }) =>
  <><>{p.title && <h3>{p.title}</h3>}</><div class={`body ${p.plain ? 'plain' : ''}`}>{p.children}</div>{p.buttons && <div class="btns">{p.buttons}</div>}</>

export const message = (title: string, text: string) => showDialog<void>((close) =>
  <Dialog title={title} buttons={<button id="dlg-ok" onClick={() => close()}>OK</button>}>{text}</Dialog>)

export const confirmDialog = async (title: string, text: string, ok = 'OK', danger = false): Promise<boolean> =>
  (await showDialog<boolean>((close) =>
    <Dialog title={title} buttons={<><button onClick={() => close(false)}>{T('Cancel')}</button><button style={danger ? 'color:var(--red)' : ''} id="dlg-ok" onClick={() => close(true)}>{ok}</button></>}>{text}</Dialog>)) === true

/** a list of choices; resolves with the chosen index (or undefined) */
export const choose = (title: string, labels: string[], opts: { text?: string; neutral?: string } = {}) =>
  showDialog<number>((close) =>
    <Dialog title={title} plain buttons={<><button onClick={() => close(undefined)}>{opts.neutral ? T('Close') : T('Cancel')}</button>{opts.neutral && <button onClick={() => close(-1)}>{opts.neutral}</button>}</>}>
      {opts.text && <div class="sub big" style="margin-bottom:8px;white-space:pre-wrap">{opts.text}</div>}
      <div class="items" style="margin:0 -20px">{labels.map((l, i) => <button key={i} onClick={() => close(i)}>{l}</button>)}</div>
    </Dialog>)

export interface Field { key: string; label?: string; type?: 'text' | 'number' | 'date' | 'password' | 'select' | 'checkbox' | 'area'; value?: string | boolean; options?: [string, string][]; placeholder?: string; hint?: string; autofocus?: boolean }

/** a simple form dialog; resolves with the field values (strings, checkboxes as booleans) */
export const form = (title: string, fields: Field[], opts: { ok?: string; text?: string; neutral?: string; validate?: (v: Record<string, string | boolean>) => string | null } = {}) =>
  showDialog<Record<string, string | boolean> | { neutral: true }>((close) => <FormBody title={title} fields={fields} opts={opts} close={close} />)

function FormBody(p: { title: string; fields: Field[]; opts: { ok?: string; text?: string; neutral?: string; validate?: (v: Record<string, string | boolean>) => string | null }; close: (v?: any) => void }) {
  const [vals, setVals] = useState<Record<string, string | boolean>>(() => Object.fromEntries(p.fields.map((f) => [f.key, f.value ?? (f.type === 'checkbox' ? false : '')])))
  const [err, setErr] = useState<string | null>(null)
  const first = useRef<HTMLInputElement>(null)
  useEffect(() => { first.current?.focus(); first.current?.select?.() }, [])
  const set = (k: string, v: string | boolean) => setVals((o) => ({ ...o, [k]: v }))
  const submit = (e?: Event) => {
    e?.preventDefault()
    const m = p.opts.validate?.(vals) ?? null
    if (m) { setErr(m); return }
    p.close(vals)
  }
  return (
    <form onSubmit={submit}>
      <h3>{p.title}</h3>
      <div class="body plain">
        {p.opts.text && <div class="sub big" style="white-space:pre-wrap;margin-bottom:6px">{p.opts.text}</div>}
        {p.fields.map((f, i) => (
          <div key={f.key}>
            {f.type !== 'checkbox' && f.label && <label class="f">{f.label}</label>}
            {f.type === 'select' ? (
              <select value={vals[f.key] as string} onChange={(e) => set(f.key, (e.target as HTMLSelectElement).value)} data-k={f.key}>
                {f.options!.map(([v, l]) => <option value={v}>{l}</option>)}
              </select>
            ) : f.type === 'checkbox' ? (
              <label class="check"><input type="checkbox" checked={vals[f.key] as boolean} onChange={(e) => set(f.key, (e.target as HTMLInputElement).checked)} data-k={f.key} />{f.label}</label>
            ) : f.type === 'area' ? (
              <textarea value={vals[f.key] as string} placeholder={f.placeholder} data-k={f.key} onInput={(e) => set(f.key, (e.target as HTMLTextAreaElement).value)} />
            ) : (
              <input {...({ type: f.type === 'number' ? 'text' : f.type ?? 'text' } as any)} ref={i === 0 || f.autofocus ? first : undefined} inputMode={f.type === 'number' ? 'decimal' : undefined}
                value={vals[f.key] as string} placeholder={f.placeholder} data-k={f.key} onInput={(e) => set(f.key, (e.target as HTMLInputElement).value)} autocomplete="off" />
            )}
            {f.hint && <div class="sub">{f.hint}</div>}
          </div>
        ))}
        {err && <div class="red" style="margin-top:8px">{err}</div>}
      </div>
      <div class="btns">
        {p.opts.neutral && <button type="button" onClick={() => p.close({ neutral: true })}>{p.opts.neutral}</button>}
        <span class="sp" />
        <button type="button" onClick={() => p.close(undefined)}>{T('Cancel')}</button>
        <button type="submit" id="dlg-ok">{p.opts.ok ?? 'OK'}</button>
      </div>
    </form>
  )
}

export const askText = async (title: string, label: string, value = '', ok = 'OK'): Promise<string | undefined> => {
  const r = await form(title, [{ key: 'v', label, value }], { ok, validate: (v) => ((v.v as string).trim() === '' ? T('Please enter a text.') : null) })
  return r && 'v' in r ? (r.v as string).trim() : undefined
}

// ---- toast
let toastTimer: number | undefined
const toastSubs = new Set<(m: string | null) => void>()
export function toast(msg: string) { toastSubs.forEach((f) => f(msg)); clearTimeout(toastTimer); toastTimer = window.setTimeout(() => toastSubs.forEach((f) => f(null)), 3500) }
/** hides the toast now (e.g. when what it announced is done) */
export function hideToast() { clearTimeout(toastTimer); toastSubs.forEach((f) => f(null)) }
export function ToastHost() {
  const [m, setM] = useState<string | null>(null)
  useEffect(() => { toastSubs.add(setM); return () => { toastSubs.delete(setM) } }, [])
  return m ? <div class="toast" role="status">{m}</div> : null
}

// ---- popup menu
export function PopupMenu(p: { items: [string, () => void][]; onClose: () => void; anchor: { x: number; y: number } }) {
  useEffect(() => {
    const f = () => p.onClose()
    setTimeout(() => window.addEventListener('click', f), 0)
    return () => window.removeEventListener('click', f)
  }, [])
  const x = Math.max(8, Math.min(p.anchor.x, window.innerWidth - 260))
  return <div class="menu" style={`left:${x}px;top:${p.anchor.y}px`} role="menu">{p.items.map(([l, f]) => <button role="menuitem" onClick={() => { p.onClose(); f() }}>{l}</button>)}</div>
}

// ---- charts (SVG)
export function Ring(p: { free: number; income: number }) {
  const size = 220, c = size / 2, r = (size / 2) * 0.74, stroke = size * 0.075
  const share = p.income > 0 ? p.free / p.income : p.free > 0 ? 1 : 0
  const clamped = Math.max(-1, Math.min(1, share))
  const sweep = 360 * clamped
  const eff = sweep === 0 ? 0 : Math.abs(sweep) < 2 ? (sweep > 0 ? 2 : -2) : sweep
  const pt = (deg: number) => { const a = ((deg - 90) * Math.PI) / 180; return [c + r * Math.cos(a), c + r * Math.sin(a)] }
  const [x0, y0] = pt(0), [x1, y1] = pt(eff)
  const large = Math.abs(eff) > 180 ? 1 : 0
  const arc = eff === 0 ? '' : Math.abs(eff) >= 359.9 ? T`M ${x0} ${y0} A ${r} ${r} 0 1 ${eff > 0 ? 1 : 0} ${c} ${c + r} A ${r} ${r} 0 1 ${eff > 0 ? 1 : 0} ${x0} ${y0}` : T`M ${x0} ${y0} A ${r} ${r} 0 ${large} ${eff > 0 ? 1 : 0} ${x1} ${y1}`
  let fs = size * 0.13
  const txt = money(p.free)
  while (txt.length * fs * 0.55 > r * 1.6 && fs > 10) fs -= 1
  // line below the amount: fit it into the inner circle at its height (German is longer than English)
  const sub = T`of ${money(p.income)} income`, subY = size * 0.155
  const subW = 2 * Math.sqrt((r - stroke / 2 - 2) ** 2 - subY ** 2)
  return (
    <svg viewBox={`0 0 ${size} ${size}`} role="img" aria-label={T`Spielraum ${txt}`}>
      <circle cx={c} cy={c} r={size / 2} fill="#1E3A8A" />
      <circle cx={c} cy={c} r={r} fill="none" stroke="#5577C8" stroke-width={stroke} />
      {arc && <path d={arc} fill="none" stroke={p.free >= 0 ? '#4ADE80' : '#FF6B6B'} stroke-width={stroke} stroke-linecap="round" />}
      {p.income > 0 && <text x={c} y={c - size * 0.13 + size * 0.02} text-anchor="middle" font-size={size * 0.055} fill="#B9C7EE">{T`${Math.round(share * 100)} % of income`}</text>}
      <text x={c} y={c + fs * 0.2 + size * 0.01} text-anchor="middle" font-size={fs} font-weight="600" fill="#fff" id="ring-amount">{txt}</text>
      <text x={c} y={c + subY} text-anchor="middle" font-size={Math.min(size * 0.055, subW / (sub.length * 0.52))} fill="#B9C7EE">{sub}</text>
    </svg>
  )
}

export interface Marker { date: D; label: string }

/** A line chart of values over time; hover / touch shows the value at that point. */
export function LineChart(p: { points: [D, number][]; color?: string; dots?: boolean; zero?: boolean; height?: number; today?: D; markers?: Marker[]; id?: string }) {
  const [sel, setSel] = useState<number | null>(null)
  const W = 640, H = p.height ?? 180
  const pts = p.points
  if (pts.length === 0) return null
  const left = 8, right = W - 8, top = 24, bottom = H - 22
  const t0 = epoch(pts[0][0]), t1 = epoch(pts[pts.length - 1][0])
  let lo = Math.min(...pts.map((x) => x[1])), hi = Math.max(...pts.map((x) => x[1]))
  if (p.zero !== false && lo > 0 && hi > 0 && lo < hi / 3) lo = 0
  if (hi === lo) { hi += 100; lo -= 100 }
  const x = (d: number) => (t1 === t0 ? (left + right) / 2 : left + ((right - left) * (d - t0)) / (t1 - t0))
  const y = (v: number) => bottom - ((bottom - top) * (v - lo)) / (hi - lo)
  const color = p.color ?? 'var(--accent)'
  const path = pts.map(([d, v], i) => `${i ? 'L' : 'M'}${x(epoch(d)).toFixed(1)} ${y(v).toFixed(1)}`).join(' ')
  const onMove = (e: any) => {
    const el = e.currentTarget as SVGSVGElement
    const rect = el.getBoundingClientRect()
    const cx = 'touches' in e ? e.touches[0].clientX : (e as MouseEvent).clientX
    const px = ((cx - rect.left) / rect.width) * W
    let bi = 0, bd = Infinity
    pts.forEach(([d], i) => { const dd = Math.abs(x(epoch(d)) - px); if (dd < bd) { bd = dd; bi = i } })
    setSel(bi)
  }
  const s = sel !== null ? pts[sel] : null
  const byDate = new Map(pts)
  const marks = (p.markers ?? []).filter((m) => epoch(m.date) >= t0 && epoch(m.date) <= t1).sort((a, b) => (a.date < b.date ? -1 : 1))
  // marker labels: 8, 19 or 30 above the dot, the first that does not overlap a label drawn before; no room: only the dot
  const MFS = 10.5
  const placed: { x0: number; x1: number; y: number }[] = []
  const markerLabels = marks.map((m) => {
    const v = byDate.get(m.date) ?? pts.reduce((a, b) => (Math.abs(epoch(b[0]) - epoch(m.date)) < Math.abs(epoch(a[0]) - epoch(m.date)) ? b : a))[1]
    const mx = x(epoch(m.date)), my = y(v)
    const text = m.label.length > 14 ? m.label.slice(0, 13) + '…' : m.label
    const anchor = mx < W * 0.2 ? 'start' : mx > W * 0.8 ? 'end' : 'middle'
    const w = text.length * MFS * 0.58
    const x0 = anchor === 'start' ? mx : anchor === 'end' ? mx - w : mx - w / 2
    const box = [0, 1, 2].map((r) => ({ x0, x1: x0 + w, y: Math.max(top + 2, my - (8 + r * 11)) }))
      .find((b) => !placed.some((o) => b.x0 < o.x1 + 4 && o.x0 < b.x1 + 4 && Math.abs(b.y - o.y) < MFS + 1))
    if (box) placed.push(box)
    return { mx, my, text, anchor, ly: box?.y ?? null }
  })
  return (
    <svg class="chart" id={p.id} viewBox={`0 0 ${W} ${H}`} onMouseMove={onMove} onMouseLeave={() => setSel(null)} onTouchStart={onMove} onTouchMove={onMove} onTouchEnd={() => setSel(null)}>
      <line x1={left} x2={right} y1={bottom} y2={bottom} stroke="var(--line)" />
      {p.zero !== false && lo < 0 && hi > 0 && <line x1={left} x2={right} y1={y(0)} y2={y(0)} stroke="var(--red)" stroke-dasharray="6 4" />}
      <path d={path} fill="none" stroke={color} stroke-width="2.5" stroke-linejoin="round" />
      {p.dots !== false && pts.length <= 60 && pts.map(([d, v]) => <circle cx={x(epoch(d))} cy={y(v)} r="3.2" fill={color} />)}
      {p.today && epoch(p.today) >= t0 && epoch(p.today) <= t1 && <g>
        <line x1={x(epoch(p.today))} x2={x(epoch(p.today))} y1={top} y2={bottom} stroke="var(--sub)" stroke-dasharray="3 3" />
        <text x={x(epoch(p.today))} y={bottom + 12} text-anchor="middle" font-size="10" fill="var(--sub)">{T('today')}</text></g>}
      {markerLabels.map((m) => <g class="marker"><circle cx={m.mx} cy={m.my} r="4.5" fill="#E0A100" />
        {m.ly !== null && <text x={m.mx} y={m.ly} text-anchor={m.anchor} font-size={MFS} fill="var(--text)">{m.text}</text>}</g>)}
      <text x={left} y={H - 5} font-size="11" fill="var(--sub)">{fmtDate(pts[0][0])}</text>
      <text x={right} y={H - 5} font-size="11" fill="var(--sub)" text-anchor="end">{fmtDate(pts[pts.length - 1][0])}</text>
      {s ? <g>
        <line x1={x(epoch(s[0]))} x2={x(epoch(s[0]))} y1={top} y2={bottom} stroke="var(--sub)" />
        <circle cx={x(epoch(s[0]))} cy={y(s[1])} r="5" fill={color} />
        <text x={left} y="15" font-size="12.5" fill="var(--text)">{fmtDate(s[0])}   {money(s[1])}</text></g>
        : <text x={left} y="15" font-size="11" fill="var(--sub)">{T`max ${money(Math.max(...pts.map((v) => v[1])))} · min ${money(Math.min(...pts.map((v) => v[1])))}`}</text>}
    </svg>
  )
}

export interface Bar { label: string; value: number; current: boolean; fixed?: number }
export function BarChart(p: { bars: Bar[]; limit?: number | null }) {
  const W = 640, H = 150, top = 16, bottom = H - 18
  const bars = p.bars
  if (!bars.length) return null
  const total = (b: Bar) => (b.fixed ?? 0) + b.value
  const max = Math.max(...bars.map(total), p.limit ?? 0, 1) * 1.1
  const slot = W / bars.length
  const y = (v: number) => bottom - ((bottom - top) * Math.max(0, v)) / max
  return (
    <svg class="chart" viewBox={`0 0 ${W} ${H}`}>
      {bars.map((b, i) => {
        const over = p.limit != null && total(b) > p.limit
        const x0 = slot * i + slot * 0.2, w = slot * 0.6
        const base = Math.max(0, b.fixed ?? 0)
        return <g>
          {base > 0 && <rect x={x0} y={y(base)} width={w} height={bottom - y(base)} rx="3" fill="var(--sub)" opacity={b.current ? 0.35 : 0.6} />}
          {b.value > 0 && <rect x={x0} y={y(base + b.value)} width={w} height={y(base) - y(base + b.value)} rx="3" fill={over ? 'var(--red)' : 'var(--green)'} opacity={b.current ? 0.55 : 1} />}
          <text x={x0 + w / 2} y={H - 4} text-anchor="middle" font-size="10.5" fill="var(--sub)">{b.label}</text>
          <text x={x0 + w / 2} y={y(total(b)) - 3} text-anchor="middle" font-size="10" fill="var(--text)">{moneyShort(total(b))}</text>
        </g>
      })}
      {p.limit != null && <line x1="0" x2={W} y1={y(p.limit)} y2={y(p.limit)} stroke="var(--accent)" stroke-width="1.5" stroke-dasharray="6 4" />}
    </svg>
  )
}

export const dayCount = daysBetween
