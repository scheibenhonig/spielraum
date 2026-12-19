import type { News } from './types'

export default {
  id: '2026-12-18-trade-republic',
  en: {
    title: 'Trade Republic import',
    text: 'Spielraum now reads the Trade Republic transaction export (app: profile → Kontoauszüge → Transaktionsexport). Euro bookings of the cash account are taken; buys and sells count as savings & investing. The file has no balance — set it by hand under ⋮ → Accounts & balances.',
  },
  de: {
    title: 'Import von Trade Republic',
    text: 'Spielraum liest jetzt den Transaktionsexport von Trade Republic (App: Profil → Kontoauszüge → Transaktionsexport). Übernommen werden die Euro-Buchungen des Verrechnungskontos; Käufe und Verkäufe zählen als Sparen & Anlegen. Die Datei enthält keinen Kontostand – trag ihn unter ⋮ → Konten & Kontostände von Hand ein.',
  },
} satisfies News
