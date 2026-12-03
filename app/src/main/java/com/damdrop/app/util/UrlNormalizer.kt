package com.damdrop.app.util

import android.net.Uri

/**
 * URL helpers. Pure string work except for [Uri] parsing; nothing is logged.
 *
 * Tracking parameters are stripped before a URL is compared with an already
 * tracked product or stored, so the same product shared with different
 * `utm_*` / `fbclid` parameters is recognised as the same link.
 *
 * NOTE: a sibling agent also added `com.damdrop.app.data.UrlNormalizer`
 * (pure-string implementation). This util/ version is the one specified by
 * the price-engine task; the parent should keep one and delete the other.
 */
object UrlNormalizer {

    private val TRACKING_PARAMS = setOf("fbclid", "gclid", "msclkid", "mc_cid", "mc_eid")

    private fun isTrackingParam(name: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith("utm_") || lower in TRACKING_PARAMS
    }

    /**
     * Trim, drop the fragment and drop tracking query parameters.
     * Returns the trimmed input unchanged when it cannot be parsed.
     */
    fun normalize(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return trimmed
        return runCatching {
            val uri = Uri.parse(trimmed)
            val kept = uri.queryParameterNames
                .filterNot { isTrackingParam(it) }
                .flatMap { name -> uri.getQueryParameters(name).map { value -> name to value } }
            val builder = Uri.Builder()
                .scheme(uri.scheme)
                .authority(uri.authority)
                .path(uri.path)
            for ((name, value) in kept) builder.appendQueryParameter(name, value)
            builder.build().toString()
        }.getOrDefault(trimmed)
    }

    /** Host without a leading `www.`, lowercased; "" when the URL has no host. */
    fun domainOf(url: String): String {
        val host = runCatching { Uri.parse(url.trim()).host }.getOrNull().orEmpty()
        return host.lowercase().removePrefix("www.")
    }

    /** True for http/https URLs with a host. Anything else is not a product link. */
    fun isProductUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()
        return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    }
}
