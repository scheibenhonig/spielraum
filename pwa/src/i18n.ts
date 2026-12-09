import { DE, DE_RULES } from './de'

/**
 * Translations: the English text is the key (as written in the code); German comes from de.ts.
 * Texts with values use a tagged template: t`${n} bookings` looks up "{0} bookings".
 * The language follows the browser unless one is chosen (⋮ → Language), stored in localStorage.
 */
export type Lang = 'de' | 'en'
export type LangPref = 'auto' | Lang
const KEY = 'spielraum.lang'

export function browserLang(): Lang {
  const list = (typeof navigator !== 'undefined' && (navigator.languages?.length ? navigator.languages : [navigator.language])) || []
  for (const l of list) { const x = (l ?? '').toLowerCase(); if (x.startsWith('de')) return 'de'; if (x.startsWith('en')) return 'en' }
  return 'en'
}
export function langPref(): LangPref {
  try { const v = localStorage.getItem(KEY); return v === 'de' || v === 'en' ? v : 'auto' } catch { return 'auto' }
}
export let lang: Lang = 'en'
export function applyLang() {
  const p = langPref()
  lang = p === 'auto' ? browserLang() : p
  if (typeof document !== 'undefined') document.documentElement.lang = lang
}
export function setLangPref(p: LangPref) {
  try { if (p === 'auto') localStorage.removeItem(KEY); else localStorage.setItem(KEY, p) } catch { /* ignore */ }
  applyLang()
}
applyLang()

/**
 * {0} = the value; in German texts also {1:en} = "en" when value 1 is not empty (plural endings like "booking{1}" with "s"),
 * and {1:a|b} = a when value 1 is empty, else b.
 */
const fill = (s: string, vals: unknown[]) => s.replace(/\{(\d+)(?::([^}|]*)(?:\|([^}]*))?)?\}/g, (m, i, a, b) => {
  if (+i >= vals.length) return m
  const v = vals[+i]
  if (a === undefined) return String(v)
  const set = v !== '' && v !== false && v !== null && v !== undefined
  return b === undefined ? (set ? a : '') : (set ? b : a)
})

/** a text in the current language; tagged template or plain string */
export function t(s: TemplateStringsArray | string, ...vals: unknown[]): string {
  const key = typeof s === 'string' ? s : s.reduce((a, part, i) => a + (i ? `{${i - 1}}` : '') + part, '')
  if (lang === 'en') return fill(key, vals)
  const de = DE[key]
  if (de !== undefined) return fill(de, vals)
  return fill(tr(key), vals)
}

/** texts made by the core (reasons, messages with values): the exact text, else a pattern rule */
export function tr(s: string): string {
  if (lang === 'en') return s
  const de = DE[s]
  if (de !== undefined) return de
  for (const [re, rep] of DE_RULES) if (re.test(s)) return s.replace(re, rep)
  return s
}
