# Spielraum – planned changes

Collected feedback, newest at the bottom.

**Status 1.11:** same as the web app: pots (💰 tab) replace saving up, budget carry-over, deficit repayment plans
and money set aside (migrated on the first start); balancing pots make a budget overrun up later; budget history;
red required fields; sync every 2 minutes in the foreground; `data_format` 2 — backups and sync files from a newer
version are refused.

**Status 1.10:** same as the web app: Trade Republic import (same booking ids), sync between devices through
your own WebDAV server (encrypted backup file; INTERNET permission only for this, off by default),
adjustable reminders (per bank, per investment, backup), "What's new" after updates (from
`pwa/src/news/*.json`), and asking how a new account is used (everyday / saving & investing).

**Status 1.7:** money set aside (💰 reserves: put an incoming booking or an expected gift aside, it stays in the balance but not in the Spielraum; release parts later)
and the year's result / deficit (📉 income against spending per cycle since 1 January, pay a deficit back over several cycles, saving ideas). Same logic and
same stored data (`reserve:*`, `deficit:*`, `plan_aside:*` settings) as the web app, so backups move between both.

**Status 1.6:** budget carry-over (overruns, optionally leftovers; spread over 1–3 cycles; automatic or
decided per budget at the end of a cycle; Spielraum lines "Budget overruns" / "Budget leftover").

**Status 1.5:** fix: a manual booking dated in the future counted in today's balance — it is now an
expected entry; plans can be on an account; manual bookings can be edited.

**Status 1.4:** recurring payments learn their bookings (usual amount, one per period, shared word);
select bookings on a recurring payment to remove / move / make a new one; "Left out" list.

**Status 1.3:** money back on the budget page; budget slider with markers and haptic ticks;
category of a recurring payment for all its bookings.

**Status 1.2:** budgets cover all spending of their category (recurring payments too); warning when a
budget is below the category's recurring payments; suggestions skip categories with only recurring payments.

**Status 1.1:** search in the booking pickers; money expected back (partial refunds) merged with
planned payments; "📅 Planned" filter in Transactions with matching by hand (5 % suggestions);
spielraum:// links; category bars with fixed and variable part; profiles with demo data.

**Status 1.0:** everything below was implemented in 1.0 (the add buttons inside the tabs were removed
in favour of the top bar; "Back up data" also stays in the ⋮ menu for backups at any time).

## Recurring tab: filter "Due this cycle"

- **Why:** On the overview, "Fixed costs still due" (and "Income still expected") open the
  Recurring tab, which then lists everything. It should show only what makes up that number.
- **What:** A filter chip on the Recurring tab, **"Due this cycle"**: only items with a payment
  still open between today and the cycle's end (before the next main income is expected).
  - The source is `Forecast.dues` with state `OPEN`, i.e. exactly the items behind "Fixed costs
    still due" and "Income still expected".
  - Show each item's due date in the row.
  - The sum in the section header equals the overview number.
- **Entry points:**
  - Tapping "Fixed costs still due" opens Recurring with the filter on (spending only).
  - Tapping "Income still expected" opens it with the filter on (income only).
  - A ✕ on the chip clears the filter, like the filters in Transactions.
