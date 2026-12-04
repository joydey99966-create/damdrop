# DamDrop — Libraries

Every dependency in this project, why it is here, and what it costs.
Rule: **no server, no account, no analytics, no ads.** Nothing below talks to
a server. A new dependency needs a reason written here first (AGENTS.md).

| Library | Version | Scope | Why |
|---|---|---|---|
| Android Gradle Plugin | 9.5.1 | build | AGP 9.5.1 + built-in Kotlin (do NOT apply `kotlin-android`) |
| Kotlin | 2.3.10 | build | Pinned with KSP 2.3.10 — Vico 3.2+ needs Kotlin 2.4, don't bump one without the other |
| KSP | 2.3.10 | build | Room compiler via KSP |
| Room (runtime, ktx, compiler) | 2.7.2 | implementation | On-device SQLite: products, price points, check events, sale events, coupons |
| Compose BOM | 2024.12.01 | implementation | Jetpack Compose + Material 3 UI |
| WorkManager | 2.10.0 | implementation | 15-minute background price checks, daily + weekly workers |
| Vico (compose-m3) | 3.0.0 | implementation | Price-history chart (zoom/scroll, min/max markers) |
| Coil | 2.7.0 | approved, not added yet | Image loading if product thumbnails are ever fetched; **not currently used** — no image loading is implemented, so the dependency is not in `app/build.gradle.kts` |
| JUnit | 4.13.2 | test | JVM unit tests only (no Robolectric, no extra test frameworks) |
| Detekt | 1.23.8 | build | Static analysis; advisory on CI (`ignoreFailures = true`) |
| Room testing (`androidx.room:room-testing`) | 2.7.2 | test + androidTest | Migration tests (`MigrationTestHelper`) — added 3 Dec 2026 by the tests agent for `MIGRATION_3_4`; test-only, never ships in the APK |
| AndroidX Test Ext JUnit (`androidx.test.ext:junit`) | 1.2.1 | androidTest | `AndroidJUnit4` runner for the instrumented `MigrationTest` — added 3 Dec 2026 by the tests agent; test-only |
| ZXing Android Embedded (`com.journeyapps:zxing-android-embedded`) | 4.3.0 | implementation | **Feature 11** barcode/QR scanning: bundles the camera preview + decoder fully on-device. No server, no account, no API key, no network call. Latest stable 4.x verified against the Maven mirror on 4 Dec 2026. One scanner library only. |

## Version catalog

All versions live in `gradle/libs.versions.toml`; `app/build.gradle.kts` references
them by alias. Do not hardcode a version in `app/build.gradle.kts`.

## Test-only additions (3 Dec 2026)

- `androidx-room-testing` — `testImplementation` + `androidTestImplementation`.
  The migration test itself lives in `src/androidTest` because
  `MigrationTestHelper` needs real Android SQLite; it cannot run as a JVM unit
  test without Robolectric, which is outside the allowed test stack. A small
  JVM check (`MigrationDefinitionTest`) asserts the migration's versions only.
- `androidx-test-junit` — `androidTestImplementation` only, for the runner.
