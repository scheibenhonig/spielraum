# Sync between devices (WebDAV)

The web app can keep several devices in step through **one file on your own WebDAV server**
(⋮ → Sync between devices). Off unless turned on; settings (address, login) are per device and profile,
kept in the browser's localStorage (Android: the app's preferences), not in the data or in backups. The
Android app (1.10+) syncs with the same file and rules (`src/app/spielraum/core/Sync.kt`,
`app/SyncAndroid.kt`), so phone app, browser and computer can share one profile. It needs the INTERNET
permission for this, and only for this.

## How it works

- The file is the normal backup (`spielraum.db` in an AES-256 ZIP, backup password). The server only sees
  encrypted bytes. All devices need the same backup password.
- Each device remembers, as of its last sync, the server's version (ETag, plus a SHA-256 of the file for
  servers without ETags) and a hash of its own data (`dataHash` in `pwa/src/data/sync.ts`; recurring items
  count only with the user's decisions, since amounts and dates are recomputed on every start).
- A sync: `GET` with `If-None-Match`.
  - server unchanged, data here changed → `PUT` (with `If-Match`)
  - server changed, data here unchanged → download, replace the data
  - both changed → same data? nothing to do; otherwise the user chooses which one to keep (no merging)
  - nothing on the server → upload; a fresh device without data takes the server's data without asking
  - all data deleted here → asks instead of emptying the server
- When: at start, 4 s after a change, when the app comes back to the foreground or goes to the
  background, every 2 minutes while it is in the foreground, and when the network comes back (web: also
  when a dialog opens). A failed sync shows a "⚠ Sync failed" to-do chip.
- Data format: the setting `data_format` (core/dataformat.ts, core/DataFormat.kt) is the version of the
  stored data (2 since 1.11: pots). A file on the server or a backup with a higher version is refused
  ("update the app first"), so an outdated app never misreads newer data or uploads over it.

## Server

Any WebDAV folder over HTTPS works if the browser may call it from the app's origin (**CORS**):

- allow origin `https://scheibenhonig.github.io` (or wherever the app is served; the Android app needs no CORS)
- methods `GET, HEAD, PUT, OPTIONS`; headers `Authorization, Content-Type, If-Match, If-None-Match`
- expose `ETag, Last-Modified`
- preflight (`OPTIONS`) must succeed **without** login (browsers send it without credentials)

Example: rclone behind Traefik (the proxy answers the preflight):

```yaml
services:
  spielraum-dav:
    image: rclone/rclone
    command: serve webdav /data --addr :8080 --etag-hash MD5
    environment: { RCLONE_USER: spielraum, RCLONE_PASS: "${PASS}" }
    volumes: ["/srv/spielraum:/data"]
    labels:
      - traefik.http.routers.spielraum-dav.rule=Host(`dav.example.org`)
      - traefik.http.routers.spielraum-dav.middlewares=spielraum-cors
      - traefik.http.middlewares.spielraum-cors.headers.accesscontrolalloworiginlist=https://scheibenhonig.github.io
      - traefik.http.middlewares.spielraum-cors.headers.accesscontrolallowmethods=GET,HEAD,PUT,OPTIONS
      - traefik.http.middlewares.spielraum-cors.headers.accesscontrolallowheaders=Authorization,Content-Type,If-Match,If-None-Match
      - traefik.http.middlewares.spielraum-cors.headers.accesscontrolexposeheaders=ETag,Last-Modified
      - traefik.http.middlewares.spielraum-cors.headers.accesscontrolmaxage=86400
      - traefik.http.middlewares.spielraum-cors.headers.addvaryheader=true
```

In the app: address `https://dav.example.org/`, user and password of the server, file name `spielraum.zip`.

Nextcloud's WebDAV sends no CORS headers for other origins by default, so it needs a proxy like the above.

## Tests

`pwa/test/sync.test.ts` and `syncTests()` in `test/CoreTest.kt`: an in-memory WebDAV server (ETags, `If-Match`), two devices, conflicts, a server
without ETags, wrong logins, and that the data hash survives the backup file.
