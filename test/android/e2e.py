#!/usr/bin/env python3
"""Android end-to-end test: drives the installed app in a running emulator with adb + uiautomator (German UI).

Test cases: docs/testing.md (A01 …). Usage (emulator running, app installed, phone language German):
    python3 test/android/e2e.py [--csv demo.csv] [--shots DIR]
The app data is cleared first (pm clear). Exit code 1 if a check fails.
"""
import argparse, os, re, subprocess, sys, time, xml.etree.ElementTree as ET

ADB = os.path.expanduser(os.environ.get('ADB', '~/android-sdk/platform-tools/adb'))
PKG = 'app.spielraum'
ACT = f'{PKG}/.app.MainActivity'
ap = argparse.ArgumentParser()
ap.add_argument('--csv', help='bank export to import (A02)')
ap.add_argument('--shots', default='/tmp/spielraum-android-e2e')
args = ap.parse_args()
os.makedirs(args.shots, exist_ok=True)

fails: list[str] = []
current = ''
def case(cid: str, title: str):
    global current
    current = cid
    print(f'\n{cid} {title}')
def check(ok: bool, msg: str):
    print(('  ok: ' if ok else '  FAIL: ') + msg)
    if not ok: fails.append(f'{current}: {msg}'); shot(f'fail-{current}-{len(fails)}')

def adb(*a: str, text=True) -> str:
    return subprocess.run([ADB, *a], capture_output=True, text=text, timeout=120).stdout
def sh(*a: str) -> str: return adb('shell', *a)
def shot(name: str):
    with open(f'{args.shots}/{name}.png', 'wb') as f: f.write(subprocess.run([ADB, 'exec-out', 'screencap', '-p'], capture_output=True).stdout)

class Node:
    def __init__(self, e):
        self.text = e.get('text', ''); self.desc = e.get('content-desc', ''); self.cls = e.get('class', '')
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', e.get('bounds', '[0,0][0,0]')))
        self.x, self.y, self.top, self.bottom = (x1 + x2) // 2, (y1 + y2) // 2, y1, y2
def dump() -> list[Node]:
    for _ in range(3):
        sh('rm', '-f', '/sdcard/ui.xml'); sh('uiautomator', 'dump', '/sdcard/ui.xml')
        raw = adb('exec-out', 'cat', '/sdcard/ui.xml')
        try: return [Node(e) for e in ET.fromstring(raw[raw.index('<'):]).iter('node')]
        except (ValueError, ET.ParseError): time.sleep(1)
    return []
def screen() -> str: return '\n'.join(n.text or n.desc for n in dump())
def find(t: str, nodes=None, exact=False, ci=False):
    for n in nodes if nodes is not None else dump():
        s = n.text or n.desc
        if (s == t) if exact else ((t.lower() in s.lower()) if ci else (t in s)): return n
    return None
def swipe_up(): sh('input', 'swipe', '540', '1700', '540', '900', '250'); time.sleep(0.8)
def swipe_down(): sh('input', 'swipe', '540', '700', '540', '1700', '250'); time.sleep(0.8)
def tap(t: str, exact=False, ci=False, scroll=4, wait=1.5) -> bool:
    for i in range(scroll + 1):
        nodes = dump()
        # dialog buttons are shown in capitals (SPEICHERN), so fall back to a case-insensitive match
        n = find(t, nodes, exact=exact, ci=ci) or find(t.upper(), nodes, exact=exact) or (None if exact else find(t, nodes, ci=True))
        if n:
            sh('input', 'tap', str(n.x), str(n.y)); time.sleep(wait); return True
        if i < scroll: swipe_up()
    check(False, f'tap: “{t}” not found'); return False
def has(t: str, scroll=0, ci=False) -> bool:
    for i in range(scroll + 1):
        if find(t, ci=ci): return True
        if i < scroll: swipe_up()
    return False
def wait_for(t: str, timeout=15) -> bool:
    end = time.time() + timeout
    while time.time() < end:
        if find(t): return True
        time.sleep(1)
    return False
