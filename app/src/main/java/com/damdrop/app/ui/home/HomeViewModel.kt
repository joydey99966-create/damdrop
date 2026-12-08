package com.damdrop.app.ui.home

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.Prefs
import com.damdrop.app.R
import com.damdrop.app.data.AppDatabase
import com.damdrop.app.data.BestDeal
import com.damdrop.app.data.BuyListTotal
import com.damdrop.app.data.BuyListTotals
import com.damdrop.app.data.BiggestDropCalculator
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductDrop
import com.damdrop.app.data.ProductRepository
import com.damdrop.app.data.ShopChip
import com.damdrop.app.data.ShopFilter
import com.damdrop.app.data.StatsCalculator
import com.damdrop.app.data.UrlNormalizer
import com.damdrop.app.ui.share.DealCardData
import com.damdrop.app.ui.share.DealCardPoint
import com.damdrop.app.ui.share.ShareHelper
import com.damdrop.app.util.ClipboardHelper
import com.damdrop.app.util.DateUtils
import com.damdrop.app.worker.CheckOutcome
import com.damdrop.app.worker.Notifications
import com.damdrop.app.worker.PriceChecker
import com.damdrop.app.worker.WorkScheduler
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Home list tab (category chips). */
enum class HomeTab { ALL, TRACKING, WISHLIST, BUY_LIST, BIGGEST_DROP }

/** Home sort order (v4: biggest drop / newest / name). */
enum class SortOrder { BIGGEST_DROP, NEWEST, NAME }

/** One row on the home list. Raw numbers only — the screen formats them. */
data class ProductRow(
    val product: Product,
    val currentPrice: Double?,
    val previousPrice: Double?,
    val lowestSeen: Double?,
    val changeSinceLastCheckPct: Double?, // null if not computable
    val changeDirection: Int, // -1 down, 0 flat/unknown, +1 up
    val lastCheckedAt: Long?,
    val nextCheckAt: Long?,
)

data class HomeUiState(
    val rows: List<ProductRow> = emptyList(),
    val query: String = "",
    val sort: SortOrder = SortOrder.BIGGEST_DROP,
    val tab: HomeTab = HomeTab.ALL,
    val loading: Boolean = true,
    val checkingAll: Boolean = false,
    val checkingIds: Set<Long> = emptySet(),
    /** Saved this month, one total per currency (never converted, never mixed). */
    val savedThisMonth: Map<String, Double> = emptyMap(),
    val savedAllTime: Map<String, Double> = emptyMap(),
    val productsTracked: Int = 0,
    val trackingCount: Int = 0,
    val wishlistCount: Int = 0,
    val checkedToday: Int = 0,
    val bestDeal: BestDeal? = null,
    val biggestDropToday: List<ProductDrop> = emptyList(),
    val buyListTotals: Map<String, BuyListTotal> = emptyMap(),
    /** Clipboard URL offered in the banner, null when nothing to offer. */
    val clipboardUrl: String? = null,
    /** Feature 12: shop chips from the live list (counts under current search). */
    val shopChips: List<ShopChip> = emptyList(),
    /** Feature 12: selected shop key, or null for All. Session-only. */
    val selectedShop: String? = null,
)

/**
 * Home ViewModel (Phase C rewrite).
 *
 * Products come from [ProductRepository] (VERIFICATION.md contract). Price
 * points come from the DAO's live [observeAll] flow — the repository has no
 * points stream, and the home list must update when a background check
 * writes new points (a one-shot getPoints per product would go stale).
 * Check events are not needed on Home.
 *
 * Stats (saved this month, best deal, biggest drop today, buy-list totals)
 * are recomputed from the live Room data on every emission — never stored,
 * never invented. A product with a price rise contributes 0 to saved
 * totals (StatsCalculator); the buy-list "before" total is the
 * first-tracked price (BuyListTotals).
 */
