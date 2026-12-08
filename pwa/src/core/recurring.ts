import { type D, daysBetween, isAfter, isBefore, monthsBetweenYM, plusDays, plusMonths, ymOf, dayOfMonth } from './dates'
import { Keys, Patterns, TRANSFER } from './categories'
import {
  MANDATE, PERIODS, type PeriodDef, type PeriodName, type RecItem, type Tx, endsBefore, period, recBaseGroup, recGroup, rec, sameShape, stepPeriod,
} from './model'
import { Text } from './text'

const abs = Math.abs
const sign = (a: number) => (a < 0 ? -1 : 1)
const cmpDateSort = (a: Tx, b: Tx) => (a.date < b.date ? -1 : a.date > b.date ? 1 : a.sortKey - b.sortKey)
const median = (xs: number[]) => xs.slice().sort((a, b) => a - b)[Math.floor(xs.length / 2)]

/** separator of the mandate part of a key: "huk coburg#m:12345" = one contract of a company */
export { MANDATE }
/** key of a recurring payment created by hand without a booking: matched by a name in the booking */
export const HINT = 'hint:'
export const UNLINKED = '-'
/** id prefix of recurring payments made by hand */
export const MANUAL = 'm:'

export interface Profile {
  members: Set<string>
  seen: Set<string>
  amount: number | null
  word: string | null
  left: Map<string, string>
  day: number | null
}

/** shared state like in the Android app: set from the settings before detection */
export const RecState = {
  /** booking id → recurring id the user added it to (or UNLINKED) */
  links: {} as Record<string, string>,
  profiles: new Map<string, Profile>(),
}

/** amounts that belong to the same series / cluster */
export const near = (a: number, center: number) => abs(a - center) <= Math.max(200, Math.trunc((center * 15) / 100))

export function keyMatches(t: Tx, key: string): boolean {
  if (key.startsWith(HINT)) return Text.fold(Keys.display(t) + ' ' + t.counterparty + ' ' + t.purpose).includes(key.slice(HINT.length))
  const i = key.indexOf(MANDATE)
  const g = Keys.group(t)
  return i < 0 ? g === key : g.length === i && key.slice(0, i) === g && key.slice(i + MANDATE.length) === t.mandateRef
}

function matchesKey(t: Tx, key: string, sg: number, cluster: number | null, tol: number | null): boolean {
  return sign(t.amount) === sg && keyMatches(t, key) &&
    (cluster === null || abs(abs(t.amount) - cluster) <= (tol ?? Math.max(200, Math.trunc((cluster * 15) / 100))))
}

/** counterparty, direction, amount group, and a plausible amount (half to twice the item's) */
function baseMatch(t: Tx, r: RecItem): boolean {
  if (!matchesKey(t, r.key, r.sign, r.cluster, r.tol)) return false
  if (r.cluster !== null) return true
  const ref = abs(r.amount), a = abs(t.amount)
  return a * 2 >= ref && a <= ref * 2
}

/** A booking belongs to [r] (the learned profile and the user's links decide first). */
export function matches(t: Tx, r: RecItem): boolean {
  const l = RecState.links[t.id]
  if (l !== undefined) return l === r.id
  const p = RecState.profiles.get(r.id)
  if (p && p.seen.has(t.id)) return p.members.has(t.id)
  if (!baseMatch(t, r)) return false
  if (p?.amount != null && abs(abs(t.amount) - p.amount) * 100 > p.amount) return false
  if (p?.word != null && !Patterns.words(t.purpose + ' ' + t.bookingText).includes(p.word)) return false
  return true
}

/** A recurring payment made by hand from one booking. */
export function fromBooking(t: Tx, per: PeriodName, amount: number, category: string): RecItem {
  const sg = t.amount < 0 ? -1 : 1
  return rec({
    id: MANUAL + Text.sha1(t.id + per).slice(0, 10), key: Keys.group(t), sign: sg, cluster: abs(t.amount), name: Keys.display(t), period: per,
    amount: t.amount, lastDate: t.date, category, account: t.account, count: 1, active: true, status: 'CONFIRMED',
    userAmount: amount !== abs(t.amount) ? sg * amount : null,
  })
}

