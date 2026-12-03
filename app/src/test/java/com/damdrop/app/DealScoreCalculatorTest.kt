package com.damdrop.app

import com.damdrop.app.data.DealScoreCalculator.Band
import com.damdrop.app.data.DealReason
import com.damdrop.app.data.DealScoreCalculator
import com.damdrop.app.data.FakeDiscountVerdict
import com.damdrop.app.data.PricePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deal score (prompt cases E-H). Synthetic histories only, no network.
 * History E: flat 50,000 for 23 days, then 48,000 / 46,000 / 44,000 falling to 40,000 today.
 * History F: the mirror image, flat 40,000 rising to 50,000 today.
 */
class DealScoreCalculatorTest {

    private val now = System.currentTimeMillis()
    private val day = 24L * 60 * 60 * 1000

    private fun historyE(): List<PricePoint> {
        val points = mutableListOf<PricePoint>()
        var id = 1L
        for (daysAgo in 30 downTo 8) {
            points += PricePoint(id = id++, productId = 1, price = 50_000.0, currency = "৳", recordedAt = now - daysAgo * day)
        }
        points += PricePoint(id = id++, productId = 1, price = 48_000.0, currency = "৳", recordedAt = now - 7 * day)
        points += PricePoint(id = id++, productId = 1, price = 46_000.0, currency = "৳", recordedAt = now - 5 * day)
        points += PricePoint(id = id++, productId = 1, price = 44_000.0, currency = "৳", recordedAt = now - 3 * day)
        points += PricePoint(id = id, productId = 1, price = 40_000.0, currency = "৳", recordedAt = now)
        return points
    }

    private fun historyF(): List<PricePoint> {
        val points = mutableListOf<PricePoint>()
        var id = 1L
        for (daysAgo in 30 downTo 8) {
            points += PricePoint(id = id++, productId = 1, price = 40_000.0, currency = "৳", recordedAt = now - daysAgo * day)
        }
        points += PricePoint(id = id++, productId = 1, price = 42_000.0, currency = "৳", recordedAt = now - 7 * day)
        points += PricePoint(id = id++, productId = 1, price = 44_000.0, currency = "৳", recordedAt = now - 5 * day)
        points += PricePoint(id = id++, productId = 1, price = 46_000.0, currency = "৳", recordedAt = now - 3 * day)
        points += PricePoint(id = id, productId = 1, price = 50_000.0, currency = "৳", recordedAt = now)
        return points
    }

    @Test fun `E at 30-day low below average falling scores 84 BEST`() {
        val result = DealScoreCalculator.calculate(historyE(), current = 40_000.0, now = now)
        assertEquals(84, result.score)
        assertEquals(Band.BEST, result.band)
        assertTrue(result.reasons.contains(DealReason.AT_30_DAY_LOW))
        assertTrue(result.reasons.contains(DealReason.BELOW_AVERAGE))
        assertTrue(result.reasons.contains(DealReason.FALLING))
        assertTrue(result.reasons.contains(DealReason.NEAR_90_DAY_LOW))
    }

    @Test fun `F at 30-day high above average rising scores 0 DONT_BUY`() {
        val result = DealScoreCalculator.calculate(historyF(), current = 50_000.0, now = now)
        assertEquals(0, result.score)
        assertEquals(Band.DONT_BUY, result.band)
        assertTrue(result.reasons.contains(DealReason.AT_30_DAY_HIGH))
        assertTrue(result.reasons.contains(DealReason.ABOVE_AVERAGE))
        assertTrue(result.reasons.contains(DealReason.RISING))
    }

    @Test fun `G same as E with CONFIRMED_FAKE is capped at 30`() {
        val result = DealScoreCalculator.calculate(
            historyE(), current = 40_000.0, fakeVerdict = FakeDiscountVerdict.CONFIRMED_FAKE, now = now,
        )
        assertEquals(30, result.score)
        assertEquals(Band.DONT_BUY, result.band)
    }

    @Test fun `G same as E with SUSPECTED is capped at 55`() {
        val result = DealScoreCalculator.calculate(
            historyE(), current = 40_000.0, fakeVerdict = FakeDiscountVerdict.SUSPECTED, now = now,
        )
        assertEquals(55, result.score)
        assertEquals(Band.WAIT, result.band)
    }

