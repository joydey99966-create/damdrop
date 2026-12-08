# DamDrop UI build — recovery notes (3 Dec 2026, ~04:56 UTC)

The UI subagent's work directory `damdrop-app/` was deleted mid-task by
another process (the whole directory vanished at ~04:56 UTC; a concurrent
agent had also been writing the same files). This note records what was
done, what was learned about the real repo, and what remains, so the work
can be redone quickly once the project is restored (e.g. re-cloned from git).

## What happened (timeline)

- The task assumed `damdrop-app/` existed with Gradle/data/price-engine
  contracts (ProductRepository, Prefs Flows, PriceExtractor, calculators…).
  It did NOT exist at task start; the subagent created the directory.
- While working, a concurrent agent was writing the SAME paths: it
  overwrote the subagent's `ui/theme/Color.kt`, `Theme.kt`,
  `MainActivity.kt`, `DamDropApp.kt` with shorter v1 versions, and created
  then deleted `util/MoneyFormatter.kt`, `DateUtils.kt`,
  `UrlNormalizer.kt`, `ClipboardHelper.kt`.
- At ~04:56 UTC the entire `damdrop-app/` directory disappeared.
  `/tmp/damdrop-audit` (a git checkout of the v1 repo) and
  `/tmp/damdrop-mine/data` exist but were NOT touched (security notice:
  do not run/copy from that checkout). Nothing was restored from them.

## Real repo state (read in full before the deletion)

