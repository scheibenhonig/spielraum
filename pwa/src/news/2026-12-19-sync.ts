import type { News } from './types'

export default {
  id: '2026-12-19-sync',
  en: {
    title: 'Sync between devices',
    text: 'Keep phone and computer in step: ⋮ → Sync between devices (WebDAV). Spielraum keeps its encrypted backup on your own WebDAV server and syncs by itself. If two devices changed something at the same time, it asks which one to keep. Off unless you turn it on.',
  },
  de: {
    title: 'Sync zwischen Geräten',
    text: 'Handy und Rechner auf demselben Stand: ⋮ → Sync zwischen Geräten (WebDAV). Spielraum legt das verschlüsselte Backup auf deinem eigenen WebDAV-Server ab und synchronisiert von selbst. Haben zwei Geräte gleichzeitig etwas geändert, fragt die App, welcher Stand gilt. Aus, solange du ihn nicht einschaltest.',
  },
} satisfies News
