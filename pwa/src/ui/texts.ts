export const EXPLAIN = `
The Spielraum is what you can still spend in this cycle and end it no poorer than you started it. It comes from the cycle's income, not from your balance:

  Income received
+ Income still expected (confirmed recurring income)
− Fixed costs paid
− Fixed costs still due (confirmed recurring payments)
− Variable spending so far
− Transfers to accounts that are not counted
− What is left of your budgets (a budget covers all of its category, recurring payments too; those still due are counted once, as fixed costs)
− Money set aside (reserved money, see Overview → Set aside)
− Budget overruns carried from earlier cycles (made up now) / + budget leftovers carried from earlier cycles
= Spielraum

If you spend exactly the Spielraum, your balance at the end of the cycle equals the balance at its start.

Planned payments (Overview → Planned) count in the cycle they are due in, until a matching booking appears. “Save up for it” spreads the amount over the days until its date instead: every cycle sets aside its share, and the purchase itself is then paid from those savings.

Some bookings are kept out of the Spielraum (open a booking → “In the Spielraum”), e.g. tax refunds (the default for the category Tax refunds). Money you expect back for a payment (deposit, business trip, returned goods, friends paying their share: open the payment → “Expect money back…”) stays out too — only the part that does not come back counts, and the money that comes back does not count. If less comes back and you close it, the missing part counts in that cycle. All of it stays in the balance and in Liquidity, which also shows what is still to come back.

The cycle runs from your main income to the day before the next one (or a calendar month / a fixed start day: ⋮ → Cycle).

Liquidity is shown separately: the balance at the start of the cycle, today, the lowest point until the cycle's end (fixed costs on their days, budgets spread over the days) and the expected balance at the end. A positive Spielraum with a negative lowest point means the money comes in too late.
`.trim()

export const HELP = `
Spielraum reads exports from your online banking. Export as long a period as possible (6–12 months) so recurring payments can be recognised. Overlapping exports are fine: bookings that are already there are skipped.

VOLKSBANK / VR BANK
In the online banking in the browser:
1. Open your Girokonto → Umsätze (transactions).
2. Set the period (e.g. the last 12 months) with the filter / search.
3. Use the export / download button and choose CSV. CAMT (XML or ZIP) also works.
4. Open the file with Spielraum (＋ Import, or drop it on the window).
The VR Banking app may also offer the export in the account's menu.

REVOLUT
In the Revolut app:
1. Open your EUR account on the home screen.
2. ⋯ (More) → Statement.
3. Choose “Excel” (this gives a CSV file), not PDF, and the period.
4. Save the file and use ＋ Import.
Each currency / pocket becomes its own account; only EUR accounts are counted.

OTHER BANKS
Most German banks can export CAMT.053 (XML) or a CSV with “Buchungstag” and “Betrag”; both usually work.

Not supported: PDF statements, MT940, Excel .xlsx.
`.trim()

export const STALE_DAYS = 7
