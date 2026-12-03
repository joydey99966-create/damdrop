package com.damdrop.app

import com.damdrop.app.data.UrlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Test

/** URL normalizer: tracking parameters and fragments go, real parameters stay. */
class UrlNormalizerTest {

    @Test fun `strips utm fbclid gclid and fragment`() {
        val url = "https://www.daraz.com.bd/product?p=1&utm_source=facebook&utm_medium=cpc&fbclid=abc123&gclid=xyz#reviews"
        assertEquals("https://www.daraz.com.bd/product?p=1", UrlNormalizer.normalize(url))
    }

    @Test fun `keeps other parameters in order`() {
        val url = "https://example.com/item?a=1&gclid=x&b=2&msclkid=y&c=3"
        assertEquals("https://example.com/item?a=1&b=2&c=3", UrlNormalizer.normalize(url))
    }

    @Test fun `strips mc_cid mc_eid and utm_campaign`() {
        val url = "https://example.com/x?utm_campaign=sale&mc_cid=1&mc_eid=2&sku=9"
        assertEquals("https://example.com/x?sku=9", UrlNormalizer.normalize(url))
    }

    @Test fun `only tracking parameters leaves a clean base with no trailing question mark`() {
        assertEquals(
            "https://example.com/x",
            UrlNormalizer.normalize("https://example.com/x?utm_source=google"),
        )
    }

    @Test fun `trims surrounding whitespace and drops a bare fragment`() {
        assertEquals(
            "https://example.com/x",
            UrlNormalizer.normalize("  https://example.com/x#top  "),
        )
    }

    @Test fun `url without a query is unchanged apart from trim`() {
        assertEquals("https://example.com/x", UrlNormalizer.normalize("https://example.com/x"))
        assertEquals("", UrlNormalizer.normalize("   "))
    }
}
