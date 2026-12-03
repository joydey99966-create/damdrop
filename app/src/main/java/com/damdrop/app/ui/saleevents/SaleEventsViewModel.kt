package com.damdrop.app.ui.saleevents

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.data.BlockedCouponCode
import com.damdrop.app.data.Coupon
import com.damdrop.app.data.CouponImporter
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import com.damdrop.app.data.SaleCalendar
import com.damdrop.app.data.SaleEvent
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Sale calendar (feature 01) + coupons from a local file (feature 10).
 *
 * Sale events: built-in yearly events + user custom events. Only the
 * NEXT enabled event gets a countdown; reminders are the DailyWorker's
 * job (3 reminders per event), not this screen's.
 *
 * Coupons come ONLY from a local JSON file the user picks. No network,
 * no invented codes. Only coupons whose shop matches a TRACKING product
 * are shown; expired and blocked codes are hidden everywhere.
 *
 * DATA LAYER (verified against branch engine/damdrop-2026-12-03, c766b52):
 * - ProductRepository.observeTrackingProducts(): Flow<List<Product>>
 * - ProductRepository.getSaleEvents() / getCoupons() /
 *   getBlockedCouponCodes(): suspend one-shot lists. The DAOs expose NO
 *   Flow queries for these three tables, so there is nothing to observe:
 *   the ViewModel loads them one-shot in refresh() and re-loads after
 *   every mutation. Only the tracking-products Flow is observed live
 *   (it exists, and it is what the coupon visibility depends on).
 * - ProductRepository.saveSaleEvent(event): Long; updateSaleEvent(event);
 *   deleteSaleEvent(event) (all suspend).
 * - ProductRepository.replaceCoupons(coupons) (suspend; deleteAll +
 *   insertAll); clearCoupons() (suspend); blockCouponCode(shop, code) /
 *   unblockCouponCode(shop, code) (suspend).
 * - SaleCalendar.nextEvent(events, now): Pair<SaleEvent, Int>? — the
 *   event AND the days until it; do not call daysUntil() again.
 * - CouponImporter.parseAndFilter(json, trackedShops,
 *   blocked): Pair<List<Coupon>, CouponImportResult> with result fields
 *   imported, skipped, expired, blocked, hiddenNoShop. Untracked-shop
 *   coupons are DROPPED by the parser (counted as hiddenNoShop), so the
 *   screen-side filter below is only a safety net for older rows.
 * - SaleEvent fields: id, name, month, day, year (Int?), shop,
 *   isBuiltIn, enabled. Coupon fields: code, shop, title, discountText,
 *   expiry (LocalDate?), link, minSpend, importedAt. BlockedCouponCode:
 *   shop, code, blockedAt.
 * - Product.shopDomain (there is no Product.shop field).
 */
data class ImportSummary(
    val imported: Int = 0,
    val skipped: Int = 0,
    val expired: Int = 0,
    val blocked: Int = 0,
    val hiddenNoShop: Int = 0,
    val shown: Boolean = false,
)

data class SaleEventsUiState(
    val loading: Boolean = true,
    val events: List<SaleEvent> = emptyList(),
    val nextEvent: SaleEvent? = null,
    val daysUntilNext: Int? = null,
    val coupons: List<Coupon> = emptyList(),
    val trackedShops: Set<String> = emptySet(),
    val blockedCodes: List<BlockedCouponCode> = emptyList(),
    val hasImportedFile: Boolean = false,
    val importSummary: ImportSummary = ImportSummary(),
    val importError: Boolean = false,
)

