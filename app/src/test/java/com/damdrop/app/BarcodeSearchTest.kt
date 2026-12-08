package com.damdrop.app

import com.damdrop.app.data.BarcodeSearch
import com.damdrop.app.data.BarcodeShop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Feature 11 acceptance: pure URL builder + read classification. */
class BarcodeSearchTest {

    @Test fun `daraz search url is correct`() {
        assertEquals(
            "https://www.daraz.com.bd/catalog/?q=8801234567890",
            BarcodeSearch.searchUrl(BarcodeShop.DARAZ, "8801234567890"),
        )
    }

    @Test fun `star tech search url uses the verified product search path`() {
        assertEquals(
            "https://www.startech.com.bd/product/search?search=8801234567890",
            BarcodeSearch.searchUrl(BarcodeShop.STAR_TECH, "8801234567890"),
        )
    }

    @Test fun `dazzle search url is correct`() {
        assertEquals(
            "https://www.dazzle.com.bd/search?search=8801234567890",
            BarcodeSearch.searchUrl(BarcodeShop.DAZZLE, "8801234567890"),
        )
    }

    @Test fun `code is url encoded`() {
        assertEquals(
            "https://www.daraz.com.bd/catalog/?q=A%2BB%3F%3D1",
            BarcodeSearch.searchUrl(BarcodeShop.DARAZ, "A+B?=1"),
        )
    }

    @Test fun `empty code produces no url`() {
        for (shop in BarcodeShop.entries) {
            assertNull(BarcodeSearch.searchUrl(shop, ""))
            assertNull(BarcodeSearch.searchUrl(shop, "   "))
        }
    }

    @Test fun `classifies scanned urls and barcode numbers`() {
        assertTrue(BarcodeSearch.isUrl("https://www.daraz.com.bd/p/123"))
        assertTrue(BarcodeSearch.isUrl("HTTP://example.com"))
        assertFalse(BarcodeSearch.isUrl("8801234567890"))

        assertTrue(BarcodeSearch.isBarcode("8801234567890"))  // EAN-13
        assertTrue(BarcodeSearch.isBarcode("123456789012"))    // UPC-A
        assertTrue(BarcodeSearch.isBarcode("12345678"))        // EAN-8
        assertTrue(BarcodeSearch.isBarcode("123456"))          // UPC-E
        assertFalse(BarcodeSearch.isBarcode(""))
        assertFalse(BarcodeSearch.isBarcode("12345"))
        assertFalse(BarcodeSearch.isBarcode("abc123456789"))
    }
}
