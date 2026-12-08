package com.damdrop.app

import com.damdrop.app.util.MoneyFormatter
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * MoneyFormatter.formatPercent keeps the sign (audit #9 E20): a rise is never
 * shown as a discount. Explicit Locale.US so the test is deterministic.
 */
class MoneyFormatterTest {

    @Test fun `formatPercent keeps a negative sign`() {
        assertEquals("-12.5%", MoneyFormatter.formatPercent(-12.5, Locale.US))
    }

    @Test fun `formatPercent keeps a positive value unchanged`() {
        assertEquals("12.5%", MoneyFormatter.formatPercent(12.5, Locale.US))
        assertEquals("0%", MoneyFormatter.formatPercent(0.0, Locale.US))
    }
}
