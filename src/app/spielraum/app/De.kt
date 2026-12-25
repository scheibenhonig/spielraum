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

    /** names in the demo data (core/Demo.kt) in the app's language */
    fun demoName(s: String): String = if (I18n.de) DEMO[s] ?: s else s

    private val DEMO = mapOf(
        "Bike" to "Fahrrad",
        "Sofa" to "Sofa",
        "Return: Zalando" to "Rücksendung: Zalando",
        "Birthday dinner: friends pay back" to "Geburtstagsessen: Freunde zahlen zurück",
        "Flea market" to "Flohmarkt",
        "Winter coat" to "Winterjacke",
        "Holiday" to "Urlaub",
        "Emergency fund" to "Notgroschen",
    )

    fun rules(): List<Pair<Regex, String>> = listOf(
        Regex("""^different amount \(usually (.+)\)$""") to "anderer Betrag (sonst \$1)",
        Regex("""^text differs \(no “(.+)”\)$""") to "anderer Text (ohne „\$1“)",
        Regex("""^(.+) is a PDF\. PDF statements cannot be read; please export CSV \(or CAMT\) instead\.$""") to "\$1 ist ein PDF. PDF-Kontoauszüge kann Spielraum nicht lesen – exportiere stattdessen eine CSV-Datei (oder CAMT).",
        Regex("""^(.+) looks like MT940\. Please export CSV or CAMT instead\.$""") to "\$1 sieht nach MT940 aus. Bitte exportiere stattdessen CSV oder CAMT.",
        Regex("""^(.+): unknown format\. Supported: Volksbank CSV, Revolut CSV, Trade Republic CSV, CAMT XML\.$""") to "\$1: unbekanntes Format. Unterstützt werden Volksbank-CSV, Revolut-CSV, Trade-Republic-CSV und CAMT-XML.",
        Regex("""^Upload: the server does not let Spielraum write \((\d+)\)\. Check on the server that the folder is writable \(owner and rights\) and has space\.$""") to "Hochladen: Der Server lässt Spielraum nicht schreiben (\$1). Prüfe auf dem Server, ob der Ordner beschreibbar ist (Besitzer und Rechte) und genug Platz hat.",
        Regex("""^(Upload|Download): access denied \((\d+)\)\. Check user name and password\.$""") to "\$1: Zugriff verweigert (\$2). Benutzername und Passwort prüfen.",
        Regex("""^(Upload|Download): folder not found \(404\)\. Check the address\.$""") to "\$1: Ordner nicht gefunden (404). Adresse prüfen.",
        Regex("""^(Upload|Download): the server answered (\d+)\.$""") to "\$1: Der Server hat mit \$2 geantwortet.",
        Regex("""^Server not reachable \((.*)\)\. Check the address and the connection\.$""") to "Server nicht erreichbar (\$1). Adresse und Verbindung prüfen.",
        Regex("""^XML file could not be read: (.*)$""") to "Die XML-Datei konnte nicht gelesen werden: \$1",
        Regex("""^The ZIP file could not be read: (.*)$""") to "Die ZIP-Datei konnte nicht gelesen werden: \$1",
        Regex("""^Not a Spielraum backup \((.*)\)$""") to "Kein Spielraum-Backup (\$1)",
        Regex("""^Plan: (.*) on (\d{4})-(\d{2})-(\d{2}) \(save up\)$""") to "Geplant: \$1 am \$4.\$3.\$2 (ansparen)",
        Regex("""^Plan: (.*) on (\d{4})-(\d{2})-(\d{2})$""") to "Geplant: \$1 am \$4.\$3.\$2",
        Regex("""^Expected: (.*) on (\d{4})-(\d{2})-(\d{2})$""") to "Erwartet: \$1 am \$4.\$3.\$2",
        Regex("""^Booking: (.*) on (\d{4})-(\d{2})-(\d{2}) \(cash\)$""") to "Buchung: \$1 am \$4.\$3.\$2 (bar)",
        Regex("""^Booking: (.*) on (\d{4})-(\d{2})-(\d{2})$""") to "Buchung: \$1 am \$4.\$3.\$2",
        Regex("""^Link (\d+): “(.+)” is missing$""") to "Link \$1: „\$2“ fehlt",
        Regex("""^Link (\d+): amount “(.*)” is not a number$""") to "Link \$1: Betrag „\$2“ ist keine Zahl",
        Regex("""^Link (\d+): date “(.*)” is not a date$""") to "Link \$1: Datum „\$2“ ist kein Datum",
        Regex("""^Link (\d+): unknown kind “(.*)” \(plan or booking\)$""") to "Link \$1: unbekannte Art „\$2“ (plan oder booking)",
        Regex("""^(.+): category “(.+)” is unknown, using Other$""") to "\$1: Kategorie „\$2“ ist unbekannt – Sonstiges wird verwendet",
        Regex("""^(.+): account “(.+)” not found, any account$""") to "\$1: Konto „\$2“ nicht gefunden – gilt für jedes Konto",
        Regex("""^(.+): account “(.+)” not found, using Cash$""") to "\$1: Konto „\$2“ nicht gefunden – Bargeld wird verwendet",
        Regex("""^unknown item (.*)$""") to "unbekannter Eintrag \$1",
        Regex("""^unknown category “(.*)” for (.+)$""") to "unbekannte Kategorie „\$1“ für \$2",
        Regex("""^rule for payments to “(.*)”$""") to "Regel für Zahlungen an „\$1“",
        Regex("""^rule for money from “(.*)”$""") to "Regel für Eingänge von „\$1“",
        Regex("""^category (.+)$""") to "Kategorie \$1",
        Regex("""^Unsupported ZIP compression (.+)$""") to "Nicht unterstützte ZIP-Komprimierung (\$1)",
        Regex("""^cannot create (.+)$""") to "\$1 konnte nicht angelegt werden",
        // low-level JSON parser messages (Json.kt)
        Regex("""^(unexpected (text at \d+|end|'.*' at \d+)|bad (literal|number) at \d+|expected .{1,6} at \d+|unterminated string)$""") to "Der Text ist kein gültiges JSON.",
    )

    private val DATA = """
Planned & saving up	Geplant & Ansparen
More than came in	Mehr als eingenommen
Where your money goes	Wohin dein Geld geht
= {0}	= {0}
Blocks for the income of this cycle, coloured by where the money goes. The list below has the amounts.	Blöcke für die Einnahmen dieses Zyklus, gefärbt danach, wohin das Geld geht. Die Beträge stehen in der Liste darunter.
Filled = already paid or received · outlined = still to come. Tap a colour to highlight it.	Gefüllt = schon bezahlt oder eingegangen · umrandet = kommt noch. Tippe auf eine Farbe, um sie hervorzuheben.
Amounts	Beträge
{0} ×	{0} ×
Money	Geld
Settings	Einstellungen
Data	Daten
Help topics	Hilfethemen
Import transactions	Umsätze importieren
More	Mehr
More …	Mehr …
Go to the overview	Zur Übersicht
Import a file	Datei importieren
Go to recurring payments	Zu den wiederkehrenden Zahlungen
Go to budgets	Zu den Budgets
Open Set aside & deficit	Zurückgelegt & Defizit öffnen
Go to transactions	Zu den Umsätzen
All help topics	Alle Hilfethemen
Short answers to the most common questions. The ⓘ next to a section opens the matching topic.	Kurze Antworten auf die häufigsten Fragen. Das ⓘ neben einem Bereich öffnet das passende Thema.
Budgets this cycle	Budgets in diesem Zyklus
Unsupported ZIP (data descriptor)	Nicht unterstütztes ZIP-Format (Data Descriptor)
Unsupported AES strength	Nicht unterstützte AES-Verschlüsselung
Backup is damaged (MAC mismatch)	Das Backup ist beschädigt (Prüfsumme stimmt nicht).
Unsupported ZIP encryption	Nicht unterstützte ZIP-Verschlüsselung
Backup is damaged (CRC mismatch)	Das Backup ist beschädigt (CRC-Prüfsumme stimmt nicht).
state did not settle	Die Berechnung ist nicht zu einem Ergebnis gekommen.
Backup is damaged (size)	Das Backup ist beschädigt (Größe stimmt nicht).
Not a Spielraum backup	Kein Spielraum-Backup
Language	Sprache
Automatic (phone: {0})	Automatisch (Systemsprache: {0})
Spielraum	Spielraum
Overview	Übersicht
Recurring	Wiederkehrend
Budgets	Budgets
Transactions	Umsätze
Accounts & balances	Konten & Kontostände
Cycle (what a “month” is)	Zyklus (was als „Monat“ gilt)
Categories & text rules	Kategorien & Textregeln
Set aside & deficit	Zurückgelegt & Defizit
Profiles (e.g. demo data)…	Profile (z. B. Demodaten)…
Back up data	Daten sichern
Restore backup	Backup wiederherstellen
How to export from your bank	So exportierst du von deiner Bank
How to export	So exportierst du deine Umsätze
How the Spielraum is calculated	So wird der Spielraum berechnet
The Spielraum	So wird der Spielraum berechnet
Links for AI assistants	Links für KI-Assistenten
Share log	Protokoll teilen
About	Über Spielraum
Delete all data	Alle Daten löschen
Delete all data?	Alle Daten löschen?
All imported transactions, accounts, budgets, plans and decisions are deleted from this phone. Settings and the backup password stay.	Alle importierten Buchungen, Konten, Budgets, Pläne und Entscheidungen werden von diesem Handy gelöscht. Einstellungen und das Backup-Passwort bleiben erhalten.
Delete	Löschen
Cancel	Abbrechen
Spielraum {0}	Spielraum {0}
Tracks your fixed costs and shows how much you can still spend in this cycle.\n\n	Behält deine Fixkosten im Blick und zeigt, wie viel du in diesem Zyklus noch ausgeben kannst.\n\n
All data stays on this phone (app storage, deleted when the app is uninstalled): the app has no internet permission. 	Alle Daten bleiben auf diesem Handy – die App hat gar keine Internetberechtigung. Sie liegen im App-Speicher und werden beim Deinstallieren gelöscht. 
Data comes only from bank exports you import (Volksbank CSV, Revolut CSV, CAMT XML).\n\n	Die Daten stammen nur aus Bankexporten, die du importierst (Volksbank-CSV, Revolut-CSV, CAMT-XML).\n\n
Backups: ⋮ → Back up data (password-protected ZIP in Download/Spielraum).\n\nFor problems: ⋮ → Share log, and send the file.	Backups: ⋮ → Daten sichern (passwortgeschütztes ZIP in Download/Spielraum).\n\nBei Problemen: ⋮ → Protokoll teilen und die Datei senden.
  (demo)	  (Testdaten)
＋ New empty profile…	＋ Neues leeres Profil…
＋ Demo profile (test data)	＋ Demo-Profil (Testdaten)
Profiles	Profile
New profile	Neues Profil
Name, e.g. Household	Name, z. B. Haushalt
Help	Hilfe
Each profile has its own data (bookings, decisions, budgets, plans, backup password). 	Jedes Profil hat seine eigenen Daten (Buchungen, Entscheidungen, Budgets, Pläne, Backup-Passwort). 
The demo profile is filled with test data relative to the day it was made; “Reset demo data” makes it current again. 	Das Demo-Profil enthält Testdaten, die vom Tag seiner Erstellung ausgehen; „Demodaten auf heute zurücksetzen“ bringt sie wieder auf den aktuellen Stand. 
Use it to try things out, or to describe a problem so it can be reproduced. Your own data is never touched.	Nutze es zum Ausprobieren oder um ein Problem so zu beschreiben, dass es sich nachstellen lässt. Deine eigenen Daten bleiben dabei unberührt.
Switch to {0}	Zu {0} wechseln
Rename…	Umbenennen…
Rename	Umbenennen
Name	Name
Reset demo data to today	Demodaten auf heute zurücksetzen
Delete…	Löschen…
Delete the profile {0}?	Profil {0} löschen?
All its data is deleted from this phone.	Alle Daten dieses Profils werden von diesem Handy gelöscht.
Demo profile	Demo-Profil
There is a demo profile already. Switch to it and reset its data to today?	Es gibt schon ein Demo-Profil. Dorthin wechseln und die Demodaten auf heute zurücksetzen?
Reset and open	Zurücksetzen und öffnen
Demo	Demo
Creating demo data …	Demodaten werden erstellt …
\n\nOpen such a link on this phone, or share / copy the text with the links to Spielraum. 	\n\nÖffne so einen Link auf diesem Handy oder teile den Text, der die Links enthält, mit Spielraum. 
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
Something went wrong	Etwas ist schiefgelaufen
Could not save	Speichern fehlgeschlagen
Spielraum · {0}	Spielraum · {0}
＋ Plan	＋ Planen
＋ Recurring	＋ Wiederkehrend
＋ Budget	＋ Budget
＋ Booking	＋ Buchung
Loading …	Wird geladen …
This cycle	Dieser Zyklus
Welcome to Spielraum	Willkommen bei Spielraum
\nImport an export of your account transactions (Volksbank CSV, Revolut CSV or CAMT XML). 	\nImportiere einen Export deiner Kontoumsätze (Volksbank-CSV, Revolut-CSV oder CAMT-XML). 
Spielraum finds your recurring payments, you confirm them, and it shows how much you can still spend in this cycle.\n\n	Spielraum findet deine wiederkehrenden Zahlungen, du bestätigst sie, und dann siehst du, wie viel du in diesem Zyklus noch ausgeben kannst.\n\n
Tip: export 6–12 months so recurring payments can be recognised.\n	Tipp: Exportiere 6–12 Monate, damit Spielraum wiederkehrende Zahlungen erkennen kann.\n
Import bank export	Bankexport importieren
How to export from my bank	So exportierst du von deiner Bank
Restore a backup	Backup wiederherstellen
Try with demo data	Mit Demodaten ausprobieren
The demo opens as a separate profile; your own data stays apart (⋮ → Profiles).	Die Demo läuft in einem eigenen Profil, deine Daten bleiben davon getrennt (⋮ → Profile).
salary to salary ({0})	von Gehalt zu Gehalt ({0})
calendar month (no main income yet)	Kalendermonat (noch keine Haupteinnahme)
calendar month	Kalendermonat
from day {0}	monatlich ab dem {0}.
Spielraum until {0}	Spielraum bis {0}
of {0} income	von {0} Einnahmen
≈ {0} per day for {1} day{2}	≈ {0} pro Tag für {1} {2:Tag|Tage}
This cycle costs more than it brings in	Dieser Zyklus kostet mehr, als er einbringt
What you can still spend and end the cycle no poorer than you started it.	So viel kannst du noch ausgeben, ohne am Zyklusende schlechter dazustehen als zu Beginn.
How it is calculated · {0}	Berechnung · {0}
Income received	Erhaltene Einnahmen
salary, refunds, other money in	Gehalt, Rückzahlungen, sonstige Geldeingänge
Income still expected	Noch erwartete Einnahmen
confirmed recurring income	bestätigte wiederkehrende Einnahmen
Fixed costs paid	Bezahlte Fixkosten
Fixed costs still due	Noch offene Fixkosten
Variable spending so far	Variable Ausgaben bisher
Planned, paid	Geplant, bezahlt
Planned, still due	Geplant, noch offen
Saving up	Ansparen
share of this cycle for planned purchases	Anteil dieses Zyklus für geplante Käufe
Transfers to other accounts	Umbuchungen auf andere Konten
accounts not counted, e.g. savings	Konten, die nicht mitzählen, z. B. Sparkonten
Money back that did not come	Ausgebliebene Rückzahlungen
refunds closed with less than expected	weniger zurückbekommen als erwartet
Budget overruns	Budget-Überschreitungen
made up from earlier cycles: {0}	Ausgleich für frühere Zyklen: {0}
Budget leftover	Budget-Rest
carried from earlier cycles: {0}	aus früheren Zyklen übertragen: {0}
what is left of your budgets	was von deinen Budgets noch übrig ist
Not in the Spielraum: {0} (tax refunds, money expected back, paid from pots) — still in the balance.	Nicht im Spielraum: {0} (Steuererstattungen, erwartete Rückzahlungen, aus Töpfen bezahlt) – im Kontostand aber enthalten.
Cycle: {0}	Zyklus: {0}
Liquidity	Liquidität
Balance at cycle start	Kontostand zu Zyklusbeginn
on {0}, before its bookings	am {0}, vor den Buchungen des Tages
Balance today	Kontostand heute
{0} account{1} · data as of {2}	{0} {1:Konto|Konten} · Stand {2}
Lowest point	Tiefpunkt
on {0} · with fixed costs and budgets	am {0} · mit Fixkosten und Budgets
Expected at cycle end	Erwartet am Zyklusende
if you spend nothing beyond fixed costs and budgets	wenn du über Fixkosten und Budgets hinaus nichts ausgibst
Not in the Spielraum	Nicht im Spielraum
this cycle: tax refunds, money expected back, paid from pots	in diesem Zyklus: Steuererstattungen, erwartete Rückzahlungen, aus Töpfen bezahlt
Still to come back	Kommt noch zurück
Forecast for 6 months	Prognose für 6 Monate
balance with recurring payments and budgets	Kontostand mit wiederkehrenden Zahlungen und Budgets
Your balance is expected to go below zero on {0}, before money comes in. 	Dein Kontostand rutscht voraussichtlich am {0} ins Minus, bevor wieder Geld eingeht. 
The Spielraum may be positive, but there is not enough money on the account at that time.	Auch wenn der Spielraum positiv ist: Zu diesem Zeitpunkt ist nicht genug Geld auf dem Konto.
 · {0} set aside	 · {0} angespart
Planned & expected   ·   all ›	Geplant & erwartet   ·   alle ›
Fixed costs & income this cycle	Fixkosten & Einnahmen in diesem Zyklus
No confirmed recurring payments yet.	Noch keine bestätigten wiederkehrenden Zahlungen.
Nothing in this cycle.	Nichts in diesem Zyklus.
Salary to salary — 	Gehalt bis Gehalt – 
no main income yet	noch keine Haupteinnahme
Calendar month (1st to last day)	Kalendermonat (1. bis letzter Tag)
Fixed start day	Fester Starttag
 (day {0})	 (Tag {0})
Cycle	Zyklus
Automatic: largest monthly income ≥ {0}	Automatisch: größte monatliche Einnahme ≥ {0}
Main income	Haupteinnahme
Day of the month the cycle starts (1–31):	Tag im Monat, an dem der Zyklus beginnt (1–31):
Recurring income	Wiederkehrende Einnahmen
 / month	 / Monat
Fixed costs	Fixkosten
Left after fixed costs	Übrig nach Fixkosten
Group by	Gruppieren nach
Income / spending	Einnahmen / Ausgaben
Status	Status
Category	Kategorie
✕ Clear all	✕ Filter zurücksetzen
Due this cycle: payments ▾	Fällig in diesem Zyklus: Ausgaben ▾
Due this cycle: income ▾	Fällig in diesem Zyklus: Einnahmen ▾
Due this cycle ▾	Fällig in diesem Zyklus ▾
Due this cycle	Fällig in diesem Zyklus
Due this cycle (until {0})	Fällig in diesem Zyklus (bis {0})
Payments and income	Ausgaben und Einnahmen
Payments only	Nur Ausgaben
Income only	Nur Einnahmen
Off	Aus
Due until {0} ({1}) · {2}	Fällig bis {0} ({1}) · {2}
Nothing still due in this cycle.	In diesem Zyklus steht nichts mehr an.
Not counted ({0})	Nicht gezählt ({0})
Overdue: the date has passed but the bank's newest export does not reach it yet. Not found: the export covers the 	Überfällig: Der Termin ist vorbei, aber der neueste Bankexport reicht noch nicht so weit. Nicht gefunden: Der Export deckt den 
date, but no booking is there — still counted until it is booked or you confirm it was skipped.	Termin ab, aber es gibt keine passende Buchung – die Zahlung zählt weiter, bis sie gebucht ist oder du bestätigst, dass sie übersprungen wurde.
No recurring payments recognised yet. They need at least 3 monthly bookings (2 for yearly ones) — 	Noch keine wiederkehrenden Zahlungen erkannt. Dafür sind mindestens 3 monatliche Buchungen nötig (bei jährlichen 2) – 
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
{0} · ended {1}	{0} · beendet am {1}
{0} · ends {1} · next ≈ {2}	{0} · endet am {1} · nächste ≈ {2}
{0} · last {1} — ended? set an end date	{0} · zuletzt {1} – beendet? Dann Enddatum festlegen
{0} · {1} · next ≈ {2}	{0} · {1} · nächste ≈ {2}
Carry-over of budgets	Übertrag der Budgets
Spread over	Übertragen auf
The next cycle	Den nächsten Zyklus
The next 2 cycles	Die nächsten 2 Zyklen
The next 3 cycles	Die nächsten 3 Zyklen
Carry-over	Übertrag
At the end of a cycle, a budget's overrun (or leftover) can be carried into the next cycles: 	Am Ende eines Zyklus kannst du die Überschreitung (oder den Rest) eines Budgets in die nächsten Zyklen übertragen: 
an overrun makes the budget smaller and is made up in the Spielraum (line “Budget overruns”), so you end the cycle that much better off; 	Eine Überschreitung verkleinert das Budget und wird im Spielraum ausgeglichen (Zeile „Budget-Überschreitungen“), sodass du den Zyklus entsprechend besser abschließt; 
a leftover makes the budget bigger and comes from the earlier cycle (line “Budget leftover”), so it does not cut into the new Spielraum.\n\n	ein Rest vergrößert das Budget und stammt aus dem früheren Zyklus (Zeile „Budget-Rest“), sodass er den neuen Spielraum nicht schmälert.\n\n
On: applied automatically when a new cycle starts (Undo on the budget's page). Off: Spielraum asks you per budget. 	An: wird automatisch angewendet, wenn ein neuer Zyklus beginnt (rückgängig machen kannst du das auf der Budget-Seite). Aus: Spielraum fragt dich für jedes Budget einzeln. 
Each budget can have its own setting (its page → Carry-over).	Jedes Budget kann eine eigene Einstellung haben (Budget-Seite → Übertrag).
Budgets of the last cycle	Budgets des letzten Zyklus
Nothing to decide.	Nichts zu entscheiden.
Cycle {0}. An overrun carried makes the next budgets smaller and is made up in the Spielraum; 	Zyklus {0}\nEine übertragene Überschreitung verkleinert die nächsten Budgets und wird im Spielraum ausgeglichen; 
a leftover carried makes them bigger.	ein übertragener Rest vergrößert sie.
{0} over	{0} überschritten
{0} left	{0} übrig
spent {0} of {1} · tap to decide	{0} von {1} ausgegeben · zum Entscheiden tippen
Carry into the next cycle	In den nächsten Zyklus übertragen
Spread over the next 2 cycles	Auf die nächsten 2 Zyklen verteilen
Spread over the next 3 cycles	Auf die nächsten 3 Zyklen verteilen
Don't carry	Nicht übertragen
Don't carry any	Nichts übertragen
Carry-over: {0}	Übertrag: {0}
 · over {0} cycle{1}	 · über {0} {1:Zyklus|Zyklen}
results are offered at the end of each cycle to carry by hand	am Ende jedes Zyklus entscheidest du selbst, was übertragen wird
applied automatically when a new cycle starts	passiert automatisch, wenn ein neuer Zyklus beginnt
Budgets of {0}: {1} over, 	Budgets von {0}: {1} überschritten, 
{0} with money left. Carry into the next cycles?	{0} mit Rest. In die nächsten Zyklen übertragen?
Decide	Entscheiden
Use average spending as budgets	Durchschnittsausgaben als Budgets übernehmen
Budgets are limits per cycle and category (e.g. 400 € for groceries). 	Budgets sind Obergrenzen pro Zyklus und Kategorie (z. B. 400 € für Lebensmittel). 
What is left of them is set aside in the Spielraum. Tap a category below to set one.	Der Rest davon ist im Spielraum schon eingeplant. Tippe unten auf eine Kategorie, um ein Budget festzulegen.
{0} of {1}	{0} von {1}
{0} − {1} overrun from before	{0} − {1} Überschreitung aus früheren Zyklen
{0} + {1} left over from before	{0} + {1} Rest aus früheren Zyklen
 · {0} of it for recurring payments still due	 · davon {0} für noch offene wiederkehrende Zahlungen
 · ⚠ recurring {0} / month is more	 · ⚠ wiederkehrend {0} / Monat – mehr als das Budget
 · Ø {0} / month	 · Ø {0} / Monat
Spending by category	Ausgaben nach Kategorie
Ø month	Ø Monat
this cycle	Dieser Zyklus
No spending in the data yet.	Noch keine Ausgaben in den Daten.
budget {0}	Budget {0}
no budget · tap to set	kein Budget · zum Festlegen tippen
Ø month: average of the last 3 complete months. Both columns include recurring payments, like the budgets. This cycle: {0}.	Ø Monat: Durchschnitt der letzten 3 vollständigen Monate. Beide Spalten enthalten wiederkehrende Zahlungen, genau wie die Budgets. Dieser Zyklus: {0}
Budget for …	Budget für …
Average: {0}\nThis cycle so far: {1}	Durchschnitt: {0}\nBisher in diesem Zyklus: {1}
\nRecurring payments: {0} / month	\nWiederkehrende Zahlungen: {0} / Monat
\nCurrent budget: {0}	\nAktuelles Budget: {0}
Amount per cycle, e.g. 250	Betrag pro Zyklus, z. B. 250
now {0}	jetzt {0}
This cycle {0}	Dieser Zyklus {0}
Save	Speichern
Budget	Budget
Please enter an amount like 250.	Bitte gib einen Betrag ein, z. B. 250.
Budget below the recurring payments	Budget kleiner als die wiederkehrenden Zahlungen
{0} has {1} / month in confirmed recurring payments. 	In {0} gibt es bestätigte wiederkehrende Zahlungen von {1} / Monat. 
A budget of {0} will be exceeded every cycle. Set it anyway?	Ein Budget von {0} wird in jedem Zyklus überschritten. Trotzdem festlegen?
Set {0}	Trotzdem {0} festlegen
Use {0}	{0} verwenden
Bookings	Buchungen
Search name, purpose, amount	Name, Zweck oder Betrag suchen
Category ▾	Kategorie ▾
Show category	Kategorie anzeigen
Newest first	Neueste zuerst
Oldest first	Älteste zuerst
Amount: lowest first	Betrag: aufsteigend
Amount: highest first	Betrag: absteigend
Name A–Z	Name A–Z
Name Z–A	Name Z–A
Sort	Sortieren
✕ Incoming	✕ Eingehend
✕ Outgoing	✕ Ausgehend
In / out ▾	Ein-/Ausgänge ▾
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
{0} booking{1} · sum {2}	{0} {1:Buchung|Buchungen} · Summe {2}
↺ Automatic	↺ Automatisch
＋ New category…	＋ Neue Kategorie…
Name, e.g. Hobby	Name, z. B. Hobby
Symbol or emoji (optional)	Symbol oder Emoji (optional)
New category	Neue Kategorie
Create	Erstellen
Review “Other”	„Sonstiges“ prüfen
Share for AI…	Mit KI kategorisieren…
Import AI answer	KI-Antwort importieren
Nothing left in “Other”. 🎉	Nichts mehr in „Sonstiges“. 🎉
{0} bookings from {1} counterparties. Tap one to choose a category for all its bookings 	Buchungen: {0} · Empfänger/Absender: {1}. Tippe auf einen Eintrag, um für alle seine Buchungen 
(also future ones). To change a single booking, open it with ›.	(auch künftige) eine Kategorie zu wählen. Eine einzelne Buchung änderst du über ›.
{0} booking{1} · last {2}	{0} {1:Buchung|Buchungen} · zuletzt {2}
Category for “{0}”	Kategorie für „{0}“
Not in the Spielraum: e.g. a tax refund — it stays in your balance, but does not raise what you can spend.\n\n	Nicht im Spielraum: z. B. eine Steuererstattung – sie bleibt auf deinem Konto, erhöht aber nicht, was du ausgeben kannst.\n\n
Money you lay out and get back (deposit, business trip, returned goods, friends paying their share): open the payment → 	Geld, das du auslegst und zurückbekommst (Kaution, Dienstreise, Rücksendung, Freunde zahlen ihren Anteil): Öffne die Zahlung → 
“Expect money back…”. The part that comes back stays out of the Spielraum, and so does the money when it comes.	„Rückzahlung erwarten…“. Der Teil, der zurückkommt, bleibt außerhalb des Spielraums – ebenso das Geld, wenn es eingeht.
In the Spielraum	Im Spielraum
↺ Default (category / rule)	↺ Standard (Kategorie / Regel)
payments to	Zahlungen an
money from	Eingänge von
Default	Standard
Only this booking	Nur diese Buchung
All {0} “{1}” (also future ones)	Alle {0} „{1}“ (auch künftige)
   (yours)	   (eigene)
Categories	Kategorien
＋ New	＋ Neu
Text rules	Textregeln
Delete {0}?	{0} löschen?
Its bookings go back to automatic categories; rules and budgets for it are removed.	Die Buchungen darin bekommen wieder automatisch eine Kategorie; Regeln und Budgets dieser Kategorie werden gelöscht.
closed · {0} of {1} came	abgeschlossen · {0} von {1} eingegangen
{0} of {1} {2} · {3} open	{0} von {1} {2} · {3} offen
received	erhalten
booked	gebucht
booked {0} · {1}	gebucht {0} · {1}
{0} bookings · {1}	{0} Buchungen · {1}
expected back by {0} — overdue	erwartet bis {0} – überfällig
overdue since {0} — not in the data yet	überfällig seit {0} – noch keine passende Buchung
expected back by {0}	erwartet bis {0}
due {0}	fällig am {0}
{0} planned & expected · {1} open	{0} geplant & erwartet · {1} offen
 · {0} still expected	 · {0} ausstehend
Nothing here. Plan a payment with ＋ Plan on the overview, or open a payment → “Expect money back…”.	Keine Einträge. Plane eine Zahlung mit „＋ Planen“ in der Übersicht oder öffne eine Ausgabe → „Rückzahlung erwarten…“.
What, e.g. Bike	Was, z. B. Fahrrad
Amount, e.g. 1000	Betrag, z. B. 1000
Expected income  ⇄	Erwartete Einnahme  ⇄
Payment  ⇄	Ausgabe  ⇄
By {0}	Fällig am {0}
Any account ▾	Beliebiges Konto ▾
Expected on account	Erwartet auf Konto
Any account	Beliebiges Konto
Save up for it (set aside a share every day until the date)	Dafür ansparen (bis zum Termin täglich einen Anteil zurücklegen)
Put the money aside when it arrives (gift, bonus …) — income only	Geld bei Eingang zurücklegen (Geschenk, Bonus …) – nur bei Einnahmen
Shop / name in the booking (optional, for matching)	Geschäft / Name in der Buchung (optional, zum Zuordnen)
It counts in the Spielraum of the cycle it is due in, until a booking with a similar amount around the date is found. 	Die Zahlung zählt im Spielraum des Zyklus, in dem sie fällig ist, bis rund um den Termin eine Buchung mit ähnlichem Betrag gefunden wird. 
Saving up spreads it over the time until the date instead; the purchase is then paid from the savings.	Beim Ansparen wird sie stattdessen auf die Zeit bis zum Termin verteilt; der Kauf wird dann aus dem Angesparten bezahlt.
Plan a payment	Zahlung planen
Edit plan	Plan bearbeiten
Plan	Planen
Please enter a name and an amount.	Bitte gib einen Namen und einen Betrag ein.
money expected back	erwartete Rückzahlung
saving up	wird angespart
expected income	erwartete Einnahme
planned payment	geplante Zahlung
Expected on {0} — only bookings there match.	Erwartet auf {0} – nur Buchungen auf diesem Konto passen.
 This account is not counted, so it is not in the Spielraum.	 Dieses Konto wird nicht gezählt und ist daher nicht im Spielraum.
For: {0}	Für: {0}
Expected back	Zurückerwartet
Received	Erhalten
Counts in the Spielraum: {0} of {1} (the part that does not come back).	Zählt im Spielraum: {0} von {1} (der Teil, der nicht zurückkommt).
 Did not come back: {0}, counted in the cycle of {1}.	 Nicht zurückgekommen: {0}, gezählt im Zyklus vom {1}.
Set aside by today	Bis heute zurückgelegt
≈ {0} per month from {1} to {2}. 	≈ {0} pro Monat vom {1} bis {2}. 
This cycle: {0} less Spielraum.	In diesem Zyklus: {0} weniger Spielraum.
Matched booking	Zugeordnete Buchung
Matched bookings ({0})	Zugeordnete Buchungen ({0})
 · matched by you	 · von dir zugeordnet
 · found automatically	 · automatisch gefunden
✕ Not this	✕ Nicht diese
Match a booking…	Buchung zuordnen…
＋ Match another booking…	＋ Weitere Buchung zuordnen…
bookings within 5 % of {0} first, or search	zuerst Buchungen um {0} (±5 %), sonst suchen
Close — no more is coming	Abschließen – es kommt nichts mehr
what did not come back counts in this cycle	was nicht zurückkommt, zählt in diesem Zyklus
stop expecting it	nicht mehr erwarten
Reopen	Wieder öffnen
still expecting money	es wird noch Geld erwartet
Edit…	Bearbeiten…
Not done yet	Noch nicht erledigt
Mark as done	Als erledigt markieren
without a matching booking (e.g. paid in cash)	ohne passende Buchung (z. B. bar bezahlt)
the whole payment counts again	die ganze Zahlung zählt wieder
Match: {0}	Zuordnen: {0}
Suggestions: payments within 5 % of {0} around {1}. 	Vorschläge: Ausgänge mit bis zu 5 % Abweichung von {0}, rund um den {1}. 
Suggestions: money in within 5 % of {0} around {1}. 	Vorschläge: Eingänge mit bis zu 5 % Abweichung von {0}, rund um den {1}. 
Search to find any other booking. Several bookings can be matched (e.g. friends paying back one by one).	Über die Suche findest du jede andere Buchung. Du kannst auch mehrere Buchungen zuordnen (z. B. wenn Freunde nach und nach zurückzahlen).
No booking within 5 % — search for it.	Keine passende Buchung (±5 %) – such danach.
 · now in {0}	 · gehört jetzt zu {0}
Amount expected back	Erwarteter Rückzahlungsbetrag
Half	Hälfte
Expected by {0}	Erwartet bis {0}
From whom / name in the booking (optional)	Von wem / Name in der Buchung (optional)
{0} · {1} on {2}	{0} · {1} am {2}
The part you get back stays out of the Spielraum, and so does the money when it comes. The rest counts as spending. 	Der Teil, den du zurückbekommst, bleibt außerhalb des Spielraums – ebenso das Geld, wenn es eingeht. Der Rest zählt als Ausgabe. 
Money that comes back is matched automatically when one booking fits (±15 %); several bookings can be matched by hand. 	Zurückkommendes Geld wird automatisch zugeordnet, wenn eine Buchung passt (±15 %); mehrere Buchungen kannst du selbst zuordnen. 
If less comes back, close it: the missing part then counts.	Kommt weniger zurück, schließ die Rückzahlung ab – dann zählt der fehlende Teil als Ausgabe.
Expect money back	Rückzahlung erwarten
Please enter the amount you expect back.	Bitte gib den Betrag ein, den du zurückerwartest.
Back: {0}	Rückzahlung: {0}
{0} · {1} on {2}\n\nMoney put aside stays in your balance, but not in the Spielraum — as if it were not there. 	{0} · {1} am {2}\n\nZurückgelegtes Geld bleibt auf deinem Konto, zählt aber nicht zum Spielraum – als wäre es nicht da. 
Release parts of it later, whenever you want to use them.	Du kannst später jederzeit Teile davon freigeben, wenn du sie nutzen willst.
Put aside (€), at most {0}	Zurücklegen (€), höchstens {0}
What for / from whom	Wofür / von wem
Note (optional)	Notiz (optional)
Change the money put aside	Zurückgelegtes Geld ändern
Plan this money	Dieses Geld planen
Put aside	Zurücklegen
Please enter an amount up to {0}.	Bitte gib einen Betrag von höchstens {0} ein.
Count it again	Wieder als Einnahme zählen
Count as income	Als Einnahme zählen
💰 Set aside	💰 Zurückgelegt
nothing put aside — gifts and one-off money can wait here	noch nichts – Geldgeschenke und einmalige Einnahmen können hier warten
not in the Spielraum	nicht im Spielraum
 · {0} released this cycle	 · {0} in diesem Zyklus freigegeben
 · {0} expected	 · {0} erwartet
📉 Result this year	📉 Ergebnis dieses Jahres
{0} complete cycle{1} · income against spending	{0} {1:abgeschlossener Zyklus|abgeschlossene Zyklen} · Einnahmen minus Ausgaben
Deficit repayment	Defizit-Rückzahlung
part of this cycle's Spielraum goes to pay the deficit back	ein Teil des Spielraums in diesem Zyklus geht in die Rückzahlung des Defizits
Set aside	Zurückgelegt
Put aside virtually	Virtuell zurückgelegt
Nothing yet. 	Noch nichts. 
Still in your balance, but not part of the Spielraum. 	Weiterhin auf deinem Konto, aber nicht Teil des Spielraums. 
Gifts and one-off money can wait here, so a single big booking does not make a single month look rich.	Geschenke und andere einmalige Einnahmen können hier warten – so lässt eine einzelne große Buchung nicht einen Monat reicher aussehen, als er ist.
Put aside from this cycle's bookings	Aus Buchungen dieses Zyklus zurückgelegt
Released into this cycle	Für diesen Zyklus freigegeben
raises this cycle's Spielraum	erhöht den Spielraum dieses Zyklus
Your reserves ({0})	Deine Rücklagen ({0})
{0} put aside on {1}	{0} am {1} zurückgelegt
 · {0} released	 · {0} freigegeben
 · from {0}	 · von {0}
Expected, to be put aside	Erwartet, wird zurückgelegt
due {0} · put aside automatically when it arrives	erwartet bis {0} · wird bei Eingang automatisch zurückgelegt
Money that came in	Geldeingänge
{0} · tap to put it aside	{0} · zum Zurücklegen tippen
＋ Expect money to put aside	＋ Geld zum Zurücklegen erwarten
e.g. a gift of 10.000 € that is coming: it will not raise the Spielraum	z. B. ein angekündigtes Geschenk von 10.000 € – es erhöht den Spielraum nicht
Result this year & deficit	Ergebnis dieses Jahres & Defizit
income against spending, and paying a deficit back	Einnahmen minus Ausgaben, Defizit zurückzahlen
Release into this cycle…	Für diesen Zyklus freigeben…
Rename / note…	Umbenennen / Notiz…
Open the booking	Buchung öffnen
Count it as income again (delete)	Wieder als Einnahme zählen (löschen)
{0} of {1} still set aside.	{0} von {1} noch zurückgelegt.
Release	Freigeben
Nothing left to release.	Nichts mehr freizugeben.
Release into this cycle	Für diesen Zyklus freigeben
Up to {0}. The amount raises this cycle's Spielraum (it is then money you may spend).	Bis zu {0}. Der Betrag erhöht den Spielraum dieses Zyklus – du kannst ihn dann ausgeben.
Note	Notiz
Reserve	Rücklage
Delete this reserve?	Diese Rücklage löschen?
The {0} count as income of {1} again (in the cycle it came in).	Die {0} zählen wieder als Einnahme vom {1} (im Zyklus, in dem sie eingegangen sind).
Result this year	Ergebnis dieses Jahres
Since 1 January · {0} complete cycle{1}	Seit 1. Januar · {0} {1:abgeschlossener Zyklus|abgeschlossene Zyklen}
Not enough complete cycles yet.	Noch nicht genug abgeschlossene Zyklen.
More spent than earned: a deficit of {0}	Mehr ausgegeben als eingenommen: ein Defizit von {0}
 (deficit cycles alone: {0}; the good ones made up {1})	 (Zyklen mit Minus allein: {0}; die Zyklen mit Plus haben {1} davon ausgeglichen)
More earned than spent so far — no deficit.	Bisher mehr eingenommen als ausgegeben – kein Defizit.
Income against spending per cycle, without transfers, money put aside and money expected back.	Einnahmen minus Ausgaben pro Zyklus – ohne Umbuchungen, zurückgelegtes Geld und erwartete Rückzahlungen.
Result per cycle	Ergebnis pro Zyklus
Bars: result of the cycle · dashed line: running total · pale bar: the cycle that is still running.	Balken: Ergebnis je Zyklus · gestrichelte Linie: Summe bis dahin · heller Balken: laufender Zyklus.
 · running	 · läuft
Total (complete cycles)	Gesamt (abgeschlossene Zyklen)
The running cycle so far: {0} (income {1}, spending {2}).	Laufender Zyklus bisher: {0} (Einnahmen {1}, Ausgaben {2}).
Pay the deficit back	Defizit zurückzahlen
Spread the deficit over the next cycles: every cycle's Spielraum is smaller by its share, so the account recovers step by step.	Verteile das Defizit auf die nächsten Zyklen: In jedem Zyklus wird dein Spielraum um einen Anteil kleiner, und dein Konto erholt sich Schritt für Schritt.
No repayment plan.	Noch kein Rückzahlungsplan.
{0} cycle{1} from {2} · {3} paid back so far	{0} {1:Zyklus|Zyklen} ab {2} · bisher {3} zurückgezahlt
Still to pay back: {0}	Noch offen: {0}
Pay back {0}…	{0} zurückzahlen…
New repayment…	Neue Rückzahlung…
Ideas to save	Ideen zum Sparen
Not enough spending data yet — import a few months first.	Noch nicht genug Ausgaben für Vorschläge – importiere zuerst ein paar Monate.
−{0} / month	−{0} / Monat
Ø {0} / month	Ø {0} / Monat
 · budget {0}	 · Budget {0}
 · no budget	 · kein Budget
 · {0} % less	 · {0} % weniger
Set budget	Budget festlegen
All {0} cut by 10 %	Alle {0} um 10 % gekürzt
the deficit of {0} would be gone in about {1} month{2}	damit wäre das Defizit von {0} in etwa {1} {2:Monat|Monaten} ausgeglichen
and then stays in your account	bleibt dann zusätzlich auf deinem Konto
Set all these budgets…	Alle diese Budgets festlegen…
Fixed costs like rent and insurance are not suggested — they change with a contract, not with a budget.	Fixkosten wie Miete und Versicherungen werden nicht vorgeschlagen – sie ändern sich mit einem Vertrag, nicht mit einem Budget.
Each cycle a share is subtracted from the Spielraum (line “Deficit repayment”) — like carrying an overrun over several cycles. 	Pro Zyklus wird ein Anteil vom Spielraum abgezogen (Zeile „Defizit-Rückzahlung“) – wie bei einer Überschreitung, die auf mehrere Zyklen übertragen wird. 
Nothing is booked: you just plan to spend less.	Es wird nichts gebucht: Du planst nur, weniger auszugeben.
Amount to pay back (€)	Zurückzuzahlender Betrag (€)
Over how many cycles (1–24)	Anzahl der Zyklen (1–24)
Deficit {0}	Defizit {0}
Start with this cycle ({0}) ⇄	Ab diesem Zyklus ({0}) ⇄
Start with the next cycle ({0}) ⇄	Ab dem nächsten Zyklus ({0}) ⇄
Start	Starten
Deficit	Defizit
Please enter an amount and 1 to 24 cycles.	Bitte gib einen Betrag und 1 bis 24 Zyklen ein.
Stop this repayment	Diese Rückzahlung beenden
Change the number of cycles…	Anzahl der Zyklen ändern…
Stop the repayment?	Rückzahlung beenden?
The Spielraum is not reduced any more.	Dein Spielraum wird dann nicht mehr gekürzt.
Stop	Beenden
Cycles	Zyklen
The budget {0} is already below {1}.	Das Budget liegt mit {0} schon bei höchstens {1}.
Budget for {0}	Budget für {0}
Set the budget to {0} per cycle ({1} % under the average of {2}).	Neues Budget: {0} pro Zyklus ({1} % unter dem Durchschnitt von {2}).
 Now: {0}.	 Aktuell: {0}.
Set budgets	Budgets festlegen
\n\n10 % under the average of the last 3 months (rounded to 10 €). Existing budgets that are lower stay.	\n\n10 % unter dem Durchschnitt der letzten 3 Monate (auf 10 € gerundet). Bestehende niedrigere Budgets bleiben, wie sie sind.
Bookings whose counterparty, purpose or type match this pattern get {0} — also future ones. 	Buchungen, deren Empfänger/Absender, Verwendungszweck oder Buchungsart auf dieses Muster passt, bekommen die Kategorie {0} – auch künftige. 
Ignores case; “.*” = anything in between, “a|b” = a or b; umlauts can be written as ae / oe / ue.	Groß- und Kleinschreibung spielt keine Rolle; „.*“ = beliebiger Text dazwischen, „a|b“ = a oder b; Umlaute kannst du auch als ae / oe / ue schreiben.
Payments only ⇄	Nur Ausgänge ⇄
Incoming only ⇄	Nur Eingänge ⇄
Both directions ⇄	Beide Richtungen ⇄
Invalid pattern	Ungültiges Muster
{0} booking{1} match	{0} {1:Buchung passt|Buchungen passen}
Similar bookings → {0}	Ähnliche Buchungen → {0}
Text rule	Textregel
The pattern is not valid.	Das Muster ist ungültig.
No text rules yet. Change a booking's category and choose “All similar bookings” to create one.	Noch keine Textregeln. Ändere die Kategorie einer Buchung und wähle „Alle ähnlichen Buchungen“, um eine anzulegen.
“{0}”\n→ {1} · {2} · {3} bookings	„{0}“\n→ {1} · {2} · Treffer: {3}
Text rules (first match wins)	Textregeln (die erste passende gilt)
 of {0}	 von {0}
Spent this cycle	In diesem Zyklus ausgegeben
recurring payments {0} · other {1}	wiederkehrende Zahlungen {0} · sonstige {1}
⚠ The recurring payments of this category ({0} / month) are more than the budget.	⚠ Die wiederkehrenden Zahlungen dieser Kategorie ({0} / Monat) sind höher als das Budget.
No budget for this category yet.	Für diese Kategorie gibt es noch kein Budget.
Recurring payments	Wiederkehrende Zahlungen
{0} / month	{0} / Monat
confirmed, in this category	bestätigt, in dieser Kategorie
Overrun of {0}	Überschreitung aus {0}
Left over from {0}	Rest aus {0}
over	überschritten
left	übrig
 · part {0} of {1}	 · Teil {0} von {1}
Undo	Rückgängig
Carry-over: 	Übertrag: 
as all budgets ({0})	wie alle Budgets ({0})
what happens to an overrun or leftover at the end of a cycle	was mit einer Überschreitung oder einem Rest am Ende eines Zyklus passiert
Carry-over for {0}	Übertrag für {0}
As all budgets	Wie alle Budgets
Average per month	Durchschnitt pro Monat
last 3 complete months, recurring payments included	letzte 3 vollständige Monate, inklusive wiederkehrender Zahlungen
Change amount	Betrag ändern
Delete the budget?	Budget löschen?
Previous cycles	Vorherige Zyklen
Grey: recurring payments · colour: other spending. 	Grau: wiederkehrende Zahlungen · farbig: sonstige Ausgaben. 
Bars over the dashed line: more than the current budget. 	Balken über der gestrichelten Linie: mehr als das aktuelle Budget. 
No budget set. 	Kein Budget festgelegt. 
“now” is the running cycle.	„jetzt“ ist der laufende Zyklus.
＋ Add bookings to this budget	＋ Buchungen zu diesem Budget hinzufügen
move bookings of this cycle from other categories here	Buchungen dieses Zyklus aus anderen Kategorien hierher verschieben
In the budget this cycle	Im Budget dieses Zyklus
Tap a booking to move it to another category (or to a recurring payment).	Tippe auf eine Buchung, um sie in eine andere Kategorie (oder zu einer wiederkehrenden Zahlung) zu verschieben.
No bookings in this category in this cycle yet.	In diesem Zyklus gibt es in dieser Kategorie noch keine Buchungen.
Money back ({0}) · {1} received	Rückzahlungen ({0}) · {1} erhalten
paid {0} on {1} · counts {2} · 	bezahlt {0} am {1} · zählt {2} · 
The part that comes back is not in the budget, nor is the money when it comes. Open one to match or close it.	Der Teil, der zurückkommt, zählt nicht zum Budget – und das Geld, wenn es eingeht, auch nicht. Öffne eine Rückzahlung, um sie zuzuordnen oder abzuschließen.
Add to {0}	Zu {0} hinzufügen
Bookings of this cycle from other categories. Tap one to move it into {0} — 	Buchungen dieses Zyklus aus anderen Kategorien. Tippe eine an, um sie in {0} zu verschieben – 
only this booking, all from its counterparty, or all similar ones.	nur diese Buchung, alle vom selben Empfänger/Absender oder alle ähnlichen.
Nothing to add.	Nichts hinzuzufügen.
Review	Prüfen
Nothing in “Other”.	Nichts in „Sonstiges“.
Categorise with an AI	Mit einer KI kategorisieren
Shares {0} counterparties in “Other” as text: names, 	Teilt {0} Empfänger/Absender aus „Sonstiges“ als Text: Namen, 
the {0} largest of {1}	die {0} größten (von {1})
all {0}	{0}
short purposes (without IBANs and reference numbers) and amounts, plus the answer format.\n\n	kurze Verwendungszwecke (ohne IBANs und Referenznummern) und Beträge, dazu das Antwortformat.\n\n
Choose your AI app (e.g. Claude or Gemini). Then copy its answer and use “Import AI answer”, or share the answer back to Spielraum.	Wähle deine KI-App (z. B. Claude oder Gemini). Kopiere danach ihre Antwort und tippe auf „KI-Antwort importieren“ – oder teile die Antwort direkt mit Spielraum.
Share	Teilen
Categorise my bookings	Meine Buchungen kategorisieren
Share with your AI app	Mit deiner KI-App teilen
Paste the AI's answer (JSON) here	Antwort der KI (JSON) hier einfügen
Check	Prüfen
Paste	Einfügen
The answer could not be read: {0}	Die Antwort konnte nicht gelesen werden: {0}
No usable assignments.	Keine verwertbaren Zuordnungen.
New categories: {0}\n\n	Neue Kategorien: {0}\n\n
\n… and {0} more	\n… und {0} weitere
\n\nSkipped: 	\n\nÜbersprungen: 
\n\nEach applies to all bookings of that counterparty, also future ones.	\n\nJede Zuordnung gilt für alle Buchungen dieses Empfängers/Absenders, auch für künftige.
Apply {0} categories?	Kategorien übernehmen ({0})?
Apply	Übernehmen
There are no recurring payments yet.	Es gibt noch keine wiederkehrenden Zahlungen.
There are no recurring incomes yet.	Es gibt noch keine wiederkehrenden Einnahmen.
Add to a recurring payment	Zu einer wiederkehrenden Zahlung hinzufügen
Nothing found.	Nichts gefunden.
confirmed	bestätigt
to review	zu prüfen
Search name, category, amount	Name, Kategorie, Betrag suchen
… and {0} more — search to narrow it down	… und {0} weitere – suche, um es einzugrenzen
Bookings in the same direction that belong to no recurring payment yet, closest amount first. 	Buchungen in derselben Richtung, die noch zu keiner wiederkehrenden Zahlung gehören – ähnlichster Betrag zuerst. 
Search to find any booking (also one now counted for another recurring payment). Tap one to add it.	Über die Suche findest du jede Buchung (auch eine, die gerade zu einer anderen wiederkehrenden Zahlung gehört). Tippe eine an, um sie hinzuzufügen.
Nothing to add — search for the booking.	Keine passende Buchung – nutze die Suche.
 · now part of {0}	 · gehört jetzt zu {0}
Wealth & liquidity	Vermögen & Liquidität
bank accounts	Bankkonten
 + cash at brokers	 + Guthaben bei Brokern
securities, sale takes a few days	Wertpapiere – Verkauf dauert einige Tage
Total	Gesamt
Add Scalable, Quirion & co. by hand: ＋ Add investment or savings.	Scalable, Quirion & Co. trägst du selbst ein: ＋ Geldanlage oder Sparguthaben hinzufügen.
Not part of the Spielraum. Values of investments are entered by hand — update them when you look into the broker's app.	Zählt nicht zum Spielraum. Den Wert deiner Geldanlagen trägst du von Hand ein – aktualisiere ihn, wenn du ohnehin in die App deines Brokers schaust.
Investments & savings over time	Geldanlagen & Ersparnisse im Zeitverlauf
bank account · {0} · {1}	Konto · {0} · Stand {1}
in the Spielraum	im Spielraum
as of {0}	Stand {0}
 · please update	 · bitte aktualisieren
＋ Add investment or savings	＋ Geldanlage oder Sparguthaben hinzufügen
e.g. Scalable cash, Scalable portfolio, Quirion	z. B. Scalable Cash, Scalable Depot, Quirion
Update value (today)…	Wert aktualisieren (heute)…
{0} today	{0}: Wert heute
Current value, e.g. from the broker's app.	Aktueller Wert, z. B. aus der App deines Brokers.
Its value history is deleted too.	Der Wertverlauf wird ebenfalls gelöscht.
Name, e.g. Scalable portfolio	Name, z. B. Scalable Depot
Current value, e.g. 8400	Aktueller Wert, z. B. 8400
Note (optional), e.g. Tagesgeld 2.5 %	Notiz (optional), z. B. Tagesgeld 2,5 %
Available …	Verfügbar …
Add investment or savings	Geldanlage oder Sparguthaben hinzufügen
Edit {0}	{0} bearbeiten
Investment	Geldanlage
Please enter a name and a value.	Bitte gib einen Namen und einen Wert ein.
⤓ {0}: no data	⤓ {0}: keine Daten
⤓ {0} {1} days old	⤓ {0}: Daten {1} Tage alt
↻ {0} to confirm	↻ {0} zu bestätigen
? {0} not found	? {0} nicht gefunden
🏷 {0} in Other	🏷 {0} in Sonstiges
📈 Update {0}	📈 {0} aktualisieren
💰 {0} came in: plan it	💰 {0} eingegangen: planen
◔ Budgets of {0}: decide	◔ Budgets {0}: Übertrag klären
↺ {0} refund{1} overdue	↺ {0} {1:Rückzahlung|Rückzahlungen} überfällig
€ Balance missing	€ Kontostand fehlt
💶 Main income?	💶 Haupteinnahme?
🔒 Back up	🔒 Backup erstellen
All up to date ✓	Alles aktuell ✓
🧪 Demo data of {0}	🧪 Demodaten vom {0}
booked {0}	gebucht am {0}
overdue since {0} · not in the data yet	überfällig seit {0} · noch nicht in den Daten
{0} · not found in the data — still counted	{0} · nicht in den Daten gefunden – zählt weiter mit
{0} · skipped (confirmed)	{0} · übersprungen (bestätigt)
{0} · assumed in your balance	{0} · gilt als im Kontostand enthalten
Skipped	Überspringen
{0}: skipped on {1}?	{0}: Termin am {1} überspringen?
This payment will not come for this date; it is no longer counted. Later dates are still expected. 	Diese Zahlung fällt an diesem Termin aus und wird nicht mehr mitgezählt. Spätere Termine werden weiterhin erwartet. 
If it was booked under another name, open the item and use “＋ Add a missing booking” instead.	Wurde sie unter einem anderen Namen gebucht, öffne den Eintrag und nutze stattdessen „＋ Fehlende Buchung hinzufügen“.
How often?	Wie oft?
Expected amount (next date ≈ {0}).	Erwarteter Betrag (nächster Termin ≈ {0}).
New recurring payment	Neue wiederkehrende Zahlung
From a booking…	Aus einer Buchung…
Without a booking yet (e.g. rent of a new flat)…	Noch ohne Buchung (z. B. Miete für eine neue Wohnung)…
Make a booking recurring	Buchung wiederkehrend machen
Bookings of the last 13 months that are not part of a recurring payment, newest first.	Buchungen der letzten 13 Monate, die zu keiner wiederkehrenden Zahlung gehören, neueste zuerst.
Nothing to choose from.	Nichts zur Auswahl.
Name, e.g. Rent new flat	Name, z. B. Miete neue Wohnung
Name in the booking (to find it later), e.g. Wohnbau	Name in der Buchung (zum Wiedererkennen), z. B. Wohnbau
Amount, e.g. 950	Betrag, z. B. 950
Income ⇄	Einnahme ⇄
Payment ⇄	Ausgabe ⇄
First {0}	Erster Termin am {0}
Account	Konto
Recurring payment without a booking	Wiederkehrende Zahlung ohne Buchung
Recurring payment	Wiederkehrende Zahlung
Who / where, e.g. Bäckerei	Wer / wo, z. B. Bäckerei
Amount, e.g. 12,50	Betrag, z. B. 12,50
Money in ⇄	Einnahme ⇄
Category: automatic ▾	Kategorie: automatisch ▾
Cash	Bargeld
On a bank account: for a booking that is not in the export yet; when an import contains it, Spielraum offers to 	Auf einem Bankkonto: für eine Buchung, die noch nicht im Export steht; sobald ein Import sie enthält, bietet Spielraum an, 
replace yours. Cash: note that the cash withdrawal itself already counts as spending (category Cash). 	deine durch die importierte zu ersetzen. Bargeld: Beachte, dass die Barabhebung selbst schon als Ausgabe zählt (Kategorie Bargeld). 
A date in the future makes it an expected entry (in the forecast on its date, not in today's balance).	Mit einem Datum in der Zukunft wird daraus ein erwarteter Eintrag (in der Prognose an diesem Tag, nicht im heutigen Kontostand).
New booking	Neue Buchung
Edit booking	Buchung bearbeiten
Booking	Buchung
Please enter who / where and an amount.	Bitte gib „Wer / wo“ und einen Betrag ein.
In the future: added as an expected entry (📅 Planned)	Liegt in der Zukunft: als erwarteter Eintrag angelegt (📅 Geplant)
counts {0} (money back)	zählt {0} (Rückzahlung)
… and {0} more	… und {0} weitere
set by you for this booking	von dir für diese Buchung festgelegt
text rule “{0}”	Textregel „{0}“
your rule for “{0}”	deine Regel für „{0}“
category · {0} · tap to change	Kategorie · {0} · zum Ändern tippen
{0} · tap to change	{0} · zum Ändern tippen
Recurring: {0}	Wiederkehrend: {0}
 · added by you	 · von dir hinzugefügt
Not part of {0}	Gehört nicht zu {0}
take this booking out of the recurring payment	diese Buchung aus der wiederkehrenden Zahlung herausnehmen
Make recurring…	Als wiederkehrend anlegen…
a new recurring payment from this booking	neue wiederkehrende Zahlung aus dieser Buchung
＋ Add to a recurring payment…	＋ Zu einer wiederkehrenden Zahlung hinzufügen…
taken out by you	von dir herausgenommen
e.g. a booking that was not recognised	z. B. eine Buchung, die nicht erkannt wurde
Undo “not part of”	„Gehört nicht zu“ rückgängig machen
↺ {0} of {1} expected back	↺ {0} von {1} zurückerwartet
↺ Money back for: 	↺ Rückzahlung für: 
📅 Planned: 	📅 Geplant: 
Expect money back…	Rückzahlung erwarten…
all or part: deposit, returned goods, friends paying their share	ganz oder teilweise: Kaution, Rücksendung, Freunde zahlen ihren Anteil
This is money back / expected…	Das ist erwartetes Geld…
match it to {0}	zuordnen zu {0}
one of {0} open entries	einem von {0} offenen Einträgen
Money for …	Geld für …
{0} · {1} open	{0} · {1} offen
Counts in the Spielraum: {0}	Zählt im Spielraum: {0}
💰 {0} put aside: {1}	💰 {0} zurückgelegt: {1}
{0} still set aside · tap to change	{0} noch zurückgelegt · zum Ändern tippen
💰 Plan this money…	💰 Dieses Geld planen…
put it aside so it does not raise this cycle's Spielraum	zurücklegen, damit es den Spielraum dieses Zyklus nicht erhöht
Edit this booking…	Diese Buchung bearbeiten…
added by hand	manuell hinzugefügt
Delete this booking	Diese Buchung löschen
Delete this booking?	Diese Buchung löschen?
Amounts over time	Beträge im Zeitverlauf
Details	Details
Counterparty	Empfänger / Absender
Type	Buchungsart
Purpose	Verwendungszweck
Bank's category	Kategorie der Bank
Creditor ID	Gläubiger-ID
Mandate	Mandatsreferenz
Currency	Währung
Other bookings from {0}	Weitere Buchungen mit {0}
All bookings from “{0}” (also future ones)	Alle Buchungen mit „{0}“ (auch künftige)
All similar bookings (text rule)…	Alle ähnlichen Buchungen (Textregel)…
suggested — please review	vorgeschlagen – bitte prüfen
not recurring	nicht wiederkehrend
★ main income · 	★ Haupteinnahme · 
≈ {0} per month · {1}	≈ {0} pro Monat · {1}
✓ Confirm	✓ Bestätigen
✕ Not recurring	✕ Nicht wiederkehrend
category of this payment and all its bookings · tap to change	Kategorie dieser Zahlung und aller ihrer Buchungen · zum Ändern tippen
Category of {0}	Kategorie von {0}
Last booking	Letzte Buchung
Next expected	Nächster Termin
overdue — ended?	überfällig – beendet?
Ends	Endet
amount {0}	Betrag {0}
one a month around day {0}	einmal im Monat um den {0}.
one per period around day {0}	einmal pro Zeitraum um den {0}.
text “{0}”	Text „{0}“
Recognised by	Erkannt an
 — learned from its bookings	 – aus den Buchungen gelernt
Last booked amount	Zuletzt gebuchter Betrag
Change	Ändern
＋ Add a missing booking	＋ Fehlende Buchung hinzufügen
a booking that was not recognised as part of it	eine Buchung, die nicht automatisch zugeordnet wurde
Set expected amount…	Erwarteten Betrag festlegen…
used for the next payments	gilt für die nächsten Zahlungen
Expected amount	Erwarteter Betrag
Used for the next payments of {0}.	Gilt für die nächsten Zahlungen von {0}.
Use the amount of the bookings	Betrag der Buchungen verwenden
End by …	Enddatum festlegen…
Change end date …	Enddatum ändern…
no payments expected after this day (contract cancelled, loan paid off)	danach werden keine Zahlungen mehr erwartet (z. B. Vertrag gekündigt, Kredit abbezahlt)
Remove end date	Enddatum entfernen
Use as main income	Als Haupteinnahme verwenden
the cycle starts with it	mit ihr beginnt der Zyklus
Choose the main income automatically	Haupteinnahme automatisch wählen
Split into two	In zwei aufteilen
e.g. two contracts with the same company: the bookings are divided by amount	z. B. zwei Verträge bei derselben Firma: Die Buchungen werden nach Betrag aufgeteilt
Split {0}?	{0} aufteilen?
The bookings are divided into two series by amount. Both keep the status of this item.	Die Buchungen werden nach Betrag in zwei Reihen aufgeteilt. Beide behalten den Status dieses Eintrags.
Split	Aufteilen
Merge with the other part again	Wieder mit dem anderen Teil zusammenführen
Bookings ({0})	Buchungen ({0})
Select	Auswählen
Done	Fertig
Tap bookings to select them.	Tippe Buchungen an, um sie auszuwählen.
Select bookings first	Wähle zuerst Buchungen aus
Remove	Entfernen
Move to…	Verschieben nach …
New recurring payment from them…	Neue wiederkehrende Zahlung daraus…
Removing only takes them out of {0} (they stay as normal bookings); the recognition learns from it.	„Entfernen“ nimmt sie nur aus {0} heraus, sie bleiben normale Buchungen. Die Erkennung lernt daraus.
{0} selected · {1}	{0} ausgewählt · {1}
added by you	von dir hinzugefügt
Left out ({0}) — other bookings from {1}	Aussortiert ({0}) – weitere Buchungen von {1}
＋ Add	＋ Hinzufügen
Left out: a different amount than usual, a second booking in the same period, another day than usual, or a text 	Aussortiert: ein anderer Betrag als üblich, eine zweite Buchung im selben Zeitraum, ein anderer Tag als üblich oder ein Text 
without the word its bookings share. They count as normal spending.	ohne das gemeinsame Wort der übrigen Buchungen. Aussortierte Buchungen zählen als normale Ausgaben.
Move	Verschieben
There is no other recurring payment in this direction. Use “New recurring payment from them…”.	Es gibt keine andere wiederkehrende Zahlung in derselben Richtung (Ausgabe oder Einnahme). Nutze „Neue wiederkehrende Zahlung daraus…“.
Move {0} booking{1} to …	{0} {1:Buchung|Buchungen} verschieben nach …
{0} bookings, {1}. Use this period?	{0} Buchungen, {1}. Diesen Rhythmus übernehmen?
Other period…	Anderer Rhythmus…
Liquidity forecast	Liquiditätsprognose
data as of {0}	Stand {0}
on {0}	am {0}
In 6 months	In 6 Monaten
Balance, next 6 months	Kontostand in den nächsten 6 Monaten
Assumptions per month	Annahmen pro Monat
confirmed, constant	bestätigt, gleichbleibend
confirmed, until their end date	bestätigt, bis zum Enddatum
none set — variable spending is missing	keine festgelegt – variable Ausgaben fehlen in der Prognose
beyond their recurring payments, spent evenly over the days	ohne die enthaltenen wiederkehrenden Zahlungen, gleichmäßig über den Monat verteilt
Per month	Pro Monat
change them	ändern
End of month	Monatsende
Only confirmed recurring items and your budgets are projected; other income and spending are not. 	Die Prognose rechnet nur mit bestätigten wiederkehrenden Zahlungen und deinen Budgets, nicht mit sonstigen Einnahmen und Ausgaben. 
Overdue items count today.	Überfällige Zahlungen setzt sie für heute an.
Not enough data: the last three complete months are needed.	Zu wenig Daten: Dafür braucht es die letzten drei vollständigen Monate.
 (now {0})	 (bisher {0})
Average spending per month	Durchschnittliche Ausgaben pro Monat
Last 3 complete months, recurring payments included (without transfers). 	Grundlage: die letzten 3 vollständigen Monate, inklusive wiederkehrender Zahlungen (ohne Umbuchungen). 
Categories with only recurring payments (rent, insurance …) get no budget here; set one by hand if you want.\n\n{0}	Kategorien, die nur wiederkehrende Zahlungen enthalten (Miete, Versicherungen …), bekommen hier kein Budget; leg bei Bedarf selbst eins fest.\n\n{0}
Add missing	Fehlende hinzufügen
Replace all	Alle ersetzen
Accounts	Konten
No accounts yet. Import a bank export first.	Noch keine Konten. Importiere zuerst einen Bankexport.
 · set by you {0}	 · von dir festgelegt am {0}
 · {0} data as of {1}	 · {0} · Stand {1}
 · not counted	 · nicht mitgezählt
Set today's balance	Heutigen Kontostand festlegen
Don't count in Spielraum	Nicht im Spielraum mitzählen
Count in Spielraum	Im Spielraum mitzählen
Delete account and its bookings	Konto mit allen Buchungen löschen
Current balance of {0} (negative with a minus). 	Aktueller Kontostand von {0} (negativ mit Minus). 
Payments expected before today are then assumed to be in it.	Zahlungen, die vor heute erwartet wurden, gelten dann als bereits darin enthalten.
Its bookings are removed from Spielraum. You can import them again later.	Die Buchungen dieses Kontos werden aus Spielraum entfernt. Du kannst sie später wieder importieren.
Backup	Backup
Saves all data as an AES-encrypted ZIP to Download/Spielraum. It opens in Spielraum (⋮ → Restore backup) 	Speichert alle Daten als AES-verschlüsselte ZIP-Datei in Download/Spielraum. Öffnen lässt sie sich mit deinem Backup-Passwort in Spielraum (⋮ → Backup wiederherstellen) 
or in 7-Zip with your backup password.\n\nAn automatic backup is made after each import (once a day).	oder in 7-Zip.\n\nNach einem Import wird automatisch ein Backup erstellt (höchstens einmal am Tag).
Back up now	Jetzt sichern
Change password	Passwort ändern
Backups are encrypted with this password (AES-256). Keep it safe: without it a backup cannot be opened. 	Backups werden mit diesem Passwort verschlüsselt (AES-256). Bewahre es sicher auf: Ohne das Passwort lässt sich ein Backup nicht öffnen. 
It is stored in the app so automatic backups can use it.	Es wird in der App gespeichert, damit automatische Backups es nutzen können.
Password	Passwort
Repeat password	Passwort wiederholen
Backup password	Backup-Passwort
Please use at least 6 characters.	Bitte verwende mindestens 6 Zeichen.
The two passwords differ.	Die Passwörter stimmen nicht überein.
Spielraum {0} backup of {1}. Restore: Spielraum ⋮ → Restore backup.\n	Backup von Spielraum {0} vom {1}. Wiederherstellen: in Spielraum ⋮ → Backup wiederherstellen.\n
Backup saved: Download/Spielraum/{0}	Backup gespeichert: Download/Spielraum/{0}
Backup saved	Backup gespeichert
Download/Spielraum/{0}	Download/Spielraum/{0}
Share backup	Backup teilen
Backup failed	Backup fehlgeschlagen
Password of the backup	Passwort für dieses Backup
Restore failed	Wiederherstellung fehlgeschlagen
Restore backup?	Backup wiederherstellen?
All data on this phone is replaced by the backup.	Alle Daten auf diesem Handy werden durch das Backup ersetzt.
Restore	Wiederherstellen
This ZIP is not a Spielraum backup.	Dieses ZIP ist kein Spielraum-Backup.
Backup restored	Backup wiederhergestellt
Wrong password.	Falsches Passwort.
No file picker	Keine Dateiauswahl verfügbar
Importing …	Wird importiert …
{0} is larger than 50 MB.	{0} ist größer als 50 MB.
{0} is an encrypted ZIP — to restore a backup use ⋮ → Restore backup.	{0} ist ein verschlüsseltes ZIP. Ein Backup stellst du über ⋮ → Backup wiederherstellen wieder her.
Bookings added by hand	Manuell hinzugefügte Buchungen
A booking you added by hand is now in the import. Replace it with the imported one? (Otherwise it counts twice.)	Eine manuell hinzugefügte Buchung ist jetzt im Import enthalten. Durch die importierte ersetzen? (Sonst wird sie doppelt gezählt.)
{0} bookings you added by hand are now in the import. Replace them with the imported ones? (Otherwise they count twice.)	{0} manuell hinzugefügte Buchungen sind jetzt im Import enthalten. Durch die importierten ersetzen? (Sonst werden sie doppelt gezählt.)
Replace	Ersetzen
Keep both	Beide behalten
{0}\n{1}: {2} bookings, {3} new	{0}\n{1} · Buchungen: {2}, davon neu: {3}
 ({0} already there)	 ({0} schon vorhanden)
, {0} pending/declined skipped	, {0} vorgemerkt/abgelehnt (übersprungen)
{0}\n✕ Could not read the file: {1}	{0}\n✕ Die Datei konnte nicht gelesen werden: {1}
\n\n{0} possible recurring payments to review.	\n\nMögliche wiederkehrende Zahlungen zum Prüfen: {0}
Imported	Importiert
Import	Import
Please enter an amount like 12,50.	Bitte gib einen Betrag ein, z. B. 12,50.
{0} % of income	{0} % der Einnahmen
max {0} · min {1}	max {0} · min {1}
recurring {0}	wiederkehrend {0}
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
cash or call money you can withdraw on the day	Guthaben oder Tagesgeld, das du sofort abheben kannst
stocks, ETFs, funds — selling takes a few days	Aktien, ETFs, Fonds (Verkauf dauert einige Tage)
fixed-term deposits, pension, building savings …	Festgeld, Altersvorsorge, Bausparen …
open	offen
overdue	überfällig
partly received	teilweise erhalten
done	erledigt
matched	zugeordnet
closed short	abgeschlossen, nicht alles erhalten
not on the usual day	nicht am üblichen Tag
a second booking in the same period	eine zweite Buchung im selben Zeitraum
This is an Excel .xlsx file. Please export CSV instead.	Das ist eine Excel-Datei (.xlsx). Bitte exportiere stattdessen CSV.
The ZIP file contains no bank export.	Die ZIP-Datei enthält keinen Bankexport.
XML file is not a CAMT bank statement.	Die XML-Datei ist kein CAMT-Kontoauszug.
new category without id or name	neue Kategorie ohne ID oder Name
different amount	anderer Betrag
My data	Eigene Daten
Full amount	Ganzer Betrag
income	Einnahmen
spending	Ausgaben
result	Ergebnis
payments	Ausgänge
incoming	Eingänge
both	beide Richtungen
budget smaller, made up in the Spielraum	Budget kleiner, Ausgleich im Spielraum
budget bigger, from that cycle	Budget größer, Geld aus dem früheren Zyklus
now	jetzt
today	heute
automatic	automatisch
ended	beendet
open-ended	unbefristet
tip: “{0}”	Tipp: „{0}“
no balance	kein Kontostand
set for this booking	für diese Buchung festgelegt
default	Standard
No JSON object found in the text.	Im Text wurde kein JSON-Objekt gefunden.
The JSON is not an object.	Das JSON ist kein Objekt.
Reminders…	Erinnerungen…
Sync between devices (WebDAV)…	Sync zwischen Geräten (WebDAV)…
What’s new	Was ist neu
All data stays on this phone (app storage, deleted when the app is uninstalled). The app uses the internet only for the sync with your own server, if you turn it on (⋮ → Sync). 	Alle Daten bleiben auf diesem Handy (App-Speicher, wird beim Deinstallieren gelöscht). Das Internet nutzt die App nur für den Sync mit deinem eigenen Server, wenn du ihn einschaltest (⋮ → Sync). 
Data comes only from bank exports you import (Volksbank CSV, Revolut CSV, Trade Republic CSV, CAMT XML).\n\n	Die Daten stammen nur aus Bankexporten, die du importierst (Volksbank-CSV, Revolut-CSV, Trade-Republic-CSV, CAMT-XML).\n\n
\nImport an export of your account transactions (Volksbank CSV, Revolut CSV, Trade Republic CSV or CAMT XML). 	\nImportiere einen Export deiner Kontoumsätze (Volksbank-CSV, Revolut-CSV, Trade-Republic-CSV oder CAMT-XML). 
Sync from your server (WebDAV)	Vom eigenen Server synchronisieren (WebDAV)
Reminder: off…	Erinnerung: aus…
Reminder: after {0} days…	Erinnerung: nach {0} Tagen…
Reminder: {0}	Erinnerung: {0}
A reminder shows at the top of the overview. 0 = no reminder.	Die Erinnerung erscheint oben in der Übersicht. 0 = keine Erinnerung.
Remind me when the value is older than … days	Erinnern, wenn der Wert älter ist als … Tage
Please enter whole days (0–999).	Bitte ganze Tage eingeben (0–999).
⤓ {0}: bank data older than … days	⤓ {0}: Bankdaten älter als … Tage
📈 {0}: value older than … days	📈 {0}: Wert älter als … Tage
🔒 Backup older than … days	🔒 Backup älter als … Tage
Reminders	Erinnerungen
When something is older than this, a reminder shows at the top of the overview. 0 = no reminder.	Ist etwas älter, erscheint oben in der Übersicht eine Erinnerung. 0 = keine Erinnerung.
Trade Republic: if you pay with its card or get your salary there, choose “everyday account”. The portfolio value is not in the export; add it under Wealth & liquidity (＋ Add investment or savings) if you like.	Trade Republic: Wenn du mit der Karte zahlst oder dein Gehalt dort eingeht, wähle „Alltagskonto“. Der Depotwert steht nicht im Export; du kannst ihn unter Vermögen & Liquidität eintragen (＋ Geldanlage oder Sparguthaben hinzufügen).
How do you use this account?\n\n• Everyday account (current account, card account): its income and spending decide what you can still spend.\n• Saving or investing (call money, broker, pockets): not part of the Spielraum. Money you move there leaves the Spielraum as saved; its balance shows under Wealth & liquidity.\n\nYou can change this any time under ⋮ → Accounts & balances.	Wie nutzt du dieses Konto?\n\n• Alltagskonto (Girokonto, Kartenkonto): Seine Einnahmen und Ausgaben bestimmen, wie viel du noch ausgeben kannst.\n• Sparen oder Anlegen (Tagesgeld, Depot-Verrechnungskonto, Pockets): nicht Teil des Spielraums. Geld, das du dorthin überweist, verlässt den Spielraum als gespart; der Kontostand erscheint unter Vermögen & Liquidität.\n\nÄndern kannst du das jederzeit unter ⋮ → Konten & Kontostände.
New account: {0}	Neues Konto: {0}
Everyday account	Alltagskonto
Saving / investing	Sparen / Anlegen
Decide later	Später entscheiden
Sync: data from the server taken over	Sync: Daten vom Server übernommen
Sync: saved on the server	Sync: auf dem Server gespeichert
Sync: everything up to date	Sync: alles aktuell
Sync failed	Sync fehlgeschlagen
Sync: changed on two devices	Sync: auf zwei Geräten geändert
The data on the server was changed on another device, and the data here was changed too. Spielraum cannot combine them. Which one should be kept? The other one’s changes since the last sync are lost.\n\nTip: make a backup first (⋮ → Back up data) if you are unsure.	Die Daten auf dem Server wurden auf einem anderen Gerät geändert, und hier wurde auch etwas geändert. Spielraum kann beides nicht zusammenführen. Welcher Stand soll gelten? Die Änderungen des anderen seit dem letzten Sync gehen verloren.\n\nTipp: Wenn du unsicher bist, mach vorher ein Backup (⋮ → Daten sichern).
Keep this device’s	Stand dieses Geräts
Take the server’s	Stand vom Server
Later	Später
Sync	Sync
The demo profile is not synced.	Das Demoprofil wird nicht synchronisiert.
The data on the server is encrypted with your backup password. Choose one now — on your other devices, enter the same password.	Die Daten auf dem Server werden mit deinem Backup-Passwort verschlüsselt. Lege jetzt eins fest – auf deinen anderen Geräten gibst du dasselbe Passwort ein.
Last sync: {0}	Letzter Sync: {0}
Not synced yet.	Noch nicht synchronisiert.
Keeps your devices in step through a file on your own WebDAV server (e.g. Nextcloud or rclone). The file is the encrypted backup (backup password), the server cannot read it. Without merging: if two devices changed something before syncing, you choose which one to keep. Settings here apply to this device only.	Hält deine Geräte über eine Datei auf deinem eigenen WebDAV-Server (z. B. Nextcloud oder rclone) auf demselben Stand. Die Datei ist das verschlüsselte Backup (Backup-Passwort), der Server kann sie nicht lesen. Ohne Zusammenführen: Haben zwei Geräte vor dem Sync etwas geändert, wählst du, welcher Stand gilt. Diese Einstellungen gelten nur für dieses Gerät.
Sync this profile	Dieses Profil synchronisieren
Folder address (WebDAV), e.g. https://dav.example.org/spielraum/	Ordneradresse (WebDAV), z. B. https://dav.example.org/spielraum/
User name	Benutzername
Password (of the server)	Passwort (des Servers)
File name (the same on all devices)	Dateiname (auf allen Geräten gleich)
Sync with your own server (WebDAV)	Sync über deinen eigenen Server (WebDAV)
Save and sync	Speichern und synchronisieren
Please enter an https:// address.	Bitte eine https://-Adresse eingeben.
✨ New: {0}	✨ Neu: {0}
✨ What’s new ({0})	✨ Was ist neu ({0})
⚠ Sync failed	⚠ Sync fehlgeschlagen
No server address set.	Keine Serveradresse eingetragen.
The file on the server was changed meanwhile. Please sync again.	Die Datei auf dem Server wurde inzwischen geändert. Bitte noch einmal synchronisieren.
Download: no data.	Download: keine Daten.
The file on the server has another password than this device’s backup password. Enter the same backup password on all devices.	Die Datei auf dem Server hat ein anderes Passwort als das Backup-Passwort dieses Geräts. Gib auf allen Geräten dasselbe Backup-Passwort ein.
The file on the server is not a Spielraum backup.	Die Datei auf dem Server ist kein Spielraum-Backup.
Set a backup password first (⋮ → Back up data).	Lege zuerst ein Backup-Passwort fest (⋮ → Daten sichern).
Pots	Töpfe
Deposits into pots	Einzahlungen in Töpfe
From pots	Aus Töpfen
More than in the pot	Mehr als im Topf
spent beyond what {0} could pay	über das hinaus ausgegeben, was {0} bezahlen konnte
Please enter an amount.	Bitte gib einen Betrag ein.
closed on {0}	abgeschlossen am {0}
goal over · {0} left, you can close it	Ziel vorbei · {0} übrig, du kannst ihn abschließen
goal over · used up, you can close it	Ziel vorbei · aufgebraucht, du kannst ihn abschließen
overrun of {0} · made up by {1}	Überschreitung bei {0} · ausgeglichen bis {1}
deficit · made up by {0}	Defizit · ausgeglichen bis {0}
made up · closes by itself	ausgeglichen · schließt sich von selbst
 · {0} advanced	 · {0} vorgestreckt
until {0} · {1} this cycle{2}{3}	bis {0} · {1} in diesem Zyklus{2}{3}
 (set by you)	 (von dir festgelegt)
{0} per cycle	{0} pro Zyklus
no regular deposit	keine regelmäßige Einzahlung
Do you save for a pot by standing order onto a savings account? Then let that account count in the Spielraum (⋮ → Accounts & balances), otherwise the money is taken off twice: as a transfer and as a deposit.	Sparst du für einen Topf per Dauerauftrag auf ein Sparkonto? Dann lass dieses Konto im Spielraum mitzählen (⋮ → Konten & Kontostände), sonst wird das Geld doppelt abgezogen: als Umbuchung und als Einzahlung.
A pot saves up for something — a holiday, a bike, presents — or keeps money you put aside, e.g. a gift. Its deposits come out of the Spielraum bit by bit; what you pay from it does not.	Ein Topf spart für etwas – Urlaub, Fahrrad, Geschenke – oder bewahrt Geld auf, das du zurücklegst, z. B. ein Geschenk. Seine Einzahlungen kommen nach und nach aus dem Spielraum; was du daraus bezahlst, nicht.
＋ New pot	＋ Neuer Topf
Into pots this cycle: {0} — out of the Spielraum.	In Töpfe in diesem Zyklus: {0} – aus dem Spielraum.
Closed	Abgeschlossen
Pot	Topf
This pot is gone.	Diesen Topf gibt es nicht mehr.
Made up	Ausgeglichen
Saved	Angespart
Advanced	Vorgestreckt
In the pot	Im Topf
paid ahead from the pot; the deposits until {0} make it up	aus dem Topf vorab bezahlt; die Einzahlungen bis {0} gleichen es aus
{0} paid from it so far	{0} bisher daraus bezahlt
This cycle: {0} into the pot	Dieser Zyklus: {0} in den Topf
set by you · tap to change	von dir festgelegt · antippen zum Ändern
automatic: what is missing, spread over the cycles left · tap to change for this cycle	automatisch: was fehlt, verteilt auf die restlichen Zyklen · antippen, um es für diesen Zyklus zu ändern
tap to change for this cycle	antippen, um es für diesen Zyklus zu ändern
Close the pot	Topf abschließen
In the pot at the end of each cycle, with the look ahead to the goal (🎯).	Im Topf am Ende jedes Zyklus, mit Vorschau bis zum Ziel (🎯).
In the pot at the end of each cycle.	Im Topf am Ende jedes Zyklus.
Below zero: paid ahead; the next deposits make it up.	Unter null: vorgestreckt; die nächsten Einzahlungen gleichen es aus.
More than in the pot · {0}	Mehr als im Topf · {0}
spent beyond what the pot could pay: counts in the Spielraum of that cycle	mehr ausgegeben, als der Topf bezahlen konnte: zählt im Spielraum dieses Zyklus
＋ Pay a booking from the pot	＋ Buchung aus dem Topf bezahlen
e.g. the flight or the hotel; it then does not count in the Spielraum	z. B. Flug oder Hotel; sie zählt dann nicht im Spielraum
＋ Put money in	＋ Geld hineinlegen
from this cycle’s Spielraum	aus dem Spielraum dieses Zyklus
Take money out	Geld herausnehmen
into this cycle’s Spielraum	in den Spielraum dieses Zyklus
goal {0}{1}	Ziel {0}{1}
 on {0}	 am {0}
name, goal, date	Name, Ziel, Datum
{0} go back into the Spielraum	{0} gehen zurück in den Spielraum
the {0} advanced come out of this cycle’s Spielraum	die vorgestreckten {0} kommen aus dem Spielraum dieses Zyklus
nothing left in it	nichts mehr drin
Paid from the pot	Aus dem Topf bezahlt
Nothing paid from it yet. Open a booking and choose “Pay from a pot”, or book into the category of the pot.	Noch nichts daraus bezahlt. Öffne eine Buchung und wähle „Aus Topf bezahlen“, oder buche in die Kategorie des Topfs.
Put in and taken out	Hineingelegt und herausgenommen
From {0}	Aus {0}
Put in	Hineingelegt
Taken out	Herausgenommen
Delete the pot	Topf löschen
The pot goes; its bookings stay and count in the Spielraum again.	Der Topf wird gelöscht; seine Buchungen bleiben und zählen wieder im Spielraum.
Pay from {0}	Aus {0} bezahlen
Tap a booking to pay it from the pot {0}: it then does not count in the Spielraum.	Tippe eine Buchung an, um sie aus dem Topf {0} zu bezahlen: Sie zählt dann nicht im Spielraum.
Paid from {0}	Aus {0} bezahlt
With a date the deposit is automatic: what is missing, spread over the cycles until then. Without a date you put a fixed amount in each cycle until the goal is reached.	Mit Datum ist die Einzahlung automatisch: was fehlt, verteilt auf die Zyklen bis dahin. Ohne Datum legst du jeden Zyklus einen festen Betrag zurück, bis das Ziel erreicht ist.
The date is in this cycle: raising the goal now comes out of this cycle’s Spielraum at once. To spread it, move the date later.	Das Datum liegt in diesem Zyklus: Eine Erhöhung des Ziels kommt jetzt auf einmal aus dem Spielraum dieses Zyklus. Zum Verteilen verschiebe das Datum nach hinten.
What for, e.g. Holiday	Wofür, z. B. Urlaub
Goal (€)	Ziel (€)
Without a date: per cycle (€)	Ohne Datum: pro Zyklus (€)
By when (empty: not fixed yet)	Bis wann (leer: steht noch nicht fest)
Please fill in.	Bitte ausfüllen.
Without a date, choose how much goes in per cycle.	Ohne Datum: Wähle, wie viel pro Zyklus hineingeht.
e.g. Holiday, bike, emergency fund	z. B. Urlaub, Fahrrad, Notgroschen
 · {0} cycle{1} until {2}	 · {0} {1:Zyklus|Zyklen} bis {2}
Step {0} of 3	Schritt {0} von 3
I save for …	Ich spare für …
Amount (€)	Betrag (€)
{0}: make up {1} by when?	{0}: {1} bis wann ausgleichen?
Deficit: make up {0} by when?	Defizit: {0} bis wann ausgleichen?
When will you spend the {0}?	Wann brauchst du die {0}?
A balancing pot pays the overrun now, so this cycle’s Spielraum is not hit; from the next cycle on you pay it back. If a corrected booking makes the overrun smaller, the pot follows; it closes by itself when done.	Ein Ausgleichstopf bezahlt die Überschreitung jetzt, damit der Spielraum dieses Zyklus nicht belastet wird; ab dem nächsten Zyklus zahlst du es zurück. Macht eine korrigierte Buchung die Überschreitung kleiner, geht der Topf mit; er schließt sich von selbst, wenn er ausgeglichen ist.
Each cycle a deposit goes into this pot until the deficit is made up; it closes by itself when done.	Jeden Zyklus geht eine Einzahlung in diesen Topf, bis das Defizit ausgeglichen ist; er schließt sich dann von selbst.
By a date	Bis zu einem Datum
Date is fixed	Datum steht fest
Amount per cycle	Betrag pro Zyklus
Not fixed yet	Steht noch nicht fest
Put aside per cycle	Pro Zyklus zurücklegen
 · goal reached in {0} ({1} cycles)	 · Ziel erreicht im {0} ({1} Zyklen)
{0} by {1} · {2} per cycle, automatic	{0} bis {1} · {2} pro Zyklus, automatisch
{0} · {1} per cycle · reached about {2}	{0} · {1} pro Zyklus · erreicht etwa im {2}
This cycle’s Spielraum is relieved by the overrun; from the next cycle on the deposits pay it back. You can change a single cycle’s deposit at any time.	Der Spielraum dieses Zyklus wird um die Überschreitung entlastet; ab dem nächsten Zyklus zahlen die Einzahlungen es zurück. Die Einzahlung eines einzelnen Zyklus kannst du jederzeit ändern.
The deposits come out of the Spielraum each cycle. What you pay from the pot does not count in it: open a booking and choose “Pay from a pot”. You can change the deposit for a single cycle at any time.	Die Einzahlungen kommen jeden Zyklus aus dem Spielraum. Was du aus dem Topf bezahlst, zählt dort nicht: Buchung öffnen und „Aus Topf bezahlen“ wählen. Die Einzahlung kannst du jederzeit für einen einzelnen Zyklus ändern.
Next	Weiter
Back	Zurück
New pot	Neuer Topf
Please fill in what you save for.	Bitte angeben, wofür du sparst.
Please enter an amount like 2000.	Bitte einen Betrag eingeben, z. B. 2000.
Please choose a day in the future.	Bitte einen Tag in der Zukunft wählen.
{0}: this cycle	{0}: dieser Zyklus
Only for this cycle. The next cycles adjust by themselves: less now means a bit more later, so the goal is still reached.	Nur für diesen Zyklus. Die nächsten Zyklen passen sich von selbst an: jetzt weniger heißt später etwas mehr, damit das Ziel trotzdem erreicht wird.
Only for this cycle.	Nur für diesen Zyklus.
Into the pot this cycle (€)	In diesem Zyklus in den Topf (€)
Automatic again	Wieder automatisch
Put money into {0}	Geld in {0} legen
Take money out of {0}	Geld aus {0} nehmen
It comes out of this cycle’s Spielraum, once.	Es kommt einmalig aus dem Spielraum dieses Zyklus.
Up to {0}. It goes into this cycle’s Spielraum.	Bis zu {0}. Es geht in den Spielraum dieses Zyklus.
At most {0}.	Höchstens {0}.
{0} are left: they go back into this cycle’s Spielraum (like income). The bookings paid from it stay paid from it.	{0} sind übrig: Sie gehen zurück in den Spielraum dieses Zyklus (wie eine Einnahme). Die daraus bezahlten Buchungen bleiben aus dem Topf bezahlt.
{0} were advanced and not saved yet: they come out of this cycle’s Spielraum. The bookings paid from it stay paid from it.	{0} wurden vorgestreckt und noch nicht angespart: Sie kommen aus dem Spielraum dieses Zyklus. Die daraus bezahlten Buchungen bleiben aus dem Topf bezahlt.
The bookings paid from it stay paid from it.	Die daraus bezahlten Buchungen bleiben aus dem Topf bezahlt.
Close {0}?	{0} abschließen?
Make up {0}	Ausgleich {0}
{0} are made up later	{0} werden später ausgeglichen
Take it out of the pot? It then counts in the Spielraum again, in its own category.	Aus dem Topf herausnehmen? Sie zählt dann wieder im Spielraum, in ihrer eigenen Kategorie.
Take out of the pot	Aus dem Topf nehmen
Pay from which pot?	Aus welchem Topf bezahlen?
＋ New pot…	＋ Neuer Topf…
Into which pot?	In welchen Topf?
Into {0}	In {0}
of {0} — the rest counts as income of this cycle	von {0} – der Rest zählt als Einnahme dieses Zyklus
Take it out again	Wieder herausnehmen
💰 Paid from {0}	💰 Aus {0} bezahlt
not in the Spielraum · tap to take it out of the pot	nicht im Spielraum · antippen, um es aus dem Topf zu nehmen
💰 Pay from a pot…	💰 Aus Topf bezahlen…
e.g. holiday: it then does not count in the Spielraum	z. B. Urlaub: Sie zählt dann nicht im Spielraum
💰 {0} in {1}	💰 {0} in {1}
not in the Spielraum · tap to change	nicht im Spielraum · antippen zum Ändern
💰 Put into a pot…	💰 In einen Topf legen…
e.g. a gift: it does not raise this cycle’s Spielraum	z. B. ein Geschenk: Es erhöht den Spielraum dieses Zyklus nicht
Income against spending per cycle, without transfers and money expected back. Deposits into pots count as spending; what you pay from a pot does not.	Einnahmen minus Ausgaben pro Zyklus – ohne Umbuchungen und erwartete Rückzahlungen. Einzahlungen in Töpfe zählen als Ausgabe, was du aus einem Topf bezahlst, nicht.
Make the deficit up	Defizit ausgleichen
a pot · tap to open	ein Topf · antippen zum Öffnen
Spread the deficit over the next cycles with a pot: each cycle pays a part into it until the deficit is made up.	Verteile das Defizit mit einem Topf auf die nächsten Zyklen: Jeder Zyklus zahlt einen Teil ein, bis das Defizit ausgeglichen ist.
No deficit to make up.	Kein Defizit auszugleichen.
Make up {0}…	{0} ausgleichen…
Make up the deficit	Defizit ausgleichen
{0} of the overrun are made up later · tap to open	{0} der Überschreitung werden später ausgeglichen · antippen zum Öffnen
Make it up later…	Später ausgleichen…
another {0} over budget since: a balancing pot pays it now, the next cycles pay it back	seitdem weitere {0} über Budget: Ein Ausgleichstopf zahlt es jetzt, die nächsten Zyklen zahlen es zurück
{0} over budget: a balancing pot pays it now, the next cycles pay it back	{0} über Budget: Ein Ausgleichstopf zahlt es jetzt, die nächsten Zyklen zahlen es zurück
History	Verlauf
spent {0} of {1} · {2}	{0} von {1} ausgegeben · {2}
over budget	über Budget
leftover lapsed	Rest verfallen
exactly used	genau aufgebraucht
Tap a cycle to see its bookings. A leftover lapses; an overrun can be made up later with “Make it up later…” while its cycle runs.	Tippe auf einen Zyklus, um seine Buchungen zu sehen. Ein Rest verfällt; eine Überschreitung kannst du mit „Später ausgleichen…“ strecken, solange ihr Zyklus läuft.
All bookings of this category	Alle Buchungen dieser Kategorie
in Transactions, over all cycles	unter Buchungen, über alle Zyklen
all cycles	alle Zyklen
⚠ {0} advanced from pots, the account gets tight	⚠ {0} aus Töpfen vorgestreckt, das Konto wird knapp
＋ Pot	＋ Topf
No date	Kein Datum
Tap a bar to see its bookings.	Tippe auf einen Balken, um seine Buchungen zu sehen.
This backup comes from a newer Spielraum version. Please update the app first, then restore it.	Dieses Backup stammt aus einer neueren Spielraum-Version. Bitte aktualisiere zuerst die App und stelle es dann wieder her.
The data on the server comes from a newer Spielraum version. Please update the app on this device first; nothing was changed.	Die Daten auf dem Server stammen aus einer neueren Spielraum-Version. Bitte aktualisiere zuerst die App auf diesem Gerät; es wurde nichts verändert.
Put the money into a pot when it arrives (gift, bonus …) — income only	Das Geld bei Eingang in einen Topf legen (Geschenk, Bonus …) – nur Einnahmen
It counts in the Spielraum of the cycle it is due in, until a booking with a similar amount around the date is found. To save up for it bit by bit, make a pot instead (💰 Pots). Money put into a pot on arrival never raises the Spielraum.	Zählt im Spielraum des Zyklus, in dem es fällig ist, bis eine Buchung mit ähnlichem Betrag um das Datum gefunden wird. Um nach und nach dafür anzusparen, lege stattdessen einen Topf an (💰 Töpfe). Geld, das bei Eingang in einen Topf kommt, erhöht den Spielraum nie.
Too many wrong tries. Try again in {0}.	Zu viele Fehlversuche. Nächster Versuch in {0}.
Wrong PIN.	Falsche PIN.
Spielraum is locked	Spielraum ist gesperrt
PIN forgotten?	PIN vergessen?
The PIN cannot be recovered. You can reset the app: all data of all profiles on this device is deleted, and the PIN with it. Then you can restore a backup.	Die PIN lässt sich nicht wiederherstellen. Du kannst die App zurücksetzen: Dabei werden alle Daten aller Profile auf diesem Gerät gelöscht, auch die PIN. Danach kannst du ein Backup wiederherstellen.
Without a backup the data is gone for good.	Ohne Backup sind die Daten endgültig weg.
Delete all data and reset	Alle Daten löschen und zurücksetzen
Enter PIN	PIN eingeben
Unlock	Entsperren
Use fingerprint or face	Fingerabdruck oder Gesicht verwenden
Set a PIN	PIN festlegen
PIN ({0} to {1} digits)	PIN ({0} bis {1} Ziffern)
Repeat PIN	PIN wiederholen
Spielraum asks for the PIN when it starts and after 5 minutes in the background. It protects against curious eyes; it does not encrypt the data on this device.\n\nIf you forget the PIN, only resetting the app and restoring a backup helps. So keep a backup.	Spielraum fragt beim Start und nach 5 Minuten im Hintergrund nach der PIN. Sie schützt vor neugierigen Blicken, verschlüsselt die Daten auf diesem Gerät aber nicht.\n\nVergisst du die PIN, hilft nur, die App zurückzusetzen und ein Backup wiederherzustellen. Mach deshalb ein Backup.
Please enter {0} to {1} digits.	Bitte gib {0} bis {1} Ziffern ein.
The two PINs differ.	Die beiden PINs stimmen nicht überein.
PIN lock	PIN-Sperre
PIN lock…	PIN-Sperre…
Fingerprint or face is on	Fingerabdruck oder Gesicht eingeschaltet
Fingerprint or face is off	Fingerabdruck oder Gesicht ausgeschaltet
Fingerprint or face	Fingerabdruck oder Gesicht
That did not work. The PIN stays on; you can try again under ⋮ → PIN lock…	Das hat nicht geklappt. Die PIN bleibt an; du kannst es unter ⋮ → PIN-Sperre… noch einmal versuchen.
PIN lock is on	PIN-Sperre eingeschaltet
Turn on	Einschalten
Current PIN	Aktuelle PIN
Change PIN…	PIN ändern…
PIN changed	PIN geändert
Turn off fingerprint or face	Fingerabdruck oder Gesicht ausschalten
Turn on fingerprint or face	Fingerabdruck oder Gesicht einschalten
Turn off PIN lock	PIN-Sperre ausschalten
PIN lock is off	PIN-Sperre ausgeschaltet
The PIN lock is on, also with fingerprint or face.	Die PIN-Sperre ist an, auch mit Fingerabdruck oder Gesicht.
The PIN lock is on.	Die PIN-Sperre ist an.
Set up a PIN lock?	PIN-Sperre einrichten?
Your bookings are in Spielraum now. Should the app ask for a PIN when it starts?\n\nYou can change this any time under ⋮ → PIN lock…	Deine Buchungen sind jetzt in Spielraum. Soll die App beim Start nach einer PIN fragen?\n\nÄndern kannst du das jederzeit unter ⋮ → PIN-Sperre…
Set a PIN…	PIN festlegen…
Restoring the backup has turned the PIN lock off.	Durch das Wiederherstellen ist die PIN-Sperre jetzt aus.
A backup does not contain a PIN lock.	Ein Backup enthält keine PIN-Sperre.
Set a PIN for this device now?	Jetzt eine PIN für dieses Gerät festlegen?
Also unlock Spielraum with fingerprint or face? The PIN keeps working.	Spielraum auch mit Fingerabdruck oder Gesicht entsperren? Die PIN funktioniert weiterhin.
Unlock Spielraum	Spielraum entsperren
Use PIN	PIN verwenden
Not now	Nicht jetzt
Look for a new version	Nach neuer Version suchen
Reload	Neu laden
Your data stays as it is. A newer version of Spielraum may fix this: look for one, or reload. If it happens again, please make a backup (⋮ → Back up data) and report the message.	Deine Daten bleiben, wie sie sind. Eine neuere Version von Spielraum behebt das vielleicht: such danach oder lade neu. Passiert es wieder, mach bitte ein Backup (⋮ → Daten sichern) und melde die Meldung.
Spending in budgets	Ausgaben in Budgets
Still free in budgets	Noch frei in Budgets
Other variable spending	Sonstige variable Ausgaben
Other (transfers)	Sonstiges (Umbuchungen)
⚠ {0} {1} over	⚠ {0} {1} drüber
no budget over its limit	kein Budget überschritten
all budgets used up	alle Budgets ausgeschöpft
 + {0} more	 + {0} weitere
spending in categories without a budget	Ausgaben in Kategorien ohne Budget
Wealth over time	Vermögen im Verlauf
Accounts worked back from today's balance with their bookings; investments with the values you entered (before the first one: that one). Dashed: the next 6 months with the confirmed recurring payments and your budgets, without transfers between your accounts; investments stay as they are.	Konten aus dem heutigen Kontostand mit ihren Buchungen zurückgerechnet; Anlagen mit den Werten, die du eingetragen hast (vor dem ersten: dieser). Gestrichelt: die nächsten 6 Monate mit den bestätigten wiederkehrenden Zahlungen und deinen Budgets, ohne Umbuchungen zwischen deinen Konten; Anlagen bleiben gleich.
from the bookings: {0} · tap to change	aus den Buchungen: {0} · antippen zum Ändern
a name of your own, e.g. “Rent” instead of the landlord	ein eigener Name, z. B. „Miete“ statt der Hausverwaltung
Name from the bookings	Name aus den Buchungen
"""
}
