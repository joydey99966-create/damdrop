package com.damdrop.app.data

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

    private fun isTracking(name: String): Boolean =
        name.startsWith("utm_") || name in TRACKING_PARAMS
}
