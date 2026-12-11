"""Browser test: the app follows the browser language (German), all screens are German, the language can be switched.
No English words on German screens (also in charts and dialogs), no page wider than a phone (360, 390, 412 px)."""
import asyncio, re, sys, os
from playwright.async_api import async_playwright
URL = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:4173/') + '?today=2026-10-18'
SHOTS = os.environ.get('SHOTS', '/tmp/shots'); os.makedirs(SHOTS, exist_ok=True)
fails = []
def check(c, m):
    print('  ok:' if c else '  FAIL:', m)
    if not c: fails.append(m)
# English words that must not show up on a German screen (names of shops and bank texts of the demo excepted)
ENGLISH = re.compile(r"\b(the|of|and|with|still|this cycle|booking|bookings|spending|income|budget overruns|recurring|expected|due|paid|left|over|month|cycle|back up|settings|search|category|money|planned|set aside|result|deficit|overview|transactions"
                     r"|today|now|on|by|tip|yes|default|done|confirm|confirmed|ended|open-ended|overrun|from before|suggestions|automatic|added|allowed|running|no budget|cash|my data|flea market|bike|birthday|return|skipped?"
                     r"|invalid regular expression|unterminated|no json)\b", re.I)
ALLOW = re.compile(r"Spielraum|Revolut|Volksbank|CAMT|CSV|Top-Up by \*\d+|Top-Up|Disney|Telekom|ACME|Saturn|Zalando|Spotify|Café|Cash at Sparkasse|Scalable Cash|Hausverwaltung|Allianz|Gasthaus|Anna|REWE|Lidl|Amazon|Sofa|GEHALT|Miete|Kd-Nr|Bestellung|Geburtstagsessen|Wero|Budgets?\b|Demo|Status|Details|Backup|Total|Planen|Ø|Language / Sprache|English")
# a lower-case "budget" is the untranslated English word (German: "Budget")
ENGLISH_CS = re.compile(r"\bbudget\b")
def english_in(txt):
    bad = []
    for line in txt.split('\n'):
        l = ALLOW.sub('', line)
        if ENGLISH.search(l) or ENGLISH_CS.search(l): bad.append(line.strip()[:90])
    return bad
async def german_text(pg, where, sel='#app'):
    """the visible text and the text in the charts (SVG) and tooltips of [sel]"""
    txt = await pg.inner_text(sel)
    txt += '\n' + '\n'.join(await pg.eval_on_selector_all(f'{sel} svg text', 'els => els.map(e => e.textContent)'))
    txt += '\n' + '\n'.join(await pg.eval_on_selector_all(f'{sel} [title]', 'els => els.map(e => e.getAttribute("title"))'))
    bad = english_in(txt)
    check(not bad, f'{where}: no English text' + ('' if not bad else f' — {bad[:6]}'))
    return txt
async def dialog_text(pg, where):
    """the open dialog: text, field labels and the options of its selects"""
    txt = await pg.inner_text('.dialog')
    txt += '\n' + '\n'.join(await pg.eval_on_selector_all('.dialog option', 'els => els.map(e => e.textContent)'))
    bad = english_in(txt)
    check(not bad, f'{where}: no English text' + ('' if not bad else f' — {bad[:6]}'))
    return txt
async def close_dialog(pg):
    await pg.locator('.dialog button', has_text=re.compile('^(Abbrechen|Schließen|Cancel|Close|OK)$')).last.click(); await pg.wait_for_timeout(150)
async def tab(pg, i): await pg.click(f'.nav button[data-tab="{i}"]'); await pg.wait_for_timeout(250)
async def menu(pg, item): await pg.click('#more'); await pg.wait_for_selector('#more-sheet'); await pg.click(f'#more-sheet button:has-text("{item}")')
FAKE_PROMPT = """() => window.dispatchEvent(Object.assign(new Event('beforeinstallprompt', { cancelable: true }), { prompt: async () => {}, userChoice: Promise.resolve({ outcome: 'dismissed' }) }))"""
async def no_overflow(pg, lang):
    """the page is never wider than the phone: all four tabs at 360, 390 and 412 px; the top bar keeps all its buttons"""
    bad = []
    for w in [360, 390, 412]:
        await pg.set_viewport_size({'width': w, 'height': 860})
        for i in range(4):
            await tab(pg, i)
            r = await pg.evaluate("""() => { const m = document.getElementById('main'), b = [...document.querySelectorAll('.topbar button')].map(x => x.getBoundingClientRect())
              return [document.documentElement.scrollWidth, innerWidth, m.scrollWidth, m.clientWidth, Math.max(...b.map(x => x.right)), Math.min(...b.map(x => x.left)), document.getElementById('title').getBoundingClientRect().right] }""")
            if r[0] > r[1] or r[2] > r[3] or r[4] > r[1] or r[6] > r[5]: bad.append(f'{w}px tab {i}: page {r[0]}, main {r[2]}/{r[3]}, buttons up to {r[4]:.0f}')
    check(not bad, f'{lang}: no horizontal overflow at 360/390/412 px on all tabs, all top bar buttons visible' + ('' if not bad else f' — {bad[:4]}'))
    await pg.set_viewport_size({'width': 390, 'height': 860}); await tab(pg, 0)

