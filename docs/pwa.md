# Spielraum as a Progressive Web App

The PWA lives in `pwa/` (same repo as the Android app). It has the same features and the same design as
Android 1.6, runs responsively on mobile and desktop, works offline, and keeps all data on the device.

## Run, test, build

```bash
cd pwa
npm install
npm run dev            # http://localhost:5173  (add ?today=2026-10-18 to pin "today", as the tests do)
npm test               # unit tests (Vitest): the Kotlin core tests, ported, plus backup / state / new features
npm run build          # static site in pwa/dist (copy it to any web server; HTTPS needed for install + service worker)
npm run preview        # serve dist on :4173
python e2e/run.py            # browser tests (Playwright, Chromium): all main flows, backup/restore
python e2e/features.py       # browser tests: money set aside, deficit
python e2e/autobackup.py     # browser tests: automatic backup into a folder
python e2e/install.py        # browser tests: the floating “Install as app” pill (install prompt faked, iPhone, installed app)
```

The e2e scripts need the preview server (`npm run preview`) and `playwright` for Python with Chromium.

## Layout

| Path | What |
|---|---|
| `src/core/` | the domain logic, ported 1:1 from `src/app/spielraum/core/*.kt` (TypeScript, no UI, no storage) |
| `src/data/` | `store.ts` IndexedDB (tables as in the Android SQLite), `sqlite.ts` reads/writes the Android database file (sql.js), `compute.ts` = `State.compute`, `autobackup.ts`, `seed.ts` demo data |
| `src/ui/` | Preact UI: `app.tsx` shell, `tabs1/tabs2.tsx` the four tabs, `pages.tsx` full-screen pages, `actions.tsx` dialogs and actions, `reserve.tsx` new features, `kit.tsx` components and SVG charts |
| `test/` | Vitest; `core.test.ts` is `test/CoreTest.kt` ported test by test |
| `e2e/` | Playwright scripts |

Kotlin → TypeScript mapping: money stays in integer cents; dates are ISO strings (`src/core/dates.ts`); `Long`
division is `Math.trunc`; the ids of bookings are the same SHA-1 prefixes, so an import in the PWA and in
Android produce the same booking ids (backups can be moved in both directions without duplicates).

## Data storage

- **IndexedDB**, one database per profile (`spielraum`, `spielraum-<id>`), one object store per table of
  the Android SQLite database. Not cookies (4 KB, sent to every server); nothing leaves the device.
- `navigator.storage.persist()` is requested at start, so the browser does not evict the data.
  *Install the app* (browser menu → Install / Add to home screen): on iOS this is the only way to keep
  storage beyond Safari's 7-day clean-up for sites that are not used.
- **Backup = the Android app's backup**: an AES-256 ZIP (WinZip AE-2) with `spielraum.db`, the SQLite file of
  the Android app (schema version 7). Restore in the PWA works with backups made on Android and the other way
  round (tested with a ZIP written by the Kotlin code, see `test/backup.test.ts`). New data of the PWA
  (money set aside, deficit plans) is stored in the `setting` table, which Android keeps untouched.
- **Automatic backup into a folder** (Chrome/Edge): ⋮ → Automatic backup into a folder…, once a day and after
  an import; the last 10 days are kept. Put the folder in a synced place for an off-device copy.
- Reminders: the "🔒 Back up" to-do chip appears after 7 days without a backup.

## New in 1.7 (PWA and Android, same logic and data)

1. **Set aside** (💰): put all or part of an incoming booking aside, so it does not raise the Spielraum; it
   stays in the balance. Release parts into the current cycle when you want to use them. An *expected*
   income can be marked "put aside on arrival" (e.g. a gift of 10.000 €): it never raises the Spielraum, and
   the reserve is made automatically when the booking arrives. Core: `core/reserve.ts`, hooks in
   `Forecaster` (`aside`, `release`, `plannedOpenAside`).
2. **Result this year / deficit** (📉): per cycle income against spending (transfers, money put aside and
   money expected back are left out), cumulated since 1 January. A negative total is the deficit. It can be
   paid back like a budget carry-over ("abstottern") over 1–24 cycles: each cycle's Spielraum is smaller by
   its share (line "Deficit repayment"). "Ideas to save" lists the biggest variable categories with what a 10 %
   cut would bring per month, how long the deficit would take to disappear, and sets the budgets.
   Core: `core/deficit.ts`.

## Languages

The web app speaks German and English. It follows the browser's language; ⋮ → Language / Sprache chooses one (kept on this device).
The English text in the code is the key (`t('…')`, ``t`…${x}…` ``); the German texts are in `src/de.ts`.
`tools/i18n-wrap.cjs` marks new UI texts, `tools/i18n-keys.cjs` lists them, and `test/i18n.test.ts` fails when a text has no German version.
`e2e/german.py` checks every screen for English left-overs. (The Android app is English only for now.)

## Known differences to the Android app

- Share log, haptic ticks of the budget slider and Android intents are not there; `spielraum://` links work
  as text (⋮ → Add from a link…), as `#add=…` in the address, or via the share target of the installed app.
- Budget slider markers are shown as text under the slider.
