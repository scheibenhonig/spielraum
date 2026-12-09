#!/usr/bin/env bash
# Checks the repository (files, git history, built site, APK) for private information before it is published.
#   generic patterns: below (secrets, keys, tokens, e-mail addresses, home paths, private network addresses, IBANs)
#   personal terms:   one regular expression per line in $PRIVACY_TERMS_FILE
#                     (default ~/.config/spielraum/privacy-terms.txt, kept OUTSIDE the repository on purpose)
#   allowed values:   tools/privacy-allow.txt (public example values that look like private ones)
# Usage: tools/privacy-check.sh [--no-history]      exit code 1 if anything is found
set -uo pipefail
cd "$(dirname "$0")/.."
TERMS="${PRIVACY_TERMS_FILE:-$HOME/.config/spielraum/privacy-terms.txt}"
ALLOW=tools/privacy-allow.txt
HIST=1; [ "${1:-}" = "--no-history" ] && HIST=0
FAILFILE="$(mktemp)"; trap 'rm -f "$FAILFILE"' EXIT
report() { echo "FOUND [$1] $2"; echo x >> "$FAILFILE"; }

# a secret assigned to a name: one token with a digit or symbol (not a sentence like a translated label)
SECRET_RE=$(cat <<'RE'
(password|passwd|passphrase|secret|token|api[_-]?key)["' ]*[:=] *(["'][^"' ]*[0-9!@#$%^&*_+/=][^"' ]*["']|[^"' ]*[0-9!@#$%^&*_+/=][^"' ]{6,}$)
RE
)
GENERIC=(
  'secret|BEGIN [A-Z ]*PRIVATE KEY'
  'secret|(ghp|gho|ghu|ghs|github_pat)_[A-Za-z0-9_]{20,}'
  'secret|AKIA[0-9A-Z]{16}'
  'secret|xox[baprs]-[A-Za-z0-9-]{10,}'
  "secret|$SECRET_RE"
  'email|[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.(com|de|org|net|io|eu|me)'
  'home path|/home/[a-z][a-z0-9_-]*/|/Users/[A-Za-z][A-Za-z0-9_-]*/|C:\\Users\\'
  'private address|\b(10\.[0-9]+\.[0-9]+\.[0-9]+|192\.168\.[0-9]+\.[0-9]+|172\.(1[6-9]|2[0-9]|3[01])\.[0-9]+\.[0-9]+|100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.[0-9]+\.[0-9]+)\b'
  'tailnet host name|[a-z0-9-]+\.ts\.net'
  'iban|\b[A-Z]{2}[0-9]{2}( ?[A-Z0-9]{4}){3,7}( ?[A-Z0-9]{1,4})?\b'
)
mapfile -t ALLOWED < <(grep -v '^\s*#' "$ALLOW" 2>/dev/null | grep -v '^\s*$')
allowed() { local l="$1" a; for a in "${ALLOWED[@]}"; do [[ "$l" == *"$a"* ]] && return 0; done; return 1; }

# ---- 1. text of tracked files (and the built site, if there)
FILES=$(git ls-files | grep -vE '(package-lock\.json|\.png$|\.apk$|\.zip$)'; [ -d pwa/dist ] && find pwa/dist -type f \( -name '*.js' -o -name '*.html' -o -name '*.css' -o -name '*.json' -o -name '*.webmanifest' -o -name '*.svg' \))
for entry in "${GENERIC[@]}"; do
  kind="${entry%%|*}"; pat="${entry#*|}"
  while IFS= read -r hit; do
    allowed "$hit" && continue
    report "$kind" "$hit" | cut -c1-220
  done < <(echo "$FILES" | xargs -d '\n' grep -InE "$pat" 2>/dev/null | grep -v 'tools/privacy-check.sh' | head -40)
done

# ---- 2. personal terms (files, file names, git history, APK strings)
if [ -s "$TERMS" ]; then
  while IFS= read -r term; do
    [ -z "$term" ] && continue; [[ "$term" == \#* ]] && continue
    while IFS= read -r hit; do allowed "$hit" && continue; report "term /$term/" "$hit" | cut -c1-220; done < <(echo "$FILES" | xargs -d '\n' grep -InEi "$term" 2>/dev/null | grep -v 'tools/privacy-check.sh' | head -20)
    git ls-files | grep -Ei "$term" | while read -r f; do report "term /$term/ in a file name" "$f"; done
    if [ "$HIST" = 1 ]; then
      git log --all --format='%an <%ae>%n%cn <%ce>%n%B' | grep -Ei "$term" | grep -v 'noreply.github.com' | head -5 | while read -r l; do report "term /$term/ in commit data" "$l"; done
      git log --all -p --no-color -I"$term" --format= 2>/dev/null | grep -E '^\+' | grep -Ei "$term" | head -5 | while read -r l; do report "term /$term/ in history" "$l" | cut -c1-200; done
    fi
    for apk in release/*.apk; do [ -f "$apk" ] && unzip -p "$apk" classes.dex resources.arsc AndroidManifest.xml 2>/dev/null | grep -aEio "[ -~]{0,30}($term)[ -~]{0,30}" | head -3 | while read -r l; do report "term /$term/ in $apk" "$l"; done; done
  done < "$TERMS"
else
  echo "NOTE: no personal terms file at $TERMS (only the generic patterns were checked)"
fi

# ---- 3. files that must never be committed
git ls-files | grep -Ei '\.(p12|pfx|jks|keystore|pem|key|env)$|passphrase|id_rsa|\.kdbx$' | while read -r f; do report "key / secret file" "$f"; done
git ls-files | grep -E '\.(zip|csv)$' | while read -r f; do report "data file (a bank export or a backup?)" "$f"; done

fail=0; [ -s "$FAILFILE" ] && fail=1
if [ "$fail" = 0 ]; then echo "privacy check: nothing found"; else echo "privacy check: PLEASE REVIEW the lines above"; fi
exit $fail
