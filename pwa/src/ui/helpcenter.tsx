import { t as T, lang } from '../i18n'
import { A, back, goTab, open } from './ctx'
import { Btn, Card, Dialog, showDialog } from './kit'
import { PageFrame } from './pages'
import { explain, help } from './texts'
import * as X from './actions'
import { lockDialog } from './lock'
import { NavIcon } from './icons'
import { syncDialog } from './sync'
import { showAllNews } from './whatsnew'
import { BETA } from '../channel'
import type { VNode } from 'preact'

const SVG_ICON: Partial<Record<HelpId, number>> = { spielraum: 0, recurring: 1, budgets: 2, transactions: 3 }
const Icon = ({ t }: { t: { id: HelpId; icon: string } }): VNode => <span class="hi" aria-hidden="true">{SVG_ICON[t.id] !== undefined ? <NavIcon i={SVG_ICON[t.id]!} /> : t.icon}</span>

/**
 * MOCKUP (branch mockup/navigation-help): a help centre with short topics, ⓘ buttons at the sections that open the
 * matching topic, and the ⋮ menu as a grouped sheet.
 */

export type HelpId = 'spielraum' | 'import' | 'recurring' | 'budgets' | 'plan' | 'reserve' | 'transactions' | 'data' | 'links'

interface Topic { id: HelpId; icon: string; title: string; lead: string; body: () => string; go?: [string, () => void] }