class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = ProductRepository.getInstance(app)
    private val db = AppDatabase.getInstance(app)

    private val _query = MutableStateFlow("")
    private val _sort = MutableStateFlow(SortOrder.BIGGEST_DROP)
    private val _tab = MutableStateFlow(HomeTab.ALL)
    private val _checkingAll = MutableStateFlow(false)
    private val _checkingIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _clipboardUrl = MutableStateFlow<String?>(null)
    private val _shopFilter = MutableStateFlow<String?>(null)

    val state: StateFlow<HomeUiState> =
        combine(
            repository.observeAllProducts(),
            db.pricePointDao().observeAll(),
            _query,
            _sort,
            _tab,
            _checkingAll,
            _checkingIds,
            _clipboardUrl,
            _shopFilter,
        ) { args ->
    val products = args[0] as List<Product>
    val points = args[1] as List<PricePoint>
    val query = args[2] as String
    val sort = args[3] as SortOrder
    val tab = args[4] as HomeTab
    val checkingAll = args[5] as Boolean
    val checkingIds = args[6] as Set<Long>
    val clipboardUrl = args[7] as String?
    val shopFilter = args[8] as String?
            val byProduct = points.groupBy { it.productId }
            val now = System.currentTimeMillis()
            val stats = StatsCalculator.compute(
                products = products,
                pointsByProduct = byProduct,
                todayStartMillis = DateUtils.startOfTodayMillis(),
                monthStartMillis = DateUtils.startOfMonthMillis(),
            )
            // L15: the biggest-drop tab is TRACKING-only. A wishlist
            // product with points from today must never appear there
            // (audit #10) — filter the ranking here AND in the tab below.
            val trackingIds = products.filter { it.status == Constants.STATUS_TRACKING }.map { it.id }.toSet()
            val dropsToday = BiggestDropCalculator.rankToday(byProduct, DateUtils.startOfTodayMillis())
                .filter { it.productId in trackingIds }
            val buyTotals = BuyListTotals.compute(products, byProduct)

            val allRows = products.map { p -> toRow(p, byProduct[p.id].orEmpty()) }
            val tabbed = when (tab) {
                HomeTab.ALL -> allRows
                HomeTab.TRACKING -> allRows.filter { it.product.status == Constants.STATUS_TRACKING }
                HomeTab.WISHLIST -> allRows.filter { it.product.status == Constants.STATUS_WISHLIST }
                HomeTab.BUY_LIST -> allRows.filter { it.product.isBuyList }
                HomeTab.BIGGEST_DROP -> {
                    val dropIds = dropsToday.map { it.productId }.toSet()
                    allRows.filter { it.product.id in dropIds && it.product.status == Constants.STATUS_TRACKING }
                }
            }
            // Feature 12: search first (chips show counts under the current
            // search text), then shop filter, then the unchanged sort order.
            val searched = tabbed.filter {
                ShopFilter.matchesQuery(it.product.name, it.product.shopDomain, query)
            }
            // Reset to All only when the selected shop's LAST product is gone.
            // The full product list is used, so a search that hides a shop does
            // not clear the filter.
            val allShopKeys = products.map { ShopFilter.key(it.shopDomain) }
            val selectedShop = ShopFilter.resolveSelected(shopFilter, allShopKeys)
            if (selectedShop != shopFilter) _shopFilter.value = selectedShop

            val chipPairs = searched.map { row ->
                val domain = row.product.shopDomain
                ShopFilter.key(domain) to ShopFilter.labelFor(domain)
            }
            val shopChips = ShopFilter.chipsFrom(chipPairs)
            val filtered = ShopFilter.select(searched, { it.product.shopDomain }, selectedShop)
            val sorted = when (sort) {
                SortOrder.BIGGEST_DROP -> filtered.sortedByDescending {
                    it.changeSinceLastCheckPct ?: Double.NEGATIVE_INFINITY
                }
                SortOrder.NEWEST -> filtered.sortedByDescending { it.product.createdAt }
                SortOrder.NAME -> filtered.sortedBy { it.product.name.lowercase() }
            }
            HomeUiState(
                rows = sorted,
                query = query,
                sort = sort,
                tab = tab,
                loading = false,
                checkingAll = checkingAll,
                checkingIds = checkingIds,
                savedThisMonth = stats.savedThisMonth,
                savedAllTime = stats.savedAllTime,
                productsTracked = stats.productsTracked,
                trackingCount = products.count { it.status == Constants.STATUS_TRACKING },
                wishlistCount = stats.wishlistCount,
                checkedToday = stats.checkedToday,
                bestDeal = stats.bestDeal,
                biggestDropToday = dropsToday,
                buyListTotals = buyTotals,
                clipboardUrl = clipboardUrl,
                shopChips = shopChips,
                selectedShop = selectedShop,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private fun toRow(product: Product, points: List<PricePoint>): ProductRow {
        val sorted = points.sortedBy { it.recordedAt }
        val current = product.currentPrice ?: sorted.lastOrNull()?.price
        val lowest = sorted.minOfOrNull { it.price }
        val previous = sorted.dropLast(1).lastOrNull()?.price
        val lastTwo = sorted.takeLast(2)
        val changePct: Double?
        val direction: Int
        if (lastTwo.size >= 2) {
            val prev = lastTwo[0].price
            val cur = lastTwo[1].price
            changePct = if (prev != 0.0) ((cur - prev) / prev) * 100.0 else null
            direction = when {
                cur > prev -> 1
                cur < prev -> -1
                else -> 0
            }
        } else {
            changePct = null
            direction = 0
        }
        val lastChecked = product.lastCheckedAt ?: sorted.lastOrNull()?.recordedAt
        // Next check is an estimate: last check + the product's interval.
        // WorkManager's 15-minute cadence and Doze can delay it — the UI
        // never claims a check ran on time (AGENTS.md: honest last-checked).
        val nextCheck = lastChecked?.let { it + product.intervalMinutes * 60_000L }
        return ProductRow(
            product = product,
            currentPrice = current,
            previousPrice = previous,
            lowestSeen = lowest,
            changeSinceLastCheckPct = changePct,
            changeDirection = direction,
            lastCheckedAt = lastChecked,
            nextCheckAt = nextCheck,
        )
    }

    fun onQueryChange(q: String) = _query.update { q }
    fun onSortChange(s: SortOrder) = _sort.update { s }

    /** Feature 12: tapping All or the already-selected shop clears the filter. */
    fun onShopChipClick(shopKey: String?) = _shopFilter.update { current ->
        if (shopKey == null || current == shopKey) null else shopKey
    }
    fun onTabChange(t: HomeTab) = _tab.update { t }

    fun deleteProduct(product: Product) {
        viewModelScope.launch { repository.deleteProduct(product) }
    }

    /** Pause / resume checks for one product. Synced with Detail via Room. */
    fun setPaused(product: Product, paused: Boolean) {
        viewModelScope.launch { repository.updateProduct(product.copy(paused = paused)) }
    }

    /** Move between TRACKING and WISHLIST. Wishlist items are never checked. */
    fun setStatus(product: Product, status: String) {
        viewModelScope.launch { repository.updateProduct(product.copy(status = status)) }
    }

    fun setBuyList(product: Product, buyList: Boolean) {
        viewModelScope.launch { repository.updateProduct(product.copy(isBuyList = buyList)) }
    }

    /** Feature 13: one-tap unmute from the Home card (snooze Off). */
    fun clearSnooze(productId: Long) {
        viewModelScope.launch {
            val product = repository.getProduct(productId) ?: return@launch
            repository.updateProduct(product.copy(snoozedUntil = null))
        }
    }

    /**
     * One-shot "check now" outcomes, surfaced to HomeScreen as a snackbar
     * (audit F2). Emits string-resource ids; the screen resolves them.
     * Nothing is emitted for OK / OUT_OF_STOCK (the list already updates).
     * tryEmit, not emit: a snackbar must never suspend the check coroutine
     * if the screen is not collecting (worst case a rapid second message
     * is dropped, which is harmless here).
     */
    private val _checkMessages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val checkMessages: SharedFlow<Int> = _checkMessages.asSharedFlow()

    /** Which "check skipped" message fits this product (paused wins over wishlist). */
    private fun skippedMessageRes(product: Product): Int =
        if (product.paused) R.string.v4_check_skipped_paused else R.string.v4_check_skipped_wishlist

    /**
     * Per-product "Check now" — same logic as the background worker.
     * Guard (worker/notification audit, 3 Dec 2026): never check a paused
     * product or a wishlist product; the background worker skips both
     * (observeTrackingProducts filters paused=0 AND status TRACKING) and
     * manual checks must match. A skipped check is surfaced, not silent
     * (audit F2); a failed check posts the existing failure notification.
     */
    fun checkNow(productId: Long) {
        viewModelScope.launch {
            val product = repository.getProduct(productId) ?: return@launch
            if (product.paused || product.status != Constants.STATUS_TRACKING) {
                _checkMessages.tryEmit(skippedMessageRes(product))
                return@launch
            }
            _checkingIds.update { it + productId }
            val result = runCatching { PriceChecker.checkProduct(getApplication(), productId) }.getOrNull()
            _checkingIds.update { it - productId }
            when (result?.outcome) {
                CheckOutcome.SKIPPED -> _checkMessages.tryEmit(skippedMessageRes(product))
                CheckOutcome.FAILED, null -> Notifications.showCheckFailed(getApplication(), product)
                CheckOutcome.OK, CheckOutcome.OUT_OF_STOCK -> { /* already handled */ }
            }
        }
    }

    /** "Check now" for all due products (one-time WorkManager work). */
    fun checkAllNow(context: Context) {
        _checkingAll.value = true
        WorkScheduler.runCheckNow(context.applicationContext)
        // The worker runs async; clear the spinner when its writes land.
        // Points flow updates the list; the spinner is time-boxed so a
        // slow WebView load never leaves it spinning forever.
        viewModelScope.launch {
            kotlinx.coroutines.delay(30_000L)
            _checkingAll.value = false
        }
    }

    /**
     * Clipboard-link banner (feature 04). Call from the foreground only
     * (e.g. home onResume): Android 10+ only allows clipboard access in
     * the foreground, and Android 12+ shows a system toast on read.
     * The clipboard content is never stored — only the normalised URL
     * the user was already offered (Prefs.lastOfferedUrl).
     *
     * L6 (audit #10): a link that is already tracked is never offered —
     * the banner must not prompt for a product the user already tracks.
     * Both sides are normalised (stored URLs are normalised at add time,
     * the clipboard URL by ClipboardHelper), so a tracked link with
     * tracking params or a fragment still matches.
     */
    fun checkClipboard(context: Context) {
        if (!Prefs.clipboardEnabled(context)) return
        val url = ClipboardHelper.getClipboardUrl(context) ?: return
        if (url == Prefs.lastOfferedUrl(context)) return
        viewModelScope.launch {
            val tracked = runCatching { repository.getAllProductsOnce() }.getOrNull().orEmpty()
                .any { UrlNormalizer.normalize(it.url) == url }
            if (!tracked) _clipboardUrl.value = url
        }
    }

    /** Dismiss the clipboard banner; the same URL is never offered twice. */
    fun dismissClipboard(context: Context) {
        val url = _clipboardUrl.value
        if (url != null) Prefs.setLastOfferedUrl(context, url)
        _clipboardUrl.value = null
    }

    /**
     * Share a deal card for one product (feature 02). Builds the card data
     * from the product + its last-30-days history. No badge without a drop
     * (dropPercent null when there is none) and no chart with < 2 points
     * (points list passed as-is; the renderer handles a short list).
     * [onResult] reports whether the Sharesheet opened.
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
}
