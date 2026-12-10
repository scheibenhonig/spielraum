import { describe, expect, it } from 'vitest'
import { execFileSync } from 'node:child_process'
import { DE, DE_RULES } from '../src/de'
import { t, tr, setLangPref, browserLang } from '../src/i18n'

describe('German translation', () => {
  it('has a German text for every text of the UI, with the same values', () => {
    const keys: string[] = JSON.parse(execFileSync('node', ['tools/i18n-keys.cjs', ...['app', 'tabs1', 'tabs2', 'pages', 'actions', 'reserve', 'kit', 'welcome', 'install'].map((f) => `src/ui/${f}.tsx`)]).toString())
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
    expect(t`${n} bookings · sum ${'5 €'}`).toBe('3 Buchungen · Summe 5 €')
    expect(t`${1} complete cycle${''} · income against spending`).toBe('1 abgeschlossener Zyklus · Einnahmen gegen Ausgaben'.replace('abgeschlossener', DE['{0} complete cycle{1} · income against spending'].split(' ')[1]))
    expect(t`${2} complete cycle${'s'} · income against spending`).toContain('Zyklen')
    expect(tr('different amount (usually 44,95 €)')).toBe('anderer Betrag (sonst 44,95 €)')
    expect(tr('Booking: Bakery −2,00 € on 2026-10-18 (cash)')).toBe('Buchung: Bakery −2,00 € am 2026-10-18 (bar)')
    expect(tr('unknown text stays')).toBe('unknown text stays')
    setLangPref('en')
    expect(t('Overview')).toBe('Overview')
    expect(t`${n} bookings · sum ${'5 €'}`).toBe('3 bookings · sum 5 €')
    setLangPref('auto')
    expect(['de', 'en']).toContain(browserLang())
    expect(DE_RULES.length).toBeGreaterThan(10)
  })
})
