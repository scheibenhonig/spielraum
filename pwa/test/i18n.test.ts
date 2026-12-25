import { describe, expect, it } from 'vitest'
import { execFileSync } from 'node:child_process'
import { DE, DE_RULES } from '../src/de'
import { t, tr, setLangPref, browserLang } from '../src/i18n'
import { demoSetup, DEMO_NAMES } from '../src/core/demo'

describe('German translation', () => {
  it('has a German text for every text of the UI, with the same values', () => {
    const keys: string[] = JSON.parse(execFileSync('node', ['tools/i18n-keys.cjs', ...['app', 'tabs1', 'tabs2', 'pages', 'actions', 'reserve', 'kit', 'welcome', 'install', 'sync', 'whatsnew', 'pots', 'lock'].map((f) => `src/ui/${f}.tsx`)]).toString())
    const missing = keys.filter((k) => DE[k] === undefined)
    expect(missing).toEqual([])
    for (const [k, v] of Object.entries(DE)) {
      const a = [...new Set(k.match(/\{\d+\}/g) ?? [])].sort()
      const b = [...new Set((v.match(/\{\d+(?::[^}]*)?\}/g) ?? []).map((x) => x.replace(/:.*\}/, '}')))].sort()
      expect([k, b]).toEqual([k, a])
    }
  })
  it('switches language, fills values and plural forms', () => {
    setLangPref('de')
    expect(t('Overview')).toBe('Übersicht')
    const n = 3
    expect(t`${n} booking${'s'} · sum ${'5 €'}`).toBe('3 Buchungen · Summe 5 €')
    expect(t`${1} booking${''} · sum ${'5 €'}`).toBe('1 Buchung · Summe 5 €')
    expect(t`≈ ${'5 €'} per day for ${1} day${''}`).toBe('≈ 5 € pro Tag für 1 Tag')
    expect(t`${1} complete cycle${''} · income against spending`).toContain('1 abgeschlossener Zyklus')
    expect(t`${2} complete cycle${'s'} · income against spending`).toContain('Zyklen')
    expect(tr('different amount (usually 44,95 €)')).toBe('anderer Betrag (sonst 44,95 €)')
    expect(tr('Booking: Bakery −2,00 € on 18.10.2026 (cash)')).toBe('Buchung: Bakery −2,00 € am 18.10.2026 (bar)')
    expect(tr('rule for payments to “REWE”')).toBe('Regel für Zahlungen an „REWE“')
    expect(tr('unknown text stays')).toBe('unknown text stays')
    setLangPref('en')
    expect(t('Overview')).toBe('Overview')
    expect(t`${n} booking${'s'} · sum ${'5 €'}`).toBe('3 bookings · sum 5 €')
    expect(t`${1} booking${''} · sum ${'5 €'}`).toBe('1 booking · sum 5 €')
    setLangPref('auto')
    expect(['de', 'en']).toContain(browserLang())
    expect(DE_RULES.length).toBeGreaterThan(10)
  })
  it('makes the demo in the current language: German names, the same ids and amounts', () => {
    setLangPref('de')
    const en = demoSetup('2026-10-18', []), de = demoSetup('2026-10-18', [], t)
    expect(de.plans.map((p) => [p.id, p.amount, p.date])).toEqual(en.plans.map((p) => [p.id, p.amount, p.date]))
    expect(de.plans.map((p) => p.name)).toEqual(['Fahrrad', 'Sofa'])
    expect(de.manual.map((x) => [x.counterparty, x.amount])).toEqual([['Flohmarkt', -850]])
    for (const n of DEMO_NAMES) expect(DE[n]).toBeDefined()
    setLangPref('auto')
  })
})

describe('German texts for AI assistants and links', () => {
  it('links accept German category names and “bar”; engine messages are German', async () => {
    const { parseLinks } = await import('../src/core/links')
    const { Categories } = await import('../src/core/categories')
    setLangPref('de')
    const old = Categories.tr
    Categories.tr = tr
    try {
      const r = parseLinks('spielraum://booking?date=2026-10-18&amount=-23.50&name=Bäckerei&category=Auswärts%20essen&account=bar spielraum://plan?name=X&amount=-5&date=2027-01-02&category=Lebensmittel', '2026-10-01')
      expect(r.errors).toEqual([])
      expect(r.warnings).toEqual([])
      expect(r.actions[0].kind === 'booking' && r.actions[0].tx.categoryOverride).toBe('dining')
      expect(r.actions[1].kind === 'plan' && r.actions[1].plan.category).toBe('groceries')
      expect(tr(r.actions[0].summary)).toMatch(/^Buchung: Bäckerei .* am 18\.10\.2026 \(bar\)$/)
      const w = parseLinks('spielraum://plan?name=X&amount=-5&date=2027-01-02&category=Quatsch', '2026-10-01')
      expect(tr(w.warnings[0])).toBe('X: Kategorie „Quatsch“ ist unbekannt – Sonstiges wird verwendet')
      for (const m of ['Backup is damaged (MAC mismatch)', 'Unsupported ZIP compression 9', 'state did not settle']) expect(tr(m)).not.toBe(m)
    } finally { Categories.tr = old; setLangPref('en') }
  })
  it('AI prompt in German with German category names', async () => {
    const { exportReview } = await import('../src/core/review')
    const { Categories } = await import('../src/core/categories')
    const old = Categories.tr
    setLangPref('de'); Categories.tr = tr
    try {
      const [text] = exportReview([], Categories.all, true)
      expect(text).toContain('Bitte ordne meine Kontobuchungen')
      expect(text).toContain('groceries: Lebensmittel & Drogerie')
      expect(text).not.toMatch(/Please|Items \(/)
    } finally { Categories.tr = old; setLangPref('en') }
  })
})

describe('German field names (aliases; the documented format stays English)', () => {
  it('links and AI answers with German keys', async () => {
    const { parseLinks } = await import('../src/core/links')
    const { parseReview } = await import('../src/core/review')
    const r = parseLinks('spielraum://buchung?datum=2026-10-18&betrag=-5&name=Kiosk&konto=bar spielraum://geplant?name=Sofa&betrag=-900&datum=2027-03-01&ansparen=ja&kategorie=groceries', '2026-10-01')
    expect(r.errors).toEqual([])
    expect(r.actions.map((a) => a.kind)).toEqual(['booking', 'plan'])
    expect(r.actions[1].kind === 'plan' && r.actions[1].plan.saveUp).toBe(true)
    const item = { id: 'a1', key: 'k1', name: 'Kiosk', txs: [] }
    const ans = parseReview('{"neue_kategorien":[{"id":"x","name":"Hobby","symbol":"🎨"}],"zuordnungen":[{"id":"a1","kategorie":"x"}]}', new Map([['a1', item]]), new Set(['groceries']))
    expect(ans.problems).toEqual([])
    expect(ans.newCategories[0].icon).toBe('🎨')
    expect(ans.assignments['k1']).toBe(ans.newCategories[0].id)
  })
})
