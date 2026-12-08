package com.damdrop.app.worker

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.damdrop.app.Constants
import com.damdrop.app.data.AlertDecider
import com.damdrop.app.data.AlertDecision
import com.damdrop.app.data.AlertEvent
import com.damdrop.app.data.AlertType
import com.damdrop.app.data.AppDatabase
import com.damdrop.app.data.CheckEvent
import com.damdrop.app.data.DealScoreCalculator
import com.damdrop.app.data.FakeDiscountDetector
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.PriceParser
import com.damdrop.app.data.Product
import com.damdrop.app.util.SnoozeUtils
import com.damdrop.app.web.READ_PRICE_FN_JS
import com.damdrop.app.web.readPriceCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.math.abs

/** Result of reading the page once. */
data class PageRead(
    val found: Boolean,
    val text: String,
    val struckThrough: Boolean,
    val outOfStock: Boolean,
    val matchedBy: String,
    val hasNumber: Boolean,
)

enum class CheckOutcome { OK, OUT_OF_STOCK, FAILED, SKIPPED }

data class CheckResult(val productId: Long, val outcome: CheckOutcome)

/**
 * Pure reselect gate: notify the user to re-select the price element only
 * after [Constants.FAILED_CHECK_NOTIFY_AFTER] consecutive failed checks,
 * and only once per failure streak. Extracted as a top-level pure function
 * so the 1/2/3/4-count matrix is unit-testable without Context, Room or a
 * WebView (see PriceCheckerReselectTest). Behavior-identical to the inline
 * gate it replaces in [PriceChecker.handleFailed]; no logic change.
 */
fun shouldNotifyReselect(failedCount: Int, reselectNotified: Boolean): Boolean =
    failedCount >= Constants.FAILED_CHECK_NOTIFY_AFTER && !reselectNotified

/**
 * The single source of truth for "check one product". Used by the background
 * worker, the manual "Check now" button, and WishlistViewModel.startTracking.
 * Never invents a price.
 *
 * checkProduct itself does NOT filter by status/paused: startTracking relies
 * on it to check a WISHLIST product once (audit B2 — a guard here made
 * startTracking fail forever). Every caller that must only check tracking
 * products guards first: PriceCheckWorker.runCheckPipeline (worker path),
 * HomeViewModel / DetailViewModel.checkNow (manual path), and checkAllDue
 * (bulk path). A skipped check returns SKIPPED: no price is read and
 * nothing is recorded.
 */
object PriceChecker {

    /**
     * Check every TRACKING product that is due (interval elapsed since last
     * check). Paused and wishlist products are filtered out here — never
     * checked by a bulk pass (audit B2: the status guard lives in the
     * callers, not in [checkProductInternal]).
     */
    suspend fun checkAllDue(appContext: Context) {
        val db = AppDatabase.getInstance(appContext)
        val now = System.currentTimeMillis()
        val due = db.productDao().getAllOnce()
            .filter { it.status == Constants.STATUS_TRACKING && !it.paused }
            .filter { isDue(it, now) }
        for (product in due) {
            runCatching { checkProduct(appContext, product.id) }
        }
    }

    fun isDue(product: Product, now: Long): Boolean {
        val last = product.lastCheckedAt ?: return true
        val intervalMs = product.intervalMinutes.coerceAtLeast(Constants.INTERVAL_15_MIN).toLong() * 60_000L
        return now - last >= intervalMs
    }

    /** Check one product by id; returns the outcome. Refreshes the widget after every check. */
    suspend fun checkProduct(appContext: Context, productId: Long): CheckResult {
        val result = checkProductInternal(appContext, productId)
        com.damdrop.app.widget.DamDropWidgetProvider.refresh(appContext)
        return result
    }

