package com.damdrop.app.ui.wishlist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import com.damdrop.app.worker.CheckOutcome
import com.damdrop.app.worker.PriceChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Wishlist (feature 05).
 *
 * Wishlist products have NO price points beyond the add-time price, NO
 * deal score, NO fake-discount verdict, NO chart, NO background checks,
 * NO alerts. "Start tracking" runs ONE immediate check; only on success
 * does the product move to TRACKING.
 *
 * ASSUMPTIONS (verify at merge against the real Phase B data layer):
 * - ProductRepository.observeByStatus(status: String): Flow<List<Product>>
 * - ProductRepository.getPoints(productId: Long): List<PricePoint> (suspend)
 * - ProductRepository.updateProduct(product: Product) (suspend)
 * - ProductRepository.deleteProduct(product: Product) (suspend)
 * - ProductRepository.insertProduct(product: Product): Long (suspend; keeps
 *   the passed id so Undo restores the same row)
 * - PriceChecker.checkProduct(context, productId): CheckResult (suspend) checks
 *   exactly one product by id; CheckOutcome is OK / OUT_OF_STOCK / FAILED.
 *   WorkScheduler.runCheckNow(context) takes NO product id and checks all due
 *   TRACKING products, so it cannot check one wishlist product.
 * - Product has fields: id, name, shopDomain, currency, status, priceAtAdd: Double?,
 *   createdAt: Long, note: String?
 * - Constants.STATUS_TRACKING / STATUS_WISHLIST exist.
 */
data class WishlistUiState(
    val items: List<Product> = emptyList(),
    val loading: Boolean = true,
    /** Product id currently running its one immediate check, or null. */
    val checkingId: Long? = null,
    /** Product id whose immediate check just failed, or null. */
    val checkFailedId: Long? = null,
    /**
     * Deleted products waiting for Undo, oldest first. Audit #2, L13:
     * the old single lastDeleted slot lost the first undo when a second
     * delete landed while its snackbar was showing — the queue keeps
     * every deletion recoverable, most recent first.
     */
    val pendingUndos: List<Product> = emptyList(),
)

class WishlistViewModel(
    application: Application,
    private val repository: ProductRepository,
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(WishlistUiState())
    val uiState: StateFlow<WishlistUiState> = _uiState

    /** Live count of TRACKING products (shown next to the wishlist count). */
    // Audit #2, N14: one definition everywhere — Home counts unpaused
    // tracking products (observeTrackingProducts), so this count does too
    // instead of observeByStatus(TRACKING), which included paused ones.
    val trackingCount: StateFlow<Int> = repository
        .observeTrackingProducts()
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        viewModelScope.launch {
            repository.observeByStatus(Constants.STATUS_WISHLIST).collect { items ->
                _uiState.value = _uiState.value.copy(
                    items = items.sortedByDescending { it.createdAt },
                    loading = false,
                )
            }
        }
    }

    /**
     * Start tracking a wishlist product: one immediate check of THIS product
     * only, and only on success does it move to TRACKING with a fresh first
     * point. The check runs through PriceChecker directly: WorkScheduler
     * has no per-product check (runCheckNow checks all due TRACKING
     * products, and a wishlist product is never due), so a worker call
     * followed by polling could never succeed for a wishlist product.
     */
    fun startTracking(product: Product) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(checkingId = product.id, checkFailedId = null)
            val outcome = runCatching {
                PriceChecker.checkProduct(getApplication(), product.id)
            }.getOrNull()
            if (outcome?.outcome == CheckOutcome.OK) {
                repository.updateProduct(product.copy(status = Constants.STATUS_TRACKING))
                _uiState.value = _uiState.value.copy(checkingId = null)
            } else {
                _uiState.value = _uiState.value.copy(checkingId = null, checkFailedId = product.id)
            }
        }
    }

    fun clearCheckFailed() {
        _uiState.value = _uiState.value.copy(checkFailedId = null)
    }

    fun delete(product: Product) {
        viewModelScope.launch {
            repository.deleteProduct(product)
            _uiState.value = _uiState.value.copy(
                pendingUndos = _uiState.value.pendingUndos + product,
            )
        }
    }

    /** Undo the most recent deletion (the one whose snackbar is showing). */
    fun undoDelete() {
        val deleted = _uiState.value.pendingUndos.lastOrNull() ?: return
        viewModelScope.launch {
            repository.insertProduct(deleted)
            _uiState.value = _uiState.value.copy(
                pendingUndos = _uiState.value.pendingUndos.dropLast(1),
            )
        }
    }

    /** The undo window closed for this product — it is gone for good. */
    fun clearUndo(product: Product) {
        _uiState.value = _uiState.value.copy(
            pendingUndos = _uiState.value.pendingUndos.filter { it.id != product.id },
        )
    }
}
