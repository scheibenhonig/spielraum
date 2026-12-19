import { Text } from './text'
import type { Tx, Treat } from './model'

export interface Category { id: string; name: string; icon: string; keywords: string[] }

export const TRANSFER = 'transfer'
export const INCOME = 'income'
export const OTHER = 'other'
export const REIMBURSEMENT = 'reimbursement'
export const TAX_REFUND = 'taxrefund'

/** categories that are money in, not spending (left out of spending lists and budgets) */
export const notSpending = new Set([TRANSFER, INCOME, REIMBURSEMENT, TAX_REFUND])

const C = (id: string, name: string, icon: string, keywords: string[]): Category => ({ id, name, icon, keywords })
const builtIn: Category[] = [
  C(TRANSFER, 'Own transfers', '⇄', ['umbuchung', 'uebertrag', 'eigenes konto', 'eigene konten', 'revolut', 'top-up', 'topup', 'aufladung']),
  C(TAX_REFUND, 'Tax refunds', '🏛', ['finanzamt', 'steuererstattung', 'einkommensteuer', 'erstattung est', 'kirchensteuer']),
  C(INCOME, 'Income', '💶', ['gehalt', 'lohn', 'bezuege', 'salary', 'payroll', 'kindergeld', 'familienkasse', 'rente ', 'rentenzahlung', 'arbeitsagentur', 'elterngeld', 'bafoeg']),
  C(REIMBURSEMENT, 'Reimbursements', '↩', ['wero', 'erstattung', 'rueckerstattung', 'auslagenerstattung', 'auslagen', 'refund']),
  C('savings', 'Savings & investing', '🏦', ['sparplan', 'trade republic', 'scalable', 'depot', 'tagesgeld', 'festgeld', 'bausparkasse', 'wertpapier', 'etf', 'comdirect', 'consorsbank', 'ing-diba', 'smartbroker']),
  C('housing', 'Housing', '🏠', ['miete', 'kaltmiete', 'warmmiete', 'hausverwaltung', 'wohnungsbau', 'wohnungsgenossenschaft', 'nebenkosten', 'hausgeld', 'grundsteuer', 'vonovia', 'immobilien']),
  C('utilities', 'Energy, phone & internet', '💡', ['stadtwerke', 'strom', 'erdgas', 'gasversorgung', 'e.on', 'eon', 'vattenfall', 'enbw', 'rwe', 'yello', 'lichtblick', 'tibber', 'ostrom', 'telekom', 'vodafone', 'o2', 'telefonica', '1&1', '1und1', 'congstar', 'freenet', 'fraenk', 'rundfunk', 'beitragsservice', 'ard zdf', 'mobilfunk', 'glasfaser', 'kabel deutschland', 'pyur', 'netcologne', 'm-net']),
  C('insurance', 'Insurance', '🛡', ['versicherung', 'allianz', 'huk', 'huk-coburg', 'ergo', 'axa', 'debeka', 'devk', 'r+v', 'generali', 'signal iduna', 'krankenkasse', 'aok', 'barmer', 'dak', 'techniker', 'haftpflicht', 'hanse merkur', 'hansemerkur', 'check24 versicherung', 'wgv', 'lvm', 'provinzial']),
  C('subscriptions', 'Subscriptions', '🔁', ['netflix', 'spotify', 'disney', 'apple.com', 'apple services', 'itunes', 'google play', 'youtube', 'amazon prime', 'prime video', 'audible', 'dazn', 'sky deutschland', 'wow tv', 'chatgpt', 'openai', 'anthropic', 'claude.ai', 'microsoft', 'adobe', 'dropbox', 'icloud', 'patreon', 'github', 'kindle unlimited', 'deezer', 'tidal', 'zeit online', 'spiegel', 'abo', 'abonnement', 'mitgliedsbeitrag']),
  C('groceries', 'Groceries & drugstore', '🛒', ['rewe', 'edeka', 'aldi', 'lidl', 'penny', 'netto', 'kaufland', 'norma', 'tegut', 'globus', 'denns', 'alnatura', 'bio company', 'biomarkt', 'lebensmittel', 'supermarkt', 'dm drogerie', 'dm-drogerie', 'dm fil', 'rossmann', 'mueller', 'budni', 'getraenke', 'hit markt', 'marktkauf', 'famila', 'combi', 'nahkauf', 'picnic', 'flink', 'knuspr']),
  C('dining', 'Eating out', '🍽', ['restaurant', 'cafe', 'bistro', 'baeckerei', 'backerei', 'backhaus', 'baecker', 'mcdonald', 'burger king', 'burger', 'lieferando', 'wolt', 'uber eats', 'starbucks', 'pizza', 'pizzeria', 'imbiss', 'doener', 'kebab', 'gastronomie', 'kantine', 'mensa', 'subway', 'kfc', 'vapiano', 'sushi', 'bar ', 'brauhaus', 'biergarten']),
  C('transport', 'Transport', '🚆', ['deutsche bahn', 'db vertrieb', 'db fernverkehr', 'db regio', 'bahn.de', 'bvg', 'mvg', 'hvv', 'vbb', 'rmv', 'kvb', 'vrs', 'vvs', 'uber', 'bolt', 'free now', 'freenow', 'flixbus', 'flixtrain', 'tier mobility', 'lime', 'voi', 'deutschlandticket', 'nahverkehr', 'verkehrsbetriebe', 'verkehrsverbund', 'share now', 'miles mobility', 'sixt share', 'nextbike', 'call a bike']),
  C('car', 'Car & fuel', '⛽', ['aral', 'shell', 'esso', 'jet', 'totalenergies', 'tankstelle', 'star tankstelle', 'agip', 'adac', 'kfz', 'parkhaus', 'parken', 'parkster', 'easypark', 'apcoa', 'werkstatt', 'autohaus', 'atu', 'tesla', 'ionity', 'ladestrom', 'enbw mobility']),
  C('health', 'Health', '💊', ['apotheke', 'arzt', 'aerzte', 'praxis', 'zahnarzt', 'klinik', 'krankenhaus', 'physio', 'optik', 'fielmann', 'apollo optik', 'doc morris', 'docmorris', 'shop apotheke']),
  C('shopping', 'Shopping', '🛍', ['amazon', 'amzn', 'zalando', 'otto gmbh', 'otto.de', 'ebay', 'ikea', 'mediamarkt', 'media markt', 'saturn', 'h&m', 'primark', 'decathlon', 'galaxus', 'temu', 'shein', 'zara', 'about you', 'tk maxx', 'tchibo', 'obi', 'hornbach', 'bauhaus', 'toom', 'douglas', 'thalia', 'kleinanzeigen', 'conrad', 'cyberport', 'notebooksbilliger', 'action']),
  C('leisure', 'Leisure', '🎟', ['kino', 'cinema', 'cinemaxx', 'fitness', 'mcfit', 'urban sports', 'fitx', 'gym', 'sportverein', 'museum', 'theater', 'eventim', 'steam', 'playstation', 'nintendo', 'xbox', 'konzert', 'schwimmbad', 'therme', 'bowling', 'zoo']),
  C('travel', 'Travel', '✈', ['hotel', 'airbnb', 'booking.com', 'lufthansa', 'ryanair', 'eurowings', 'easyjet', 'condor', 'expedia', 'hostel', 'ferienwohnung', 'flughafen', 'airport', 'trainline']),
  C('cash', 'Cash', '💵', ['bargeld', 'geldautomat', 'atm', 'cash withdrawal', 'bargeldauszahlung', 'auszahlung gaa', 'gaa']),
  C('fees', 'Fees & taxes', '🧾', ['entgelt', 'kontofuehrung', 'gebuehr', 'gebuehren', 'abschluss', 'finanzamt', 'steuer', 'kfz-steuer', 'zinsen', 'sollzins', 'kartenpreis', 'jahresgebuehr']),
  C('donations', 'Gifts & donations', '🎁', ['spende', 'unicef', 'wikimedia', 'greenpeace', 'wwf', 'aerzte ohne grenzen', 'caritas', 'diakonie']),
  C(OTHER, 'Other', '•', []),
]

