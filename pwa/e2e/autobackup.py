"""Automatic backup into a folder: Chromium's File System Access API, mocked with the origin-private file system."""
import asyncio, sys, os
from playwright.async_api import async_playwright
URL = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:4173/') + '?today=2026-10-18'
fails = []
def check(c, m):
    print('  ok:' if c else '  FAIL:', m)
    if not c: fails.append(m)
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch(); ctx = await b.new_context(viewport={'width': 1100, 'height': 800}, locale='en-US'); pg = await ctx.new_page(); errs = []
        pg.on('pageerror', lambda e: errs.append(str(e)))
        await pg.add_init_script("window.showDirectoryPicker = async () => { const root = await navigator.storage.getDirectory(); return root.getDirectoryHandle('backups', { create: true }) }")
        await pg.goto(URL); await pg.click('#welcome-start'); await pg.click('#welcome-demo'); await pg.wait_for_selector('#hero')
        # a demo profile is never backed up automatically: switch to an own profile with data by importing the demo files would be long; use "My data" instead
        await pg.click('#title'); await pg.wait_for_selector('.dialog')
        await pg.click('.dialog .items button:has-text("My data")'); await pg.wait_for_selector('.dialog'); await pg.click('.dialog .items button:has-text("Switch")')
        await pg.wait_for_selector('#welcome-import')
        # give "My data" a bit of data: a manual booking
        await pg.click('#more'); await pg.click('#more-sheet button:has-text("Back up data")')
        await pg.wait_for_selector('.dialog'); await pg.fill('.dialog [data-k="a"]', 'secret1'); await pg.fill('.dialog [data-k="b"]', 'secret1'); await pg.click('#dlg-ok')
        await pg.wait_for_selector('#backup-now'); await pg.click('.dialog >> text=Close')
        await pg.click('#more'); await pg.click('#more-sheet button:has-text("Automatic backup into a folder")'); await pg.wait_for_selector('.dialog .items')
        await pg.click('.dialog .items button:has-text("Choose a folder")'); await pg.wait_for_timeout(1500)
        names = await pg.evaluate("(async () => { const d = await (await navigator.storage.getDirectory()).getDirectoryHandle('backups'); const n = []; for await (const [k] of d.entries()) n.push(k); return n })()")
        print('   files in the folder:', names)
        check(any(n.endswith('-latest.zip') for n in names), 'the latest backup is written')
        check(any(n == 'spielraum-backup-2026-10-18.zip' for n in names), 'a dated backup is written')
        size = await pg.evaluate("(async () => { const d = await (await navigator.storage.getDirectory()).getDirectoryHandle('backups'); const f = await (await d.getFileHandle('spielraum-backup-latest.zip')).getFile(); const b = new Uint8Array(await f.arrayBuffer()); return [b.length, b[0], b[1]] })()")
        check(size[0] > 500 and size[1] == 0x50 and size[2] == 0x4b, f'it is a zip ({size[0]} bytes)')
        check(not errs, f'no errors {errs}')
        await b.close()
    print('FAILED' if fails else 'ALL OK'); sys.exit(1 if fails else 0)
asyncio.run(main())
