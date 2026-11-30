package com.damdrop.app.ui.add

import android.app.Application
import android.webkit.URLUtil
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.data.AppDatabase
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.web.Selection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PageState { Idle, Loading, Ready, Error }

data class AddProductUiState(
    val link: String = "",
    val urlToLoad: String? = null,
    val pageState: PageState = PageState.Idle,
    val pendingSelection: Selection? = null,
    val noPriceInSelection: Boolean = false,
    val saving: Boolean = false,
    val reselectProductId: Long? = null,
)

class AddProductViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.getInstance(app)
    private val _state = MutableStateFlow(AddProductUiState())
    val state: StateFlow<AddProductUiState> = _state.asStateFlow()

    /** When re-selecting an existing product's price (failed check recovery), don't create a new product. */
    fun setReselectProductId(id: Long?) {
        _state.update { it.copy(reselectProductId = id) }
    }

    fun onLinkChange(value: String) = _state.update { it.copy(link = value) }

    fun isValidLink(raw: String): Boolean {
        val v = raw.trim()
        if (v.isEmpty()) return false
        val withScheme = if (v.startsWith("http://") || v.startsWith("https://")) v else "https://$v"
        return URLUtil.isHttpUrl(withScheme) || URLUtil.isHttpsUrl(withScheme)
    }

    fun openPage() {
        val raw = _state.value.link.trim()
        if (!isValidLink(raw)) {
            _state.update { it.copy(pageState = PageState.Error) }
            return
        }
        val url = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        _state.update { it.copy(pageState = PageState.Loading, urlToLoad = url, pendingSelection = null, noPriceInSelection = false) }
    }

    /** Re-select mode: prefill + open the existing product URL. */
    fun openReselect(url: String) {
        _state.update { it.copy(link = url, urlToLoad = url, pageState = PageState.Loading, pendingSelection = null) }
    }

    fun openReselectForProduct(productId: Long) {
        setReselectProductId(productId)
        viewModelScope.launch {
            db.productDao().getById(productId)?.let { openReselect(it.url) }
        }
    }

    fun onPageStarted() = _state.update { it.copy(pageState = PageState.Loading) }
    fun onPageFinished() = _state.update { it.copy(pageState = PageState.Ready) }
    fun onPageError() = _state.update { it.copy(pageState = PageState.Error) }

    fun onSelection(json: String) {
        val sel = Selection.fromJson(json) ?: return
        if (sel.parsed == null) {
            _state.update { it.copy(pendingSelection = null, noPriceInSelection = true) }
            return
        }
        _state.update { it.copy(pendingSelection = sel, noPriceInSelection = false) }
    }

    fun dismissNoPrice() = _state.update { it.copy(noPriceInSelection = false) }
    fun cancelSelection() = _state.update { it.copy(pendingSelection = null) }

    /** Confirm and persist. Never stores a price that wasn't actually read. */
    fun confirmSelection(onSaved: (Long) -> Unit, onInvalid: () -> Unit) {
        val sel = _state.value.pendingSelection ?: return
        val parsed = sel.parsed
        if (parsed == null) { onInvalid(); return }

        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val reselectId = _state.value.reselectProductId
            val id: Long

            if (reselectId != null) {
                // ---- re-select price on existing product ----
                val existing = db.productDao().getById(reselectId)
                if (existing == null) { _state.update { it.copy(saving = false) }; onInvalid(); return@launch }
                db.productDao().update(
                    existing.copy(
                        selectedPriceText = sel.text,
                        selector = sel.selector,
                        xpath = sel.xpath,
                        elementTextFallback = sel.text,
                        currentPrice = parsed.amount,
                        currency = parsed.currency.ifEmpty { existing.currency },
                        lastCheckedAt = now,
                        lastCheckStatus = Constants.STATUS_OK,
                        consecutiveFailedChecks = 0,
                        reselectNotified = false,
                        lastCheckedStatusMessage = null,
                    )
                )
                id = reselectId
            } else {
                // ---- new product ----
                val product = Product(
                    intervalMinutes = com.damdrop.app.Prefs.defaultInterval(getApplication()),
                    thresholdPercent = com.damdrop.app.Prefs.defaultThresholdPercent(getApplication()),
                    thresholdAbsolute = com.damdrop.app.Prefs.defaultThresholdAbsolute(getApplication()),
                    url = sel.url.ifBlank { _state.value.urlToLoad.orEmpty() },
                    shopDomain = sel.shop,
                    name = sel.name.ifBlank { sel.shop },
                    imageUrl = sel.image.ifBlank { null },
                    selectedPriceText = sel.text,
                    selector = sel.selector,
                    xpath = sel.xpath,
                    elementTextFallback = sel.text,
                    currentPrice = parsed.amount,
                    currency = parsed.currency,
                    createdAt = now,
                    lastCheckedAt = now,
                    lastCheckStatus = Constants.STATUS_OK,
                )
                id = db.productDao().insert(product)
            }

            db.pricePointDao().insert(
                PricePoint(
                    productId = id,
                    price = parsed.amount,
                    currency = parsed.currency,
                    priceText = sel.text,
                    recordedAt = now,
                    status = Constants.STATUS_OK,
                )
            )
            _state.update { it.copy(saving = false, pendingSelection = null) }
            onSaved(id)
        }
    }
}
