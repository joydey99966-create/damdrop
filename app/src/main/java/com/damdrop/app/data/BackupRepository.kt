package com.damdrop.app.data

import android.content.Context
import android.net.Uri
import com.damdrop.app.Constants
import org.json.JSONArray
import org.json.JSONObject

enum class ImportMode { REPLACE, MERGE }

data class ImportResult(val products: Int, val pricePoints: Int, val checkEvents: Int, val skippedDuplicates: Int)

/** JSON backup over SAF only. No account, no internet. */
object BackupRepository {

    suspend fun exportJson(context: Context): String {
        val db = AppDatabase.getInstance(context)
        val products = db.productDao().getAllOnce()
        val points = db.pricePointDao().getAllOnce()
        val events = db.checkEventDao().getAllOnce()

        val root = JSONObject().apply {
            put("format", "DamDropBackup")
            put("version", Constants.BACKUP_FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("products", JSONArray().apply { products.forEach { put(productJson(it)) } })
            put("pricePoints", JSONArray().apply { points.forEach { put(pointJson(it)) } })
            put("checkEvents", JSONArray().apply { events.forEach { put(eventJson(it)) } })
        }
        return root.toString(2)
    }

    /** Parse + validate BEFORE touching Room. Invalid JSON changes nothing. */
    suspend fun import(context: Context, uri: Uri, mode: ImportMode): ImportResult {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalArgumentException("Cannot read file")
        val root = runCatching { JSONObject(text) }
            .getOrElse { throw IllegalArgumentException("Invalid JSON") }
        if (root.optString("format") != "DamDropBackup") throw IllegalArgumentException("Not a DamDrop backup")
        if (root.optInt("version") != Constants.BACKUP_FORMAT_VERSION) throw IllegalArgumentException("Unsupported backup version")

        val products = parseArray(root, "products").map { parseProduct(it) }
        val points = parseArray(root, "pricePoints").map { parsePoint(it) }
        val events = parseArray(root, "checkEvents").map { parseEvent(it) }

        val ids = products.map { it.id }.toSet()
        if (points.any { it.productId !in ids } || events.any { it.productId !in ids }) {
            throw IllegalArgumentException("Backup references missing products")
        }

        val db = AppDatabase.getInstance(context)
        var skipped = 0
        var savedProducts = products
        var savedPoints = points
        var savedEvents = events

        if (mode == ImportMode.MERGE) {
            val existingUrls = db.productDao().getAllOnce().map { it.url }.toSet()
            val keep = products.filter { it.url !in existingUrls }
            skipped = products.size - keep.size
            val keepIds = keep.map { it.id }.toSet()
            savedProducts = keep
            savedPoints = points.filter { it.productId in keepIds }
            savedEvents = events.filter { it.productId in keepIds }
        }

        db.restoreBackup(savedProducts, savedPoints, savedEvents, mode == ImportMode.REPLACE)
        return ImportResult(savedProducts.size, savedPoints.size, savedEvents.size, skipped)
    }

    // ---- parsing / validation ----

    private fun parseArray(root: JSONObject, key: String): List<JSONObject> {
        val arr = root.optJSONArray(key) ?: throw IllegalArgumentException("Missing $key")
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    private fun parseProduct(o: JSONObject): Product {
        fun str(k: String) = o.optString(k) ?: throw IllegalArgumentException("Missing $k")
        fun num(k: String) = o.optDouble(k, Double.NaN)
        return Product(
            id = o.optLong("id", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad product id"),
            url = str("url").also { if (it.isBlank()) throw IllegalArgumentException("Empty URL") },
            shopDomain = str("shopDomain"),
            name = str("name"),
            imageUrl = o.optString("imageUrl", "").ifBlank { null },
            selectedPriceText = str("selectedPriceText"),
            selector = str("selector"),
            xpath = str("xpath"),
            elementTextFallback = str("elementTextFallback"),
            currentPrice = o.opt("currentPrice")?.let { num("currentPrice") }?.takeIf { !it.isNaN() },
            currency = str("currency"),
            createdAt = o.optLong("createdAt", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad createdAt"),
            lastCheckedAt = o.opt("lastCheckedAt")?.let { o.optLong("lastCheckedAt") },
            intervalMinutes = o.optInt("intervalMinutes", Constants.DEFAULT_INTERVAL_MINUTES),
            lastCheckStatus = str("lastCheckStatus").ifBlank { Constants.STATUS_NEVER },
            consecutiveFailedChecks = o.optInt("consecutiveFailedChecks", 0),
            reselectNotified = o.optBoolean("reselectNotified", false),
            alertDropEnabled = o.optBoolean("alertDropEnabled", true),
            alertRiseEnabled = o.optBoolean("alertRiseEnabled", false),
            alertTargetEnabled = o.optBoolean("alertTargetEnabled", true),
            targetPrice = o.opt("targetPrice")?.let { num("targetPrice") }?.takeIf { !it.isNaN() },
            targetNotified = o.optBoolean("targetNotified", false),
            thresholdPercent = o.optDouble("thresholdPercent", Constants.DEFAULT_THRESHOLD_PERCENT),
            thresholdAbsolute = o.optDouble("thresholdAbsolute", Constants.DEFAULT_THRESHOLD_ABSOLUTE),
        )
    }

    private fun parsePoint(o: JSONObject) = PricePoint(
        id = o.optLong("id", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad point id"),
        productId = o.optLong("productId", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad point productId"),
        price = o.optDouble("price", Double.NaN).takeIf { !it.isNaN() && it >= 0 } ?: throw IllegalArgumentException("Bad price"),
        currency = o.optString("currency", ""),
        priceText = o.optString("priceText", "").ifBlank { null },
        recordedAt = o.optLong("recordedAt", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad recordedAt"),
        status = o.optString("status", Constants.STATUS_OK).ifBlank { Constants.STATUS_OK },
    )

    private fun parseEvent(o: JSONObject) = CheckEvent(
        id = o.optLong("id", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad event id"),
        productId = o.optLong("productId", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad event productId"),
        type = o.optString("type", "").also { if (it.isBlank()) throw IllegalArgumentException("Bad event type") },
        recordedAt = o.optLong("recordedAt", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad event time"),
    )

    // ---- serialization ----

    private fun productJson(p: Product) = JSONObject().apply {
        put("id", p.id); put("url", p.url); put("shopDomain", p.shopDomain); put("name", p.name)
        put("imageUrl", p.imageUrl.orEmpty()); put("selectedPriceText", p.selectedPriceText)
        put("selector", p.selector); put("xpath", p.xpath); put("elementTextFallback", p.elementTextFallback)
        put("currentPrice", p.currentPrice); put("currency", p.currency)
        put("createdAt", p.createdAt); put("lastCheckedAt", p.lastCheckedAt)
        put("intervalMinutes", p.intervalMinutes); put("lastCheckStatus", p.lastCheckStatus)
        put("consecutiveFailedChecks", p.consecutiveFailedChecks); put("reselectNotified", p.reselectNotified)
        put("alertDropEnabled", p.alertDropEnabled); put("alertRiseEnabled", p.alertRiseEnabled)
        put("alertTargetEnabled", p.alertTargetEnabled); put("targetPrice", p.targetPrice)
        put("targetNotified", p.targetNotified); put("thresholdPercent", p.thresholdPercent)
        put("thresholdAbsolute", p.thresholdAbsolute)
    }

    private fun pointJson(p: PricePoint) = JSONObject().apply {
        put("id", p.id); put("productId", p.productId); put("price", p.price); put("currency", p.currency)
        put("priceText", p.priceText); put("recordedAt", p.recordedAt); put("status", p.status)
    }

    private fun eventJson(e: CheckEvent) = JSONObject().apply {
        put("id", e.id); put("productId", e.productId); put("type", e.type); put("recordedAt", e.recordedAt)
    }
}