    @Test fun `H only 3 days of history is NO_DATA with score minus 1`() {
        val history = listOf(
            PricePoint(id = 1, productId = 1, price = 45_000.0, currency = "৳", recordedAt = now - 3 * day),
            PricePoint(id = 2, productId = 1, price = 44_000.0, currency = "৳", recordedAt = now - 2 * day),
            PricePoint(id = 3, productId = 1, price = 43_000.0, currency = "৳", recordedAt = now - day),
            PricePoint(id = 4, productId = 1, price = 42_000.0, currency = "৳", recordedAt = now),
        )
        val result = DealScoreCalculator.calculate(history, current = 42_000.0, now = now)
        assertEquals(-1, result.score)
        assertEquals(Band.NO_DATA, result.band)
        assertEquals(listOf(DealReason.NOT_ENOUGH_DATA), result.reasons)
    }

    @Test fun `E7 sparse history with a 3-week-old reference scores FLAT trend not FALLING`() {
        // Checked 30/25/21 days ago at 50,000, then resumed 2 days ago at 40,000.
        // The nearest point to 7 days ago is 2 days old — outside the 4–10 day
        // window — so the 21-day-old 50,000 must not become a "7-day trend".
        val history = listOf(
            PricePoint(id = 1, productId = 1, price = 50_000.0, currency = "৳", recordedAt = now - 30 * day),
            PricePoint(id = 2, productId = 1, price = 50_000.0, currency = "৳", recordedAt = now - 25 * day),
            PricePoint(id = 3, productId = 1, price = 50_000.0, currency = "৳", recordedAt = now - 21 * day),
            PricePoint(id = 4, productId = 1, price = 40_000.0, currency = "৳", recordedAt = now - 2 * day),
            PricePoint(id = 5, productId = 1, price = 40_000.0, currency = "৳", recordedAt = now),
        )
        val result = DealScoreCalculator.calculate(history, current = 40_000.0, now = now)
        // range 40 + below-avg 6.52 + FLAT trend 10 + near-low 15 = 71.52 -> 72 GOOD.
        // Without the fix the 21-day-old reference scores FALLING 20 -> 82 BEST.
        assertEquals(72, result.score)
        assertEquals(Band.GOOD, result.band)
        assertTrue(result.reasons.contains(DealReason.FLAT_TREND))
        assertFalse(result.reasons.contains(DealReason.FALLING))
    }

    @Test fun `E8 no check in the last 30 days is NO_DATA not a stale 30-day score`() {
        val history = listOf(
            PricePoint(id = 1, productId = 1, price = 50_000.0, currency = "৳", recordedAt = now - 40 * day),
            PricePoint(id = 2, productId = 1, price = 48_000.0, currency = "৳", recordedAt = now - 38 * day),
            PricePoint(id = 3, productId = 1, price = 46_000.0, currency = "৳", recordedAt = now - 35 * day),
            PricePoint(id = 4, productId = 1, price = 44_000.0, currency = "৳", recordedAt = now - 32 * day),
        )
        val result = DealScoreCalculator.calculate(history, current = 40_000.0, now = now)
        assertEquals(-1, result.score)
        assertEquals(Band.NO_DATA, result.band)
        assertEquals(listOf(DealReason.NOT_ENOUGH_DATA), result.reasons)
    }

    @Test fun `E17 low90 from full history is flagged and from 90 days is not`() {
        // historyE spans 30 days: the 90-day low comes from all available history.
        val short = DealScoreCalculator.calculate(historyE(), current = 40_000.0, now = now)
        assertTrue(short.low90FromFullHistory)
        // A 100-day history has a real 90-day window.
        val points = mutableListOf<PricePoint>()
        var id = 1L
        for (daysAgo in 100 downTo 0) {
            points += PricePoint(id = id++, productId = 1, price = 50_000.0, currency = "৳", recordedAt = now - daysAgo * day)
        }
        val long = DealScoreCalculator.calculate(points, current = 40_000.0, now = now)
        assertFalse(long.low90FromFullHistory)
    }
}
