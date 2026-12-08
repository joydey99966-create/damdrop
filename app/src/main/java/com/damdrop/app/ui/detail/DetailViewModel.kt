package com.damdrop.app.ui.detail
import kotlinx.coroutines.flow.asSharedFlow
import com.damdrop.app.data.AlertType
import com.damdrop.app.data.AlertEvent
import com.damdrop.app.data.BackupRepository

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.R
import com.damdrop.app.data.AppDatabase
import com.damdrop.app.data.CheckEvent
import com.damdrop.app.data.Coupon
import com.damdrop.app.data.CrossShopMatcher
import com.damdrop.app.data.DealScoreCalculator
import com.damdrop.app.data.DealScoreResult
import com.damdrop.app.data.FakeDiscountDetector
import com.damdrop.app.data.FakeDiscountResult
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.PriceStats
import com.damdrop.app.data.PriceStatsCalculator
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import com.damdrop.app.ui.share.DealCardData
import java.time.LocalDate
import com.damdrop.app.ui.share.ChartImageData
import com.damdrop.app.ui.share.ChartImagePoint
import com.damdrop.app.ui.share.ChartImageRenderer
import com.damdrop.app.ui.share.ChartImageSpec
import com.damdrop.app.ui.share.DealCardPoint
import com.damdrop.app.ui.share.ShareHelper
import com.damdrop.app.util.SnoozeUtils
import com.damdrop.app.worker.CheckOutcome
import com.damdrop.app.worker.Notifications
import com.damdrop.app.worker.PriceChecker
import com.damdrop.app.worker.WorkScheduler
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Longest note the UI accepts (feature 06). */
const val MAX_NOTE_CHARS = 500

data class DetailUiState(
    val product: Product? = null,
    val history: List<PricePoint> = emptyList(),
    val events: List<CheckEvent> = emptyList(),
    val stats: PriceStats = PriceStats(null, null, null, emptySet()),
    val lowestSeen: Double? = null,
    val highestSeen: Double? = null,
    /** Live deal score, recomputed from the history (never a stored guess). */
    val dealScore: DealScoreResult? = null,
    /** Live fake-discount verdict, recomputed from the history. */
    val fakeDiscount: FakeDiscountResult? = null,
    /** On-device quick cross-shop matches (other tracked products). */
    val crossShopMatches: List<CrossShopMatcher.Candidate> = emptyList(),
    val crossShopSearched: Boolean = false,
    /** Coupons for this product's shop (blocked codes already excluded). */
    val coupons: List<Coupon> = emptyList(),
)

/**
 * Detail ViewModel (Phase C rewrite — replaces ProductDetailViewModel).
 *
 * The product flow goes through [ProductRepository] (VERIFICATION.md
 * contract); points and check events come from the DAOs, which the
 * repository does not expose as streams. Deal score and fake-discount
 * verdict are recomputed live from the price history on every emission
 * — the stored product fields are only a cache for the Home card badges.
 * Not enough history (< 3 points or < 7 days) yields NO_DATA /
 * NOT_ENOUGH_DATA, never an invented score or verdict.
 */
class DetailViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = ProductRepository.getInstance(app)
    private val db = AppDatabase.getInstance(app)

    fun stateFor(productId: Long): StateFlow<DetailUiState> =
        combine(
            repository.observeAllProducts().map { list -> list.firstOrNull { it.id == productId } },
            db.pricePointDao().observeForProduct(productId),
            db.checkEventDao().observeForProduct(productId),
            _crossShop,
            _coupons,
        ) { product, points, events, crossShop, coupons ->
            val stats = PriceStatsCalculator.of(points)
            val current = product?.currentPrice
            val fake = if (product != null && current != null) {
                FakeDiscountDetector.detect(points, current, product.originalShownPrice)
            } else {
                null
            }
            val deal = if (product != null && current != null && fake != null) {
                DealScoreCalculator.calculate(points, current, fake.verdict)
            } else {
                null
            }
            DetailUiState(
                product = product,
                history = points,
                events = events,
                stats = stats,
                lowestSeen = stats.lowest?.price,
                highestSeen = stats.highest?.price,
                dealScore = deal,
                fakeDiscount = fake,
                crossShopMatches = crossShop.first,
                crossShopSearched = crossShop.second,
                coupons = coupons,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailUiState())

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _crossShop = MutableStateFlow<Pair<List<CrossShopMatcher.Candidate>, Boolean>>(
        emptyList<CrossShopMatcher.Candidate>() to false,
    )
    private val _coupons = MutableStateFlow<List<Coupon>>(emptyList())

    /**
     * One-shot "check now" outcomes, surfaced to DetailScreen as a snackbar
     * (audit F2). Emits string-resource ids; the screen resolves them.
     * Nothing is emitted for OK / OUT_OF_STOCK (the detail already updates).
     * tryEmit, not emit: a snackbar must never suspend the check coroutine
     * if the screen is not collecting (worst case a rapid second message
     * is dropped, which is harmless here).
     */
    private val _checkMessages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val checkMessages: SharedFlow<Int> = _checkMessages.asSharedFlow()

    /** Which "check skipped" message fits this product (paused wins over wishlist). */
    private fun skippedMessageRes(product: Product): Int =
        if (product.paused) R.string.v4_check_skipped_paused else R.string.v4_check_skipped_wishlist

    /** Manual "Check now" — same logic as the background worker. */
    fun checkNow(productId: Long) {
        if (_checking.value) return
        viewModelScope.launch {
            val product = repository.getProduct(productId)
            // Guard (worker/notification audit, 3 Dec 2026): never check a
            // paused product or a wishlist product. A skipped check is
            // surfaced, not silent (audit F2); a failed check posts the
            // existing failure notification.
            if (product == null || product.paused || product.status != Constants.STATUS_TRACKING) {
                if (product != null) _checkMessages.tryEmit(skippedMessageRes(product))
                return@launch
            }
            _checking.value = true
            val result = runCatching { PriceChecker.checkProduct(getApplication(), productId) }.getOrNull()
            _checking.value = false
            when (result?.outcome) {
                CheckOutcome.SKIPPED -> _checkMessages.tryEmit(skippedMessageRes(product))
                CheckOutcome.FAILED, null -> Notifications.showCheckFailed(getApplication(), product)
                CheckOutcome.OK, CheckOutcome.OUT_OF_STOCK -> { /* already handled */ }
            }
        }
    }

    /** All per-product settings save immediately to Room and take effect on next check. */
    fun saveSettings(
        productId: Long,
        drop: Boolean,
        rise: Boolean,
        targetEnabled: Boolean,
        targetPrice: Double?,
        thresholdPercent: Double,
        thresholdAbsolute: Double,
        intervalMinutes: Int,
        onSaved: () -> Unit,
    ) {
        viewModelScope.launch {
            val p = repository.getProduct(productId) ?: return@launch
            val current = p.currentPrice
            // F1 fix (audit-worker-fix, 3 Dec 2026): a target set ABOVE the
            // current price can never fire through the normal check path.
            // AlertDecider only fires TARGET when the price just crossed
            // down (prevPrice > targetPrice), and the add flow pre-fills
            // currentPrice, so prevPrice is never null and already <= the
            // target. When the newly saved target is already met, tell the
            // user now instead of waiting for a crossing that will never
            // come. The decider itself is untouched (option B).
            val targetAlreadyMet = targetEnabled &&
                targetPrice != null && current != null && current <= targetPrice
            val fireTargetNow = targetAlreadyMet && !p.targetNotified
            val saved = p.copy(
                alertDropEnabled = drop,
                alertRiseEnabled = rise,
                alertTargetEnabled = targetEnabled && targetPrice != null,
                targetPrice = targetPrice,
                thresholdPercent = thresholdPercent.coerceIn(0.0, 100.0),
                thresholdAbsolute = thresholdAbsolute.coerceAtLeast(0.0),
                intervalMinutes = when (intervalMinutes) {
                    Constants.INTERVAL_1_HOUR -> Constants.INTERVAL_1_HOUR
                    Constants.INTERVAL_6_HOURS -> Constants.INTERVAL_6_HOURS
                    else -> Constants.INTERVAL_15_MIN
                },
                // targetNotified now records "the saved target is already
                // met and the user has been told": true when met (fired
                // just now, or fired on an earlier save), false when not
                // met — re-armed for a future crossing, as before.
                targetNotified = targetAlreadyMet,
            )
            repository.updateProduct(saved)
            // Feature 13: an already-met target saved while snoozed is muted.
            // Bookkeeping above still records it, so no stale TARGET fires
            // later on expiry / unmute - alerts resume from the next fresh check.
            if (fireTargetNow && current != null && targetPrice != null &&
                SnoozeUtils.allowPriceAlert(p, System.currentTimeMillis())
            ) {
                Notifications.notifyAlert(
                    getApplication(),
                    saved,
                    AlertEvent(
                        AlertType.TARGET,
                        current,
                        current,
                        saved.currency,
                        targetPrice = targetPrice,
                    ),
                )
            }
            onSaved()
        }
    }

    /** Pause / resume checks. Synced with Home via Room. */

    fun setPaused(productId: Long, paused: Boolean) {
        viewModelScope.launch {
            val p = repository.getProduct(productId) ?: return@launch
            repository.updateProduct(p.copy(paused = paused))
        }
    }

    fun setStatus(productId: Long, status: String) {
        viewModelScope.launch {
            val p = repository.getProduct(productId) ?: return@launch
            repository.updateProduct(p.copy(status = status))
        }
    }

    fun setBuyList(productId: Long, buyList: Boolean) {
        viewModelScope.launch {
            val p = repository.getProduct(productId) ?: return@launch
            repository.updateProduct(p.copy(isBuyList = buyList))
        }
    }

    /** Feature 13: snooze alerts for 7 or 30 days, or turn off. */
    fun setSnooze(productId: Long, days: Int?) {
        viewModelScope.launch {
            val p = repository.getProduct(productId) ?: return@launch
            val snoozedUntil = days?.let { System.currentTimeMillis() + days.toLong() * 24 * 60 * 60 * 1000L }
            repository.updateProduct(p.copy(snoozedUntil = snoozedUntil))
        }
    }

    /** Clear snooze (unmute). */
    fun clearSnooze(productId: Long) {
        viewModelScope.launch {
            val p = repository.getProduct(productId) ?: return@launch
            repository.updateProduct(p.copy(snoozedUntil = null))
        }
    }

    /**
     * Save the note (max [MAX_NOTE_CHARS]) and its reminder (feature 06).
     * A reminder schedules one-time WorkManager work; clearing it cancels
     * the pending work. Past times are rejected by the caller.
     */
    fun saveNote(productId: Long, note: String, reminderAt: Long?, context: Context) {
        viewModelScope.launch {
            val p = repository.getProduct(productId) ?: return@launch
            val cleanNote = note.take(MAX_NOTE_CHARS).trim().ifEmpty { null }
            repository.updateProduct(p.copy(note = cleanNote, reminderAt = reminderAt))
            val appContext = context.applicationContext
            if (reminderAt != null && cleanNote != null) {
                WorkScheduler.scheduleReminder(appContext, productId, reminderAt, cleanNote)
            } else {
                WorkScheduler.cancelReminder(appContext, productId)
            }
        }
    }

    /**
     * Quick cross-shop search (feature 09, on-demand only — never
     * automatic). Matches this product against OTHER tracked products
     * from other shops, on-device, via [CrossShopMatcher]. The full
     * shop-search flow lives in CrossShopScreen; this panel is the quick
     * local version. Updates [Product.lastCrossShopSearchAt].
     */
    fun quickCrossShop(productId: Long) {
        viewModelScope.launch {
            val product = repository.getProduct(productId) ?: return@launch
            val current = product.currentPrice ?: return@launch
            val others = repository.getAllProductsOnce()
                .filter {
                    it.id != productId &&
                        it.status == Constants.STATUS_TRACKING &&
                        it.shopDomain != product.shopDomain &&
                        it.currentPrice != null
                }
            val candidates = others.map {
                CrossShopMatcher.Candidate(
                    title = it.name,
                    shop = it.shopDomain,
                    url = it.url,
                    price = it.currentPrice ?: 0.0,
                    currency = it.currency,
                )
            }
            val matches = CrossShopMatcher.match(product.name, current, product.currency, candidates)
            repository.updateProduct(product.copy(lastCrossShopSearchAt = System.currentTimeMillis()))
            _crossShop.value = matches to true
        }
    }

    /** Load this product's shop coupons (local JSON imports only, feature 10). */
    fun loadCoupons(productId: Long) {
        viewModelScope.launch {
            val product = repository.getProduct(productId) ?: return@launch
            val shop = product.shopDomain.trim().lowercase()
            val blocked = repository.getBlockedCouponCodes()
                .map { it.shop.trim().lowercase() to it.code.trim().uppercase() }.toSet()
            _coupons.value = repository.getCoupons()
                .filter { it.shop.trim().lowercase() == shop }
                .filter { (it.shop.trim().lowercase() to it.code.trim().uppercase()) !in blocked }
            .filter { it.expiry == null || !it.expiry.isBefore(LocalDate.now()) }
        }
    }

    /** "Don't show this code again" — survives re-imports (feature 10). */
    fun blockCoupon(shop: String, code: String, productId: Long) {
        viewModelScope.launch {
            repository.blockCouponCode(shop, code)
            loadCoupons(productId)
        }
    }

    /**
     * Share a deal card (feature 02). Same rules as Home: no badge without
     * a drop, no chart with < 2 points. [onResult] reports whether the
     * Sharesheet opened.
     */
    fun shareDealCard(context: Context, productId: Long, bangla: Boolean, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val product = repository.getProduct(productId)
            if (product == null) {
                onResult(false)
                return@launch
            }
            val current = product.currentPrice
            if (current == null) {
                onResult(false)
                return@launch
            }
            val points = repository.getPoints(productId)
            val sorted = points.sortedBy { it.recordedAt }
            val last30 = sorted.filter { it.recordedAt >= System.currentTimeMillis() - 30L * 86_400_000L }
            val old = sorted.dropLast(1).lastOrNull()?.price ?: product.originalShownPrice
            val dropPercent = if (old != null && old > current) (old - current) / old * 100.0 else null
            val lowest30 = last30.minOfOrNull { it.price }
            val data = DealCardData(
                productName = product.name,
                shop = product.shopDomain,
                currency = product.currency,
                currentPrice = current,
                oldPrice = old,
                dropPercent = dropPercent,
                savedAmount = if (dropPercent != null && old != null) old - current else null,
                points = last30.map { DealCardPoint(it.recordedAt, it.price) },
                isLowest30 = lowest30 != null && current <= lowest30,
                bangla = bangla,
            )
            val fileName = "deal-${product.id}-${System.currentTimeMillis()}"
            val shareText = "${product.name} — ${product.shopDomain}"
            onResult(ShareHelper.shareDealCard(context, data, fileName, shareText) != null)
        }
    }

    /**
     * Feature 15: share the 90-day chart, always 90 days regardless of the
     * range selected on screen. Same cache + FileProvider + Sharesheet path
     * as the deal card. Fewer than 2 points -> no image, no sheet.
     */
    fun shareChart(context: Context, productId: Long, bangla: Boolean, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val product = repository.getProduct(productId)
            val current = product?.currentPrice
            if (product == null || current == null) {
                onResult(false)
                return@launch
            }
            val now = System.currentTimeMillis()
            val points = repository.getPoints(productId).map {
                ChartImagePoint(it.recordedAt, it.price)
            }
            val last90 = ChartImageSpec.selectPoints(points, now)
            if (!ChartImageSpec.canRender(points, now)) {
                onResult(false)
                return@launch
            }
            val data = ChartImageData(
                productName = product.name,
                shop = product.shopDomain,
                currency = product.currency,
                currentPrice = current,
                points = last90,
                bangla = bangla,
            )
            val bitmap = ChartImageRenderer.render(data, now)
            val priceText = ChartImageSpec.money(current, product.currency, bangla)
            val shareText = context.getString(R.string.v4_share_chart_text, product.name, priceText)
            val fileName = "chart-${product.id}-$now"
            onResult(ShareHelper.shareBitmap(context, bitmap, fileName, shareText) != null)
        }
    }

    /**
     * Feature 22: Share the product's full price history as CSV.
     * Always exports the full history (not just the selected chart range).
     * Fewer than 1 price point -> no file, no sheet.
     */
    fun sharePriceHistoryCsv(context: Context, productId: Long, bangla: Boolean, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val product = repository.getProduct(productId)
            val current = product?.currentPrice
            if (product == null || current == null) {
                onResult(false)
                return@launch
            }
            val points = repository.getPoints(productId)
            if (points.isEmpty()) {
                onResult(false)
                return@launch
            }
            val csv = BackupRepository.exportPriceHistoryCsv(context, productId)
            val priceText = formatAmount(current)
            val shareText = context.getString(R.string.v4_share_price_history_text, product.name, priceText)
            val fileName = sanitizeFileName("${product.name}-price-history.csv")
            onResult(ShareHelper.shareCsv(context, csv, fileName, shareText) != null)
        }
    }

    fun delete(productId: Long, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val p = repository.getProduct(productId)
            if (p != null) repository.deleteProduct(p)
            onDeleted()
        }
    }

    /** Format a price as a raw number (no currency symbol, no thousands separators). */
    private fun formatAmount(amount: Double): String {
        val rounded = Math.round(amount * 100.0) / 100.0
        return if (rounded == Math.floor(rounded) && !rounded.isInfinite()) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
    }

    /** Sanitize a product name for use in a filename: replace illegal chars with '-'. */
    private fun sanitizeFileName(name: String): String {
        val safe = name.replace(Regex("[/\\:*?\"<>|\u0000-\u001f]"), "-")
        return if (safe.isBlank()) "product-price-history.csv" else safe
    }
}