interface Kw { word: string; whole: boolean }
const compiled: [string, Kw[]][] = builtIn.map((c) => [c.id, c.keywords.map((k) => ({ word: Text.fold(k), whole: k.trimEnd().length <= 4 }))])

const isWordChar = (c: string) => Text.isLetterOrDigit(c)

function hit(text: string, k: Kw): boolean {
  const w = k.word
  let i = text.indexOf(w)
  while (i >= 0) {
    const startOk = i === 0 || !isWordChar(text[i - 1]) || !isWordChar(w[0])
    const end = i + w.length
    const endOk = !k.whole || end >= text.length || !isWordChar(text[end]) || !isWordChar(w[w.length - 1])
    if (startOk && endOk) return true
    i = text.indexOf(w, i + 1)
  }
  return false
}

export const Categories = {
  all: builtIn.slice() as Category[],
  byId: new Map<string, Category>(builtIn.map((c) => [c.id, c])),
  custom: [] as Category[],

  /** categories created by the user (no keywords; used through rules and per-booking choices) */
  setCustom(v: Category[]) {
    Categories.custom = v
    Categories.all = [...builtIn.slice(0, -1), ...v, builtIn[builtIn.length - 1]]
    Categories.byId = new Map(Categories.all.map((c) => [c.id, c]))
  },

  /** set by the UI to translate the built-in names */
  tr: (s: string) => s,
  name(id: string): string { const c = Categories.byId.get(id); return c ? `${c.icon} ${Categories.tr(c.name)}` : id },
  plain(id: string): string { const c = Categories.byId.get(id); return c ? Categories.tr(c.name) : id },
  icon(id: string): string { return Categories.byId.get(id)?.icon ?? '•' },

  newId(name: string): string {
    return 'c_' + (Text.squash(name, 24) || 'cat') + '_' + (Date.now() % 100000)
  },

  /** category from the transaction alone (no user rules) */
  auto(t: Tx, ownIbans: Set<string>): string {
    if (t.iban.trim() !== '' && ownIbans.has(t.iban)) return TRANSFER
    if (t.account.startsWith('revolut:')) {
      switch (t.bookingText.toUpperCase()) {
        case 'TOPUP': case 'EXCHANGE': return TRANSFER
        case 'TRANSFER': {
          const d = Text.fold(t.counterparty)
          if (['pocket', 'vault', 'savings', 'sparen', 'to eur'].some((x) => d.includes(x))) return TRANSFER
          break
        }
        case 'ATM': return 'cash'
        case 'FEE': return 'fees'
      }
    }
    if (t.account.startsWith('traderepublic:')) {
      const ty = t.bookingText.toUpperCase()
      // buying and selling securities moves money into / out of the depot: an own transfer, not spending or income
      if (['BUY', 'SELL', 'SAVINGS_PLAN', 'BENEFITS_SAVEBACK'].includes(ty)) return TRANSFER
      if (['DIVIDEND', 'DISTRIBUTION', 'INTEREST_PAYMENT'].includes(ty) && t.amount > 0) return INCOME
      if (['TAX_OPTIMIZATION', 'EARNINGS', 'PRE_DETERMINED_TAX_BASE'].includes(ty)) return t.amount > 0 ? TAX_REFUND : 'fees'
      if (ty.endsWith('_FEE')) return 'fees'
      if (ty.includes('ATM')) return 'cash'
    }
    const text = Text.fold([t.counterparty, t.purpose, t.bookingText, t.bankCategory].join('  '))
    for (const [id, kws] of compiled) {
      if ((id === INCOME || id === REIMBURSEMENT || id === TAX_REFUND) && t.amount <= 0) continue
      if (kws.some((k) => hit(text, k))) return id
    }
    return t.amount > 0 ? INCOME : OTHER
  },
}

