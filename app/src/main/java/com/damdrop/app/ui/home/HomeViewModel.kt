package com.damdrop.app.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.data.AppDatabase
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SortOrder { NEWEST, BIGGEST_DROP, LOWEST_PRICE }

/** One row on the home list. */
data class ProductRow(
    val product: Product,
    val currentPrice: Double?,
    val lowestSeen: Double?,
    val changeSinceLastCheckPct: Double?, // null if not computable
    val changeDirection: Int, // -1 down, 0 flat/unknown, +1 up
    val lastCheckedAt: Long?,
)

data class HomeUiState(
    val rows: List<ProductRow> = emptyList(),
    val query: String = "",
    val sort: SortOrder = SortOrder.NEWEST,
    val loading: Boolean = true,
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.getInstance(app)
    private val _query = MutableStateFlow("")
    private val _sort = MutableStateFlow(SortOrder.NEWEST)

    val state: StateFlow<HomeUiState> =
        combine(
            db.productDao().observeAll(),
            db.pricePointDao().observeAll(),
            _query,
            _sort,
        ) { products, points, query, sort ->
            val byProduct = points.groupBy { it.productId }
            val rows = products.map { p -> toRow(p, byProduct[p.id].orEmpty()) }
            val filtered = if (query.isBlank()) rows else rows.filter {
                it.product.name.contains(query, ignoreCase = true) ||
                    it.product.shopDomain.contains(query, ignoreCase = true)
            }
            val sorted = when (sort) {
                SortOrder.NEWEST -> filtered.sortedByDescending { it.product.createdAt }
                SortOrder.BIGGEST_DROP -> filtered.sortedByDescending { it.changeSinceLastCheckPct ?: Double.NEGATIVE_INFINITY }
                SortOrder.LOWEST_PRICE -> filtered.sortedBy { it.currentPrice ?: Double.POSITIVE_INFINITY }
            }
            HomeUiState(rows = sorted, query = query, sort = sort, loading = false)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private fun toRow(product: Product, points: List<PricePoint>): ProductRow {
        val sorted = points.sortedBy { it.recordedAt }
        val current = product.currentPrice ?: sorted.lastOrNull()?.price
        val lowest = sorted.minOfOrNull { it.price }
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
        return ProductRow(
            product = product,
            currentPrice = current,
            lowestSeen = lowest,
            changeSinceLastCheckPct = changePct,
            changeDirection = direction,
            lastCheckedAt = product.lastCheckedAt ?: sorted.lastOrNull()?.recordedAt,
        )
    }

    fun onQueryChange(q: String) = _query.update { q }
    fun onSortChange(s: SortOrder) = _sort.update { s }

    fun deleteProduct(product: Product) {
        viewModelScope.launch { db.productDao().delete(product) }
    }

    /** Per-product "Check now" — same logic as the background worker. */
    fun checkNow(productId: Long) {
        viewModelScope.launch {
            runCatching { com.damdrop.app.worker.PriceChecker.checkProduct(getApplication(), productId) }
        }
    }
}