/** a recurring payment without any booking yet (new rent): matched later by [hint] in the booking */
export function withoutBooking(name: string, hint: string, amount: number, per: PeriodName, first: D, category: string, account: string): RecItem {
  const h = Text.fold(hint.trim() !== '' ? hint : name).trim()
  return rec({
    id: MANUAL + Text.sha1(name + first + amount).slice(0, 10), key: HINT + h, sign: amount < 0 ? -1 : 1, cluster: null, name, period: per,
    amount, lastDate: stepPeriod(period(per), first, -1), category, account, count: 0, active: true, status: 'CONFIRMED',
  })
}

/** Learns each item's profile from all bookings (and the user's links), then takes its latest amount and date. */
export function applyProfiles(recs: RecItem[], txs: Tx[]): RecItem[] {
  RecState.profiles = new Map()
  const ps = new Map<string, Profile>()
  for (const r of recs) { const p = analyze(r, txs); if (p) ps.set(r.id, p) }
  RecState.profiles = ps
  const byId = new Map(txs.map((t) => [t.id, t]))
  return recs.map((r) => {
    const p = ps.get(r.id)
    if (!p) return r
    const cands = [...[...p.members].map((id) => byId.get(id)).filter((x): x is Tx => !!x), ...txs.filter((t) => RecState.links[t.id] === r.id)]
    if (cands.length === 0) return r
    const last = cands.reduce((a, b) => (cmpDateSort(b, a) > 0 ? b : a))
    return { ...r, amount: last.amount, lastDate: last.date }
  })
}

/**
 * For monthly and longer periods with at least three bookings: one booking per period near the usual
 * day; a fixed amount's odd one out only with the same kind of text; a word the bookings share.
 */
export function analyze(r: RecItem, txs: Tx[]): Profile | null {
  const per = period(r.period)
  if (per.months === 0 || r.key.startsWith(HINT)) return null
  const base = txs.filter((t) => RecState.links[t.id] === undefined && baseMatch(t, r)).sort(cmpDateSort)
  if (base.length < 3) return null
  const left = new Map<string, string>()
  const counts = new Map<number, number>()
  for (const t of base) counts.set(abs(t.amount), (counts.get(abs(t.amount)) ?? 0) + 1)
  let mode = 0, n = 0
  for (const [k, v] of counts) if (v > n || (v === n && k > mode)) { n = v; mode = k }
  const fixed = n >= 3 && n * 2 >= base.length
  const ref = fixed ? base.filter((t) => abs(t.amount) === mode) : base
  const anchor = ref[ref.length - 1].date
  const months = per.months
  const slot = (t: Tx): [number, number] => {
    const diff = monthsBetweenYM(ymOf(anchor), ymOf(t.date))
    const k = Math.round(diff / months) || 0
    const exp = plusMonths(anchor, k * months)
    return [k, daysBetween(exp, t.date)]
  }
  let m: Tx[] = []
  const offDay = new Set<string>()
  let cur: number | null = fixed ? mode : null
  const bySlot = new Map<number, Tx[]>()
  for (const t of base) { const k = slot(t)[0]; (bySlot.get(k) ?? bySlot.set(k, []).get(k)!).push(t) }
  for (const k of [...bySlot.keys()].sort((a, b) => a - b)) {
    const l = bySlot.get(k)!
    const inWin = l.filter((t) => abs(slot(t)[1]) <= per.slack)
    for (const t of l) if (!inWin.includes(t)) { left.set(t.id, 'not on the usual day'); offDay.add(t.id) }
    let best: Tx | null = null, bk: [number, number] = [0, 0]
    for (const t of inWin) {
      const key: [number, number] = [cur !== null ? abs(abs(t.amount) - cur) : 0, abs(slot(t)[1])]
      if (best === null || key[0] < bk[0] || (key[0] === bk[0] && key[1] < bk[1])) { best = t; bk = key }
    }
    if (best === null) continue
    for (const t of inWin) if (t !== best) left.set(t.id, 'a second booking in the same period')
    m.push(best)
    if (fixed) cur = abs(best.amount)
  }
  // the usual day does not hold (the day moved over time): no timing rule
  const timing = ref.filter((t) => offDay.has(t.id)).length * 10 <= ref.length * 3
  if (!timing) { left.clear(); m = base.slice() }
  m.sort(cmpDateSort)
  if (fixed) {
    const ws = m.map((t) => new Set(Patterns.words(t.purpose + ' ' + t.bookingText)))
    const all = [...new Set(ws.flatMap((s) => [...s]))]
    const shared = new Set(all.filter((w) => ws.filter((s) => s.has(w)).length * 5 >= m.length * 4))
    m = m.filter((t, i) => {
      const a = abs(t.amount)
      const ok = abs(a - mode) * 100 <= mode || (i > 0 && abs(m[i - 1].amount) === a) || (i < m.length - 1 && abs(m[i + 1].amount) === a) ||
        shared.size === 0 || Patterns.words(t.purpose + ' ' + t.bookingText).some((w) => shared.has(w))
      if (!ok) left.set(t.id, `different amount (usually ${Text.euro(mode)})`)
      return ok
    })
  }
  const sg = r.sign
  const others = [...base.filter((t) => !m.includes(t)), ...txs.filter((t) => RecState.links[t.id] === UNLINKED && keyMatches(t, r.key) && sign(t.amount) === sg)]
  let word: string | null = null
  if (others.length > 0 && m.length >= 3) {
    const mw = m.map((t) => new Set(Patterns.words(t.purpose + ' ' + t.bookingText)))
    const ow = others.map((t) => new Set(Patterns.words(t.purpose + ' ' + t.bookingText)))
    const cands = [...new Set(mw.flatMap((s) => [...s]))].filter((w) => mw.filter((s) => s.has(w)).length * 5 >= m.length * 4 && ow.filter((s) => s.has(w)).length * 5 <= others.length)
    let bestW: string | null = null, bs = -Infinity
    for (const w of cands) {
      const sc = mw.filter((s) => s.has(w)).length - ow.filter((s) => s.has(w)).length
      if (bestW === null || sc > bs || (sc === bs && w > bestW)) { bestW = w; bs = sc }
    }
    word = bestW
    if (word !== null) {
      const wd = word
      m = m.filter((t) => {
        const ok = Patterns.words(t.purpose + ' ' + t.bookingText).includes(wd)
        if (!ok) left.set(t.id, `text differs (no “${wd}”)`)
        return ok
      })
    }
  }
  if (m.length === 0) return null
  const amount = fixed ? abs(m[m.length - 1].amount) : null
  const mids = new Set(m.map((t) => t.id))
  const left2 = new Map<string, string>()
  for (const [k, v] of left) if (!mids.has(k)) left2.set(k, v)
  return { members: mids, seen: new Set(base.map((t) => t.id)), amount, word, left: left2, day: timing ? dayOfMonth(anchor) : null }
}