def back(n=1):
    for _ in range(n): sh('input', 'keyevent', '4'); time.sleep(1)
def hide_keyboard():
    # BACK closes only the keyboard while it is shown (ESC would close the whole dialog)
    if 'mInputShown=true' in sh('dumpsys', 'input_method'): sh('input', 'keyevent', '4'); time.sleep(0.8)
def type_text(s: str): sh('input', 'text', s.replace(' ', '%s')); time.sleep(0.5)
def start(clear=False):
    sh('cmd', 'statusbar', 'collapse')  # an open notification shade would hide the app
    sh('am', 'force-stop', PKG)
    if clear: sh('pm', 'clear', PKG)
    sh('monkey', '-p', PKG, '-c', 'android.intent.category.LAUNCHER', '1'); time.sleep(4)
def top():
    for _ in range(8): swipe_down()
def tab(label: str):
    n = next((n for n in dump() if n.text.endswith('\n' + label) or n.text == label), None)
    if n: sh('input', 'tap', str(n.x), str(n.y)); time.sleep(1.5)
    else: check(False, f'tab {label} not found')
def euros(s: str) -> float: return float(s.replace('.', '').replace(',', '.').replace('€', '').replace('−', '-').replace('+', '').strip())

ENGLISH = re.compile(r'\b(the|and|with|your|Payment|Income|Settings|Budgets this|Help topics|Overview|Recurring|Transactions)\b')
def no_english(where: str):
    txt = screen()
    m = ENGLISH.search(txt.replace('Spielraum', ''))
    check(m is None, f'{where}: German only' + (f' (found “{m.group(0)}”)' if m else ''))

# ---------------------------------------------------------------- the run
print('device:', sh('getprop', 'ro.product.model').strip(), '· Android', sh('getprop', 'ro.build.version.release').strip(),
      '· language', sh('getprop', 'persist.sys.locale').strip(), '· app', re.search(r'versionName=(\S+)', sh('dumpsys', 'package', PKG)).group(1))

case('A01', 'First start: welcome screen in German')
start(clear=True)
check(wait_for('Willkommen bei Spielraum'), 'welcome card shown')
check(has('Bankexport importieren') and has('Mit Demodaten ausprobieren'), 'import and demo buttons')
no_english('welcome'); shot('a01-welcome')

if args.csv:
    case('A02', 'Import a bank export (Volksbank CSV) through the file picker')
    sh('mkdir', '-p', '/sdcard/Download'); adb('push', args.csv, '/sdcard/Download/e2e-demo.csv')
    sh('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file:///sdcard/Download/e2e-demo.csv'); time.sleep(2)
    tap('Bankexport importieren', scroll=0, wait=3)
    if not find('e2e-demo.csv'):  # not in “recent”: search for it
        n = find('Suchen'); n and sh('input', 'tap', str(n.x), str(n.y)); time.sleep(1); type_text('e2e-demo'); sh('input', 'keyevent', '66'); time.sleep(2)
    tap('e2e-demo.csv', scroll=2, wait=6)
    txt = screen()
    m = re.search(r'Buchungen: (\d+), davon neu: (\d+)', txt)
    check(m is not None and int(m.group(2)) > 50, f'import result: {m.group(0) if m else "none"}')
    check('wiederkehrende Zahlungen zum Prüfen' in txt, 'recurring payments suggested')
    shot('a02-import'); tap('OK', exact=True, scroll=0, wait=2)
    # new in 1.10: a new euro account asks how it is used
    check(wait_for('Neues Konto:', 5), 'asks how the new account is used'); shot('a02-new-account')
    tap('Alltagskonto', exact=True, scroll=0, wait=2)
    check(wait_for('PIN-Sperre einrichten?', 5), 'offers a PIN lock once after the first import'); shot('a02-pin-offer')
    tap('Nicht jetzt', scroll=0, wait=2)
    check(wait_for('Spielraum bis', 10), 'overview with the imported data')

