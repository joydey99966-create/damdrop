package com.damdrop.app

import com.damdrop.app.data.Product
import com.damdrop.app.worker.PriceChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalTest {

    private fun product(lastChecked: Long?, interval: Int) = Product(
        url = "u", shopDomain = "s", name = "n", selectedPriceText = "",
        selector = "", xpath = "", elementTextFallback = "", createdAt = 0,
        lastCheckedAt = lastChecked, intervalMinutes = interval,
    )

    @Test fun `never checked is always due`() {
        assertTrue(PriceChecker.isDue(product(null, 15), System.currentTimeMillis()))
    }

    @Test fun `15 minute interval respected`() {
        val now = 1_000_000L
        assertFalse(PriceChecker.isDue(product(now - 10 * 60_000, 15), now))
        assertTrue(PriceChecker.isDue(product(now - 15 * 60_000, 15), now))
    }

    @Test fun `1 hour interval skips the 15 minute run`() {
        val now = 1_000_000L
        assertFalse(PriceChecker.isDue(product(now - 15 * 60_000, 60), now))
        assertFalse(PriceChecker.isDue(product(now - 50 * 60_000, 60), now))
        assertTrue(PriceChecker.isDue(product(now - 60 * 60_000, 60), now))
    }

    @Test fun `6 hour interval respected`() {
        val now = 1_000_000L
        assertFalse(PriceChecker.isDue(product(now - 60 * 60_000, 360), now))
        assertTrue(PriceChecker.isDue(product(now - 360 * 60_000, 360), now))
    }
}
