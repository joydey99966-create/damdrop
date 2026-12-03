package com.damdrop.app

import com.damdrop.app.data.AlertDecider
import com.damdrop.app.data.AlertDecision
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Contract-shaped AlertDecider API (single-decision overload).
 *
 * Requires the AlertDecider patch in docs/VERIFICATION.md: a `decide(old, new,
 * thresholdPercent, thresholdAbsolute, dropEnabled, riseEnabled, targetEnabled,
 * targetPrice, targetNotified): AlertDecision` overload alongside the existing
 * list-returning `decide(prevPrice, newPrice, product, currency, ...)` used by
 * PriceChecker. Precedence: SuspiciousChange (>50%) > TargetReached > Drop/Rise.
 * Thresholds are "either one met" (3% OR ৳50, whichever comes first).
 */
class AlertDeciderContractTest {

    @Test fun `drop 10 percent with 3 percent threshold is Drop`() {
        assertEquals(
            AlertDecision.DROP,
            AlertDecider.decide(1_000.0, 900.0, 3.0, 50.0, true, true, false, null, false),
        )
    }

    @Test fun `drop 1 percent and 20 taka below both thresholds is None`() {
        assertEquals(
            AlertDecision.NONE,
            AlertDecider.decide(2_000.0, 1_980.0, 3.0, 50.0, true, true, false, null, false),
        )
    }

    @Test fun `drop of 50 absolute meets the threshold even when percent is small`() {
        assertEquals(
            AlertDecision.DROP,
            AlertDecider.decide(10_000.0, 9_950.0, 3.0, 50.0, true, true, false, null, false),
        )
    }

    @Test fun `rise with rise disabled is None`() {
        assertEquals(
            AlertDecision.NONE,
            AlertDecider.decide(100.0, 110.0, 3.0, 50.0, true, false, false, null, false),
        )
    }

    @Test fun `rise with rise enabled is Rise`() {
        assertEquals(
            AlertDecision.RISE,
            AlertDecider.decide(100.0, 110.0, 3.0, 50.0, true, true, false, null, false),
        )
    }

    @Test fun `target reached is TargetReached`() {
        assertEquals(
            AlertDecision.TARGET_REACHED,
            AlertDecider.decide(100.0, 90.0, 3.0, 50.0, true, true, true, 90.0, false),
        )
    }

    @Test fun `target reached on the first ever check with no previous price is TargetReached`() {
        assertEquals(
            AlertDecision.TARGET_REACHED,
            AlertDecider.decide(null, 90.0, 3.0, 50.0, true, true, true, 90.0, false),
        )
    }

    @Test fun `change over 50 percent is SuspiciousChange not Drop`() {
        assertEquals(
            AlertDecision.SUSPICIOUS_CHANGE,
            AlertDecider.decide(100.0, 40.0, 3.0, 50.0, true, true, false, null, false),
        )
        assertEquals(
            AlertDecision.SUSPICIOUS_CHANGE,
            AlertDecider.decide(100.0, 200.0, 3.0, 50.0, true, true, false, null, false),
        )
    }

    @Test fun `target already notified is None when nothing else fires`() {
        assertEquals(
            AlertDecision.NONE,
            AlertDecider.decide(100.0, 99.0, 3.0, 50.0, true, true, true, 100.0, true),
        )
    }

    @Test fun `unchanged price is None`() {
        assertEquals(
            AlertDecision.NONE,
            AlertDecider.decide(100.0, 100.0, 3.0, 50.0, true, true, true, 100.0, false),
        )
    }
}
