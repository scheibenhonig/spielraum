"""Browser test: phone layout (title never cut, tab bar uses the full width, no page wider than the screen) and the
update pill ("Load new version", shown when a new service worker took over; simulated with #test-update)."""
import sys
from playwright.sync_api import sync_playwright
BASE = sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:4173/'
URL = BASE + '?today=2026-10-18'
fails = []
def check(c, m):
    print(('  ok: ' if c else '  FAIL: ') + m)
    if not c: fails.append(m)

def demo(pg):
    pg.locator('.welcome button.btn').last.click(); pg.wait_for_timeout(400)
    pg.locator('button', has_text='emo').first.click(); pg.wait_for_selector('#title .prof')

with sync_playwright() as p:
    b = p.chromium.launch()
    for w in [352, 360, 390, 412]:
        for lang in ['de-DE', 'en-US']:
            ctx = b.new_context(locale=lang, viewport={'width': w, 'height': 760}, service_workers='block')
            pg = ctx.new_page(); pg.goto(URL, wait_until='networkidle'); demo(pg)
            for i in range(4):
                pg.locator(f'.nav button[data-tab="{i}"]').click(); pg.wait_for_timeout(250)
                cut = pg.evaluate("(()=>{const e=document.querySelector('#title .app');return e.scrollWidth>e.clientWidth+1})()")
                check(not cut, f'{w}px {lang} tab {i}: “Spielraum” not cut')
                check(pg.evaluate('document.documentElement.scrollWidth') <= w, f'{w}px {lang} tab {i}: no horizontal scrolling')
            right = pg.evaluate("Math.max(...[...document.querySelectorAll('.nav button[data-tab]')].map(e=>e.getBoundingClientRect().right))")
            check(right >= w - 2, f'{w}px {lang}: the tabs fill the tab bar ({right:.0f} of {w})')
            check(pg.text_content('#title') in ('Spielraum · Demo',), f'{w}px {lang}: title text with the profile')
            ctx.close()
    # update pill
    ctx = b.new_context(locale='de-DE', viewport={'width': 390, 'height': 760}, service_workers='block')
    pg = ctx.new_page(); pg.goto(URL, wait_until='networkidle'); demo(pg)
    check(pg.locator('#update-pill').count() == 0, 'no update pill without an update')
    pg.goto('about:blank'); pg.goto(URL + '#test-update', wait_until='networkidle'); pg.wait_for_timeout(800)
    check(pg.locator('#update-pill').is_visible(), 'update pill shown')
    check('Neue Version laden' in pg.text_content('#update-pill'), 'update pill in German')
    check(pg.locator('#install-pill').count() == 0, 'no install pill next to the update pill')
    pg.evaluate("location.hash=''")
    pg.click('#update-go'); pg.wait_for_load_state('networkidle'); pg.wait_for_timeout(800)
    check(pg.locator('#update-pill').count() == 0 and pg.locator('#title').count() == 1, 'reload: app back, pill gone')
    pg.click('#more'); pg.get_by_text('Installation / Info').click(); pg.wait_for_timeout(400)
    body = pg.text_content('.dialog')
    check('Version ' in body and ' · ' in body, 'about shows the version')
    ctx.close(); b.close()
print('ALL OK' if not fails else 'FAILED', fails)
sys.exit(1 if fails else 0)
