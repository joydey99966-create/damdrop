package com.damdrop.app.data

import android.content.Context
import android.net.Uri
import com.damdrop.app.Constants
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class ImportMode { REPLACE, MERGE }

data class ImportResult(val products: Int, val pricePoints: Int, val checkEvents: Int, val skippedDuplicates: Int)

/** JSON backup over SAF only. No account, no internet. */
object BackupRepository {

    suspend fun exportJson(context: Context): String {
        val db = AppDatabase.getInstance(context)
        val products = db.productDao().getAllOnce()
        val points = db.pricePointDao().getAllOnce()
        val events = db.checkEventDao().getAllOnce()
    val saleEvents = db.saleEventDao().getAll()
    val coupons = db.couponDao().getAll()
    val blockedCodes = db.couponDao().getBlocked()

        val root = JSONObject().apply {
            put("format", "DamDropBackup")
            put("version", Constants.BACKUP_FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("products", JSONArray().apply { products.forEach { put(productJson(it)) } })
            put("pricePoints", JSONArray().apply { points.forEach { put(pointJson(it)) } })
            put("checkEvents", JSONArray().apply { events.forEach { put(eventJson(it)) } })
        put("saleEvents", JSONArray().apply { saleEvents.forEach { put(saleEventJson(it)) } })
        put("coupons", JSONArray().apply { coupons.forEach { put(couponJson(it)) } })
        put("blockedCodes", JSONArray().apply { blockedCodes.forEach { put(blockedCodeJson(it)) } })
        }
        return root.toString(2)
    }

    /**
     * One row per product, UTF-8 with a BOM so spreadsheet apps read Bangla text.
     * Export-only: CSV is never imported back.
     * NOTE (fix pack, Phase D decision still open): the header is a human-readable
     * summary — it carries only 3 of the 14 v4 fields (status, isBuyList, priceAtAdd).
     * The 11 missing v4 columns are: note, reminderAt, lastCrossShopSearchAt, paused,
     * originalShownPrice, fakeVerdict, fakeBaseline, fakeRealDiscount, dealScore,
     * dealBand, dealComputedAt. Either document CSV as summary-only, or add the
     * missing columns (note, reminder, deal score/verdict are the useful ones).
     * The full field set is in the JSON backup, never in CSV.
     */
    suspend fun exportCsv(context: Context): String {
        val db = AppDatabase.getInstance(context)
        val products = db.productDao().getAllOnce()
        val bom = 65279.toChar()
        val nl = 10.toChar()
        val header = "id,name,url,shopDomain,status,isBuyList,currentPrice,currency,priceAtAdd,targetPrice,createdAt,lastCheckedAt,lastCheckStatus"
        val rows = products.joinToString(nl.toString()) { p ->
            listOf(
                p.id.toString(),
                csvCell(p.name),
                csvCell(p.url),
                csvCell(p.shopDomain),
                p.status,
                if (p.isBuyList) "1" else "0",
                p.currentPrice?.toString() ?: "",
                csvCell(p.currency),
                p.priceAtAdd?.toString() ?: "",
                p.targetPrice?.toString() ?: "",
                p.createdAt.toString(),
                p.lastCheckedAt?.toString() ?: "",
                csvCell(p.lastCheckStatus),
            ).joinToString(",")
        }
        return "$bom$header$nl$rows$nl"
    }

    /**
     * Feature 22: Export one product's full price history as CSV.
     * Three columns: recordedAt,price,currency. Points sorted ascending by recordedAt.
     * Timestamps are ISO-8601 UTC (e.g. 2026-12-04T10:30:00Z). Prices are raw numbers.
     */
    suspend fun exportPriceHistoryCsv(context: Context, productId: Long): String {
        val db = AppDatabase.getInstance(context)
        val points = db.pricePointDao().getForProduct(productId)
            .sortedBy { it.recordedAt }
        val nl = "\n"
        val header = "recordedAt,price,currency"
        val rows = points.joinToString(nl) { p ->
            val instant = Instant.ofEpochMilli(p.recordedAt).atZone(ZoneOffset.UTC)
            val ts = instant.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
            listOf(
                ts,
                p.price.toString(),
                p.currency,
            ).joinToString(",")
        }
        return "$header$nl$rows$nl"
    }

    private fun csvCell(value: String): String {
        val quote = 34.toChar()
        val needsQuotes = value.contains(",") || value.contains(quote) || value.any { it.code < 32 }
        return if (needsQuotes) quote + value.replace(quote.toString(), quote.toString() + quote) + quote else value
    }

    /**
     * Parse + validate BEFORE touching Room. Invalid JSON changes nothing.
     *
     * @param database test seam: instrumented tests pass an in-memory
     * AppDatabase (BackupRepositoryImportTest); production callers omit it and
     * the singleton is used. Passing a database changes nothing about the
     * import logic — it only decides which database the import writes to.
     */
    suspend fun import(
        context: Context,
        uri: Uri,
        mode: ImportMode,
        database: AppDatabase? = null,
    ): ImportResult {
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

        val db = database ?: AppDatabase.getInstance(context)
        var skipped = 0
        var savedProducts = products
        var savedPoints = points
        var savedEvents = events

        if (mode == ImportMode.MERGE) {
            val existingUrls = db.productDao().getAllOnce().map { it.url }.toSet()
            val filtered = filterMerge(products, points, events, existingUrls)
            skipped = filtered.skippedDuplicates
            savedProducts = filtered.products
            savedPoints = filtered.points
            savedEvents = filtered.events
        }

        val saleEvents = parseOptionalArray(root, "saleEvents").map { parseSaleEvent(it) }
    val coupons = parseOptionalArray(root, "coupons").map { parseCoupon(it) }
    val blockedCodes = parseOptionalArray(root, "blockedCodes").map { parseBlockedCode(it) }
    // One transaction for products + sections: a failure anywhere rolls everything back.
    db.restoreBackup(
        savedProducts, savedPoints, savedEvents, mode == ImportMode.REPLACE,
        saleEvents = saleEvents,
        coupons = coupons,
        blockedCodes = blockedCodes,
        replaceSaleEvents = mode == ImportMode.REPLACE && root.has("saleEvents"),
        replaceCoupons = mode == ImportMode.REPLACE && root.has("coupons"),
        replaceBlockedCodes = mode == ImportMode.REPLACE && root.has("blockedCodes"),
    )
        return ImportResult(savedProducts.size, savedPoints.size, savedEvents.size, skipped)
    }

    // ---- parsing / validation ----
    // NOTE: helpers are internal (not private) so BackupRepositoryTest can exercise
    // the round-trip on the JVM. org.json on the JVM test classpath comes from the
    // real org.json artifact (testImplementation libs.org.json) — the Android stubs throw.

    internal fun parseArray(root: JSONObject, key: String): List<JSONObject> {
        val arr = root.optJSONArray(key) ?: throw IllegalArgumentException("Missing $key")
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }
    /** Same as parseArray, but a section added in a later backup version may be absent. */
    internal fun parseOptionalArray(root: JSONObject, key: String): List<JSONObject> {
        val arr = root.optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    internal fun parseProduct(o: JSONObject): Product {
        // Strict presence check (audit #6 finding 7 — was dead-code strictness):
        // org.json's optString(k) NEVER returns null (a missing key yields ""),
        // so the old `o.optString(k) ?: throw IllegalArgumentException("Missing $k")`
        // could never fire, and a backup missing a field silently imported "".
        // has(k)/isNull(k) makes the "Missing $k" failure real. Every export
        // from this format version writes all of these fields, so no valid
        // backup is rejected; only hand-crafted JSON missing a field now fails
        // loudly instead of importing empty strings.
        fun str(k: String): String {
            if (!o.has(k) || o.isNull(k)) throw IllegalArgumentException("Missing $k")
            return o.optString(k)
        }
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
            lastCheckedStatusMessage = o.optString("lastCheckedStatusMessage").takeIf { it.isNotEmpty() },
            reselectNotified = o.optBoolean("reselectNotified", false),
            alertDropEnabled = o.optBoolean("alertDropEnabled", true),
            alertRiseEnabled = o.optBoolean("alertRiseEnabled", false),
            alertTargetEnabled = o.optBoolean("alertTargetEnabled", true),
            targetPrice = o.opt("targetPrice")?.let { num("targetPrice") }?.takeIf { !it.isNaN() },
            targetNotified = o.optBoolean("targetNotified", false),
            thresholdPercent = o.optDouble("thresholdPercent", Constants.DEFAULT_THRESHOLD_PERCENT),
            thresholdAbsolute = o.optDouble("thresholdAbsolute", Constants.DEFAULT_THRESHOLD_ABSOLUTE),
        status = o.optString("status", Constants.STATUS_TRACKING),
        isBuyList = o.optBoolean("isBuyList", false),
        note = o.optString("note").takeIf { it.isNotEmpty() },
        reminderAt = if (o.isNull("reminderAt")) null else o.optLong("reminderAt"),
        lastCrossShopSearchAt = if (o.isNull("lastCrossShopSearchAt")) null else o.optLong("lastCrossShopSearchAt"),
        paused = o.optBoolean("paused", false),
        priceAtAdd = o.opt("priceAtAdd")?.let { num("priceAtAdd") }?.takeIf { !it.isNaN() },
        originalShownPrice = o.opt("originalShownPrice")?.let { num("originalShownPrice") }?.takeIf { !it.isNaN() },
        fakeVerdict = o.optString("fakeVerdict").takeIf { it.isNotEmpty() },
        fakeBaseline = o.opt("fakeBaseline")?.let { num("fakeBaseline") }?.takeIf { !it.isNaN() },
        fakeRealDiscount = o.opt("fakeRealDiscount")?.let { num("fakeRealDiscount") }?.takeIf { !it.isNaN() },
        dealScore = o.opt("dealScore")?.let { o.optInt("dealScore") },
        dealBand = o.optString("dealBand").takeIf { it.isNotEmpty() },
        dealComputedAt = if (o.isNull("dealComputedAt")) null else o.optLong("dealComputedAt"),
        // Feature 13: missing key (old backup) imports as not-snoozed.
        snoozedUntil = if (o.isNull("snoozedUntil")) null else o.optLong("snoozedUntil"),
        )
    }

    internal fun parsePoint(o: JSONObject) = PricePoint(
        id = o.optLong("id", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad point id"),
        productId = o.optLong("productId", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad point productId"),
        price = o.optDouble("price", Double.NaN).takeIf { !it.isNaN() && it >= 0 } ?: throw IllegalArgumentException("Bad price"),
        currency = o.optString("currency", ""),
        priceText = o.optString("priceText", "").ifBlank { null },
        recordedAt = o.optLong("recordedAt", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad recordedAt"),
        status = o.optString("status", Constants.STATUS_OK).ifBlank { Constants.STATUS_OK },
    )

    internal fun parseEvent(o: JSONObject) = CheckEvent(
        id = o.optLong("id", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad event id"),
        productId = o.optLong("productId", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad event productId"),
        type = o.optString("type", "").also { if (it.isBlank()) throw IllegalArgumentException("Bad event type") },
        recordedAt = o.optLong("recordedAt", -1L).takeIf { it >= 0 } ?: throw IllegalArgumentException("Bad event time"),
    )

    // ---- serialization ----

    internal fun parseSaleEvent(o: JSONObject): SaleEvent = SaleEvent(
        id = o.optLong("id", 0),
        name = o.optString("name"),
        month = o.optInt("month", 1),
        day = o.optInt("day", 1),
        year = if (o.isNull("year")) null else o.optInt("year"),
        shop = o.optString("shop", "Daraz"),
        // Default true matches the entity (SaleEvent.isBuiltIn = true). Real
        // exports always write the key; only hand-crafted JSON missing the key
        // is affected — it used to import a built-in event as user-added.
        // (Audit #6 finding 5; was false.)
        isBuiltIn = o.optBoolean("isBuiltIn", true),
        enabled = o.optBoolean("enabled", true),
    )

    internal fun parseCoupon(o: JSONObject): Coupon = Coupon(
        shop = o.optString("shop"),
        code = o.optString("code"),
        title = o.optString("title"),
        discountText = o.optString("discountText").takeIf { it.isNotEmpty() },
        expiry = parseCouponExpiry(o.optString("expiry").takeIf { it.isNotEmpty() }),
        link = o.optString("link").takeIf { it.isNotEmpty() },
        minSpend = o.optString("minSpend").takeIf { it.isNotEmpty() },
        importedAt = o.optLong("importedAt", System.currentTimeMillis()),
    )

    /** Malformed expiry is a bad backup, not a crash: parse failure becomes IllegalArgumentException. */
    internal fun parseCouponExpiry(raw: String?): LocalDate? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        return runCatching { LocalDate.parse(text) }
            .getOrElse { throw IllegalArgumentException("Bad coupon expiry: $text") }
    }

    internal fun parseBlockedCode(o: JSONObject): BlockedCouponCode = BlockedCouponCode(
        shop = o.optString("shop"),
        code = o.optString("code"),
        blockedAt = o.optLong("blockedAt", System.currentTimeMillis()),
    )

    /**
     * MERGE dedup: keep only products whose URL is not already tracked; points and
     * events follow the kept products. Pure, no Room — unit-tested in BackupRepositoryTest.
     *
     * DELIBERATE NON-FIXES (documented, not bugs — audit #6 finding 2):
     * (a) Duplicate URLs WITHIN one backup file are NOT deduped. This filter
     *     only dedups against the DB's URLs. Two products with the same URL and
     *     different ids in one file are both kept and both inserted, so the DB
     *     ends up with two rows for one URL. Nothing counts, warns, or dedups
     *     them.
     * (b) MERGE id-collision silently overwrites. A backup product with a NEW
     *     URL but an id already in the DB is kept (its URL is not tracked) and
     *     every insertRestored is REPLACE, so it overwrites the live product
     *     row — and its points/events overwrite any same-id rows too.
     *     ImportResult reports it as imported and skippedDuplicates counts URL
     *     dups only, so the overwrite is invisible. This is routine for
     *     cross-device MERGE (Room ids autoincrement per device, so two phones'
     *     backups both start at id 1, 2, 3…); same-device restore is safe
     *     because ids share one lineage.
     * Phase D decision (NOT made here): on MERGE, remap colliding ids —
     * insert the product with id = 0 (autogenerate) and remap its points' /
     * events' productId to the new id — or dedup by id as well as URL and count
     * id-collisions in skippedDuplicates. Either way the choice must be a
     * decision, not an accident.
     */
    internal data class MergeFilterResult(
        val products: List<Product>,
        val points: List<PricePoint>,
        val events: List<CheckEvent>,
        val skippedDuplicates: Int,
    )

    internal fun filterMerge(
        products: List<Product>,
        points: List<PricePoint>,
        events: List<CheckEvent>,
        existingUrls: Set<String>,
    ): MergeFilterResult {
        val keep = products.filter { it.url !in existingUrls }
        val keepIds = keep.map { it.id }.toSet()
        return MergeFilterResult(
            products = keep,
            points = points.filter { it.productId in keepIds },
            events = events.filter { it.productId in keepIds },
            skippedDuplicates = products.size - keep.size,
        )
    }

    internal fun productJson(p: Product) = JSONObject().apply {
        put("id", p.id); put("url", p.url); put("shopDomain", p.shopDomain); put("name", p.name)
        put("imageUrl", p.imageUrl.orEmpty()); put("selectedPriceText", p.selectedPriceText)
        put("selector", p.selector); put("xpath", p.xpath); put("elementTextFallback", p.elementTextFallback)
        put("currentPrice", p.currentPrice); put("currency", p.currency)
        put("createdAt", p.createdAt); put("lastCheckedAt", p.lastCheckedAt)
        put("intervalMinutes", p.intervalMinutes); put("lastCheckStatus", p.lastCheckStatus)
        put("consecutiveFailedChecks", p.consecutiveFailedChecks); put("reselectNotified", p.reselectNotified)
        put("lastCheckedStatusMessage", p.lastCheckedStatusMessage)
        put("alertDropEnabled", p.alertDropEnabled); put("alertRiseEnabled", p.alertRiseEnabled)
        put("alertTargetEnabled", p.alertTargetEnabled); put("targetPrice", p.targetPrice)
        put("targetNotified", p.targetNotified); put("thresholdPercent", p.thresholdPercent)
        put("thresholdAbsolute", p.thresholdAbsolute)
        put("status", p.status)
        put("isBuyList", p.isBuyList)
        put("note", p.note)
        put("reminderAt", p.reminderAt)
        put("lastCrossShopSearchAt", p.lastCrossShopSearchAt)
        put("paused", p.paused)
        put("priceAtAdd", p.priceAtAdd)
        put("originalShownPrice", p.originalShownPrice)
        put("fakeVerdict", p.fakeVerdict)
        put("fakeBaseline", p.fakeBaseline)
        put("fakeRealDiscount", p.fakeRealDiscount)
        put("dealScore", p.dealScore)
        put("dealBand", p.dealBand)
        put("dealComputedAt", p.dealComputedAt)
        put("snoozedUntil", p.snoozedUntil)
    }

    internal fun pointJson(p: PricePoint) = JSONObject().apply {
        put("id", p.id); put("productId", p.productId); put("price", p.price); put("currency", p.currency)
        put("priceText", p.priceText); put("recordedAt", p.recordedAt); put("status", p.status)
    }

    internal fun eventJson(e: CheckEvent) = JSONObject().apply {
        put("id", e.id); put("productId", e.productId); put("type", e.type); put("recordedAt", e.recordedAt)
    }

    internal fun saleEventJson(e: SaleEvent) = JSONObject().apply {
        put("id", e.id)
        put("name", e.name)
        put("month", e.month)
        put("day", e.day)
        put("year", e.year)
        put("shop", e.shop)
        put("isBuiltIn", e.isBuiltIn)
        put("enabled", e.enabled)
    }

    internal fun couponJson(c: Coupon) = JSONObject().apply {
        put("shop", c.shop)
        put("code", c.code)
        put("title", c.title)
        put("discountText", c.discountText)
        put("expiry", c.expiry?.toString())
        put("link", c.link)
        put("minSpend", c.minSpend)
        put("importedAt", c.importedAt)
    }

    internal fun blockedCodeJson(b: BlockedCouponCode) = JSONObject().apply {
        put("shop", b.shop)
        put("code", b.code)
        put("blockedAt", b.blockedAt)
    }
}
