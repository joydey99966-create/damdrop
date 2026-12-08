package com.damdrop.app

import com.damdrop.app.ui.theme.isDarkNow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Feature 21: pure schedule evaluation tests. */
class ThemeScheduleTest {

    // Default window: 18:00-06:00 (overnight)
    @Test
    fun `default window before start is light`() {
        assertFalse(isDarkNow(17 * 60 + 59, 18 * 60, 6 * 60))
    }

    @Test
    fun `default window at start is dark`() {
        assertTrue(isDarkNow(18 * 60, 18 * 60, 6 * 60))
    }

    @Test
    fun `default window before end is dark`() {
        assertTrue(isDarkNow(5 * 60 + 59, 18 * 60, 6 * 60))
    }

    @Test
    fun `default window at end is light`() {
        assertFalse(isDarkNow(6 * 60, 18 * 60, 6 * 60))
    }

    // Daytime window: 09:00-17:00
    @Test
    fun `daytime window before start is light`() {
        assertFalse(isDarkNow(8 * 60 + 59, 9 * 60, 17 * 60))
    }

    @Test
    fun `daytime window at start is dark`() {
        assertTrue(isDarkNow(9 * 60, 9 * 60, 17 * 60))
    }

    @Test
    fun `daytime window before end is dark`() {
        assertTrue(isDarkNow(16 * 60 + 59, 9 * 60, 17 * 60))
    }

    @Test
    fun `daytime window at end is light`() {
        assertFalse(isDarkNow(17 * 60, 9 * 60, 17 * 60))
    }

    // Overnight window edge cases
    @Test
    fun `overnight late evening is dark`() {
        assertTrue(isDarkNow(23 * 60 + 30, 18 * 60, 6 * 60))
    }

    @Test
    fun `overnight midnight is dark`() {
        assertTrue(isDarkNow(0, 18 * 60, 6 * 60))
    }

    @Test
    fun `overnight just after midnight is dark`() {
        assertTrue(isDarkNow(1, 18 * 60, 6 * 60))
    }

    // Degenerate window: start == end means always dark
    @Test
    fun `degenerate window dark all day`() {
        assertTrue(isDarkNow(0, 12 * 60, 12 * 60))
        assertTrue(isDarkNow(12 * 60, 12 * 60, 12 * 60))
        assertTrue(isDarkNow(23 * 60, 12 * 60, 12 * 60))
    }

    // End minute is exclusive
    @Test
    fun `end minute is exclusive`() {
        // 18:00-06:00 window: 05:59 dark, 06:00 light
        assertTrue(isDarkNow(5 * 60 + 59, 18 * 60, 6 * 60))
        assertFalse(isDarkNow(6 * 60, 18 * 60, 6 * 60))
    }

    // Overnight window wraps midnight
    @Test
    fun `overnight wraps midnight`() {
        // 22:00-04:00 window
        assertTrue(isDarkNow(22 * 60, 22 * 60, 4 * 60))   // start
        assertTrue(isDarkNow(23 * 60, 22 * 60, 4 * 60))   // middle of night
        assertTrue(isDarkNow(0, 22 * 60, 4 * 60))         // midnight
        assertTrue(isDarkNow(3 * 60 + 59, 22 * 60, 4 * 60)) // just before end
        assertFalse(isDarkNow(4 * 60, 22 * 60, 4 * 60))   // end (exclusive)
        assertFalse(isDarkNow(5 * 60, 22 * 60, 4 * 60))   // after end
        assertFalse(isDarkNow(21 * 60 + 59, 22 * 60, 4 * 60)) // before start
    }
}
