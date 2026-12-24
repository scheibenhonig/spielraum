import { t as T, tr as TR, lang } from '../i18n'
import { Welcome, welcomed } from './welcome'
import { useEffect, useRef, useState } from 'preact/hooks'
import { A, back, goTab, notify, open, reload, useApp, write, appToday, openStore } from './ctx'
import { DialogHost, ToastHost, message } from './kit'
import { Overview, RecurringTab, BudgetsTab } from './tabs1'
import { TransactionsTab } from './tabs2'
import * as P from './pages'
import { ReservePage, DeficitPage } from './reserve'
import * as X from './actions'
import { Profiles } from '../data/store'
import { hasLinks } from '../core/links'
import { date, profileLabel } from './format'
import { InstallPill, useInstallWay } from './install'
import { reloadNow, useUpdateReady } from './update'
import { HelpPage, HelpTopicPage, moreSheet } from './helpcenter'
import { NavIcon } from './icons'
import { startSync } from './sync'
import { initNews } from './whatsnew'
import { BETA } from '../channel'
import { PotAddPage, PotPage, PotsTab } from './pots'
import { SpielraumViz } from './viz'
import { LockScreen, isLocked } from './lock'

const TABS = (): [string, string][] => [['◎', T('Overview')], ['↻', T('Recurring')], ['◔', T('Budgets')], ['≡', T('Transactions')], ['💰', T('Pots')]]
/** the tabs in the bar: pots next to budgets (their index stays 4, so goTab(3) is still transactions) */
const ORDER = [0, 1, 2, 4, 3]

function PageView({ s }: { s: NonNullable<typeof A.s> }) {
  const p = A.pages[A.pages.length - 1]
  const gone = () => { setTimeout(() => { A.pages.pop(); notify() }, 0); return null }
  switch (p.t) {
    case 'booking': { const t = s.data.txs.find((x) => x.id === p.id); return t ? <P.BookingPage s={s} t={t} /> : gone() }
    case 'rec': { const r = s.recs.find((x) => x.id === p.id); return r ? <P.RecPage s={s} r={r} /> : gone() }
    case 'liquidity': return <P.LiquidityPage s={s} />
    case 'review': return <P.ReviewPage s={s} />
    case 'budget': return <P.BudgetPage s={s} cat={p.cat} />
    case 'pot': return <PotPage s={s} id={p.id} />
    case 'potAdd': return <PotAddPage s={s} id={p.id} />
    case 'budgetAdd': return <P.BudgetAddPage s={s} cat={p.cat} from={p.from} to={p.to} />
    case 'wealth': return <P.WealthPage s={s} />
    case 'pickBooking': return <P.PickBookingPage s={s} />
    case 'recAdd': { const r = s.recs.find((x) => x.id === p.id); return r ? <P.RecAddPage s={s} r={r} /> : gone() }
    case 'plan': { const ps = s.fc.plans.find((x) => x.plan.id === p.id); return ps ? <P.PlanPage s={s} ps={ps} /> : gone() }
    case 'planMatch': { const ps = s.fc.plans.find((x) => x.plan.id === p.id); return ps ? <P.PlanMatchPage s={s} ps={ps} /> : gone() }
    case 'linkRec': { const t = s.data.txs.find((x) => x.id === p.txId); return t ? <P.LinkRecPage s={s} t={t} /> : gone() }
    case 'carryReview': return <P.CarryReviewPage s={s} />
    case 'reserve': return <ReservePage s={s} />
    case 'viz': return <SpielraumViz s={s} />
    case 'help': return <HelpPage />
    case 'helpTopic': return <HelpTopicPage id={p.id} />
    case 'deficit': return <DeficitPage s={s} />
    default: return gone()
  }
}

/** the PIN lock covers the app; before the first unlock nothing of it is drawn, later it stays (with open forms) but hidden */
export function App() {
  useApp()
  const locked = isLocked()
  const opened = useRef(false)
  if (!locked) opened.current = true
  return <>
    {opened.current && <div style={`display:contents;${locked ? 'visibility:hidden' : ''}`} inert={locked}><Main /></div>}
    {locked && <LockScreen />}
  </>
}

