import { t as T, lang, setLangPref, browserLang, langPref } from '../i18n'
import { notify } from './ctx'

const KEY = 'spielraum.welcomed'
export const welcomed = (): boolean => { try { return localStorage.getItem(KEY) === '1' } catch { return true } }

/** First start: what Spielraum is, the language, and off you go (shown once, while there is no data yet). */
export function Welcome() {
  const choose = (l: 'de' | 'en') => {
    if (l === lang) return
    setLangPref(l === browserLang() && langPref() === 'auto' ? 'auto' : l)
    location.reload()
  }
  const start = () => { try { localStorage.setItem(KEY, '1') } catch { /* ignore */ } notify() }
  return (
    <div class="welcome" id="welcome">
      <div class="welcome-in">
        <img src="icon.svg" alt="" class="welcome-logo" />
        <h1>{T('Welcome to Spielraum')}</h1>
        <p class="welcome-lead">{T('How much can you still spend this month?')}</p>
        <div class="welcome-lang" role="group" aria-label="Language / Sprache">
          <span class="sub">Sprache / Language</span>
          <div class="chips" style="justify-content:center">
            <button class={`chip ${lang === 'de' ? 'on' : ''}`} id="welcome-de" onClick={() => choose('de')}>Deutsch</button>
            <button class={`chip ${lang === 'en' ? 'on' : ''}`} id="welcome-en" onClick={() => choose('en')}>English</button>
          </div>
        </div>
        <ul class="welcome-points">
          <li><span>📥</span>{T('Import the exports of your bank (CSV or CAMT). Spielraum finds your recurring payments and you confirm them.')}</li>
          <li><span>◎</span>{T('It shows your Spielraum: what you can still spend and end the month no poorer than you started it.')}</li>
          <li><span>💰</span>{T('Plan payments, put gifts aside, set budgets and see your result of the year.')}</li>
          <li><span>🔒</span>{T('All data stays on this device. There is no server and no account — make a backup now and then.')}</li>
          <li><span>📲</span>{T('Install it like an app: browser menu → “Install” or “Add to home screen”.')}</li>
        </ul>
        <button class="btn block" id="welcome-start" onClick={start} style="width:100%;margin:8px 0 0">{T('Let’s go')}</button>
        <p class="sub" style="text-align:center;margin-top:10px">{T('Next: import a bank export, or try it with demo data first.')}</p>
      </div>
    </div>
  )
}
