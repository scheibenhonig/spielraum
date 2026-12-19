#!/usr/bin/env bash
# Builds the web app and publishes it to GitHub Pages (branch gh-pages) after the privacy check.
#   tools/deploy-pages.sh          the app (root of the site; keeps beta/)
#   tools/deploy-pages.sh --beta   the beta (only beta/; keeps the app) — https://<owner>.github.io/<repo>/beta/
# Each run adds one commit to gh-pages (no force push), so app and beta don't remove each other.
set -euo pipefail
cd "$(dirname "$0")/.."
BETA=0; [ "${1:-}" = "--beta" ] && BETA=1
if [ $BETA = 1 ]; then (cd pwa && npm ci --silent && npm test --silent && npm run build:beta --silent); DIST=pwa/dist-beta
else (cd pwa && npm ci --silent && npm test --silent && npm run build --silent); DIST=pwa/dist; fi
tools/privacy-check.sh --no-history
REMOTE="$(git remote get-url origin)"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
git clone -q --depth 1 --branch gh-pages "$REMOTE" "$TMP/site"
cd "$TMP/site"
if [ $BETA = 1 ]; then rm -rf beta && mkdir beta && cp -r "$OLDPWD/$DIST/." beta/
else find . -mindepth 1 -maxdepth 1 ! -name .git ! -name beta -exec rm -rf {} + && cp -r "$OLDPWD/$DIST/." . && touch .nojekyll; fi
git add -A
git -c user.name="$(git -C "$OLDPWD" config user.name)" -c user.email="$(git -C "$OLDPWD" config user.email)" \
  commit -q -m "Deploy $([ $BETA = 1 ] && echo beta || echo web app) $(date -u +%Y-%m-%d)" || { echo "nothing changed"; exit 0; }
git push -q origin gh-pages
echo "published: $([ $BETA = 1 ] && echo 'beta/ on' || echo 'app on') branch gh-pages of $REMOTE"
