import { lang } from '../i18n'

const EXPLAIN_EN = `
The Spielraum is what you can still spend in this cycle without becoming poorer — what goes into your pots and what is still in your budgets is already taken off. It comes from the cycle's income, not from your balance:

  Income received
+ Income still expected (confirmed recurring income)
− Fixed costs paid
− Fixed costs still due (confirmed recurring payments)
− Spending in budgets so far (categories with a budget)
− What is still free in your budgets (a budget covers all of its category, recurring payments too; those still due are counted once, as fixed costs)
− Other variable spending (categories without a budget)
− Transfers to accounts that are not counted
− Deposits into pots (what you pay from a pot does not count here; what goes beyond what a pot can pay does)
+ Money taken out of a pot, or a budget overrun a balancing pot pays for now
= Spielraum

If you spend exactly the Spielraum, you end the cycle no poorer: your balance is then higher by what went into pots and what is left of your budgets (and lower by what a pot advanced) — that money is still there, it is just set aside.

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
4. Open the file with Spielraum (⤓ at the top right, or drop it on the window).
The VR Banking app may also offer the export in the account's menu.

REVOLUT
In the Revolut app:
1. Open your EUR account on the home screen.
2. ⋯ (More) → Statement.
3. Choose “Excel” (this gives a CSV file), not PDF, and the period.
4. Save the file and import it with ⤓.
Each currency / pocket becomes its own account; only EUR accounts are counted.

TRADE REPUBLIC
In the Trade Republic app:
1. Tap the profile icon at the top → Kontoauszüge (statements).
2. Transaktionsexport (transaction export), choose the period (e.g. since opening the account).
3. Tap “Erstellen” (create) and save or share the file.
4. Import it with ⤓.
Only euro bookings of the cash account are taken: card payments, transfers, interest, dividends and buys/sells (as savings & investing). The file has no balance; set it by hand if you like.

OTHER BANKS
Most German banks can export CAMT.053 (XML) or a CSV with “Buchungstag” and “Betrag”; both usually work.

Not supported: PDF statements, MT940, Excel .xlsx.
`.trim()

export const STALE_DAYS = 7

const EXPLAIN_DE = `
Der Spielraum ist der Betrag, den du in diesem Zyklus noch ausgeben kannst, ohne ärmer zu werden – was in deine Töpfe geht und was noch in deinen Budgets steht, ist schon abgezogen. Er ergibt sich aus den Einnahmen des Zyklus, nicht aus deinem Kontostand:

  Erhaltene Einnahmen
+ Noch erwartete Einnahmen (bestätigte wiederkehrende Einnahmen)
− Bezahlte Fixkosten
− Noch offene Fixkosten (bestätigte wiederkehrende Zahlungen)
− Ausgaben in Budgets bisher (Kategorien mit Budget)
− Was in deinen Budgets noch frei ist (ein Budget umfasst seine ganze Kategorie, auch wiederkehrende Zahlungen; noch offene zählen nur einmal, nämlich als Fixkosten)
− Sonstige variable Ausgaben (Kategorien ohne Budget)
− Umbuchungen auf Konten, die nicht mitzählen
− Einzahlungen in Töpfe (was du aus einem Topf bezahlst, zählt hier nicht; was über den Topf hinausgeht, schon)
+ Aus einem Topf herausgenommenes Geld, oder eine Budget-Überschreitung, die ein Ausgleichstopf jetzt bezahlt
= Spielraum

Gibst du genau den Spielraum aus, bist du am Ende des Zyklus nicht ärmer: Dein Kontostand ist dann um das höher, was in Töpfe ging und von den Budgets übrig ist (und um das niedriger, was ein Topf vorgestreckt hat) – dieses Geld ist noch da, nur schon verplant.

Geplante Zahlungen (Übersicht → Geplant) zählen in dem Zyklus, in dem sie fällig sind – bis eine passende Buchung auftaucht. Mit „Dafür ansparen“ wird der Betrag stattdessen auf die Tage bis zum Termin verteilt: Jeder Zyklus legt seinen Anteil zurück, und der Kauf wird später aus dem Angesparten bezahlt.

Manche Buchungen zählen nicht zum Spielraum (Buchung öffnen → „Im Spielraum“), z. B. Steuererstattungen (Standard für die Kategorie Steuererstattungen). Auch Geld, das du für eine Zahlung zurückerwartest (Kaution, Dienstreise, Rücksendung, Freunde zahlen ihren Anteil: Zahlung öffnen → „Rückzahlung erwarten…“), bleibt draußen: Es zählt nur der Teil, der nicht zurückkommt, und das zurückgezahlte Geld zählt nicht als Einnahme. Kommt weniger zurück und du schließt die Rückzahlung ab, zählt der fehlende Teil in diesem Zyklus. Im Kontostand und in der Liquidität ist alles enthalten; dort siehst du auch, was noch zurückkommt.

Der Zyklus läuft von deiner Haupteinnahme bis zum Tag vor der nächsten (oder einen Kalendermonat lang bzw. ab einem festen Starttag: ⋮ → Zyklus).

Die Liquidität wird getrennt angezeigt: der Kontostand zu Beginn des Zyklus, heute, der Tiefpunkt bis zum Zyklusende (Fixkosten an ihren Tagen, Budgets über die Tage verteilt) und der erwartete Kontostand am Ende. Ist der Spielraum positiv, der Tiefpunkt aber negativ, kommt das Geld zu spät.
`.trim()

