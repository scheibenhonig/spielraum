"""Browser tests (Playwright / Chromium) for the Spielraum PWA. Usage: python e2e/run.py [url]"""
import asyncio, re, sys, os, json
from playwright.async_api import async_playwright

URL = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:4173/') + '?today=2026-10-18'
SHOTS = os.environ.get('SHOTS', '/tmp/shots')
os.makedirs(SHOTS, exist_ok=True)
fails = []
def check(cond, msg):
    if not cond:
        fails.append(msg); print('  FAIL:', msg)
    else:
        print('  ok:', msg)

def euro(s):
    """'−1.230,18 €' → cents"""
    s = s.replace(' ', ' ').replace('−', '-').replace('+', '').replace('€', '').replace('.', '').replace(',', '.').strip()
    return round(float(s) * 100)

async def amount(pg):
    return euro(await pg.text_content('#ring-amount'))

async def fill_form(pg, vals):
    for k, v in vals.items():
        loc = pg.locator(f'.dialog [data-k="{k}"]')
        t = await loc.get_attribute('type')
        tag = await loc.evaluate('e => e.tagName')
        if tag == 'SELECT': await loc.select_option(v)
        elif t == 'checkbox':
            if (await loc.is_checked()) != bool(v): await loc.click()
        else: await loc.fill(str(v))

async def ok(pg): await pg.click('#dlg-ok'); await pg.wait_for_timeout(250)

async def tab(pg, i): await pg.click(f'.nav button[data-tab="{i}"]'); await pg.wait_for_timeout(200)

