import { Categories, type Category, Keys, OTHER } from './categories'
import type { Tx } from './model'
import { Text } from './text'

export interface ReviewItem { id: string; key: string; name: string; txs: Tx[] }
export interface ReviewAnswer { assignments: Record<string, string>; newCategories: Category[]; problems: string[] }
export class JsonError extends Error {}

export const reviewId = (key: string) => Text.sha1(`review|${key}`).slice(0, 8)

/** "Other" bookings grouped by counterparty, largest total first */
export function reviewItems(txs: Tx[], category: (t: Tx) => string): ReviewItem[] {
  const g = new Map<string, Tx[]>()
  for (const t of txs) if (category(t) === OTHER) { const k = Keys.group(t); (g.get(k) ?? g.set(k, []).get(k)!).push(t) }
  return [...g.entries()].map((e, i) => [e, i, e[1].reduce((s, t) => s + Math.abs(t.amount), 0)] as const)
    .sort((a, b) => b[2] - a[2] || a[1] - b[1]).map(([[k, l]]) => ({ id: reviewId(k), key: k, name: Keys.display(l[0]), txs: l }))
}

const noise = /\b(?:EREF|MREF|CRED|KREF|SVWZ|ABWA|ABWE|IBAN|BIC)\s*[:+]\s*\S+|\b[A-Z]{2}\d{2}[A-Z0-9]{10,30}\b|\b\d{6,}\b|\b[0-9a-f]{16,}\b/gi
/** purpose without references, IBANs and long numbers */
export const cleanText = (s: string) => s.replace(noise, ' ').replace(/\s+/g, ' ').trim()

export const MAX_ITEMS = 150
export const MAX_CHARS = 40_000
const f2 = (c: number) => (c / 100).toFixed(2)

const PROMPT_EN = `Please categorise my bank bookings (from my budgeting app "Spielraum").

Each item below is one counterparty with its bookings. Assign each item to ONE category from the list. Use the category ids exactly as given. If no category fits well and several items would share a new one, you may create a new category. Leave out items you are unsure about.

Answer ONLY with JSON in exactly this format (no other text):
{
  "new_categories": [ {"id": "hobby", "name": "Hobby", "icon": "🎨"} ],
  "assignments": [ {"id": "<item id>", "category": "<category id>"} ]
}

Categories (id: name):
`
const PROMPT_DE = `Bitte ordne meine Kontobuchungen Kategorien zu (aus meiner Budget-App „Spielraum“).

Jeder Eintrag unten ist ein Empfänger oder Absender mit seinen Buchungen. Ordne jeden Eintrag GENAU EINER Kategorie aus der Liste zu. Verwende die Kategorie-IDs genau so, wie sie dastehen. Passt keine Kategorie gut und würden sich mehrere Einträge eine neue teilen, darfst du eine neue Kategorie anlegen. Lass Einträge weg, bei denen du unsicher bist.

Antworte NUR mit JSON in genau diesem Format (kein anderer Text, Schlüssel auf Englisch lassen):
{
  "new_categories": [ {"id": "hobby", "name": "Hobby", "icon": "🎨"} ],
  "assignments": [ {"id": "<Eintrags-ID>", "category": "<Kategorie-ID>"} ]
}

Kategorien (ID: Name):
`

/** the text to share and how many items it contains; [de] = German prompt and category names */
export function exportReview(items: ReviewItem[], cats: Category[], de = false): [string, number] {
  let sb = de ? PROMPT_DE : PROMPT_EN
  for (const c of cats) if (c.id !== OTHER) sb += `- ${c.id}: ${de ? Categories.tr(c.name) : c.name}\n`
  sb += de ? '\nEinträge (ID | Empfänger/Absender | Buchungen | Beispiele für Verwendungszweck und Betrag):\n' : '\nItems (id | counterparty | bookings | examples of purpose and amount):\n'
  let n = 0
  for (const it of items) {
    if (n >= MAX_ITEMS || sb.length > MAX_CHARS) break
    const total = it.txs.reduce((s, t) => s + t.amount, 0)
    const ex = it.txs.slice(0, 2).map((t) => {
      const p = cleanText(t.purpose).slice(0, 70)
      return (p.trim() === '' ? cleanText(t.bookingText).slice(0, 30) : p) + ' (' + f2(t.amount) + ' EUR)'
    }).join(' / ')
    sb += `${it.id} | ${cleanText(it.name).slice(0, 50)} | ${it.txs.length}x, ${de ? 'gesamt' : 'total'} ${f2(total)} EUR | ${ex}\n`
    n++
  }
  if (n < items.length) sb += de ? `\n(${items.length - n} kleinere Einträge fehlen noch; sie kommen beim nächsten Mal.)\n` : `\n(${items.length - n} smaller items left out; they can be sent next time.)\n`
  return [sb, n]
}

/** reads an answer; [items] by id, [known] category ids that exist already */
export function parseReview(text: string, items: Map<string, ReviewItem>, known: Set<string>): ReviewAnswer {
  const a = text.indexOf('{'), b = text.lastIndexOf('}')
  if (!(a >= 0 && b > a)) throw new JsonError('No JSON object found in the text.')
  let root: any
  try { root = JSON.parse(text.slice(a, b + 1)) } catch (e) { throw new JsonError(`The text is not valid JSON (${(e as Error).message}).`) }
  if (!root || typeof root !== 'object' || Array.isArray(root)) throw new JsonError('The JSON is not an object.')
  const problems: string[] = []
  const newCats: Category[] = []
  const idMap = new Map<string, string>()
  const list = (...keys: string[]): any[] => { for (const k of keys) if (Array.isArray(root[k])) return root[k]; return [] }
  const str = (m: any, ...keys: string[]): string => { for (const k of keys) if (typeof m[k] === 'string') return m[k].trim(); return '' }
  for (const m of list('new_categories', 'neue_kategorien')) {
    if (!m || typeof m !== 'object') continue
    const cid = typeof m.id === 'string' ? m.id.trim() : ''
    const name = str(m, 'name')
    if (!cid || !name) { problems.push('new category without id or name'); continue }
    const existing = Categories.all.find((c) => c.id === cid || c.name.toLowerCase() === name.toLowerCase() || Categories.tr(c.name).toLowerCase() === name.toLowerCase())
    if (existing) { idMap.set(cid, existing.id); continue }
    const icon = str(m, 'icon', 'symbol').slice(0, 4) || '🏷'
    const nc: Category = { id: Categories.newId(name) + newCats.length, name, icon, keywords: [] }
    newCats.push(nc); idMap.set(cid, nc.id)
  }
  const out: Record<string, string> = {}
  for (const m of list('assignments', 'zuordnungen')) {
    if (!m || typeof m !== 'object') continue
    const iid = typeof m.id === 'string' ? m.id.trim() : ''
    const cat = str(m, 'category', 'kategorie')
    const item = items.get(iid)
    const target = idMap.get(cat) ?? (known.has(cat) && cat !== OTHER ? cat : null)
    if (!item) problems.push(`unknown item ${iid}`)
    else if (!target) problems.push(`unknown category “${cat}” for ${item.name}`)
    else out[item.key] = target
  }
  return { assignments: out, newCategories: newCats, problems }
}
