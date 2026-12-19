import { render } from 'preact'
import './ui/styles.css'
import { App, boot } from './ui/app'
import { setWasmUrl } from './data/sqlite'
import { tr } from './i18n'
import { Categories } from './core/categories'
import { registerServiceWorker, simulateUpdate } from './ui/update'

Categories.tr = tr
import { BETA } from './channel'
if (BETA) document.title = 'Spielraum Beta'
import wasmUrl from 'sql.js/dist/sql-wasm.wasm?url'

setWasmUrl(wasmUrl)
render(<App />, document.getElementById('app')!)
boot()
if (import.meta.env.PROD) registerServiceWorker(import.meta.env.BASE_URL + 'sw.js')
// e2e tests: show the update pill without a real update
if (location.hash === '#test-update') simulateUpdate()
