package com.damdrop.app

import com.damdrop.app.data.FakeDiscountDetector
import com.damdrop.app.data.FakeDiscountVerdict
import com.damdrop.app.data.PricePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fake-discount detector (prompt cases A-E). Synthetic histories only, no network.
 * All timestamps are relative to one fixed [now] so the 30-day / 7-day windows are exact.
 */
class FakeDiscountDetectorTest {

    private val now = System.currentTimeMillis()
    private val day = 24L * 60 * 60 * 1000

    private fun points(vararg dayPrice: Pair<Int, Double>): List<PricePoint> =
        dayPrice.mapIndexed { index, (daysAgo, price) ->
            PricePoint(id = index.toLong() + 1, productId = 1, price = price, currency = "৳",
                recordedAt = now - daysAgo * day)
        }

    /** Daily points from [fromDaysAgo] down to 0, all at [price] except the overrides. */
    private fun flat(fromDaysAgo: Int, price: Double, overrides: Map<Int, Double> = emptyMap()): List<PricePoint> =
        (fromDaysAgo downTo 0).mapIndexed { index, daysAgo ->
            PricePoint(id = index.toLong() + 1, productId = 1,
                price = overrides[daysAgo] ?: price, currency = "৳",
                recordedAt = now - daysAgo * day)
        }

    @Test fun `A genuine sale flat 45000 for 30 days then 38000 is NONE with real discount 15-6 percent`() {
        val history = flat(30, 45_000.0, mapOf(0 to 38_000.0))
        val result = FakeDiscountDetector.detect(history, current = 38_000.0, now = now)
        assertEquals(FakeDiscountVerdict.NONE, result.verdict)
        assertEquals(45_000.0, result.baseline!!, 0.001)
        assertEquals(15.6, result.realDiscountPercent!!, 0.1)
        assertFalse(result.unverifiedOriginal)
    }

    @Test fun `B flat 45000 rises to 60000 five days ago then drops to 45000 is CONFIRMED_FAKE`() {
        val history = flat(30, 45_000.0, mapOf(5 to 60_000.0, 4 to 60_000.0, 3 to 60_000.0, 2 to 60_000.0, 1 to 60_000.0))
        val result = FakeDiscountDetector.detect(history, current = 45_000.0, now = now)
        assertEquals(FakeDiscountVerdict.CONFIRMED_FAKE, result.verdict)
        assertEquals(45_000.0, result.baseline!!, 0.001)
        assertEquals(60_000.0, result.peak7!!, 0.001)
        assertEquals(0.0, result.realDiscountPercent!!, 0.01)
    }

    @Test fun `C shop shows original 76999 but recorded max is 50000 is SUSPECTED and unverified`() {
        val history = flat(30, 50_000.0)
        val result = FakeDiscountDetector.detect(history, current = 50_000.0, originalShown = 76_999.0, now = now)
        assertEquals(FakeDiscountVerdict.SUSPECTED, result.verdict)
        assertTrue(result.unverifiedOriginal)
    }

    @Test fun `C original price that was actually seen is not unverified`() {
        val history = flat(30, 50_000.0, mapOf(10 to 76_999.0))
        val result = FakeDiscountDetector.detect(history, current = 50_000.0, originalShown = 76_999.0, now = now)
        assertFalse(result.unverifiedOriginal)
        assertEquals(FakeDiscountVerdict.NONE, result.verdict)
    }

    @Test fun `D only 3 days of history is NOT_ENOUGH_DATA`() {
        val history = points(3 to 45_000.0, 2 to 45_000.0, 1 to 45_000.0, 0 to 38_000.0)
        val result = FakeDiscountDetector.detect(history, current = 38_000.0, now = now)
        assertEquals(FakeDiscountVerdict.NOT_ENOUGH_DATA, result.verdict)
        assertNull(result.baseline)
        assertNull(result.realDiscountPercent)
    }

    @Test fun `E flat price with no sale is NONE with zero real discount`() {
        val history = flat(30, 45_000.0)
        val result = FakeDiscountDetector.detect(history, current = 45_000.0, now = now)
        assertEquals(FakeDiscountVerdict.NONE, result.verdict)
        assertEquals(0.0, result.realDiscountPercent!!, 0.001)
        assertFalse(result.unverifiedOriginal)
    }

    @Test fun `E6 one point in the baseline window is NOT_ENOUGH_DATA`() {
        // One check 20 days ago, then 3 checks in the last week: span and count
        // pass the gates, but the baseline is a single point — it must never
        // fire CONFIRMED_FAKE (audit #9 E6; without the fix this is CONFIRMED_FAKE).
        val history = points(20 to 45_000.0, 6 to 45_000.0, 3 to 60_000.0, 0 to 45_000.0)
        val result = FakeDiscountDetector.detect(history, current = 45_000.0, now = now)
        assertEquals(FakeDiscountVerdict.NOT_ENOUGH_DATA, result.verdict)
        assertNull(result.baseline)
    }
}
