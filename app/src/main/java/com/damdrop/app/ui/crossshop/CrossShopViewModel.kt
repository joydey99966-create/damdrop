package com.damdrop.app.ui.crossshop

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.data.CrossShopMatcher
import com.damdrop.app.data.Offer
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import java.net.URLEncoder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Auto cross-shop search (feature 09).
 *
 * Search results are NEVER stored — only the link the user picks (a
 * manual link or the single BEST match) is saved as an Offer. Search
 * keywords are derived from the product name with a local word-filter
 * only: no network call happens on this screen, and no search results
 * are saved to Room or any file.
 *
 * DATA LAYER (verified against branch engine/damdrop-2026-12-03, c766b52):
 * - CrossShopMatcher is a LIST matcher, not a verdict engine:
 *   match(trackedTitle, trackedPrice, currency,
 *   candidates): List<Candidate>, where Candidate(title, shop, url,
 *   price, currency, similarity, confidence). There is no Verdict,
 *   no MatchResult, no matchProduct(). Confidence is STRONG or
 *   POSSIBLE; the bar for showing a match is STRONG.
 * - CrossShopMatcher.Candidate is a plain data class (title, shop, url,
 *   price, currency, similarity, confidence) — NOT a nested
 *   CrossShopMatcher.CrossShopCandidate.
 * - ProductRepository.linkOffer(productId, shop, url, title, price,
 *   currency) saves an Offer row (unique per product+url).
 * - ProductRepository.getOffersForProduct(productId): List<Offer>.
 * - ProductRepository.deleteOffer(offer) removes a linked offer.
 * - Product.shopDomain (there is no Product.shop field).
 * - Shop search URL patterns (Daraz /catalog/?q=, Star Tech
 *   /search?search=, Dazzle /search?search=) are the feature-09
 *   prompt's values and are NOT verified against the live sites —
 *   the 24h field test must confirm them before release.
 */
data class CrossShopUiState(
    val loading: Boolean = true,
    val product: Product? = null,
    val keywords: String = "",
    val results: List<CrossShopMatcher.Candidate> = emptyList(),
    val bestMatch: CrossShopMatcher.Candidate? = null,
    val showAll: Boolean = false,
    val linkedOffers: List<Offer> = emptyList(),
    val linkedUrl: String? = null,
    val error: Boolean = false,
)

