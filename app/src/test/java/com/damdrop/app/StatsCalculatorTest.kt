package com.damdrop.app

import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.data.StatsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Stats dashboard (feature 07 acceptance cases a-g). Computed from Product + price points.
 * First points sit 1 hour into the current month (always in-month); current points sit
 * 3 hours into today — so the "this month" split is independent of the day the test runs.
 */
class StatsCalculatorTest {

    private val zone = ZoneId.systemDefault()
    private val todayStart = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
    private val monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
    private val hour = 3_600_000L
    private val firstAt = monthStart + hour
    private val currentAt = todayStart + 3 * hour

    private fun product(
        id: Long, shop: String = "Daraz", status: String = "TRACKING", isBuyList: Boolean = false,
    ) = Product(
        id = id, url = "https://example.com/$id", shopDomain = shop, name = "Product $id",
        selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
        createdAt = 0, status = status, isBuyList = isBuyList,
    )

    private fun points(productId: Long, first: Double, current: Double, currency: String = "৳") =
        listOf(
            PricePoint(id = productId * 10 + 1, productId = productId, price = first, currency = currency, recordedAt = firstAt),
            PricePoint(id = productId * 10 + 2, productId = productId, price = current, currency = currency, recordedAt = currentAt),
        )

    @Test fun `a two drops 30000 to 27000 and 5000 to 4000 save 4000 with 15 percent average`() {
        val products = listOf(product(1), product(2))
        val byProduct = mapOf(1L to points(1, 30_000.0, 27_000.0), 2L to points(2, 5_000.0, 4_000.0))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(mapOf("৳" to 4_000.0), stats.savedAllTime)
        assertEquals(mapOf("৳" to 4_000.0), stats.savedThisMonth)
        assertEquals(15.0, stats.averageDiscountPercent!!, 0.001)
        assertEquals(2, stats.productsTracked)
        assertTrue(stats.checkedToday >= 2)
        assertEquals("Daraz", stats.mostTrackedShop)
        assertEquals(2L, stats.bestDeal!!.productId)
        assertEquals(20.0, stats.bestDeal.dropPercent, 0.001)
    }

    @Test fun `b rose product contributes 0 and is excluded from the average`() {
        val products = listOf(product(1), product(2))
        val byProduct = mapOf(1L to points(1, 30_000.0, 27_000.0), 2L to points(2, 10_000.0, 11_000.0))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(mapOf("৳" to 3_000.0), stats.savedAllTime)
        assertEquals(10.0, stats.averageDiscountPercent!!, 0.001)
        assertEquals(1L, stats.bestDeal!!.productId)
    }

    @Test fun `c one-point product is excluded from every stat`() {
        val products = listOf(product(1))
        val byProduct = mapOf(1L to listOf(
            PricePoint(id = 11, productId = 1, price = 10_000.0, currency = "৳", recordedAt = currentAt),
        ))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(0, stats.productsTracked)
        assertTrue(stats.savedAllTime.isEmpty())
        assertTrue(stats.savedThisMonth.isEmpty())
        assertNull(stats.averageDiscountPercent)
        assertNull(stats.bestDeal)
        assertNull(stats.mostTrackedShop)
        assertEquals(0, stats.checkedToday)
    }

    @Test fun `d best deal is the biggest percent drop not the biggest taka drop`() {
        val products = listOf(product(1), product(2))
        val byProduct = mapOf(1L to points(1, 100_000.0, 90_000.0), 2L to points(2, 1_000.0, 800.0))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(2L, stats.bestDeal!!.productId)
        assertEquals(20.0, stats.bestDeal.dropPercent, 0.001)
        assertEquals(200.0, stats.bestDeal.dropAmount, 0.001)
    }

    @Test fun `e no products is empty and zeros with no crash`() {
        val stats = StatsCalculator.compute(emptyList(), emptyMap(), todayStart, monthStart)
        assertTrue(stats.savedAllTime.isEmpty())
        assertTrue(stats.savedThisMonth.isEmpty())
        assertEquals(0, stats.productsTracked)
        assertEquals(0, stats.wishlistCount)
        assertEquals(0, stats.checkedToday)
        assertNull(stats.averageDiscountPercent)
        assertNull(stats.mostTrackedShop)
        assertNull(stats.bestDeal)
    }

    @Test fun `f two currencies give separate totals never added together`() {
        val products = listOf(product(1), product(2))
        val byProduct = mapOf(1L to points(1, 30_000.0, 27_000.0, "৳"), 2L to points(2, 100.0, 90.0, "$"))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(mapOf("৳" to 3_000.0, "$" to 10.0), stats.savedAllTime)
        assertEquals(10.0, stats.averageDiscountPercent!!, 0.001)
    }

    @Test fun `g wishlist product is excluded from every stat`() {
        val products = listOf(product(1), product(2, status = "WISHLIST"))
        val byProduct = mapOf(1L to points(1, 30_000.0, 27_000.0), 2L to points(2, 5_000.0, 1_000.0))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(1, stats.productsTracked)
        assertEquals(1, stats.wishlistCount)
        assertEquals(mapOf("৳" to 3_000.0), stats.savedAllTime)
        assertEquals(10.0, stats.averageDiscountPercent!!, 0.001)
        assertEquals(1L, stats.bestDeal!!.productId)
    }

    @Test fun `checked today counts only points recorded today`() {
        val products = listOf(product(1))
        val byProduct = mapOf(1L to listOf(
            PricePoint(id = 11, productId = 1, price = 30_000.0, currency = "৳", recordedAt = todayStart - hour),
            PricePoint(id = 12, productId = 1, price = 27_000.0, currency = "৳", recordedAt = todayStart + hour),
        ))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(1, stats.checkedToday)
        assertEquals(mapOf("৳" to 3_000.0), stats.savedAllTime)
    }

    @Test fun `most tracked shop tie goes to the alphabetically first shop`() {
        val products = listOf(product(1, shop = "Star Tech"), product(2, shop = "Daraz"))
        val byProduct = mapOf(1L to points(1, 10_000.0, 9_000.0), 2L to points(2, 10_000.0, 9_000.0))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals("Daraz", stats.mostTrackedShop)
    }

    @Test fun `blank shop domain never wins most tracked shop`() {
        val products = listOf(product(1, shop = ""), product(2, shop = "Daraz"))
        val byProduct = mapOf(1L to points(1, 10_000.0, 9_000.0), 2L to points(2, 10_000.0, 9_000.0))
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals("Daraz", stats.mostTrackedShop)
    }

    @Test fun `best deal tie across currencies keeps the first candidate`() {
        // Both drop exactly 10%, but the amounts are in different currencies
        // ($10 vs ৳100) and cannot be compared — the larger-amount tie-break
        // must not fire across currencies.
        val products = listOf(product(1), product(2))
        val byProduct = mapOf(
            1L to points(1, 100.0, 90.0, "$"),
            2L to points(2, 1_000.0, 900.0, "৳"),
        )
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(1L, stats.bestDeal!!.productId)
        assertEquals(10.0, stats.bestDeal.dropPercent, 0.001)
    }

    @Test fun `best deal tie in the same currency goes to the larger saving`() {
        val products = listOf(product(1), product(2))
        val byProduct = mapOf(
            1L to points(1, 100.0, 90.0),
            2L to points(2, 1_000.0, 900.0),
        )
        val stats = StatsCalculator.compute(products, byProduct, todayStart, monthStart)
        assertEquals(2L, stats.bestDeal!!.productId)
        assertEquals(100.0, stats.bestDeal.dropAmount, 0.001)
    }
}
