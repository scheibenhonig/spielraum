import { type D, isValid, make } from './dates'
import { sha1hex } from './sha1'

const isLD = (c: string) => /[\p{L}\p{N}]/u.test(c)
const isDigit = (c: string) => c >= '0' && c <= '9'

/** Text helpers for bank exports: encodings, CSV, German/English numbers and dates. */
export const Text = {
  /** UTF-8 (with or without BOM), UTF-16 with BOM, else Windows-1252 (older German bank exports). */
  decode(b: Uint8Array): string {
    if (b.length >= 2 && b[0] === 0xff && b[1] === 0xfe) return new TextDecoder('utf-16le').decode(b.subarray(2))
    if (b.length >= 2 && b[0] === 0xfe && b[1] === 0xff) return new TextDecoder('utf-16be').decode(b.subarray(2))
    const off = b.length >= 3 && b[0] === 0xef && b[1] === 0xbb && b[2] === 0xbf ? 3 : 0
    try {
      return new TextDecoder('utf-8', { fatal: true }).decode(b.subarray(off))
    } catch {
      return new TextDecoder('windows-1252').decode(b.subarray(off))
    }
  },

  /** lower case, umlauts spelled out (for keyword matching and header names) */
  fold(s: string): string {
    return s.toLowerCase().replace(/ä/g, 'ae').replace(/ö/g, 'oe').replace(/ü/g, 'ue').replace(/ß/g, 'ss')
      .replace(/é/g, 'e').replace(/è/g, 'e').replace(/á/g, 'a').replace(/à/g, 'a')
  },

  /** cents → "−1.000,50 €" */
  euro(c: number): string {
    const a = Math.abs(c)
    const whole = Math.floor(a / 100), frac = a % 100
    return (c < 0 ? '−' : '') + String(whole).replace(/\B(?=(\d{3})+(?!\d))/g, '.') + ',' + String(frac).padStart(2, '0') + ' €'
  },

  headerKey(s: string): string {
    return Array.from(Text.fold(s)).filter((c) => (c >= 'a' && c <= 'z') || isDigit(c)).join('')
  },

  /** CSV with quotes ("" inside quotes = one quote), CR/LF line ends, line breaks inside quotes. */
  parseCsv(text: string, delim: string): string[][] {
    const rows: string[][] = []
    let row: string[] = []
    let cell = ''
    let quoted = false
    const n = text.length
    for (let i = 0; i < n; i++) {
      const c = text[i]
      if (quoted) {
        if (c === '"') {
          if (i + 1 < n && text[i + 1] === '"') { cell += '"'; i++ } else quoted = false
        } else cell += c
      } else if (c === '"') quoted = true
      else if (c === delim) { row.push(cell); cell = '' }
      else if (c === '\r') { /* skip */ }
      else if (c === '\n') {
        row.push(cell); cell = ''
        if (row.length > 1 || row[0].trim() !== '') rows.push(row)
        row = []
      } else cell += c
    }
    if (cell.length > 0 || row.length > 0) {
      row.push(cell)
      if (row.length > 1 || row[0].trim() !== '') rows.push(row)
    }
    return rows
  },

  /**
   * "-1.234,56" / "1,234.56" / "-12.5" / "12,34 €" / "12,34-" → cents.
   * A lone separator followed by exactly three digits is a thousands separator.
   */
  cents(raw: string): number | null {
    let s = raw.trim().replace(/ /g, '').replace(/ /g, '').replace(/€/g, '').replace(/EUR/g, '')
    if (s === '') return null
    let neg = false
    if (s.startsWith('(') && s.endsWith(')')) { neg = true; s = s.slice(1, -1) }
    if (s.endsWith('-')) { neg = !neg; s = s.slice(0, -1) }
    if (s.startsWith('+')) s = s.slice(1)
    if (s.startsWith('-') || s.startsWith('−')) { neg = !neg; s = s.slice(1) }
    if (s === '') return null
    const comma = s.lastIndexOf(','), dot = s.lastIndexOf('.')
    const count = (ch: string) => s.split(ch).length - 1
    let dec: string | null = null
    if (comma >= 0 && dot >= 0) dec = comma > dot ? ',' : '.'
    else if (comma >= 0) dec = count(',') === 1 && s.length - comma - 1 !== 3 ? ',' : null
    else if (dot >= 0) dec = count('.') === 1 && s.length - dot - 1 !== 3 ? '.' : null
    let plain = ''
    for (const c of s) {
      if (isDigit(c)) plain += c
      else if (c === dec) plain += '.'
      else if (c === ',' || c === '.' || c === "'") continue
      else return null
    }
    if (plain === '' || plain === '.') return null
    const [ip, fp = ''] = plain.split('.')
    const f3 = (fp + '000').slice(0, 3)
    let v = Number(ip || '0') * 100 + Number(f3.slice(0, 2))
    if (Number(f3[2]) >= 5) v += 1 // HALF_UP
    return neg ? -v : v
  },

  /** 2024-01-31, 31.01.2024, 31.01.24, 31/01/2024 (with or without a time after it) */
  date(raw: string): D | null {
    const s = raw.trim()
    let m = /(\d{4})-(\d{1,2})-(\d{1,2})/.exec(s)
    if (m) return mk(+m[1], +m[2], +m[3])
    m = /(\d{1,2})\.(\d{1,2})\.(\d{2,4})/.exec(s)
    if (m) { const y = +m[3]; return mk(y < 100 ? 2000 + y : y, +m[2], +m[1]) }
    m = /(\d{1,2})\/(\d{1,2})\/(\d{4})/.exec(s)
    if (m) return mk(+m[3], +m[2], +m[1])
    return null
  },

  /** seconds of the day of a time in [raw] ("2024-01-31 14:03:22"), 0 if none */
  seconds(raw: string): number {
    const i = raw.indexOf(' ')
    const m = /(\d{1,2}):(\d{2})(?::(\d{2}))?/.exec(i >= 0 ? raw.slice(i + 1) : '')
    return m ? +m[1] * 3600 + +m[2] * 60 + (m[3] ? +m[3] : 0) : 0
  },

  findIban(s: string): string | null {
    const m = /\b([A-Z]{2}\d{2}(?: ?[A-Z0-9]){11,30})\b/.exec(s.toUpperCase())
    return m ? m[1].replace(/ /g, '') : null
  },

  sha1(s: string): string { return sha1hex(s).slice(0, 24) },

  /** letters/digits only, folded, at most [n] chars (stable across CSV/XML variants of the same booking) */
  squash(s: string, n = 40): string {
    return Array.from(Text.fold(s)).filter(isLD).slice(0, n).join('')
  },

  isLetterOrDigit: isLD,
}

function mk(y: number, m: number, d: number): D | null {
  return isValid(y, m, d) ? make(y, m, d) : null
}

/** kotlin String.take / lines helpers */
export const take = (s: string, n: number) => s.slice(0, n)