const DE: Omit<Topic, 'go'>[] = [
  { id: 'spielraum', icon: '◎', title: 'Was ist der Spielraum?', lead: 'Der Betrag, den du in diesem Zyklus noch ausgeben kannst, ohne am Ende schlechter dazustehen als zu Beginn.', body: () => explain() },
  { id: 'import', icon: '⤓', title: 'Umsätze importieren', lead: 'So kommen deine Buchungen in Spielraum – als Datei aus dem Online-Banking, ohne Anmeldung bei der Bank.', body: () => help() },
  { id: 'recurring', icon: '↻', title: 'Wiederkehrende Zahlungen', lead: 'Miete, Abos und Gehalt erkennt Spielraum in deinen Buchungen. Du bestätigst nur, was stimmt.', body: () => `Nach dem Import schlägt Spielraum Zahlungen vor, die regelmäßig wiederkommen – monatlich, alle paar Monate oder jährlich.

• ✓ Bestätigen: Die Zahlung zählt als Fixkosten (bzw. als Einnahme). Spielraum plant sie für den Zyklus ein, auch bevor sie abgebucht ist.
• ✕ Nicht wiederkehrend: Die Buchungen zählen als normale Ausgaben.
• ★ Haupteinnahme: Mit ihr beginnt dein Zyklus, meist das Gehalt.

Ändert sich ein Betrag oder endet ein Vertrag, öffne die Zahlung und wähle „Enddatum festlegen…“. Fehlt eine Zahlung, legst du sie mit ＋ Wiederkehrend selbst an.` },
  { id: 'budgets', icon: '◔', title: 'Budgets', lead: 'Ein Budget begrenzt, was du in einer Kategorie pro Zyklus ausgeben willst – z. B. für Lebensmittel.', body: () => `Was von einem Budget noch übrig ist, ist im Spielraum schon eingeplant. Gibst du in der Kategorie weniger aus, wächst der Spielraum am Ende nicht – das Geld war ja fürs Budget vorgesehen.

• Durchschnittsausgaben als Budgets übernehmen: Spielraum schlägt Budgets aus den letzten 3 Monaten vor.
• Jeder Zyklus fängt neu an: Ein Rest verfällt. Willst du für etwas sparen, nimm einen Topf.
• Überschritten? Mit „Später ausgleichen…“ auf der Budget-Seite zahlt ein Ausgleichstopf die Überschreitung jetzt; die nächsten Zyklen zahlen sie zurück.
• Tippe auf ein Budget, um Buchungen zu sehen oder den Betrag zu ändern. „Vorherige Zyklen“ und „Verlauf“ zeigen, wie es früher lief.` },
  { id: 'plan', icon: '＋', title: 'Planen', lead: 'Größere Ausgaben und erwartetes Geld trägst du vorab ein, damit der Spielraum stimmt, bevor die Buchung kommt.', body: () => `Mit ＋ Planen legst du eine geplante Zahlung (z. B. eine Reparatur) oder eine erwartete Einnahme an.

• Der Betrag zählt im Zyklus, in dem er fällig ist.
• Kommt die passende Buchung, ordnet Spielraum sie zu (oder du tippst auf „Buchung zuordnen…“).
• Rückzahlungen: Öffne eine Zahlung und wähle „Rückzahlung erwarten…“, wenn du Geld zurückbekommst – Kaution, Dienstreise, Rücksendung oder Freunde, die ihren Anteil zahlen.
• Für etwas Größeres sparen, z. B. Urlaub oder Fahrrad: Dafür gibt es Töpfe (Reiter Töpfe).` },
  { id: 'reserve', icon: '💰', title: 'Töpfe und Defizit', lead: 'Mit Töpfen sparst du für etwas oder bewahrst Geld auf. Das Jahresergebnis zeigt, ob du mehr ausgibst als einnimmst.', body: () => `Töpfe (Reiter Töpfe → ＋ Neuer Topf):
• Für etwas sparen, z. B. Urlaub: mit Ziel und Datum. Die Einzahlung pro Zyklus rechnet Spielraum aus; für einzelne Zyklen kannst du sie ändern. Die Einzahlungen kommen nach und nach aus dem Spielraum.
• Geld aufbewahren, z. B. ein Geldgeschenk: Öffne die Buchung und wähle „💰 In einen Topf legen…“. Dann erhöht es den Spielraum nicht.
• Aus einem Topf bezahlen: Öffne die Buchung und wähle „💰 Aus Topf bezahlen…“. Sie zählt dann nicht im Spielraum. Früher bezahlt als gespart? Der Topf streckt bis zu seinem Ziel vor.

Ergebnis dieses Jahres (⋮ → Ergebnis dieses Jahres & Defizit): Einnahmen minus Ausgaben pro Zyklus, seit 1. Januar. Liegt es im Minus, hast du ein Defizit. Mit „Defizit ausgleichen“ legst du einen Topf an, in den jeder Zyklus einen Teil einzahlt, bis das Defizit ausgeglichen ist. Darunter stehen Ideen zum Sparen – deine größten variablen Kategorien und was 10 % weniger pro Monat bringen würden.` },
  { id: 'transactions', icon: '≡', title: 'Umsätze und Kategorien', lead: 'Alle Buchungen, durchsuchbar und filterbar. Jede Buchung hat eine Kategorie.', body: () => `• Suchen: nach Name, Zweck oder Betrag. Filter für Kategorie, Zeitraum und Richtung.
• Kategorie ändern: Buchung öffnen → Kategorie. Du wählst, ob es nur für diese Buchung gilt, für alle Buchungen desselben Empfängers/Absenders oder für alle ähnlichen (Textregel).
• Sonstiges: Buchungen ohne Kategorie. Unter „1 in Sonstiges“ ordnest du sie gesammelt zu, auf Wunsch mit Hilfe eines KI-Assistenten.
• Im Spielraum: Manche Buchungen sollen nicht mitzählen, z. B. eine Steuererstattung. Das stellst du in der Buchung ein.` },
  { id: 'data', icon: '🔒', title: 'Deine Daten und Backups', lead: 'Alles bleibt auf diesem Gerät. Spielraum hat keinen Server und schickt nichts weg.', body: () => `Weil es keinen Server gibt, gibt es auch keine Kopie in der Cloud. Ein Browser kann Daten verlieren (Website-Daten gelöscht, Handy verloren) – mach deshalb ab und zu ein Backup.

• Backup erstellen: eine ZIP-Datei mit Passwort, im selben Format wie die Android-App.
• Automatisches Backup: Spielraum schreibt regelmäßig in einen Ordner deiner Wahl (nicht in jedem Browser verfügbar).
• Sync zwischen Geräten (nur wenn du ihn einschaltest): Spielraum legt das verschlüsselte Backup auf deinem eigenen WebDAV-Server ab und hält so Handy und Rechner auf demselben Stand. Der Server sieht nur verschlüsselte Daten.
• PIN-Sperre (⋮ → PIN-Sperre…): Die App fragt beim Start nach einer PIN, auf Wunsch auch nach Fingerabdruck oder Gesicht. Die Sperre gehört nicht zum Backup: Nach dem Wiederherstellen ist sie aus. PIN vergessen? Dann hilft nur, die App zurückzusetzen und ein Backup wiederherzustellen.
• Profile: Die Demodaten laufen in einem eigenen Profil, deine Daten bleiben davon getrennt.
• Als App installiert schützt der Browser die Daten besser vor dem automatischen Aufräumen.` },
  { id: 'links', icon: '🔗', title: 'KI-Assistenten und Links', lead: 'Ein KI-Assistent kann Buchungen kategorisieren oder Zahlungen für dich eintragen – du bestätigst alles vorher.', body: () => `• Kategorisieren: Unter Sonstiges → „Mit KI kategorisieren…“ kopierst du Namen und Beträge (ohne IBAN und Referenznummern) in deine KI-App. Ihre Antwort fügst du mit „KI-Antwort importieren“ wieder ein.
• Links: Ein Assistent kann Links wie spielraum://plan?… schreiben. Öffnest du sie in Spielraum, siehst du zuerst, was angelegt wird. Wie die Links aussehen, steht unter Mehr → Links für KI-Assistenten.` },
]

