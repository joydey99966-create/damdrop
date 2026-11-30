# DamDrop

A universal price tracker for Android. Paste any product link, tap the price, get notified when it drops.

[![Android CI](https://github.com/joydey99966-create/damdrop/actions/workflows/android.yml/badge.svg)](https://github.com/joydey99966-create/damdrop/actions/workflows/android.yml)

## Status

**Phase 4 of 4 — v1 feature set complete.** The final real-world gate (24-hour tracking of three
real shops on a physical device) has not been run in the development sandbox; see
[AGENTS.md](AGENTS.md) for the honest verification record.

## Features

- **Paste link → tap price → confirm** in a WebView (works on any shop, including Daraz, Star Tech, Dazzle, Amazon). **Done**
- **Background checks every 15 minutes** via WorkManager, with per-product 15 min / 1 h / 6 h intervals. **Done**
- **Drop / rise / target alerts** with a 3% OR ৳50 threshold, toggleable per product. **Done**
- **1-year price chart** (zoomable, lowest/highest markers) + full history + summary cards. **Done**
- **Home-screen widget** (2x2 / 4x2), refreshed after every check. **Done**
- **JSON backup / import** via Storage Access Framework — Replace or Merge. **Done**
- **Multi-currency** (৳, $, ₹, €, £), no conversion. **Done**
- **Bangla + English**, switchable in Settings. **Done**
- **Light / dark / system theme** with teal accent. **Done**
- **Battery-optimization exemption request** from Settings. **Done**
- **Empty / error states** and honest "last checked" times. **Done**
- 24-hour real-shop field test. **Pending**

## Tech stack

Kotlin · Jetpack Compose · Material 3 · Room (SQLite) · WorkManager · WebView +
JavascriptInterface · Vico (charts) · `AppWidgetProvider` / RemoteViews · SharedPreferences ·
`org.json` backup · JUnit 4 · Detekt · GitHub Actions.

No Coil/Moshi/other image or serialization library is currently used — do not assume otherwise.

## How to build

Prerequisites: Android Studio, JDK 17+ (the project builds with the bundled JBR as well),
Android SDK 37 installed.

```bash
git clone https://github.com/joydey99966-create/damdrop.git
cd damdrop
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows PowerShell use `.\gradlew.bat` instead of `./gradlew`.

No API key, account, or internet service is needed to build or use the app.

Release signing instructions are in [RELEASE.md](RELEASE.md). Keystores and `local.properties`
are never committed.

## Privacy

**No account. No server. No ads. No analytics. All data stays on your phone.**

## License

MIT — see [LICENSE](LICENSE).