/** A category rule on the booking text: a regex matched (ignoring case) against counterparty, purpose and booking type. */
export interface PatternRule { id: string; pattern: string; category: string; sign: number }
const reCache = new Map<string, RegExp | null>()
function compile(p: string): RegExp | null {
  if (!reCache.has(p)) { try { reCache.set(p, new RegExp(p, 'i')) } catch { reCache.set(p, null) } }
  return reCache.get(p)!
}
export function patternMatches(r: PatternRule, t: Tx): boolean {
  const re = compile(r.pattern)
  if (!re) return false
  if (r.sign !== 0 && t.amount < 0 !== r.sign < 0) return false
  const raw = t.counterparty + ' ' + t.purpose + ' ' + t.bookingText
  return re.test(raw) || re.test(Text.fold(raw))
}

/** Counterparty names and grouping keys (PayPal & co.: the shop from the purpose text). */
const providers = ['paypal', 'klarna', 'sumup', 'stripe', 'adyen', 'mollie', 'unzer', 'computop', 'payone', 'concardis', 'nexi', 'sofort']
const noise = new Set(['gmbh', 'ag', 'se', 'kg', 'co', 'ltd', 'limited', 'inc', 'bv', 'sarl', 'sa', 'ug', 'mbh', 'ek', 'eg', 'eu',
  'de', 'com', 'www', 'sagt', 'danke', 'und', 'fil', 'filiale', 'zw', 'the', 'to', 'von', 'an', 'bei', 'sepa', 'lastschrift'])
