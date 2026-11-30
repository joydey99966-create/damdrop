# AGENTS.md — DamDrop

Standing instructions for every agent working on this repo. **One step at a time;**
finish and test a phase, then stop and report. Ask before changing a locked
decision, adding a feature not in the prompt, or adding a dependency. If a rule
here conflicts with the user's latest message, the user wins — but say so.

## Project

**DamDrop** — universal Android price tracker. Paste any product link (Daraz,
Star Tech, Dazzle, Amazon, any shop), tap the price on the page, app re-checks
it in the background and notifies on change. Personal use. **No server, no
account, no ads, no analytics. All data stays on the phone.**

- **Package:** `com.damdrop.app` · **minSdk 26** · **targetSdk 35** · **compileSdk 37**
- **Kotlin + Jetpack Compose + Material 3** · **Room** (SQLite) · **WorkManager**
- Price capture: **WebView + JavascriptInterface** (tap-to-select)
- Phase-by-phase build (phase spec comes from the user; not stored in repo). **Currently: Phases 1–4 done (v1 complete); no further phase authorized.**

## Locked decisions — do not change without asking

| Item | Decision |
| --- | --- |
| Theme | Light + Dark, follows system. Accent teal. **Primary `#009688`, dark `#00796B`, on-primary white.** No gradients in icon/brand surfaces. |
| Language | Bangla + English, both, switchable in Settings (P4). Default: system language (Bangla if system is Bangla). |
| Icon | White wallet + thin down arrow on flat solid teal `#009688`. Adaptive icon (foreground + solid teal bg). |
| Products | Unlimited. |
| Check interval | WorkManager 15-min default (minimum). Per-product override 15 min / 1 hour / 6 hours (P2/P3). |
| Alerts | drop / rise / target, each toggleable per product. Default threshold: **drop 3% OR ৳50, whichever first**, user-changeable. |
| History | 1 year/product; keep every check; prune only data older than 1 year. |
| Currency | Multi-currency. Detect symbol from selected price (৳, $, ₹, €, £). Store currency with every point. **Never convert.** |
| Widget | Home-screen widget in v1: tracked products + current price + change arrow; tap → detail. (P4) |
| Backup | JSON export/import all products + full history via SAF. (P4) |

## Current state vs. not yet implemented (don't claim otherwise)

**Done (P1–P4 = v1):** project skeleton; teal light/dark theme; EN+BN strings; Room
`products` + `price_points` + `check_events` (v3); home list + search + sort + swipe-delete
+ empty state; add-product WebView tap-to-select + confirm + re-select; struck-through warning;
price parser; WorkManager 15-min periodic check + per-product interval; headless WebView check
with selector/XPath/text fallback + >50% re-verify + out-of-stock; drop/rise/target notifications;
battery exemption (Settings); "Check now" + honest last-checked; **Vico 3 chart** (zoom/scroll,
30d/3m/1y, min/max markers, current-price line, currency-change warning, thin-data note);
history list incl. status rows; lowest/highest/average cards; per-product alert settings
(drop/rise/target/threshold/interval) saving to Room; launcher icon. Unit tests: price parser,
AlertDecider, PriceStats, interval.

**Not yet (do NOT build unasked):** 24-hour real-shop test (needs real device + real products —
cannot be run in this sandbox); 1-year prune scheduling (`deleteOlderThan` query exists, not wired).
v1 feature set is otherwise complete. No widget/backup/settings work remains.

**Icon:** provided file `media-generation-damdrop-icon-final-bigger-0-75281c69-bd7d-49e6-ae21-fca4e700aa64.webp`
(at repo root) is copied to `app/src/main/res/drawable/ic_launcher_foreground.webp` and used as the
adaptive-icon **foreground**; `mipmap-anydpi-v26/ic_launcher*.xml` uses solid teal `#009688`
(`@color/ic_launcher_background`) background. (No `ic_launcher_foreground.xml` anymore.) Can't inspect
pixels — verify on-device launcher; if artwork already has a teal background it still composites fine.

## Architecture (actual)

MVVM; package `com.damdrop.app`. Keep this shape; match the existing naming.

