import { t as T, lang } from '../i18n'
import type { News } from '../news/types'
import { notify } from './ctx'
import { ns } from '../channel'
import { Dialog, showDialog } from './kit'

/** all entries, newest first */
export const allNews: News[] = Object.values(import.meta.glob<{ default: News }>('../news/2*.json', { eager: true }))
  .map((m) => m.default).filter((n) => n.only !== 'android').sort((a, b) => (a.id < b.id ? 1 : a.id > b.id ? -1 : 0))

/** the newest entry this device has seen (per device: localStorage) */
const KEY = ns('spielraum.news-seen')
const seen = (): string | null => { try { return localStorage.getItem(KEY) } catch { return null } }
const setSeen = (id: string) => { try { localStorage.setItem(KEY, id) } catch { /* ignore */ } notify() }

/** entries newer than [seenId], newest first */
export const unseenOf = (news: News[], seenId: string): News[] => news.filter((n) => n.id > seenId)

/**
 * First start of this feature on a device: a new user ([hasData] false) has seen everything; someone who
 * already used the app sees the news of the last 14 days ([today]).
 */
export function initNews(hasData: boolean, today: string, news = allNews) {
  if (seen() !== null || news.length === 0) return
  if (!hasData) { setSeen(news[0].id); return }
  const d = new Date(today + 'T00:00:00Z'); d.setUTCDate(d.getUTCDate() - 14)
  setSeen(d.toISOString().slice(0, 10))
}

export const unseen = (): News[] => { const s = seen(); return s === null ? [] : unseenOf(allNews, s) }

const text = (n: News) => (lang === 'de' ? n.de : n.en)

function NewsList({ items }: { items: News[] }) {
  return <div class="news">{items.map((n) => (
    <div class="news-item" style="margin:0 0 14px">
      <div style="font-weight:600;margin-bottom:4px">{text(n).title} <span class="sub" style="font-weight:400">· {n.id.slice(8, 10)}.{n.id.slice(5, 7)}.{n.id.slice(0, 4)}</span></div>
      <div class="sub big" style="white-space:pre-wrap">{text(n).text}</div>
    </div>))}</div>
}

/** the unseen entries; closing marks them as seen */
export async function showWhatsNew() {
  const items = unseen()
  if (!items.length) return showAllNews()
  await showDialog<void>((close) => <Dialog title={T('What’s new')} buttons={<button id="news-ok" onClick={() => close()}>OK</button>}><NewsList items={items} /></Dialog>)
  setSeen(items[0].id)
}

/** all entries (⋮ → What’s new) */
export async function showAllNews() {
  await showDialog<void>((close) => <Dialog title={T('What’s new')} buttons={<button onClick={() => close()}>OK</button>}><NewsList items={allNews} /></Dialog>)
  if (allNews.length) setSeen(allNews[0].id)
}

/** to-do chip on the overview while there is something unseen */
export function newsTodo(): [string, () => void] | null {
  const u = unseen()
  if (!u.length) return null
  return [u.length === 1 ? T`✨ New: ${text(u[0]).title}` : T`✨ What’s new (${u.length})`, () => { showWhatsNew() }]
}