- **Decided:**
  - **Overdue items are included** ("expected, not in the data yet": the expected date has passed,
    but the bank's newest export does not reach that far yet). They count in the Spielraum. Show
    them marked "overdue", with the expected date.
  - **Items not found in the data stay visible and keep counting** (see "Missing payments need a
    confirmation" below): shown as "not found — still counted", with their actions.

## Missing payments need a confirmation

- **Why:** Today a payment that is not in the data although the export covers its date (state
  MISSED: date + a few days' slack, no matching booking) is silently *not counted*. A skipped
  payment is the exception, not the rule. Dropping it without asking can make the Spielraum too high.
- **What (proposal):**
  - Such a payment **keeps counting** in the Spielraum and the forecast as "not found yet", until
    one of these happens:
    1. a booking from that counterparty appears (also a late one, or one added by hand), then it
       counts as paid; or
    2. the user confirms on the item: **"Skipped this time"** (only this date is dropped),
       **"Ended"** (sets the end date), or **"＋ Add a missing booking"** (it was booked under
       another name).
  - The overview shows a note "N payments not found in your data — check", leading to the
    Recurring tab with the "Due this cycle" filter.
  - Skipped dates are stored per item and date, so the decision survives new imports.
- **Replaces** the current rule "MISSED = not counted".

## Make a single booking recurring

- **Why:** A booking can only be added to an *existing* recurring payment. A new contract (only
  one booking so far) or a yearly payment seen once cannot be marked as recurring.
- **What:** On the booking page: **"Make recurring…"**
  - The user picks the period (weekly … yearly). The amount defaults to the booking's and can be
    changed.
  - The next date comes from this booking's date plus the period.
  - Creates a confirmed recurring item for this counterparty and direction. If the counterparty
    has bookings with different amounts, it uses an amount range around this booking (like a
    split part).
  - Later bookings from the same counterparty with a similar amount are matched automatically.
  - Once the detection finds the same series itself, the manual item and the detected one are one
    item (same key); the user's settings (amount, end date) are kept.
- **Also:** the same from the Recurring tab ("＋ Add recurring payment" → pick a booking), and for
  payments without any booking yet (rent of a new flat): name, amount, period, first date. That
  one is matched later by the name hint, like planned payments.

## Clear all filters at once

- **Why:** Several filters can be active (category, in/out, Spielraum, period, overview line,
  search, recurring "Due this cycle"), and each needs its own ✕.
- **What:** As soon as one filter is active, a **"✕ Clear all"** chip appears first in the filter
  row and clears all filters of that view at once. This applies to Transactions, Recurring
  ("Due this cycle", grouping stays), and the lists on the full-screen pages that have filters.
  - Leaving a view through a tab tap keeps its filters, as today. Only "Clear all" resets them.

## Top bar: the "add" button of the current tab, and quick actions

- **Why:** Adding things is done regularly but is spread over buttons in the tabs and the ⋮ menu.
  The top bar only has "＋ Import".
- **What (proposal):** The top bar shows, from left to right:
  `Spielraum` · **contextual add button** · **import icon (⤓)** · ⋮
  - The add button depends on the tab:

    | Tab | Button | Opens |
    |---|---|---|
    | Overview | ＋ Plan | plan a payment (also saving up) |
    | Recurring | ＋ Recurring | new recurring payment (see "Make a single booking recurring") |
    | Budgets | ＋ Budget | budget for a category (the existing dialog) |
    | Transactions | ＋ Booking | **new: manual booking** (cash, or something not exported yet) |

  - The import icon stays on every tab (import is the most frequent task).
  - The add buttons inside the tabs ("＋ Add budget", "＋ Plan a payment" …) can stay as a
    second way in, or go away to make room. To decide when building.
- **New: manual bookings** (Transactions → ＋ Booking): date, amount, counterparty, purpose,
  category and account (or "cash"). They count like imported bookings. They are marked "added by
  hand". If an import later contains the same booking (same account, amount ±1 €, date ±3 days,
  similar name), the app asks to replace the manual one with the imported one.

## Quick actions instead of the ⋮ menu: a "To do" strip on the overview

- **Why:** Regular tasks (import, review, confirm, update investments, back up) are in the ⋮ menu
  or in notes further down. The overview should say what is due, and one tap does it.
- **What (proposal):** A horizontal row of action chips right under the top bar of the overview.
  A chip only appears when something is due, with a count:
  - `⤓ Revolut 9 days old`: import, one chip per source (bank) that is stale
  - `↻ 3 to confirm`: recurring suggestions → Recurring "To review"
  - `? 2 not found`: payments not found in the data → Recurring "Due this cycle"
  - `🏷 14 in Other`: Review page (with "Share for AI")
  - `📈 Update Quirion`: investments older than 30 days → update dialog
  - `🔒 Back up`: no backup for 7 days → back up now
  - When nothing is due: one quiet chip "All up to date ✓".
- The notes further down on the overview that say the same thing go away; the strip replaces them.
- **The ⋮ menu then keeps only rare things:** Accounts & balances, Cycle, Categories & text rules,
  Restore backup, How to export, How the Spielraum is calculated, Share log, About, Delete all
  data. Wealth & liquidity is reached through its overview card.

## Stricter matching of recurring payments (done in 1.4)

- **Why:** Deutsche Bahn: the monthly 63 € ticket subscription also took one-off tickets (56 € …)
  from the same counterparty. Today a whole-counterparty item accepts any amount between half and
  twice its amount, on any date.
- **Proposal:** see the conversation of 2026-10-23 (amount pattern, one payment per period near its
  expected date, common reference text).