const purchase = /(?:ihr einkauf bei|einkauf bei|purchase at|zahlung an)\s+([^,/]+)/i
const ppRef = /PP\.\d+\.PP\s*\.?\s*([^,/]+)/i
const groupCache = new WeakMap<Tx, string>()

export const Keys = {
  display(t: Tx): string {
    const cp = t.counterparty.trim()
    if (cp === '' || (() => { const f = Text.fold(cp); return providers.some((p) => f.includes(p)) })()) {
      const m = purchase.exec(t.purpose) ?? ppRef.exec(t.purpose)
      const s = m?.[1]?.trim().slice(0, 40)
      if (s && s.length >= 2) return s
    }
    if (cp !== '') return cp
    const a = t.bookingText.trim() !== '' ? t.bookingText : t.purpose.slice(0, 40)
    return a.trim() !== '' ? a : '?'
  },

  /** normalised counterparty: first two significant words ("REWE Markt GmbH Fil. 123" → "rewe markt") */
  group(t: Tx): string {
    let g = groupCache.get(t)
    if (g === undefined) {
      const d = Keys.display(t)
      const words = Text.fold(d).split(/[^a-z0-9&+]+/).filter((w) => w.length >= 2 && !noise.has(w) && !/\d/.test(w))
      g = words.slice(0, 2).join(' ') || Text.squash(d, 20)
      groupCache.set(t, g)
    }
    return g
  },
}

/** Effective category: user's per-transaction choice, then text rules, then the user's rule for the counterparty, then keywords. */
export class Categorizer {
  private cache = new WeakMap<Tx, string>()
  constructor(private rules: Record<string, string>, private ownIbans: Set<string>, readonly patterns: PatternRule[] = []) {}
  of = (t: Tx): string => {
    if (t.categoryOverride !== null) return t.categoryOverride
    let c = this.cache.get(t)
    if (c === undefined) {
      c = this.patterns.find((p) => patternMatches(p, t))?.category ?? this.rules[Keys.group(t)] ?? Categories.auto(t, this.ownIbans)
      this.cache.set(t, c)
    }
    return c
  }
  /** the text rule that sets the category of [t], if any (and no per-booking choice) */
  pattern(t: Tx): PatternRule | null {
    return t.categoryOverride !== null ? null : this.patterns.find((p) => patternMatches(p, t)) ?? null
  }
}