/** The category chosen on a recurring payment for the item and all its bookings, also future ones. */
export function withCategories(txs: Tx[], recs: RecItem[], byRec: Record<string, string>): [Tx[], RecItem[]] {
  if (Object.keys(byRec).length === 0) return [txs, recs]
  const items = recs.map((r) => (byRec[r.id] !== undefined ? { ...r, category: byRec[r.id] } : r))
  const withCat = items.filter((r) => r.id in byRec && r.status !== 'REJECTED')
  const out = txs.map((t) => {
    if (t.categoryOverride !== null) return t
    const r = withCat.find((x) => matches(t, x))
    return r ? { ...t, categoryOverride: byRec[r.id] } : t
  })
  return [out, items]
}

const variable = new Set(['groceries', 'dining', 'shopping', 'cash', 'travel', 'car', 'transport', TRANSFER])

/** @param dataEnd last date covered by each account's data (an item is inactive when its next payment should already be in there) */
export function detect(txs: Tx[], category: (t: Tx) => string, dataEnd: (acc: string) => D, split: Set<string> = new Set()): RecItem[] {
  const out: RecItem[] = []
  const groups = new Map<string, { group: string; sg: number; list: Tx[] }>()
  for (const t of txs) {
    if (t.amount === 0 || category(t) === TRANSFER) continue
    const g = Keys.group(t), sg = sign(t.amount), k = g + '\u0000' + sg
    let e = groups.get(k)
    if (!e) groups.set(k, (e = { group: g, sg, list: [] }))
    e.list.push(t)
  }
  for (const { group, sg, list: all } of groups.values()) {
    if (all.length < 2) continue
    const byMandate = new Map<string, Tx[]>()
    for (const t of all) if (t.mandateRef.trim() !== '') (byMandate.get(t.mandateRef) ?? byMandate.set(t.mandateRef, []).get(t.mandateRef)!).push(t)
    const mandates = [...byMandate].filter(([, l]) => l.length >= 2)
    const parts: [string, Tx[]][] = mandates.length >= 2
      ? [...mandates.map(([mm, l]) => [`${group}${MANDATE}${mm}`, l] as [string, Tx[]]), [group, all.filter((t) => !mandates.some(([mm]) => mm === t.mandateRef))] as [string, Tx[]]]
      : [[group, all]]
    for (const [key, list] of parts) {
      if (list.length < 2) continue
      const sorted = list.slice().sort(cmpDateSort)
      const perDayMap = new Map<D, number>()
      for (const t of sorted) perDayMap.set(t.date, (perDayMap.get(t.date) ?? 0) + 1)
      const perDay = [...perDayMap.values()]
      const sameDay = perDay.filter((n) => n > 1).length
      const isSplit = split.has(`${key}|${sg}`) || sameDay >= 2
      if (!isSplit) {
        const whole = series(sorted, category)
        if (whole) { out.push(item(key, sg, null, null, sorted, whole, category, dataEnd)); continue }
      }
      const kk = sameDay >= 2 ? Math.min(6, Math.max(2, Math.max(...perDay))) : 2
      const cls = (isSplit ? kMeans(sorted, kk) : null) ?? clusters(sorted)
      const centers = cls.map((cl) => median(cl.map((t) => abs(t.amount))))
      cls.forEach((cl, i) => {
        if (cl.length < 2) return
        const p = series(cl, category)
        if (!p) return
        const gaps = centers.filter((_, j) => j !== i).map((c) => abs(c - centers[i]))
        const gap = gaps.length ? Math.min(...gaps) : null
        const tol = Math.min(Math.max(200, Math.trunc((centers[i] * 15) / 100)), gap !== null ? Math.trunc(gap / 2) : Number.MAX_SAFE_INTEGER)
        out.push(item(key, sg, centers[i], tol, cl, p, category, dataEnd))
      })
    }
  }
  return out.map((r, i) => [r, i] as const).sort((a, b) => { const x = a[0].name.toLowerCase(), y = b[0].name.toLowerCase(); return x < y ? -1 : x > y ? 1 : a[1] - b[1] }).map((x) => x[0])
}

