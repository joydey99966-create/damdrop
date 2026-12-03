# DamDrop v1.1 — Verification record (tests agent, 3 Dec 2026)

What was verified, what was fixed, and what is still open. Nothing here claims
a build ran: **no Gradle build was possible on the build machine** (no JDK, no
Android SDK). See §5.

## 1. Unit tests written (all fresh, JUnit 4, synthetic data, no network)

Location: `app/src/test/java/com/damdrop/app/` (86 tests) +
`app/src/androidTest/java/com/damdrop/app/MigrationTest.kt` (1 instrumented test).

| File | Tests | Cases covered |
|---|---|---|
| `FakeDiscountDetectorTest.kt` | 6 | A genuine sale → NONE, 15.6%; B raise-then-cut → CONFIRMED_FAKE, 0%; C unverified original 76,999 → SUSPECTED; C2 original actually seen → not unverified; D 3 days → NOT_ENOUGH_DATA; E flat, no sale → NONE |
| `DealScoreCalculatorTest.kt` | 5 | E at 30-day low, below avg, falling → 84 BEST; F at high, above avg, rising → 0 DONT_BUY; G E + CONFIRMED_FAKE → capped 30; G2 E + SUSPECTED → capped 55 WAIT; H 3 days → NO_DATA, score −1 |
| `SaleCalendarTest.kt` | 9 | (a) 3 days away; (b) today = 0; (c) passed yesterday → 364, never negative; nearest-of-several; disabled skipped; (d) Black Friday 2026 = 27 Nov, 2027 = 26 Nov; (e) 29 Feb no crash; passed fixed-year Eid → no occurrence; default events contain Daraz 9.9/10.10/11.11/12.12, Pohela Boishakh, Black Friday, Eid 2026 + 2027 |
| `BiggestDropCalculatorTest.kt` | 7 | (a) A −12% vs B −5% → A; (b) C not checked today → excluded; (c) D added today 30,000→27,000 → 10%; (d) nothing dropped → null/empty; (e) tie % → larger ৳ wins; (f) rise → excluded; 3-arg weekly overload attaches product names |
| `StatsCalculatorTest.kt` | 8 | (a) two drops → saved 4,000, avg 15%; (b) rose product → 0, excluded from avg; (c) 1-point product excluded everywhere; (d) best deal = biggest % not biggest ৳; (e) no products → empty/zeros, no crash; (f) two currencies separate; (g) wishlist excluded; checked-today counts only today's points |
| `BuyListCalculatorTest.kt` | 5 | (a) now 31,000 / before 35,000 / saved 4,000; (b) rose → saved −1,000; (c) 1-point → before = current, saved 0; (d) two currencies separate; wishlist-flagged never counted |
| `CrossShopMatcherTest.kt` | 9 | (a) "Redmi Note 14 Pro 5G 8/128GB" vs "Xiaomi Redmi Note 14 Pro 5G (8GB, 128GB)" → MATCH STRONG; reverse brand spelling → MATCH; (b) 8/256GB → no; (c) Note 13 → no; (d) ৳89,990 (>200%) → no; (e) $ vs ৳ → no; one-sided variant ≥0.90 matches, <0.90 does not; (f) jaroWinkler identical = 1.0, unrelated < 0.5 |
| `CouponImporterTest.kt` | 9 | (a) valid Daraz code shows; (b) expired yesterday hidden; (c) untracked shop hidden + counted; (d) no-code / no-shop entries skipped, nothing invented; (e) duplicate shop+code keeps later expiry; (f) broken file throws, old coupons untouched; blocked counted; no-expiry = still running |
| `PriceParserContractTest.kt` | 6 | "৳26,990" → 26990 ৳; "Tk 1,250.50" → 1250.50 ৳; "$45.99" → 45.99 $; "৳২৬,৯৯০" → 26990; "Price: 15,400" → 15400, no currency; garbage → null |
| `UrlNormalizerTest.kt` | 6 | Strips utm_*/fbclid/gclid/msclkid/mc_cid/mc_eid + fragment; keeps other params in order; only-tracking → clean base; trims; empty stays empty |
| `AlertDeciderContractTest.kt` | 10 | Drop 10% @3% → Drop; 1% + ৳20 below both → None; ৳50 absolute meets threshold; rise disabled → None; rise enabled → Rise; target reached → TargetReached; first-ever check reaching target → TargetReached; >50% change → SuspiciousChange (both directions); target already notified → None; unchanged → None |
| `PriceStatsContractTest.kt` | 4 | Low/high/average correct; empty → nulls; mixed currencies flagged; average over all points |
| `MigrationDefinitionTest.kt` | 2 | `@Database` version is 4; `MIGRATION_3_4` runs 3 → 4 |
| `MigrationTest.kt` (androidTest) | 1 | Builds a v3 DB by hand, migrates to v4, asserts 13 new columns exist with defaults and the old product + price point survive |

