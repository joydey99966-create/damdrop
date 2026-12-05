package com.damdrop.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Backup round-trip + validation, runnable on the JVM (src/test).
 * 13 tests.
 *
 * The full import()/exportJson() pipeline needs Context + Room, so it is NOT
 * covered here — it lives in the instrumented test BackupRepositoryImportTest
 * (src/androidTest, in-memory Room DB): REPLACE with a malformed coupon
 * expiry (atomicity — the DB must be unchanged), MERGE with overlapping
 * URLs (skipped count + DB state), and REPLACE with an empty saleEvents
 * array (table wiped).
 * What IS covered here: the exact serialize/parse functions the pipeline uses
 * (productJson/parseProduct and the section serializers/parsers), the coupon
 * expiry guard, and the MERGE dedup filter. org.json on the JVM test
 * classpath comes from the real org.json artifact
 * (testImplementation libs.org.json) — the Android stubs throw.
 *
 * org.json SHADOWING FAILURE SIGNATURE: if the real org.json artifact ever
 * loses the test-classpath race to android.jar's stubs (an AGP/Gradle upgrade
 * can reorder it), tests 1–8 and 11–13 error with RuntimeException("Stub!")
 * at the first JSONObject construction, while tests 9–10 (pure filterMerge,
 * no JSON) still pass. A "2/13 pass" run — only the filterMerge tests green —
 * means shadowing failure, not a logic bug. Check the test classpath order
 * (fallback: Robolectric or androidTest).
 *
 * DELIBERATE NON-FIXES (documented, not bugs — see filterMerge KDoc in
 * BackupRepository.kt): duplicate URLs within one backup file are both
 * kept/inserted, and a MERGE product whose id already exists in the DB
 * silently overwrites the live row (all insertRestored are REPLACE). Phase D
 * decides: remap colliding ids on MERGE vs dedup by id too.
 */
class BackupRepositoryTest {

    private fun fullProduct() = Product(
        id = 1L,
        url = "https://www.daraz.com.bd/products/logitech-g502-hero-i123.html",
        shopDomain = "daraz.com.bd",
        name = "Logitech G502 HERO",
        imageUrl = "https://img.example/g502.jpg",
        selectedPriceText = "৳4,750",
        selector = ".pdp-price",
        xpath = "//span[@class='pdp-price']",
        elementTextFallback = "4,750",
        currentPrice = 4750.0,
        currency = "BDT",
        createdAt = 1_700_000_000_000L,
        lastCheckedAt = 1_700_000_100_000L,
        intervalMinutes = 15,
        lastCheckStatus = "ok",
        consecutiveFailedChecks = 0,
        reselectNotified = false,
        lastCheckedStatusMessage = "Price dropped 5%",
        alertDropEnabled = true,
        alertRiseEnabled = false,
        alertTargetEnabled = true,
        targetPrice = 4000.0,
        targetNotified = false,
        thresholdPercent = 3.0,
        thresholdAbsolute = 50.0,
        status = "TRACKING",
        isBuyList = true,
        note = "Gift for Ayesha",
        reminderAt = 1_700_000_200_000L,
        lastCrossShopSearchAt = 1_699_999_999_000L,
        paused = true,
        priceAtAdd = 5000.0,
        originalShownPrice = 6000.0,
        fakeVerdict = "NONE",
        fakeBaseline = 5500.0,
        fakeRealDiscount = 8.0,
        dealScore = 72,
        dealBand = "GOOD",
        dealComputedAt = 1_700_000_300_000L,
        snoozedUntil = 1_700_000_400_000L,
    )

    private fun minimalProduct() = Product(
        id = 0L,
        url = "https://www.startech.com.bd/product/abc",
        shopDomain = "startech.com.bd",
        name = "Mouse",
        selectedPriceText = "৳1,200",
        selector = ".price",
        xpath = "//div[@class='price']",
        elementTextFallback = "1,200",
        createdAt = 1_700_000_000_000L,
    )

