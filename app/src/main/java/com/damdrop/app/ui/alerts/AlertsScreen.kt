package com.damdrop.app.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.damdrop.app.R
import com.damdrop.app.ui.components.EmptyState
import com.damdrop.app.ui.components.ProductCard
import com.damdrop.app.ui.components.DamDropTopBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

// Semantic colours taken from the fake-discount prompt (verified values).
// MERGE NOTE: replace with theme tokens when Theme.kt lands if it
// exposes equivalents; the hex values themselves are spec-locked.
private val DropGreen = androidx.compose.ui.graphics.Color(0xFF16A34A)
private val RiseRed = androidx.compose.ui.graphics.Color(0xFFC62828)
private val Amber = androidx.compose.ui.graphics.Color(0xFFF9A825)

private fun isBangla(): Boolean = Locale.getDefault().language == "bn"

private fun String.toBengaliDigits(): String {
    if (!isBangla()) return this
    val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
    return map { if (it in '0'..'9') bn[it - '0'] else it }.joinToString("")
}

private fun formatMoney(amount: Double, currency: String): String {
    val value = abs(amount)
    val text = if (value == floor(value)) {
        "%,d".format(Locale.US, value.toLong())
    } else {
        "%,.2f".format(Locale.US, value)
    }
    return "$currency$text".toBengaliDigits()
}

private fun formatDateTime(epochMillis: Long): String =
    SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
        .format(Date(epochMillis))
        .toBengaliDigits()

private fun formatPercent(value: Double): String =
    "${"%.0f".format(Locale.US, value)}%".toBengaliDigits()

/**
 * Alerts history screen (integration prompt §4).
 *
 * Filter chips: All / Drop / Rise / Target. Each row is the shared
 * ProductCard for the product plus one line with the alert itself
 * (old price -> new price, %, time) — the card shows the product, the
 * line shows what happened.
 *
 * @param onBack navigate back.
 * @param onProductClick open a product's detail screen.
 *
 * ASSUMED shared-component signatures (verify against the theme pack):
 * - DamDropTopBar(title, showBack, onBackClick, ...) (theme pack ui/components)
 * - EmptyState(message: String, actionLabel: String? = null, onActionClick: (() -> Unit)? = null)
 *   (theme pack ui/components: one message line, no separate subtitle)
 * - ProductCard(name, shop, currentPriceText, ...) takes caller-formatted
 *   strings, NOT the Room model (theme pack ui/components)
 */
@Composable
fun AlertsScreen(
    viewModel: AlertsViewModel,
    onBack: () -> Unit,
    onProductClick: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val visible = state.visibleItems()
    val productsById = state.products.associateBy { it.id }

    Column(modifier = Modifier.fillMaxSize()) {
        DamDropTopBar(title = stringResource(R.string.alerts_title), showBack = true, onBackClick = onBack)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AlertFilterChip(
                label = stringResource(R.string.alerts_filter_all),
                selected = state.filter == AlertFilter.ALL,
                onClick = { viewModel.setFilter(AlertFilter.ALL) },
            )
            AlertFilterChip(
                label = stringResource(R.string.alerts_filter_drop),
                selected = state.filter == AlertFilter.DROP,
                onClick = { viewModel.setFilter(AlertFilter.DROP) },
            )
            AlertFilterChip(
                label = stringResource(R.string.alerts_filter_rise),
                selected = state.filter == AlertFilter.RISE,
                onClick = { viewModel.setFilter(AlertFilter.RISE) },
            )
            AlertFilterChip(
                label = stringResource(R.string.alerts_filter_target),
                selected = state.filter == AlertFilter.TARGET_REACHED,
                onClick = { viewModel.setFilter(AlertFilter.TARGET_REACHED) },
            )
        }

        if (state.loading) {
            Text(
                text = stringResource(R.string.screens_loading),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }

        if (visible.isEmpty()) {
            EmptyState(
                // Audit #2, N3: when alerts exist but the active filter
                // hides them all, say so instead of "No alerts yet".
                message = if (state.items.isNotEmpty()) {
                    stringResource(R.string.alerts_empty_filtered)
                } else {
                    stringResource(R.string.alerts_empty)
                },
                subtitle = if (state.items.isEmpty()) {
                    stringResource(R.string.v4_empty_alerts_subtitle)
                } else null,
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Audit #2, L4: DROP + TARGET at the same point share
            // (productId, timeMillis) — the kind makes the key unique.
            items(visible, key = { Triple(it.productId, it.timeMillis, it.kind) }) { item ->
                val product = productsById[item.productId]
                Column {
                    if (product != null) {
                        ProductCard(
                            name = product.name,
                            shop = product.shopDomain,
                            currentPriceText = product.currentPrice?.let {
                                formatMoney(it, product.currency)
                            } ?: "\u2014",
                            // Audit #2, L1: the gold badge needs the
                            // lowest-ever flag the ViewModel now computes.
                            isLowestEver = state.lowestEver[item.productId] == true,
                            onClick = { onProductClick(item.productId) },
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = alertLine(item),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = when (item.kind) {
                            AlertKind.DROP -> DropGreen
                            AlertKind.RISE -> RiseRed
                            AlertKind.TARGET_REACHED -> Amber
                        },
                    )
                    Text(
                        text = formatDateTime(item.timeMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun AlertFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun alertLine(item: AlertItem): String {
    val label = when (item.kind) {
        AlertKind.DROP -> stringResource(R.string.alerts_drop)
        AlertKind.RISE -> stringResource(R.string.alerts_rise)
        AlertKind.TARGET_REACHED -> stringResource(R.string.alerts_target)
    }
    val arrow = when (item.kind) {
        AlertKind.DROP -> "↓"
        AlertKind.RISE -> "↑"
        AlertKind.TARGET_REACHED -> "🎯"
    }
    return "$label $arrow ${formatMoney(item.oldPrice, item.currency)} → " +
        "${formatMoney(item.newPrice, item.currency)} (${formatPercent(item.percent)})"
}
