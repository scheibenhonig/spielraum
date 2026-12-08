# Picking up Spielraum on another computer

Everything needed is in this folder; only the toolchain is downloaded separately (it is large and
freely available). No Gradle, no Android Studio, no AndroidX: `build.sh` calls the SDK tools and
`kotlinc` directly.

## Contents

| Path | What |
|---|---|
| `src/app/spielraum/core/` | pure Kotlin logic (importers, recurring detection, forecast, budgets, …), tested on the JVM |
| `src/app/spielraum/app/` | Android UI (built in code), SQLite store, log, profiles |
| `res/`, `AndroidManifest.xml` | resources (icon, themes) and manifest |
| `test/CoreTest.kt`, `test.sh` | JVM tests of the core (`./test.sh`) |
| `build.sh` | builds and signs the APK |
| `release/spielraum-1.6.apk` | the latest built APK (version 1.6, code 16) |
| `README.md` | features and how the app works |
| `PLAN.md` | collected feedback and the status per version |

## Signing key (not included)

The APK is signed with the keystore `spielraum.p12` (PKCS12, alias `spielraum`), protected by a
passphrase. Both are kept separately as secrets (not in this repository). **Updates must be signed with
this key**: otherwise Android refuses to install the update, and the app (with its data) would have
to be uninstalled first. Certificate SHA-256:
`DD:17:66:D9:DF:BD:E3:C8:14:84:6C:A0:6F:BD:BD:F7:53:08:DD:93:19:24:3A:F0:3A:D1:39:D6:2D:77:E1:D4`

`build.sh` looks for the keystore at `~/.spielraum-signing/spielraum.p12` (or `KEYSTORE=…`) and the
passphrase in `SPIELRAUM_KS_PASS`, else in the file `~/.spielraum-signing/passphrase.txt` (or
`SPIELRAUM_KS_PASS_FILE=…`). Without a keystore it stops; `./build.sh --new-key` makes a new key, which
only suits a fresh install.

## Toolchain (versions used)

| Tool | Version | Where to get it |
|---|---|---|
| JDK | 17 (Temurin 17.0.20.1+1) | https://adoptium.net (any JDK 17 works) |
| Kotlin compiler | 2.2.20 (`kotlinc`) | https://github.com/JetBrains/kotlin/releases/tag/v2.2.20 → `kotlin-compiler-2.2.20.zip` |
| Android SDK | `platforms;android-34`, `build-tools;34.0.0` | Android command-line tools (https://developer.android.com/studio#command-line-tools-only), then `sdkmanager "platforms;android-34" "build-tools;34.0.0"` |
| 7-Zip (optional) | any | only for the test that checks backups open in 7-Zip |

## Setup

```bash
# 1. signing key and passphrase (not part of this repository)
mkdir -p ~/.spielraum-signing && chmod 700 ~/.spielraum-signing
cp /path/to/spielraum.p12 ~/.spielraum-signing/
export SPIELRAUM_KS_PASS='…'     # or put it into ~/.spielraum-signing/passphrase.txt (chmod 600)

# 2. point the scripts at the toolchain
export ANDROID_SDK=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-17
export KOTLIN_HOME=/path/to/kotlinc

# 3. test and build (output in ./build unless OUT=… is set)
./test.sh      # "all core tests OK"
./build.sh     # → build/spielraum-<version>.apk
```

Before building a new version, raise `VERSION_CODE` / `VERSION_NAME` in `build.sh` (an update needs a
higher version code). Install on the phone by opening the APK there (or `adb install -r`).

Notes:
- `d8` prints warnings about newer Kotlin metadata ("Should never be called"); they are harmless.
- The app's data lives only on the phone (`/data/data/app.spielraum/`). To move it, use the app's
  ⋮ → Back up data (password-protected ZIP in Download/Spielraum) and ⋮ → Restore backup.
- The demo profile (⋮ → Profiles) holds the same data as the tests; a problem seen there can be
  reproduced from the demo date in the log.
