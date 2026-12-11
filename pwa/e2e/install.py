"""Browser test: the floating "Install as app" pill (Chrome's install prompt faked, iPhone, installed app, ✕ for 30 days).
Usage: python e2e/install.py [url]"""
import asyncio, sys, os
from playwright.async_api import async_playwright
URL = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:4173/') + '?today=2026-10-18'
SHOTS = os.environ.get('SHOTS', '/tmp/shots'); os.makedirs(SHOTS, exist_ok=True)
fails = []
def check(c, m):
    print('  ok:' if c else '  FAIL:', m)
    if not c: fails.append(m)

# headless Chromium never fires beforeinstallprompt by itself: a fake one, counting prompt() calls
FAKE_PROMPT = """outcome => { window.__prompted = 0
  window.dispatchEvent(Object.assign(new Event('beforeinstallprompt', { cancelable: true }),
    { prompt: async () => { window.__prompted++ }, userChoice: Promise.resolve({ outcome }) })) }"""
# the installed app: display-mode standalone
STANDALONE = """(() => { const mm = window.matchMedia.bind(window)
  window.matchMedia = q => /display-mode:\\s*standalone/.test(q)
    ? { matches: true, media: q, onchange: null, addEventListener() {}, removeEventListener() {}, addListener() {}, removeListener() {}, dispatchEvent() { return false } }
    : mm(q) })()"""
IPHONE = 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1'
PILL = '#install-pill'
MOBILE = {'viewport': {'width': 412, 'height': 860}}
DESKTOP = {'viewport': {'width': 1280, 'height': 900}}

async def start(b, errs, demo=True, prompt='accepted', **kw):
    """a fresh browser profile: welcome screen → app (with demo data); the install prompt arrives on the welcome screen"""
    ctx = await b.new_context(**{'locale': 'en-US', **MOBILE, **kw})
    pg = await ctx.new_page()
    pg.on('pageerror', lambda e: errs.append(str(e))); pg.on('console', lambda m: errs.append(m.text) if m.type == 'error' else None)
    await pg.goto(URL); await pg.wait_for_selector('#welcome')
    if prompt: await pg.evaluate(FAKE_PROMPT, prompt)
    await pg.wait_for_timeout(200)
    check(await pg.locator(PILL).count() == 0, 'no pill on the welcome screen')
    await pg.click('#welcome-start'); await pg.wait_for_selector('#welcome-demo')
    if demo:
        await pg.click('#welcome-demo'); await pg.wait_for_selector('#hero', timeout=30000)
        if await pg.locator('.toast').count():
            t, pl = await pg.locator('.toast').bounding_box(), await pg.locator(PILL).bounding_box() if await shown(pg) else None
            check(not pl or t['y'] + t['height'] <= pl['y'] or t['x'] >= pl['x'] + pl['width'] or t['x'] + t['width'] <= pl['x'], f'the toast does not cover the pill (toast {t}, pill {pl})')
            await pg.wait_for_selector('.toast', state='detached', timeout=8000)
    await pg.wait_for_timeout(500)
    return ctx, pg

async def shown(pg): return await pg.locator(PILL).count() == 1

