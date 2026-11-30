package com.damdrop.app.ui.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.data.AppDatabase
import com.damdrop.app.data.CheckEvent
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.PriceStats
import com.damdrop.app.data.PriceStatsCalculator
import com.damdrop.app.data.Product
import com.damdrop.app.worker.PriceChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailUiState(
    val product: Product? = null,
    val history: List<PricePoint> = emptyList(),
    val events: List<CheckEvent> = emptyList(),
    val stats: PriceStats = PriceStats(null, null, null, emptySet()),
    val lowestSeen: Double? = null,
    val highestSeen: Double? = null,
)

class ProductDetailViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.getInstance(app)

    fun stateFor(productId: Long): StateFlow<DetailUiState> =
        combine(
            db.productDao().observeById(productId),
            db.pricePointDao().observeForProduct(productId),
            db.checkEventDao().observeForProduct(productId),
        ) { product, points, events ->
            val stats = PriceStatsCalculator.of(points)
            DetailUiState(
                product = product,
                history = points,
                events = events,
                stats = stats,
                lowestSeen = stats.lowest?.price,
                highestSeen = stats.highest?.price,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailUiState())

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    /** Manual "Check now" — same logic as the background worker. */
    fun checkNow(productId: Long) {
        if (_checking.value) return
        _checking.value = true
        viewModelScope.launch {
            runCatching { PriceChecker.checkProduct(getApplication(), productId) }
            _checking.value = false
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
            val p = db.productDao().getById(productId) ?: return@launch
            db.productDao().update(
                p.copy(
                    alertDropEnabled = drop,
                    alertRiseEnabled = rise,
                    alertTargetEnabled = targetEnabled,
                    targetPrice = targetPrice,
                    thresholdPercent = thresholdPercent.coerceIn(0.0, 100.0),
                    thresholdAbsolute = thresholdAbsolute.coerceAtLeast(0.0),
                    intervalMinutes = when (intervalMinutes) {
                        Constants.INTERVAL_1_HOUR -> Constants.INTERVAL_1_HOUR
                        Constants.INTERVAL_6_HOURS -> Constants.INTERVAL_6_HOURS
                        else -> Constants.INTERVAL_15_MIN
                    },
                    // changing target re-arms "first time reached"
                    targetNotified = false,
                )
            )
            onSaved()
        }
    }

    fun delete(productId: Long, onDeleted: () -> Unit) {
        viewModelScope.launch {
            db.productDao().deleteById(productId)
            onDeleted()
        }
    }
}
