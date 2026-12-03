package com.damdrop.app

import com.damdrop.app.data.CouponImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Coupons from a local file (feature 10 acceptance cases a-f, plus the blocklist count).
 * Synthetic JSON only — no file picker, no network, no real codes.
 */
class CouponImporterTest {

    private val today = LocalDate.of(2026, 12, 3)
    private val tracked = setOf("Daraz", "Star Tech")

    @Test fun `a valid Daraz code shows`() {
        val json = """[{"shop": "Daraz", "code": "EXAMPLE10", "title": "10% off electronics", "expiry": "2026-12-31"}]"""
        val (coupons, result) = CouponImporter.parseAndFilter(json, tracked, today = today)
        assertEquals(1, result.imported)
        assertEquals(0, result.skipped)
        assertEquals(0, result.expired)
        assertEquals(0, result.blocked)
        assertEquals(0, result.hiddenNoShop)
        assertEquals("EXAMPLE10", coupons[0].code)
        assertEquals("Daraz", coupons[0].shop)
        assertEquals(LocalDate.of(2026, 12, 31), coupons[0].expiry)
    }

    @Test fun `b code expired yesterday is hidden`() {
        val json = """[{"shop": "Daraz", "code": "OLD10", "title": "old", "expiry": "2026-12-02"}]"""
        val (coupons, result) = CouponImporter.parseAndFilter(json, tracked, today = today)
        assertTrue(coupons.isEmpty())
        assertEquals(0, result.imported)
        assertEquals(1, result.expired)
    }

    @Test fun `c untracked shop is stored but hidden and counted`() {
        val json = """[{"shop": "Chaldal", "code": "FRESH50", "title": "groceries", "expiry": "2026-12-31"}]"""
        val (coupons, result) = CouponImporter.parseAndFilter(json, tracked, today = today)
        assertTrue(coupons.isEmpty())
        assertEquals(0, result.imported)
        assertEquals(1, result.hiddenNoShop)
    }

    @Test fun `d entry without a code is skipped and no code is invented`() {
        val json = """[{"shop": "Daraz", "title": "10% off, no code written"}]"""
        val (coupons, result) = CouponImporter.parseAndFilter(json, tracked, today = today)
        assertTrue(coupons.isEmpty())
        assertEquals(1, result.skipped)
        assertEquals(0, result.imported)
    }

    @Test fun `d entry without a shop is skipped too`() {
        val json = """[{"code": "NOCODE10", "title": "no shop written"}]"""
        val (_, result) = CouponImporter.parseAndFilter(json, tracked, today = today)
        assertEquals(1, result.skipped)
    }

    @Test fun `e duplicate shop plus code keeps the later expiry only`() {
        val json = """
            [
              {"shop": "Daraz", "code": "DUP10", "title": "first", "expiry": "2026-12-10"},
              {"shop": "daraz", "code": "dup10", "title": "second", "expiry": "2026-12-31"}
            ]
        """.trimIndent()
        val (coupons, result) = CouponImporter.parseAndFilter(json, tracked, today = today)
        assertEquals(1, result.imported)
        assertEquals(1, coupons.size)
        assertEquals(LocalDate.of(2026, 12, 31), coupons[0].expiry)
    }

    @Test fun `f broken file throws and old coupons stay untouched`() {
        // The importer throws IllegalArgumentException; the caller must change nothing.
        assertThrows(IllegalArgumentException::class.java) {
            CouponImporter.parseAndFilter("this is plain text, not JSON", tracked, today = today)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CouponImporter.parseAndFilter("""{"shop": "Daraz"}""", tracked, today = today)
        }
    }

    @Test fun `blocked code is hidden and counted as blocked`() {
        val json = """[{"shop": "Daraz", "code": "EXAMPLE10", "title": "10% off", "expiry": "2026-12-31"}]"""
        val blocked = setOf("daraz" to "EXAMPLE10")
        val (coupons, result) = CouponImporter.parseAndFilter(json, tracked, blocked, today)
        assertTrue(coupons.isEmpty())
        assertEquals(0, result.imported)
        assertEquals(1, result.blocked)
    }

    @Test fun `code with no expiry is treated as still running`() {
        val json = """[{"shop": "Star Tech", "code": "NOEXP", "title": "no expiry given"}]"""
        val (coupons, result) = CouponImporter.parseAndFilter(json, tracked, today = today)
        assertEquals(1, result.imported)
        assertEquals(null, coupons[0].expiry)
    }
}
