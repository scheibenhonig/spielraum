# Übersetzungsrichtlinien (Deutsch)

Spielraum gibt es auf Deutsch und Englisch. Im Code ist der englische Text der Schlüssel (`t('…')` in der Web-App,
`L("…")` in Android); die deutschen Texte stehen in `pwa/src/de.ts` (Web) und `src/app/spielraum/app/De.kt` (Android,
dieselben Texte plus die Android-eigenen). Diese Richtlinien gelten für beide.

Ziel: Die App soll klingen, als wäre sie auf Deutsch geschrieben worden — nicht wie eine Übersetzung aus dem Englischen.

## 1. Anrede

- **Du**, durchgehend, kleingeschrieben: *du, dein, dir* (nicht *Du*, nie *Sie*).
- Die App spricht den Nutzer an, nicht über ihn: „deine Bank“, „deine Daten“ — nie „meine Bank“ (auch wenn der
  englische Text „my bank“ sagt).
- Wo eine Anrede unnötig ist, weglassen: „Noch keine Konten“ statt „Du hast noch keine Konten“.

## 2. Welche Form wofür

| Wo | Form | Beispiele |
|---|---|---|
| Knöpfe, Aktionen, Menüpunkte | **Infinitiv** (Verb am Ende) | Speichern · Budget festlegen · Backup erstellen · Daten sichern · Als App installieren |
| Überschriften, Abschnitte, Seitentitel, Tabs | **Substantiv / Nominalgruppe** | Übersicht · Fixkosten & Einnahmen · Ausgaben nach Kategorie · Ergebnis dieses Jahres |
| Hinweise und Erklärungen, die zum Handeln auffordern | **Imperativ in der Du-Form**, kurz | Tippe auf eine Kategorie, um … · Importiere 6–12 Monate, damit … |
| Rückfragen vor dem Ausführen | **Infinitiv + Fragezeichen** | Budget löschen? · Backup wiederherstellen? · Alle Daten löschen? |
| Status, Unterzeilen, Chips | **knappe Partizip- oder Substantivgruppe**, kein ganzer Satz | bezahlt am 03.10. · noch offen · überfällig seit 12.10. · 3 zu bestätigen |
| Erfolgs- und Fehlermeldungen | **kurzer Aussagesatz** im Perfekt/Präsens | Backup gespeichert. · Die Datei konnte nicht gelesen werden. |
| Vorgänge, die gerade laufen | **„Wird … “ / Verb im Präsens** | Wird geladen … · Demodaten werden erstellt … |

- **Keine deutschen „-ing“-Nachbildungen**: Englisches *Loading*, *Saving up*, *Matching* wird nicht zu „Ladend“ oder
  „Ansparend“, sondern zu „Wird geladen …“, „Ansparen“ (als Überschrift) bzw. „Zuordnen“ (als Aktion).
- **Substantivierte Verben nur in Überschriften** („Ansparen“, „Übertrag“), nicht in Sätzen („das Zuordnen der Buchung
  ist …“ → „Ordne die Buchung zu, …“).
- **Aktiv statt Passiv**, wenn klar ist, wer handelt: „Spielraum findet deine wiederkehrenden Zahlungen“ statt „Deine
  wiederkehrenden Zahlungen werden gefunden“. Passiv ist in Ordnung, wenn der Handelnde egal ist („Wird automatisch
  übertragen“).
- Höfliche Umschreibungen („Möchtest du …?“, „Bitte …“) sparsam: Bei Pflichtfeldern ist „Bitte gib einen Betrag ein.“
  in Ordnung, Rückfragen bleiben knapp („Budget löschen?“).

## 3. Natürlich statt wörtlich

- **Satzbau neu denken**, nicht Wort für Wort übernehmen. Deutsches Verb ans Ende, Nebensätze statt englischer
  Partizipketten: „bookings not yet in the export“ → „Buchungen, die noch nicht im Export sind“.