class CrossShopViewModel(
    application: Application,
    private val productId: Long,
    private val repository: ProductRepository,
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(CrossShopUiState())
    val uiState: StateFlow<CrossShopUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val product = runCatching { repository.getProduct(productId) }.getOrNull()
            if (product == null) {
                _uiState.value = CrossShopUiState(loading = false, error = true)
                return@launch
            }
            val keywords = extractKeywords(product.name)
            val offers = runCatching { repository.getOffersForProduct(productId) }.getOrNull()
                ?: emptyList()
            _uiState.value = _uiState.value.copy(
                loading = false,
                product = product,
                keywords = keywords,
                linkedOffers = offers,
                linkedUrl = offers.firstOrNull()?.url,
            )
        }
    }

    /**
     * Build the keyword string from the product name. Uses only the
     * local word filter below — no network call happens on this screen.
     *
     * Audit #2, N8: the old filter dropped every pure number, so
     * "iPhone 15" became "iphone" and "Galaxy Watch 6" became
     * "galaxy watch". A number right after a kept word is a model
     * number and is kept; a bare quantity ("pack of 2") follows a stop
     * word or nothing and is still dropped.
     */
    fun extractKeywords(name: String): String {
        val stopWords = setOf(
            "the", "a", "an", "and", "or", "for", "with", "of", "in", "on",
            "official", "original", "new", "latest", "best", "top", "pro",
            "max", "plus", "mini", "lite", "edition", "version", "model",
            "gb", "mb", "tb", "inch", "inches", "cm", "mm", "kg", "g",
            "black", "white", "blue", "red", "green", "silver", "gold",
            "pcs", "pack", "set", "combo", "bundle", "free", "sale",
            "বাংলা", "বাংলাদেশ", "ঢাকা",
        )
        val words = name
            .lowercase()
            .replace(Regex("[^a-z0-9\\s\\u0980-\\u09FF]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        return words.filterIndexed { index, word ->
            when {
                word in stopWords -> false
                word.toIntOrNull() != null -> index > 0 &&
                    words[index - 1] !in stopWords &&
                    words[index - 1].toIntOrNull() == null
                else -> word.length > 2
            }
        }
            .take(5)
            .joinToString(" ")
    }

    /**
     * Fetch candidates for one shop. Callers supply the candidate list
     * they obtained for that shop (e.g. from the PriceChecker / web
     * layer); this ViewModel only scores it with the real matcher.
     * Callers MUST NOT store the raw candidates.
     */
    fun searchShop(
        shopName: String,
        shopDomain: String,
        productName: String,
        productPrice: Double,
        currency: String,
        candidates: List<CrossShopMatcher.Candidate>,
    ) {
        val matched = CrossShopMatcher.match(productName, productPrice, currency, candidates)
            .filter { it.confidence == CrossShopMatcher.Confidence.STRONG }
            .sortedByDescending { it.similarity }
        val current = _uiState.value
        _uiState.value = current.copy(
            results = (current.results + matched).distinctBy { it.url },
            bestMatch = (current.results + matched)
                .maxByOrNull { it.similarity }
                ?.takeIf { it.confidence == CrossShopMatcher.Confidence.STRONG },
        )
    }

    /** Link the single best match as the product's offer. */
    fun linkBestMatch() {
        val best = _uiState.value.bestMatch ?: return
        // Audit #2, L10: the best match comes from the auto search, so
        // it is recorded as "auto", not "manual".
        linkOffer(best, source = "auto")
    }

    fun linkOffer(candidate: CrossShopMatcher.Candidate, source: String = "manual") {
        val product = _uiState.value.product ?: return
        viewModelScope.launch {
            repository.linkOffer(
                productId = product.id,
                shop = candidate.shop,
                url = candidate.url,
                title = candidate.title,
                price = candidate.price,
                currency = candidate.currency,
                source = source,
            )
            val offers = runCatching { repository.getOffersForProduct(product.id) }.getOrNull()
                ?: emptyList()
            _uiState.value = _uiState.value.copy(
                linkedOffers = offers,
                linkedUrl = candidate.url,
            )
        }
    }

    fun unlinkOffer(offer: Offer) {
        viewModelScope.launch {
            repository.deleteOffer(offer)
            val offers = runCatching { repository.getOffersForProduct(offer.productId) }.getOrNull()
                ?: emptyList()
            _uiState.value = _uiState.value.copy(
                linkedOffers = offers,
                linkedUrl = offers.firstOrNull()?.url,
            )
        }
    }

    fun toggleShowAll() {
        _uiState.value = _uiState.value.copy(showAll = !_uiState.value.showAll)
    }

    /**
     * Open a shop's search page for the keyword string. This only
     * builds the URL — opening it is the caller's job (browser intent).
     * Patterns are the feature-09 prompt's values and are NOT verified
     * against the live sites (field test must confirm them).
     */
    fun buildSearchUrl(shopDomain: String, keywords: String): String {
        val query = URLEncoder.encode(keywords, Charsets.UTF_8.name())
        return when {
            shopDomain.contains("daraz.com.bd", ignoreCase = true) ->
                "https://www.daraz.com.bd/catalog/?q=$query"
            shopDomain.contains("startech.com.bd", ignoreCase = true) ->
                "https://www.startech.com.bd/search?search=$query"
            shopDomain.contains("dazzle.com.bd", ignoreCase = true) ->
                "https://www.dazzle.com.bd/search?search=$query"
            else -> {
                // Audit #2, N9: the old else-branch built
                // "https://$shopDomain/search?q=" blindly — malformed
                // when shopDomain holds a scheme or a path. Strip those
                // first; when nothing usable remains, fall back to a web
                // search instead of a broken URL.
                val host = shopDomain.trim()
                    .removePrefix("https://").removePrefix("http://")
                    .substringBefore("/").substringBefore("?").substringBefore("#")
                if (host.isBlank() || !host.contains(".")) {
                    "https://www.google.com/search?q=$query"
                } else {
                    "https://$host/search?q=$query"
                }
            }
        }
    }
}