async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(viewport={'width': 412, 'height': 860}, device_scale_factor=1, locale='en-US', accept_downloads=True)
        pg = await ctx.new_page()
        errs = []
        pg.on('pageerror', lambda e: errs.append('PAGEERROR ' + str(e)))
        pg.on('console', lambda m: errs.append('CONSOLE ' + m.text) if m.type == 'error' else None)
        await pg.goto(URL); await pg.click('#welcome-start')
        await pg.wait_for_selector('#welcome-demo')
        print('welcome screen')
        check(await pg.locator('#welcome-import').count() == 1, 'welcome offers import')
        await pg.click('#welcome-demo')
        await pg.wait_for_selector('#hero', timeout=30000)
        await pg.wait_for_timeout(400)
        print('overview (demo data of 2026-10-18)')
        free0 = await amount(pg)
        check(await pg.text_content('#title') == 'Spielraum · Demo', f'profile name in the title ({free0})')
        await pg.screenshot(path=f'{SHOTS}/mobile-overview.png')
        check('Hausverwaltung' in await pg.text_content('#dues'), 'fixed costs list shows the rent')
        check(await pg.locator('#liq-chart').count() == 1, 'liquidity chart is drawn')

        print('recurring tab: confirm suggestions')
        await tab(pg, 1)
        await pg.wait_for_timeout(200)
        n_conf_before = await pg.locator('.chip.ok').count()
        await pg.screenshot(path=f'{SHOTS}/mobile-recurring.png')
        if n_conf_before:
            await pg.locator('.chip.ok').first.click(); await pg.wait_for_timeout(600)
            check(await pg.locator('.chip.ok').count() == n_conf_before - 1, 'confirming a suggestion removes its ✓ button')
        await pg.click('.row:has-text("Hausverwaltung") .row.click'); await pg.wait_for_selector('.pagehead')
        check('monthly' in await pg.text_content('.col'), 'recurring page opens (rent is monthly)')
        await pg.screenshot(path=f'{SHOTS}/mobile-recpage.png')
        await pg.click('#back'); await pg.wait_for_timeout(200)

        print('budgets tab: set a budget with the dialog')
        await tab(pg, 2)
        await pg.click('#add'); await pg.wait_for_selector('.dialog')
        await pg.locator('.dialog .items button', has_text='Leisure').click()
        await pg.wait_for_selector('#budget-amount')
        await pg.fill('#budget-amount', '75'); await ok(pg)
        check(await pg.locator('#budget-leisure').count() == 1, 'budget card for Leisure appears')
        await pg.screenshot(path=f'{SHOTS}/mobile-budgets.png')
        await pg.click('#budget-leisure'); await pg.wait_for_selector('#budget-change')
        await pg.screenshot(path=f'{SHOTS}/mobile-budgetpage.png')
        await pg.click('#back')

        print('transactions: search, filter, booking page, category rule')
        await tab(pg, 3)
        await pg.fill('#tx-search', 'rewe'); await pg.wait_for_timeout(300)
        summary = await pg.text_content('#tx-summary')
        n = int(re.match(r'(\d+) bookings', summary).group(1))
        check(n >= 20, f'search "rewe" finds the grocery bookings ({summary})')
        await pg.screenshot(path=f'{SHOTS}/mobile-transactions.png')
        await pg.locator('#tx-list .row').first.click(); await pg.wait_for_selector('.pagehead')
        check('Groceries' in await pg.text_content('.col'), 'booking page shows the category')
        await pg.screenshot(path=f'{SHOTS}/mobile-booking.png')
        await pg.click('#back')
        await pg.fill('#tx-search', '')

        print('manual booking (cash)')
        await pg.click('#add'); await pg.wait_for_selector('.dialog')
        await fill_form(pg, {'who': 'Bakery', 'amount': '12,50', 'kind': 'out', 'date': '2026-10-17', 'cat': 'dining'}); await ok(pg)
        await pg.fill('#tx-search', 'bakery'); await pg.wait_for_timeout(300)
        check('1 booking ·' in await pg.text_content('#tx-summary'), 'manual booking is in the list (singular: 1 booking)')
        await pg.fill('#tx-search', '')

        print('persistence: reload keeps the data (IndexedDB)')
        await pg.reload(); await pg.wait_for_selector('#hero', timeout=30000)
        check(await pg.text_content('#title') == 'Spielraum · Demo', 'profile and data survive a reload')

        print('backup and restore (AES-256 zip with the Android SQLite database)')
        await pg.click('#more'); await pg.click('#more-sheet button:has-text("Back up data")')
        await pg.wait_for_selector('.dialog')
        await fill_form(pg, {'a': 'secret1', 'b': 'secret1'}); await ok(pg)
        await pg.wait_for_selector('#backup-now')
        async with pg.expect_download() as dl:
            await pg.click('#backup-now')
        d = await dl.value
        path = f'/tmp/{d.suggested_filename}'
        await d.save_as(path)
        data = open(path, 'rb').read()
        check(data[:2] == b'PK' and (data[6] & 1) == 1, f'backup is an encrypted zip ({len(data)} bytes)')
        # wipe all data, then restore from the file
        await pg.click('#more'); await pg.click('#more-sheet button:has-text("Delete all data")')
        await pg.click('#dlg-ok'); await pg.wait_for_timeout(600)
        check(await pg.locator('#welcome-import').count() == 1, 'after "Delete all data" the welcome screen is back')
        # the saved backup password is kept by "Delete all data": the restore needs no question
        async with pg.expect_file_chooser() as fc:
            await pg.click('text=Restore a backup')
        await (await fc.value).set_files(path)
        await pg.wait_for_selector('.dialog:has-text("Restore backup?")'); await ok(pg)
        await pg.wait_for_selector('.dialog:has-text("Set a PIN for this device now?")', timeout=30000); await pg.click('.dialog >> text=Not now')
        await pg.wait_for_selector('#hero', timeout=30000)
        check(await pg.text_content('#title') == 'Spielraum · Demo', 'restore from the backup brings the demo profile data back')
        free1 = await amount(pg)
        check(free1 > 0, f'Spielraum after the restore: {free1}')
        # a different password on this device: the backup asks for its own (first wrong, then right)
        await pg.click('#more'); await pg.click('#more-sheet button:has-text("Back up data")')
        await pg.wait_for_selector('.dialog'); await pg.click('.dialog >> text=Change password'); await pg.wait_for_selector('.dialog')
        await fill_form(pg, {'a': 'other999', 'b': 'other999'}); await ok(pg)
        await pg.wait_for_timeout(300)
        async with pg.expect_file_chooser() as fc:
            await pg.click('#more'); await pg.click('#more-sheet button:has-text("Restore backup")')
        await (await fc.value).set_files(path)
        await pg.wait_for_selector('.dialog'); await fill_form(pg, {'pw': 'wrong'}); await ok(pg)
        await pg.wait_for_selector('.dialog:has-text("Wrong password")'); await ok(pg)
        async with pg.expect_file_chooser() as fc:
            await pg.click('#more'); await pg.click('#more-sheet button:has-text("Restore backup")')
        await (await fc.value).set_files(path)
        await pg.wait_for_selector('.dialog'); await fill_form(pg, {'pw': 'secret1'}); await ok(pg)
        await pg.wait_for_selector('.dialog:has-text("Restore backup?")'); await ok(pg)
        await pg.wait_for_selector('.dialog:has-text("Set a PIN for this device now?")', timeout=30000); await pg.click('.dialog >> text=Not now')
        await pg.wait_for_selector('#hero', timeout=30000)
        check(await amount(pg) == free1, 'the second restore gives the same Spielraum')

        print('errors in the console:', errs)
        check(not errs, 'no console errors')
        await b.close()
    print('\nFAILED' if fails else '\nALL OK', fails)
    sys.exit(1 if fails else 0)

asyncio.run(main())
