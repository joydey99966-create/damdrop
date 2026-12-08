package com.damdrop.app

import com.damdrop.app.Constants
import com.damdrop.app.data.Product
import com.damdrop.app.data.UrlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Feature 20: unit tests for UrlNormalizer duplicate matching. */
class UrlNormalizerTest {

    private fun product(id: Long, url: String, status: String = Constants.STATUS_TRACKING): Product {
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
            status = status,
        )
    }

    @Test
    fun `same url with trailing slash matches`() {
        val products = listOf(product(1L, "https://example.com/product/"))
        val match = UrlNormalizer.findDuplicateProduct(products, "https://example.com/product/")
        assertNotNull(match)
        assertEquals(1L, match!!.id)
    }

    @Test
    fun `same scheme matches`() {
        val products = listOf(product(1L, "https://example.com/product"))
        val match = UrlNormalizer.findDuplicateProduct(products, "https://example.com/product")
        assertNotNull(match)
        assertEquals(1L, match!!.id)
    }

    @Test
    fun `tracking query parameters stripped`() {
        val products = listOf(product(1L, "https://example.com/product"))
        val match = UrlNormalizer.findDuplicateProduct(products, "https://example.com/product?utm_source=facebook&fbclid=123")
        assertNotNull(match)
        assertEquals(1L, match!!.id)
    }

    @Test
    fun `different product on same shop does not match`() {
        val products = listOf(product(1L, "https://example.com/product-a"))
        val match = UrlNormalizer.findDuplicateProduct(products, "https://example.com/product-b")
        assertNull(match)
    }

    @Test
    fun `same product id on different shop does not match`() {
        val products = listOf(product(1L, "https://example.com/product"))
        val match = UrlNormalizer.findDuplicateProduct(products, "https://other-shop.com/product")
        assertNull(match)
    }

    @Test
    fun `wishlist match also triggers duplicate`() {
        val products = listOf(product(1L, "https://example.com/product", Constants.STATUS_WISHLIST))
        val match = UrlNormalizer.findDuplicateProduct(products, "https://example.com/product")
        assertNotNull(match)
        assertEquals(1L, match!!.id)
    }

    @Test
    fun `most recently added match wins`() {
        val products = listOf(
            product(1L, "https://example.com/product"),
            product(2L, "https://example.com/product"),
        )
        val match = UrlNormalizer.findDuplicateProduct(products, "https://example.com/product")
        assertNotNull(match)
        assertEquals("https://example.com/product", match!!.url)
    }

    @Test
    fun `empty url returns null`() {
        val products = listOf(product(1L, "https://example.com/product"))
        val match = UrlNormalizer.findDuplicateProduct(products, "")
        assertNull(match)
    }

    @Test
    fun `empty product list returns null`() {
        val match = UrlNormalizer.findDuplicateProduct(emptyList(), "https://example.com/product")
        assertNull(match)
    }
}
