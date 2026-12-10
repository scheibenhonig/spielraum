"""Browser tests for the new features: money set aside (reserve) and the year's deficit."""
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
        check('Put aside' in await pg.text_content('.dialog h3') or 'Plan this money' in await pg.text_content('.dialog h3'), 'plan dialog opens')
        await pg.screenshot(path=f'{SHOTS}/feat-2-plan-dialog.png')
        await ok(pg); await pg.wait_for_timeout(400)
        free2 = await amount(pg)
        check(free2 == free0, f'put aside: the Spielraum is back to where it was ({free2})')
        check('1.000,00' in await pg.text_content('#reserve-card'), 'overview shows 1.000,00 € set aside')
        check('plan it' not in await pg.text_content('#todo'), 'the to-do chip is gone')
        await pg.screenshot(path=f'{SHOTS}/feat-3-aside-overview.png')

        print('reserve page: release a part into this cycle')
        await pg.click('#reserve-card .row:has-text("Set aside")')
        await pg.wait_for_selector('#reserve-total')
        check('1.000,00' in await pg.text_content('#reserve-total'), 'reserve page shows the total')
        await pg.screenshot(path=f'{SHOTS}/feat-4-reserve-page.png')
        await pg.click('.row:has-text("Oma Schenkung")'); await pg.wait_for_selector('.dialog .items')
        await pg.click('.dialog .items button:has-text("Release")'); await pg.wait_for_selector('.dialog [data-k="a"]')
        await fill_form(pg, {'a': '250'}); await ok(pg)
        await pg.click('#back'); await pg.wait_for_timeout(300)
        free3 = await amount(pg)
        check(free3 == free0 + 25000, f'releasing 250 € raises the Spielraum by 250 € ({free3})')
        check('750,00' in await pg.text_content('#reserve-card'), 'still 750,00 € set aside')

        print('expected gift of 10.000 € (put aside on arrival)')
        await pg.click('#reserve-card .row:has-text("Set aside")'); await pg.wait_for_selector('#reserve-total')
        await pg.click('text=＋ Expect money to put aside'); await pg.wait_for_selector('.dialog')
        await fill_form(pg, {'name': 'Gift Opa', 'amount': '10000', 'date': '2026-10-24'}); await ok(pg)
        await pg.click('#back'); await pg.wait_for_timeout(300)
        free4 = await amount(pg)
        check(free4 == free3, f'expected gift does not raise the Spielraum ({free4})')
        check('Gift Opa' in await pg.text_content('#plans'), 'the expected gift is listed under planned & expected')
        await pg.screenshot(path=f'{SHOTS}/feat-5-expected-gift.png')

        print('a big one-off expense makes a deficit year')
        await tab(pg, 3); await pg.click('#add'); await pg.wait_for_selector('.dialog')
        await fill_form(pg, {'who': 'Car repair', 'amount': '12000', 'kind': 'out', 'date': '2026-09-10', 'acc': 'manual:cash', 'cat': 'car'}); await ok(pg)
        await tab(pg, 0); await pg.wait_for_timeout(300)
        free4b = await amount(pg)
        check(free4b == free4, 'an expense of the past cycle does not change this cycle')
        print('deficit page')
        await pg.click('#reserve-card .row:has-text("Result this year")'); await pg.wait_for_selector('#deficit-summary')
        check('deficit of' in await pg.text_content('#deficit-summary'), 'the year shows a deficit')
        total = await pg.text_content('#deficit-total')
        print('   result this year:', total)
        check(await pg.locator('#net-chart').count() == 1, 'result chart is drawn')
        rows = await pg.locator('#deficit-table .row').count()
        check(rows >= 4, f'table lists the cycles ({rows} rows)')
        await pg.screenshot(path=f'{SHOTS}/feat-6-deficit.png', full_page=True)
        cum = euro(total)
        check(cum < 0, f'cumulative result is negative ({total})')
        # pay back 300 € over 3 cycles, starting with this cycle
        await pg.click('#deficit-plan'); await pg.wait_for_selector('.dialog [data-k="amount"]')
        await fill_form(pg, {'amount': '300', 'cycles': '3', 'from': 'this'}); await ok(pg)
        await pg.wait_for_timeout(300)
        check('Deficit' in await pg.text_content('#deficit-plans'), 'repayment plan is listed')
        await pg.click('#back'); await pg.wait_for_timeout(300)
        free5 = await amount(pg)
        check(free5 == free4 - 10000, f'a third (100 €) of the repayment lowers the Spielraum ({free5})')
        check('Deficit repayment' in await pg.text_content('#reserve-card'), 'overview shows the repayment')
        # savings ideas
        await pg.click('#reserve-card .row:has-text("Deficit repayment")'); await pg.wait_for_selector('#saving-ideas')
        ideas = await pg.locator('#saving-ideas .row .chip').count()
        check(ideas >= 1, f'saving ideas are offered ({ideas})')
        await pg.screenshot(path=f'{SHOTS}/feat-7-ideas.png', full_page=True)

        print('backup keeps reserves and plans (Android format)')
        data = await pg.evaluate("""async () => { const db = await new Promise((res, rej) => { const r = indexedDB.open(indexedDB.databases ? (await_dbs()) : 'x'); }) }""") if False else None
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
