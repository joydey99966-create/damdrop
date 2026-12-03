package com.damdrop.app.ui.alerts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Alerts history (integration prompt §4).
 *
 * Alert items are derived from the stored price points, so the screen
 * needs no extra table and no unknown CheckEvent schema. The derivation
 * mirrors the notification path (AlertDecider + PriceChecker.handleSuccess
 * as fixed by the worker-fix pack), so the history shows only alerts the
 * user was actually notified about:
 * - DROP / RISE: a check where the price moved vs the previous point —
 *   EXCEPT a suspicious swing (>= 50%, Constants.SUSPICIOUS_CHANGE_FACTOR),
 *   which the checker records but never notifies.
 * - TARGET_REACHED: only on a genuine crossing — the previous point above
 *   the target, this point at or below it. The add-time point (index 0)
 *   is never an alert: no check ran for it. After the price rises back
 *   above the target the flag re-arms, so repeat crossings alert again.
 *
 * MERGE NOTE: if CheckEvent carries a type field in the real tree, the
 * merge step may switch this source to CheckEventDao; the derived items
 * below have exactly the same shape (kind / old / new / time), so the
 * screen needs no change.
 *
 * FIX (audit #2, L2): the previous derivation emitted TARGET for the
 * add-time point, turned suspicious reads into DROP/RISE rows, and never
 * re-armed the target flag. All three are fixed below.
 *
 * ASSUMPTIONS (verify at merge against the real Phase B data layer):
 * - ProductRepository.observeTrackingProducts(): Flow<List<Product>>
 * - ProductRepository.getPoints(productId: Long): List<PricePoint> (suspend)
 * - Product has fields: id, name, shopDomain, currency, targetPrice: Double?
 * - PricePoint has fields: price: Double, recordedAt: Long (epoch ms)
 */
enum class AlertKind { DROP, RISE, TARGET_REACHED }

enum class AlertFilter { ALL, DROP, RISE, TARGET_REACHED }

data class AlertItem(
    val productId: Long,
    val productName: String,
    val shop: String,
    val currency: String,
    val kind: AlertKind,
    val oldPrice: Double,
    val newPrice: Double,
    /** Percent moved, always positive. */
    val percent: Double,
    val timeMillis: Long,
)

data class AlertsUiState(
    val loading: Boolean = true,
    val items: List<AlertItem> = emptyList(),
    val filter: AlertFilter = AlertFilter.ALL,
    /** Products behind the alert rows (for ProductCard). */
    val products: List<Product> = emptyList(),
    /** Lowest-ever badge per product id (audit #2, L1). */
    val lowestEver: Map<Long, Boolean> = emptyMap(),
)

class AlertsViewModel(
    private val repository: ProductRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AlertsUiState())
    val uiState: StateFlow<AlertsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeTrackingProducts().collect { products ->
                recompute(products)
            }
        }
    }

    fun setFilter(filter: AlertFilter) {
        _uiState.value = _uiState.value.copy(filter = filter)
    }

    private suspend fun recompute(products: List<Product>) {
        val items = mutableListOf<AlertItem>()
        val lowestEver = mutableMapOf<Long, Boolean>()
        for (product in products) {
            val points = repository.getPoints(product.id)
                .sortedBy { it.recordedAt }
            if (points.isEmpty()) continue
            // Lowest-ever badge (audit #2, L1): current price at or below
            // the recorded low — same rule as Home/Detail.
            val current = product.currentPrice
            lowestEver[product.id] =
                current != null && current <= points.minOf { it.price }
            if (points.size < 2 && product.targetPrice == null) continue
            var targetReported = false
            val target = product.targetPrice
            for (i in points.indices) {
                val point = points[i]
                // Index 0 is the add-time point: no check ever ran for it,
                // so it can never be an alert. It only seeds the crossing
                // test below (a later point is a genuine crossing only if
                // this point was above the target).
                if (i == 0) continue
                val prev = points[i - 1]
                // A move back above the target re-arms the target alert,
                // so repeat crossings alert again (worker re-arms
                // targetNotified the same way).
                if (target != null && point.price > target) targetReported = false
                if (point.price == prev.price) continue
                // Suspicious swing (>= 50%): the checker records the point
                // but never notifies (AlertDecision.SUSPICIOUS_CHANGE) —
                // never an alert row, and it does not re-arm the target.
                val suspicious = prev.price > 0 &&
                    kotlin.math.abs(point.price - prev.price) >=
                    prev.price * Constants.SUSPICIOUS_CHANGE_FACTOR
                if (suspicious) continue
                // TARGET_REACHED only on a genuine crossing: previous point
                // above the target, this point at or below it. A product
                // added already below its target never notifies.
                if (!targetReported && target != null &&
                    point.price <= target && prev.price > target
                ) {
                    items += AlertItem(
                        productId = product.id,
                        productName = product.name,
                        shop = product.shopDomain,
                        currency = product.currency,
                        kind = AlertKind.TARGET_REACHED,
                        oldPrice = prev.price,
                        newPrice = point.price,
                        percent = if (prev.price > 0) {
                            (prev.price - point.price) / prev.price * 100.0
                        } else {
                            0.0
                        },
                        timeMillis = point.recordedAt,
                    )
                    targetReported = true
                }
                val percent = if (prev.price > 0) {
                    kotlin.math.abs(point.price - prev.price) / prev.price * 100.0
                } else {
                    0.0
                }
                items += AlertItem(
                    productId = product.id,
                    productName = product.name,
                    shop = product.shopDomain,
                    currency = product.currency,
                    kind = if (point.price < prev.price) AlertKind.DROP else AlertKind.RISE,
                    oldPrice = prev.price,
                    newPrice = point.price,
                    percent = percent,
                    timeMillis = point.recordedAt,
                )
            }
        }
        items.sortByDescending { it.timeMillis }
        _uiState.value = AlertsUiState(
            loading = false,
            items = items.take(100),
            filter = _uiState.value.filter,
            products = products,
            lowestEver = lowestEver,
        )
    }
}

/** Items after applying the current filter chip. */
fun AlertsUiState.visibleItems(): List<AlertItem> = when (filter) {
    AlertFilter.ALL -> items
    AlertFilter.DROP -> items.filter { it.kind == AlertKind.DROP }
    AlertFilter.RISE -> items.filter { it.kind == AlertKind.RISE }
    AlertFilter.TARGET_REACHED -> items.filter { it.kind == AlertKind.TARGET_REACHED }
}