const EN: Omit<Topic, 'go'>[] = [
  { id: 'spielraum', icon: '◎', title: 'What is the Spielraum?', lead: 'The amount you can still spend in this cycle without ending it worse off than you started.', body: () => explain() },
  { id: 'import', icon: '⤓', title: 'Import transactions', lead: 'How your bookings get into Spielraum – as a file from online banking, without logging in to your bank.', body: () => help() },
  { id: 'recurring', icon: '↻', title: 'Recurring payments', lead: 'Spielraum finds rent, subscriptions and salary in your bookings. You only confirm what is right.', body: () => `After an import Spielraum suggests payments that come back regularly – monthly, every few months or yearly.

• ✓ Confirm: the payment counts as fixed costs (or income). Spielraum plans it into the cycle, even before it is booked.
• ✕ Not recurring: its bookings count as normal spending.
• ★ Main income: your cycle starts with it, usually the salary.

If an amount changes or a contract ends, open the payment and choose “End by…”. If one is missing, add it with ＋ Recurring.` },
  { id: 'budgets', icon: '◔', title: 'Budgets', lead: 'A budget limits what you want to spend in a category per cycle – e.g. on groceries.', body: () => `What is left of a budget is already planned in the Spielraum. Spending less in the category does not raise the Spielraum at the end – the money was meant for the budget.

• Use average spending as budgets: Spielraum suggests budgets from the last 3 months.
• Each cycle starts afresh: a leftover lapses. To save up for something, use a pot.
• Over budget? With “Make it up later…” on the budget page a balancing pot pays the overrun now; the next cycles pay it back.
• Tap a budget to see its bookings or change the amount. “Previous cycles” and “History” show how it went before.` },
  { id: 'plan', icon: '＋', title: 'Plan', lead: 'Enter larger payments and expected money in advance, so the Spielraum is right before the booking arrives.', body: () => `With ＋ Plan you add a planned payment (e.g. a repair) or expected income.

• The amount counts in the cycle it is due in.
• When the booking arrives, Spielraum matches it (or tap “Match a booking…”).
• Money back: open a payment and choose “Expect money back…” – deposit, business trip, a return, or friends paying their share.
• To save up for something bigger, e.g. a holiday or a bike: that is what pots are for (Pots tab).` },
  { id: 'reserve', icon: '💰', title: 'Pots and deficit', lead: 'With pots you save up for something or keep money aside. The result of the year shows whether you spend more than you earn.', body: () => `Pots (Pots tab → ＋ New pot):
• Save up for something, e.g. a holiday: with a goal and a date. Spielraum works out the deposit per cycle; you can change it for single cycles. The deposits come out of the Spielraum bit by bit.
• Keep money aside, e.g. a money gift: open the booking and choose “💰 Put into a pot…”. Then it does not raise the Spielraum.
• Pay from a pot: open the booking and choose “💰 Pay from a pot…”. It then does not count in the Spielraum. Paid before you saved it all? The pot advances it up to its goal.

Result of this year (⋮ → Result this year & deficit): income minus spending per cycle since 1 January. If it is negative, you have a deficit. With “Make the deficit up” you start a pot that each cycle pays a part into until the deficit is made up. Below are ideas to save – your biggest variable categories and what 10 % less per month would bring.` },
  { id: 'transactions', icon: '≡', title: 'Transactions and categories', lead: 'All bookings, searchable and filterable. Each booking has a category.', body: () => `• Search by name, purpose or amount. Filters for category, period and direction.
• Change a category: open the booking → category. Choose whether it applies to this booking, to all bookings of the same counterparty, or to all similar ones (text rule).
• Other: bookings without a category. Under “1 in Other” you assign them together, also with the help of an AI assistant.
• In the Spielraum: some bookings should not count, e.g. a tax refund. Set this in the booking.` },
  { id: 'data', icon: '🔒', title: 'Your data and backups', lead: 'Everything stays on this device. Spielraum has no server and sends nothing anywhere.', body: () => `Without a server there is no copy in the cloud either. A browser can lose data (site data cleared, phone lost) – so make a backup now and then.

• Back up data: a password-protected ZIP, the same format as the Android app.
• Automatic backup: Spielraum writes to a folder of your choice regularly (not in every browser).
• Sync between devices (only if you turn it on): Spielraum keeps the encrypted backup on your own WebDAV server, so phone and computer stay in step. The server only sees encrypted data.
• PIN lock (⋮ → PIN lock…): the app asks for a PIN when it starts, optionally also for fingerprint or face. The lock is not part of the backup: after a restore it is off. PIN forgotten? Then only resetting the app and restoring a backup helps.
• Profiles: the demo data runs in its own profile, your data stays separate.
• Installed as an app, the browser protects the data better from automatic clean-up.` },
  { id: 'links', icon: '🔗', title: 'AI assistants and links', lead: 'An AI assistant can categorise bookings or add payments for you – you confirm everything first.', body: () => `• Categorise: under Other → “Share for AI…” you copy names and amounts (without IBANs and reference numbers) into your AI app. Paste its answer with “Import AI answer”.
• Links: an assistant can write links like spielraum://plan?…. Open them in Spielraum and you see what will be added first. The format is under More → Links for AI assistants.` },
]

