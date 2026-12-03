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
- Fake-discount detector + deal score from the product own history (no AI model, no network). **In progress**
- Sale calendar with countdown card + reminders (Daraz 9.9 / 10.10 / 11.11 / 12.12, Pohela Boishakh, Black Friday, Eid). **In progress**
- Biggest drop today card, stats dashboard, buy list with honest totals. **In progress**
- Auto cross-shop search (Daraz / Star Tech / Dazzle) - only confident matches, never a guess. **In progress**
- Coupons from a local file the user provides - never downloaded, never invented. **In progress**
- Wishlist, notes and reminders on products. **In progress**
- 24-hour real-shop field test (see checklist below). **Pending**

## v1.1 engine (in progress)

The v1.1 engine lives on branch `engine/damdrop-2026-12-03` (commit ed1cdd1 on top of main f6f4084). The pure-logic contracts - fake-discount detector, deal score, sale calendar, biggest drop, stats, buy-list totals, cross-shop matching, coupons, URL normalizer - and the full unit-test suite are in place. See [docs/VERIFICATION.md](docs/VERIFICATION.md) for the test record and patch specs, [docs/UI-RECOVERY-NOTES.md](docs/UI-RECOVERY-NOTES.md) for the UI recovery notes, and [LIBRARIES.md](LIBRARIES.md) for the library list. Room v4, the data-layer wiring and the UI land in Phases B and C.

## 24-hour real-shop field test (pending)

Run on Daraz, Star Tech and Dazzle for 24 hours and check:

- [ ] Every 15-minute check runs for 24 h (check last-checked times; no long gaps beyond Doze).
- [ ] Recorded prices match the shop pages when spot-checked by hand.
- [ ] Alerts fire only on real changes (no alert when the price is unchanged; no alert on a suspicious read over 50 percent until re-verified).
- [ ] Home widget updates after checks; tapping a widget row opens the right product.
- [ ] Backup export, delete app data, import restores products, history, buy-list flags, notes, coupons and the blocklist.
- [ ] Struck-through trap test on a real Daraz page: tap a struck-through original price, a warning appears, nothing is saved.
- [ ] Fake-discount verdict and deal score look sane on the three real products; the sale-calendar countdown shows the next real sale.
- [ ] Biggest-drop card, stats dashboard and buy-list totals match the numbers in the app own history.

Record the results (shop, product, verdict, score, any failure) in docs/VERIFICATION.md.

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

Run the tests:

```bash
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
./gradlew detekt
```

On Windows PowerShell use `.\gradlew.bat` instead of `./gradlew`.

No API key, account, or internet service is needed to build or use the app.

Release signing instructions are in [RELEASE.md](RELEASE.md). Keystores and `local.properties`
are never committed.

## Privacy

**No account. No server. No ads. No analytics. All data stays on your phone.**

## License

MIT — see [LICENSE](LICENSE).