**How the expected numbers were checked without a build:** the two
hardest computations were re-implemented independently in Python and matched:
Jaro-Winkler similarity for every cross-shop case (case (a) = 1.0 after
canonical-token folding, 0.71 on the raw 50/50 blend — which is why the
sibling formula was fixed, see §3) and the deal-score totals (E = 84,
F = 0). Sale-calendar dates were checked against a real calendar
(Black Friday 2026 = 27 Nov, 2027 = 26 Nov; Dec 3 → Dec 2 next year = 364 days).

**Tests that need the base tree to compile:** every test that constructs a
`Product`, `PricePoint`, or touches `PriceParser` / `PriceStatsCalculator` /
`AlertDecider` / `AppDatabase` (Stats, BuyList, BiggestDrop, PriceParser,
PriceStats, AlertDeciderContract, MigrationDefinition, MigrationTest) depends
on the data-layer agent placing the v1 base files + the patches in §4. The
pure-logic tests (FakeDiscount, DealScore, SaleCalendar, CrossShop, Coupon,
UrlNormalizer) depend only on the files in this tree.

## 2. Consistency verification (grep + careful reading, no build)

Checked against the v1 reference tree, then re-checked against this tree
where files exist here.

| # | Check | Result |
|---|---|---|
| (a) | Every `R.string.*` in Kotlin exists in both `strings.xml` and `strings.xml` (bn) | **v1 base: PASS** — 117 keys used, 126 defined in each file, 0 missing either way, identical sets. **This tree: OPEN** — 24 keys used, **23 missing** from the v1 strings (all new notification keys, listed in §4.7); there is no `res/` directory in this tree yet |
| (b) | Every navigation route referenced is defined in the NavHost | **v1 base: PASS** — 5 routes (`home`, `add`, `reselect/{id}`, `product/{id}`, `settings`), 6 `navigate()` call sites, all resolve. **This tree: OPEN** — no `MainActivity` yet |
| (c) | Every Activity/Receiver/Provider in the manifest has a matching class | **v1 base: PASS** — `.MainActivity`, `.DamDropApp`, `.widget.DamDropWidgetProvider` all exist. **This tree: OPEN** — no manifest yet |
| (d) | FileProvider authority matches share-intent code | **N/A** — no FileProvider and no share intents exist anywhere yet. Feature 02 (shareable deal card) will need one; that is an open item, not a mismatch |
| (e) | No hardcoded hex color literals in `ui/` Kotlin except `ui/theme/*` | **PASS** — 0 in v1 `ui/` Kotlin outside theme (only a comment in `Theme.kt`). This tree: 0 in `ui/` (no `ui/` here yet); `web/TapToSelectJs.kt` has CSS hex `#06A59D` / `#B3261E` — WebView CSS, outside the rule's scope, and `#06A59D` is the v2 teal |
| (f) | No "gradient" in layout/drawable/Kotlin (except launcher icon source) | **PASS** — 0 matches in code; the only hit in v1 is a comment saying "no gradients" |
| (g) | No TODO/FIXME in user-facing flows | **PASS** — 0 word-boundary matches (earlier substring hits were `toDoubleOrNull`) |
| (h) | Every import refers to a class that exists in the project | **v1 base: PASS** — all `com.damdrop.app.*` imports resolve (`BuildConfig` generated, `formatAmount`, `TealPrimary`, `DamDropApp` all verified). **This tree: OPEN** — imports reference base classes not yet placed here (`Product`, `ProductRepository`, `ServiceAccess`, `Prefs`, `Constants`, `SaleEvent`, `Coupon`, `CheckEvent`, `PricePoint`, `AppDatabase`, `R`, …); the files themselves are consistent, the base is missing |
| (i) | Room entities' fields match DAO queries | **v1 base: PASS** — all queries are `SELECT *` or use existing columns (`id`, `productId`, `recordedAt`, `createdAt`). **This tree: OPEN** — no entities/DAOs yet |

## 3. Fixes made in this tree (by the tests agent)

