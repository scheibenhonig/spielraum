"""Browser tests for pots (1.11): a gift put into a pot, money taken out, and making up the year's deficit."""
import asyncio, re, sys, os
from playwright.async_api import async_playwright
sys.path.insert(0, os.path.dirname(__file__))

URL = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:4173/') + '?today=2026-10-18'
SHOTS = os.environ.get('SHOTS', '/tmp/shots'); os.makedirs(SHOTS, exist_ok=True)
fails = []
def check(cond, msg):
    if not cond: fails.append(msg); print('  FAIL:', msg)
    else: print('  ok:', msg)
def euro(s):
    s = s.replace(' ', ' ').replace('−', '-').replace('+', '').replace('€', '').replace('.', '').replace(',', '.').strip()
    return round(float(s) * 100)
async def amount(pg): return euro(await pg.text_content('#ring-amount'))
async def fill_form(pg, vals):
    for k, v in vals.items():
        loc = pg.locator(f'.dialog [data-k="{k}"]'); t = await loc.get_attribute('type'); tag = await loc.evaluate('e => e.tagName')
        if tag == 'SELECT': await loc.select_option(v)
        elif t == 'checkbox':
            if (await loc.is_checked()) != bool(v): await loc.click()
        else: await loc.fill(str(v))
async def ok(pg): await pg.click('#dlg-ok'); await pg.wait_for_timeout(300)
async def tab(pg, i): await pg.click(f'.nav button[data-tab="{i}"]'); await pg.wait_for_timeout(250)

async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(viewport={'width': 412, 'height': 860}, device_scale_factor=1, locale='en-US')
        pg = await ctx.new_page(); errs = []
        pg.on('pageerror', lambda e: errs.append('PAGEERROR ' + str(e))); pg.on('console', lambda m: errs.append('CONSOLE ' + m.text) if m.type == 'error' else None)
        await pg.goto(URL); await pg.click('#welcome-start'); await pg.click('#welcome-demo'); await pg.wait_for_selector('#hero'); await pg.wait_for_timeout(500)
        free0 = await amount(pg)
        print('gift of 1.000 € arrives (test data)')
        await tab(pg, 3); await pg.click('#add'); await pg.wait_for_selector('.dialog')
        await fill_form(pg, {'who': 'Oma Schenkung', 'amount': '1000', 'kind': 'in', 'date': '2026-10-17', 'acc': 'manual:cash'}); await ok(pg)
        await tab(pg, 0); await pg.wait_for_timeout(300)
        free1 = await amount(pg)
        check(free1 == free0 + 100000, f'without planning the gift raises the Spielraum by 1.000 € ({free0} → {free1})')
        todo = await pg.text_content('#todo')
        check('came in: plan it' in todo, 'to-do chip offers to plan the money')
        await pg.screenshot(path=f'{SHOTS}/feat-1-gift-raises.png')
        await pg.click('#todo .todo:has-text("plan it")'); await pg.wait_for_selector('.dialog')
        check('Into which pot?' in await pg.text_content('.dialog h3'), 'the chip asks into which pot')
        await pg.screenshot(path=f'{SHOTS}/feat-2-pot-choice.png')
        await pg.click('.dialog .items button:has-text("Holiday")'); await pg.wait_for_selector('.dialog [data-k="a"]')
        check(await pg.input_value('.dialog [data-k="a"]') in ('1000', '1000,00', '1.000,00'), 'the whole gift is offered')
        await ok(pg); await pg.wait_for_timeout(500)
        free2 = await amount(pg)
        check(free2 == free0, f'put into a pot: the Spielraum is back to where it was ({free2})')
        check('plan it' not in await pg.text_content('#todo'), 'the to-do chip is gone')

        print('pot page: take a part out into this cycle')
        await tab(pg, 4); await pg.click('[id^="pot-"]:has-text("Holiday")'); await pg.wait_for_selector('.pagehead')
        txt = await pg.inner_text('#app')
        check('Oma Schenkung' in txt and '1.000,00' in txt, 'the pot page lists the gift that was put in')
        await pg.screenshot(path=f'{SHOTS}/feat-3-pot-page.png', full_page=True)
        await pg.click('text=Take money out'); await pg.wait_for_selector('.dialog [data-k="a"]')
        await fill_form(pg, {'a': '250'}); await ok(pg)
        await pg.click('#back'); await tab(pg, 0); await pg.wait_for_timeout(300)
        free3 = await amount(pg)
        check(free3 == free0 + 25000, f'taking 250 € out raises the Spielraum by 250 € ({free3})')
        check('From pots' in await pg.inner_text('#calc'), 'the calculation shows the line “From pots”')

        print('a big one-off expense makes a deficit year')
        await tab(pg, 3); await pg.click('#add'); await pg.wait_for_selector('.dialog')
        await fill_form(pg, {'who': 'Car repair', 'amount': '12000', 'kind': 'out', 'date': '2026-09-10', 'acc': 'manual:cash', 'cat': 'car'}); await ok(pg)
        await tab(pg, 0); await pg.wait_for_timeout(300)
        free4 = await amount(pg)
        check(free4 == free3, 'an expense of the past cycle does not change this cycle')
        print('deficit page')
        await pg.click('#more'); await pg.click('#more-sheet button:has-text("Result this year & deficit")'); await pg.wait_for_selector('#deficit-summary')
        check('deficit of' in await pg.text_content('#deficit-summary'), 'the year shows a deficit')
        total = await pg.text_content('#deficit-total')
        print('   result this year:', total)
        check(await pg.locator('#net-chart').count() == 1, 'result chart is drawn')
        rows = await pg.locator('#deficit-table .row').count()
        check(rows >= 4, f'table lists the cycles ({rows} rows)')
        check(euro(total) < 0, f'cumulative result is negative ({total})')
        ideas = await pg.locator('#saving-ideas .row .chip').count()
        check(ideas >= 1, f'saving ideas are offered ({ideas})')
        await pg.screenshot(path=f'{SHOTS}/feat-4-deficit.png', full_page=True)
        # make it up with a pot: the wizard starts at "by when?" with a date in 1 cycle
        await pg.click('#deficit-plan'); await pg.wait_for_selector('#wiz-result')
        await pg.click('#dlg-ok'); await pg.wait_for_timeout(200); await pg.click('#dlg-ok'); await pg.wait_for_timeout(500)
        await pg.goto(URL); await pg.wait_for_selector('#hero'); await pg.wait_for_timeout(500)
        free5 = await amount(pg)
        calc = await pg.inner_text('#calc')
        check(free5 < free4 and 'Deposits into pots' in calc, f'the deposit of the deficit pot lowers the Spielraum ({free4} → {free5})')
        await tab(pg, 4)
        check('deficit · made up by' in await pg.inner_text('#app'), 'the pots tab lists the deficit pot')
        await pg.screenshot(path=f'{SHOTS}/feat-5-deficit-pot.png', full_page=True)

        print('errors in the console:', errs)
        check(not errs, 'no console errors')
        await b.close()
    print('\nFAILED' if fails else '\nALL OK', fails); sys.exit(1 if fails else 0)
async def guarded():
    try: await main()
    except SystemExit: raise
    except Exception as e:
        print('EXCEPTION', repr(e)[:300]); raise
asyncio.run(guarded())
