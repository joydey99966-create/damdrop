package com.damdrop.app

import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.PriceStatsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PriceStats low / high / average correctness (fresh — complements the v1 PriceStatsTest). */
class PriceStatsContractTest {

    private fun point(price: Double, at: Long, currency: String = "৳") =
        PricePoint(id = at, productId = 1, price = price, currency = currency, recordedAt = at)

    @Test fun `lowest highest and average are correct`() {
        val stats = PriceStatsCalculator.of(listOf(point(100.0, 1000), point(80.0, 2000), point(120.0, 3000)))
        assertEquals(80.0, stats.lowest!!.price, 0.001)
        assertEquals(2000L, stats.lowest.at)
        assertEquals(120.0, stats.highest!!.price, 0.001)
        assertEquals(3000L, stats.highest.at)
        assertEquals(100.0, stats.average!!, 0.001)
        assertFalse(stats.currencyChanged)
    }

    @Test fun `empty history has no low high or average`() {
        val stats = PriceStatsCalculator.of(emptyList())
        assertNull(stats.lowest)
        assertNull(stats.highest)
        assertNull(stats.average)
        assertFalse(stats.currencyChanged)
    }

    @Test fun `mixed currencies flag currency changed`() {
        val stats = PriceStatsCalculator.of(listOf(point(100.0, 1, "৳"), point(2.0, 2, "$")))
        assertTrue(stats.currencyChanged)
        assertEquals(setOf("৳", "$"), stats.currencies)
    }

    @Test fun `mixed currencies report no low high or average`() {
        // Lowest / highest / average across currencies would compare or average
        // incomparable numbers (৳100 + $2 -> average 51.0), so they are null
        // and the UI shows "—" instead of a mixed number.
        val stats = PriceStatsCalculator.of(listOf(point(100.0, 1, "৳"), point(2.0, 2, "$")))
        assertTrue(stats.currencyChanged)
        assertEquals(setOf("৳", "$"), stats.currencies)
        assertNull(stats.lowest)
        assertNull(stats.highest)
        assertNull(stats.average)
    }

    @Test fun `average ignores order and uses all points`() {
        val stats = PriceStatsCalculator.of(listOf(point(30_000.0, 1), point(27_000.0, 2)))
        assertEquals(28_500.0, stats.average!!, 0.001)
        assertEquals(27_000.0, stats.lowest!!.price, 0.001)
        assertEquals(30_000.0, stats.highest!!.price, 0.001)
    }
}
