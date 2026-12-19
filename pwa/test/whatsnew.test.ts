import { beforeEach, describe, expect, it } from 'vitest'
import { allNews, initNews, unseen, unseenOf } from '../src/ui/whatsnew'

describe('What’s new', () => {
  beforeEach(() => localStorage.clear())
  it('has entries with German and English texts, newest first', () => {
    expect(allNews.length).toBeGreaterThanOrEqual(2)
    for (const n of allNews) {
      expect(n.id).toMatch(/^\d{4}-\d{2}-\d{2}-[a-z0-9-]+$/)
      for (const l of [n.en, n.de]) { expect(l.title.length).toBeGreaterThan(3); expect(l.text.length).toBeGreaterThan(20) }
    }
    expect([...allNews].map((n) => n.id)).toEqual([...allNews].map((n) => n.id).sort().reverse())
    expect(new Set(allNews.map((n) => n.id)).size).toBe(allNews.length)
  })
  it('a new user has seen everything; an existing user sees the last 14 days', () => {
    initNews(false, '2026-12-19')
    expect(unseen()).toEqual([])
    localStorage.clear()
    initNews(true, '2026-12-19')
    expect(unseen().map((n) => n.id)).toEqual(allNews.filter((n) => n.id > '2026-12-05').map((n) => n.id))
    // a second start changes nothing
    initNews(false, '2026-12-19')
    expect(unseen().length).toBeGreaterThan(0)
  })
  it('only newer entries are unseen', () => {
    const news = [{ id: '2026-12-20-b', en: { title: 'B', text: '' }, de: { title: 'B', text: '' } }, { id: '2026-12-10-a', en: { title: 'A', text: '' }, de: { title: 'A', text: '' } }]
    expect(unseenOf(news, '2026-12-10-a').map((n) => n.id)).toEqual(['2026-12-20-b'])
    expect(unseenOf(news, '2026-12-01').length).toBe(2)
    expect(unseenOf(news, '2026-12-20-b')).toEqual([])
  })
})
