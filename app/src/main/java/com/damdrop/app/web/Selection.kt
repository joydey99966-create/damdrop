package com.damdrop.app.web

import com.damdrop.app.data.ParsedPrice
import com.damdrop.app.data.PriceParser
import org.json.JSONObject

/** A user tap on a page element, decoded from the injected JS. */
data class Selection(
    val text: String,
    val selector: String,
    val xpath: String,
    val struckThrough: Boolean,
    val name: String,
    val image: String,
    val shop: String,
    val url: String,
    val parsed: ParsedPrice?,
) {
    companion object {
        fun fromJson(json: String): Selection? = runCatching {
            val o = JSONObject(json)
            val text = o.optString("text", "")
            Selection(
                text = text,
                selector = o.optString("selector", ""),
                xpath = o.optString("xpath", ""),
                struckThrough = o.optBoolean("struckThrough", false),
                name = o.optString("name", ""),
                image = o.optString("image", ""),
                shop = o.optString("shop", ""),
                url = o.optString("url", ""),
                parsed = PriceParser.parse(text),
            )
        }.getOrNull()
    }
}