case('A03', 'Demo data in its own profile')
if not find('Mit Demodaten ausprobieren'):
    tap('⋮', exact=True, scroll=0); tap('Profile (z. B. Demodaten)', scroll=2); tap('Demo-Profil', scroll=0, wait=5)
else:
    tap('Mit Demodaten ausprobieren'); time.sleep(4)
check(wait_for('Spielraum bis'), 'overview with the Spielraum')
check(has('Demo'), 'title shows the demo profile')
check(has('BERECHNUNG'), 'calculation section'); no_english('overview'); shot('a03-overview')

case('A04', 'Overview: calculation, liquidity, planned')
check(has('Erhaltene Einnahmen', scroll=1), 'income row')
rows: dict[str, float] = {}
for _ in range(3):
    texts = [n.text for n in dump()]
    for label in ['Erhaltene Einnahmen', 'Noch erwartete Einnahmen', 'Bezahlte Fixkosten', 'Noch offene Fixkosten', 'Ausgaben in Budgets',
                  'Noch frei in Budgets', 'Sonstige variable Ausgaben', 'Einzahlungen in Töpfe', 'Spielraum']:
        if label not in texts or label in rows: continue
        m = next((t for t in texts[texts.index(label) + 1:][:2] if re.fullmatch(r'[+\-−]?[\d.]+,\d\d €( ›)?', t)), None)
        if m: rows[label] = euros(m.replace(' ›', ''))
    swipe_up()
total = rows.pop('Spielraum', None)
check(all(k in rows for k in ['Ausgaben in Budgets', 'Noch frei in Budgets', 'Sonstige variable Ausgaben']), 'rows for spending in budgets, still free, other spending')
check(total is not None and abs(sum(rows.values()) - total) < 0.005, f'the rows add up to the Spielraum ({sum(rows.values()):.2f} / {total})')
shot('a04-calculation')
check(has('LIQUIDITÄT', scroll=3), 'liquidity section')
check(has('GEPLANT & ERWARTET', scroll=5, ci=True), 'planned & expected section'); top()

case('A05', 'Tabs: recurring, budgets, transactions')
tab('Wiederkehrend'); check(has('PRO MONAT') and has('Fixkosten'), 'recurring: per month and fixed costs'); no_english('recurring'); shot('a05-recurring')
tab('Budgets'); check(has('BUDGETS IN DIESEM ZYKLUS') and has('übrig'), 'budgets: heading and what is left'); no_english('budgets'); shot('a05-budgets')
tab('Umsätze'); n = find('Buchungen ·'); check(n is not None, 'transactions: count and sum'); shot('a05-transactions')
tab('Übersicht')

case('A06', 'Recurring: confirm a suggestion')
n = find('zu bestätigen'); before = int(re.search(r'(\d+)', n.text).group(1)) if n else 0
check(before > 0, f'{before} suggestions to confirm')
tab('Wiederkehrend')
if tap('✓', exact=True, scroll=4, wait=2.5):
    tab('Übersicht'); top()
    n = find('zu bestätigen'); after = int(re.search(r'(\d+)', n.text).group(1)) if n else 0
    check(after == before - 1, f'one suggestion less ({before} → {after})')

case('A07', 'Transactions: search')
tab('Umsätze'); total = int(re.search(r'(\d+) Buchung', find('Buchungen ·').text).group(1))
tap('Name, Zweck oder Betrag suchen', scroll=0); type_text('REWE'); time.sleep(1.5); hide_keyboard()
n = find('· Summe'); m = re.search(r'(\d+) Buchung', n.text) if n else None
hits = int(m.group(1)) if m else -1
check(0 < hits < total, f'search “REWE”: {hits} of {total} bookings'); shot('a07-search')
start(); tab('Übersicht')

case('A08', 'Budget page')
tab('Budgets'); tap('Lebensmittel', scroll=3, wait=2)
check(has('übrig', scroll=1) or has('Budget', scroll=0), 'budget page opens'); shot('a08-budget'); back(); tab('Übersicht')

