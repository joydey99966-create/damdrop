package com.damdrop.app.web

import com.damdrop.app.data.ParsedPrice
import com.damdrop.app.data.PriceParser
import org.json.JSONObject

/**
 * One manual tap on a product page, decoded from the injected JS bridge.
 *
 * The five primary fields are the price-engine contract: the tapped price
 * text, its CSS selector and XPath (for background re-checks), the element
 * text fallback, and whether the tapped price is struck through. The
 * extra fields (`name`, `image`, `shop`, `url`) come from the same tap
 * and are what the add-product confirm bar needs; they default to "".
 * `text` is the same value as [priceText] (the v1 name), and [parsed] is
 * the price parsed from it, or null when the tap was not on a price.
 */
data class Selection(
    val priceText: String,
    val selector: String,
    val xpath: String,
    val elementText: String,
    val isStruckThrough: Boolean,
    val name: String = "",
    val image: String = "",
    val shop: String = "",
    val url: String = "",
) {
    /** Same as [priceText]; kept under the v1 name for existing callers. */
    val text: String get() = priceText

    /** The tapped price parsed out of [priceText], or null if it has no number. */
    val parsed: ParsedPrice? get() = PriceParser.parse(priceText)

    companion object {
        fun fromJson(json: String): Selection? = runCatching {
            val o = JSONObject(json)
            val text = o.optString("priceText", "").ifEmpty { o.optString("text", "") }
            Selection(
                priceText = text,
                selector = o.optString("selector", ""),
                xpath = o.optString("xpath", ""),
                elementText = o.optString("elementText", "").ifEmpty { text },
                isStruckThrough = o.optBoolean("isStruckThrough", false) ||
                    o.optBoolean("struckThrough", false),
                name = o.optString("name", ""),
                image = o.optString("image", ""),
                shop = o.optString("shop", ""),
                url = o.optString("url", ""),
            )
        }.getOrNull()
    }
}

/**
 * One step of a DOM path, for building selectors/XPaths in Kotlin (the
 * live DOM traversal lives in [TAP_TO_SELECT_JS]; these builders construct
 * the same strings from a segment list, e.g. in tests).
 */
data class ElementPathSegment(
    val tag: String,
    val id: String? = null,
    val classes: List<String> = emptyList(),
    val nthOfType: Int? = null,
)

/** CSS path, e.g. `div.product > span.price:nth-of-type(2)` (or `#id` when an id is present). */
fun buildSelector(segments: List<ElementPathSegment>): String {
    if (segments.isEmpty()) return ""
    val start = segments.indexOfLast { it.id != null }.takeIf { it >= 0 } ?: 0
    return segments.subList(start, segments.size).joinToString(" > ") { segment ->
        buildString {
            append(segment.tag.lowercase())
            if (segment.id != null) {
                append('#').append(segment.id)
            } else {
                for (cls in segment.classes) append('.').append(cls)
                if (segment.nthOfType != null && segment.nthOfType > 1) {
                    append(":nth-of-type(").append(segment.nthOfType).append(')')
                }
            }
        }
    }
}

/** Absolute XPath, e.g. `/html/body/div[2]/span[1]`. */
fun buildXpath(segments: List<ElementPathSegment>): String {
    if (segments.isEmpty()) return ""
    return "/" + segments.joinToString("/") { segment ->
        val tag = segment.tag.lowercase()
        if (segment.nthOfType != null) "$tag[${segment.nthOfType}]" else tag
    }
}
