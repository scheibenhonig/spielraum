import { defineConfig } from 'vitest/config'
import preact from '@preact/preset-vite'
import { VitePWA } from 'vite-plugin-pwa'

export default defineConfig({
  base: './',
  define: { __APP_VERSION__: JSON.stringify('1.6.0') },
  plugins: [
    preact(),
    VitePWA({
      registerType: 'autoUpdate',
      injectRegister: false,
      filename: 'sw.js',
      manifest: {
        name: 'Spielraum', short_name: 'Spielraum', description: 'How much can you still spend this month? Budget app, all data stays on your device.',
        start_url: './', scope: './', display: 'standalone', background_color: '#0F1115', theme_color: '#1E3A8A',
        icons: [
          { src: 'icon.svg', sizes: 'any', type: 'image/svg+xml', purpose: 'any' },
          { src: 'icon-192.png', sizes: '192x192', type: 'image/png' },
          { src: 'icon-512.png', sizes: '512x512', type: 'image/png' },
          { src: 'icon-maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
        share_target: { action: './', method: 'GET', params: { title: 'title', text: 'text', url: 'url' } },
      },
      workbox: { globPatterns: ['**/*.{js,css,html,svg,png,wasm,webmanifest}'], navigateFallback: 'index.html' },
    }),
  ],
  test: { environment: 'jsdom', include: ['test/**/*.test.ts'] },
})
