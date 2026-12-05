package com.damdrop.app

import com.damdrop.app.Constants
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.data.YearlySavings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Feature 16 acceptance (a-h): yearly aggregation reuses the stats rules. */
class YearlySavingsTest {

    private val zone = ZoneId.systemDefault()
    private val yearStart = LocalDate.of(2026, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
    private val day = 86_400_000L
    private val inYear = yearStart + 30L * day
    private val lastYear = yearStart - 30L * day
    private val now = yearStart + 300L * day

    private fun product(
        id: Long,
        name: String = "Product $id",
        shop: String = "Shop",
        status: String = Constants.STATUS_TRACKING,
    ) = Product(
        id = id, url = "https://example.com/$id", shopDomain = shop, name = name,
        selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
        createdAt = inYear, status = status,
    )

    private fun points(
        id: Long,
        first: Double,
        current: Double,
        firstAt: Long = inYear,
        currency: String = "৳",
    ) = listOf(
        PricePoint(id = id * 10 + 1, productId = id, price = first, currency = currency, recordedAt = firstAt),
        PricePoint(id = id * 10 + 2, productId = id, price = current, currency = currency, recordedAt = now),
    )

    private fun compute(products: List<Product>, points: List<Pair<Long, List<PricePoint>>>) =
        YearlySavings.compute(products, points.toMap(), yearStart)

    @Test fun `a two drops 30000 to 27000 and 5000 to 4000 save 4000 from 2 products`() {
        val result = compute(
            listOf(product(1), product(2)),
            listOf(1L to points(1, 30_000.0, 27_000.0), 2L to points(2, 5_000.0, 4_000.0)),
        )
        assertEquals(mapOf("৳" to 4_000.0), result.totals)
        assertEquals(2, result.productCount)
        assertEquals(2, result.deals.size)
    }

    @Test fun `b a risen price contributes 0 and is excluded from the top 3`() {
        val result = compute(
            listOf(product(1), product(2)),
            listOf(1L to points(1, 30_000.0, 27_000.0), 2L to points(2, 1_000.0, 1_200.0)),
        )
        assertEquals(mapOf("৳" to 3_000.0), result.totals)
        assertEquals(1, result.productCount)
        assertEquals(1L, result.deals.single().productId)
    }

    @Test fun `c a one-point product is excluded from total count and top 3`() {
        val onePoint = listOf(
            PricePoint(id = 11, productId = 1, price = 10_000.0, currency = "৳", recordedAt = inYear)
        )
        val result = compute(listOf(product(1)), listOf(1L to onePoint))
        assertTrue(result.totals.isEmpty())
        assertEquals(0, result.productCount)
        assertTrue(result.deals.isEmpty())
    }

    @Test fun `d a first point from last year is excluded even if it dropped this year`() {
        val result = compute(
            listOf(product(1), product(2)),
            listOf(
                1L to points(1, 20_000.0, 10_000.0, firstAt = lastYear),
                2L to points(2, 5_000.0, 4_000.0),
            ),
        )
        assertEquals(mapOf("৳" to 1_000.0), result.totals)
        assertEquals(1, result.productCount)
        assertEquals(2L, result.deals.single().productId)
    }

    @Test fun `e no savings this year hides the card - empty result, no zero, no crash`() {
        val result = compute(
            listOf(product(1)),
            listOf(1L to points(1, 1_000.0, 1_100.0)),
        )
        assertTrue(result.totals.isEmpty())
        assertEquals(0, result.productCount)
        assertTrue(result.deals.isEmpty())
    }

    @Test fun `f two currencies stay separate and are never added together`() {
        val result = compute(
            listOf(product(1), product(2)),
            listOf(
                1L to points(1, 30_000.0, 27_000.0, currency = "৳"),
                2L to points(2, 100.0, 55.0, currency = "$"),
            ),
        )
        assertEquals(2, result.totals.size)
        assertEquals(3_000.0, result.totals["৳"] ?: -1.0, 0.0)
        assertEquals(45.0, result.totals["$"] ?: -1.0, 0.0)
    }

    @Test fun `g a wishlist product that dropped is excluded from everything`() {
        val result = compute(
            listOf(product(1), product(2, status = Constants.STATUS_WISHLIST)),
            listOf(
                1L to points(1, 5_000.0, 4_000.0),
                2L to points(2, 9_000.0, 7_000.0),
            ),
        )
        assertEquals(mapOf("৳" to 1_000.0), result.totals)
        assertEquals(1, result.productCount)
        assertEquals(1L, result.deals.single().productId)
    }

    @Test fun `h top 3 uses biggest percent drop, tie breaks on larger saving`() {
        val result = compute(
            listOf(product(1, "Small"), product(2, "Big"), product(3, "Tie A"), product(4, "Tie B")),
            listOf(
                // 1% but ৳1,000 saved
                1L to points(1, 100_000.0, 99_000.0),
                // 50% but only ৳1,000 saved
                2L to points(2, 2_000.0, 1_000.0),
                // exact 20% tie: Tie B saves ৳2,000, Tie A saves ৳500
                3L to points(3, 2_500.0, 2_000.0),
                4L to points(4, 10_000.0, 8_000.0),
            ),
        )
        // 50% first (even though it saves less ৳ than the 1% product);
        // the exact 20% tie is broken by the larger saving (Tie B).
        assertEquals(
            listOf("Big", "Tie B", "Tie A"),
            result.deals.take(3).map { it.name },
        )
        assertEquals(4, result.deals.size)
    }
}
