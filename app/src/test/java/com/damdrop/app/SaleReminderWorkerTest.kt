package com.damdrop.app

import com.damdrop.app.Constants
import com.damdrop.app.data.Product
import com.damdrop.app.data.SaleEvent
import com.damdrop.app.worker.matchingBuyListProducts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Feature 18: pure buy-list matching, unit-testable without Android or Room. */
class SaleReminderWorkerTest {

    private fun buyListProduct(
        id: Long,
        name: String = "Product $id",
        shop: String = "daraz.com.bd",
        status: String = Constants.STATUS_TRACKING,
        paused: Boolean = false,
    ) = Product(
        id = id, url = "https://example.com/$id", shopDomain = shop, name = name,
        selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
        createdAt = 0L, status = status, isBuyList = true, paused = paused,
    )

    private fun wishlistProduct(
        id: Long,
        name: String = "Wish $id",
        shop: String = "daraz.com.bd",
    ) = Product(
        id = id, url = "https://example.com/$id", shopDomain = shop, name = name,
        selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
        createdAt = 0L, status = Constants.STATUS_WISHLIST, isBuyList = true,
    )

    private fun notBuyListProduct(id: Long, shop: String = "daraz.com.bd") = Product(
        id = id, url = "https://example.com/$id", shopDomain = shop, name = "NotBL $id",
        selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
        createdAt = 0L, status = Constants.STATUS_TRACKING, isBuyList = false,
    )

    private fun darazEvent() = SaleEvent(id = 1L, name = "Daraz 11.11", month = 11, day = 11, shop = "Daraz")
    private fun allShopsEvent() = SaleEvent(id = 2L, name = "Black Friday", month = 11, day = 29, shop = "All shops")
    private fun startechEvent() = SaleEvent(id = 3L, name = "Star Tech Fair", month = 10, day = 5, shop = "Star Tech")

    @Test fun `a daraz event counts only daraz buy-list products`() {
        val products = listOf(
            buyListProduct(1L, shop = "daraz.com.bd"),
            buyListProduct(2L, shop = "daraz.com.bd"),
            buyListProduct(3L, shop = "daraz.com.bd"),
            buyListProduct(4L, shop = "startech.com.bd"),
        )
        assertEquals(3, matchingBuyListProducts(darazEvent(), products).size)
    }

    @Test fun `b all-shops event counts buy-list products across all shops`() {
        val products = listOf(
            buyListProduct(1L, shop = "daraz.com.bd"),
            buyListProduct(2L, shop = "startech.com.bd"),
            buyListProduct(3L, shop = "dazzle.com.bd"),
        )
        assertEquals(3, matchingBuyListProducts(allShopsEvent(), products).size)
    }

    @Test fun `c no matching buy-list product returns empty`() {
        val products = listOf(
            buyListProduct(1L, shop = "startech.com.bd"),
            buyListProduct(2L, shop = "dazzle.com.bd"),
        )
        assertTrue(matchingBuyListProducts(darazEvent(), products).isEmpty())
    }

    @Test fun `d a wishlist product is never counted`() {
        val products = listOf(
            buyListProduct(1L, shop = "daraz.com.bd"),
            wishlistProduct(2L, shop = "daraz.com.bd"),
        )
        assertEquals(1, matchingBuyListProducts(darazEvent(), products).size)
        assertEquals(1L, matchingBuyListProducts(darazEvent(), products)[0].id)
    }

    @Test fun `e a paused buy-list product is counted`() {
        val products = listOf(
            buyListProduct(1L, shop = "daraz.com.bd", paused = true),
            buyListProduct(2L, shop = "daraz.com.bd", paused = false),
        )
        assertEquals(2, matchingBuyListProducts(darazEvent(), products).size)
    }

    @Test fun `f a product not on the buy list is excluded`() {
        val products = listOf(
            buyListProduct(1L, shop = "daraz.com.bd"),
            notBuyListProduct(2L, shop = "daraz.com.bd"),
        )
        assertEquals(1, matchingBuyListProducts(darazEvent(), products).size)
    }

    @Test fun `g startech event matches startech domain variants`() {
        val products = listOf(
            buyListProduct(1L, shop = "startech.com.bd"),
            buyListProduct(2L, shop = "startech.com.bd"),
            buyListProduct(3L, shop = "daraz.com.bd"),
        )
        assertEquals(2, matchingBuyListProducts(startechEvent(), products).size)
    }
}
