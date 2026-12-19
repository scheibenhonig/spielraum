# Spielraum PWA

See [../docs/pwa.md](../docs/pwa.md): how to run, test and build, the data storage design, and the new features.

## Beta channel

`tools/deploy-pages.sh --beta` publishes a build with `--mode beta` to `beta/` (https://scheibenhonig.github.io/spielraum/beta/). It is installable on its own ("Spielraum Beta"), keeps its data apart (storage names `spielraum-beta…`, `src/channel.ts`), never syncs by itself and never uploads: ⋮ → "Beta: load your real data" loads a copy from the WebDAV server (connection taken from the app). The app's service worker ignores `beta/` (`navigateFallbackDenylist`).
