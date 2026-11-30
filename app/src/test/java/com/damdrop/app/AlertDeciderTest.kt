package com.damdrop.app

import com.damdrop.app.data.AlertDecider
import com.damdrop.app.data.AlertType
import com.damdrop.app.data.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertDeciderTest {

    private fun product(
        drop: Boolean = true, rise: Boolean = true, targetEnabled: Boolean = true,
        target: Double? = null, pct: Double = 3.0, abs: Double = 50.0,
    ) = Product(
        id = 1, url = "u", shopDomain = "s", name = "n", selectedPriceText = "",
        selector = "", xpath = "", elementTextFallback = "", createdAt = 0,
        alertDropEnabled = drop, alertRiseEnabled = rise, alertTargetEnabled = targetEnabled,
        targetPrice = target, thresholdPercent = pct, thresholdAbsolute = abs,
    )

    @Test fun `unchanged price then no alert`() {
        assertTrue(AlertDecider.decide(100.0, 100.0, product(), "৳").isEmpty())
    }

    @Test fun `small change below threshold then no alert`() {
        // 1% drop, under 3% and under 50
        assertTrue(AlertDecider.decide(100.0, 99.0, product(), "৳").isEmpty())
    }

    @Test fun `drop 3 percent then DROP`() {
        val e = AlertDecider.decide(100.0, 97.0, product(), "৳")
        assertEquals(1, e.count { it.type == AlertType.DROP })
    }

    @Test fun `drop 50 absolute (currency) whichever first then DROP even if pct small`() {
        // from 10000 to 9950: 0.5% but 50 absolute
        val e = AlertDecider.decide(10000.0, 9950.0, product(), "৳")
        assertEquals(1, e.count { it.type == AlertType.DROP })
    }

    @Test fun `rise threshold then RISE`() {
        val e = AlertDecider.decide(100.0, 103.0, product(), "৳")
        assertEquals(1, e.count { it.type == AlertType.RISE })
    }

    @Test fun `drop disabled then no DROP`() {
        val e = AlertDecider.decide(100.0, 50.0, product(drop = false), "৳")
        assertTrue(e.none { it.type == AlertType.DROP })
    }

    @Test fun `rise disabled then no RISE`() {
        val e = AlertDecider.decide(100.0, 200.0, product(rise = false), "৳")
        assertTrue(e.none { it.type == AlertType.RISE })
    }

    @Test fun `target reached first time then TARGET once`() {
        val p = product(target = 90.0)
        val e = AlertDecider.decide(100.0, 89.0, p, "৳", targetAlreadyNotified = false)
        assertEquals(1, e.count { it.type == AlertType.TARGET })
        // already notified then no repeat
        val e2 = AlertDecider.decide(89.0, 88.0, p, "৳", targetAlreadyNotified = true)
        assertTrue(e2.none { it.type == AlertType.TARGET })
    }

    @Test fun `target not reached then no TARGET`() {
        val e = AlertDecider.decide(100.0, 95.0, product(target = 90.0), "৳")
        assertTrue(e.none { it.type == AlertType.TARGET })
    }

    @Test fun `no target set then no TARGET`() {
        assertTrue(AlertDecider.decide(100.0, 1.0, product(target = null), "৳").none { it.type == AlertType.TARGET })
    }

    @Test fun `target disabled then no TARGET`() {
        assertTrue(AlertDecider.decide(100.0, 1.0, product(targetEnabled = false, target = 90.0), "৳").none { it.type == AlertType.TARGET })
    }

    @Test fun `no previous price then no DROP or RISE`() {
        val e = AlertDecider.decide(null, 50.0, product(), "৳")
        assertTrue(e.none { it.type == AlertType.DROP || it.type == AlertType.RISE })
    }
}