const HELP_DE = `
Spielraum liest Exporte aus deinem Online-Banking. Exportiere einen möglichst langen Zeitraum (6–12 Monate), damit wiederkehrende Zahlungen erkannt werden. Überlappende Exporte sind kein Problem: Buchungen, die schon da sind, werden übersprungen.

VOLKSBANK / VR BANK
Im Online-Banking im Browser:
1. Girokonto → Umsätze öffnen.
2. Über Filter / Suche den Zeitraum einstellen (z. B. die letzten 12 Monate).
3. Über „Export“ bzw. „Download“ das Format CSV wählen. CAMT (XML oder ZIP) geht auch.
4. Die Datei in Spielraum öffnen (⤓ oben rechts oder Datei ins Fenster ziehen).
Auch in der VR-Banking-App gibt es den Export eventuell im Menü des Kontos.

REVOLUT
In der Revolut-App:
1. Auf dem Startbildschirm dein EUR-Konto öffnen.
2. ⋯ (Mehr) → Kontoauszug.
3. „Excel“ wählen (das ergibt eine CSV-Datei, kein PDF) und den Zeitraum festlegen.
4. Die Datei speichern und in Spielraum mit ⤓ importieren.
Jede Währung und jeder Pocket wird ein eigenes Konto; nur EUR-Konten zählen.

TRADE REPUBLIC
In der Trade-Republic-App:
1. Oben auf das Profilsymbol tippen → Kontoauszüge.
2. Transaktionsexport wählen und den Zeitraum festlegen (z. B. seit Kontoeröffnung).
3. Auf „Erstellen“ tippen und die Datei speichern oder teilen.
4. Mit ⤓ importieren.
Übernommen werden nur Euro-Buchungen des Verrechnungskontos: Kartenzahlungen, Überweisungen, Zinsen, Dividenden sowie Käufe und Verkäufe (als Sparen & Anlegen). Die Datei enthält keinen Kontostand; du kannst ihn von Hand eintragen.

ANDERE BANKEN
Die meisten deutschen Banken können CAMT.053 (XML) oder eine CSV-Datei mit „Buchungstag“ und „Betrag“ exportieren; beides funktioniert in der Regel.

Nicht unterstützt: PDF-Kontoauszüge, MT940, Excel-Dateien (.xlsx).
`.trim()

/** the help texts in the current language */
export const explain = () => (lang === 'de' ? EXPLAIN_DE : EXPLAIN_EN)
export const help = () => (lang === 'de' ? HELP_DE : HELP_EN)