class SaleEventsViewModel(
    application: Application,
    private val repository: ProductRepository,
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SaleEventsUiState())
    val uiState: StateFlow<SaleEventsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeTrackingProducts().collect { tracking ->
                refresh(tracking)
            }
        }
    }

    /** Reload the one-shot lists and recompute the derived state. */
    private suspend fun refresh(tracking: List<Product>) {
        val events = runCatching { repository.getSaleEvents() }.getOrNull()
        if (events == null) {
            // Audit #2, N5: the old early return left loading = true
            // forever and stranded the screen on "Loading…". Show the
            // (empty) lists instead.
            _uiState.value = _uiState.value.copy(loading = false)
            return
        }
        val coupons = runCatching { repository.getCoupons() }.getOrNull() ?: emptyList()
        val blocked = runCatching { repository.getBlockedCouponCodes() }.getOrNull() ?: emptyList()
        val trackedShops = tracking.map { it.shopDomain.trim().lowercase() }.toSet()
        val blockedSet = blocked.map { it.shop.trim().lowercase() to it.code.trim().uppercase() }.toSet()
        val today = LocalDate.now()
        val visibleCoupons = coupons.filter { coupon ->
            coupon.shop.trim().lowercase() in trackedShops &&
                (coupon.expiry == null || !coupon.expiry.isBefore(today)) &&
                (coupon.shop.trim().lowercase() to coupon.code.trim().uppercase()) !in blockedSet
        }
        val now = System.currentTimeMillis()
        val enabledEvents = events.filter { it.enabled }
        val nextPair = SaleCalendar.nextEvent(enabledEvents, now)
        _uiState.value = SaleEventsUiState(
            loading = false,
            events = events.sortedWith(
                compareBy<SaleEvent> { it.month }.thenBy { it.day },
            ),
            nextEvent = nextPair?.first,
            daysUntilNext = nextPair?.second,
            coupons = visibleCoupons,
            trackedShops = trackedShops,
            blockedCodes = blocked,
            hasImportedFile = File(getApplication<Application>().filesDir, "coupons.json").exists(),
            importSummary = _uiState.value.importSummary,
            importError = _uiState.value.importError,
        )
    }

    /** Reload after a mutation (fetches the current tracking list one-shot). */
    private suspend fun refreshNow() {
        val tracking = runCatching { repository.observeTrackingProducts().first() }.getOrNull()
            ?: return
        refresh(tracking)
    }

    // ---- Sale events ----

    fun toggleEvent(event: SaleEvent) {
        viewModelScope.launch {
            repository.updateSaleEvent(event.copy(enabled = !event.enabled))
            refreshNow()
        }
    }

    fun addCustomEvent(name: String, month: Int, day: Int, year: Int?, shop: String) {
        viewModelScope.launch {
            repository.saveSaleEvent(
                SaleEvent(
                    id = 0L,
                    name = name.trim(),
                    month = month,
                    day = day,
                    year = year,
                    shop = shop.trim(),
                    isBuiltIn = false,
                    enabled = true,
                ),
            )
            refreshNow()
        }
    }

    fun editEventDate(event: SaleEvent, month: Int, day: Int, year: Int?) {
        viewModelScope.launch {
            repository.updateSaleEvent(event.copy(month = month, day = day, year = year))
            refreshNow()
        }
    }

    /** Built-in events can only be disabled, never deleted. */
    fun deleteEvent(event: SaleEvent) {
        if (event.isBuiltIn) return
        viewModelScope.launch {
            repository.deleteSaleEvent(event)
            refreshNow()
        }
    }

    // ---- Coupons ----

    /**
     * Import a coupons.json the user picked. Broken files change nothing.
     * The picked file is copied to internal storage as coupons.json so
     * coupons keep working after the original is deleted.
     */
    fun importCoupons(uri: Uri) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(importSummary = ImportSummary(), importError = false)
            val json = try {
                getApplication<Application>().contentResolver
                    .openInputStream(uri)?.bufferedReader()?.readText()
            } catch (e: Exception) {
                null
            }
            if (json.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(importError = true)
                return@launch
            }
            val state = _uiState.value
            val blockedSet = state.blockedCodes
                .map { it.shop.trim().lowercase() to it.code.trim().uppercase() }.toSet()
            val parsed = runCatching {
                CouponImporter.parseAndFilter(json, state.trackedShops, blockedSet)
            }.getOrNull()
            if (parsed == null) {
                _uiState.value = _uiState.value.copy(importError = true)
                return@launch
            }
            val (coupons, summary) = parsed
            try {
                getApplication<Application>().openFileOutput("coupons.json", android.content.Context.MODE_PRIVATE)
                    .use { it.write(json.toByteArray(Charsets.UTF_8)) }
            } catch (e: Exception) {
                // Coupons still work from the Room table; the stored file
                // is only a convenience. Do not fail the import over it.
            }
            // Audit #2, N15: replaceCoupons is deleteAll + insertAll with
            // no @Transaction, and the call was unguarded — a Room throw
            // crashed the app, and a mid-import failure could leave the
            // table empty. At minimum the failure must surface as an
            // import error instead of a crash. (The atomicity gap itself
            // needs a @Transaction in the repository — Phase D.)
            try {
                repository.replaceCoupons(coupons)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(importError = true)
                return@launch
            }
            _uiState.value = _uiState.value.copy(
                importSummary = ImportSummary(
                    imported = summary.imported,
                    skipped = summary.skipped,
                    expired = summary.expired,
                    blocked = summary.blocked,
                    hiddenNoShop = summary.hiddenNoShop,
                    shown = true,
                ),
            )
            refreshNow()
        }
    }

    fun blockCoupon(shop: String, code: String) {
        viewModelScope.launch {
            repository.blockCouponCode(shop, code)
            refreshNow()
        }
    }

    fun unblockCoupon(shop: String, code: String) {
        viewModelScope.launch {
            repository.unblockCouponCode(shop, code)
            refreshNow()
        }
    }

    /** Clears the coupon table and the stored file; never clears the blocklist. */
    fun removeAllCoupons() {
        viewModelScope.launch {
            repository.clearCoupons()
            getApplication<Application>().deleteFile("coupons.json")
            refreshNow()
        }
    }

    fun clearImportSummary() {
        _uiState.value = _uiState.value.copy(importSummary = ImportSummary())
    }
}