1. **`app/src/main/java/com/damdrop/app/data/CouponImporter.kt` — restored the contract version.**
   The data-layer agent's version used `org.json` (unusable in JVM unit tests —
   `android.jar` stubs throw), counted hidden-no-shop coupons inside `imported`
   (the five summary buckets must be disjoint), and stored the shop lowercased
   as the display value. The restored version uses a small hand-written JSON
   reader (testable on the JVM), returns only visible coupons, keeps the
   shop/code as written, and dedupes by shop+code keeping the later expiry.
   Also fixed an operator-precedence hazard in the dedupe comparison.
2. **`app/src/main/java/com/damdrop/app/data/CrossShopMatcher.kt` — similarity fix + brand-alias fix (merged, sibling API kept).**
   The 50/50 token-overlap + Jaro-Winkler blend scored the contract's
   must-match case (a) at **0.71** and rejected it. Similarity is now
   `max(blend, canonical-token F1)`, where canonical tokens fold brand aliases
   and variant spellings ("8/128GB" ≡ "8GB, 128GB"); case (a) now scores 1.0.
   The brand check now accepts the Xiaomi/Redmi/Mi alias group, so a tracked
   "Xiaomi Redmi …" matches a candidate "Redmi …" (previously rejected).
   Verified numerically for all six contract cases before applying.
3. **`app/src/main/java/com/damdrop/app/data/DealScoreCalculator.kt` — `Band` is now a nested enum.**
   Was top-level `DealBand`; `PriceCheckWorker` uses `DealScoreCalculator.Band.NO_DATA`.
   The test was updated to import the nested enum.
4. **`app/src/main/java/com/damdrop/app/data/BiggestDropCalculator.kt` — 3-arg `rankToday` overload + `ProductDrop.name`.**
   `WeeklyDigestWorker` calls `rankToday(pointsByProduct, products, weekStart)`
   and reads `drops.first().name`. The overload reuses the 2-arg ranking and
   attaches names. A test covers it.
5. **New contract implementations** (nothing with these names existed in the
   tree): `FakeDiscountDetector.kt`, `DealScoreCalculator.kt`,
   `BiggestDropCalculator.kt`, `StatsCalculator.kt`, `BuyListTotals.kt`,
   `data/UrlNormalizer.kt`, `CouponImporter.kt` (see fix 1). `SaleCalendar.kt`
   is the data-layer agent's version, kept as-is; the test was rewritten to its API.
6. **`app/src/androidTest/.../MigrationTest.kt`** — extended from the 5 columns
   in the brief to all 13 v4 columns the price-check pipeline writes (see §4.3).

## 4. Required source changes NOT applied (base tree missing — patch specs for the owning agents)

These cannot be applied here because the files do not exist in this tree yet.
Each spec is exact; apply it, then run `./gradlew testDebugUnitTest`.

### 4.1 `Product` — new fields (data-layer agent)

Add to the `Product` entity (all with defaults so old constructors keep working):

```kotlin
val status: String = Constants.STATUS_TRACKING,   // "TRACKING" | "WISHLIST"
val isBuyList: Boolean = false,
val note: String? = null,
val reminderAt: Long? = null,
val lastCrossShopSearchAt: Long? = null,
val paused: Boolean = false,
val originalShownPrice: Double? = null,          // shop's struck-through price, if detected
val fakeVerdict: String? = null,                 // FakeDiscountVerdict name
val fakeBaseline: Double? = null,
val fakeRealDiscount: Double? = null,
val dealScore: Int? = null,
val dealBand: String? = null,                    // DealScoreCalculator.Band name
val dealComputedAt: Long? = null,
```

Provenance: `status` / `isBuyList` / `note` / `reminderAt` /
`lastCrossShopSearchAt` are required by the brief + features 05/06/08/09;
`paused`, `originalShownPrice`, `fakeVerdict`, `fakeBaseline`,
`fakeRealDiscount`, `dealScore`, `dealBand`, `dealComputedAt` are written by
`PriceCheckWorker.runCheckPipeline`. `priceAtAdd` appeared in an earlier draft
of the data agent's `Product` but is referenced by no in-tree consumer
(stats and buy-list totals use the first price point) — confirm with the data
agent whether to keep it; if kept, it needs a migration column too.

### 4.2 `Constants` — new values (data-layer agent)

```kotlin
const val STATUS_TRACKING = "TRACKING"
const val STATUS_WISHLIST = "WISHLIST"
const val HISTORY_RETENTION_DAYS = 365L
const val FAILED_CHECK_NOTIFY_AFTER = 3
```

