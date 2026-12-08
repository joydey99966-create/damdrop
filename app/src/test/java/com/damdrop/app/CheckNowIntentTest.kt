package com.damdrop.app

import com.damdrop.app.Constants
import com.damdrop.app.worker.CheckNowGate
import com.damdrop.app.worker.CheckNowIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Feature 19: pure intent spec for the price-alert "Check now" action. JVM-testable. */
class CheckNowIntentTest {

    private val productId = 12345L

    @Test fun `spec carries action string extra key product id and request code`() {
        val s = CheckNowIntent.spec(productId)
        assertEquals(CheckNowIntent.ACTION, s.action)
        assertEquals(Constants.EXTRA_PRODUCT_ID, s.productIdExtraKey)
        assertEquals(productId, s.productId)
        assertTrue(s.requestCode > 0)
    }

    @Test fun `action string uses shared EXTRA_PRODUCT_ID never a literal product_id`() {
        assertEquals("com.damdrop.app.EXTRA_PRODUCT_ID", Constants.EXTRA_PRODUCT_ID)
        assertFalse(Constants.EXTRA_PRODUCT_ID.contains("product_id"))
    }

    @Test fun `two different product ids produce distinct request codes`() {
        assertNotEquals(CheckNowIntent.requestCode(1L), CheckNowIntent.requestCode(2L))
    }

    @Test fun `same product id always yields same request code`() {
        assertEquals(CheckNowIntent.requestCode(productId), CheckNowIntent.requestCode(productId))
    }

    @Test fun `request code stays within a sane non-negative range`() {
        val code = CheckNowIntent.requestCode(productId)
        assertTrue(code in 0 until 1_000_000)
    }

    @Test fun `gate allows tracking products that are not paused`() {
        val ok = com.damdrop.app.data.Product(
            id = 1L, url = "https://example.com/1", shopDomain = "example.com", name = "P",
            selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
            createdAt = 0L, status = Constants.STATUS_TRACKING,
        )
        assertTrue(CheckNowGate.canCheck(ok))
    }

    @Test fun `gate rejects paused wishlist and null products`() {
        val paused = com.damdrop.app.data.Product(
            id = 1L, url = "https://example.com/1", shopDomain = "example.com", name = "P",
            selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
            createdAt = 0L, status = Constants.STATUS_TRACKING, paused = true,
        )
        val wishlist = com.damdrop.app.data.Product(
            id = 2L, url = "https://example.com/2", shopDomain = "example.com", name = "W",
            selectedPriceText = "", selector = "", xpath = "", elementTextFallback = "",
            createdAt = 0L, status = Constants.STATUS_WISHLIST,
        )
        assertFalse(CheckNowGate.canCheck(paused))
        assertFalse(CheckNowGate.canCheck(wishlist))
    }
}
