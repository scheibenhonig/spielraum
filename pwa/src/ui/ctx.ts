import { useEffect, useState } from 'preact/hooks'
import type { D } from '../core/dates'
import { today as todayFn } from '../core/dates'
import type { Bucket } from '../core/forecast'
import { type State, computeState } from '../data/compute'
import { Profiles, Store, profileDb } from '../data/store'
import { confirmDialog, message } from './kit'
import { t as T } from '../i18n'
import { findUpdate, reloadNow } from './update'

export type Page =
  | { t: 'booking'; id: string } | { t: 'rec'; id: string } | { t: 'liquidity' } | { t: 'review' } | { t: 'plan'; id: string }
  | { t: 'budget'; cat: string } | { t: 'budgetAdd'; cat: string; from?: D; to?: D } | { t: 'pot'; id: string } | { t: 'potAdd'; id: string } | { t: 'recAdd'; id: string } | { t: 'wealth' } | { t: 'pickBooking' }
  | { t: 'linkRec'; txId: string } | { t: 'planMatch'; id: string } | { t: 'carryReview' } | { t: 'reserve' } | { t: 'deficit' } | { t: 'reserveAdd' }
  | { t: 'viz' } | { t: 'help' } | { t: 'helpTopic'; id: import('./helpcenter').HelpId }

export interface TxFilter {
  /** 0 newest first, 1 oldest first, 2 amount low → high, 3 amount high → low, 4 name A–Z, 5 name Z–A */
  sort: number
  query: string
  cat: string | null
  range: [D, D] | null
  rangeLabel: string
  /** 0 = all, 1 = incoming, -1 = outgoing */
  dir: number
  /** 0 = all, 1 = counted in the Spielraum, 2 = not counted, 3 = money back */
  treat: number
  bucket: Bucket | null
  /** planned & expected entries instead of bookings: 0 off, 1 open, 2 matched / done, 3 all */
  plans: number
}
export const noFilter = (): TxFilter => ({ sort: 0, query: '', cat: null, range: null, rangeLabel: '', dir: 0, treat: 0, bucket: null, plans: 0 })

/** global UI state, outside of the components (the app is one screen at a time) */
export const A = {
  s: null as State | null,
  store: null as unknown as Store,
  tab: 0,
  pages: [] as Page[],
  tx: noFilter(),
  /** Recurring tab filter "Due this cycle": 0 off, -1 payments, 1 income, 2 both */
  recDue: 0,
  showRejected: false,
  showEnded: false,
  /** recurring payment page: bookings selected (null = not selecting) */
  recSel: null as Set<string> | null,
  pageQuery: '',
  /** budget page: the chosen cycle per category (its start), none = the running cycle */
  budgetCycle: {} as Record<string, D | null>,
  /** budget page: the open tab per category (0 this cycle, 1 history, 2 goals) */
  budgetTab: {} as Record<string, number>,
  loading: true,
  scroll: [0, 0, 0, 0] as number[],
}

const listeners = new Set<() => void>()
export function notify() { listeners.forEach((f) => f()) }
export function useApp(): typeof A {
  const [, force] = useState(0)
  useEffect(() => { const f = () => force((n) => n + 1); listeners.add(f); return () => { listeners.delete(f) } }, [])
  return A
}

export const open = (p: Page) => { if (p.t === 'budget') { A.budgetCycle[p.cat] = null; delete A.budgetTab[p.cat] } A.pages.push(p); A.pageQuery = ''; A.recSel = null; notify() }
export const back = () => { if (A.pages.length) { A.pages.pop(); A.recSel = null; notify() } else if (A.tab !== 0) { A.tab = 0; notify() } }
export const goTab = (i: number) => { A.pages = []; A.tab = i; notify() }
export const replacePage = (p: Page | null) => { A.pages.pop(); if (p) A.pages.push(p); notify() }

/** the app's "today" can be overridden for tests with ?today=YYYY-MM-DD */
export const appToday = (): D => {
  const q = new URLSearchParams(location.search).get('today')
  return q && /^\d{4}-\d{2}-\d{2}$/.test(q) ? q : todayFn()
}

export async function openStore(): Promise<void> {
  const p = Profiles.active()
  A.store?.close?.()
  A.store = await new Store(profileDb(p)).open()
}

/** called after every reload (i.e. after every change): the sync uses it to upload */
export const afterReload: (() => void)[] = []

export async function reload(): Promise<State | null> {
  try {
    const s = await computeState(A.store, appToday())
    A.s = s; A.loading = false
    notify()
    afterReload.forEach((f) => f())
    return s
  } catch (e) {
    console.error(e)
    A.loading = false; notify()
    // a newer version may have fixed it: offer it at once, so nobody has to delete the site data (the data stays)
    const text = T((e as Error).message ?? String(e))
    const update = await findUpdate()
    if (await confirmDialog(T('Something went wrong'), text + '\n\n' + (update ? T('A new version of Spielraum is there; it may fix this. Your data stays as it is.')
      : T('Reloading keeps your data. If it happens again, please make a backup (⋮ → Back up data) and report the message.')), update ? T('Load new version') : T('Reload'))) reloadNow()
    return null
  }
}

/** database change, then recompute */
export async function write(block: () => Promise<unknown>): Promise<void> {
  try { await block() } catch (e) { console.error(e); await message('Could not save', (e as Error).message ?? String(e)) }
  await reload()
}

export function resetFilters() { A.tx = noFilter(); A.recDue = 0; A.scroll = [0, 0, 0, 0] }
