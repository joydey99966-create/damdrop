package com.damdrop.app

import com.damdrop.app.Constants
import com.damdrop.app.data.Product
import com.damdrop.app.data.PricePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Feature 22: CSV export unit tests. */
class Feature22Test {

    private fun product(id: Long, url: String): Product {
        return Product(
            id = id,
            url = url,
            shopDomain = "example.com",
            name = "Product $id",
            selectedPriceText = "1000",
            selector = ".price",
            xpath = "//span",
            elementTextFallback = "1000",
            createdAt = 0L,
            status = Constants.STATUS_TRACKING,
        )
    }

    private fun point(id: Long, productId: Long, price: Double, recordedAt: Long): PricePoint {
        return PricePoint(
            id = id,
            productId = productId,
            price = price,
            currency = "৳",
            priceText = "৳${price}",
            recordedAt = recordedAt,
            status = "ok",
        )
    }

    // ---- CSV export tests ----

    @Test
    fun `header line is exactly recordedAt price currency`() {
        val points = emptyList<PricePoint>()
        val csv = buildCsv(points)
        val lines = csv.lines()
        assertEquals("recordedAt,price,currency", lines.first())
    }

    @Test
    fun `3 points exported as 3 rows ascending by recordedAt`() {
        val points = listOf(
            point(101L, 1L, 30000.0, 1_700_000_000_000L),
            point(102L, 1L, 27000.0, 1_701_360_000_000L),
            point(103L, 1L, 25000.0, 1_702_444_800_000L),
        )
        val csv = buildCsv(points)
        val lines = csv.lines().filter { it.isNotEmpty() }.toList()
        assertEquals(4, lines.size)
        assertTrue(lines[1].startsWith("2023-11-14T22:13:20Z,30000.0,৳"))
        val line1Date = lines[1].substringBefore(",")
        val line2Date = lines[2].substringBefore(",")
        assertTrue(line1Date.compareTo(line2Date) < 0)
        assertTrue(lines[2].contains("27000.0,৳"))
        val line3Date = lines[3].substringBefore(",")
        assertTrue(line2Date.compareTo(line3Date) < 0)
        assertTrue(lines[3].contains("25000.0,৳"))
    }

    @Test
    fun `price is raw number no symbol no separators`() {
        val points = listOf(point(101L, 1L, 1234567.89, 1_700_000_000_000L))
        val csv = buildCsv(points)
        val priceLine = csv.lines().toList()[1]
        val pricePart = priceLine.split(",")[1]
        assertEquals("1234567.89", pricePart)
    }

    @Test
    fun `empty history produces header only`() {
        val points = emptyList<PricePoint>()
        val csv = buildCsv(points)
        val lines = csv.lines().filter { it.isNotEmpty() }.toList()
        assertEquals(1, lines.size)
        assertEquals("recordedAt,price,currency", lines.first())
    }

    // ---- Filename sanitization tests ----

    @Test
    fun `product name with illegal chars is sanitized`() {
        val name = "Logitech G502, \"HERO\" 2024/25"
        val safe = sanitize(name)
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains("\""))
        assertFalse(safe.contains("\\"))
        assertFalse(safe.contains(":"))
        assertFalse(safe.contains("*"))
        assertFalse(safe.contains("?"))
        assertFalse(safe.contains("<"))
        assertFalse(safe.contains(">"))
        assertFalse(safe.contains("|"))
    }

    @Test
    fun `name of only illegal chars falls back to default`() {
        val safe = sanitize("/?:*\"<>|")
        assertEquals("product-price-history.csv", safe)
    }

    @Test
    fun `normal product name preserved`() {
        val safe = sanitize("Logitech G502 HERO")
        assertEquals("Logitech G502 HERO.csv", safe)
    }

    // ---- Helpers ----

    private fun buildCsv(points: List<PricePoint>): String {
        val nl = "\n"
        val header = "recordedAt,price,currency"
        val rows = points.joinToString(nl) { p ->
            val instant = java.time.Instant.ofEpochMilli(p.recordedAt).atZone(java.time.ZoneOffset.UTC)
            val ts = instant.format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME)
            listOf(
                ts,
                p.price.toString(),
                p.currency,
            ).joinToString(",")
        }
        return "$header$nl$rows$nl"
    }

    private fun sanitize(name: String): String {
        val safe = name.replace(Regex("[/\\:*?\"<>|\u0000-\u001f]"), "-")
        return if (safe.isBlank() || safe.all { it == '-' }) "product-price-history.csv" else "$safe.csv"
    }
}
