# Tests

Spielraum is tested on three levels. Everything automatic runs without a network and without personal data (demo data,
generated bank exports).

| Level | What | Command |
|---|---|---|
| Core (Kotlin) | calculation, import, recurring detection, links, backups, German texts complete | `./test.sh` |
| Core (web) | the same core in TypeScript, i18n, AES backups | `cd pwa && npm test` |
| Web app in the browser | the PWA in Chromium (Playwright), phone and desktop sizes | `pwa/e2e/*.py` (below) |
| Android app in the emulator | the installed APK, driven with adb + uiautomator | `test/android/e2e.py` (below) |
| By hand | what needs a person or a real phone | list below |

## Android in the emulator (`test/android/e2e.py`)

Needs a running emulator (AVD with Android 10+), the phone language German, the APK installed.
The app data is cleared at the start.

```sh
export JAVA_HOME=~/opt/jdk-17 PATH=~/opt/jdk-17/bin:$PATH
~/opt/kotlinc/bin/kotlinc -nowarn -jvm-target 17 -include-runtime -d /tmp/democsv.jar src/app/spielraum/core/*.kt test/android/DemoCsv.kt
java -cp /tmp/democsv.jar DemoCsvKt /tmp/demo.csv            # a generated Volksbank export (12 months)
adb install -r release/spielraum-<version>.apk
python3 test/android/e2e.py --csv /tmp/demo.csv --shots /tmp/android-e2e
```

| ID | Test case | Expected |
|---|---|---|
| A01 | First start | Welcome card in German, buttons “Bankexport importieren” and “Mit Demodaten ausprobieren”, no English |
| A02 | Open a Volksbank CSV with Spielraum (file intent) | Data imported, “Neues Konto: …” asks how the account is used, then the PIN lock is offered once (“Nicht jetzt”), the overview shows the Spielraum |
| A03 | Demo data | Own profile “Demo”, overview with “Spielraum bis …” and the calculation |
| A04 | Overview | Rows of the calculation (with “Ausgaben in Budgets”, “Noch frei in Budgets”, “Sonstige variable Ausgaben”) add up to the Spielraum, liquidity, planned & expected |
| A05 | Tabs | Recurring (per month, fixed costs), Budgets (heading, what is left), Transactions (count and sum) – German only |
| A06 | Confirm a recurring payment | “n zu bestätigen” goes down by one |
| A07 | Search in transactions | “REWE” finds some but not all bookings |
| A08 | Budget page | Opens from the budgets tab |
| A09 | ⋮ More sheet | Groups Geld, Einstellungen, Daten, Hilfe with their items |
| A10 | Help centre | All 9 topics open, German only, each with the way back |
| A11 | ⓘ at the calculation | Short answer; “Mehr …” opens the topic |
| A12 | Tap on the ring | “Wohin dein Geld geht”: the amounts add up to the income, blocks ≈ income / 100 €, tapping highlights |
| A13 | Plan a payment (＋ Planen) | The payment is listed on the overview |
| A14 | `spielraum://` link from another app | Confirmation with the entry; after “Hinzufügen” it is in the plans |
| A15 | Pots & result of the year | Pots tab and ⋮ → Ergebnis dieses Jahres & Defizit open, German only |
| A16 | Backup | Password dialog, ZIP written to Download/Spielraum |
| A17 | Language | Switch to English (tabs in English) and back to German |
| A18 | About | Shows the version |
| A18a | ⋮ → Was ist neu, ⋮ → Erinnerungen | News listed (no “Was ist neu” chip afterwards); reminder days for backup |
| A19 | Restart | Profile, data and the planned payment are still there |
| A20 | Light and dark mode | Overview renders in both |
| A21 | Delete all data | Welcome card again |

## Web app in the browser (`pwa/e2e/`)

Start `npm run build && npx vite preview --host 127.0.0.1 --port 4173` in `pwa/`, then run each script with
`~/opt/pw-venv/bin/python e2e/<name>.py`.

| Script | Covers |
|---|---|
| `run.py` | Demo, import (Volksbank, Revolut, CAMT, ZIP), recurring, budgets, plans, links, backup and restore (also Android backups), delete all, reload |
| `features.py` | Pots: a gift put into a pot, money taken out (line “From pots”), result of the year with a deficit, a pot to make it up, ideas to save |
| `german.py` | Browser language German, every screen and dialog without English, help topics, ⓘ, language switch, no page wider than 360/390/412 px |
| `autobackup.py` | Automatic backup into a folder (File System Access) |
| `lock.py` | PIN lock: offer after the first import, start, after 5 minutes in the background, wrong PINs, fingerprint (virtual authenticator), off after a restore, forgotten PIN |
| `install.py` | “Als App installieren” pill (Chrome prompt, iPhone help, installed app, hide for 30 days) |
| `mobile.py` | Phone layout (title, tab bar, no horizontal scrolling), update pill, version in About, blocks page |

## By hand (before a release, on a real phone)

| ID | Test case | Expected |
|---|---|---|
| M01 | Update over an installed version (Obtainium) | Installs without uninstalling, data stays |
| M02 | Import a real bank export (share from the banking app or file manager) | Bookings imported, recurring payments suggested |
| M03 | Restore a backup through the file picker (also one from the web app) | Same data as before |
| M04 | Installed PWA gets a new version | Pill “Neue Version laden”, after tapping the new version (⋮ → Installation / Info) |
| M05 | PWA on an iPhone | “Als App installieren” shows the Share-menu help |
| M07 | Android: ⋮ → PIN-Sperre… → set a PIN, turn on the fingerprint, close and open the app | The fingerprint prompt opens the app; “PIN verwenden” and the PIN work; back does not open the app; the list of recent apps shows no content |
| M08 | Android: with a PIN, share a bank export to Spielraum; open a dialog and come back after more than 5 minutes | Locked first, the import runs after unlocking; the lock covers the open dialog |
| M09 | Android: restore a backup with a PIN set | The lock is off, Spielraum asks whether to set a new PIN |
| M10 | Android: “PIN vergessen?” → reset | The app closes; the next start shows the welcome card, a backup can be restored |
| M11 | PWA on Android and iPhone: turn on fingerprint / Face ID | Unlocks at the start; on the iPhone maybe only after tapping the button |
| M12 | Android: overview with budgets; wealth page; a recurring payment → Umbenennen… | “Ausgaben in Budgets”, “Noch frei in Budgets” and “Sonstige variable Ausgaben” add up, the number (›) opens the bookings; “Vermögen im Verlauf” with a dashed forecast; the own name shows everywhere, also in the web app after a sync |
| M06 | Large font / display size on the phone | Nothing cut off in the top bar, tab bar and blocks page |