async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch(); errs = []

        print('Chrome / Edge / Android: the install prompt (English, mobile)')
        ctx, pg = await start(b, errs)
        check(await shown(pg), 'the pill shows in the app (the prompt was kept from the welcome screen)')
        check('📲' in await pg.inner_text('#install-go') and 'Install as app' in await pg.inner_text('#install-go'), 'pill text: 📲 Install as app')
        pill = await pg.locator(PILL).bounding_box(); nav = await pg.locator('.nav').bounding_box()
        check(pill['y'] + pill['height'] <= nav['y'] - 6, f'the pill floats above the tab bar (pill bottom {pill["y"] + pill["height"]:.0f}, nav top {nav["y"]:.0f})')
        check(412 - (pill['x'] + pill['width']) <= 16, f'… at the right edge ({pill["x"] + pill["width"]:.0f} of 412)')
        bg = await pg.eval_on_selector(PILL, 'e => getComputedStyle(e).backgroundColor')
        check(bg == 'rgb(37, 99, 235)', f'accent background ({bg})')
        await pg.screenshot(path=f'{SHOTS}/install-mobile-light.png')
        # the last rows can be scrolled above the pill
        for t in range(4):
            await pg.click(f'.nav button[data-tab="{t}"]'); await pg.wait_for_timeout(250)
            await pg.eval_on_selector('#main', 'e => e.scrollTo(0, e.scrollHeight)'); await pg.wait_for_timeout(150)
            last = await pg.evaluate("""() => { const c = document.querySelector('#main .col'); const k = [...c.querySelectorAll('.card, .row, .btn, .section')].filter(e => e.offsetParent); return k.length ? k[k.length - 1].getBoundingClientRect().bottom : 0 }""")
            top = (await pg.locator(PILL).bounding_box())['y']
            check(last <= top, f'tab {t}: scrolled to the end, the last row ({last:.0f}) is above the pill ({top:.0f})')
            if t == 3: await pg.screenshot(path=f'{SHOTS}/install-mobile-scrolled.png')
        await pg.click('.nav button[data-tab="0"]'); await pg.wait_for_timeout(200)
        await pg.click('.section .helpdot'); await pg.wait_for_selector('.dialog')
        z = await pg.evaluate(f"""() => {{ const r = document.querySelector('{PILL}').getBoundingClientRect(); return document.elementFromPoint(r.x + 20, r.y + r.height / 2).closest('{PILL}') === null }}""")
        check(z, 'an open dialog covers the pill'); await pg.click('.dialog .btns button:has-text("Close")')
        await pg.click('text=Forecast for 6 months'); await pg.wait_for_selector('.pagehead')
        check(not await shown(pg), 'no pill on a page (forecast)')
        await pg.click('#back'); await pg.wait_for_timeout(200)
        check(await shown(pg), 'back on the tabs: the pill is there again')
        await pg.click('#install-go'); await pg.wait_for_timeout(400)
        check(await pg.evaluate('window.__prompted') == 1, 'tapping the pill shows the browser\'s install prompt')
        check(not await shown(pg), 'accepted: the pill is gone')
        check(await pg.locator('.shell.with-pill').count() == 0, '… and so is the extra space under the list')
        await ctx.close()

        print('the user dismisses the browser\'s prompt')
        ctx, pg = await start(b, errs, demo=False, prompt='dismissed')
        check(await shown(pg), 'pill on the empty overview')
        await pg.click('#install-go'); await pg.wait_for_timeout(300)
        check(await pg.evaluate('window.__prompted') == 1 and not await shown(pg), 'prompt shown once, pill gone (the event cannot be used twice)')
        await pg.evaluate(FAKE_PROMPT, 'accepted'); await pg.wait_for_timeout(200)
        check(await shown(pg), 'a new install prompt from the browser brings it back')
        await pg.evaluate("window.dispatchEvent(new Event('appinstalled'))"); await pg.wait_for_timeout(200)
        check(not await shown(pg), 'appinstalled hides it')
        await ctx.close()

        print('German, ✕ hides it for 30 days')
        ctx, pg = await start(b, errs, locale='de-DE')
        check('Als App installieren' in await pg.inner_text('#install-go'), 'German: Als App installieren')
        check(await pg.get_attribute('#install-hide', 'aria-label') == '30 Tage lang ausblenden', 'German label of ✕')
        await pg.screenshot(path=f'{SHOTS}/install-mobile-de.png')
        await pg.click('#install-hide'); await pg.wait_for_timeout(300)
        check(not await shown(pg), '✕ hides the pill')
        check(await pg.evaluate('window.__prompted') == 0, '✕ does not open the prompt')
        await pg.reload(); await pg.wait_for_selector('#hero', timeout=30000); await pg.evaluate(FAKE_PROMPT, 'accepted'); await pg.wait_for_timeout(400)
        check(not await shown(pg), 'after a reload (and a new prompt) it stays hidden')
        await pg.evaluate("localStorage.setItem('spielraum.installHidden', String(Date.now() - 31 * 86400000))")
        await pg.reload(); await pg.wait_for_selector('#hero', timeout=30000); await pg.evaluate(FAKE_PROMPT, 'accepted'); await pg.wait_for_timeout(400)
        check(await shown(pg), 'after 30 days it comes back')
        await ctx.close()

        print('the installed app (display-mode: standalone)')
        ctx = await b.new_context(locale='en-US', **MOBILE); await ctx.add_init_script(STANDALONE)
        pg = await ctx.new_page(); await pg.goto(URL); await pg.click('#welcome-start'); await pg.wait_for_selector('#welcome-demo')
        await pg.evaluate(FAKE_PROMPT, 'accepted'); await pg.wait_for_timeout(300)
        check(await pg.evaluate("matchMedia('(display-mode: standalone)').matches"), 'standalone is emulated')
        check(not await shown(pg), 'no pill in the installed app')
        await ctx.close()

        print('a browser without install support (no beforeinstallprompt, not iOS: Firefox desktop, Safari on the Mac)')
        ctx, pg = await start(b, errs, prompt=None, **DESKTOP)
        check(not await shown(pg), 'no pill')
        await ctx.close()

        print('iPhone (Safari): no prompt, the pill opens instructions')
        ctx, pg = await start(b, errs, prompt=None, user_agent=IPHONE, viewport={'width': 390, 'height': 844}, device_scale_factor=2, is_mobile=True, has_touch=True)
        check(await shown(pg), 'the pill shows on the iPhone')
        await pg.screenshot(path=f'{SHOTS}/install-ios.png')
        await pg.click('#install-go'); await pg.wait_for_selector('#install-steps')
        steps = await pg.inner_text('#install-steps')
        check('Share' in steps and 'Add to Home Screen' in steps, 'the dialog explains Share → Add to Home Screen')
        await pg.screenshot(path=f'{SHOTS}/install-ios-dialog.png')
        await pg.click('#dlg-ok'); await pg.wait_for_timeout(200)
        check(await shown(pg), 'after OK the pill stays (Safari cannot tell whether it was added)')
        await ctx.close()
        ctx, pg = await start(b, errs, prompt=None, locale='de-DE', color_scheme='dark', user_agent=IPHONE, viewport={'width': 390, 'height': 844}, device_scale_factor=2, is_mobile=True, has_touch=True)
        await pg.click('#install-go'); await pg.wait_for_selector('#install-steps')
        steps = await pg.inner_text('#install-steps')
        check('Teilen' in steps and 'Zum Home-Bildschirm' in steps, 'German dialog: Teilen → Zum Home-Bildschirm')
        await pg.screenshot(path=f'{SHOTS}/install-ios-dialog-de-dark.png')
        await ctx.close()
        ctx = await b.new_context(locale='en-US', user_agent=IPHONE, **MOBILE); await ctx.add_init_script("Object.defineProperty(navigator, 'standalone', { get: () => true })")
        pg = await ctx.new_page(); await pg.goto(URL); await pg.click('#welcome-start'); await pg.wait_for_selector('#welcome-demo'); await pg.wait_for_timeout(300)
        check(not await shown(pg), 'iPhone, started from the home screen (navigator.standalone): no pill')
        await ctx.close()

        print('screenshots: mobile dark, desktop light and dark')
        ctx, pg = await start(b, errs, color_scheme='dark')
        check(await shown(pg), 'pill in dark mode')
        await pg.screenshot(path=f'{SHOTS}/install-mobile-dark.png'); await ctx.close()
        for scheme in ['light', 'dark']:
            ctx, pg = await start(b, errs, color_scheme=scheme, **DESKTOP)
            pill = await pg.locator(PILL).bounding_box(); main = await pg.locator('#main').bounding_box()
            check(pill['x'] > 220 and main['x'] + main['width'] - (pill['x'] + pill['width']) < 40 and main['y'] + main['height'] - (pill['y'] + pill['height']) < 40,
                  f'desktop ({scheme}): bottom right of the main area')
            await pg.screenshot(path=f'{SHOTS}/install-desktop-{scheme}.png'); await ctx.close()

        check(not errs, f'no errors in the console {errs}')
        await b.close()
    print('\nFAILED' if fails else '\nALL OK', fails)
    sys.exit(1 if fails else 0)

asyncio.run(main())
