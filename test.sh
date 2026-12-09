#!/usr/bin/env bash
# JVM tests of the pure Kotlin core (src/app/spielraum/core). Needs KOTLIN_HOME and JAVA_HOME.
#   OUT  build folder (default: ./build, ignored by git)
set -euo pipefail
cd "$(dirname "$0")"
KOTLIN_HOME="${KOTLIN_HOME:?set KOTLIN_HOME to the kotlinc folder}"
export JAVA_HOME="${JAVA_HOME:?set JAVA_HOME to a JDK 17}"
DEF_OUT="$PWD/build"
OUT="${OUT:-$DEF_OUT}/test"
mkdir -p "$OUT"
"$KOTLIN_HOME/bin/kotlinc" -nowarn -jvm-target 17 -d "$OUT/test.jar" src/app/spielraum/core/*.kt test/CoreTest.kt
"$JAVA_HOME/bin/java" -cp "$OUT/test.jar:$KOTLIN_HOME/lib/kotlin-stdlib.jar" CoreTestKt "$OUT"
# the AES zip must open in 7-Zip
if command -v 7z >/dev/null; then
  rm -rf "$OUT/7z" && 7z x -y -ptest123 -o"$OUT/7z" "$OUT/aes.zip" >/dev/null
  cmp "$OUT/7z/spielraum.db" "$OUT/payload.bin" && echo "7-Zip opens the AES zip: OK"
fi
# every text of the app has a German version
python3 tools/i18n-check.py
