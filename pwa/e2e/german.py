"""Browser test: the app follows the browser language (German), all screens are German, the language can be switched."""
import asyncio, re, sys, os
from playwright.async_api import async_playwright
URL = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:4173/') + '?today=2026-10-18'
SHOTS = os.environ.get('SHOTS', '/tmp/shots'); os.makedirs(SHOTS, exist_ok=True)
fails = []
def check(c, m):
    print('  ok:' if c else '  FAIL:', m)
    if not c: fails.append(m)
# English words that must not show up on a German screen (names of shops and the demo's purposes excepted)
ENGLISH = re.compile(r"\b(the|of|and|with|still|this cycle|booking|bookings|spending|income|budget overruns|recurring|expected|due|paid|left|over|month|cycle|back up|settings|search|category|money|planned|set aside|result|deficit|overview|transactions)\b", re.I)
ALLOW = re.compile(r"Spielraum|Revolut|Volksbank|CAMT|CSV|Top-Up|Disney|Telekom|ACME|Saturn|Zalando|Spotify|Café|Cash at Sparkasse|Hausverwaltung|Allianz|Gasthaus|Anna|REWE|Lidl|Amazon|Flea market|Bike|Sofa|Birthday dinner|Return: Zalando|GEHALT|Miete|Kd-Nr|Bestellung|Geburtstagsessen|Wero|Budgets?\b|Demo|Status|Details|Backup|Total|Planen|Ø")
async def german_text(pg, where):
    txt = await pg.inner_text('#app')
    bad = []
    for line in txt.split('\n'):
        l = ALLOW.sub('', line)
        if ENGLISH.search(l): bad.append(line.strip()[:90])
    check(not bad, f'{where}: no English text' + ('' if not bad else f' — {bad[:6]}'))
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(viewport={'width': 412, 'height': 860}, locale='de-DE')
        pg = await ctx.new_page(); errs = []
        pg.on('pageerror', lambda e: errs.append(str(e))); pg.on('console', lambda m: errs.append(m.text) if m.type == 'error' else None)
        await pg.goto(URL); await pg.wait_for_selector('#welcome')
        w = await pg.inner_text('#welcome')
        check('Willkommen bei Spielraum' in w and 'Los geht’s' in w, 'first start: welcome screen in German (browser language)')
        check('on' in (await pg.get_attribute('#welcome-de', 'class')), 'German is preselected')
        await pg.screenshot(path=f'{SHOTS}/de-welcome.png')
        await pg.click('#welcome-en'); await pg.wait_for_timeout(300)
        check(await pg.locator('#welcome').count() == 1 and 'Let’s go' in await pg.inner_text('#welcome'), 'choosing English keeps the welcome screen, now in English (no reload)')
        await pg.reload(); await pg.wait_for_selector('#welcome')
        check('Let’s go' in await pg.inner_text('#welcome'), 'after a reload: still the welcome screen, still English')
        await pg.click('#welcome-de'); await pg.wait_for_timeout(300)
        check(await pg.locator('#welcome').count() == 1 and 'Los geht’s' in await pg.inner_text('#welcome'), 'back to German, welcome screen stays')
        await pg.click('#welcome-start'); await pg.wait_for_selector('#welcome-demo')
        check(await pg.locator('#lang').inner_text() == 'DE ▾', 'language button in the top bar shows DE')
        check(await pg.evaluate('document.documentElement.lang') == 'de', 'html lang is de')
        check('Willkommen bei Spielraum' in await pg.inner_text('#app'), 'welcome screen in German')
        await german_text(pg, 'welcome')
        await pg.click('#welcome-demo'); await pg.wait_for_selector('#hero'); await pg.wait_for_timeout(500)
        t = (await pg.inner_text('#app')).lower()
        check('spielraum bis' in t and 'so wird es berechnet' in t and 'übersicht' in t, 'overview in German')
        await pg.screenshot(path=f'{SHOTS}/de-overview.png')
        await german_text(pg, 'overview')
        for i, name in [(1, 'recurring'), (2, 'budgets'), (3, 'transactions')]:
            await pg.click(f'.nav button[data-tab="{i}"]'); await pg.wait_for_timeout(300)
            await pg.screenshot(path=f'{SHOTS}/de-{name}.png'); await german_text(pg, name)
        # pages
        await pg.click('.nav button[data-tab="3"]'); await pg.locator('#tx-list .row').first.click(); await pg.wait_for_selector('.pagehead')
        await german_text(pg, 'booking page'); await pg.screenshot(path=f'{SHOTS}/de-booking.png'); await pg.click('#back')
        await pg.click('.nav button[data-tab="1"]'); await pg.click('.row:has-text("Hausverwaltung") .row.click'); await pg.wait_for_selector('.pagehead')
        await german_text(pg, 'recurring page'); await pg.click('#back')
        await pg.click('.nav button[data-tab="0"]'); await pg.click('text=Prognose für 6 Monate'); await pg.wait_for_selector('.pagehead')
        await german_text(pg, 'liquidity page'); await pg.click('#back')
        await pg.click('#more'); await pg.wait_for_selector('.menu')
        menu = await pg.inner_text('.menu'); check('Daten sichern' in menu and 'Language / Sprache' in menu, 'menu in German with the language item')
        await pg.click('.menu button:has-text("Zurückgelegt & Defizit")'); await pg.wait_for_selector('#reserve-total')
        await german_text(pg, 'reserve page'); await pg.click('text=Ergebnis dieses Jahr & Defizit'); await pg.wait_for_selector('#deficit-summary')
        await german_text(pg, 'deficit page'); await pg.screenshot(path=f'{SHOTS}/de-deficit.png', full_page=True); await pg.click('#back'); await pg.click('#back')
        # a dialog
        await pg.click('#add'); await pg.wait_for_selector('.dialog'); d = await pg.inner_text('.dialog')
        check('Zahlung planen' in d and 'Abbrechen' in d and 'Speichern' in d, 'plan dialog in German'); await pg.locator(".dialog button", has_text="Abbrechen").first.click()
        # switch to English and back to automatic
        await pg.click('#lang'); await pg.wait_for_selector('.dialog .items')
        await pg.click('.dialog .items button:has-text("English")'); await pg.wait_for_timeout(400)
        check('how it is calculated' in (await pg.inner_text('#app')).lower(), 'switched to English (stays after the reload)')
        await pg.reload(); await pg.wait_for_selector('#hero')
        check('how it is calculated' in (await pg.inner_text('#app')).lower(), 'English is remembered')
        await pg.click('#more'); await pg.click('.menu button:has-text("Language / Sprache")'); await pg.wait_for_selector('.dialog .items')
        await pg.click('.dialog .items button:has-text("Automatic")'); await pg.wait_for_timeout(400)
        check('so wird es berechnet' in (await pg.inner_text('#app')).lower(), 'automatic follows the browser again (German)')
        check(not errs, f'no errors {errs}')
        await b.close()
    print('FAILED' if fails else 'ALL OK', fails); sys.exit(1 if fails else 0)
asyncio.run(main())
