package app.spielraum.app

/** German texts of the app (generated from the web app's src/de.ts and reviewed): English key, tab, German text. */
object De {
    fun texts(): Map<String, String> {
        val out = HashMap<String, String>(1200)
        for (line in DATA.lineSequence()) {
            val i = line.indexOf('\t')
            if (i <= 0) continue
            out[unescape(line.substring(0, i))] = unescape(line.substring(i + 1))
        }
        return out
    }

    private fun unescape(s: String): String = if ('\\' !in s) s else buildString {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) { 'n' -> append('\n'); 't' -> append('\t'); else -> append(s[i + 1]) }
                i += 2
            } else { append(c); i++ }
        }
    }

    fun rules(): List<Pair<Regex, String>> = listOf(
        Regex("""^different amount \(usually (.+)\)$""") to "anderer Betrag (sonst \$1)",
        Regex("""^text differs \(no “(.+)”\)$""") to "anderer Text (ohne „\$1“)",
        Regex("""^(.+) is a PDF\. PDF statements cannot be read; please export CSV \(or CAMT\) instead\.$""") to "\$1 ist ein PDF. PDF-Kontoauszüge lassen sich nicht lesen; bitte exportiere stattdessen CSV (oder CAMT).",
        Regex("""^(.+) looks like MT940\. Please export CSV or CAMT instead\.$""") to "\$1 sieht nach MT940 aus. Bitte exportiere stattdessen CSV oder CAMT.",
        Regex("""^(.+): unknown format\. Supported: Volksbank CSV, Revolut CSV, CAMT XML\.$""") to "\$1: unbekanntes Format. Unterstützt werden Volksbank-CSV, Revolut-CSV und CAMT-XML.",
        Regex("""^XML file could not be read: (.*)$""") to "Die XML-Datei konnte nicht gelesen werden: \$1",
        Regex("""^The ZIP file could not be read: (.*)$""") to "Die ZIP-Datei konnte nicht gelesen werden: \$1",
        Regex("""^Not a Spielraum backup \((.*)\)$""") to "Kein Spielraum-Backup (\$1)",
        Regex("""^Plan: (.*) on (\d{4}-\d{2}-\d{2}) \(save up\)$""") to "Plan: \$1 am \$2 (ansparen)",
        Regex("""^Plan: (.*) on (\d{4}-\d{2}-\d{2})$""") to "Plan: \$1 am \$2",
        Regex("""^Expected: (.*) on (\d{4}-\d{2}-\d{2})$""") to "Erwartet: \$1 am \$2",
        Regex("""^Booking: (.*) on (\d{4}-\d{2}-\d{2}) \(cash\)$""") to "Buchung: \$1 am \$2 (bar)",
        Regex("""^Booking: (.*) on (\d{4}-\d{2}-\d{2})$""") to "Buchung: \$1 am \$2",
        Regex("""^Link (\d+): “(.+)” is missing$""") to "Link \$1: „\$2“ fehlt",
        Regex("""^Link (\d+): amount “(.*)” is not a number$""") to "Link \$1: Betrag „\$2“ ist keine Zahl",
        Regex("""^Link (\d+): date “(.*)” is not a date$""") to "Link \$1: Datum „\$2“ ist kein Datum",
        Regex("""^Link (\d+): unknown kind “(.*)” \(plan or booking\)$""") to "Link \$1: unbekannte Art „\$2“ (plan oder booking)",
        Regex("""^(.+): category “(.+)” is unknown, using Other$""") to "\$1: Kategorie „\$2“ ist unbekannt, nehme Sonstiges",
        Regex("""^(.+): account “(.+)” not found, any account$""") to "\$1: Konto „\$2“ nicht gefunden, beliebiges Konto",
        Regex("""^(.+): account “(.+)” not found, using Cash$""") to "\$1: Konto „\$2“ nicht gefunden, nehme Bargeld",
        Regex("""^unknown item (.*)$""") to "unbekannter Eintrag \$1",
        Regex("""^unknown category “(.*)” for (.+)$""") to "unbekannte Kategorie „\$1“ für \$2"
    )

    private val DATA = """
Language	Sprache
Automatic (phone: {0})	Automatisch (Handy: {0})
Spielraum	Spielraum
Overview	Übersicht
Recurring	Wiederkehrend
Budgets	Budgets
Transactions	Umsätze
Accounts & balances	Konten & Kontostände
Cycle (what a “month” is)	Zyklus (was ein „Monat“ ist)
Categories & text rules	Kategorien & Textregeln
Set aside & deficit	Zurückgelegt & Defizit
Profiles (e.g. demo data)…	Profile (z. B. Demodaten)…
Back up data	Daten sichern
Restore backup	Backup wiederherstellen
How to export from your bank	So exportierst du von deiner Bank
How to export	So exportierst du
How the Spielraum is calculated	So wird der Spielraum berechnet
The Spielraum	Der Spielraum
Links for AI assistants	Links für KI-Assistenten
Share log	Protokoll teilen
About	Über
Delete all data	Alle Daten löschen
Delete all data?	Alle Daten löschen?
All imported transactions, accounts, budgets, plans and decisions are deleted from this phone. Settings and the backup password stay.	Alle importierten Umsätze, Konten, Budgets, Pläne und Entscheidungen werden von diesem Handy gelöscht. Einstellungen und das Backup-Passwort bleiben erhalten.
Delete	Löschen
Cancel	Abbrechen
Spielraum {0}	Spielraum {0}
Tracks your fixed costs and shows how much you can still spend in this cycle.\n\n	Behält deine Fixkosten im Blick und zeigt, wie viel du in diesem Zyklus noch ausgeben kannst.\n\n
All data stays on this phone (app storage, deleted when the app is uninstalled): the app has no internet permission. 	Alle Daten bleiben auf diesem Handy (App-Speicher, wird beim Deinstallieren gelöscht): Die App hat keine Internetberechtigung. 
Data comes only from bank exports you import (Volksbank CSV, Revolut CSV, CAMT XML).\n\n	Daten stammen nur aus Kontoexporten, die du importierst (Volksbank CSV, Revolut CSV, CAMT XML).\n\n
Backups: ⋮ → Back up data (password-protected ZIP in Download/Spielraum).\n\nFor problems: ⋮ → Share log, and send the file.	Backups: ⋮ → Daten sichern (passwortgeschütztes ZIP in Download/Spielraum).\n\nBei Problemen: ⋮ → Log teilen und die Datei senden.
  (demo)	  (Demo)
＋ New empty profile…	＋ Neues leeres Profil…
＋ Demo profile (test data)	＋ Demo-Profil (Testdaten)
Profiles	Profile
New profile	Neues Profil
Name, e.g. Household	Name, z. B. Haushalt
Help	Hilfe
Each profile has its own data (bookings, decisions, budgets, plans, backup password). 	Jedes Profil hat seine eigenen Daten (Buchungen, Entscheidungen, Budgets, Pläne, Backup-Passwort). 
The demo profile is filled with test data relative to the day it was made; “Reset demo data” makes it current again. 	Das Demo-Profil enthält Testdaten, bezogen auf den Tag der Erstellung; „Demodaten zurücksetzen“ aktualisiert sie wieder. 
Use it to try things out, or to describe a problem so it can be reproduced. Your own data is never touched.	Nutze es zum Ausprobieren oder um ein Problem zu beschreiben, damit es nachvollzogen werden kann. Deine eigenen Daten werden nie angerührt.
Switch to {0}	Zu {0} wechseln
Rename…	Umbenennen…
Rename	Umbenennen
Name	Name
Reset demo data to today	Demodaten auf heute zurücksetzen
Delete…	Löschen…
Delete the profile {0}?	Profil {0} löschen?
All its data is deleted from this phone.	Alle Daten darin werden von diesem Handy gelöscht.
Demo profile	Demo-Profil
There is a demo profile already. Switch to it and reset its data to today?	Es gibt bereits ein Demo-Profil. Zu diesem wechseln und seine Daten auf heute zurücksetzen?
Reset and open	Zurücksetzen und öffnen
Demo	Demo
Creating demo data …	Demodaten werden erstellt …
\n\nOpen such a link on this phone, or share / copy the text with the links to Spielraum. 	\n\nÖffne so einen Link auf diesem Handy oder teile / kopiere den Text mit den Links zu Spielraum. 
You always see what will be added first.	Du siehst immer zuerst, was hinzugefügt wird.
Copy format	Format kopieren
Spielraum links	Spielraum-Links
Copied	Kopiert
Close	Schließen
\n\nNot added:\n	\n\nNicht hinzugefügt:\n
Spielraum link	Spielraum-Link
Nothing to add.\n\n	Nichts hinzuzufügen.\n\n
Add to “{0}”?	Zu „{0}“ hinzufügen?
Add from the link?	Aus dem Link hinzufügen?
Add	Hinzufügen
Add all {0}	Alle {0} hinzufügen
{0} confirmed), {1} budgets, 	{0} bestätigt), {1} Budgets, 
cycle {0} {1}..{2}, {3}	Zyklus {0} {1}..{2}, {3}
Something went wrong	Etwas ist schiefgelaufen
Could not save	Speichern fehlgeschlagen
Spielraum · {0}	Spielraum · {0}
＋ Plan	＋ Planen
＋ Recurring	＋ Wiederkehrend
＋ Budget	＋ Budget
＋ Booking	＋ Buchung
Loading …	Lädt …
This cycle	Dieser Zyklus
Welcome to Spielraum	Willkommen bei Spielraum
\nImport an export of your account transactions (Volksbank CSV, Revolut CSV or CAMT XML). 	\nImportiere einen Export deiner Kontoumsätze (Volksbank CSV, Revolut CSV oder CAMT XML). 
Spielraum finds your recurring payments, you confirm them, and it shows how much you can still spend in this cycle.\n\n	Spielraum findet deine wiederkehrenden Zahlungen, du bestätigst sie, und zeigt, wie viel du in diesem Zyklus noch ausgeben kannst.\n\n
Tip: export 6–12 months so recurring payments can be recognised.\n	Tipp: Exportiere 6–12 Monate, damit wiederkehrende Zahlungen erkannt werden können.\n
Import bank export	Bank-Export importieren
How to export from my bank	So exportierst du von meiner Bank
Restore a backup	Backup wiederherstellen
Try with demo data	Mit Demodaten ausprobieren
The demo opens as a separate profile; your own data stays apart (⋮ → Profiles).	Die Demo öffnet sich als eigenes Profil; deine eigenen Daten bleiben getrennt (⋮ → Profile).
salary to salary ({0})	Gehalt bis Gehalt ({0})
calendar month (no main income yet)	Kalendermonat (noch keine Haupteinnahme)
calendar month	Kalendermonat
from day {0}	ab Tag {0}
Spielraum until {0}	Spielraum bis {0}
of {0} income	von {0} Einnahmen
≈ {0} per day for {1} days	≈ {0} pro Tag für {1} Tage
This cycle costs more than it brings in	Dieser Zyklus kostet mehr, als er einbringt
What you can still spend and end the cycle no poorer than you started it.	So viel kannst du noch ausgeben und beendest den Zyklus trotzdem nicht ärmer, als du ihn begonnen hast.
How it is calculated · {0}	So wird es berechnet · {0}
Income received	Erhaltene Einnahmen
salary, refunds, other money in	Gehalt, Rückzahlungen, sonstiger Geldeingang
Income still expected	Noch erwartete Einnahmen
confirmed recurring income	bestätigte wiederkehrende Einnahmen
Fixed costs paid	Fixkosten bezahlt
Fixed costs still due	Fixkosten noch offen
Variable spending so far	Variable Ausgaben bisher
Planned, paid	Geplant, bezahlt
Planned, still due	Geplant, noch offen
Saving up	Ansparen
share of this cycle for planned purchases	Anteil dieses Zyklus für geplante Käufe
Transfers to other accounts	Umbuchungen auf andere Konten
accounts not counted, e.g. savings	Konten, die nicht gezählt werden, z. B. Sparkonten
Money back that did not come	Ausgebliebene Rückzahlungen
refunds closed with less than expected	Rückzahlungen mit weniger als erwartet abgeschlossen
Budget overruns	Budget-Überschreitungen
made up from earlier cycles: {0}	aus früheren Zyklen ausgeglichen: {0}
Budget leftover	Budget-Rest
carried from earlier cycles: {0}	aus früheren Zyklen übertragen: {0}
Set aside for budgets	Für Budgets zurückgelegt
what is left of your budgets	was von deinen Budgets übrig ist
Not in the Spielraum: {0} (tax refunds, money expected back) — still in the balance.	Nicht im Spielraum: {0} (Steuererstattungen, erwartete Rückzahlungen) — weiterhin im Kontostand.
Cycle: {0}	Zyklus: {0}
Liquidity	Liquidität
Balance at cycle start	Kontostand zu Zyklusbeginn
on {0}, before its bookings	am {0}, vor den Buchungen
Balance today	Kontostand heute
{0} account{1} · data as of {2}	{0} {1:Konto|Konten} · Daten vom {2}
Lowest point	Tiefpunkt
on {0} · with fixed costs and budgets	am {0} · mit Fixkosten und Budgets
Expected at cycle end	Erwartet zum Zyklusende
if you spend nothing beyond fixed costs and budgets	wenn du über Fixkosten und Budgets hinaus nichts ausgibst
Not in the Spielraum	Nicht im Spielraum
this cycle: tax refunds, money expected back	in diesem Zyklus: Steuererstattungen, erwartete Rückzahlungen
Still to come back	Steht noch aus
Forecast for 6 months	Prognose für 6 Monate
balance with recurring payments and budgets	Kontostand mit wiederkehrenden Zahlungen und Budgets
Your balance is expected to go below zero on {0}, before money comes in. 	Dein Kontostand wird am {0} voraussichtlich unter null fallen, bevor Geld eingeht. 
The Spielraum may be positive, but there is not enough money on the account at that time.	Der Spielraum kann positiv sein, aber zu diesem Zeitpunkt ist nicht genug Geld auf dem Konto.
 · {0} set aside	 · {0} zurückgelegt
Planned & expected   ·   all ›	Geplant & erwartet   ·   alle ›
Fixed costs & income this cycle	Fixkosten & Einnahmen in diesem Zyklus
No confirmed recurring payments yet.	Noch keine bestätigten wiederkehrenden Zahlungen.
Nothing in this cycle.	Nichts in diesem Zyklus.
Salary to salary — 	Gehalt bis Gehalt — 
no main income yet	noch keine Haupteinnahme
Calendar month (1st to last day)	Kalendermonat (1. bis letzter Tag)
Fixed start day	Fester Starttag
 (day {0})	 (Tag {0})
Cycle	Zyklus
Automatic: largest monthly income ≥ {0}	Automatisch: größte monatliche Einnahme ≥ {0}
Main income	Haupteinnahme
Day of the month the cycle starts (1–31):	Tag im Monat, an dem der Zyklus startet (1–31):
Recurring income	Wiederkehrende Einnahmen
 / month	 / Monat
Fixed costs	Fixkosten
Left after fixed costs	Übrig nach Fixkosten
Group by	Gruppieren nach
Income / spending	Einnahmen / Ausgaben
Status	Status
Category	Kategorie
✕ Clear all	✕ Alle löschen
Due this cycle: payments ▾	Fällig in diesem Zyklus: Zahlungen ▾
Due this cycle: income ▾	Fällig in diesem Zyklus: Einnahmen ▾
Due this cycle ▾	Fällig in diesem Zyklus ▾
Due this cycle	Fällig in diesem Zyklus
Due this cycle (until {0})	Fällig in diesem Zyklus (bis {0})
Payments and income	Zahlungen und Einnahmen
Payments only	Nur Zahlungen
Income only	Nur Einnahmen
Off	Aus
Due until {0} ({1}) · {2}	Fällig bis {0} ({1}) · {2}
Nothing still due in this cycle.	In diesem Zyklus steht nichts mehr an.
Not counted ({0})	Nicht gezählt ({0})
Overdue: the date has passed but the bank's newest export does not reach it yet. Not found: the export covers the 	Überfällig: Das Datum ist vorbei, aber der neueste Export der Bank reicht noch nicht so weit. Nicht gefunden: Der Export deckt das 
date, but no booking is there — still counted until it is booked or you confirm it was skipped.	Datum ab, aber dort ist keine Buchung – sie wird weiter gezählt, bis sie gebucht oder als übersprungen bestätigt wird.
No recurring payments recognised yet. They need at least 3 monthly bookings (2 for yearly ones) — 	Noch keine wiederkehrenden Zahlungen erkannt. Sie brauchen mindestens 3 monatliche Buchungen (2 bei jährlichen) – 
import a longer period (6–12 months).	importiere einen längeren Zeitraum (6–12 Monate).
{0} new item{1} to review (✓ confirm, ✕ not recurring). Only confirmed items count.	{0} {1:neuer Eintrag|neue Einträge} zu prüfen (✓ bestätigen, ✕ nicht wiederkehrend). Nur bestätigte Einträge zählen.
To review	Zu prüfen
Confirmed income	Bestätigte Einnahmen
Confirmed spending	Bestätigte Ausgaben
Income	Einnahmen
Spending	Ausgaben
 · {0} / month	 · {0} / Monat
Ended ({0})	Beendet ({0})
Not recurring ({0})	Nicht wiederkehrend ({0})
★ main income · {0} · next ≈ {1}	★ Haupteinnahme · {0} · nächste ≈ {1}
{0} · ended {1}	{0} · beendet {1}
{0} · ends {1} · next ≈ {2}	{0} · endet {1} · nächste ≈ {2}
{0} · last {1} — ended? set an end date	{0} · zuletzt {1} — beendet? Bitte ein Enddatum setzen
{0} · {1} · next ≈ {2}	{0} · {1} · nächste ≈ {2}
Carry-over of budgets	Übertrag der Budgets
Spread over	Verteilen auf
The next cycle	Der nächste Zyklus
The next 2 cycles	Die nächsten 2 Zyklen
The next 3 cycles	Die nächsten 3 Zyklen
Carry-over	Übertrag
At the end of a cycle, a budget's overrun (or leftover) can be carried into the next cycles: 	Am Ende eines Zyklus kann die Überschreitung (oder der Rest) eines Budgets in die nächsten Zyklen übertragen werden: 
an overrun makes the budget smaller and is made up in the Spielraum (line “Budget overruns”), so you end the cycle that much better off; 	eine Überschreitung macht das Budget kleiner und wird im Spielraum ausgeglichen (Zeile „Budgetüberschreitungen“), sodass du den Zyklus entsprechend besser abschließt; 
a leftover makes the budget bigger and comes from the earlier cycle (line “Budget leftover”), so it does not cut into the new Spielraum.\n\n	ein Rest macht das Budget größer und stammt aus dem früheren Zyklus (Zeile „Budget-Rest“), sodass er den neuen Spielraum nicht schmälert.\n\n
On: applied automatically when a new cycle starts (Undo on the budget's page). Off: Spielraum asks you per budget. 	An: wird automatisch angewendet, wenn ein neuer Zyklus startet (Rückgängig auf der Budget-Seite). Aus: Spielraum fragt dich pro Budget. 
Each budget can have its own setting (its page → Carry-over).	Jedes Budget kann eine eigene Einstellung haben (Budget-Seite → Übertrag).
Budgets of the last cycle	Budgets des letzten Zyklus
Nothing to decide.	Nichts zu entscheiden.
Cycle {0}. An overrun carried makes the next budgets smaller and is made up in the Spielraum; 	Zyklus {0}. Eine übertragene Überschreitung macht die nächsten Budgets kleiner und wird im Spielraum ausgeglichen; 
a leftover carried makes them bigger.	ein übertragener Rest macht sie größer.
{0} over	{0} zu viel
{0} left	{0} übrig
spent {0} of {1} · tap to decide	{0} von {1} ausgegeben · tippen zum Entscheiden
Carry into the next cycle	In den nächsten Zyklus übertragen
Spread over the next 2 cycles	Auf die nächsten 2 Zyklen verteilen
Spread over the next 3 cycles	Auf die nächsten 3 Zyklen verteilen
Don't carry	Nicht übertragen
Don't carry any	Gar nicht übertragen
Carry-over: {0}	Übertrag: {0}
 · over {0} cycle{1}	 · über {0} {1:Zyklus|Zyklen}
results are offered at the end of each cycle to carry by hand	Ergebnisse werden am Ende jedes Zyklus zum manuellen Übertragen angeboten
applied automatically when a new cycle starts	wird automatisch angewendet, wenn ein neuer Zyklus beginnt
Budgets of {0}: {1} over, 	Budgets von {0}: {1} überschritten, 
{0} with money left. Carry into the next cycles?	{0} mit Restbetrag. In die nächsten Zyklen übertragen?
Decide	Entscheiden
Use average spending as budgets	Durchschnittsausgaben als Budgets verwenden
Budgets are limits per cycle and category (e.g. 400 € for groceries). 	Budgets sind Obergrenzen pro Zyklus und Kategorie (z. B. 400 € für Lebensmittel). 
What is left of them is set aside in the Spielraum. Tap a category below to set one.	Was davon übrig bleibt, wird im Spielraum zurückgelegt. Tippe unten auf eine Kategorie, um eines festzulegen.
{0} of {1}	{0} von {1}
{0} {1} {2} {3} from before	{0} {1} {2} {3} von früher
left over	übrig
 · {0} of it for recurring payments still due	 · davon {0} für wiederkehrende Zahlungen noch offen
 · ⚠ recurring {0} / month is more	 · ⚠ wiederkehrend {0} / Monat ist mehr
 · Ø {0} / month	 · Ø {0} / Monat
Spending by category	Ausgaben nach Kategorie
Ø month	Ø Monat
this cycle	dieser Zyklus
No spending in the data yet.	Noch keine Ausgaben in den Daten.
budget {0}	Budget {0}
no budget · tap to set	kein Budget · tippen zum Festlegen
Ø month: average of the last 3 complete months. Both columns include recurring payments, like the budgets. This cycle: {0}.	Ø Monat: Durchschnitt der letzten 3 vollständigen Monate. Beide Spalten enthalten wiederkehrende Zahlungen, wie die Budgets. Dieser Zyklus: {0}.
Budget for …	Budget für …
Average: {0}\nThis cycle so far: {1}	Durchschnitt: {0}\nBisher in diesem Zyklus: {1}
\nRecurring payments: {0} / month	\nWiederkehrende Zahlungen: {0} / Monat
\nCurrent budget: {0}	\nAktuelles Budget: {0}
Amount per cycle, e.g. 250	Betrag pro Zyklus, z. B. 250
now {0}	jetzt {0}
This cycle {0}	Dieser Zyklus {0}
Save	Speichern
Budget	Budget
Please enter an amount like 250.	Bitte einen Betrag wie 250 eingeben.
Budget below the recurring payments	Budget unter den wiederkehrenden Zahlungen
{0} has {1} / month in confirmed recurring payments. 	{0} hat {1} / Monat an bestätigten wiederkehrenden Zahlungen. 
A budget of {0} will be exceeded every cycle. Set it anyway?	Ein Budget von {0} wird in jedem Zyklus überschritten. Trotzdem festlegen?
Set {0}	{0} festlegen
Use {0}	{0} verwenden
Bookings	Buchungen
Search name, purpose, amount	Name, Verwendungszweck, Betrag suchen
Category ▾	Kategorie ▾
Show category	Kategorie anzeigen
Newest first	Neueste zuerst
Oldest first	Älteste zuerst
Amount: lowest first	Betrag: niedrigster zuerst
Amount: highest first	Betrag: höchster zuerst
Name A–Z	Name A–Z
Name Z–A	Name Z–A
Sort	Sortieren
✕ Incoming	✕ Eingehend
✕ Outgoing	✕ Ausgehend
In / out ▾	Ein / Aus ▾
Show	Anzeigen
Incoming payments	Eingehende Zahlungen
Outgoing payments	Ausgehende Zahlungen
✕ Planned: open	✕ Geplant: offen
✕ Planned: matched / done	✕ Geplant: zugeordnet / erledigt
✕ Planned & expected	✕ Geplant & erwartet
📅 Planned ▾	📅 Geplant ▾
Planned & expected (all dates)	Geplant & erwartet (alle Termine)
Open (still expected)	Offen (noch erwartet)
Matched, done or closed	Zugeordnet, erledigt oder abgeschlossen
All	Alle
✕ In the Spielraum	✕ Im Spielraum
✕ Not in the Spielraum	✕ Nicht im Spielraum
✕ Money back	✕ Rückzahlung
Spielraum ▾	Spielraum ▾
Counted in the Spielraum	Im Spielraum gezählt
Not in the Spielraum (ignored, money expected back)	Nicht im Spielraum (ignoriert, erwartete Rückzahlung)
Money back: expected for or received	Rückzahlung: erwartet oder erhalten
Period ▾	Zeitraum ▾
This cycle ({0})	Dieser Zyklus ({0})
Period	Zeitraum
Review “Other” ({0})	„Sonstiges“ prüfen ({0})
{0} bookings · sum {1}	{0} Buchungen · Summe {1}
↺ Automatic	↺ Automatisch
＋ New category…	＋ Neue Kategorie…
Name, e.g. Hobby	Name, z. B. Hobby
Symbol or emoji (optional)	Symbol oder Emoji (optional)
New category	Neue Kategorie
Create	Erstellen
Review “Other”	„Sonstiges“ prüfen
Share for AI…	Für KI teilen…
Import AI answer	KI-Antwort importieren
Nothing left in “Other”. 🎉	Nichts mehr in „Sonstiges“. 🎉
{0} bookings from {1} counterparties. Tap one to choose a category for all its bookings 	{0} Buchungen von {1} Gegenparteien. Tippe eine an, um für alle ihre Buchungen eine Kategorie zu wählen 
(also future ones). To change a single booking, open it with ›.	(auch künftige). Um eine einzelne Buchung zu ändern, öffne sie mit ›.
{0} booking{1} · last {2}	{0} {1:Buchung|Buchungen} · zuletzt {2}
Category for “{0}”	Kategorie für „{0}“
Not in the Spielraum: e.g. a tax refund — it stays in your balance, but does not raise what you can spend.\n\n	Nicht im Spielraum: z. B. eine Steuererstattung – sie bleibt auf deinem Kontostand, erhöht aber nicht, was du ausgeben kannst.\n\n
Money you lay out and get back (deposit, business trip, returned goods, friends paying their share): open the payment → 	Geld, das du auslegst und zurückbekommst (Kaution, Geschäftsreise, Rücksendung, Freunde zahlen ihren Anteil): Öffne die Zahlung → 
“Expect money back…”. The part that comes back stays out of the Spielraum, and so does the money when it comes.	„Erwartete Rückzahlung…“. Der zurückkommende Teil bleibt aus dem Spielraum heraus, ebenso das Geld, wenn es eingeht.
In the Spielraum	Im Spielraum
↺ Default (category / rule)	↺ Standard (Kategorie / Regel)
payments to	Zahlungen an
money from	Geld von
Default	Standard
Only this booking	Nur diese Buchung
All {0} “{1}” (also future ones)	Alle {0} „{1}“ (auch künftige)
   (yours)	   (eigene)
Categories	Kategorien
＋ New	＋ Neu
Text rules	Textregeln
Delete {0}?	{0} löschen?
Its bookings go back to automatic categories; rules and budgets for it are removed.	Seine Buchungen fallen zurück auf automatische Kategorien; Regeln und Budgets dafür werden entfernt.
closed · {0} of {1} came	abgeschlossen · {0} von {1} eingegangen
{0} of {1} {2} · {3} open	{0} von {1} {2} · {3} offen
received	erhalten
booked	gebucht
booked {0} · {1}	gebucht {0} · {1}
{0} bookings · {1}	{0} Buchungen · {1}
expected back by {0} — overdue	erwartet bis {0} — überfällig
overdue since {0} — not in the data yet	überfällig seit {0} — noch nicht in den Daten
expected back by {0}	erwartet bis {0}
due {0}	fällig {0}
{0} planned & expected · {1} open	{0} geplant & erwartet · {1} offen
 · {0} still expected	 · {0} noch erwartet
Nothing here. Plan a payment with ＋ Plan on the overview, or open a payment → “Expect money back…”.	Hier ist nichts. Plane eine Zahlung mit ＋ Planen in der Übersicht oder öffne eine Zahlung → „Erwartete Rückzahlung…“.
What, e.g. Bike	Was, z. B. Fahrrad
Amount, e.g. 1000	Betrag, z. B. 1000
Expected income  ⇄	Erwartete Einnahme  ⇄
Payment  ⇄	Zahlung  ⇄
By {0}	Bis {0}
Any account ▾	Beliebiges Konto ▾
Expected on account	Erwartet auf Konto
Any account	Beliebiges Konto
Save up for it (set aside a share every day until the date)	Dafür ansparen (jeden Tag einen Anteil zurücklegen bis zum Datum)
Put the money aside when it arrives (gift, bonus …) — income only	Geld bei Eingang zurücklegen (Geschenk, Bonus …) – nur Einnahmen
Shop / name in the booking (optional, for matching)	Shop / Name in der Buchung (optional, zum Zuordnen)
It counts in the Spielraum of the cycle it is due in, until a booking with a similar amount around the date is found. 	Es zählt im Spielraum des Zyklus, in dem es fällig ist, bis eine Buchung mit ähnlichem Betrag um das Datum gefunden wird. 
Saving up spreads it over the time until the date instead; the purchase is then paid from the savings.	Beim Ansparen wird es stattdessen auf die Zeit bis zum Datum verteilt; der Kauf wird dann aus den Ersparnissen bezahlt.
Plan a payment	Zahlung planen
Edit plan	Plan bearbeiten
Plan	Planen
Please enter a name and an amount.	Bitte einen Namen und einen Betrag eingeben.
money expected back	erwartete Rückzahlung
saving up	ansparen
expected income	erwartete Einnahme
planned payment	geplante Zahlung
Expected on {0} — only bookings there match.	Erwartet am {0} – nur Buchungen dort passen.
 This account is not counted, so it is not in the Spielraum.	 Dieses Konto wird nicht gezählt und ist daher nicht im Spielraum.
For: {0}	Für: {0}
Expected back	Erwartet zurück
Received	Erhalten
Counts in the Spielraum: {0} of {1} (the part that does not come back).	Zählt im Spielraum: {0} von {1} (der Teil, der nicht zurückkommt).
 Did not come back: {0}, counted in the cycle of {1}.	 Nicht zurückgekommen: {0}, gezählt im Zyklus von {1}.
Set aside by today	Bis heute zurückgelegt
≈ {0} per month from {1} to {2}. 	≈ {0} pro Monat von {1} bis {2}. 
This cycle: {0} less Spielraum.	Dieser Zyklus: {0} weniger Spielraum.
Matched booking	Zugeordnete Buchung
Matched bookings ({0})	Zugeordnete Buchungen ({0})
 · matched by you	 · von dir zugeordnet
 · found automatically	 · automatisch gefunden
✕ Not this	✕ Nicht diese
Match a booking…	Buchung zuordnen…
＋ Match another booking…	＋ Andere Buchung zuordnen…
bookings within 5 % of {0} first, or search	Buchungen innerhalb von 5 % von {0} zuerst, oder suchen
Close — no more is coming	Schließen — es kommt nichts mehr
what did not come back counts in this cycle	was nicht zurückkommt, zählt in diesem Zyklus
stop expecting it	nicht mehr erwarten
Reopen	Wieder öffnen
still expecting money	erwartet noch Geld
Edit…	Bearbeiten…
Not done yet	Noch nicht erledigt
Mark as done	Als erledigt markieren
without a matching booking (e.g. paid in cash)	ohne passende Buchung (z. B. bar bezahlt)
the whole payment counts again	die ganze Zahlung zählt wieder
Match: {0}	Zuordnen: {0}
Suggestions: {0} within 5 % of {1} around {2}. 	Vorschläge: {0} innerhalb von 5 % von {1} um {2}. 
money in	Geldeingang
Search to find any other booking. Several bookings can be matched (e.g. friends paying back one by one).	Suche, um jede andere Buchung zu finden. Mehrere Buchungen können zugeordnet werden (z. B. wenn Freunde nach und nach zurückzahlen).
No booking within 5 % — search for it.	Keine Buchung innerhalb von 5 % — such danach.
 · now in {0}	 · jetzt in {0}
Amount expected back	Erwarteter Rückzahlungsbetrag
Half	Hälfte
Expected by {0}	Erwartet bis {0}
From whom / name in the booking (optional)	Von wem / Name in der Buchung (optional)
{0} · {1} on {2}	{0} · {1} am {2}
The part you get back stays out of the Spielraum, and so does the money when it comes. The rest counts as spending. 	Der Teil, den du zurückbekommst, bleibt aus dem Spielraum heraus, ebenso das Geld, wenn es eingeht. Der Rest zählt als Ausgabe. 
Money that comes back is matched automatically when one booking fits (±15 %); several bookings can be matched by hand. 	Zurückkommendes Geld wird automatisch zugeordnet, wenn eine Buchung passt (±15 %); mehrere Buchungen können manuell zugeordnet werden. 
If less comes back, close it: the missing part then counts.	Kommt weniger zurück, schließe es ab: Der fehlende Teil zählt dann.
Expect money back	Erwartete Rückzahlung
Please enter the amount you expect back.	Bitte den erwarteten Rückzahlungsbetrag eingeben.
Back: {0}	Zurück: {0}
{0} · {1} on {2}\n\nMoney put aside stays in your balance, but not in the Spielraum — as if it were not there. 	{0} · {1} am {2}\n\nZurückgelegtes Geld bleibt auf deinem Kontostand, aber nicht im Spielraum – als wäre es nicht da. 
Release parts of it later, whenever you want to use them.	Gib Teile davon später frei, wann immer du sie nutzen willst.
Put aside (€), at most {0}	Zurücklegen (€), höchstens {0}
What for / from whom	Wofür / von wem
Note (optional)	Notiz (optional)
Change the money put aside	Zurückgelegtes Geld ändern
Plan this money	Dieses Geld planen
Put aside	Zurücklegen
Please enter an amount up to {0}.	Bitte gib einen Betrag bis {0} ein.
Count it again	Wieder als Einnahme zählen
Count as income	Als Einnahme zählen
💰 Set aside	💰 Zurückgelegt
nothing put aside — gifts and one-off money can wait here	nichts zurückgelegt — Geschenke und einmaliges Geld können hier warten
not in the Spielraum	nicht im Spielraum
 · {0} released this cycle	 · {0} in diesem Zyklus freigegeben
 · {0} expected	 · {0} erwartet
📉 Result this year	📉 Ergebnis dieses Jahr
{0} complete cycle{1} · income against spending	{0} abgeschlossene {1:Zyklus|Zyklen} · Einnahmen gegen Ausgaben
Deficit repayment	Defizit-Rückzahlung
part of this cycle's Spielraum goes to pay the deficit back	ein Teil des Spielraums dieses Zyklus geht zur Rückzahlung des Defizits
Set aside	Zurückgelegt
Put aside virtually	Virtuell zurückgelegt
Nothing yet. 	Noch nichts. 
Still in your balance, but not part of the Spielraum. 	Weiterhin auf deinem Kontostand, aber nicht Teil des Spielraums. 
Gifts and one-off money can wait here, so a single big booking does not make a single month look rich.	Geschenke und einmaliges Geld können hier warten, damit eine einzelne große Buchung nicht einen Monat reich aussehen lässt.
Put aside from this cycle's bookings	Aus Buchungen dieses Zyklus zurücklegen
Released into this cycle	In diesen Zyklus freigegeben
raises this cycle's Spielraum	erhöht den Spielraum dieses Zyklus
Your reserves ({0})	Deine Rücklagen ({0})
{0} put aside on {1}	{0} am {1} zurückgelegt
 · {0} released	 · {0} freigegeben
 · from {0}	 · aus {0}
Expected, to be put aside	Erwartet, wird zurückgelegt
due {0} · put aside automatically when it arrives	fällig {0} · wird bei Eingang automatisch zurückgelegt
Money that came in	Geldeingänge
{0} · tap to put it aside	{0} · tippen zum Zurücklegen
＋ Expect money to put aside	＋ Geld zum Zurücklegen erwarten
e.g. a gift of 10.000 € that is coming: it will not raise the Spielraum	z. B. ein Geschenk von 10.000 €, das kommt: es erhöht den Spielraum nicht
Result this year & deficit	Ergebnis dieses Jahr & Defizit
income against spending, and paying a deficit back	Einnahmen gegen Ausgaben und Rückzahlung eines Defizits
Release into this cycle…	In diesen Zyklus freigeben…
Rename / note…	Umbenennen / Notiz…
Open the booking	Buchung öffnen
Count it as income again (delete)	Wieder als Einnahme zählen (löschen)
{0} of {1} still set aside.	{0} von {1} noch zurückgelegt.
Release	Freigeben
Nothing left to release.	Nichts mehr freizugeben.
Release into this cycle	In diesen Zyklus freigeben
Up to {0}. The amount raises this cycle's Spielraum (it is then money you may spend).	Bis zu {0}. Der Betrag erhöht den Spielraum dieses Zyklus (dann ist es Geld, das du ausgeben darfst).
Note	Notiz
Reserve	Rücklage
Delete this reserve?	Diese Rücklage löschen?
The {0} count as income of {1} again (in the cycle it came in).	Die {0} zählen wieder als Einnahme von {1} (im Zyklus, in dem sie eingegangen sind).
Result this year	Ergebnis dieses Jahr
Since 1 January · {0} complete cycle{1}	Seit 1. Januar · {0} abgeschlossene {1:Zyklus|Zyklen}
Not enough complete cycles yet.	Noch nicht genug abgeschlossene Zyklen.
More spent than earned: a deficit of {0}	Mehr ausgegeben als eingenommen: ein Defizit von {0}
 (deficit cycles alone: {0}; the good ones made up {1})	 (allein die Defizit-Zyklen: {0}; die guten haben {1} ausgeglichen)
More earned than spent so far — no deficit.	Bisher mehr eingenommen als ausgegeben — kein Defizit.
Income against spending per cycle, without transfers, money put aside and money expected back.	Einnahmen gegen Ausgaben pro Zyklus, ohne Umbuchungen, zurückgelegtes Geld und erwartete Rückzahlungen.
Result per cycle	Ergebnis pro Zyklus
Bars: result of the cycle · dashed line: running total · pale bar: the cycle that is still running.	Balken: Ergebnis des Zyklus · gestrichelte Linie: laufende Summe · heller Balken: der noch laufende Zyklus.
 · running	 · läuft
Total (complete cycles)	Gesamt (abgeschlossene Zyklen)
The running cycle so far: {0} (income {1}, spending {2}).	Der laufende Zyklus bisher: {0} (Einnahmen {1}, Ausgaben {2}).
Pay the deficit back	Defizit zurückzahlen
Spread the deficit over the next cycles: every cycle's Spielraum is smaller by its share, so the account recovers step by step.	Verteile das Defizit auf die nächsten Zyklen: Der Spielraum jedes Zyklus wird um seinen Anteil kleiner, damit sich das Konto Schritt für Schritt erholt.
No repayment plan.	Kein Rückzahlungsplan.
{0} cycle{1} from {2} · {3} paid back so far	{0} {1:Zyklus|Zyklen} ab {2} · {3} bisher zurückgezahlt
Still to pay back: {0}	Noch zurückzuzahlen: {0}
Pay back {0}…	{0} zurückzahlen…
New repayment…	Neue Rückzahlung…
Ideas to save	Ideen zum Sparen
Not enough spending data yet — import a few months first.	Noch nicht genug Ausgabendaten — importiere zuerst ein paar Monate.
−{0} / month	−{0} / Monat
Ø {0} / month	Ø {0} / Monat
 · budget {0}	 · Budget {0}
 · no budget	 · kein Budget
 · {0} % less	 · {0} % weniger
Set budget	Budget festlegen
All {0} cut by 10 %	Alle {0} um 10 % gekürzt
the deficit of {0} would be gone in about {1} month{2}	das Defizit von {0} wäre in etwa {1} {2:Monat|Monate} weg
and then stays in your account	und bleibt dann auf deinem Konto
Set all these budgets…	Alle diese Budgets festlegen…
Fixed costs like rent and insurance are not suggested — they change with a contract, not with a budget.	Fixkosten wie Miete und Versicherungen werden nicht vorgeschlagen – sie ändern sich mit einem Vertrag, nicht mit einem Budget.
Each cycle a share is subtracted from the Spielraum (line “Deficit repayment”) — like carrying an overrun over several cycles. 	Pro Zyklus wird ein Anteil vom Spielraum abgezogen (Zeile „Defizit-Rückzahlung“) – ähnlich wie eine Überschreitung über mehrere Zyklen. 
Nothing is booked: you just plan to spend less.	Es wird nichts gebucht: Du planst nur, weniger auszugeben.
Amount to pay back (€)	Zurückzuzahlender Betrag (€)
Over how many cycles (1–24)	Über wie viele Zyklen (1–24)
Deficit {0}	Defizit {0}
Start with this cycle ({0}) ⇄	Mit diesem Zyklus ({0}) starten ⇄
Start with the next cycle ({0}) ⇄	Mit dem nächsten Zyklus ({0}) starten ⇄
Start	Starten
Deficit	Defizit
Please enter an amount and 1 to 24 cycles.	Bitte gib einen Betrag und 1 bis 24 Zyklen ein.
Stop this repayment	Diese Rückzahlung beenden
Change the number of cycles…	Anzahl der Zyklen ändern…
Stop the repayment?	Rückzahlung beenden?
The Spielraum is not reduced any more.	Der Spielraum wird nicht mehr reduziert.
Stop	Beenden
Cycles	Zyklen
The budget {0} is already below {1}.	Das Budget {0} liegt bereits unter {1}.
Budget for {0}	Budget für {0}
Set the budget to {0} per cycle ({1} % under the average of {2}).	Setze das Budget auf {0} pro Zyklus ({1} % unter dem Durchschnitt von {2}).
 Now: {0}.	 Jetzt: {0}.
Set budgets	Budgets festlegen
\n\n10 % under the average of the last 3 months (rounded to 10 €). Existing budgets that are lower stay.	\n\n10 % unter dem Durchschnitt der letzten 3 Monate (auf 10 € gerundet). Bestehende Budgets, die niedriger sind, bleiben.
Bookings whose counterparty, purpose or type match this pattern get {0} — also future ones. 	Buchungen, deren Gegenpartei, Zweck oder Art zu diesem Muster passen, erhalten {0} – auch künftige. 
Ignores case; “.*” = anything in between, “a|b” = a or b; umlauts can be written as ae / oe / ue.	Groß-/Kleinschreibung wird ignoriert; „.*“ = beliebiger Text dazwischen, „a|b“ = a oder b; Umlaute können als ae / oe / ue geschrieben werden.
Payments only ⇄	Nur Zahlungen ⇄
Incoming only ⇄	Nur Eingänge ⇄
Both directions ⇄	Beide Richtungen ⇄
Invalid pattern: {0}	Ungültiges Muster: {0}
{0} booking{1} match	{0} {1:Buchung passt|Buchungen passen}
Similar bookings → {0}	Ähnliche Buchungen → {0}
Text rule	Textregel
The pattern is not valid.	Das Muster ist ungültig.
No text rules yet. Change a booking's category and choose “All similar bookings” to create one.	Noch keine Textregeln. Ändere die Kategorie einer Buchung und wähle „Alle ähnlichen Buchungen“, um eine anzulegen.
“{0}”\n→ {1} · {2} · {3} bookings	„{0}“\n→ {1} · {2} · {3} Buchungen
Text rules (first match wins)	Textregeln (erster Treffer gewinnt)
 of {0}	 von {0}
Spent this cycle	In diesem Zyklus ausgegeben
recurring payments {0} · other {1}	wiederkehrende Zahlungen {0} · sonstige {1}
⚠ The recurring payments of this category ({0} / month) are more than the budget.	⚠ Die wiederkehrenden Zahlungen dieser Kategorie ({0} / Monat) sind mehr als das Budget.
No budget for this category yet.	Für diese Kategorie gibt es noch kein Budget.
Recurring payments	Wiederkehrende Zahlungen
{0} / month	{0} / Monat
confirmed, in this category	bestätigt, in dieser Kategorie
Overrun of {0}	Überschreitung von {0}
Left over from {0}	Rest von {0}
over	zu viel
left	übrig
 · part {0} of {1}	 · Teil {0} von {1}
Undo	Rückgängig
Carry-over: 	Übertrag: 
as all budgets ({0})	wie alle Budgets ({0})
what happens to an overrun or leftover at the end of a cycle	was mit einer Überschreitung oder einem Rest am Ende eines Zyklus passiert
Carry-over for {0}	Übertrag für {0}
As all budgets	Wie alle Budgets
Average per month	Durchschnitt pro Monat
last 3 complete months, recurring payments included	letzte 3 abgeschlossene Monate, wiederkehrende Zahlungen inklusive
Change amount	Betrag ändern
Delete the budget?	Budget löschen?
Previous cycles	Vorherige Zyklen
Grey: recurring payments · colour: other spending. 	Grau: wiederkehrende Zahlungen · Farbe: sonstige Ausgaben. 
Bars over the dashed line: more than the current budget. 	Balken über der gestrichelten Linie: mehr als das aktuelle Budget. 
No budget set. 	Kein Budget festgelegt. 
“now” is the running cycle.	„jetzt“ ist der laufende Zyklus.
＋ Add bookings to this budget	＋ Buchungen zu diesem Budget hinzufügen
move bookings of this cycle from other categories here	Buchungen dieses Zyklus aus anderen Kategorien hierher verschieben
In the budget this cycle	Im Budget dieses Zyklus
Tap a booking to move it to another category (or to a recurring payment).	Tippe auf eine Buchung, um sie in eine andere Kategorie (oder zu einer wiederkehrenden Zahlung) zu verschieben.
No bookings in this category in this cycle yet.	In diesem Zyklus gibt es in dieser Kategorie noch keine Buchungen.
Money back ({0}) · {1} received	Rückzahlung ({0}) · {1} erhalten
paid {0} on {1} · counts {2} · 	bezahlt {0} am {1} · zählt {2} · 
The part that comes back is not in the budget, nor is the money when it comes. Open one to match or close it.	Der Rückzahlungsbetrag ist nicht im Budget, auch das Geld bei Eingang nicht. Öffne eine, um sie zuzuordnen oder zu schließen.
Add to {0}	Zu {0} hinzufügen
Bookings of this cycle from other categories. Tap one to move it into {0} — 	Buchungen dieses Zyklus aus anderen Kategorien. Tippe eine an, um sie nach {0} zu verschieben – 
only this booking, all from its counterparty, or all similar ones.	nur diese Buchung, alle von ihrer Gegenpartei oder alle ähnlichen.
Nothing to add.	Nichts zum Hinzufügen.
Review	Prüfen
Nothing in “Other”.	Nichts in „Sonstiges“.
Categorise with an AI	Mit einer KI kategorisieren
Shares {0} counterparties in “Other” as text: names, 	Teilt {0} Gegenparteien aus „Sonstiges“ als Text: Namen, 
the {0} largest of {1}	die {0} größten von {1}
all {0}	alle {0}
short purposes (without IBANs and reference numbers) and amounts, plus the answer format.\n\n	kurze Zwecke (ohne IBANs und Referenznummern) und Beträge, plus das Antwortformat.\n\n
Choose your AI app (e.g. Claude or Gemini). Then copy its answer and use “Import AI answer”, or share the answer back to Spielraum.	Wähle deine KI-App (z. B. Claude oder Gemini). Kopiere dann die Antwort und nutze „KI-Antwort importieren“ oder teile die Antwort zurück an Spielraum.
Share	Teilen
Categorise my bookings	Meine Buchungen kategorisieren
Share with your AI app	Mit deiner KI-App teilen
Paste the AI's answer (JSON) here	Füge die Antwort der KI (JSON) hier ein
Check	Prüfen
Paste	Einfügen
The answer could not be read: {0}	Die Antwort konnte nicht gelesen werden: {0}
No usable assignments.	Keine verwertbaren Zuordnungen.
New categories: {0}\n\n	Neue Kategorien: {0}\n\n
\n… and {0} more	\n… und {0} weitere
\n\nSkipped: 	\n\nÜbersprungen: 
\n\nEach applies to all bookings of that counterparty, also future ones.	\n\nJede gilt für alle Buchungen dieser Gegenpartei, auch künftige.
Apply {0} categories?	{0} Kategorien übernehmen?
Apply	Übernehmen
There are no recurring payments yet.	Es gibt noch keine wiederkehrenden Zahlungen.
There are no recurring incomes yet.	Es gibt noch keine wiederkehrenden Einnahmen.
Add to a recurring payment	Zu einer wiederkehrenden Zahlung hinzufügen
Nothing found.	Nichts gefunden.
confirmed	bestätigt
to review	zu prüfen
Search name, category, amount	Name, Kategorie, Betrag suchen
… and {0} more — search to narrow it down	… und {0} weitere — suche, um es einzugrenzen
Bookings in the same direction that belong to no recurring payment yet, closest amount first. 	Buchungen in dieselbe Richtung, die noch zu keiner wiederkehrenden Zahlung gehören, nächster Betrag zuerst. 
Search to find any booking (also one now counted for another recurring payment). Tap one to add it.	Suche, um jede Buchung zu finden (auch eine, die jetzt zu einer anderen wiederkehrenden Zahlung zählt). Tippe eine an, um sie hinzuzufügen.
Nothing to add — search for the booking.	Nichts hinzuzufügen — suche nach der Buchung.
 · now part of {0}	 · jetzt Teil von {0}
Wealth & liquidity	Vermögen & Liquidität
bank accounts	Bankkonten
 + cash at brokers	 + Bargeld bei Brokern
securities, sale takes a few days	Wertpapiere, Verkauf dauert einige Tage
Total	Gesamt
Add Scalable, Quirion & co. by hand: ＋ Add investment or savings.	Füge Scalable, Quirion & Co. manuell hinzu: ＋ Investition oder Sparen hinzufügen.
Not part of the Spielraum. Values of investments are entered by hand — update them when you look into the broker's app.	Nicht im Spielraum enthalten. Werte von Geldanlagen trägst du von Hand ein – aktualisiere sie, wenn du in die App deines Brokers schaust.
Investments & savings over time	Geldanlagen & Ersparnisse im Zeitverlauf
bank account · {0} · {1}	Bankkonto · {0} · {1}
in the Spielraum	im Spielraum
as of {0}	Stand {0}
 · please update	 · bitte aktualisieren
＋ Add investment or savings	＋ Geldanlage oder Ersparnis hinzufügen
e.g. Scalable cash, Scalable portfolio, Quirion	z. B. Scalable Cash, Scalable Portfolio, Quirion
Update value (today)…	Wert aktualisieren (heute)…
{0} today	{0} heute
Current value, e.g. from the broker's app.	Aktueller Wert, z. B. aus der App deines Brokers.
Its value history is deleted too.	Sein Wertverlauf wird ebenfalls gelöscht.
Name, e.g. Scalable portfolio	Name, z. B. Scalable Depot
Current value, e.g. 8400	Aktueller Wert, z. B. 8400
Note (optional), e.g. Tagesgeld 2.5 %	Notiz (optional), z. B. Tagesgeld 2,5 %
Available …	Verfügbar …
Add investment or savings	Anlage oder Sparen hinzufügen
Edit {0}	{0} bearbeiten
Investment	Investition
Please enter a name and a value.	Bitte einen Namen und einen Wert eingeben.
⤓ {0}: no data	⤓ {0}: keine Daten
⤓ {0} {1} days old	⤓ {0} ist {1} Tage alt
↻ {0} to confirm	↻ {0} zu bestätigen
? {0} not found	? {0} nicht gefunden
🏷 {0} in Other	🏷 {0} in Sonstiges
📈 Update {0}	📈 {0} aktualisieren
💰 {0} came in: plan it	💰 {0} eingegangen: planen
◔ Budgets of {0}: decide	◔ Budgets von {0}: entscheiden
↺ {0} refund{1} overdue	↺ {0} {1:Rückzahlung|Rückzahlungen} überfällig
€ Balance missing	€ Kontostand fehlt
💶 Main income?	💶 Haupteinnahme?
🔒 Back up	🔒 Backup erstellen
All up to date ✓	Alles aktuell ✓
🧪 Demo data of {0}	🧪 Demodaten von {0}
booked {0}	gebucht {0}
overdue since {0} · not in the data yet	überfällig seit {0} · noch nicht in den Daten
{0} · not found in the data — still counted	{0} · nicht in den Daten gefunden — wird weiterhin gezählt
{0} · skipped (confirmed)	{0} · übersprungen (bestätigt)
{0} · assumed in your balance	{0} · im Kontostand angenommen
Skipped	Übersprungen
{0}: skipped on {1}?	{0}: am {1} überspringen?
This payment will not come for this date; it is no longer counted. Later dates are still expected. 	Diese Zahlung kommt für dieses Datum nicht; sie wird nicht mehr gezählt. Spätere Termine werden weiterhin erwartet. 
If it was booked under another name, open the item and use “＋ Add a missing booking” instead.	Wurde sie unter einem anderen Namen gebucht, öffne den Eintrag und nutze stattdessen „＋ Fehlende Buchung hinzufügen“.
How often?	Wie oft?
Expected amount (next date ≈ {0}).	Erwarteter Betrag (nächster Termin ≈ {0}).
New recurring payment	Neue wiederkehrende Zahlung
From a booking…	Aus einer Buchung…
Without a booking yet (e.g. rent of a new flat)…	Noch ohne Buchung (z. B. Miete für eine neue Wohnung)…
Make a booking recurring	Eine Buchung wiederkehrend machen
Bookings of the last 13 months that are not part of a recurring payment, newest first.	Buchungen der letzten 13 Monate, die nicht Teil einer wiederkehrenden Zahlung sind, neueste zuerst.
Nothing to choose from.	Nichts zur Auswahl.
Name, e.g. Rent new flat	Name, z. B. Miete neue Wohnung
Name in the booking (to find it later), e.g. Wohnbau	Name in der Buchung (zum späteren Finden), z. B. Wohnbau
Amount, e.g. 950	Betrag, z. B. 950
Income ⇄	Einnahme ⇄
Payment ⇄	Zahlung ⇄
First {0}	Erster Termin {0}
Account	Konto
Recurring payment without a booking	Wiederkehrende Zahlung ohne Buchung
Recurring payment	Wiederkehrende Zahlung
Who / where, e.g. Bäckerei	Wer / wo, z. B. Bäckerei
Amount, e.g. 12,50	Betrag, z. B. 12,50
Money in ⇄	Geldeingang ⇄
Category: automatic ▾	Kategorie: automatisch ▾
Cash	Bargeld
On a bank account: for a booking that is not in the export yet; when an import contains it, Spielraum offers to 	Auf einem Bankkonto: für eine Buchung, die noch nicht im Export ist; wenn ein Import sie enthält, bietet Spielraum an, 
replace yours. Cash: note that the cash withdrawal itself already counts as spending (category Cash). 	deine zu ersetzen. Bargeld: Beachte, dass die Barabhebung selbst schon als Ausgabe zählt (Kategorie Bargeld). 
A date in the future makes it an expected entry (in the forecast on its date, not in today's balance).	Ein Datum in der Zukunft macht es zu einem erwarteten Eintrag (in der Prognose an seinem Datum, nicht im heutigen Kontostand).
New booking	Neue Buchung
Edit booking	Buchung bearbeiten
Booking	Buchung
Please enter who / where and an amount.	Bitte wer / wo und einen Betrag eingeben.
In the future: added as an expected entry (📅 Planned)	In der Zukunft: als erwarteter Eintrag hinzugefügt (📅 Geplant)
counts {0} (money back)	zählt {0} (Rückzahlung)
… and {0} more	… und {0} weitere
set by you for this booking	von dir für diese Buchung festgelegt
text rule “{0}”	Textregel „{0}“
your rule for “{0}”	deine Regel für „{0}“
category · {0} · tap to change	Kategorie · {0} · tippen zum Ändern
{0} · tap to change	{0} · tippen zum Ändern
Recurring: {0}	Wiederkehrend: {0}
 · added by you	 · von dir hinzugefügt
Not part of {0}	Nicht Teil von {0}
take this booking out of the recurring payment	diese Buchung aus der wiederkehrenden Zahlung herausnehmen
Make recurring…	Wiederkehrend machen…
a new recurring payment from this booking	eine neue wiederkehrende Zahlung aus dieser Buchung
＋ Add to a recurring payment…	＋ Zu einer wiederkehrenden Zahlung hinzufügen…
taken out by you	von dir herausgenommen
e.g. a booking that was not recognised	z. B. eine Buchung, die nicht erkannt wurde
Undo “not part of”	„Nicht Teil von“ rückgängig machen
↺ {0} of {1} expected back	↺ {0} von {1} erwartet zurück
↺ Money back for: 	↺ Rückzahlung für: 
📅 Planned: 	📅 Geplant: 
Expect money back…	Rückzahlung erwarten…
all or part: deposit, returned goods, friends paying their share	ganz oder teilweise: Kaution, Rücksendung, Freunde zahlen ihren Anteil
This is money back / expected…	Das ist eine Rückzahlung / erwartet…
match it to {0}	Zuordnen zu {0}
one of {0} open entries	einer von {0} offenen Einträgen
Money for …	Geld für …
{0} · {1} open	{0} · {1} offen
Counts in the Spielraum: {0}	Zählt im Spielraum: {0}
💰 {0} put aside: {1}	💰 {0} zurückgelegt: {1}
{0} still set aside · tap to change	{0} noch zurückgelegt · tippen zum Ändern
💰 Plan this money…	💰 Dieses Geld planen…
put it aside so it does not raise this cycle's Spielraum	zurücklegen, damit es den Spielraum dieses Zyklus nicht erhöht
Edit this booking…	Diese Buchung bearbeiten…
added by hand	manuell hinzugefügt
Delete this booking	Diese Buchung löschen
Delete this booking?	Diese Buchung löschen?
Amounts over time	Beträge im Zeitverlauf
Details	Details
Counterparty	Gegenpartei
Type	Typ
Purpose	Verwendungszweck
Bank's category	Kategorie der Bank
Creditor ID	Gläubiger-ID
Mandate	Mandat
Currency	Währung
Other bookings from {0}	Weitere Buchungen von {0}
All bookings from “{0}” (also future ones)	Alle Buchungen von „{0}“ (auch künftige)
All similar bookings (text rule)…	Alle ähnlichen Buchungen (Textregel)…
suggested — please review	vorgeschlagen — bitte prüfen
not recurring	nicht wiederkehrend
★ main income · 	★ Haupteinnahme · 
≈ {0} per month · {1}	≈ {0} pro Monat · {1}
✓ Confirm	✓ Bestätigen
✕ Not recurring	✕ Nicht wiederkehrend
category of this payment and all its bookings · tap to change	Kategorie dieser Zahlung und aller ihrer Buchungen · tippen zum Ändern
Category of {0}	Kategorie von {0}
Last booking	Letzte Buchung
Next expected	Nächste erwartet
overdue — ended?	überfällig — beendet?
Ends	Endet
amount {0}	Betrag {0}
one a month around day {0}	einmal im Monat um den {0}. Tag
one per period around day {0}	einmal pro Zeitraum um den {0}. Tag
text “{0}”	Text „{0}“
Recognised by	Erkannt durch
 — learned from its bookings	 — aus seinen Buchungen gelernt
Last booked amount	Zuletzt gebuchter Betrag
Change	Ändern
＋ Add a missing booking	＋ Fehlende Buchung hinzufügen
a booking that was not recognised as part of it	eine Buchung, die nicht als Teil davon erkannt wurde
Set expected amount…	Erwarteten Betrag festlegen…
used for the next payments	für die nächsten Zahlungen verwendet
Expected amount	Erwarteter Betrag
Used for the next payments of {0}.	Wird für die nächsten Zahlungen von {0} verwendet.
Use the amount of the bookings	Betrag der Buchungen verwenden
End by …	Enden am …
Change end date …	Enddatum ändern …
no payments expected after this day (contract cancelled, loan paid off)	nach diesem Tag werden keine Zahlungen erwartet (Vertrag gekündigt, Kredit abbezahlt)
Remove end date	Enddatum entfernen
Use as main income	Als Haupteinnahme verwenden
the cycle starts with it	der Zyklus beginnt damit
Choose the main income automatically	Haupteinnahme automatisch wählen
Split into two	In zwei teilen
e.g. two contracts with the same company: the bookings are divided by amount	z. B. zwei Verträge mit derselben Firma: die Buchungen werden nach Betrag aufgeteilt
Split {0}?	{0} teilen?
The bookings are divided into two series by amount. Both keep the status of this item.	Die Buchungen werden nach Betrag in zwei Reihen aufgeteilt. Beide behalten den Status dieses Eintrags.
Split	Teilen
Merge with the other part again	Wieder mit dem anderen Teil zusammenführen
Bookings ({0})	Buchungen ({0})
Select	Auswählen
Done	Fertig
Tap bookings to select them.	Tippe Buchungen an, um sie auszuwählen.
Select bookings first	Wähle zuerst Buchungen aus
Remove	Entfernen
Move to…	Verschieben nach…
New recurring payment from them…	Neue wiederkehrende Zahlung von ihnen…
Removing only takes them out of {0} (they stay as normal bookings); the recognition learns from it.	Entfernen nimmt sie nur aus {0} heraus (sie bleiben normale Buchungen); die Erkennung lernt daraus.
{0} selected · {1}	{0} ausgewählt · {1}
added by you	von dir hinzugefügt
Left out ({0}) — other bookings from {1}	Ausgeschlossen ({0}) — andere Buchungen von {1}
＋ Add	＋ Hinzufügen
Left out: a different amount than usual, a second booking in the same period, another day than usual, or a text 	Ausgeschlossen: ein anderer Betrag als üblich, eine zweite Buchung im selben Zeitraum, ein anderer Tag als üblich oder ein Text 
without the word its bookings share. They count as normal spending.	ohne das Wort, das seine Buchungen gemeinsam haben. Sie zählen als normale Ausgaben.
Move	Verschieben
There is no other recurring payment in this direction. Use “New recurring payment from them…”.	Es gibt in dieser Richtung keine andere wiederkehrende Zahlung. Nutze „Neue wiederkehrende Zahlung von ihnen…“.
Move {0} booking{1} to …	Verschiebe {0} {1:Buchung|Buchungen} zu …
{0} bookings, {1}. Use this period?	{0} Buchungen, {1}. Diesen Zeitraum verwenden?
Other period…	Anderer Zeitraum…
Liquidity forecast	Liquiditätsprognose
data as of {0}	Daten vom {0}
on {0}	am {0}
In 6 months	In 6 Monaten
Balance, next 6 months	Kontostand, nächste 6 Monate
Assumptions per month	Annahmen pro Monat
confirmed, constant	bestätigt, gleichbleibend
confirmed, until their end date	bestätigt, bis zum Enddatum
none set — variable spending is missing	keine festgelegt — variable Ausgaben fehlen
beyond their recurring payments, spent evenly over the days	zusätzlich zu ihren wiederkehrenden Zahlungen, gleichmäßig über die Tage verteilt
Per month	Pro Monat
change them	ändern
End of month	Monatsende
Only confirmed recurring items and your budgets are projected; other income and spending are not. 	Hochgerechnet werden nur bestätigte wiederkehrende Posten und deine Budgets; andere Einnahmen und Ausgaben nicht. 
Overdue items count today.	Überfällige Posten zählen heute.
Not enough data: the last three complete months are needed.	Zu wenig Daten: Es werden die letzten drei vollständigen Monate benötigt.
 (now {0})	 (jetzt {0})
Average spending per month	Durchschnittliche Ausgaben pro Monat
Last 3 complete months, recurring payments included (without transfers). 	Letzte 3 vollständige Monate, inklusive wiederkehrender Zahlungen (ohne Umbuchungen). 
Categories with only recurring payments (rent, insurance …) get no budget here; set one by hand if you want.\n\n{0}	Kategorien mit nur wiederkehrenden Zahlungen (Miete, Versicherungen …) bekommen hier kein Budget; lege bei Bedarf eines manuell fest.\n\n{0}
Add missing	Fehlende hinzufügen
Replace all	Alle ersetzen
Accounts	Konten
No accounts yet. Import a bank export first.	Noch keine Konten. Importiere zuerst einen Bankexport.
 · set by you {0}	 · von dir gesetzt {0}
 · {0} data as of {1}	 · {0} Daten Stand {1}
 · not counted	 · nicht mitgezählt
Set today's balance	Heutigen Kontostand setzen
Don't count in Spielraum	Nicht im Spielraum mitzählen
Count in Spielraum	Im Spielraum mitzählen
Delete account and its bookings	Konto und seine Buchungen löschen
Current balance of {0} (negative with a minus). 	Aktueller Kontostand von {0} (negativ mit Minus). 
Payments expected before today are then assumed to be in it.	Vor heute erwartete Zahlungen werden dann als darin enthalten angenommen.
Its bookings are removed from Spielraum. You can import them again later.	Seine Buchungen werden aus dem Spielraum entfernt. Du kannst sie später erneut importieren.
Backup	Backup
Saves all data as an AES-encrypted ZIP to Download/Spielraum. It opens in Spielraum (⋮ → Restore backup) 	Speichert alle Daten als AES-verschlüsseltes ZIP in Download/Spielraum. Es lässt sich in Spielraum öffnen (⋮ → Backup wiederherstellen) 
or in 7-Zip with your backup password.\n\nAn automatic backup is made after each import (once a day).	oder in 7-Zip mit deinem Backup-Passwort.\n\nNach jedem Import wird ein automatisches Backup erstellt (einmal am Tag).
Back up now	Jetzt sichern
Change password	Passwort ändern
Backups are encrypted with this password (AES-256). Keep it safe: without it a backup cannot be opened. 	Backups werden mit diesem Passwort (AES-256) verschlüsselt. Bewahre es sicher auf: ohne es lässt sich ein Backup nicht öffnen. 
It is stored in the app so automatic backups can use it.	Es wird in der App gespeichert, damit automatische Backups es nutzen können.
Password	Passwort
Repeat password	Passwort wiederholen
Backup password	Backup-Passwort
Please use at least 6 characters.	Bitte verwende mindestens 6 Zeichen.
The two passwords differ.	Die beiden Passwörter sind unterschiedlich.
spielraum-backup-{0}.zip	spielraum-backup-{0}.zip
spielraum-{0}-backup-{1}.zip	spielraum-{0}-backup-{1}.zip
Spielraum {0} backup of {1}. Restore: Spielraum ⋮ → Restore backup.\n	Spielraum-Backup {0} von {1}. Wiederherstellen: Spielraum ⋮ → Backup wiederherstellen.\n
/Spielraum	/Spielraum
cannot create {0}	{0} kann nicht erstellt werden
Backup saved: Download/Spielraum/{0}	Backup gespeichert: Download/Spielraum/{0}
Backup saved	Backup gespeichert
Download/Spielraum/{0}	Download/Spielraum/{0}
Share backup	Backup teilen
Backup failed	Backup fehlgeschlagen
Password of the backup	Passwort des Backups
Restore failed	Wiederherstellen fehlgeschlagen
Restore backup?	Backup wiederherstellen?
All data on this phone is replaced by the backup.	Alle Daten auf diesem Handy werden durch das Backup ersetzt.
Restore	Wiederherstellen
This ZIP is not a Spielraum backup.	Dieses ZIP ist kein Spielraum-Backup.
Backup restored	Backup wiederhergestellt
Wrong password.	Falsches Passwort.
No file picker	Keine Dateiauswahl
Importing …	Importiere …
{0} is larger than 50 MB.	{0} ist größer als 50 MB.
{0} is an encrypted ZIP — to restore a backup use ⋮ → Restore backup.	{0} ist ein verschlüsseltes ZIP — zum Wiederherstellen eines Backups ⋮ → Backup wiederherstellen nutzen.
Bookings added by hand	Manuell hinzugefügte Buchungen
A booking you added by hand is now in the import. Replace it with the imported one? (Otherwise it counts twice.)	Eine manuell hinzugefügte Buchung ist jetzt im Import enthalten. Durch die importierte ersetzen? (Sonst wird sie doppelt gezählt.)
{0} bookings you added by hand are now in the import. Replace them with the imported ones? (Otherwise they count twice.)	{0} manuell hinzugefügte Buchungen sind jetzt im Import enthalten. Durch die importierten ersetzen? (Sonst werden sie doppelt gezählt.)
Replace	Ersetzen
Keep both	Beide behalten
{0}\n{1}: {2} bookings, {3} new	{0}\n{1}: {2} Buchungen, {3} neu
 ({0} already there)	 ({0} schon vorhanden)
, {0} pending/declined skipped	, {0} offene/abgelehnte übersprungen
{0}\n✕ Could not read the file: {1}	{0}\n✕ Datei konnte nicht gelesen werden: {1}
\n\n{0} possible recurring payments to review.	\n\n{0} mögliche wiederkehrende Zahlungen zum Prüfen.
Imported	Importiert
Import	Importieren
Please enter an amount like 12,50.	Bitte einen Betrag wie 12,50 eingeben.
{0} % of income	{0} % der Einnahmen
max {0} · min {1}	max {0} · min {1}
recurring {0}	wiederkehrende {0}
Own transfers	Eigene Umbuchungen
Tax refunds	Steuererstattungen
Reimbursements	Erstattungen
Savings & investing	Sparen & Anlegen
Housing	Wohnen
Energy, phone & internet	Energie, Telefon & Internet
Insurance	Versicherungen
Subscriptions	Abos
Groceries & drugstore	Lebensmittel & Drogerie
Eating out	Auswärts essen
Transport	Mobilität
Car & fuel	Auto & Tanken
Health	Gesundheit
Shopping	Einkaufen
Leisure	Freizeit
Travel	Reisen
Fees & taxes	Gebühren & Steuern
Gifts & donations	Geschenke & Spenden
Other	Sonstiges
weekly	wöchentlich
every 2 weeks	alle 2 Wochen
monthly	monatlich
every 2 months	alle 2 Monate
quarterly	vierteljährlich
every 6 months	halbjährlich
yearly	jährlich
Counts in the Spielraum	Zählt im Spielraum
Reimbursable	Erstattungsfähig
Variable spending	Variable Ausgaben
Transfers	Umbuchungen
Overruns only	Nur Überschreitungen
Overruns and leftovers	Überschreitungen und Reste
Salary to salary	Gehalt bis Gehalt
Calendar month	Kalendermonat
Available today	Heute verfügbar
Within days	Innerhalb weniger Tage
Long-term	Langfristig
cash or call money you can withdraw on the day	Bargeld oder Tagesgeld, das du am selben Tag abheben kannst
stocks, ETFs, funds — selling takes a few days	Aktien, ETFs, Fonds — Verkauf dauert einige Tage
fixed-term deposits, pension, building savings …	Festgeld, Altersvorsorge, Bausparen …
open	offen
overdue	überfällig
partly received	teilweise erhalten
done	erledigt
matched	zugeordnet
closed short	mit weniger abgeschlossen
not on the usual day	nicht am üblichen Tag
a second booking in the same period	eine zweite Buchung im selben Zeitraum
This is an Excel .xlsx file. Please export CSV instead.	Das ist eine Excel-Datei (.xlsx). Bitte exportiere stattdessen CSV.
The ZIP file contains no bank export.	Die ZIP-Datei enthält keinen Bankexport.
XML file is not a CAMT bank statement.	Die XML-Datei ist kein CAMT-Kontoauszug.
new category without id or name	neue Kategorie ohne ID oder Name
different amount	anderer Betrag
"""
}
