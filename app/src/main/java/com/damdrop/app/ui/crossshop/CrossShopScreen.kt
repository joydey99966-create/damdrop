package com.damdrop.app.ui.crossshop

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.damdrop.app.R
import com.damdrop.app.data.CrossShopMatcher
import com.damdrop.app.data.Product
import com.damdrop.app.ui.components.DamDropTopBar
import com.damdrop.app.ui.components.EmptyState
import com.damdrop.app.ui.components.SectionHeader
import com.damdrop.app.util.MoneyFormatter

/**
 * Cross-shop comparison (feature 09) - v1.1 flow.
 * This screen never fetches candidates itself. Search opens the shop
 * search page in the browser, and a pasted link is added via onManualLink.
 * Scored candidates (searchShop) arrive with the Phase D web fetch.
 */
@Composable
fun CrossShopScreen(
    product: Product,
    viewModel: CrossShopViewModel,
    onBack: () -> Unit,
    onManualLink: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val keywords = state.keywords.ifEmpty { product.name }
    val shops = listOf(
        "Daraz" to "daraz.com.bd",
        "Star Tech" to "startech.com.bd",
        "Dazzle" to "dazzle.com.bd",
    ).filter { it.second != product.shopDomain }
    fun openShop(domain: String) {
        val url = viewModel.buildSearchUrl(domain, keywords)
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
    Scaffold(
        topBar = {
            DamDropTopBar(
                title = stringResource(R.string.crossshop_title),
                showBack = true,
                onBackClick = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text(product.name, style = MaterialTheme.typography.titleLarge)
                    product.currentPrice?.let { price ->
                        Text(
                            MoneyFormatter.format(price, product.currency),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        product.shopDomain,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.loading) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
            state.bestMatch?.let { best ->
                item {
                    SectionHeader(title = stringResource(R.string.crossshop_strong_match))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(best.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                MoneyFormatter.format(best.price, best.currency),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                best.shop,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = { viewModel.linkOffer(best) }) {
                            Text(stringResource(R.string.crossshop_link))
                        }
                    }
                }
            }
            if (state.linkedOffers.isNotEmpty()) {
                items(state.linkedOffers, key = { it.id }) { offer ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(offer.title, style = MaterialTheme.typography.titleMedium)
                            offer.price?.let { p ->
                                Text(
                                    MoneyFormatter.format(p, offer.currency),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                offer.shop,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { viewModel.unlinkOffer(offer) }) {
                            Text(stringResource(R.string.delete))
                        }
                    }
                }
            }
            val strongResults = state.results.filter { it.confidence == CrossShopMatcher.Confidence.STRONG }
            if (strongResults.isNotEmpty()) {
                item {
                    SectionHeader(title = stringResource(R.string.crossshop_possible_matches))
                }
                items(strongResults, key = { it.url }) { candidate ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(candidate.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                MoneyFormatter.format(candidate.price, candidate.currency),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                candidate.shop,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = { viewModel.linkOffer(candidate) }) {
                            Text(stringResource(R.string.crossshop_link))
                        }
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.crossshop_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(shops, key = { it.second }) { shop ->
                Button(
                    onClick = { openShop(shop.second) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.crossshop_search_button) + " - " + shop.first)
                }
            }
            item {
                OutlinedButton(
                    onClick = onManualLink,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.crossshop_manual_link))
                }
            }
            if (!state.loading && state.results.isEmpty() && state.linkedOffers.isEmpty() && state.bestMatch == null) {
                item {
                    EmptyState(message = stringResource(R.string.crossshop_no_match))
                }
            }
        }
    }
}