async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(viewport={'width': 390, 'height': 860}, locale='de-DE')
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
        await pg.evaluate(FAKE_PROMPT)  # the install pill shows on the tabs
        await pg.click('#welcome-start'); await pg.wait_for_selector('#welcome-demo')
        check((await pg.locator('#lang').inner_text()).strip().startswith('DE'), 'language button in the top bar shows DE')
        check(await pg.evaluate('document.documentElement.lang') == 'de', 'html lang is de')
        check('Willkommen bei Spielraum' in await pg.inner_text('#app'), 'welcome screen in German')
        await german_text(pg, 'welcome')
        await pg.click('#welcome-demo'); await pg.wait_for_selector('#hero'); await pg.wait_for_timeout(300)
        check(await pg.locator('.toast').count() == 0, 'the toast “Demodaten werden erstellt …” is gone once the overview shows (it covered the calculation)')
        t = (await pg.inner_text('#app')).lower()
        check('spielraum bis' in t and 'berechnung ·' in t and 'übersicht' in t, 'overview in German')
        check(await pg.locator('#install-pill').count() == 1, 'the install pill is shown')
        await pg.screenshot(path=f'{SHOTS}/de-overview.png')
        txt = await german_text(pg, 'overview')
        check('Fahrrad' in txt and 'Geburtstagsessen: Freunde zahlen zurück' in txt and 'Rücksendung: Zalando' in txt, 'demo data in German (plans)')
        check('heute' in await pg.text_content('#liq-chart'), 'liquidity chart: “heute”')
        check(re.search(r'Demodaten vom \d\d\.\d\d\.\d{4}', txt) is not None, 'demo chip with a German date')
        check(re.search(r'für 1 Tage', txt) is None, 'no “für 1 Tage”')
        await no_overflow(pg, 'German, with the install pill')
        for i, name in [(1, 'recurring'), (2, 'budgets'), (3, 'transactions')]:
            await tab(pg, i)
            await pg.screenshot(path=f'{SHOTS}/de-{name}.png'); await german_text(pg, name)
        await pg.locator('#install-pill .x').click(); await pg.wait_for_timeout(200)
        await no_overflow(pg, 'German, without the install pill')

        print('transactions and the booking pages')
        await tab(pg, 3)
        await pg.fill('#tx-search', 'Flohmarkt'); await pg.wait_for_timeout(300)
        check((await pg.text_content('#tx-summary')).startswith('1 Buchung ·'), f'one match: “1 Buchung · Summe …” ({await pg.text_content("#tx-summary")})')
        check('Bargeld' in await pg.text_content('#tx-list'), 'the cash account is “Bargeld” in the list')
        await pg.locator('#tx-list .row').first.click(); await pg.wait_for_selector('.pagehead')
        txt = await german_text(pg, 'manual booking page')
        check('manuell hinzugefügt' in txt and 'Bargeld' in txt, 'manual booking: type “manuell hinzugefügt”, account “Bargeld”')
        await pg.screenshot(path=f'{SHOTS}/de-booking-manual.png', full_page=True)
        await pg.click('text=＋ Zu einer wiederkehrenden Zahlung hinzufügen…'); await pg.wait_for_selector('#page-search')
        await german_text(pg, 'add to a recurring payment'); await pg.screenshot(path=f'{SHOTS}/de-linkrec.png')
        await pg.click('#back'); await pg.click('#back')
        await pg.fill('#tx-search', 'rewe'); await pg.wait_for_timeout(300)
        await pg.locator('#tx-list .row').first.click(); await pg.wait_for_selector('.pagehead')
        txt = await german_text(pg, 'booking page'); await pg.screenshot(path=f'{SHOTS}/de-booking.png', full_page=True)
        check('Standard · zum Ändern tippen' in txt, 'booking page: where “In the Spielraum” comes from, in German')
        # an invalid text rule: a German message, not the browser's
        await pg.locator('.row.click', has_text='Kategorie ·').first.click(); await pg.wait_for_selector('.dialog .items')
        await pg.locator('.dialog .items button', has_text='Lebensmittel').first.click(); await pg.wait_for_selector('.dialog .items')
        await pg.locator('.dialog .items button', has_text='Textregel').click(); await pg.wait_for_selector('#pattern-input')
        await pg.fill('#pattern-input', 'rewe(('); await pg.wait_for_timeout(200)
        pv = await pg.text_content('#pattern-preview')
        check(pv.startswith('Ungültiges Muster') and not english_in(pv), f'invalid pattern: German message only ({pv})')
        await close_dialog(pg)
        await pg.click('#back'); await pg.fill('#tx-search', '')
        await tab(pg, 1); await pg.click('.row:has-text("Hausverwaltung") .row.click'); await pg.wait_for_selector('.pagehead')
        txt = await german_text(pg, 'recurring page'); await pg.screenshot(path=f'{SHOTS}/de-recpage.png', full_page=True)
        check('bestätigt' in txt and 'unbefristet' in txt, 'recurring page: “bestätigt”, “unbefristet”')
        await pg.click('#back')
        await tab(pg, 2); await pg.click('#budget-groceries'); await pg.wait_for_selector('#budget-change')
        await german_text(pg, 'budget page'); await pg.screenshot(path=f'{SHOTS}/de-budgetpage.png', full_page=True)
        bars = await pg.eval_on_selector_all('svg.chart text', 'els => els.map(e => e.textContent)')
        check('jetzt' in bars and not any(re.search(r'\d€', x) for x in bars), f'bar chart: “jetzt”, a space before € ({bars[-4:]})')
        await pg.click('#back')
        await tab(pg, 0); await pg.click('text=Prognose für 6 Monate'); await pg.wait_for_selector('.pagehead')
        txt = await german_text(pg, 'liquidity page'); await pg.screenshot(path=f'{SHOTS}/de-liquidity.png', full_page=True)
        check(re.search(r'(Januar|Februar|März|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember) 20\d\d', txt) is not None, 'month ends with German month names')
        await pg.click('#back')
        await pg.locator('#plans .row', has_text='Fahrrad').click(); await pg.wait_for_selector('.pagehead')
        txt = await german_text(pg, 'plan page (saving up)'); await pg.screenshot(path=f'{SHOTS}/de-plan.png', full_page=True)
        await pg.click('text=Buchung zuordnen…'); await pg.wait_for_selector('#page-search')
        txt = await german_text(pg, 'match a booking'); await pg.screenshot(path=f'{SHOTS}/de-planmatch.png')
        check('Vorschläge: Ausgaben um' in txt, 'match page: the hint is German')
        await pg.click('#back'); await pg.click('#back')

        print('dialogs and the menu')
        await pg.click('#add'); await pg.wait_for_selector('.dialog'); d = await dialog_text(pg, 'plan dialog')
        check('Zahlung planen' in d and 'Fällig am' in d and 'Lebensmittel & Drogerie' in d and 'Abbrechen' in d and 'Speichern' in d, 'plan dialog in German (date label, category names)')
        await pg.screenshot(path=f'{SHOTS}/de-planform.png'); await close_dialog(pg)
        await tab(pg, 1); await pg.click('#add'); await pg.wait_for_selector('.dialog .items'); await pg.locator('.dialog .items button').nth(1).click(); await pg.wait_for_selector('.dialog [data-k="acc"]')
        d = await dialog_text(pg, 'recurring payment without a booking')
        accs = await pg.eval_on_selector_all('.dialog [data-k="acc"] option', 'els => els.map(e => e.textContent)')
        kinds = await pg.eval_on_selector_all('.dialog [data-k="kind"] option', 'els => els.map(e => e.textContent)')
        check(accs.count('Bargeld') == 1 and 'Cash' not in accs, f'account choice: “Bargeld” once ({accs})')
        check(kinds == ['Ausgabe', 'Einnahme'], f'kind: Ausgabe / Einnahme ({kinds})')
        await pg.screenshot(path=f'{SHOTS}/de-recform.png'); await close_dialog(pg); await tab(pg, 0)
        await menu(pg, 'Konten & Kontostände'); await pg.wait_for_selector('.dialog .items'); d = await dialog_text(pg, 'accounts')
        check('Bargeld' in d and '?' not in d, 'accounts: “Bargeld”, no “?-Daten” for the cash account')
        await pg.screenshot(path=f'{SHOTS}/de-accounts.png'); await close_dialog(pg)
        await pg.click('#title'); await pg.wait_for_selector('.dialog .items'); d = await dialog_text(pg, 'profiles')
        check('Eigene Daten' in d and 'Demo (' not in d, 'profiles: “Eigene Daten”, no “Demo (Testdaten)”')
        await close_dialog(pg)
        await menu(pg, 'Daten sichern'); await pg.wait_for_selector('.dialog [data-k="a"]')
        await pg.fill('.dialog [data-k="a"]', 'secret1'); await pg.fill('.dialog [data-k="b"]', 'secret1'); await pg.click('#dlg-ok'); await pg.wait_for_selector('#backup-now')
        d = await dialog_text(pg, 'backup'); check('Speichert alle Daten' in d, 'backup dialog text in German')
        await pg.screenshot(path=f'{SHOTS}/de-backup.png'); await close_dialog(pg)
        await menu(pg, 'Installation / Info'); await pg.wait_for_selector('.dialog'); d = await dialog_text(pg, 'about')
        check(re.search(r'\d\.\d MB', d) is None, 'about: numbers with a decimal comma')
        await close_dialog(pg)
        await pg.click('#more'); await pg.wait_for_selector('#more-sheet')
        menu_txt = await pg.inner_text('#more-sheet'); check('Daten sichern' in menu_txt and 'Language / Sprache' in menu_txt and 'EINSTELLUNGEN' in menu_txt.upper(), 'grouped menu in German with the language item')
        # help centre: every topic in German, with a button to the matching screen
        await pg.click('#more-sheet button:has-text("Hilfethemen")'); await pg.wait_for_selector('.help-list')
        await german_text(pg, 'help topics')
        for hid in ['spielraum', 'import', 'recurring', 'budgets', 'plan', 'reserve', 'transactions', 'data', 'links']:
            await pg.click(f'#help-{hid}'); await pg.wait_for_selector('.help-body')
            await german_text(pg, f'help topic {hid}')
            check(await pg.locator('#help-go').count() == 1, f'help topic {hid}: button to the screen')
            await pg.click('#back'); await pg.wait_for_selector('.help-list')
        await pg.click('#back')
        # ⓘ at the calculation: short answer, “Mehr …” opens the topic
        await pg.click('.section .helpdot'); await pg.wait_for_selector('#helpdot-more')
        await pg.click('#helpdot-more'); await pg.wait_for_selector('.help-body')
        check('Was ist der Spielraum?' in await pg.inner_text('.pagehead'), 'ⓘ opens the matching help topic')
        await pg.click('#back')
        await pg.click('#more'); await pg.wait_for_selector('#more-sheet')
        await pg.click('#more-sheet button:has-text("Zurückgelegt & Defizit")'); await pg.wait_for_selector('#reserve-total')
        await german_text(pg, 'reserve page'); await pg.click('text=Ergebnis dieses Jahres & Defizit'); await pg.wait_for_selector('#deficit-summary')
        txt = await german_text(pg, 'deficit page'); await pg.screenshot(path=f'{SHOTS}/de-deficit.png', full_page=True)
        check('läuft' in txt, 'deficit page: the running cycle is marked “läuft”')
        await pg.click('#back'); await pg.click('#back')

        print('desktop: the forecast chart')
        await pg.set_viewport_size({'width': 1280, 'height': 900})
        await pg.click('text=Prognose für 6 Monate'); await pg.wait_for_selector('.pagehead')
        boxes = [x for x in [await t.bounding_box() for t in await pg.locator('.marker text').all()] if x]
        overlap = [(a, c) for i, a in enumerate(boxes) for c in boxes[i + 1:] if a['x'] < c['x'] + c['width'] and c['x'] < a['x'] + a['width'] and a['y'] < c['y'] + c['height'] and c['y'] < a['y'] + a['height']]
        check(boxes and not overlap, f'marker labels do not overlap ({len(boxes)} labels)')
        await pg.screenshot(path=f'{SHOTS}/de-liquidity-desktop.png', full_page=True)
        await pg.click('#back'); await pg.set_viewport_size({'width': 390, 'height': 860})

        # switch to English and back to automatic
        await pg.click('#lang'); await pg.wait_for_selector('.dialog .items')
        await pg.click('.dialog .items button:has-text("English")'); await pg.wait_for_timeout(400)
        check('how it is calculated' in (await pg.inner_text('#app')).lower(), 'switched to English (stays after the reload)')
        await pg.reload(); await pg.wait_for_selector('#hero')
        check('how it is calculated' in (await pg.inner_text('#app')).lower(), 'English is remembered')
        await no_overflow(pg, 'English')
        await menu(pg, 'Language / Sprache'); await pg.wait_for_selector('.dialog .items')
        await pg.click('.dialog .items button:has-text("Automatic")'); await pg.wait_for_timeout(400)
        check('berechnung ·' in (await pg.inner_text('#app')).lower(), 'automatic follows the browser again (German)')
        check(not errs, f'no errors {errs}')
        await b.close()
    print('FAILED' if fails else 'ALL OK', fails); sys.exit(1 if fails else 0)
asyncio.run(main())