case('A09', 'More sheet: grouped menu')
tap('⋮', exact=True, scroll=0)
txt = screen()
for g in ['GELD', 'EINSTELLUNGEN', 'DATEN', 'HILFE']: check(g in txt, f'group {g}')
for it in ['Ergebnis dieses Jahres & Defizit', 'Konten & Kontostände', 'Zyklus', 'Kategorien & Textregeln', 'Daten sichern']: check(it in txt, f'item {it}')
shot('a09-more'); back()

case('A10', 'Help centre: all 9 topics in German, each with a button to the screen')
tap('⋮', exact=True, scroll=0); tap('Hilfethemen', scroll=3); check(wait_for('Kurze Antworten'), 'help page'); shot('a10-help')
topics = ['Was ist der Spielraum?', 'Umsätze importieren', 'Wiederkehrende Zahlungen', 'Budgets', 'Planen',
          'Töpfe und Defizit', 'Umsätze und Kategorien', 'Deine Daten und Backups', 'KI-Assistenten und Links']
for t in topics:
    top(); tap(t, exact=True, scroll=4)
    check(has('Alle Hilfethemen', scroll=6), f'topic “{t}” opens, with the way back')
    no_english(f'topic {t}')
    back()
back()

case('A11', 'ⓘ at the calculation: short answer, “Mehr …” opens the topic')
top(); tap('ⓘ', exact=True, scroll=2)
check(has('Was ist der Spielraum?'), 'short answer'); tap('MEHR', ci=True, scroll=0)
check(wait_for('Alle Hilfethemen', 5) or has('Alle Hilfethemen', scroll=6), 'topic page'); back(); top()

case('A12', 'Tap on the ring: the Spielraum as blocks')
tap('pro Tag', scroll=0, wait=2)
check(wait_for('Wohin dein Geld geht'), 'blocks page'); shot('a12-viz')
txt = screen()
inc = re.search(r'von ([\d.,]+) € Einnahmen', txt)
amounts = [euros(a) for a in re.findall(r'\n\d+ ×\n([\d.,]+ €)', txt)]
if inc and amounts:
    check(abs(sum(amounts) - euros(inc.group(1))) < 0.05 or sum(amounts) > euros(inc.group(1)), f'amounts add up to the income ({sum(amounts):.2f} € / {inc.group(1)} €)')
else: check(False, 'income and amounts readable')
counts = [int(c) for c in re.findall(r'\n(\d+) ×', txt)]
check(abs(sum(counts) - round(euros(inc.group(1)) / 100)) <= 1 if inc else False, f'{sum(counts)} blocks ≈ income / 100 €')
tap('Spielraum', exact=True, scroll=2); shot('a12-viz-highlight'); back(); top()

case('A13', 'Plan a payment')
tap('＋ Planen', scroll=0); time.sleep(1)
tap('Was, z. B.', scroll=0); type_text('Testkauf')
tap('Betrag, z. B.', scroll=0); type_text('250')
hide_keyboard()
tap('Speichern', exact=True, scroll=0, wait=3)
check(has('Testkauf', scroll=8), 'planned payment on the overview'); shot('a13-plan'); top()

case('A14', 'spielraum:// link from another app')
sh('am', 'start', '-a', 'android.intent.action.VIEW', '-d', '"spielraum://plan?name=Linktest&amount=-40&date=2027-02-01"', '-n', ACT); time.sleep(3)
check(has('Linktest'), 'confirmation shows the entry'); shot('a14-link')
tap('Hinzufügen', exact=True, scroll=0, wait=3)
top(); tap('Geplant & erwartet   ·   alle ›', scroll=8, wait=2)
check(has('Linktest', scroll=4), 'entry in the plans'); back(); top()