Note: v1 had `PRICE_HISTORY_RETENTION_MS` and `RESELECT_NOTIFY_AFTER_FAILURES = 3`;
the worker uses the new names above. Keep exactly one name for each — delete
the old one or alias it, do not leave both.

### 4.3 `AppDatabase` — version 4 + `MIGRATION_3_4` (data-layer agent)

```kotlin
@Database(entities = [Product::class, PricePoint::class, CheckEvent::class], version = 4, exportSchema = false)
```

```kotlin
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        fun add(col: String, decl: String) = db.execSQL("ALTER TABLE products ADD COLUMN $col $decl")
        add("status", "TEXT NOT NULL DEFAULT 'TRACKING'")
        add("isBuyList", "INTEGER NOT NULL DEFAULT 0")
        add("note", "TEXT")
        add("reminderAt", "INTEGER")
        add("lastCrossShopSearchAt", "INTEGER")
        add("paused", "INTEGER NOT NULL DEFAULT 0")
        add("originalShownPrice", "REAL")
        add("fakeVerdict", "TEXT")
        add("fakeBaseline", "REAL")
        add("fakeRealDiscount", "REAL")
        add("dealScore", "INTEGER")
        add("dealBand", "TEXT")
        add("dealComputedAt", "INTEGER")
    }
}
```

Register it in `getInstance`: `.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)`.
Never destructive-migrate. `MigrationTest` (§1) asserts all 13 columns and
their defaults.

### 4.4 `BackupRepository` — round-trip the new `Product` fields (data-layer agent)

Add the §4.1 fields to both `productJson()` and `parseProduct()` so buy-list
membership, notes, reminders, wishlist status, and stored verdicts/scores
survive export → delete → import. Old backups without the keys must still
import (use the same defaults as §4.1).

### 4.5 `AlertDecider` — contract overload (price-engine agent)

Keep the existing list-returning `decide(prevPrice, newPrice, product,
currency, targetAlreadyNotified)` used by the v1 checker, and add:

```kotlin
enum class AlertDecision { NONE, DROP, RISE, TARGET_REACHED, SUSPICIOUS_CHANGE }

/** Single-decision form used by PriceCheckWorker. Precedence: SuspiciousChange > TargetReached > Drop/Rise. */
fun decide(
    oldPrice: Double?,
    newPrice: Double,
    thresholdPercent: Double,
    thresholdAbsolute: Double,
    dropEnabled: Boolean,
    riseEnabled: Boolean,
    targetEnabled: Boolean,
    targetPrice: Double?,
    targetNotified: Boolean,
): AlertDecision
```

Logic: if `oldPrice != null` and `|new − old| / |old| > 0.5` → `SUSPICIOUS_CHANGE`.
Else if target enabled, `targetPrice != null`, `newPrice <= targetPrice`, and
not already notified → `TARGET_REACHED` (also when `oldPrice == null`).
Else if `oldPrice != null` and the price moved and either threshold is met
(percent moved ≥ `thresholdPercent` OR absolute moved ≥ `thresholdAbsolute`)
→ `DROP` / `RISE` when the matching toggle is on. Otherwise `NONE`. Never
alert on an unchanged price. (`AlertDeciderContractTest` pins all of this.)

### 4.6 Gradle — test dependencies (whoever owns the build files)

In `gradle/libs.versions.toml`, add:

```toml
androidx-room-testing = { module = "androidx.room:room-testing", version.ref = "room" }
androidx-test-junit = { module = "androidx.test.ext:junit", version = "1.2.1" }
```

In `app/build.gradle.kts`, add:

```kotlin
testImplementation(libs.androidx.room.testing)
androidTestImplementation(libs.androidx.room.testing)
androidTestImplementation(libs.androidx.test.junit)
```

Full stack (including these): see `LIBRARIES.md`.

### 4.7 Strings — 23 notification keys missing (UI agent)

`Notifications.kt` in this tree references these keys; none exists in the v1
strings files, and this tree has no `res/` yet. Add each to **both**
`res/values/strings.xml` and `res/values-bn/strings.xml`:

`notif_channel_alerts_name`, `notif_channel_alerts_desc`,
`notif_channel_reminders_name`, `notif_channel_reminders_desc`,
`notif_channel_sales_name`, `notif_channel_sales_desc`,
`notif_check_failed_title`, `notif_check_failed_body`,
`notif_out_of_stock_body`, `notif_price_drop_title`, `notif_price_drop_body`,
`notif_price_rise_title`, `notif_price_rise_body`,
`notif_reminder_title`, `notif_reminder_body`,
`notif_reselect_needed_title`, `notif_reselect_needed_body`,
`notif_sale_reminder_title`, `notif_sale_reminder_body`,
`notif_target_reached_title`, `notif_target_reached_body`,
`notif_weekly_digest_title`, `notif_weekly_digest_body`.