    private suspend fun checkProductInternal(appContext: Context, productId: Long): CheckResult {
        val db = AppDatabase.getInstance(appContext)
        val product = db.productDao().getById(productId)
            ?: return CheckResult(productId, CheckOutcome.FAILED)
        // No status/paused guard here — deliberately (audit B2).
        // WishlistViewModel.startTracking checks a WISHLIST product through
        // this exact path and needs OK to move it to TRACKING; a guard here
        // would make startTracking fail forever. Callers that must only
        // check tracking products guard first: PriceCheckWorker
        // .runCheckPipeline (worker), HomeViewModel / DetailViewModel
        // .checkNow (manual), checkAllDue (bulk). Those paths return
        // SKIPPED for a paused/wishlist product: "no check ran" — NOT a
        // failed read, so it must not count toward the re-select streak
        // or show a failure notification; the ViewModels surface it as
        // "paused / wishlist".
        val now = System.currentTimeMillis()

        val read = loadAndRead(appContext, product, Constants.PAGE_LOAD_TIMEOUT_MS)

        // ---- out of stock ----
        if (read.outOfStock) {
            handleOutOfStock(appContext, db, product, now)
            return CheckResult(productId, CheckOutcome.OUT_OF_STOCK)
        }

        // ---- struck-through trap: never record a discounted struck price ----
        if (read.struckThrough) {
            handleFailed(appContext, db, product, now)
            return CheckResult(productId, CheckOutcome.FAILED)
        }

        // ---- no price readable ----
        val parsed = if (read.found && read.hasNumber) PriceParser.parse(read.text) else null
        if (parsed == null) {
            handleFailed(appContext, db, product, now)
            return CheckResult(productId, CheckOutcome.FAILED)
        }

        // ---- currency changed between checks: flag for re-selection, never draw a mixed chart ----
        if (product.currency.isNotBlank() && parsed.currency.isNotBlank() && parsed.currency != product.currency) {
            handleFailed(appContext, db, product, now)
            return CheckResult(productId, CheckOutcome.FAILED)
        }

        // ---- re-verify suspicious reading (>=50% swing): re-check once immediately ----
        val prev = product.currentPrice
        var finalPrice = parsed.amount
        var finalCurrency = parsed.currency
        if (prev != null && prev != 0.0 && abs(finalPrice - prev) / abs(prev) >= Constants.SUSPICIOUS_CHANGE_FACTOR) {
            val second = loadAndRead(appContext, product, Constants.PAGE_LOAD_TIMEOUT_MS)
            val parsed2 = if (second.found && second.hasNumber && !second.struckThrough && !second.outOfStock) {
                PriceParser.parse(second.text)
            } else null
            if (parsed2 != null && agrees(finalPrice, parsed2.amount)) {
                finalPrice = parsed2.amount
                finalCurrency = parsed2.currency
            } else {
                // two reads disagree -> failed check, record nothing
                handleFailed(appContext, db, product, now)
                return CheckResult(productId, CheckOutcome.FAILED)
            }
        }

        val currency = finalCurrency.ifEmpty { product.currency }
        handleSuccess(appContext, db, product, now, finalPrice, currency, read.text)
        return CheckResult(productId, CheckOutcome.OK)
    }

    private fun agrees(a: Double, b: Double): Boolean =
        abs(a - b) <= maxOf(0.01, abs(a) * 0.01)

    // ---------------- success ----------------

