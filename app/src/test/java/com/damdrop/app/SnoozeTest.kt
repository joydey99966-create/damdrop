package com.damdrop.app

import com.damdrop.app.data.AlertDecision
import com.damdrop.app.data.AlertDecider
import com.damdrop.app.data.Product
import com.damdrop.app.util.SnoozeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Feature 13 acceptance: pure snooze predicate + notification guard.
 * No Android, no Room, no WebView - the same helpers the live paths call.
 */
class SnoozeTest {

    private val now = 1_700_000_000_000L
    private val DAY = 86_400_000L

    private fun product(snoozedUntil: Long? = null) = Product(
        id = 1L,
        url = "https://www.daraz.com.bd/p",
        shopDomain = "daraz.com.bd",
        name = "Phone",
        selectedPriceText = "৳26,990",
        selector = ".price",
        xpath = "//span",
        elementTextFallback = "26990",
        createdAt = now - 10 * DAY,
        currentPrice = 26_990.0,
        snoozedUntil = snoozedUntil,
    )

    // ---- isSnoozed ----
    @Test fun `null snoozedUntil is not snoozed`() {
        assertFalse(SnoozeUtils.isSnoozed(product(null), now))
    }

    @Test fun `future timestamp is snoozed`() {
        assertTrue(SnoozeUtils.isSnoozed(product(now + DAY), now))
    }

    @Test fun `past timestamp is not snoozed`() {
        assertFalse(SnoozeUtils.isSnoozed(product(now - DAY), now))
    }

    @Test fun `exactly now is not snoozed`() {
        assertFalse(SnoozeUtils.isSnoozed(product(now), now))
    }

    // ---- guard: DROP decision posts nothing while snoozed ----
    private fun dropDecision(p: Product) = AlertDecider.decide(
        prevPrice = 30_000.0,
        newPrice = 26_990.0,
        percent = 3.0,
        absolute = 50.0,
        dropEnabled = true,
        riseEnabled = false,
        targetEnabled = false,
        targetPrice = null,
        targetAlreadyNotified = false,
    )

    @Test fun `DROP on a snoozed product posts nothing`() {
        val p = product(now + 7 * DAY)
        assertEquals(AlertDecision.DROP, dropDecision(p))
        assertFalse(SnoozeUtils.allowPriceAlert(p, now))
    }

    @Test fun `same DROP on an unsnoozed product posts`() {
        val p = product(null)
        assertEquals(AlertDecision.DROP, dropDecision(p))
        assertTrue(SnoozeUtils.allowPriceAlert(p, now))
    }

    @Test fun `expired snooze posts`() {
        val p = product(now - DAY)
        assertEquals(AlertDecision.DROP, dropDecision(p))
        assertTrue(SnoozeUtils.allowPriceAlert(p, now))
    }

    @Test fun `tracker-health notices still post while snoozed`() {
        val snoozed = product(now + 7 * DAY)
        assertTrue(SnoozeUtils.allowTrackerNotice(snoozed, now))
        assertTrue(SnoozeUtils.allowTrackerNotice(product(null), now))
    }
}