- v1 (Phases 1–4) complete, teal theme, Room v3. `AGENTS.md` in the repo
  root says "no further phase authorized" and locks teal primary
  `#009688` + "don't add cross-shop / coupons / social sharing unless
  explicitly asked". The parent task (user's latest instruction: vibrant
  theme picked 2 Dec, features 01–10 confirmed one by one) explicitly asks
  for exactly those — per the repo AGENTS.md itself ("user wins — but say
  so"), the parent task wins; the conflict must be flagged in the report.
- Real contracts (NOT the parent task's assumed ones):
  - `Prefs` is an `object` with static SharedPreferences funs taking
    `Context` (`language()`, `theme()`, `defaultInterval()`,
    `defaultThresholdPercent/Absolute()`). No Flows, no
    `alertsEnabled/clipboardEnabled/lastOfferedUrl/onboardingDone`.
  - No `ProductRepository` — ViewModels are `AndroidViewModel`s using
    `AppDatabase.getInstance(app)` DAOs directly.
  - `Product` (Room): url, shopDomain, name, imageUrl, selectedPriceText,
    selector, xpath, elementTextFallback, currentPrice, currency,
    createdAt, lastCheckedAt, intervalMinutes, lastCheckStatus,
    consecutiveFailedChecks, reselectNotified, lastCheckedStatusMessage,
    alertDropEnabled, alertRiseEnabled (default OFF), alertTargetEnabled,
    targetPrice, targetNotified, thresholdPercent, thresholdAbsolute.
    No status/wishlist/isBuyList/note/reminder/paused/priceAtAdd/fake/deal
    fields; no `shop` field (only `shopDomain`).
  - `PriceChecker` is an `object` in `worker/`: `checkProduct(context,
    productId): CheckResult(productId, outcome)` with
    `CheckOutcome.OK/OUT_OF_STOCK/FAILED`. `WorkScheduler` only has
    `schedule(context)`. No `PriceExtractor`, no calculators, no
    `MoneyFormatter/DateUtils/UrlNormalizer/ClipboardHelper` (`util/` empty).
  - No Coil dependency (no image loader); Vico **3.0.0** pinned
    (Kotlin 2.3.10 + KSP 2.3.10); navigation-compose 2.8.4; Room 2.7.2.
  - Routes in `MainActivity`: `home`, `add`, `reselect/{id}`,
    `product/{id}`, `settings`. Notification deep link uses
    `Constants.EXTRA_PRODUCT_ID` (`com.damdrop.app.EXTRA_PRODUCT_ID`).
  - `CheckEvent` has only id/productId/type/recordedAt (no prices).
  - `BackupRepository` is an object: `exportJson(context): String`,
    `import(context, uri, ImportMode): ImportResult`; `ImportMode`
    REPLACE/MERGE. Strings EN+BN: 126 keys each, in parity.
  - Widget: `DamDropWidgetProvider` (RemoteViews, `widget.xml` /
    `widget_row.xml`, colors in `res/values/colors.xml` +
    `values-night/colors.xml`); `ic_notification.xml` exists (crude wallet).

## Data-layer additions the subagent made (lost — re-apply on restore)

All followed existing repo conventions (defaults keep old code working):

- `Constants.kt`: `STATUS_TRACKING/STATUS_WISHLIST`,
  `REMINDER/SALE/DIGEST_CHANNEL_ID`, `EXTRA_PRODUCT_ID_SHORT =
  "product_id"`, `REMINDER_WORK_PREFIX`, `SALE_REMINDER_WORK_NAME`,
  `DIGEST_WORK_NAME`, `REMINDER_WORK_PRODUCT_ID/NOTE`, PREF keys
  `PREF_CLIPBOARD_ENABLED`, `PREF_LAST_OFFERED_URL`,
  `PREF_ONBOARDING_DONE`, `PREF_SALE_REMINDERS`, `PREF_WEEKLY_DIGEST`,
  `PREF_BATTERY_EXEMPTION_ASKED`, `PREF_ALERTS_ENABLED`.
- `Prefs.kt`: `clipboardEnabled` (default true), `lastOfferedUrl`,
  `onboardingDone` (false), `saleRemindersEnabled` (true),
  `weeklyDigestEnabled` (true), `batteryExemptionAsked` (false),
  `alertsEnabled` (true) + setters, same static style.
- `Product.kt`: new fields with defaults — `status` (default
  `STATUS_TRACKING`), `isBuyList`, `note`, `reminderAt`, `paused`,
  `priceAtAdd`, `originalShownPrice`, `fakeVerdict`, `fakeBaseline`,
  `fakeRealDiscount`, `dealScore`, `dealBand`, `dealComputedAt`,
  `lastCrossShopSearchAt`.
- `ProductDao.kt`: `observeTracking()`, `observeWishlist()`,
  `observeBuyList()`, `getTrackedShops()`, `getByUrl(url)`.
- New files `data/Offer.kt` (Offer + OfferDao, `source` manual/auto),
  `data/SaleEvent.kt` (SaleEvent + SaleEventDao),
  `data/Coupon.kt` (Coupon PK (shop, code) + BlockedCoupon + CouponDao).
- `AppDatabase.kt`: version **4**, new entities + DAOs,
  `MIGRATION_3_4` (ALTER TABLE products × 14 columns; CREATE TABLE
  offers / sale_events / coupons / blocked_coupon_codes), `restoreBackup`
  kept + new `restoreBackupFull(...)` transaction.
- `BackupRepository.kt`: export/import extended to offers, sale events,
  coupons, blocked codes (optional arrays — old backups still import);
  product JSON/parse extended with the new fields; added
  `exportCsv(context)` (UTF-8 BOM, one row per product).
- `PriceChecker.checkAllDue`: now skips WISHLIST and paused products.

## UI files the subagent wrote (lost — rewrite on restore)

- `ui/theme/Type.kt` (DamDropTypography: displaySmall 36 bold,
  headlineLarge 32 bold, titleLarge 22 bold, titleMedium 16 medium,
  bodySmall 12, labelLarge 14 medium), `ui/theme/Color.kt` + `Theme.kt`
  (vibrant v2 exact palette + `DamDropColors` semantic colors via
  `LocalDamDropColors` + `MaterialTheme.damDropColors`), `DamDropApp.kt`
  (accessor version — superseded: real `DamDropApp` only schedules work;
  keep the real one, do NOT replace it).
- `ui/components/DamDropTopBar.kt`, `EmptyState.kt`,
  `SectionHeader.kt`, `ProductCard.kt` (no Coil — wallet placeholder /
  shop initial; drop badge, fake chip, deal-score chip, note/bell icons,
  pause switch, overflow menu). NOTE: the first ProductCard draft
  referenced fictional Product fields — rewrite against the real Product
  + the new columns above.
- `MainActivity.kt` draft (routes per parent task + locale via
  `attachBaseContext`) — superseded by the real MainActivity; on restore,
  EXTEND the real one instead of replacing it (keep its notification
  permission request, theme-override state, `Prefs`-based locale).

## Still to build (not started when the directory vanished)

- `util/`: MoneyFormatter, DateUtils, UrlNormalizer, ClipboardHelper,
  FakeDiscountDetector, DealScoreCalculator, StatsCalculator,
  BiggestDropCalculator, SaleCalendar, CrossShopMatcher, CouponImporter,
  DealCardRenderer (1080×1080 Canvas, light theme, no Play Store link),
  ShareHelper (FileProvider; needs `res/xml/file_paths.xml` + manifest
  provider entry).
- `web/PriceDetectJs.kt`: 3-layer auto-detect JS (JSON-LD → meta →
  heuristic scan with struck-through/EMI/range exclusions) + Kotlin
  parser; Add screen confirm bar. Deviation to report: background
  re-checks correctly keep using the saved selector/XPath/text fallback
  (PriceChecker), NOT the auto-detector — detection is for first-time add.
- Workers: `ReminderWorker` + `SaleReminderWorker` +
  `WeeklyDigestWorker`, `WorkScheduler.scheduleReminder/cancelReminder/
  runCheckNow`, `Notifications` reminder/sale/digest channels +
  `notifyReminder` (+ respect `alertsEnabled` master switch in `canPost`).
- Theme: apply vibrant v2 to `Color.kt/Theme.kt/Type.kt`, keep
  `DamDropTheme(darkTheme: Boolean)` signature; replace hardcoded
  `TealPrimary` / `Color(0xFF2E7D32)` / `Color(0xFFC62828)` in
  `PriceChart.kt` / `ProductDetailScreen.kt` / `HomeScreen.kt` with
  theme + semantic colors.
- Screens: rewrite/extend Home (hero, sale countdown, biggest-drop card,
  buy-list summary, coupons card, clipboard banner, shop chips, tabs,
  sort Name/Today's drop, Snackbar+Undo delete), Add (auto-detect confirm
  bar, Paste chip, save-as-wishlist, `initialUrl`), Detail (fake-discount
  + deal-score cards, notes/reminders, cross-shop panel, coupons ≤3,
  buy-list toggle, share deal card, wishlist mode, 7-day chart range),
  Settings (alerts master, sale reminders, digest, clipboard, CSV export,
  coupons import, blocked codes, remove-all-coupons, sale calendar link).
  New: Stats, BuyList, Coupons, Alerts (derive drop/rise/target events
  from PricePoints — CheckEvent carries no prices), SaleEvents,
  Onboarding, CrossShop + ViewModels (AndroidViewModel + DAOs, repo style).
- `MainActivity`: parent-task routes (`home`, `add?url={url}`,
  `detail/{productId}`, `settings`, `stats`, `buylist`, `coupons`,
  `coupons/{shop}`, `alerts`, `sale_events`, `onboarding`,
  `cross_shop/{productId}`) + keep aliases `product/{id}`, `add`,
  `reselect/{id}`; ACTION_SEND text/plain → add; notification extras
  `product_id` AND `Constants.EXTRA_PRODUCT_ID`; onboarding gate.
- Manifest: ACTION_SEND intent-filter + FileProvider. Widget: filter
  TRACKING only, cap 4 rows; widget colors → vibrant purple header.
  `ic_notification.xml`: cleaner wallet vector.
- Strings: ~200 new keys EN+BN (same keys, incl. the notification keys
  listed in the parent task) — extend, never overwrite, the existing 126.
- Verify by script (string parity, R.string usage, routes, no hardcoded
  colors in `ui/` outside theme files, no gradients). No build/compile
  (no Android SDK in this sandbox).

## Recommendation to the parent

1. Restore `damdrop-app/` from git before re-assigning (do NOT copy
   `/tmp/damdrop-audit` — it failed an execution-risk check).
2. Assign the UI work to ONE agent only — the parallel writers
   overwrote each other's files and the directory was then deleted.
3. Re-apply the data-layer additions listed above first (they are the
   foundation the UI compiles against), then the UI files.
