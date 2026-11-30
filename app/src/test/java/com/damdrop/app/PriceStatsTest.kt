package com.damdrop.app

import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.PriceStatsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceStatsTest {

    private fun p(price: Double, at: Long, currency: String = "৳", id: Long = price.toLong()) =
        PricePoint(id = id, productId = 1, price = price, currency = currency, recordedAt = at)

    @Test fun `empty history yields no stats`() {
        val s = PriceStatsCalculator.of(emptyList())
        assertNull(s.lowest)
        assertNull(s.highest)
        assertNull(s.average)
        assertFalse(s.currencyChanged)
    }

    @Test fun `lowest highest average with dates`() {
        val s = PriceStatsCalculator.of(listOf(p(100.0, 1000), p(80.0, 2000), p(120.0, 3000)))
        assertEquals(80.0, s.lowest!!.price, 0.0001)
        assertEquals(2000L, s.lowest!!.at)
        assertEquals(120.0, s.highest!!.price, 0.0001)
        assertEquals(3000L, s.highest!!.at)
        assertEquals(100.0, s.average!!, 0.0001)
    }

    @Test fun `single point has matching low high and average`() {
        val s = PriceStatsCalculator.of(listOf(p(250.0, 42)))
        assertEquals(250.0, s.lowest!!.price, 0.0001)
        assertEquals(250.0, s.highest!!.price, 0.0001)
        assertEquals(250.0, s.average!!, 0.0001)
        assertEquals(42L, s.lowest!!.at)
    }

    @Test fun `currency change flagged`() {
        val s = PriceStatsCalculator.of(listOf(p(100.0, 1, "৳"), p(2.0, 2, "$")))
        assertTrue(s.currencyChanged)
    }

    @Test fun `same currency twice not flagged`() {
        val s = PriceStatsCalculator.of(listOf(p(100.0, 1, "৳"), p(90.0, 2, "৳")))
        assertFalse(s.currencyChanged)
    }
}