    private suspend fun handleSuccess(
        appContext: Context,
        db: AppDatabase,
        product: Product,
        now: Long,
        newPrice: Double,
        currency: String,
        rawText: String,
    ) {
        val prevPrice = product.currentPrice
        db.pricePointDao().insert(
            PricePoint(
                productId = product.id,
                price = newPrice,
                currency = currency,
                priceText = rawText.ifBlank { null },
                recordedAt = now,
                status = Constants.STATUS_OK,
            )
        )

        // target-notified bookkeeping
        val target = product.targetPrice
        val reachedTarget = target != null && newPrice <= target
        val targetNotified = when {
            target == null -> false
            reachedTarget -> product.targetNotified  // keep; decider uses it; we reset after firing below
            else -> false                             // price rose back above target -> re-arm
        }

        // Decide alerts BEFORE mutating targetNotified. Single decision, so one
        // check emits at most ONE notification — precedence:
        // SUSPICIOUS_CHANGE > TARGET_REACHED > DROP / RISE > NONE.
        val percent = product.thresholdPercent.takeIf { it > 0 } ?: Constants.DEFAULT_THRESHOLD_PERCENT
        val absolute = product.thresholdAbsolute.takeIf { it >= 0 } ?: Constants.DEFAULT_THRESHOLD_ABSOLUTE
        val decision = AlertDecider.decide(
            prevPrice, newPrice, percent, absolute,
            dropEnabled = product.alertDropEnabled,
            riseEnabled = product.alertRiseEnabled,
            targetEnabled = product.alertTargetEnabled,
            targetPrice = target,
            targetAlreadyNotified = targetNotified,
        )


    // Deal score + fake-discount verdict from the price history (Phase B).
    // The background read has no fresh shown-original price, so the stored
    // originalShownPrice is reused for the fake-discount check.
    val points = db.pricePointDao().getForProduct(product.id)
    val fake = FakeDiscountDetector.detect(points, newPrice, product.originalShownPrice)
    val deal = DealScoreCalculator.calculate(points, newPrice, fake.verdict, now)
        // Feature 13: re-read the CURRENT row before writing back and before
        // deciding delivery. A snooze saved while this check was in flight
        // must survive the write and mute THIS check's notification.
        val fresh = db.productDao().getById(product.id) ?: product
        db.productDao().update(
            product.copy(
                snoozedUntil = fresh.snoozedUntil,
                currentPrice = newPrice,
                currency = currency,
                lastCheckedAt = now,
                lastCheckStatus = Constants.STATUS_OK,
                consecutiveFailedChecks = 0,
                reselectNotified = false,
                lastCheckedStatusMessage = null,
                // Only a fired target alert consumes the crossing: a suspicious
                // read below the target must NOT set targetNotified, or the
                // alert for that crossing is silently lost.
                targetNotified = when {
                    target == null -> false
                    decision == AlertDecision.TARGET_REACHED -> true
                    !reachedTarget -> false // rose back above target -> re-arm
                    else -> product.targetNotified
                },
        originalShownPrice = product.originalShownPrice,
        fakeVerdict = fake.verdict.name,
        fakeBaseline = fake.baseline,
        fakeRealDiscount = fake.realDiscountPercent,
        dealScore = deal.score.takeIf { it >= 0 },
        dealBand = deal.band.name.takeIf { deal.band != DealScoreCalculator.Band.NO_DATA },
        dealComputedAt = now,
            )
        )

        Notifications.ensureChannel(appContext)
        // A halved/doubled price is a suspicious read, not a real deal:
        // record it, but never alert on it (kit rule, AlertDecision.SUSPICIOUS_CHANGE).
        // The single decision above already encodes the suspicious check, so
        // SUSPICIOUS_CHANGE (and NONE) simply map to no notification.
        val event = when (decision) {
            AlertDecision.DROP -> AlertEvent(AlertType.DROP, prevPrice, newPrice, currency)
            AlertDecision.RISE -> AlertEvent(AlertType.RISE, prevPrice, newPrice, currency)
            AlertDecision.TARGET_REACHED -> AlertEvent(AlertType.TARGET, prevPrice, newPrice, currency, targetPrice = target)
            else -> null
        }
        // Feature 13: price alerts are muted while snoozed. Evaluate against
        // the fresh row (a snooze saved mid-check applies to this check).
        // Tracker-health notices (reselect, check-failed) still post - they
        // are about the tracker working, not about the price.
        if (event != null && SnoozeUtils.allowPriceAlert(fresh, System.currentTimeMillis())) {
            Notifications.notifyAlert(appContext, product, event)
        }
    }

    // ---------------- out of stock ----------------

    private suspend fun handleOutOfStock(appContext: Context, db: AppDatabase, product: Product, now: Long) {
        val wasOutOfStock = product.lastCheckStatus == Constants.STATUS_OUT_OF_STOCK
        db.checkEventDao().insert(CheckEvent(productId = product.id, type = Constants.STATUS_OUT_OF_STOCK, recordedAt = now))
        // Feature 13: preserve a snooze saved mid-check, and mute the
        // OUT_OF_STOCK price alert while snoozed (state is still recorded).
        val fresh = db.productDao().getById(product.id) ?: product
        db.productDao().update(
            product.copy(
                snoozedUntil = fresh.snoozedUntil,
                lastCheckedAt = now,
                lastCheckStatus = Constants.STATUS_OUT_OF_STOCK,
                // not a "failed read"; don't count toward re-select; don't insert price 0
            )
        )
        if (!wasOutOfStock && SnoozeUtils.allowPriceAlert(fresh, System.currentTimeMillis())) {
            Notifications.ensureChannel(appContext)
            Notifications.notifyOutOfStock(appContext, product)
        }
    }

    // ---------------- failed ----------------

    private suspend fun handleFailed(appContext: Context, db: AppDatabase, product: Product, now: Long) {
        db.checkEventDao().insert(CheckEvent(productId = product.id, type = Constants.STATUS_FAILED, recordedAt = now))
        val failedCount = product.consecutiveFailedChecks + 1
        // Notify re-select only after FAILED_CHECK_NOTIFY_AFTER consecutive
        // failures, and only ONCE per failure streak; never spam every 15 min.
        val shouldNotify = shouldNotifyReselect(failedCount, product.reselectNotified)
        db.productDao().update(
            product.copy(
                lastCheckedAt = now,
                lastCheckStatus = Constants.STATUS_FAILED,
                consecutiveFailedChecks = failedCount,
                reselectNotified = product.reselectNotified || shouldNotify,
                lastCheckedStatusMessage = "failed",
            )
        )
        // Tracker-health notice: a snooze never mutes "re-select your price".
        if (shouldNotify && SnoozeUtils.allowTrackerNotice(product, now)) {
            Notifications.ensureChannel(appContext)
            Notifications.notifyReselectNeeded(appContext, product)
        }
    }

