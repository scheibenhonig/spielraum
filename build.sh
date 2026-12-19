#!/usr/bin/env bash
# Build Spielraum with the plain SDK tools + kotlinc (no Gradle, no AndroidX).
#   ANDROID_SDK  Android SDK (platforms;android-34, build-tools;34.0.0)
#   JAVA_HOME    JDK 17
#   KOTLIN_HOME  kotlinc
#   OUT          output folder (default: ./build, ignored by git)
#   KEYSTORE, SPIELRAUM_KS_PASS  signing key and passphrase (see below and SETUP.md)
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_SDK:?set ANDROID_SDK}"
export JAVA_HOME="${JAVA_HOME:?set JAVA_HOME to a JDK 17}"
KOTLIN_HOME="${KOTLIN_HOME:?set KOTLIN_HOME}"
BT="$SDK/build-tools/34.0.0"
JAR="$SDK/platforms/android-34/android.jar"
DEF_OUT="$PWD/build"
OUT="${OUT:-$DEF_OUT}"
VERSION_CODE=26
VERSION_NAME=1.10.0
rm -rf "$OUT/apk" && mkdir -p "$OUT/apk/dex"

# 1. resources + manifest
"$BT/aapt2" compile --dir res -o "$OUT/apk/res.zip"
"$BT/aapt2" link -o "$OUT/apk/base.apk" -I "$JAR" --manifest AndroidManifest.xml \
    --min-sdk-version 29 --target-sdk-version 34 --version-code $VERSION_CODE --version-name $VERSION_NAME \
    "$OUT/apk/res.zip"

# 2. Kotlin -> classes -> dex (with the Kotlin standard library); "What's new" comes from pwa/src/news/*.json
python3 tools/news-kotlin.py "$OUT/apk/gen/News.kt"
"$KOTLIN_HOME/bin/kotlinc" -nowarn -no-jdk -no-reflect -jvm-target 1.8 -cp "$JAR" -d "$OUT/apk/classes.jar" \
    $(find src -name '*.kt') "$OUT/apk/gen/News.kt"
"$JAVA_HOME/bin/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$JAR" \
    --output "$OUT/apk/dex" "$OUT/apk/classes.jar" "$KOTLIN_HOME/lib/kotlin-stdlib.jar" >"$OUT/apk/d8.log" 2>&1 \
    || { cat "$OUT/apk/d8.log"; exit 1; }
# (d8.log: warnings about newer Kotlin metadata are harmless)

# 3. add dex, align, sign with a debug key kept outside the repo
(cd "$OUT/apk/dex" && "$JAVA_HOME/bin/jar" uf ../base.apk classes*.dex)
"$BT/zipalign" -f -p 4 "$OUT/apk/base.apk" "$OUT/apk/aligned.apk"
# signing key and its passphrase (kept as a secret, never in the repo):
#   KEYSTORE           default ~/.spielraum-signing/spielraum.p12 (alias "spielraum")
#   SPIELRAUM_KS_PASS  the passphrase; if not set, read from SPIELRAUM_KS_PASS_FILE
#                      (default ~/.spielraum-signing/passphrase.txt)
KS="${KEYSTORE:-$HOME/.spielraum-signing/spielraum.p12}"
if [ -z "${SPIELRAUM_KS_PASS:-}" ]; then
  PF="${SPIELRAUM_KS_PASS_FILE:-$HOME/.spielraum-signing/passphrase.txt}"
  [ -f "$PF" ] || { echo "Set SPIELRAUM_KS_PASS (or SPIELRAUM_KS_PASS_FILE) to the keystore passphrase." >&2; exit 1; }
  SPIELRAUM_KS_PASS="$(tr -d '\r\n' < "$PF")"
fi
export SPIELRAUM_KS_PASS
if [ ! -f "$KS" ]; then
  echo "No keystore at $KS. Updates of the installed app need the original key (see SETUP.md)." >&2
  echo "To create a NEW key (fresh installs only): KEYSTORE=... ./build.sh --new-key" >&2
  [ "${1:-}" = "--new-key" ] || exit 1
  mkdir -p "$(dirname "$KS")"
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storetype PKCS12 -storepass:env SPIELRAUM_KS_PASS -keypass:env SPIELRAUM_KS_PASS \
      -alias spielraum -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Spielraum" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-key-alias spielraum --ks-pass env:SPIELRAUM_KS_PASS --key-pass env:SPIELRAUM_KS_PASS \
    --out "$OUT/spielraum-$VERSION_NAME.apk" "$OUT/apk/aligned.apk"
"$BT/apksigner" verify "$OUT/spielraum-$VERSION_NAME.apk"
ls -la "$OUT/spielraum-$VERSION_NAME.apk"