```
MainActivity.kt, DamDropApp.kt
data/     Room @Entity/@Dao/AppDatabase, PriceParser, AlertDecider, PriceStats, CheckEvent
web/      injected JS (TAP_TO_SELECT_JS + READ_PRICE_FN_JS), JsBridge, Selection
worker/   PriceCheckWorker, WorkScheduler, PriceChecker, Notifications
ui/theme/ Material3 colorScheme + teal
ui/home/ ui/add/ ui/detail/ ui/settings/   Screen + ViewModel
ui/components/
ui/settings/  complete Settings (language/theme/defaults/battery/backup/about)
widget/       AppWidgetProvider + RemoteViews; refresh broadcast after each check
local.properties  git-ignored; release keystore path + passwords (see RELEASE.md)
```

Rules:
- **ViewModels hold state; screens are stateless composables** (state + callbacks in).
- **All DB access via DAOs/repositories, never from UI.** No direct Room in composables.
- **Room is the single source of truth**; list/detail/widget all read it.
- **Coroutines + Flow**; nothing blocking on main; **no `GlobalScope`.**
- One worker checks **all due products**, not one worker per product.
- Room versions: **v1→v2** (alert/check columns), **v2→v3** (`check_events`, rise default off). Never destructive-migrate.
- Vico **3.0.0** chart pinned to **Kotlin 2.3.10 + KSP 2.3.10** (Vico 3.2+ needs Kotlin 2.4, but KSP max here is 2.3.x). Don't bump Vico without upgrading KSP/Kotlin together.

## Build / test / run

```bash
./gradlew assembleDebug              # debug APK  (Windows PowerShell: .\gradlew.bat ...)
./gradlew installDebug               # install on device/emulator
./gradlew testDebugUnitTest          # JVM unit tests
./gradlew connectedDebugAndroidTest  # instrumented (device required)
```
Verified here: `assembleDebug` + `testDebugUnitTest`. `connectedDebugAndroidTest`
needs a device and androidTest sources.

**Windows env this machine:** `JAVA_HOME=C:\Program Files\Android\Android Studio\jbr`
(JDK 25), `ANDROID_HOME=C:\Users\joyde\AppData\Local\Android\Sdk`. Use `.\gradlew.bat`.
APK: `app\build\outputs\apk\debug\app-debug.apk`. CLI device test: `adb install -r <apk>`,
`adb shell am start -n com.damdrop.app/.MainActivity`, `adb shell uiautomator dump <file>`.
**Before claiming done:** `assembleDebug` + a real on-device check of the changed
flow. Green build alone isn't done. (Can't view images; use `uiautomator dump`.)

## Gradle gotchas (non-obvious; don't rediscover)

- **AGP 9.5.1 + built-in Kotlin.** Apply `com.android.application`,
  `org.jetbrains.kotlin.plugin.compose`, `com.google.devtools.ksp`. **Do NOT** apply
  `kotlin-android`. Gradle 9.6.0 needs **JDK 17+ (here JDK 25)**.
- **`gradle.properties` needs `android.useAndroidX=true`, `android.nonTransitiveRClass=true`,
  and `android.disallowKotlinSourceSets=false`** (AGP9 built-in Kotlin + KSP conflicts otherwise).
- No Material Components (`com.google.android.material`); **pure Compose.** XML base theme is
  `@android:style/Theme.Material.NoActionBar`, not `Theme.Material3.*`. Compose sets colors.
- Kotlin `org.jetbrains.kotlin.plugin.compose` **2.3.10**; KSP **2.3.10**; Room `2.7.2`
  (Room via **KSP**, generated at build). Compose BOM `2024.12.01`. Vico `3.0.0` (`compose-m3`).
- **`usesCleartextTraffic="true"`** in manifest (universal tracker; http + https links).
- **`androidResources { localeFilters += listOf("en","bn") }`** (AGP9; `defaultConfig.resourceConfigurations`
  is deprecated). Manifest `android:label`/`icon`/`roundIcon`.
- Vico 3.0.0 API: `lineSeries { series(x,y) }`, `LineCartesianLayer.Line(...)`, `Zoom` in
  `com.patrykandpatrick.vico.compose.cartesian`, `CartesianValueFormatter { ctx, value, axis -> ... }`.
- AGP9 DSL; **don't add `composeOptions`.** `nonTransitiveRClass` is a `gradle.properties` key.
- **Editing `AGENTS.md`/text on Windows: use UTF-8 without BOM.** Don't rewrite files with
  PowerShell `Get-Content|Set-Content` (mangles ৳/→/—); it can double-encode. Build files stay UTF-8.

