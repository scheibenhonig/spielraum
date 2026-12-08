#!/usr/bin/env bash
# Builds the web app and publishes it to GitHub Pages (branch gh-pages) after the privacy check.
# Usage: tools/deploy-pages.sh
set -euo pipefail
cd "$(dirname "$0")/.."
(cd pwa && npm ci --silent && npm test --silent && npm run build --silent)
tools/privacy-check.sh --no-history
REMOTE="$(git remote get-url origin)"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
cp -r pwa/dist/. "$TMP/"; touch "$TMP/.nojekyll"
cd "$TMP"
git init -q -b gh-pages; git add -A
git -c user.name="$(git -C "$OLDPWD" config user.name)" -c user.email="$(git -C "$OLDPWD" config user.email)" commit -q -m "Deploy web app $(date -u +%Y-%m-%d)"
git push -q --force "$REMOTE" gh-pages
echo "published: branch gh-pages of $REMOTE"
