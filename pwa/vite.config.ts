import { defineConfig } from 'vitest/config'
import preact from '@preact/preset-vite'
import { VitePWA } from 'vite-plugin-pwa'
import { readFileSync } from 'node:fs'
import { execSync } from 'node:child_process'

// version shown in ⋮ → Install / about: the app version (build.sh, same as Android), the commit and the build date
const appVersion = (() => {
  let v = '?', c = ''
  try { v = /^VERSION_NAME=(.+)$/m.exec(readFileSync(new URL('../build.sh', import.meta.url), 'utf8'))?.[1] ?? '?' } catch { /* ignore */ }
  try { c = execSync('git rev-parse --short HEAD', { stdio: ['ignore', 'pipe', 'ignore'] }).toString().trim() } catch { /* ignore */ }
  const d = new Date().toISOString().slice(0, 10).split('-').reverse().join('.')
  return [v, c, d].filter(Boolean).join(' · ')
})()

export default defineConfig(({ mode }) => {
const beta = mode === 'beta'
return {
  base: './',
  define: { __APP_VERSION__: JSON.stringify(appVersion) },
  plugins: [
    preact(),
    VitePWA({
      registerType: 'autoUpdate',
      injectRegister: false,
      filename: 'sw.js',
      manifest: {
        name: beta ? 'Spielraum Beta' : 'Spielraum', short_name: beta ? 'Spielraum β' : 'Spielraum', description: 'How much can you still spend this month? Budget app, all data stays on your device.',
        id: beta ? './?channel=beta' : './',
        start_url: './', scope: './', display: 'standalone', background_color: '#F4F5F7', theme_color: '#F4F5F7',
        icons: [
          { src: 'icon.svg', sizes: 'any', type: 'image/svg+xml', purpose: 'any' },
          { src: 'icon-192.png', sizes: '192x192', type: 'image/png' },
          { src: 'icon-512.png', sizes: '512x512', type: 'image/png' },
          { src: 'icon-maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
        share_target: { action: './', method: 'GET', params: { title: 'title', text: 'text', url: 'url' } },
      },
      workbox: { clientsClaim: true, skipWaiting: true, globPatterns: ['**/*.{js,css,html,svg,png,wasm,webmanifest}'], navigateFallback: 'index.html',
        // the beta lives in beta/ with its own service worker: the app's must not answer for it
        navigateFallbackDenylist: beta ? [] : [/\/beta\//] },
    }),
  ],
  test: { environment: 'jsdom', include: ['test/**/*.test.ts'] },
}
})
