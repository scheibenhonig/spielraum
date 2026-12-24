# Spielraum

Budget app: how much can you still spend this month? Import bank exports, confirm recurring payments, see your Spielraum.
All data stays on your device.

- **Web app (PWA)**: https://scheibenhonig.github.io/spielraum/ — works on phone and desktop, installable, offline. Try it with “Try with demo data”.
  Source in `pwa/`, see `docs/pwa.md`.
- **Android app**: this folder (Kotlin, no Gradle), see below and `SETUP.md`.
- License: MIT (see `LICENSE`). The demo data is made up. `tools/privacy-check.sh` checks the repository for private information before publishing.

Android app (a bit like Finanzguru): import bank exports, confirm recurring payments, and see how
much is left until the end of the month. Kotlin, plain Android framework (no AndroidX, no Gradle),
about 1.1 MB. All data stays on the phone (SQLite in app storage); the **internet permission is only for the optional
sync** with your own WebDAV server (off unless you turn it on).

## Features (1.11)

- **Top bar**: the add button of the current tab (＋ Plan · ＋ Recurring · ＋ Budget · ＋ Booking),
  ⤓ import, ⋮ for rare things. **To do** chips on the overview show what is due (stale bank data,
  recurring payments to confirm or not found, bookings in Other, investments to update, backup).
- **PIN lock** (⋮ → PIN lock…, off by default; offered once after the first import): asks at the start and after 5 minutes in
  the background, optionally with fingerprint or face (Android: system prompt; web: WebAuthn, where the browser supports it).
  It is a screen lock, not encryption. The PIN is stored as a salted hash per device, never in a backup or the sync; after
  restoring a backup the lock is off and the app asks again. Forgotten PIN: reset the app, then restore a backup.
- **Import** (⤓, or share / "Open with" a file to Spielraum), several files at once:
  - Volksbank / VR Bank CSV from online banking (Atruvia format; older format with an S/H column)
    and other German bank CSVs with `Buchungstag` + `Betrag`/`Umsatz`;
  - Revolut statement CSV (app: account → ⋯ → Statement → Excel); completed rows, fees included,
    one account per product and currency (only EUR counted);
  - Trade Republic transaction export CSV (app: profile → Kontoauszüge → Transaktionsexport): euro rows of the cash account, fee and tax netted in; buys/sells as savings &
    investing; no balance in the file;
  - ISO 20022 CAMT.052/.053/.054 XML, also inside a ZIP.
  - Overlapping exports are fine: each booking has a stable id, duplicates are skipped.
- **Sync between devices** (⋮ → Sync, web and Android): the encrypted backup file on your own WebDAV server;
  no merging, a conflict asks which device's data to keep. See [docs/sync.md](docs/sync.md).