    @Test fun `round-trip keeps all 14 v4 fields`() {
        val parsed = BackupRepository.parseProduct(BackupRepository.productJson(fullProduct()))
        // The 14 v4 fields.
        assertEquals("TRACKING", parsed.status)
        assertTrue(parsed.isBuyList)
        assertEquals("Gift for Ayesha", parsed.note)
        assertEquals(1_700_000_200_000L, parsed.reminderAt ?: -1L)
        assertEquals(1_699_999_999_000L, parsed.lastCrossShopSearchAt ?: -1L)
        assertTrue(parsed.paused)
        assertEquals(5000.0, parsed.priceAtAdd ?: -1.0, 0.0)
        assertEquals(6000.0, parsed.originalShownPrice ?: -1.0, 0.0)
        assertEquals("NONE", parsed.fakeVerdict)
        assertEquals(5500.0, parsed.fakeBaseline ?: -1.0, 0.0)
        assertEquals(8.0, parsed.fakeRealDiscount ?: -1.0, 0.0)
        assertEquals(72, parsed.dealScore ?: -1)
        assertEquals("GOOD", parsed.dealBand)
        assertEquals(1_700_000_300_000L, parsed.dealComputedAt ?: -1L)
        // Feature 13
        assertEquals(1_700_000_400_000L, parsed.snoozedUntil ?: -1L)
        // The Phase 2 field that used to be dropped.
        assertEquals("Price dropped 5%", parsed.lastCheckedStatusMessage)
        // Core fields ride along.
        assertEquals(1L, parsed.id)
        assertEquals("Logitech G502 HERO", parsed.name)
        assertEquals(4750.0, parsed.currentPrice ?: -1.0, 0.0)
        assertEquals("BDT", parsed.currency)
        assertEquals(4000.0, parsed.targetPrice ?: -1.0, 0.0)
    }

    @Test fun `round-trip keeps null v4 fields null`() {
        val parsed = BackupRepository.parseProduct(BackupRepository.productJson(minimalProduct()))
        assertEquals("TRACKING", parsed.status)
        assertTrue(!parsed.isBuyList)
        assertNull(parsed.note)
        assertNull(parsed.reminderAt)
        assertNull(parsed.lastCrossShopSearchAt)
        assertTrue(!parsed.paused)
        assertNull(parsed.priceAtAdd)
        assertNull(parsed.originalShownPrice)
        assertNull(parsed.fakeVerdict)
        assertNull(parsed.fakeBaseline)
        assertNull(parsed.fakeRealDiscount)
        assertNull(parsed.dealScore)
        assertNull(parsed.dealBand)
        assertNull(parsed.dealComputedAt)
        assertNull(parsed.snoozedUntil)
        assertNull(parsed.lastCheckedStatusMessage)
        assertNull(parsed.currentPrice)
        assertNull(parsed.targetPrice)
        assertNull(parsed.imageUrl)
    }

    @Test fun `old backup without snoozedUntil imports as not-snoozed`() {
        // An export made before feature 13 has no "snoozedUntil" key at all.
        // parseProduct must tolerate its absence (isNull also covers a missing
        // key) and import the product with snoozedUntil = null, no crash.
        val old = BackupRepository.productJson(fullProduct()).apply { remove("snoozedUntil") }
        val parsed = BackupRepository.parseProduct(old)
        assertNull(parsed.snoozedUntil)
        // The rest of the product still round-trips.
        assertEquals("Logitech G502 HERO", parsed.name)
        assertEquals(4750.0, parsed.currentPrice ?: -1.0, 0.0)
    }

    @Test fun `note and reminder are independent - one set, the other null`() {
        // Differentiated from test 1 (both fields set): each field must
        // survive on its own, and the other must stay null — they are not
        // written or read as a pair.
        val noteOnly = minimalProduct().copy(note = "Buy before Eid", reminderAt = null)
        val parsedNoteOnly = BackupRepository.parseProduct(BackupRepository.productJson(noteOnly))
        assertEquals("Buy before Eid", parsedNoteOnly.note)
        assertNull(parsedNoteOnly.reminderAt)

        val reminderOnly = minimalProduct().copy(note = null, reminderAt = 1_700_000_200_000L)
        val parsedReminderOnly = BackupRepository.parseProduct(BackupRepository.productJson(reminderOnly))
        assertNull(parsedReminderOnly.note)
        assertEquals(1_700_000_200_000L, parsedReminderOnly.reminderAt ?: -1L)
    }

