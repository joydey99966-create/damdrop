package com.damdrop.app.ui.stats

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.R
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import com.damdrop.app.data.YearlyDeal
import com.damdrop.app.data.YearlySavings
import com.damdrop.app.ui.share.ShareHelper
import com.damdrop.app.ui.share.YearlyReviewData
import com.damdrop.app.ui.share.YearlyReviewDeal
import com.damdrop.app.ui.share.YearlyReviewRenderer
import com.damdrop.app.ui.share.YearlyReviewSpec
import java.util.Calendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Stats dashboard (feature 07).
 *
 * Every number is computed on the fly from Room only (Product + price
 * points). Only TRACKING products count; a product counts toward a stat
 * only with >= 2 price points. Currencies are never mixed: totals are
 * grouped per currency.
 *
 * ASSUMPTIONS (verify at merge against the real Phase B data layer):
 * - ProductRepository.observeTrackingProducts(): Flow<List<Product>>
 * - ProductRepository.observeByStatus(status: String): Flow<List<Product>>
 * - ProductRepository.getPoints(productId: Long): List<PricePoint> (suspend)
 * - Product has fields: id, name, shopDomain, currency ("৳" or "$"), createdAt
 * - PricePoint has fields: productId, price: Double, recordedAt: Long (epoch ms)
 * - Constants.STATUS_TRACKING / STATUS_WISHLIST exist.
 * The formulas below match StatsCalculatorTest exactly (saved = first -
 * current when > 0; average discount = mean of (first-current)/first*100
 * over dropped products; best deal = biggest % drop, tie -> larger ৳ saved).
 */
data class CurrencyTotal(
    val currency: String,
    val amount: Double,
)

data class BestDeal(
    val productId: Long,
    val productName: String,
    val shop: String,
    val currency: String,
    val dropPercent: Double,
    val saved: Double,
    /** Current price at or below the recorded low (audit #2, L1/N10). */
    val isLowestEver: Boolean = false,
)

data class StatsUiState(
    val loading: Boolean = true,
    val hasProducts: Boolean = false,
    val totalsThisMonth: List<CurrencyTotal> = emptyList(),
    val totalsAllTime: List<CurrencyTotal> = emptyList(),
    val productsTracked: Int = 0,
    val wishlistCount: Int = 0,
    val checkedToday: Int = 0,
    /** Null means "not enough data" — show "—", never 0 as if measured. */
    val averageDiscount: Double? = null,
    val mostTrackedShop: String? = null,
    val mostTrackedShopCount: Int = 0,
    val bestDeal: BestDeal? = null,
    /** Feature 16: empty means there is no saving this year — hide the card. */
    val yearlyTotals: List<CurrencyTotal> = emptyList(),
    val yearlyProductCount: Int = 0,
    val yearlyDeals: List<YearlyDeal> = emptyList(),
)