- **What's new**: after an update, a chip at the top of the overview shows what changed
  (once per device; all notes under ⋮ → What's new). One file per note in `pwa/src/news/`.
- **New accounts**: when an import brings an unknown euro account, Spielraum asks whether it
  is an everyday account (counts) or for saving / investing (doesn't count), with an explanation.
- **Budget page**: tap a bar of an earlier cycle to see its bookings; "History" lists every finished cycle with its
  result; "All bookings of this category". Budgets are per cycle: a leftover lapses; an overrun can be made up
  later case by case ("Make it up later…"), with a balancing pot that pays it now and closes by itself.
- **Pots** (💰 tab, 1.11, web and Android): save up for something with a goal and an optional date (automatic
  deposit: what is missing spread over the cycles left, changeable per cycle), or keep money put aside (a gift).
  Deposits come out of the Spielraum; bookings paid from a pot (its own category) do not. Before its date a pot
  may advance up to its goal; beyond that it counts in the Spielraum ("More than in the pot"). Stored as settings
  `pot:<id>` (JSON), the same on both platforms; see `pwa/src/core/pots.ts` / `core/Pots.kt`. On the first start
  of 1.11, "save up" plans, pot budgets, carried budget results, deficit repayments and money set aside become
  pots (`migrated_pots2..4`), and the data gets `data_format` 2: an older app refuses newer data on restore/sync.
- **Cycle** (⋮ → Cycle): salary to salary (default; main income = the largest confirmed monthly
  income ≥ 1 000 €, or the one you choose), calendar month, or a fixed start day.
- **Spielraum** = what you can still spend in the cycle and end it no poorer than you started:
  income received + income still expected − fixed costs paid − fixed costs still due − variable
  spending − transfers to uncounted accounts − planned payments − saving up − what is left of the
  budgets. Shown as a ring (share of the cycle's income) and
  line by line.
- **Set aside** (overview card, ⋮ → Set aside & deficit): "Plan this money…" on an incoming booking puts all or part of it aside — it stays in the balance, not in the Spielraum.
  Release parts into the current cycle later. An expected income can be marked "put the money aside when it arrives" (a gift): it never raises the Spielraum and
  becomes a reserve when the booking arrives. A to-do chip offers it for incoming bookings of 500 € or more.
- **Result this year / deficit**: income against spending per cycle since 1 January (transfers, money put aside and money expected back left out), cumulated; a
  negative total is the deficit. It can be paid back over 1–24 cycles ("Deficit repayment" line in the Spielraum), and the page lists saving ideas (10 % less in the
  biggest variable categories, sets budgets).
- **Liquidity** (separate): balance at cycle start, today, lowest point, expected end balance, and
  a **6-month forecast** chart (confirmed recurring items until their end dates, income constant,
  budgets spread over the days).
- **Wealth & liquidity** (overview card, or ⋮): money by availability — *available today* (bank
  accounts, also those not counted, plus cash at brokers), *within days* (stocks, ETFs, funds) and
  *long-term*. Investments (Scalable, Quirion …) are entered by hand with their value and date
  (brokers' exports are not needed); every update is kept, so a chart shows them over time. Values
  older than 30 days get a reminder (adjustable per investment). Never part of the Spielraum.
- **Reminders per source** (bank): when a bank's newest data (booking, balance or import) is older
  than 7 days. ⋮ → Reminders sets the days per bank, per investment and for the backup
  (0 = off; also in an investment's menu). Stored as settings, so they travel with backups and sync.
- **Recurring payments**: suggestions to ✓ confirm / ✕ reject, grouped by income / spending, status
  or category. Full-screen page with an amount chart, expected amount, end date ("end by"), main
  income, and **split into two** (two contracts at one company; split automatically when several
  bookings fall on the same day).
- **Budgets cover all spending of their category**, recurring payments included (Housing with a
  1 700 € budget: the rent counts). Recurring payments still due are counted once, as fixed costs —
  only the rest of the budget is set aside. Setting a budget below the category's confirmed recurring
  payments per month asks first (it would be exceeded every cycle). Tapping a budget or category opens
  its page: spending this cycle (recurring / other), the bookings in it, and "＋ Add bookings to this
  budget" (move bookings from other categories).
- **Budgets** per cycle and category. The budgets tab lists every category with its monthly average
  (last 3 complete months, recurring payments included) and this cycle's spending; tapping one
  opens the budget dialog: take the average or this cycle as the amount, type your own, −10 % / +10 %.
  The amount is set with a **slider**: the part covered by recurring payments is shaded, markers show
  the average and this cycle's spending; the phone ticks when the slider crosses one, and it snaps to
  a marker when released near it. The budget page lists the **money back** for payments of the
  category (expected, received, what counts).
  "Use average spending as budgets" sets them all at once (not for "Other" or categories with only
  recurring payments, like rent or insurance).
- **Categories**: "Reimbursements" (incoming Wero payments, refunds, Erstattung) counts as money in,
  not as spending. New categories can be created in every category picker. **Review** (⋮, overview
  note or the Transactions chip) lists the bookings in "Other" by counterparty; one tap sets the
  category for all of them.
- **Transactions** sort by date, amount or name (both directions) and filter by category, period, incoming / outgoing, not in the
  Spielraum, money back, and **📅 Planned** (all planned and expected entries, any date: open, matched / done / closed, with
  their status). Search matches name, purpose, category or an amount ("45", "45,50", "-45", "1.600").
- **In the Spielraum or not** (booking page → "In the Spielraum"; per booking, per counterparty and
  direction, or per category under ⋮ → Categories):
  - *Not in the Spielraum*: e.g. tax refunds (default for the new category "Tax refunds") — stays in
    the balance and in liquidity;
  - **Money expected back** (booking → "Expect money back…"): all or part of a payment comes back
    (rental-car deposit, returned goods, friends paying their share, business trip). Only the part that
    does not come back counts (also in its budget); the money that comes back does not count. It is
    matched automatically when one booking fits (±15 %), or by hand (several bookings, e.g. friends
    one by one). "Close — no more is coming": the missing part counts in the cycle it was closed.
    Liquidity shows what is still to come back; overdue ones get a to-do chip. (Replaces the
    "Reimbursable" setting of 1.0; existing ones were converted.)
- **Planned payments** (Overview → ＋ Plan): a purchase or expected income on a date. Counts like a
  fixed cost in the cycle it is due in (optionally on one account: only bookings there match; on an
  account that is not counted it stays out) until a booking with a similar amount (±15 %, three weeks
  before to 30 days after; optional name hint) is found; "✕ Not this" if the match is wrong;
  "Match a booking…" (suggestions within 5 %, or search); "Mark as done" for cash. **Save up for it** spreads the amount over the days until
  the date (each cycle sets aside its share); the purchase is then paid from those savings and stays
  out of the Spielraum. Open plans are in the lowest point and the 6-month forecast.
- **⋮ → Categories**: how each category enters the Spielraum; rename / delete your own categories;
  **Text rules**: changing a category offers "All similar bookings (text rule)…" with a suggested
  pattern (counterparty + the word that tells this kind of booking apart, e.g. `huk.*coburg.*hausrat`),
  editable, with a live count and preview. Text rules come before counterparty rules.
- **Review with an AI**: Review "Other" → "Share for AI…" shares the open counterparties (largest
  first, at most 150 / ~40 000 characters; names, cleaned purposes without IBANs and reference
  numbers, amounts) with the expected JSON answer. Paste the answer with "Import AI answer" or share
  it back to Spielraum; a preview lists the assignments (and new categories) before they become rules.
- **Due this cycle** (Recurring tab, or tap "Fixed costs still due" / "Income still expected"):
  exactly the items behind those numbers, overdue ones included. A payment the export should
  contain but does not ("not found") keeps counting until it is booked or confirmed as **skipped**.
- **Make recurring**: from a booking ("Make recurring…", choose the period) or without a booking
  yet (name, name in the booking, amount, period, first date). Once the detection finds the same
  series, it becomes that item and keeps your settings.
- **Manual bookings** (Transactions → ＋ Booking): cash or not exported yet; a later import with the
  same booking offers to replace it. Editable from the booking page. A date in the future makes it an
  expected entry (📅 Planned, on its account) instead: it is not in today's balance, it counts on its
  date and is matched to the real booking. "✕ Clear all" resets all filters of a view.
- **Recurring payments by hand**: a booking page offers "＋ Add to a recurring payment…" or "Not part
  of …"; a recurring payment's page offers "＋ Add a missing booking". Both have a search field; the
  search also finds bookings now counted for another recurring payment (they move).
- **Carry-over of budgets** (banner on the Budgets tab; per budget on its page): an overrun at the end of a
  cycle makes the next budget(s) smaller and is made up in the Spielraum (line "Budget overruns"), so
  the cycle ends that much better off; with "Overruns and leftovers", money left makes the next
  budget(s) bigger and comes from the earlier cycle (line "Budget leftover"). Spread over 1–3 cycles.
  On: applied when a new cycle starts and its data is complete (Undo on the budget's page). Off: a
  to-do chip "Budgets of Oct: decide" lists the results to carry (next cycle, 2 or 3 cycles) or not.
- **Category history**: the budget / category page shows all spending of the category for the last
  six cycles — recurring payments grey, other spending on top — against the budget line.
- **Which bookings belong to a recurring payment** (monthly and longer) is learned from its bookings on
  every refresh: one booking per period near the usual day; for a fixed amount (the same in at least
  half of them) other amounts only when they repeat (a price change), not once in between; and a word
  of the booking text its bookings share but the counterparty's other bookings lack (e.g. a
  "Deutschlandticket" subscription vs. single tickets from DB). The page shows what it is recognised
  by, and a **Left out** list with the reason and "＋ Add". **Select** on its bookings: remove (taken
  out, not deleted), move to another recurring payment, or make a new one from them; the recognition
  learns from what you take out.
- **Category of a recurring payment**: its page → category; all its bookings (also future ones)
  follow.
- **Several contracts with one company** become separate recurring items: by SEPA mandate reference,
  else by amount (as many groups as bookings on one day); the parts' amount ranges never overlap.
- **Overview lines open their bookings**: tapping "Income received", "Fixed costs paid", "Variable
  spending", "Planned, paid", "Transfers" or the "Not in the Spielraum" note lists exactly the bookings
  behind that number. Transactions can also be filtered by "Spielraum" (counted / not / reimbursable).
- **Liquidity chart on the overview**: the whole cycle, real balance up to today, projection after;
  planned payments are marked (also in the 6-month forecast).
- **Bookings**: full-screen page with category (one booking or all from the counterparty), the
  counterparty's amounts over time, and all its bookings.
- **Backup**: ⋮ → Back up data writes an AES-256 encrypted ZIP (WinZip AE-2, opens in 7-Zip) to
  `Download/Spielraum`; automatic backup after an import (once a day) once a password is set;
  ⋮ → Restore backup.
- **Links** (⋮ → Links for AI assistants): `spielraum://plan?name=Bike&amount=-1000&date=2027-04-01&saveup=1`
  adds a planned payment (positive amount: expected income), `spielraum://booking?date=…&amount=…&name=…`
  a manual booking. Open the link, or share / copy text with such links to Spielraum; a dialog lists
  what will be added first. Links never change or delete anything.
- **Profiles and demo data** (⋮ → Profiles, or "Try with demo data" on a fresh install): separate
  databases. The demo profile holds the test data of the unit tests (Volksbank + Revolut, six months
  up to the day it was made) plus budgets, plans and money expected back; "Reset demo data to today"
  regenerates it. With several profiles the title shows the active one (tap to switch). Backups cover
  the active profile; demo profiles are not backed up automatically. The log notes the profile kind
  and the demo date, never data.
- **Log for bug reports**: ⋮ → Share log saves `Download/Spielraum/spielraum-log-….txt` (events,
  counts, errors, crashes, logcat; no names, IBANs or amounts) and opens the share sheet.

Data lives in the app's private storage (`/data/data/app.spielraum/databases/spielraum.db`); it
is deleted on uninstall. Updates keep it as long as the APK is signed with the same key
(see SETUP.md for the signing key).

## Bank connections

Both banks are imported from manual exports. Direct API access (PSD2) needs a licensed account
information service or a registered developer/aggregator account. FinTS/HBCI (Volksbank) needs a
registered product ID. So this version uses file exports only.

## Build and test

```bash
export ANDROID_SDK=/path/to/android-sdk JAVA_HOME=/path/to/jdk-17 KOTLIN_HOME=/path/to/kotlinc   # see SETUP.md
./test.sh     # JVM tests of src/app/spielraum/core (parsers, categories, detection, forecast)
./build.sh    # → build/spielraum-<version>.apk
```

Signing: `build.sh` needs the release keystore (SETUP.md); `./build.sh --new-key` makes a new key for a fresh install.

Layout: `src/app/spielraum/core` is pure Kotlin (no Android) and is tested on the JVM;
`src/app/spielraum/app` is the Android UI (built in code), the SQLite store and the log.