- **Zusammensetzungen** nutzen, wo Deutsch das tut: „Backup-Passwort“, „Kontoauszug“, „Monatsende“.
- **Englische Füllwörter weglassen**: *just, simply, please note* — meist ohne Entsprechung.
- **Präpositionen prüfen**: „expected on account X“ → „erwartet auf Konto X“, „per month“ → „pro Monat“ / „im Monat“,
  „as of 12.10.“ → „Stand 12.10.“.
- **Zusammengesetzte Texte** (Fragmente wie „ · {0} erwartet“, „{0} von {1}“) im Zusammenhang auf dem Bildschirm prüfen.
  Wo sich ein Satz aus Fragmenten nicht natürlich bilden lässt, im Code lieber einen ganzen Satz mit Platzhaltern
  verwenden.
- **Mehrzahl** richtig bilden: in `de.ts` mit `{1:Buchung|Buchungen}` (erstes Wort für die Einzahl), nicht mit
  angehängtem „en“.
- **Keine Ausrufezeichen** außer im Willkommensbildschirm; sachlich-freundlicher Ton.

## 4. Feste Begriffe (Glossar)

| Englisch | Deutsch | Nicht |
|---|---|---|
| Spielraum | Spielraum (Eigenname, nie übersetzt) | |
| cycle | Zyklus, Mz. Zyklen | Periode, Abrechnungszeitraum |
| booking / transaction | Buchung; Tab: Umsätze | Transaktion |
| recurring payment | wiederkehrende Zahlung | Dauerzahlung |
| fixed costs | Fixkosten | Festkosten |
| income / spending | Einnahmen / Ausgaben | Einkommen (außer Gehalt) |
| main income | Haupteinnahme | |
| budget | Budget, Mz. Budgets | |
| carry-over / overrun / leftover | Übertrag / Überschreitung / Rest | |
| planned payment / expected income | geplante Zahlung / erwartete Einnahme | |
| money back, refund | Rückzahlung (erwartete Rückzahlung) | Erstattung (nur Kategorie „Erstattungen“) |
| save up | ansparen | |
| set aside, reserve | zurücklegen, Rücklage; Bereich: Zurückgelegt | reservieren |
| release (from a reserve) | freigeben | |
| deficit / result | Defizit / Ergebnis | |
| balance | Kontostand | Saldo (nur in Bankexporten) |
| counterparty | Empfänger / Absender (je nach Richtung), allgemein „Gegenseite“ | Gegenpartei |
| transfer (own accounts) | Umbuchung | Transfer |
| text rule | Textregel | |
| overview / transactions / wealth | Übersicht / Umsätze / Vermögen | |
| backup, restore | Backup, wiederherstellen | Sicherungskopie |
| import / export (bank file) | importieren / Export (der Bank) | |
| demo data | Demodaten | |
| Other (category) | Sonstiges | Andere |
| tap | tippen | klicken (Web: „tippen“ gilt auch für Klicks) |

## 5. Typografie und Formate

- Anführungszeichen „so“, Apostroph ’, Gedankenstrich – mit Leerzeichen, Bis-Strich – ohne („6–12 Monate“).
- „z. B.“, „d. h.“ mit schmalem Abstand bzw. Leerzeichen; Auslassung „…“.
- Beträge, Daten und Zahlen formatiert die App selbst (1.234,56 €, 03.10.2026).
- Großschreibung nach Doppelpunkt nur bei ganzen Sätzen.

## 6. Prüfen

- `npm test` in `pwa/` (jeder Text der Web-App hat eine deutsche Fassung, gleiche Platzhalter),
  `python3 tools/i18n-check.py` (dasselbe für Android, läuft in `test.sh`).
- `pwa/e2e/german.py`: geht alle Bildschirme auf Deutsch durch und meldet englische Reste.
- Neue Texte immer im Zusammenhang auf dem Bildschirm ansehen, nicht nur in der Liste.