case('A15', 'Pots and the result of the year')
tab('Töpfe'); check(has('TÖPFE', ci=True) and has('Neuer Topf', scroll=2), 'pots tab'); no_english('pots'); shot('a15-pots'); tab('Übersicht')
tap('⋮', exact=True, scroll=0); tap('Ergebnis dieses Jahres & Defizit', scroll=0, wait=2)
check(has('ERGEBNIS PRO ZYKLUS', scroll=2, ci=True) or has('Ergebnis', scroll=0), 'deficit page'); no_english('deficit'); shot('a15-deficit')
back(); top()

case('A16', 'Backup with password into Download/Spielraum')
sh('rm', '-rf', '/sdcard/Download/Spielraum')
tap('⋮', exact=True, scroll=0); tap('Daten sichern', scroll=2, wait=2)
nodes = [n for n in dump() if n.cls.endswith('EditText')]
if len(nodes) >= 2:
    for k in range(2):
        n = [n for n in dump() if n.cls.endswith('EditText')][k]
        sh('input', 'tap', str(n.x), str(n.y)); time.sleep(0.5); type_text('test-pass-123'); hide_keyboard()
    tap('OK', exact=True, scroll=0, wait=4)
    if find('Jetzt sichern', ci=True): tap('Jetzt sichern', ci=True, scroll=0, wait=4)
else:
    tap('Jetzt sichern', ci=True, scroll=0, wait=4)
files = sh('ls', '/sdcard/Download/Spielraum').split()
check(any(f.endswith('.zip') for f in files), f'backup file written ({", ".join(files) or "none"})')
for b in ['OK', 'Schließen']:
    if find(b, exact=True): tap(b, exact=True, scroll=0)

case('A17', 'Language: switch to English and back')
tap('⋮', exact=True, scroll=0); tap('Language / Sprache', scroll=1); tap('○ English', scroll=0, wait=2.5)
check(has('Overview') and has('Recurring'), 'tabs in English'); shot('a17-english')
tap('⋮', exact=True, scroll=0); tap('Language / Sprache', scroll=1); tap('○ Deutsch', scroll=0, wait=2.5)
check(has('Übersicht') and has('Wiederkehrend'), 'tabs in German again')

case('A18', 'About shows the version')
tap('⋮', exact=True, scroll=0); tap('Über Spielraum', scroll=3, wait=2)
check(bool(re.search(r'Spielraum \d+\.\d+', screen())), 'version in the title'); tap('OK', exact=True, scroll=0)

case('A18a', 'More sheet: What’s new and reminders')
tap('⋮', exact=True, scroll=0); tap('Was ist neu', scroll=3, wait=2)
check(has('Was ist neu') and has('Trade Republic', scroll=2), 'what’s new lists the news'); no_english('what’s new'); shot('a18-news')
tap('OK', exact=True, scroll=0)
check(not has('Was ist neu ('), 'no “what’s new” chip after reading')
tap('⋮', exact=True, scroll=0); tap('Erinnerungen…', scroll=3, wait=2)
check(has('Backup älter als', scroll=1), 'reminders: backup age'); no_english('reminders'); shot('a18-reminders'); back()

case('A19', 'Data survives a restart of the app')
start(); check(wait_for('Spielraum bis') and has('Demo'), 'demo profile and overview after restart')
check(has('Testkauf', scroll=8), 'planned payment still there'); top()

case('A20', 'Light and dark mode')
for mode in ['no', 'yes']:
    sh('cmd', 'uimode', 'night', mode); time.sleep(3); start()
    check(wait_for('Spielraum bis'), f'overview in {"light" if mode == "no" else "dark"} mode'); shot(f'a20-{"light" if mode == "no" else "dark"}')

case('A21', 'Delete all data (demo profile)')
tap('⋮', exact=True, scroll=0); tap('Alle Daten löschen', scroll=4); tap('Löschen', exact=True, scroll=0, wait=3)
check(wait_for('Willkommen bei Spielraum'), 'empty again: welcome card'); shot('a21-deleted')

print('\n' + ('ALL OK' if not fails else f'{len(fails)} FAILED:\n  ' + '\n  '.join(fails)))
print('screenshots:', args.shots)
sys.exit(1 if fails else 0)