function Main() {
  useApp()
  const mainRef = useRef<HTMLDivElement>(null)
  const s = A.s
  const inPage = A.pages.length > 0
  const install = useInstallWay()
  // the install pill floats over the four tabs (not the welcome screen, not the pages)
  const update = useUpdateReady()
  const pill = s && !inPage && !update ? install : null

  useEffect(() => {
    // browser back button closes the top page, like the Android back key
    const pop = () => { if (A.pages.length) { A.pages.pop(); A.recSel = null; notify() } else if (A.tab !== 0) { A.tab = 0; notify() } }
    window.addEventListener('popstate', pop)
    return () => window.removeEventListener('popstate', pop)
  }, [])
  useEffect(() => { history.pushState({ n: A.pages.length }, '') }, [A.pages.length])
  useEffect(() => { mainRef.current?.scrollTo(0, 0) }, [A.pages.length, A.tab])

  // drop files on the window to import them
  useEffect(() => {
    const over = (e: DragEvent) => { if (e.dataTransfer?.types.includes('Files')) e.preventDefault() }
    const drop = (e: DragEvent) => { if (e.dataTransfer?.files?.length) { e.preventDefault(); X.importFileList(Array.from(e.dataTransfer.files)) } }
    window.addEventListener('dragover', over); window.addEventListener('drop', drop)
    return () => { window.removeEventListener('dragover', over); window.removeEventListener('drop', drop) }
  }, [])

  const profiles = Profiles.list()
  const profile = profiles.length > 1 ? profileLabel(Profiles.active()) : ''
  const addLabel = [T('＋ Plan'), T('＋ Recurring'), T('＋ Budget'), T('＋ Booking')][A.tab]
  const add = () => { if (!s) return; [() => X.planForm(null), () => X.addRecurringDialog(s), () => X.addBudget(s), () => X.manualBookingForm(s)][A.tab]() }
  if (s && !welcomed() && s.data.txs.length === 0 && !inPage) return <><Welcome /><DialogHost /><ToastHost /></>
  return (
    <div class={`shell ${inPage ? 'inpage' : ''} ${pill || (update && s) ? 'with-pill' : ''}`} data-tab={A.tab} data-page={inPage ? A.pages[A.pages.length - 1].t : ''}>
      {!inPage && <div class="topbar">
        <h1 id="title" class={profile ? 'with-profile' : ''} onClick={() => profiles.length > 1 && X.profilesDialog()}><span class="app">{T('Spielraum')}{BETA && <span class="beta-badge">Beta</span>}</span>{profile && <span class="prof"><span class="dot"> · </span>{profile}</span>}</h1>
        <button class="iconbtn addbtn" id="add" onClick={add}>{addLabel}</button>
        <button class="langbtn" id="lang" title="Language / Sprache" aria-label="Language / Sprache" onClick={X.languageDialog}>{lang === 'de' ? 'DE' : 'EN'}<span class="caret"> ▾</span></button>
        <button class="iconbtn" id="import" title={T('Import')} aria-label={T('Import')} onClick={X.importFiles}>⤓</button>
        <button class="iconbtn more" id="more" title={T('More')} aria-label={T('More')} onClick={() => moreSheet()}>⋮</button>
      </div>}
      <div class="main" ref={mainRef} id="main">
        {!s ? <div class="empty">{A.loading ? T('Loading …') : T('Nothing to show.')}</div> : inPage ? <PageView s={s} /> : [<Overview s={s} />, <RecurringTab s={s} />, <BudgetsTab s={s} />, <TransactionsTab s={s} />, <PotsTab s={s} />][A.tab]}
      </div>
      <nav class="nav" aria-label={T('Main')}>
        <span class="brand">{T('Spielraum')}</span>
        {ORDER.map((i) => { const l = TABS()[i][1]; return <button class={!inPage && A.tab === i ? 'on' : ''} data-tab={i} onClick={() => goTab(i)}><NavIcon i={i} /> {l}</button> })}
        <span style="flex:1" class="desk-sp" />
        <button class="desk-only" id="nav-import" onClick={X.importFiles} style="display:none"><span class="ic">⤓</span> {T('Import')}</button>
      </nav>
      {pill && <InstallPill way={pill} />}
      {update && s && <div class="install-pill update-pill" id="update-pill"><button class="go" id="update-go" onClick={reloadNow}><span aria-hidden="true">↻</span>{T('Load new version')}</button></div>}
      <DialogHost /><ToastHost />
    </div>
  )
}

/** start: open the profile's database, compute, handle links in the address (#add=…) */
/** text with spielraum:// links in the address (#add=…, or a shared text) */
function linksFromLocation(): string {
  const h = decodeURIComponent(location.hash.replace(/^#/, ''))
  const q = new URLSearchParams(location.search)
  const shared = [q.get('title'), q.get('text'), q.get('url')].filter(Boolean).join(' ')
  const text = h.startsWith('add=') ? h.slice(4) : h.includes('spielraum://') ? h : hasLinks(shared) ? shared : ''
  return hasLinks(text) ? text : ''
}
async function handleLinks() {
  const text = linksFromLocation()
  if (!text || !A.s) return
  const keep = new URLSearchParams(location.search).get('today')
  history.replaceState(null, '', location.pathname + (keep ? '?today=' + keep : ''))
  await X.confirmLinks(text)
}

/** start: open the profile's database, compute, handle links in the address */
export async function boot() {
  await openStore()
  try { if (navigator.storage?.persist) await navigator.storage.persist() } catch { /* ignore */ }
  await reload()
  initNews(!!A.s && (A.s.data.txs.length > 0 || A.s.data.accounts.length > 0), appToday())
  X.autoBackup()
  startSync()
  await handleLinks()
  window.addEventListener('hashchange', () => { handleLinks() })
  // a new day changes "today" in the forecast
  document.addEventListener('visibilitychange', () => { if (!document.hidden && A.s && A.s.today !== appToday()) reload() })
}
export { goTab, open, write, back, message, date }
