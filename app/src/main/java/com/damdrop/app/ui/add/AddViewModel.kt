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
import com.damdrop.app.util.MoneyFormatter
import com.damdrop.app.util.UrlNormalizer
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
)

/**
 * Add ViewModel (Phase C rewrite).
 *
 * Paste link → auto-detect (PriceExtractor: JSON-LD → meta tags →
 * heuristic DOM scan) → confirm bar with Save → manual tap fallback.
 * A manual tap always overrides an auto-detection (autodetect prompt B.3).
 *
 * KNOWN ENGINE GAP (flagged for Phase B, not fixable from wiring):
 * [PriceExtractor.DetectionResult] carries no selector, XPath or element
 * text, so an auto-detected product is saved with empty selector/XPath
 * and an element-text fallback built from the detected price
 * (currency + grouped amount, e.g. "৳15,400"). Background re-checks then
 * rely on the saved-text + near-title fallbacks in PriceChecker, which
 * are weaker than a tap-selected product's stored selector. A future
 * engine change should return the winning element's selector from the
 * extractor JS. Tap-selected products are unaffected (full selector,
 * XPath and element text are stored, as in v1).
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
    }

    fun dismissNoPrice() = _state.update { it.copy(noPriceInSelection = false) }
    fun cancelSelection() = _state.update { it.copy(pendingSelection = null) }
    fun cancelDetection() = _state.update { it.copy(detection = null) }

    /**
     * Save the auto-detected price. Never stores a price the user did not
     * confirm; never ৳0. See the class doc for the selector gap.
     */
    fun confirmDetection(onSaved: (Long) -> Unit, onInvalid: () -> Unit) {
        val detection = _state.value.detection ?: return
        if (detection.price <= 0.0) {
            onInvalid()
            return
        }
        val name = _state.value.productName.trim()
            .ifBlank { _state.value.urlToLoad?.let { UrlNormalizer.domainOf(it) }.orEmpty() }
        if (name.isBlank()) {
            onInvalid()
            return
        }
        val url = _state.value.urlToLoad.orEmpty()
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
                        selector = "",
                        xpath = "",
                        elementTextFallback = MoneyFormatter.format(detection.price, detection.currency),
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
                    selector = "",
                    xpath = "",
                    elementTextFallback = MoneyFormatter.format(detection.price, detection.currency),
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
            _state.update { it.copy(saving = false, detection = null) }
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
            _state.update { it.copy(saving = false, pendingSelection = null) }
            onSaved(id)
        }
    }
}
