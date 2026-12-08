package com.damdrop.app

import com.damdrop.app.data.BiggestDropCalculator
import com.damdrop.app.data.PricePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Biggest drop today (feature 03 acceptance cases a-f). "Today" starts at local midnight
 * (device timezone); yesterday's points are 1 hour before midnight, today's are after it.
 */
class BiggestDropCalculatorTest {

    private val hour = 3_600_000L
    private val todayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault())
        .toInstant().toEpochMilli()

    private fun points(productId: Long, vararg atPrice: Pair<Long, Double>): List<PricePoint> =
        atPrice.mapIndexed { index, (at, price) ->
            PricePoint(id = productId * 100 + index, productId = productId, price = price,
                currency = "৳", recordedAt = at)
        }

    private fun byProduct(vararg idToPoints: Pair<Long, List<PricePoint>>): Map<Long, List<PricePoint>> =
        idToPoints.toMap()

    @Test fun `a A dropped 12 percent vs B 5 percent shows A`() {
        val data = byProduct(
            1L to points(1, (todayStart - hour) to 34_000.0, (todayStart + hour) to 29_920.0),
            2L to points(2, (todayStart - hour) to 10_000.0, (todayStart + hour) to 9_500.0),
        )
        val best = BiggestDropCalculator.find(data, todayStart)!!
        assertEquals(1L, best.productId)
        assertEquals(12.0, best.dropPercent, 0.001)
        assertEquals(4_080.0, best.dropAmount, 0.001)
    }

    @Test fun `b C not checked today is excluded even though its last price is lower`() {
        val data = byProduct(
            3L to points(3, (todayStart - 2 * hour) to 20_000.0, (todayStart - hour) to 15_000.0),
        )
        assertNull(BiggestDropCalculator.find(data, todayStart))
        assertTrue(BiggestDropCalculator.rankToday(data, todayStart).isEmpty())
    }

    @Test fun `c D added today first 30000 at 10am now 27000 counts as 10 percent`() {
        val data = byProduct(
            4L to points(4, (todayStart + hour) to 30_000.0, (todayStart + 2 * hour) to 27_000.0),
        )
        val best = BiggestDropCalculator.find(data, todayStart)!!
        assertEquals(4L, best.productId)
        assertEquals(30_000.0, best.baseline, 0.001)
        assertEquals(10.0, best.dropPercent, 0.001)
    }

    @Test fun `d nothing dropped today returns null and empty`() {
        val data = byProduct(
            1L to points(1, (todayStart - hour) to 10_000.0, (todayStart + hour) to 10_000.0),
            2L to points(2, (todayStart - hour) to 10_000.0, (todayStart + hour) to 11_000.0),
        )
        assertNull(BiggestDropCalculator.find(data, todayStart))
        assertTrue(BiggestDropCalculator.rankToday(data, todayStart).isEmpty())
    }

    @Test fun `e tie on percent larger taka amount wins`() {
        val data = byProduct(
            1L to points(1, (todayStart - hour) to 10_000.0, (todayStart + hour) to 9_000.0),
            2L to points(2, (todayStart - hour) to 50_000.0, (todayStart + hour) to 45_000.0),
        )
        val ranked = BiggestDropCalculator.rankToday(data, todayStart)
        assertEquals(2L, ranked.first().productId)
        assertEquals(10.0, ranked.first().dropPercent, 0.001)
        assertEquals(5_000.0, ranked.first().dropAmount, 0.001)
        assertEquals(1L, ranked.last().productId)
    }

    @Test fun `f price rose today is excluded`() {
        val data = byProduct(
            1L to points(1, (todayStart - hour) to 10_000.0, (todayStart + hour) to 12_000.0),
        )
        assertNull(BiggestDropCalculator.find(data, todayStart))
    }

    @Test fun `three-arg rankToday attaches product names for the weekly digest`() {
        val data = byProduct(
            1L to points(1, (todayStart - hour) to 34_000.0, (todayStart + hour) to 29_920.0),
        )
        val products = listOf(
            com.damdrop.app.data.Product(
                id = 1, url = "https://example.com/1", shopDomain = "Daraz", name = "Redmi Phone",
                selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "", createdAt = 0,
            ),
        )
        val ranked = BiggestDropCalculator.rankToday(data, products, todayStart)
        assertEquals(1, ranked.size)
        assertEquals("Redmi Phone", ranked[0].name)
        assertEquals(12.0, ranked[0].dropPercent, 0.001)
    }

    @Test fun `three-arg rankToday excludes wishlist products (audit 10 L15)`() {
        val data = byProduct(
            1L to points(1, (todayStart - hour) to 10_000.0, (todayStart + hour) to 9_000.0),
            2L to points(2, (todayStart - hour) to 10_000.0, (todayStart + hour) to 9_000.0),
        )
        val products = listOf(
            com.damdrop.app.data.Product(
                id = 1, url = "https://example.com/1", shopDomain = "Daraz", name = "Tracked",
                selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "", createdAt = 0,
            ),
            com.damdrop.app.data.Product(
                id = 2, url = "https://example.com/2", shopDomain = "Daraz", name = "Wishlist",
                selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "", createdAt = 0,
                status = Constants.STATUS_WISHLIST,
            ),
        )
        val ranked = BiggestDropCalculator.rankToday(data, products, todayStart)
        assertEquals(1, ranked.size)
        assertEquals(1L, ranked[0].productId)
    }
}