function item(key: string, sg: number, center: number | null, tol: number | null, ts: Tx[], p: PeriodDef, category: (t: Tx) => string, dataEnd: (a: string) => D): RecItem {
  const last = ts[ts.length - 1]
  const id = `r:${key}:` + (sg < 0 ? 'out' : 'in') + (center !== null ? `:~${Math.trunc(abs(ts[0].amount) / 100)}` : '')
  const end = dataEnd(last.account)
  const active = !isBefore(plusDays(stepPeriod(p, last.date, 1), p.slack), end)
  return rec({ id, key, sign: sg, cluster: center, name: Keys.display(last), period: p.name, amount: last.amount, lastDate: last.date,
    category: category(last), account: last.account, count: ts.length, active, tol })
}

/** Splits bookings into [k] amount groups (1-D k-means on absolute amounts); null if a group would have fewer than two bookings. */
export function kMeans(ts: Tx[], k: number): Tx[][] | null {
  if (ts.length < 2 * k) return null
  const a = ts.map((t) => abs(t.amount))
  const sorted = a.slice().sort((x, y) => x - y)
  if (sorted[sorted.length - 1] - sorted[0] < 1.0) return null
  let c: number[] = Array.from({ length: k }, (_, i) => sorted[Math.floor(((i * 2 + 1) * sorted.length) / (2 * k))])
  const nearest = (v: number) => { let bi = 0; for (let i = 1; i < k; i++) if (abs(v - c[i]) < abs(v - c[bi])) bi = i; return bi }
  for (let it = 0; it < 30; it++) {
    const groups = new Map<number, number[]>()
    for (const v of a) { const g = nearest(v); (groups.get(g) ?? groups.set(g, []).get(g)!).push(v) }
    if (groups.size < k) return null
    c = Array.from({ length: k }, (_, i) => { const l = groups.get(i)!; return l.reduce((x, y) => x + y, 0) / l.length })
  }
  const g2 = new Map<number, Tx[]>()
  for (const t of ts) { const g = nearest(abs(t.amount)); (g2.get(g) ?? g2.set(g, []).get(g)!).push(t) }
  const out = [...g2.keys()].sort((x, y) => x - y).map((kk) => g2.get(kk)!)
  if (out.length < k || out.some((l) => l.length < 2)) return null
  return out
}

/** whether [r] can be split into two series (enough bookings in two amount groups) */
export const canSplit = (r: RecItem, txs: Tx[]): boolean =>
  r.cluster === null && kMeans(txs.filter((t) => matchesKey(t, r.key, r.sign, null, null)).sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0)), 2) !== null