const GO: Partial<Record<HelpId, () => [string, () => void]>> = {
  spielraum: () => [T('Go to the overview'), () => goTab(0)],
  import: () => [T('Import a file'), () => X.importFiles()],
  recurring: () => [T('Go to recurring payments'), () => goTab(1)],
  budgets: () => [T('Go to budgets'), () => goTab(2)],
  plan: () => [T('Plan a payment'), () => X.planForm(null)],
  reserve: () => [T('Result this year & deficit'), () => { A.pages = []; open({ t: 'deficit' }) }],
  transactions: () => [T('Go to transactions'), () => goTab(3)],
  data: () => [T('Back up data'), () => X.backupDialog()],
  links: () => [T('Links for AI assistants'), () => X.linksHelp()],
}

export const topics = (): Topic[] => (lang === 'de' ? DE : EN).map((t) => ({ ...t, go: GO[t.id]?.() }))
export const topic = (id: HelpId) => topics().find((t) => t.id === id)!

/** the body: blank lines = paragraphs, “• ” = list items, UPPERCASE lines = small headings */
function Body({ text }: { text: string }) {
  const blocks = text.split(/\n\s*\n/)
  return <div class="help-body">{blocks.map((b) => {
    const lines = b.split('\n')
    if (lines.every((l) => l.startsWith('• '))) return <ul>{lines.map((l) => <li>{l.slice(2)}</li>)}</ul>
    if (/^[A-ZÄÖÜ /]{4,}$/.test(lines[0].trim())) return <><h4>{lines[0]}</h4><p>{lines.slice(1).join('\n')}</p></>
    const items = lines.filter((l) => l.startsWith('• '))
    if (items.length) return <><p>{lines.filter((l) => !l.startsWith('• ')).join('\n')}</p><ul>{items.map((l) => <li>{l.slice(2)}</li>)}</ul></>
    return <p>{b}</p>
  })}</div>
}

/** help centre: all topics */
export function HelpPage() {
  return (
    <PageFrame title={T('Help')}>
      <div class="help-intro sub big">{T('Short answers to the most common questions. The ⓘ next to a section opens the matching topic.')}</div>
      <div class="help-list">
        {topics().map((t) => (
          <button class="help-item" id={`help-${t.id}`} onClick={() => open({ t: 'helpTopic', id: t.id })}>
            <Icon t={t} />
            <span class="ht"><b>{t.title}</b><span class="sub">{t.lead}</span></span>
            <span class="chev" aria-hidden="true">›</span>
          </button>
        ))}
      </div>
    </PageFrame>
  )
}

