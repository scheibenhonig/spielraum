/**
 * One "What's new" entry: a JSON file per entry in this folder (src/news/YYYY-MM-DD-name.json), so
 * features developed in parallel don't touch the same file. The id sorts by date; newer ids are newer
 * news. A device remembers only the newest id it has seen, so a new entry must sort after every released
 * one: on the day of an earlier release, use the next day's date ("2026-12-19-pots" < "2026-12-19-whats-new…"). The Android build reads the same files (tools/news-kotlin.py). [only]: shown on one platform only.
 */
export interface News {
  id: string
  only?: 'web' | 'android'
  en: { title: string; text: string }
  de: { title: string; text: string }
}