/** groups of similar amounts (greedy over sorted absolute amounts) */
function clusters(ts: Tx[]): Tx[][] {
  const out: Tx[][] = []
  let start = -1
  for (const t of ts.map((x, i) => [x, i] as const).sort((a, b) => abs(a[0].amount) - abs(b[0].amount) || a[1] - b[1]).map((x) => x[0])) {
    const a = abs(t.amount)
    if (out.length === 0 || !near(a, start)) { out.push([]); start = a }
    out[out.length - 1].push(t)
  }
  return out.map((c) => c.slice().sort(cmpDateSort))
}

/** the period if the (date-sorted) bookings form a regular series with similar amounts */
export function series(ts: Tx[], category: (t: Tx) => string): PeriodDef | null {
  const byDayMap = new Map<D, Tx>()
  for (const t of ts) byDayMap.set(t.date, t) // the last booking of a day wins; first-seen day order is kept
  const byDay = [...byDayMap.values()]
  if (byDay.length < 2) return null
  const iv: number[] = []
  for (let i = 0; i + 1 < byDay.length; i++) iv.push(daysBetween(byDay[i].date, byDay[i + 1].date))
  const med = median(iv)
  const p = PERIODS.find((x) => med >= x.min && med <= x.max)
  if (!p) return null
  if (byDay.length < p.minCount) return null
  const fits = iv.filter((x) => x >= p.min && x <= p.max).length
  // a single missed period (twice the interval) is neutral, anything else counts against
  const bad = iv.filter((x) => !(x >= p.min && x <= p.max) && !(x >= 2 * p.min && x <= 2 * p.max)).length
  if (fits < p.minCount - 1 || bad * 4 > iv.length) return null
  const amounts = byDay.map((t) => abs(t.amount))
  const m = median(amounts)
  if (p.minCount <= 2) {
    // two occurrences are weak evidence: same amount (±5 %) and not a typical variable spend
    if (amounts.some((x) => abs(x - m) > Math.max(100, Math.trunc(m / 20)))) return null
    if (variable.has(category(ts[ts.length - 1]))) return null
  } else {
    const close = amounts.filter((x) => abs(x - m) <= Math.max(200, Math.trunc(m / 5))).length
    if (close * 4 < amounts.length * 3) return null
  }
  return p
}

/** Keeps the user's decisions: detected items take status and amount from the stored ones. */
export function merge(stored: RecItem[], detected: RecItem[], txs: Tx[]): RecItem[] {
  const old = new Map(stored.map((r) => [r.id, r]))
  const manualFor = new Map<string, RecItem>()
  for (const m of stored.filter((r) => r.id.startsWith(MANUAL) && r.status !== 'REJECTED')) {
    const d = detected.find((x) => !old.has(x.id) && !manualFor.has(x.id) && recBaseGroup(x) === recBaseGroup(m) &&
      (x.cluster === null || abs(abs(m.amount) - x.cluster) <= (x.tol ?? Math.max(200, Math.trunc((x.cluster * 15) / 100)))))
    if (d) manualFor.set(d.id, m)
  }
  const replaced = new Set([...manualFor.values()].map((r) => r.id))
  const out = new Map<string, RecItem>()
  for (const d of detected) {
    const s = old.get(d.id) ?? manualFor.get(d.id)
    if (s) out.set(d.id, { ...d, status: s.status, userAmount: s.userAmount, endDate: s.endDate })
    else {
      const related = stored.find((x) => recBaseGroup(x) === recBaseGroup(d) && x.status !== 'SUGGESTED' && !sameShape(x, d))
      out.set(d.id, related ? { ...d, status: related.status, endDate: related.endDate } : d)
    }
  }
  const newest = (s: RecItem): RecItem => {
    let last: Tx | null = null
    for (const t of txs) if (matches(t, s) && (last === null || cmpDateSort(t, last) > 0)) last = t
    return last && isAfter(last.date, s.lastDate) ? { ...s, lastDate: last.date, amount: last.amount } : s
  }
  for (const s of stored) {
    if (out.has(s.id) || s.status === 'SUGGESTED' || replaced.has(s.id)) continue
    if (s.id.startsWith(MANUAL)) { out.set(s.id, newest(s)); continue }
    // a whole-group item whose group is split now is replaced by the parts
    if (detected.some((d) => recBaseGroup(d) === recBaseGroup(s) && !sameShape(d, s))) continue
    out.set(s.id, newest(s))
  }
  return [...out.values()]
}

export { recGroup, endsBefore }