### 4.8 Entities the tests assume exist (data-layer agent)

- `SaleEvent` — Room entity with at least `(id, name, month, day, year, shop,
  isBuiltIn, enabled)` as used by `SaleCalendar.defaultEvents()` and
  `DailyWorker` (`event.id`). `SaleCalendarTest` constructs it with those
  named arguments; if a required parameter without a default is added, the
  test must be updated to match.
- `Coupon` — my `CouponImporter.kt` defines a top-level `Coupon` data class
  (expiry as `LocalDate?`). If the data agent adds a Room `Coupon` entity in
  the same package, the two collide: keep one model. The feature-10 prompt
  stores expiry as TEXT (`YYYY-MM-DD`) — either store `String?` in the shared
  model (and adjust `CouponImporterTest` case (a)/(e), which assert
  `LocalDate`), or keep a `CouponEntity` with a `TypeConverter`.
- `ProductRepository`, `ServiceAccess`, `Prefs`, `Constants`,
  `PriceChecker`/`CheckResult`, `Notifications` — referenced by the worker
  files; owned by the price-engine / data-layer agents, not verified here.

### 4.9 Duplications the parent must resolve (one copy each)

- `UrlNormalizer`: `com.damdrop.app.data.UrlNormalizer` (mine — pure string,
  JVM-testable, used by `UrlNormalizerTest`) vs
  `com.damdrop.app.util.UrlNormalizer` (price-engine agent — uses
  `android.net.Uri`, adds `domainOf` / `isProductUrl`). Keep one; delete the
  other and fix its callers (`ClipboardHelper` uses the util one).
- `CouponImporter` / `CrossShopMatcher` / `SaleCalendar`: if the data-layer
  agent has copies outside this tree, keep the in-tree versions (already
  reconciled here) and delete the others.

## 5. What was NOT verified

- **No Gradle build ran.** No JDK and no Android SDK exist on this machine.
  `assembleDebug`, `testDebugUnitTest`, `connectedDebugAndroidTest`, and
  `detekt` were never executed. Every test above is written and
  hand-verified, not run. **Joy must run them in Android Studio.**
- **No on-device run.** No screenshots (light/dark), no widget check, no
  real-shop price check, no 24-hour field test. The checklist is in
  `README.md`.
- **No UI verification.** No home/detail/settings screens exist in this tree
  yet, so navigation, theming, and string parity for new screens could not
  be checked beyond §2.
- **No Room runtime check.** The migration test is instrumented-only; the
  schema it validates against is whatever `AppDatabase` declares once §4.3
  lands.

## 6. Open items

1. Run `./gradlew assembleDebug` + `testDebugUnitTest` in Android Studio;
   run `connectedDebugAndroidTest` on a device for `MigrationTest`.
2. Apply the §4 patches (Product, Constants, AppDatabase, BackupRepository,
   AlertDecider, Gradle, strings, entities).
3. Place the missing base files (manifest, `res/`, `MainActivity`, DAOs,
   `ProductRepository`, `ServiceAccess`, `Prefs`) — the tree does not compile
   until they land.
4. Add the 23 notification strings (§4.7) in EN + BN.
5. Resolve the `UrlNormalizer` and `Coupon` duplications (§4.9).
6. Decide the `Coupon.expiry` type (`LocalDate?` vs TEXT) — see §4.8.
7. Reconcile the `Constants` renames (`HISTORY_RETENTION_DAYS` /
   `FAILED_CHECK_NOTIFY_AFTER` vs the v1 names) — see §4.2.
8. Add a `FileProvider` when feature 02 (shareable deal card) lands.
9. Run the 24-hour field test (`README.md` checklist) on Daraz / Star Tech /
   Dazzle and record the results here.
10. Confirm the sibling price-engine files compile: `PriceExtractor.kt:76`
    and `Selection.kt:38,43` use `.ifEmpty { null }` on `optString(...)`
    results (platform type) — verify kotlinc accepts the inferred type; if
    not, use `.takeIf { it.isNotEmpty() }` instead. (Same pattern in this
    agent's `StatsCalculator` was a definite type error and was fixed.)