/** one topic as a page */
export function HelpTopicPage({ id }: { id: HelpId }) {
  const t = topic(id)
  return (
    <PageFrame title={t.title}>
      <Card class="help-lead"><Icon t={t} /><div>{t.lead}</div></Card>
      <Card><Body text={t.body()} /></Card>
      {t.go && <Btn block id="help-go" onClick={() => { const f = t.go![1]; f() }}>{t.go[0]}</Btn>}
      <Btn block ghost onClick={back}>{T('All help topics')}</Btn>
    </PageFrame>
  )
}

/** ⓘ at a section: a short sheet with the lead and “More …” */
export function HelpDot({ id }: { id: HelpId }) {
  const show = (e: Event) => {
    e.stopPropagation()
    const t = topic(id)
    showDialog<string>((close) => (
      <Dialog title={t.title} plain buttons={<><button onClick={() => close()}>{T('Close')}</button><button id="helpdot-more" onClick={() => close('more')}>{T('More …')}</button></>}>
        <div class="help-lead-sheet"><Icon t={t} /><div>{t.lead}</div></div>
      </Dialog>
    )).then((r) => { if (r === 'more') open({ t: 'helpTopic', id }) })
  }
  return <button class="helpdot" aria-label={T('Help')} title={T('Help')} onClick={show}>ⓘ</button>
}

// ---------------------------------------------------------------- the ⋮ menu as a grouped sheet

interface Item { icon: string; label: string; run: () => void; danger?: boolean; id?: string }

const groups = (): [string, Item[]][] => [
  [T('Money'), [
    // money set aside lives in pots; this is the year's result and making up a deficit
    { icon: '📉', label: T('Result this year & deficit'), run: () => open({ t: 'deficit' }) },
    { icon: '🏦', label: T('Accounts & balances'), run: X.accountsDialog },
  ]],
  [T('Settings'), [
    { icon: '🌐', label: T('Language / Sprache'), run: X.languageDialog },
    { icon: '🗓', label: T('Cycle (what a “month” is)'), run: X.cycleDialog },
    { icon: '🔔', label: T('Reminders…'), run: X.remindersDialog, id: 'menu-reminders' },
    { icon: '🔑', label: T('PIN lock…'), run: () => { lockDialog() }, id: 'menu-lock' },
    { icon: '🏷', label: T('Categories & text rules'), run: X.categoriesDialog },
    { icon: '👤', label: T('Profiles (e.g. demo data)…'), run: X.profilesDialog },
  ]],
  [T('Data'), [
    { icon: '⤓', label: T('Import transactions'), run: X.importFiles },
    { icon: '💾', label: T('Back up data'), run: X.backupDialog },
    { icon: '📁', label: T('Automatic backup into a folder…'), run: X.backupFolderDialog },
    { icon: '⇅', label: BETA ? T('Beta: load your real data…') : T('Sync between devices (WebDAV)…'), run: () => { syncDialog() }, id: 'menu-sync' },
    { icon: '↺', label: T('Restore backup'), run: X.restoreBackup },
    { icon: '🔗', label: T('Add from a link…'), run: X.pasteLinks },
  ]],
  [T('Help'), [
    { icon: 'ⓘ', label: T('Help topics'), run: () => open({ t: 'help' }), id: 'menu-help' },
    { icon: '✨', label: T('What’s new'), run: () => { showAllNews() }, id: 'menu-news' },
    { icon: '🤖', label: T('Links for AI assistants'), run: X.linksHelp },
    { icon: '📲', label: T('Install / about'), run: X.about },
  ]],
  ['', [{ icon: '🗑', label: T('Delete all data'), run: X.deleteAllData, danger: true }]],
]

export function moreSheet() {
  return showDialog<void>((close) => (
    <Dialog title={T('More')} plain buttons={<button onClick={() => close()}>{T('Close')}</button>}>
      <div class="more-sheet" id="more-sheet">
        {groups().map(([g, items]) => (
          <div class="more-group">
            {g && <div class="more-head">{g}</div>}
            <div class="more-card">
              {items.map((it) => <button id={it.id} class={it.danger ? 'danger' : ''} onClick={() => { close(); it.run() }}><span class="mi" aria-hidden="true">{it.icon}</span>{it.label}</button>)}
            </div>
          </div>
        ))}
      </div>
    </Dialog>
  ))
}
