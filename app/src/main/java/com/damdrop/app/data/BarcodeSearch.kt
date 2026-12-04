package com.damdrop.app.data

import java.net.URLEncoder

/** The three shops offered after a barcode scan (feature 11). */
enum class BarcodeShop {
    DARAZ,
    STAR_TECH,
    DAZZLE,
}

/**
 * Pure, offline barcode-to-search logic. The scanned code is ONLY ever used
 * as a search query on the shop's own site — never sent to DamDrop, never
 * looked up in any barcode database. No network call happens here.
 *
 * URL patterns verified live on 4 Dec 2026:
 * - Daraz: `catalog/?q=` (page title "Buy <code> Online ...")
 * - Star Tech: `product/search?search=` — the prompt's `/search?search=`
 *   returns 404; the site's own JS navigates to `product/search?search=`.
 * - Dazzle: `search?search=` — matches the site's JSON-LD SearchAction.
 */
object BarcodeSearch {

    fun isUrl(text: String): Boolean {
        val t = text.trim().lowercase()
        return t.startsWith("http://") || t.startsWith("https://")
    }

    /**
     * True for EAN-13 (13), UPC-A (12), EAN-8 (8) and UPC-E (6/8) digit codes.
     * Empty, non-digit or wildly long reads are rejected — no phantom product.
     */
    fun isBarcode(text: String): Boolean {
        val t = text.trim()
        return t.length in 6..14 && t.all { it.isDigit() }
    }

    /** The search URL for one shop, or null for a blank code (button disabled). */
    fun searchUrl(shop: BarcodeShop, code: String): String? {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return null
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return when (shop) {
            BarcodeShop.DARAZ -> "https://www.daraz.com.bd/catalog/?q=$encoded"
            BarcodeShop.STAR_TECH -> "https://www.startech.com.bd/product/search?search=$encoded"
            BarcodeShop.DAZZLE -> "https://www.dazzle.com.bd/search?search=$encoded"
        }
    }
}
