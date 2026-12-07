package com.damdrop.app.ui.add

import android.app.Application
import android.webkit.URLUtil
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.Prefs
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import com.damdrop.app.data.UrlNormalizer
import com.damdrop.app.util.MoneyFormatter
import com.damdrop.app.web.PriceExtractor
import com.damdrop.app.web.Selection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PageState { Idle, Loading, Ready, Error }

data class AddUiState(
    val link: String = "",
    val urlToLoad: String? = null,
    val pageState: PageState = PageState.Idle,
    /** Auto-detected price (HIGH/MEDIUM confidence only; LOW is ignored). */
    val detection: PriceExtractor.DetectionResult? = null,
    val detectionRan: Boolean = false,
    val pendingSelection: Selection? = null,
    val noPriceInSelection: Boolean = false,
    val saving: Boolean = false,
    val reselectProductId: Long? = null,
    /** Editable product name, prefilled from the page title or the tap. */
    val productName: String = "",
    /** Counts re-runs of the auto-detector (Retry button). */
    val redetectRequest: Int = 0,
    // ---- Feature 20: duplicate product warning ----
    /** Existing product with a matching normalized URL, if any. */
    val duplicateProduct: Product? = null,
    /** User clicked "Add anyway" — allow saving even if a duplicate exists. */
    val allowDuplicate: Boolean = false,
)

/**
 * Add ViewModel (Phase C rewrite).
 *
 * Paste link → auto-detect (PriceExtractor: JSON-LD → meta tags →
 * heuristic DOM scan) → confirm bar with Save → manual tap fallback.
 * A manual tap always overrides an auto-detection (autodetect prompt B.3).
 *
 * ENGINE GAP CLOSED (damdrop-fix-engine-pricing, audit #9 E5):
 * [PriceExtractor.DetectionResult] now carries the winning layer-3
 * element's selector, XPath and raw text, and [confirmDetection] saves
 * them — so an auto-detected product gets a re-check anchor like a
 * tap-selected one, and background re-checks can fall back to the stored
 * selector instead of depending entirely on the extractor succeeding
 * again. Layers 1–2 (JSON-LD / meta tags) have no DOM element, so they
 * still save an empty selector/XPath with the formatted price as the
 * element-text fallback, as before. Tap-selected products are unaffected
 * (full selector, XPath and element text are stored, as in v1).
 *
 * NOTE: this file also carries audit #1 B1 — the UrlNormalizer import is
 * `com.damdrop.app.data.UrlNormalizer` (the branch deleted the util
 * duplicate; the data version exposes `normalize` + `domainOf`). If the
 * wiring-fix pack ships its own AddViewModel.kt, the two files differ
 * only in that import plus the E5 save below — take this one.
 */
class AddViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = ProductRepository.getInstance(app)
    private val _state = MutableStateFlow(AddUiState())
    val state: StateFlow<AddUiState> = _state.asStateFlow()

    /** When re-selecting an existing product's price (failed check recovery). */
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

    /** Share-to-add / clipboard entry: prefill the link and open the page. */
    fun openWithUrl(rawUrl: String) {
        val normalized = UrlNormalizer.normalize(rawUrl)
        _state.update { it.copy(link = normalized) }
        openPage()
    }

    fun openPage() {
        val raw = _state.value.link.trim()
        if (!isValidLink(raw)) {
            _state.update { it.copy(pageState = PageState.Error) }
            return
        }
        val url = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        _state.update {
            it.copy(
                pageState = PageState.Loading,
                urlToLoad = UrlNormalizer.normalize(url),
                detection = null,
                detectionRan = false,
                pendingSelection = null,
                noPriceInSelection = false,
                productName = "",
            )
        }
    }

    /** Re-select mode: prefill + open the existing product URL. */
    fun openReselect(url: String) {
        _state.update {
            it.copy(
                link = url,
                urlToLoad = url,
                pageState = PageState.Loading,
                detection = null,
                detectionRan = false,
                pendingSelection = null,
            )
        }
    }

    fun openReselectForProduct(productId: Long) {
        setReselectProductId(productId)
        viewModelScope.launch {
            repository.getProduct(productId)?.let { openReselect(it.url) }
        }
    }

    fun onPageStarted() = _state.update { it.copy(pageState = PageState.Loading) }
    fun onPageFinished() = _state.update { it.copy(pageState = PageState.Ready) }
    fun onPageError() = _state.update { it.copy(pageState = PageState.Error) }

    /** Page <title> pre-fills the editable product name (never overwrites a tap's name). */
    fun onPageTitle(title: String?) {
        val clean = title?.trim().orEmpty()
        if (clean.isEmpty()) return
        _state.update { if (it.productName.isBlank()) it.copy(productName = clean) else it }
    }

    fun onProductNameChange(value: String) = _state.update { it.copy(productName = value) }

    /**
     * Auto-detection result from the extractor JS
     * (`window.Android.onDetectionResult`). HIGH/MEDIUM → confirm bar;
     * LOW / null / no price → manual tap fallback (never invent a price).
     */
    fun onDetection(json: String?) {
        val result = PriceExtractor.parse(json)
        if (result == null || result.price <= 0.0) {
            _state.update { it.copy(detectionRan = true) }
            return
        }
        when (result.confidence) {
            PriceExtractor.Confidence.HIGH, PriceExtractor.Confidence.MEDIUM -> {
                _state.update { it.copy(detection = result, detectionRan = true) }
                checkForDuplicate(_state.value.urlToLoad)
            }
            PriceExtractor.Confidence.LOW -> {
                _state.update { it.copy(detectionRan = true) }
            }
        }
    }

    /** Retry the auto-detector (re-injects the extractor JS). */
    fun requestRedetect() = _state.update { it.copy(redetectRequest = it.redetectRequest + 1) }

    fun onSelection(json: String) {
        val sel = Selection.fromJson(json) ?: return
        if (sel.parsed == null) {
            _state.update { it.copy(pendingSelection = null, noPriceInSelection = true) }
            return
        }
        _state.update {
            it.copy(
                pendingSelection = sel,
                noPriceInSelection = false,
                productName = if (it.productName.isBlank()) sel.name else it.productName,
            )
        }
        checkForDuplicate(sel.url.ifBlank { _state.value.urlToLoad.orEmpty() })
    }

    fun dismissNoPrice() = _state.update { it.copy(noPriceInSelection = false) }
    fun cancelSelection() = _state.update { it.copy(pendingSelection = null) }
    fun cancelDetection() = _state.update { it.copy(detection = null) }

    /**
     * Save the auto-detected price. Never stores a price the user did not
     * confirm; never ৳0. The detection's selector / XPath / element text
     * are saved as the re-check anchor (layer 3); layers 1–2 have none,
     * so the formatted price is saved as the element-text fallback.
     */
    fun confirmDetection(onSaved: (Long) -> Unit, onInvalid: () -> Unit) {
        val detection = _state.value.detection ?: return
        if (detection.price <= 0.0) {
            onInvalid()
            return
        }
        // Feature 20: if a duplicate exists and user hasn't clicked "Add anyway", don't save.
        if (_state.value.duplicateProduct != null && !_state.value.allowDuplicate) return
        val name = _state.value.productName.trim()
            .ifBlank { _state.value.urlToLoad?.let { UrlNormalizer.domainOf(it) }.orEmpty() }
        if (name.isBlank()) {
            onInvalid()
            return
        }
        val url = _state.value.urlToLoad.orEmpty()
        val elementTextFallback = detection.elementText
            .ifEmpty { MoneyFormatter.format(detection.price, detection.currency) }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val reselectId = _state.value.reselectProductId
            val id: Long
            if (reselectId != null) {
                val existing = repository.getProduct(reselectId)
                if (existing == null) {
                    _state.update { it.copy(saving = false) }
                    onInvalid()
                    return@launch
                }
                repository.updateProduct(
                    existing.copy(
                        selectedPriceText = MoneyFormatter.format(detection.price, detection.currency),
                        selector = detection.selector,
                        xpath = detection.xpath,
                        elementTextFallback = elementTextFallback,
                        currentPrice = detection.price,
                        currency = detection.currency.ifEmpty { existing.currency },
                        originalShownPrice = detection.originalPrice,
                        lastCheckedAt = now,
                        lastCheckStatus = Constants.STATUS_OK,
                        consecutiveFailedChecks = 0,
                        reselectNotified = false,
                        lastCheckedStatusMessage = null,
                    ),
                )
                id = reselectId
            } else {
                val product = Product(
                    intervalMinutes = Prefs.defaultInterval(getApplication()),
                    thresholdPercent = Prefs.defaultThresholdPercent(getApplication()),
                    thresholdAbsolute = Prefs.defaultThresholdAbsolute(getApplication()),
                    url = url,
                    shopDomain = UrlNormalizer.domainOf(url),
                    name = name,
                    imageUrl = null,
                    selectedPriceText = MoneyFormatter.format(detection.price, detection.currency),
                    selector = detection.selector,
                    xpath = detection.xpath,
                    elementTextFallback = elementTextFallback,
                    currentPrice = detection.price,
                    currency = detection.currency,
                    createdAt = now,
                    lastCheckedAt = now,
                    lastCheckStatus = Constants.STATUS_OK,
                    priceAtAdd = detection.price,
                    originalShownPrice = detection.originalPrice,
                )
                id = repository.insertProduct(product)
            }
            repository.addPoint(
                PricePoint(
                    productId = id,
                    price = detection.price,
                    currency = detection.currency,
                    priceText = MoneyFormatter.format(detection.price, detection.currency),
                    recordedAt = now,
                    status = Constants.STATUS_OK,
                ),
            )
            _state.update { it.copy(saving = false, detection = null, allowDuplicate = false) }
            onSaved(id)
        }
    }

    /** Confirm and persist a manual tap. Never stores a price that wasn't actually read. */
    fun confirmSelection(onSaved: (Long) -> Unit, onInvalid: () -> Unit) {
        val sel = _state.value.pendingSelection ?: return
        val parsed = sel.parsed
        if (parsed == null) {
            onInvalid()
            return
        }
        // Struck-through taps are never saved (the screen disables Save,
        // this is the second line of defence).
        if (sel.isStruckThrough) {
            onInvalid()
            return
        }
        // Feature 20: if a duplicate exists and user hasn't clicked "Add anyway", don't save.
        if (_state.value.duplicateProduct != null && !_state.value.allowDuplicate) return
        val name = _state.value.productName.trim()
            .ifBlank { sel.name }
            .ifBlank { sel.shop }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val reselectId = _state.value.reselectProductId
            val id: Long
            if (reselectId != null) {
                val existing = repository.getProduct(reselectId)
                if (existing == null) {
                    _state.update { it.copy(saving = false) }
                    onInvalid()
                    return@launch
                }
                repository.updateProduct(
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
                    ),
                )
                id = reselectId
            } else {
                val product = Product(
                    intervalMinutes = Prefs.defaultInterval(getApplication()),
                    thresholdPercent = Prefs.defaultThresholdPercent(getApplication()),
                    thresholdAbsolute = Prefs.defaultThresholdAbsolute(getApplication()),
                    url = sel.url.ifBlank { _state.value.urlToLoad.orEmpty() },
                    shopDomain = sel.shop.ifBlank {
                        _state.value.urlToLoad?.let { UrlNormalizer.domainOf(it) }.orEmpty()
                    },
                    name = name,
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
                    priceAtAdd = parsed.amount,
                )
                id = repository.insertProduct(product)
            }
            repository.addPoint(
                PricePoint(
                    productId = id,
                    price = parsed.amount,
                    currency = parsed.currency,
                    priceText = sel.text,
                    recordedAt = now,
                    status = Constants.STATUS_OK,
                ),
            )
            _state.update { it.copy(saving = false, pendingSelection = null, allowDuplicate = false) }
            onSaved(id)
        }
    }

    // ---- Feature 20: duplicate product ----

    /**
     * Check if the given URL matches an already-tracked product. Sets
     * [AddUiState.duplicateProduct] if a match is found, which causes the
     * duplicate dialog to show instead of the confirm bar.
     */
    private fun checkForDuplicate(url: String?) {
        val targetUrl = url ?: _state.value.urlToLoad.orEmpty()
        if (targetUrl.isEmpty()) return
        viewModelScope.launch {
            val products = repository.getAllProductsOnce()
            val match = UrlNormalizer.findDuplicateProduct(products, targetUrl)
            _state.update { it.copy(duplicateProduct = match) }
        }
    }

    /** User clicked "Add anyway" — allow saving the duplicate. */
    fun confirmDuplicate() {
        _state.update { it.copy(duplicateProduct = null, allowDuplicate = true) }
    }

    /** User backed out of the duplicate dialog — clear it, keep the add flow open. */
    fun dismissDuplicate() {
        _state.update { it.copy(duplicateProduct = null) }
    }
}
