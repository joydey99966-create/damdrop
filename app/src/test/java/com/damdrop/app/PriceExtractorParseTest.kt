package com.damdrop.app

import com.damdrop.app.web.PriceExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * JVM tests for [PriceExtractor.parse] — the Kotlin side of audit #9 E5
 * (the new `selector` / `xpath` / `elementText` fields) and the confidence
 * mapping. The extractor JavaScript itself cannot run on the JVM; its
 * behaviour is covered by the Phase D WebView checks in FIX_NOTES.md.
 *
 * NOTE: uses org.json — the real artifact is a testImplementation
 * dependency (see the backup-fix pack); if this test errors with
 * RuntimeException("Stub!") the org.json shadowing has failed, not the
 * logic under test.
 */
class PriceExtractorParseTest {

    private fun json(
        price: String = "15400",
        confidence: String = "MEDIUM",
        layer: Int = 3,
        selector: String? = "div.price > span:nth-of-type(1)",
        xpath: String? = "/html/body/div[2]/span[1]",
        elementText: String? = "৳15,400",
        originalPrice: String? = null,
    ): String {
        val sb = StringBuilder("{")
        sb.append("\"price\":$price,")
        sb.append("\"currency\":\"৳\",")
        sb.append("\"confidence\":\"$confidence\",")
        sb.append("\"layer\":$layer,")
        if (originalPrice != null) sb.append("\"originalPrice\":$originalPrice,")
        if (selector != null) sb.append("\"selector\":\"$selector\",")
        if (xpath != null) sb.append("\"xpath\":\"$xpath\",")
        if (elementText != null) sb.append("\"elementText\":\"$elementText\",")
        sb.append("\"outOfStock\":false}")
        return sb.toString()
    }

    @Test
    fun `layer 3 detection carries selector xpath and element text`() {
        val result = PriceExtractor.parse(json())
        assertEquals(15400.0, result?.price)
        assertEquals(PriceExtractor.Confidence.MEDIUM, result?.confidence)
        assertEquals(3, result?.layer)
        assertEquals("div.price > span:nth-of-type(1)", result?.selector)
        assertEquals("/html/body/div[2]/span[1]", result?.xpath)
        assertEquals("৳15,400", result?.elementText)
    }

    @Test
    fun `layers 1 and 2 report empty anchor fields`() {
        val result = PriceExtractor.parse(
            json(confidence = "HIGH", layer = 1, selector = null, xpath = null, elementText = null),
        )
        assertEquals(PriceExtractor.Confidence.HIGH, result?.confidence)
        assertEquals("", result?.selector)
        assertEquals("", result?.xpath)
        assertEquals("", result?.elementText)
    }

    @Test
    fun `missing anchor keys default to empty strings`() {
        // An old-format JSON (pre-E5) still parses; nothing breaks.
        val result = PriceExtractor.parse(
            "{\"price\":15400,\"currency\":\"৳\",\"confidence\":\"HIGH\",\"layer\":1,\"outOfStock\":false}",
        )
        assertEquals("", result?.selector)
        assertEquals("", result?.xpath)
        assertEquals("", result?.elementText)
    }

    @Test
    fun `original price is parsed when present`() {
        val result = PriceExtractor.parse(json(originalPrice = "20000"))
        assertEquals(20000.0, result?.originalPrice)
    }

    @Test
    fun `null price returns null`() {
        assertNull(
            PriceExtractor.parse(
                "{\"price\":null,\"currency\":\"৳\",\"confidence\":\"LOW\",\"layer\":0}",
            ),
        )
    }

    @Test
    fun `zero price returns null`() {
        assertNull(PriceExtractor.parse(json(price = "0")))
    }

    @Test
    fun `unknown confidence maps to LOW`() {
        val result = PriceExtractor.parse(json(confidence = "WHATEVER"))
        assertEquals(PriceExtractor.Confidence.LOW, result?.confidence)
    }

    @Test
    fun `blank json returns null`() {
        assertNull(PriceExtractor.parse(""))
        assertNull(PriceExtractor.parse(null))
    }
}
