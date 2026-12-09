import { render } from 'preact'
import './ui/styles.css'
import { App, boot } from './ui/app'
import { setWasmUrl } from './data/sqlite'
import { tr } from './i18n'
import { Categories } from './core/categories'

Categories.tr = tr
import wasmUrl from 'sql.js/dist/sql-wasm.wasm?url'

setWasmUrl(wasmUrl)
render(<App />, document.getElementById('app')!)
boot()
if ('serviceWorker' in navigator && import.meta.env.PROD) {
  navigator.serviceWorker.register(import.meta.env.BASE_URL + 'sw.js').catch(() => { /* offline support is optional */ })
}
