#!/usr/bin/env bash
# Publishes the signed APK in release/ as a GitHub release (tag v<VERSION_NAME>), e.g. for Obtainium.
# Run after build.sh, with the APK committed and pushed. Needs gh (logged in).
set -euo pipefail
cd "$(dirname "$0")/.."
V=$(sed -n 's/^VERSION_NAME=//p' build.sh)
APK="release/spielraum-$V.apk"
[ -f "$APK" ] || { echo "missing $APK (run build.sh and copy the APK to release/)"; exit 1; }
git diff --quiet HEAD -- "$APK" || { echo "$APK is not committed"; exit 1; }
tools/privacy-check.sh
REPO=$(git remote get-url origin | sed -E 's#.*github.com[:/]##; s#\.git$##')
SHA=$(sha256sum "$APK" | cut -d' ' -f1)
NOTES=$(mktemp)
cat > "$NOTES" <<NOTES_END
Spielraum for Android $V (signed release APK).

Install: download \`spielraum-$V.apk\`, or add this repository in Obtainium for automatic updates.

APK SHA-256: \`$SHA\`

The web app (PWA) is at https://${REPO%%/*}.github.io/${REPO##*/}/
NOTES_END
git tag -a "v$V" -m "Spielraum $V" 2>/dev/null || echo "tag v$V exists"
git push origin "v$V"
gh release create "v$V" "$APK" -R "$REPO" --verify-tag --title "Spielraum $V" --notes-file "$NOTES"
rm -f "$NOTES"
