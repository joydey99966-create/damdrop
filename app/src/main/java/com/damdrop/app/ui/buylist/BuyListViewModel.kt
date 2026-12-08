package com.damdrop.app.ui.buylist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Buy-list totals (feature 08).
 *
 * Only TRACKING products can be on the buy list. Totals are computed
 * from the price points: "before" is the first-tracked price, "now" is
 * the latest price. A product with only 1 point counts its before as its
 * current price (saved = 0) — never invented. Currencies are never
 * mixed: one set of totals per currency.
 *
 * ASSUMPTIONS (verify at merge against the real Phase B data layer):
 * - ProductRepository.observeBuyList(): Flow<List<Product>>
 * - ProductRepository.getPoints(productId: Long): List<PricePoint> (suspend)
 * - ProductRepository.updateProduct(product: Product) (suspend)
 * - Product has fields: id, name, shopDomain, currency, isBuyList
 * - PricePoint has fields: price: Double, recordedAt: Long (epoch ms)
 * The formulas below match BuyListTotalsTest exactly.
 */
data class BuyListItem(
    val product: Product,
    val firstPrice: Double,
    val currentPrice: Double,
    /** firstPrice - currentPrice; negative means the price rose. */
    val saved: Double,
    /** Current price at or below the recorded low (audit #2, L1). */
    val isLowestEver: Boolean = false,
)

data class BuyListTotals(
    val currency: String,
    val totalNow: Double,
    val totalBefore: Double,
    /** totalBefore - totalNow; negative means the list costs more now. */
    val totalSaved: Double,
)

data class BuyListUiState(
    val loading: Boolean = true,
    val items: List<BuyListItem> = emptyList(),
    val totals: List<BuyListTotals> = emptyList(),
)

class BuyListViewModel(
    private val repository: ProductRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BuyListUiState())
    val uiState: StateFlow<BuyListUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeBuyList().collect { products ->
                recompute(products)
            }
        }
    }

    private suspend fun recompute(products: List<Product>) {
        val items = mutableListOf<BuyListItem>()
        for (product in products) {
            val points = repository.getPoints(product.id)
                .sortedBy { it.recordedAt }
            if (points.isEmpty()) continue
            val first = points.first().price
            val current = points.last().price
            items += BuyListItem(
                product = product,
                // 1 point: before == current, saved == 0.
                firstPrice = if (points.size >= 2) first else current,
                currentPrice = current,
                saved = if (points.size >= 2) first - current else 0.0,
                // Audit #2, L1: same rule as Home/Detail — current at or
                // below the lowest recorded point.
                isLowestEver = current <= points.minOf { it.price },
            )
        }
        val totals = items.groupBy { it.product.currency }.entries
            .map { (currency, group) ->
                BuyListTotals(
                    currency = currency,
                    totalNow = group.sumOf { it.currentPrice },
                    totalBefore = group.sumOf { it.firstPrice },
                    totalSaved = group.sumOf { it.saved },
                )
            }.sortedBy { it.currency }
        _uiState.value = BuyListUiState(
            loading = false,
            items = items.sortedBy { it.product.name },
            totals = totals,
        )
    }

    /** Toggle buy-list membership immediately — no save button. */
    fun toggleBuyList(product: Product) {
        viewModelScope.launch {
            repository.updateProduct(product.copy(isBuyList = !product.isBuyList))
        }
    }
}