/** Effective treatment of a booking: own setting, rule for counterparty+direction, category setting. */
export class Treatment {
  static readonly DEFAULTS: Record<string, Treat> = { [TAX_REFUND]: 'IGNORE' }
  readonly byCategory: Record<string, Treat>
  constructor(private rules: Record<string, Treat>, categories: Record<string, Treat>, private category: (t: Tx) => string) {
    this.byCategory = { ...Treatment.DEFAULTS, ...categories }
  }
  static ruleKey(t: Tx) { return Keys.group(t) + '|' + (t.amount < 0 ? -1 : 1) }
  of = (t: Tx): Treat => t.flag ?? this.rules[Treatment.ruleKey(t)] ?? this.byCategory[this.category(t)] ?? 'COUNT'
  source(t: Tx): string {
    if (t.flag !== null) return 'set for this booking'
    if (Treatment.ruleKey(t) in this.rules) return `rule for ${t.amount < 0 ? 'payments to' : 'money from'} “${Keys.display(t)}”`
    if (this.category(t) in this.byCategory) return `category ${Categories.name(this.category(t))}`
    return 'default'
  }
  static none = () => new Treatment({}, {}, () => OTHER)
}

const stop = new Set(['sepa', 'lastschrift', 'basislastschrift', 'folgelastschrift', 'erstlastschrift', 'eref', 'mref', 'cred', 'svwz',
  'abwa', 'abwe', 'kref', 'iban', 'kundennr', 'kundennummer', 'rechnung', 'rechnungsnr', 'vertrag', 'vertragsnr', 'datum', 'abbuchung',
  'zahlung', 'ihre', 'fuer', 'monat', 'referenz', 'mandat', 'mandatsref', 'kartenzahlung', 'girocard', 'dauerauftrag', 'ueberweisung',
  'gutschrift', 'einzug', 'nummer', 'gmbh', 'sagt', 'danke', 'beitrag', 'beitraege', 'zeitraum', 'januar', 'februar', 'maerz', 'april',
  'juni', 'juli', 'august', 'september', 'oktober', 'november', 'dezember', 'vielen', 'dank', 'ende', 'end', 'fuer', 'ihren', 'einkauf'])

export const Patterns = {
  /** null if [p] is a valid pattern, else the error */
  error(p: string): string | null {
    if (p.trim() === '') return 'empty'
    try { new RegExp(p); return null } catch (e) { return (e as Error).message.split('\n')[0] || 'invalid' }
  },
  /** significant words of a text (letters only, at least 4) */
  words(s: string): string[] {
    return [...new Set(Text.fold(s).split(/[^a-z]+/).filter((w) => w.length >= 4 && !stop.has(w)))]
  },
  /** a pattern for "bookings like this one": counterparty name + a word that tells this kind of booking apart */
  suggest(t: Tx, txs: Tx[]): string {
    const g = Keys.group(t)
    const name = g.split(' ').filter((w) => w.trim() !== '').map((w) => w.replace(/[^a-z0-9]/g, (c) => '\\' + c)).join('.*')
    const same = txs.filter((x) => x.id !== t.id && Keys.group(x) === g).map((x) => new Set(Patterns.words(x.purpose)))
    const mine = Patterns.words(t.purpose)
    const pick = mine.find((w) => same.some((s) => s.has(w)) && !same.every((s) => s.has(w)))
      ?? mine.find((w) => same.length > 0 && same.every((s) => !s.has(w)) && t.purpose.length < 120)
    return [name || null, pick ?? null].filter((x): x is string => x !== null).join('.*')
  },
}