## Strings — Bangla + English, always

- Every user-visible string in **`res/values/strings.xml` (EN) AND `res/values-bn/strings.xml` (BN)**,
  same change, **same key**, nothing in one language only. Verified parity.
- No hardcoded text in composables/notifications/widgets/errors. `stringResource()` / `getString()`.
- **Tap-to-select banner must contain Bangla `দামের ওপর ট্যাপ করুন`.**
- Stock-out Bangla `স্টক নেই`. Numbers formatted with user locale. **Currency symbol comes
  from detected price, never assume ৳.** Handle **Bangla digits ০-৯** in parsing.

## Price rules — the heart of the app (getting these wrong makes it useless)

1. **Never invent a price.** No readable price → record nothing, only failed status. Missing > wrong.
2. **Never use the struck-through (original) price.** `<del>/<s>/<strike>`, `line-through`, old-price
   classes. At selection, if the **tapped element contains** a struck-through price → **warn + don't
   save**. Only check self/subtree/ancestor-struck — **NOT siblings** (sibling struck original ≠ struck current).
3. **Re-verify suspicious reading:** new price differs **>50%** from previous → re-check once;
   alert only if second read agrees. (P2)
4. **Layout changed → fallback order:** (a) saved element **text pattern**, (b) **price-like element near
   product title**; else **failed — re-select price**, notify **ONCE** (no 15-min spam). (P2)
5. **Out of stock** (e.g. `স্টক নেই`): record out-of-stock, notify once, **never price 0.** (P2)
6. **Selectors over screenshots.** Store selector + XPath + element text + parsed price + currency.
7. **Currency symbols:** ৳, $, ₹, €, £ (+Tk/BDT→৳, USD, INR, EUR, GBP). **Thousands** `1,299`,
   `1,000,000`, Indian `1,00,000`, `1.299.000`; **decimal** `.`/`,`. Bangla digits. **Display as detected.**
8. **No hardcoded currency/assumption; nothing invented.**

## Background checks & battery (P2+, not yet wired)

- WorkManager `PeriodicWorkRequest`, 15-min, `NetworkType.CONNECTED`. **Honest "last checked"** time;
  **never pretend checks ran on time** under Doze/battery-optimization. Request exemption from Settings
  with explanation, never silently. Per-product override 15m/1h/6h. Notifications per event, grouped;
  **never notify when unchanged.** per-alert `NotificationChannel`. Notify failed re-select ONCE.

## Workflow / phases / test shops

1. One step at a time; stop and report at phase end. Don't start next phase unasked.
2. **End-of-phase report format:** what was built · exact commands/files to test · what's still missing ·
   any decision needed. Note **what was verified vs. not** (incl. real-shop testing).
3. **Don't add:** server, account/login, analytics, ads, cross-shop comparison, coupons, social sharing
   (unless explicitly asked). No feature outside the prompt.
4. **Price-related changes need test shops: one real product each from Daraz, Star Tech, Dazzle.**
   Works on one shop ≠ works everywhere — say so. (Real-site check needs network + on-device; flag if untested.)
5. **Testing truth:** `A check counts only if it could have shown the claim was wrong.` Fix a wrong test
   openly; don't fake pass. **Never claim run/checked something you didn't run.**

## Code style

- Kotlin official style; 4-space indent; ~120 cols. Verbs for functions (`checkPrice`, `parsePrice`).
- No hardcoded user-visible strings. No magic numbers → `Constants.kt`/config (P2 adds; **not present yet**).
- No dead code / commented-out blocks; no leftover TODO without a dated note. Fix deprecations you introduce.
- Small, single-purpose functions; comments explain **why**, not what. **Add no dependency without saying why.**
- Fix every deprecation warning you introduce (e.g. use `Icons.AutoMirrored.*`).

## Git & secrets

- Git repo on `master`. Commit per logical change, imperative English message
  (`Add tap-to-select price in WebView`, not `added stuff`). Never force-push; never rewrite `master` history.
- `.gitignore` excludes `build/`, `.gradle/`, `local.properties`, keystores, `*.apk`, `.kotlin/`, IDE files.
- **Never commit secrets** (keys/tokens/passwords). Keys → `local.properties` (git-ignored), read via `BuildConfig`. Never print secrets.
