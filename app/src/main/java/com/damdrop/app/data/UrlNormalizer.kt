package com.damdrop.app.data

import com.damdrop.app.Constants

/**
 * Strips tracking parameters and fragments from shop URLs before storing/sharing them.
 * Removes `utm_*`, `fbclid`, `gclid`, `msclkid`, `mc_cid`, `mc_eid` and anything after `#`;
 * every other query parameter is kept, in order. Pure string work — no network.
 */
object UrlNormalizer {

    private val TRACKING_PARAMS = setOf("fbclid", "gclid", "msclkid", "mc_cid", "mc_eid")

    fun normalize(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return trimmed
        val withoutFragment = trimmed.substringBefore('#')
        val queryStart = withoutFragment.indexOf('?')
        if (queryStart < 0) return withoutFragment
        val base = withoutFragment.substring(0, queryStart)
        val query = withoutFragment.substring(queryStart + 1)
        val kept = query.split('&').filter { param ->
            if (param.isEmpty()) return@filter false
            val name = param.substringBefore('=').lowercase()
            !isTracking(name)
        }
        return if (kept.isEmpty()) base else base + "?" + kept.joinToString("&")
    }

    /** Host without a leading www, lowercase; empty when the URL has no host. */
    fun domainOf(url: String): String {
        val trimmed = url.trim()
        val afterScheme = if ("://" in trimmed) trimmed.substringAfter("://") else trimmed
        val host = afterScheme.substringBefore("/").substringBefore("?").substringBefore("#")
            .substringAfter("@").substringBefore(":")
        return host.lowercase().removePrefix("www.")
    }

    /** True for http/https URLs with a host. Anything else is not a product link. */
    fun isProductUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        return domainOf(trimmed).isNotEmpty()
    }

    private fun isTracking(name: String): Boolean =
        name.startsWith("utm_") || name in TRACKING_PARAMS

    /**
     * Finds an existing tracked or wishlisted product whose normalized URL matches [url].
     * Normalizes both sides before comparing, so URLs that differ only in scheme,
     * trailing slash, tracking parameters, etc. are treated as the same product.
     * Returns the first match (highest id first = most recently added).
     */
    fun findDuplicateProduct(products: List<Product>, url: String): Product? {
        val normalized = normalize(url)
        if (normalized.isEmpty()) return null
        return products
            .filter { it.status == Constants.STATUS_TRACKING || it.status == Constants.STATUS_WISHLIST }
            .firstOrNull { normalize(it.url) == normalized }
    }
}
