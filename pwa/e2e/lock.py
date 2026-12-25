"""PIN lock: offered after the first import, asked at the start and after a while in the background, wrong PINs, fingerprint
(Chromium's virtual authenticator), off after restoring a backup, forgotten PIN. Usage: python e2e/lock.py [url]"""
import asyncio, os, sys
from playwright.async_api import async_playwright
URL = (sys.argv[1] if len(sys.argv) > 1 else 'http://localhost:4173/').replace('127.0.0.1', 'localhost') + '?today=2026-10-18'  # WebAuthn needs a host name
SHOTS = os.environ.get('SHOTS', '/tmp/shots'); os.makedirs(SHOTS, exist_ok=True)
CSV = '/tmp/lock-test.csv'
open(CSV, 'w').write('Buchungstag;Betrag;Name;Verwendungszweck\n' + ''.join(f'{d:02d}.10.2026;-{d},50;Laden {d};Einkauf\n' for d in range(1, 9)))
fails = []
def check(c, m):
    print('  ok:' if c else '  FAIL:', m)
    if not c: fails.append(m)

async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch(); ctx = await b.new_context(viewport={'width': 412, 'height': 860}, locale='de-DE', accept_downloads=True)
        pg = await ctx.new_page(); errs = []
        pg.on('pageerror', lambda e: errs.append(str(e))); pg.on('crash', lambda _: print('  the page crashed (memory?)'))
        locked = lambda: pg.locator('#lock').count()
        async def enter(pin): await pg.fill('#lock-pin', pin); await pg.click('#lock-ok'); await pg.wait_for_function("!document.querySelector('#lock-ok') || !document.querySelector('#lock-ok').disabled || document.querySelector('#lock-pin').disabled")
        async def new_pin(a, b_): await pg.wait_for_selector('.dialog [data-k="b"]'); await pg.fill('.dialog [data-k="a"]', a); await pg.fill('.dialog [data-k="b"]', b_); await pg.click('#dlg-ok')
        async def menu(text): await pg.click('#more'); await pg.click(f'#more-sheet button:has-text("{text}")')
        async def background(minutes):
            await pg.evaluate("""(ms) => { const real = Date.now; const set = (h) => { Object.defineProperty(document, 'hidden', { value: h, configurable: true }); document.dispatchEvent(new Event('visibilitychange')) }
              set(true); Date.now = () => real() + ms; set(false); Date.now = real }""", minutes * 60000)
            await pg.wait_for_timeout(200)

        await pg.goto(URL); await pg.click('#welcome-start'); await pg.wait_for_selector('#welcome-import')
        print('offered after the first import')
        async with pg.expect_file_chooser() as fc: await pg.click('#welcome-import')
        await (await fc.value).set_files(CSV)
        await pg.wait_for_selector('.dialog:has-text("Importiert")'); await pg.click('#dlg-ok')
        await pg.wait_for_selector('.dialog:has-text("Wie nutzt du dieses Konto?")'); await pg.click('.dialog .items button >> nth=0')
        await pg.wait_for_selector('.dialog:has-text("PIN-Sperre einrichten?")'); await pg.screenshot(path=f'{SHOTS}/lock-offer.png')
        await pg.click('#dlg-ok')
        await new_pin('12', '12'); check('4 bis 12 Ziffern' in await pg.text_content('.dialog .f-err'), 'a short PIN is refused')
        await new_pin('2468', '2469'); check('stimmen nicht' in await pg.text_content('.dialog .f-err'), 'two different PINs are refused')
        await pg.screenshot(path=f'{SHOTS}/lock-setup.png')
        await new_pin('2468', '2468'); await pg.wait_for_selector('.toast'); await pg.wait_for_timeout(300)
        check(await pg.locator('.dialog').count() == 0, 'no question about biometrics without a sensor')

        print('start')
        await pg.reload(); await pg.wait_for_selector('#lock')
        await pg.wait_for_timeout(800)
        check(await pg.locator('.shell').count() == 0 and 'Laden' not in await pg.content(), 'nothing of the data is on the page while locked')
        await pg.screenshot(path=f'{SHOTS}/lock-screen.png')
        await enter('1111'); check(await locked() == 1 and 'Falsche PIN' in await pg.text_content('.lock-err'), 'wrong PIN')
        await enter('2468'); await pg.wait_for_selector('#hero'); check(await locked() == 0, 'right PIN opens the app')

        print('background')
        await pg.click('#add'); await pg.wait_for_selector('.dialog input'); inp = pg.locator('.dialog input[type=text]').first; await inp.fill('halb fertig')
        await background(2); check(await locked() == 0, '2 minutes: stays open')
        await background(6); check(await locked() == 1 and not await inp.is_visible(), '6 minutes: locked, the open form is hidden')
        await enter('2468'); check(await inp.input_value() == 'halb fertig', 'the form is still there after unlocking')
        await pg.click('.dialog >> text=Abbrechen')

        print('too many tries')
        await pg.reload(); await pg.wait_for_selector('#lock')
        for _ in range(5): await enter('0000')
        check('Zu viele Fehlversuche' in await pg.text_content('.lock-err') and await pg.locator('#lock-pin').is_disabled(), 'has to wait after 5 wrong PINs')
        await pg.reload(); await pg.wait_for_selector('#lock'); check(await pg.locator('#lock-pin').is_disabled(), 'also after a reload')
        await pg.evaluate("(() => { const c = JSON.parse(localStorage['spielraum.lock']); c.lastFail -= 31000; localStorage['spielraum.lock'] = JSON.stringify(c) })()")
        await pg.wait_for_function("!document.querySelector('#lock-pin').disabled"); await enter('2468'); await pg.wait_for_selector('#hero')

        print('fingerprint (virtual authenticator)')
        cdp = await ctx.new_cdp_session(pg); await cdp.send('WebAuthn.enable')
        auth = (await cdp.send('WebAuthn.addVirtualAuthenticator', {'options': {'protocol': 'ctap2', 'transport': 'internal', 'hasUserVerification': True, 'isUserVerified': True, 'hasResidentKey': True, 'automaticPresenceSimulation': True}}))['authenticatorId']
        await menu('PIN-Sperre'); await pg.wait_for_selector('.dialog .items'); await pg.screenshot(path=f'{SHOTS}/lock-settings.png')
        await pg.click('.dialog .items button:has-text("einschalten")'); await pg.fill('.dialog [data-k="p"]', '2468'); await pg.click('#dlg-ok')
        await pg.wait_for_selector('.toast:has-text("eingeschaltet")')
        await pg.reload(); await pg.wait_for_selector('#hero'); check(await locked() == 0, 'fingerprint opens the app at the start without a tap')
        await cdp.send('WebAuthn.setUserVerified', {'authenticatorId': auth, 'isUserVerified': False})
        await pg.reload(); await pg.wait_for_selector('#lock-bio'); await pg.wait_for_timeout(500); check(await locked() == 1, 'not verified: stays locked')
        await pg.screenshot(path=f'{SHOTS}/lock-bio.png')
        await enter('2468'); await pg.wait_for_selector('#hero'); check(await locked() == 0, 'the PIN still works')

        print('restore turns the lock off')
        await menu('Daten sichern')
        await new_pin('geheim1', 'geheim1'); await pg.wait_for_selector('#backup-now')
        async with pg.expect_download() as dl: await pg.click('#backup-now')
        path = '/tmp/lock-backup.zip'; await (await dl.value).save_as(path)
        async with pg.expect_file_chooser() as fc: await menu('Backup wiederherstellen')
        await (await fc.value).set_files(path)
        await pg.wait_for_selector('.dialog:has-text("Backup wiederherstellen?")'); await pg.click('#dlg-ok')
        await pg.wait_for_selector('.dialog:has-text("PIN-Sperre jetzt aus")'); await pg.screenshot(path=f'{SHOTS}/lock-restored.png')
        await pg.click('.dialog >> text=Nicht jetzt')
        await pg.reload(); await pg.wait_for_selector('#hero'); check(await locked() == 0, 'no PIN after the restore')

        print('forgotten PIN')
        await menu('PIN-Sperre'); await new_pin('1357', '1357')
        await pg.wait_for_selector('.dialog:has-text("Displaysperre")'); await pg.click('.dialog >> text=Nicht jetzt')
        await pg.evaluate("localStorage['spielraum-beta.lock'] = 'x'")
        await pg.reload(); await pg.wait_for_selector('#lock'); await pg.click('#lock-forgot'); await pg.screenshot(path=f'{SHOTS}/lock-forgot.png')
        await pg.click('#lock-back'); check(await pg.locator('#lock-pin').count() == 1, 'back to the PIN')
        await pg.click('#lock-forgot'); await pg.click('#lock-reset'); await pg.wait_for_selector('#welcome')
        check(await locked() == 0, 'reset: the app starts anew'); await pg.click('#welcome-start'); await pg.wait_for_selector('#welcome-import')
        check(await pg.evaluate("localStorage['spielraum-beta.lock']") == 'x', 'the beta’s data is not touched')
        check(not errs, f'no errors {errs}')
        await b.close()
    print('FAILED' if fails else 'ALL OK', fails); sys.exit(1 if fails else 0)
asyncio.run(main())