    @Test fun `sale event, coupon and blocked code survive the round-trip`() {
        val saleEvent = SaleEvent(id = 3L, name = "12.12", month = 12, day = 12, year = null, shop = "Daraz", isBuiltIn = true, enabled = true)
        val parsedEvent = BackupRepository.parseSaleEvent(BackupRepository.saleEventJson(saleEvent))
        assertEquals(saleEvent, parsedEvent)

        val saleEventDated = saleEvent.copy(id = 4L, year = 2026)
        assertEquals(saleEventDated, BackupRepository.parseSaleEvent(BackupRepository.saleEventJson(saleEventDated)))

        val coupon = Coupon(
            shop = "Daraz", code = "SAVE10", title = "10% off",
            discountText = "10% off", expiry = LocalDate.of(2026, 12, 31),
            link = "https://www.daraz.com.bd", minSpend = "৳500", importedAt = 1_700_000_000_000L,
        )
        assertEquals(coupon, BackupRepository.parseCoupon(BackupRepository.couponJson(coupon)))

        val couponNoExpiry = coupon.copy(code = "SAVE20", expiry = null, discountText = null)
        assertEquals(couponNoExpiry, BackupRepository.parseCoupon(BackupRepository.couponJson(couponNoExpiry)))

        val blocked = BlockedCouponCode(shop = "Daraz", code = "BAD10", blockedAt = 123L)
        assertEquals(blocked, BackupRepository.parseBlockedCode(BackupRepository.blockedCodeJson(blocked)))
    }

    @Test fun `price point and check event survive the round-trip`() {
        val point = PricePoint(id = 10L, productId = 1L, price = 4750.0, currency = "BDT", priceText = "৳4,750", recordedAt = 1_700_000_100_000L, status = "ok")
        assertEquals(point, BackupRepository.parsePoint(BackupRepository.pointJson(point)))

        val event = CheckEvent(id = 20L, productId = 1L, type = "failed", recordedAt = 1_700_000_100_000L)
        assertEquals(event, BackupRepository.parseEvent(BackupRepository.eventJson(event)))
    }