    // ---------------- headless WebView reading ----------------

    private suspend fun loadAndRead(appContext: Context, product: Product, timeoutMs: Long): PageRead =
        withTimeoutOrNull(timeoutMs) { readOnce(appContext, product, timeoutMs) }
            ?: PageRead(found = false, text = "", struckThrough = false, outOfStock = false, matchedBy = "timeout", hasNumber = false)

    private suspend fun readOnce(appContext: Context, product: Product, timeoutMs: Long): PageRead =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val context = appContext.applicationContext
                val handler = Handler(Looper.getMainLooper())
                val webView = WebView(context)
                var done = false

                val argsJson = JSONObject().apply {
                    put("selector", product.selector)
                    put("xpath", product.xpath)
                    put("savedText", product.elementTextFallback)
                }.toString()

                fun finish(result: PageRead) {
                    if (done) return
                    done = true
                    handler.removeCallbacksAndMessages(null)
                    runCatching { webView.destroy() }
                    if (cont.isActive) cont.resume(result)
                }

                fun attemptRead(view: WebView, attemptsLeft: Int) {
                    if (done) return
                    view.evaluateJavascript(READ_PRICE_FN_JS, null)
                    view.evaluateJavascript(readPriceCall(argsJson)) { json ->
                        val read = parseRead(json)
                        val gotSomething = read.found && (read.hasNumber || read.outOfStock)
                        if (gotSomething || read.outOfStock || attemptsLeft <= 0) {
                            finish(read)
                        } else {
                            handler.postDelayed({ attemptRead(view, attemptsLeft - 1) }, Constants.PAGE_RETRY_DELAY_MS)
                        }
                    }
                }

                webView.settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                webView.clearCache(true)
                webView.settings.javaScriptEnabled = true
                webView.settings.domStorageEnabled = true
                webView.settings.userAgentString = webView.settings.userAgentString + " DamDrop"
                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (view != null) attemptRead(view, Constants.PAGE_RETRY_COUNT)
                    }

                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                        if (request?.isForMainFrame == true && view != null) {
                            // page may still have partial content; try once, else timeout fires
                            attemptRead(view, 1)
                        }
                    }
                }

                // hard 30s timeout safety net inside our own scope too
                handler.postDelayed({ finish(PageRead(false, "", false, false, "timeout", false)) }, timeoutMs)
                cont.invokeOnCancellation { handler.post { runCatching { webView.destroy() } } }

                webView.loadUrl(product.url)
            }
        }

    /**
     * Parse one headless-WebView read. Internal (not private) so the key mapping
     * is unit-testable (PriceCheckerParseReadTest): the JS payload uses
     * "priceText"/"isStruckThrough" and a wrong key here fails EVERY background
     * check silently (audit B1 — parseRead used to read "text"/"struckThrough",
     * which the JS never sends, so read.text was always "" and parse() null).
     */
    internal fun parseRead(json: String?): PageRead {
        if (json.isNullOrBlank() || json == "null") return PageRead(false, "", false, false, "none", false)
        return runCatching {
            // evaluateJavascript returns a JSON-encoded string; our fn returns a JSON object.
            val raw = json
            val o = if (raw.startsWith("\"")) JSONObject(JSONObject("{\"v\":$raw}").getString("v")) else JSONObject(raw)
            PageRead(
                found = o.optBoolean("found", false),
                // The JS sends "priceText" (legacy "text" kept as fallback, mirroring Selection.fromJson).
                text = o.optString("priceText", "").ifEmpty { o.optString("text", "") },
                // The JS sends "isStruckThrough" (legacy "struckThrough" kept as fallback).
                // BOTH keys must be fixed together: fixing only "text" would open the
                // struck-price hole (a crossed-out original recorded as the current price).
                struckThrough = o.optBoolean("isStruckThrough", false) ||
                    o.optBoolean("struckThrough", false),
                outOfStock = o.optBoolean("outOfStock", false),
                matchedBy = o.optString("matchedBy", "none"),
                hasNumber = o.optBoolean("hasNumber", false),
            )
        }.getOrDefault(PageRead(false, "", false, false, "parse", false))
    }
}




