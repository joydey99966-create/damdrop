package com.damdrop.app

import com.damdrop.app.data.BuyListTotals
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Buy-list totals (feature 08 acceptance cases a-d), via the pure [BuyListTotals] helper.
 * "Before" is the first-tracked price; a 1-point product has before == now (saved 0).
 * Saved may be negative when prices rose — it is reported honestly, never hidden.
 */
class BuyListCalculatorTest {

    private fun product(id: Long, isBuyList: Boolean = true, status: String = "TRACKING") =
        Product(
            id = id, url = "https://example.com/$id", shopDomain = "Daraz", name = "Product $id",
            selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
            createdAt = 0, status = status, isBuyList = isBuyList,
        )

    private fun points(productId: Long, vararg atPrice: Pair<Long, Double>, currency: String = "৳") =
        atPrice.mapIndexed { index, (at, price) ->
            PricePoint(id = productId * 10 + index, productId = productId, price = price,
                currency = currency, recordedAt = at)
        }

    @Test fun `a totals now 31000 before 35000 saved 4000`() {
        val products = listOf(product(1), product(2), product(3, isBuyList = false))
        val byProduct = mapOf(
            1L to points(1, 1000L to 30_000.0, 2000L to 27_000.0),
            2L to points(2, 1000L to 5_000.0, 2000L to 4_000.0),
            3L to points(3, 1000L to 99_000.0, 2000L to 1_000.0), // not on the buy list: ignored
        )
        val totals = BuyListTotals.compute(products, byProduct)
        assertEquals(1, totals.size)
        val taka = totals["৳"]!!
        assertEquals(31_000.0, taka.now, 0.001)
        assertEquals(35_000.0, taka.before, 0.001)
        assertEquals(4_000.0, taka.saved, 0.001)
    }

    @Test fun `b rose product counts saved as minus 1000`() {
        val products = listOf(product(1))
        val byProduct = mapOf(1L to points(1, 1000L to 10_000.0, 2000L to 11_000.0))
        val totals = BuyListTotals.compute(products, byProduct)
        val taka = totals["৳"]!!
        assertEquals(11_000.0, taka.now, 0.001)
        assertEquals(10_000.0, taka.before, 0.001)
        assertEquals(-1_000.0, taka.saved, 0.001)
    }

    @Test fun `c one-point product has before equal to current and saved zero`() {
        val products = listOf(product(1))
        val byProduct = mapOf(1L to points(1, 1000L to 7_500.0))
        val totals = BuyListTotals.compute(products, byProduct)
        val taka = totals["৳"]!!
        assertEquals(7_500.0, taka.now, 0.001)
        assertEquals(7_500.0, taka.before, 0.001)
        assertEquals(0.0, taka.saved, 0.001)
    }

    @Test fun `d two currencies give separate totals`() {
        val products = listOf(product(1), product(2))
        val byProduct = mapOf(
            1L to points(1, 1000L to 30_000.0, 2000L to 27_000.0, currency = "৳"),
            2L to points(2, 1000L to 100.0, 2000L to 90.0, currency = "$"),
        )
        val totals = BuyListTotals.compute(products, byProduct)
        assertEquals(2, totals.size)
        assertEquals(27_000.0, totals["৳"]!!.now, 0.001)
        assertEquals(30_000.0, totals["৳"]!!.before, 0.001)
        assertEquals(3_000.0, totals["৳"]!!.saved, 0.001)
        assertEquals(90.0, totals["$"]!!.now, 0.001)
        assertEquals(100.0, totals["$"]!!.before, 0.001)
        assertEquals(10.0, totals["$"]!!.saved, 0.001)
    }

    @Test fun `wishlist product flagged buy-list is never counted`() {
        val products = listOf(product(1, status = "WISHLIST"))
        val byProduct = mapOf(1L to points(1, 1000L to 30_000.0, 2000L to 1_000.0))
        assertTrue(BuyListTotals.compute(products, byProduct).isEmpty())
    }
}