class StatsViewModel(
    private val repository: ProductRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatsUiState())
    val uiState: StateFlow<StatsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.observeTrackingProducts(),
                repository.observeByStatus(Constants.STATUS_WISHLIST),
            ) { tracking, wishlist ->
                tracking to wishlist
            }.collect { (tracking, wishlist) ->
                recompute(tracking, wishlist.size)
            }
        }
    }

    private suspend fun recompute(tracking: List<Product>, wishlistCount: Int) {
        val now = System.currentTimeMillis()
        val todayStart = startOfToday(now)
        val monthStart = startOfMonth(now)
        val yearStart = startOfYear(now)

        // Feature 16 reuses the SAME points already fetched for the hero
        // stats — no extra Room queries and no change to those calculations.
        val pointsByProduct = mutableMapOf<Long, List<PricePoint>>()

        var checkedToday = 0
        var productsTracked = 0
        val shopCounts = mutableMapOf<String, Int>()
        val savedThisMonth = mutableMapOf<String, Double>()
        val savedAllTime = mutableMapOf<String, Double>()
        val droppedPercents = mutableListOf<Double>()
        var bestDeal: BestDeal? = null

        for (product in tracking) {
            val points = repository.getPoints(product.id)
                .sortedBy { it.recordedAt }
            pointsByProduct[product.id] = points
            if (points.size < 2) continue
            // Audit #2, L3 (engine StatsCalculator): productsTracked and
            // mostTrackedShop count ONLY >= 2-point products.
            productsTracked++
            shopCounts[product.shopDomain] = (shopCounts[product.shopDomain] ?: 0) + 1
            // "Checked today" counts every point recorded today, any product.
            checkedToday += points.count { it.recordedAt >= todayStart }
            val first = points.first()
            val current = points.last()
            // Audit #2, L3: group by the last point's currency, falling
            // back to the first point's — never the stored product
            // currency (a blank stored currency grouped under "").
            val currency = current.currency.ifBlank { first.currency }
            val saved = first.price - current.price
            // Audit #2, L3: the engine requires saved > 0 AND
            // first.price > 0 — a 0 first price made dropPercent Infinite
            // and it won best-deal.
            if (saved <= 0 || first.price <= 0) continue
            val dropPercent = saved / first.price * 100.0
            droppedPercents += dropPercent
            savedAllTime[currency] =
                (savedAllTime[currency] ?: 0.0) + saved
            if (first.recordedAt >= monthStart) {
                savedThisMonth[currency] =
                    (savedThisMonth[currency] ?: 0.0) + saved
            }
            val candidate = BestDeal(
                productId = product.id,
                productName = product.name,
                shop = product.shopDomain,
                currency = currency,
                dropPercent = dropPercent,
                saved = saved,
                isLowestEver = current.price <= points.minOf { it.price },
            )
            if (bestDeal == null ||
                dropPercent > bestDeal.dropPercent ||
                (dropPercent == bestDeal.dropPercent && saved > bestDeal.saved)
            ) {
                bestDeal = candidate
            }
        }

        // Tie-break matches the engine: highest count wins, ties go to
        // the alphabetically first shop.
        val mostTracked = shopCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()

        // Feature 16: same rules as "This month", different window (1 Jan
        // local to now). The hero numbers above are deliberately untouched.
        val yearly = YearlySavings.compute(tracking, pointsByProduct, yearStart)

        _uiState.value = StatsUiState(
            loading = false,
            hasProducts = tracking.isNotEmpty(),
            totalsThisMonth = savedThisMonth.entries
                .map { CurrencyTotal(it.key, it.value) }
                .sortedBy { it.currency },
            totalsAllTime = savedAllTime.entries
                .map { CurrencyTotal(it.key, it.value) }
                .sortedBy { it.currency },
            productsTracked = productsTracked,
            wishlistCount = wishlistCount,
            checkedToday = checkedToday,
            averageDiscount = if (droppedPercents.isEmpty()) null
            else droppedPercents.average(),
            mostTrackedShop = mostTracked?.key,
            mostTrackedShopCount = mostTracked?.value ?: 0,
            bestDeal = bestDeal,
            yearlyTotals = yearly.totals.entries
                .map { CurrencyTotal(it.key, it.value) }
                .sortedBy { it.currency },
            yearlyProductCount = yearly.productCount,
            yearlyDeals = yearly.deals.take(3),
        )
    }

    private fun startOfToday(nowMillis: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun startOfMonth(nowMillis: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun startOfYear(nowMillis: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.set(Calendar.DAY_OF_YEAR, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /**
     * Feature 16: share the already-computed yearly review. Same cache +
     * FileProvider + Sharesheet path as the deal card and the chart image.
     */
    fun shareYearlyReview(context: Context, bangla: Boolean, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val state = _uiState.value
            if (state.yearlyTotals.isEmpty()) {
                onResult(false)
                return@launch
            }
            val data = YearlyReviewData(
                totals = state.yearlyTotals.map { it.currency to it.amount },
                productCount = state.yearlyProductCount,
                deals = state.yearlyDeals.map {
                    YearlyReviewDeal(it.name, it.shop, it.currency, it.dropPercent, it.saved)
                },
                bangla = bangla,
            )
            val bitmap = YearlyReviewRenderer.render(data)
            val totalsText = state.yearlyTotals.joinToString(" • ") {
                YearlyReviewSpec.money(it.amount, it.currency, bangla)
            }
            val shareText = context.getString(R.string.v4_yearly_share_text, totalsText)
            val fileName = "yearly-${System.currentTimeMillis()}"
            onResult(ShareHelper.shareBitmap(context, bitmap, fileName, shareText) != null)
        }
    }
}
