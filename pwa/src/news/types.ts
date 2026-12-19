/**
 * One "What's new" entry: a file per entry in this folder (src/news/YYYY-MM-DD-name.ts), so features
 * developed in parallel don't touch the same file. The id sorts by date; newer ids are newer news.
 */
export interface News {
  id: string
  en: { title: string; text: string }
  de: { title: string; text: string }
}