    @Test fun `malformed coupon expiry throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseCouponExpiry("31-12-2026")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseCouponExpiry("tomorrow")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseCouponExpiry("2026-13-01")
        }
        // Same failure through the coupon parser (the import path).
        val bad = JSONObject()
            .put("shop", "Daraz").put("code", "BADDATE").put("title", "bad")
            .put("expiry", "not-a-date")
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseCoupon(bad)
        }
    }

    @Test fun `valid and blank coupon expiry parse cleanly`() {
        assertEquals(LocalDate.of(2026, 12, 31), BackupRepository.parseCouponExpiry("2026-12-31"))
        assertEquals(LocalDate.of(2026, 12, 31), BackupRepository.parseCouponExpiry("  2026-12-31  "))
        assertNull(BackupRepository.parseCouponExpiry(""))
        assertNull(BackupRepository.parseCouponExpiry("   "))
        assertNull(BackupRepository.parseCouponExpiry(null))
    }

    @Test fun `corrupt product and point are rejected`() {
        val badId = BackupRepository.productJson(fullProduct()).put("id", -1)
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseProduct(badId)
        }
        val blankUrl = BackupRepository.productJson(fullProduct()).put("url", "")
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseProduct(blankUrl)
        }
        val badPoint = JSONObject()
            .put("id", 1).put("productId", 1).put("price", -5.0)
            .put("currency", "BDT").put("recordedAt", 1_700_000_100_000L)
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parsePoint(badPoint)
        }
    }

    @Test fun `MERGE keeps only untracked urls and counts skipped`() {
        val tracked = fullProduct().copy(id = 1L, url = "https://www.daraz.com.bd/products/a")
        val fresh = minimalProduct().copy(id = 2L, url = "https://www.daraz.com.bd/products/b")
        val points = listOf(
            PricePoint(id = 1L, productId = 1L, price = 100.0, currency = "BDT", recordedAt = 1L),
            PricePoint(id = 2L, productId = 2L, price = 200.0, currency = "BDT", recordedAt = 1L),
        )
        val events = listOf(
            CheckEvent(id = 1L, productId = 1L, type = "failed", recordedAt = 1L),
            CheckEvent(id = 2L, productId = 2L, type = "failed", recordedAt = 1L),
        )
        val result = BackupRepository.filterMerge(
            products = listOf(tracked, fresh),
            points = points,
            events = events,
            existingUrls = setOf("https://www.daraz.com.bd/products/a"),
        )
        assertEquals(listOf(fresh), result.products)
        assertEquals(listOf(points[1]), result.points)
        assertEquals(listOf(events[1]), result.events)
        assertEquals(1, result.skippedDuplicates)
    }

    @Test fun `MERGE with nothing tracked keeps everything`() {
        val products = listOf(fullProduct(), minimalProduct())
        val result = BackupRepository.filterMerge(products, emptyList(), emptyList(), emptySet())
        assertEquals(products, result.products)
        assertEquals(0, result.skippedDuplicates)
    }

    @Test fun `empty backup parses to empty lists`() {
        val root = JSONObject()
            .put("products", JSONArray())
            .put("pricePoints", JSONArray())
            .put("checkEvents", JSONArray())
        assertTrue(BackupRepository.parseArray(root, "products").isEmpty())
        assertTrue(BackupRepository.parseArray(root, "pricePoints").isEmpty())
        assertTrue(BackupRepository.parseArray(root, "checkEvents").isEmpty())
        // Sections added in a later backup version may be absent entirely.
        assertTrue(BackupRepository.parseOptionalArray(root, "saleEvents").isEmpty())
        assertTrue(BackupRepository.parseOptionalArray(root, "coupons").isEmpty())
        assertTrue(BackupRepository.parseOptionalArray(root, "blockedCodes").isEmpty())
        // And the MERGE filter on an empty backup is a no-op.
        val result = BackupRepository.filterMerge(emptyList(), emptyList(), emptyList(), emptySet())
        assertTrue(result.products.isEmpty())
        assertEquals(0, result.skippedDuplicates)
    }

    @Test fun `product missing a required field throws instead of importing empty`() {
        // parseProduct's str() is a strict presence check (audit #6 finding 7):
        // a missing key — or an explicit JSON null — must fail loudly, never
        // import as "". This test fails against the old `optString(k) ?: throw`
        // helper, whose ?: throw was unreachable.
        val missingName = BackupRepository.productJson(fullProduct()).apply { remove("name") }
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseProduct(missingName)
        }
        val missingShop = BackupRepository.productJson(fullProduct()).apply { remove("shopDomain") }
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseProduct(missingShop)
        }
        val nullName = BackupRepository.productJson(fullProduct()).put("name", JSONObject.NULL)
        assertThrows(IllegalArgumentException::class.java) {
            BackupRepository.parseProduct(nullName)
        }
    }

    @Test fun `sale event without isBuiltIn defaults to true, explicit false survives`() {
        // parseSaleEvent's isBuiltIn default matches the entity (true). Real
        // exports always write the key; only hand-crafted JSON missing the key
        // is affected — it used to import a built-in event as user-added.
        val noKey = JSONObject()
            .put("id", 5).put("name", "11.11").put("month", 11).put("day", 11)
            .put("shop", "Daraz").put("enabled", true)
        assertTrue(BackupRepository.parseSaleEvent(noKey).isBuiltIn)

        val userEvent = SaleEvent(id = 6L, name = "My sale", month = 1, day = 1, year = 2027, shop = "Daraz", isBuiltIn = false, enabled = true)
        assertEquals(userEvent, BackupRepository.parseSaleEvent(BackupRepository.saleEventJson(userEvent)))
    }
}
