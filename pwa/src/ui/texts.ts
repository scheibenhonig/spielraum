import { lang } from '../i18n'

const EXPLAIN_EN = `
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

const HELP_EN = `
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

const EXPLAIN_DE = `
Der Spielraum ist das, was du in diesem Zyklus noch ausgeben kannst und ihn trotzdem nicht ärmer beendest, als du ihn begonnen hast. Er ergibt sich aus den Einnahmen des Zyklus, nicht aus deinem Kontostand:

  Erhaltene Einnahmen
+ Noch erwartete Einnahmen (bestätigte wiederkehrende Einnahmen)
− Bezahlte Fixkosten
− Noch offene Fixkosten (bestätigte wiederkehrende Zahlungen)
− Variable Ausgaben bisher
− Umbuchungen auf Konten, die nicht mitzählen
− Was von deinen Budgets übrig ist (ein Budget umfasst seine ganze Kategorie, auch wiederkehrende Zahlungen; noch offene zählen nur einmal, als Fixkosten)
− Zurückgelegtes Geld (siehe Übersicht → Zurückgelegt)
− Budget-Überschreitungen aus früheren Zyklen (werden jetzt ausgeglichen) / + übertragene Budget-Reste
= Spielraum

Gibst du genau den Spielraum aus, ist dein Kontostand am Ende des Zyklus so hoch wie zu Beginn.

Geplante Zahlungen (Übersicht → Geplant) zählen in dem Zyklus, in dem sie fällig sind, bis eine passende Buchung auftaucht. „Dafür ansparen“ verteilt den Betrag stattdessen auf die Tage bis zum Termin: Jeder Zyklus legt seinen Anteil zurück, und der Kauf wird dann aus diesem Ersparten bezahlt.

Manche Buchungen bleiben außerhalb des Spielraums (Buchung öffnen → „Im Spielraum“), z. B. Steuererstattungen (Standard für die Kategorie Steuererstattungen). Geld, das du für eine Zahlung zurückerwartest (Kaution, Dienstreise, Rücksendung, Freunde zahlen ihren Anteil: Zahlung öffnen → „Rückzahlung erwarten…“), bleibt ebenfalls draußen — nur der Teil, der nicht zurückkommt, zählt, und das zurückkommende Geld zählt nicht. Kommt weniger zurück und du schließt es ab, zählt der fehlende Teil in diesem Zyklus. Alles bleibt im Kontostand und in der Liquidität, die auch zeigt, was noch zurückkommt.

Der Zyklus läuft von deiner Haupteinnahme bis zum Tag vor der nächsten (oder ein Kalendermonat / ein fester Starttag: ⋮ → Zyklus).

Die Liquidität wird getrennt gezeigt: der Kontostand zu Beginn des Zyklus, heute, der Tiefpunkt bis zum Zyklusende (Fixkosten an ihren Tagen, Budgets über die Tage verteilt) und der erwartete Kontostand am Ende. Ein positiver Spielraum mit negativem Tiefpunkt heißt: Das Geld kommt zu spät.
`.trim()

const HELP_DE = `
Spielraum liest Exporte aus deinem Online-Banking. Exportiere einen möglichst langen Zeitraum (6–12 Monate), damit wiederkehrende Zahlungen erkannt werden. Überlappende Exporte sind kein Problem: Buchungen, die schon da sind, werden übersprungen.

VOLKSBANK / VR BANK
Im Online-Banking im Browser:
1. Girokonto → Umsätze öffnen.
2. Den Zeitraum einstellen (z. B. die letzten 12 Monate), über Filter / Suche.
3. Über den Export-/Download-Knopf CSV wählen. CAMT (XML oder ZIP) geht auch.
4. Die Datei in Spielraum öffnen (＋ Import oder ins Fenster ziehen).
Die VR-Banking-App bietet den Export eventuell auch im Menü des Kontos an.

REVOLUT
In der Revolut-App:
1. Das EUR-Konto auf dem Startbildschirm öffnen.
2. ⋯ (Mehr) → Kontoauszug.
3. „Excel“ wählen (das ergibt eine CSV-Datei), nicht PDF, und den Zeitraum.
4. Die Datei speichern und ＋ Import nutzen.
Jede Währung / jeder Pocket wird ein eigenes Konto; nur EUR-Konten zählen.

ANDERE BANKEN
Die meisten deutschen Banken können CAMT.053 (XML) oder eine CSV mit „Buchungstag“ und „Betrag“ exportieren; beides funktioniert meist.

Nicht unterstützt: PDF-Kontoauszüge, MT940, Excel (.xlsx).
`.trim()

/** the help texts in the current language (the page reloads when the language changes) */
export const EXPLAIN = lang === 'de' ? EXPLAIN_DE : EXPLAIN_EN
export const HELP = lang === 'de' ? HELP_DE : HELP_EN
