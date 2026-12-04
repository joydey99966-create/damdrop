package com.damdrop.app.ui.buylist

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.damdrop.app.R
import com.damdrop.app.ui.components.EmptyState
import com.damdrop.app.ui.components.ProductCard
import com.damdrop.app.ui.components.DamDropTopBar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

// Semantic colours taken from the fake-discount prompt (verified values).
// MERGE NOTE: replace with theme tokens when Theme.kt lands if it
// exposes equivalents; the hex values themselves are spec-locked.
private val DropGreen = androidx.compose.ui.graphics.Color(0xFF16A34A)
private val RiseRed = androidx.compose.ui.graphics.Color(0xFFC62828)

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
    val sign = if (amount < 0) "-" else ""
    return "$sign$currency$text".toBengaliDigits()
}

/** ৳120 = $1. Converts a displayed amount between BDT and USD. */
private fun formatMoneyConverted(amount: Double, fromCurrency: String, displayCurrency: String): String {
    val converted = when {
        fromCurrency == displayCurrency -> amount
        fromCurrency == "৳" && displayCurrency == "$" -> amount / 120.0
        fromCurrency == "$" && displayCurrency == "৳" -> amount * 120.0
        else -> amount
    }
    return formatMoney(converted, displayCurrency)
}

/**
 * Buy-list screen (feature 08).
 *
 * Totals card on top (now / before / saved per currency — never mixed),
 * then one row per item: the shared ProductCard plus a small tag line
 * ("৳X কমেছে" green, or "দাম বেড়েছে" red). A rise is shown honestly
 * in red — never hidden, never shown as a fake saving.
 *
 * @param onBack navigate back.
 * @param onViewProducts open the home list (empty state button).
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
fun BuyListScreen(
    viewModel: BuyListViewModel,
    onBack: () -> Unit,
    onViewProducts: () -> Unit,
    onProductClick: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    var displayCurrency by rememberSaveable { mutableStateOf("৳") }

    Column(modifier = Modifier.fillMaxSize()) {
        DamDropTopBar(title = stringResource(R.string.buylist_title), showBack = true, onBackClick = onBack)

        if (state.loading) {
            Text(
                text = stringResource(R.string.screens_loading),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }

        if (state.items.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.buylist_empty),
                subtitle = stringResource(R.string.v4_empty_buylist_subtitle),
                actionLabel = stringResource(R.string.buylist_view_products),
                onActionClick = onViewProducts,
            )
            return@Column
        }

        val singleCurrency = state.totals.map { it.currency }.toSet().size <= 1

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(
                                R.string.buylist_items_count,
                                state.items.size.toString().toBengaliDigits(),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        for (total in state.totals) {
                            TotalsLine(
                                label = stringResource(R.string.buylist_total_now),
                                value = formatMoneyConverted(total.totalNow, total.currency, displayCurrency),
                            )
                            TotalsLine(
                                label = stringResource(R.string.buylist_total_before),
                                value = formatMoneyConverted(total.totalBefore, total.currency, displayCurrency),
                            )
                            if (total.totalSaved >= 0) {
                                TotalsLine(
                                    label = stringResource(R.string.buylist_total_saved),
                                    value = formatMoneyConverted(total.totalSaved, total.currency, displayCurrency),
                                    highlight = true,
                                )
                            } else {
                                TotalsLine(
                                    label = stringResource(R.string.buylist_costs_more),
                                    // Audit #2, L5: the label already says
                                    // the direction — a minus sign here
                                    // double-negates it ("Costs more: -৳500").
                                    value = formatMoneyConverted(
                                        kotlin.math.abs(total.totalSaved),
                                        total.currency,
                                        displayCurrency,
                                    ),
                                    highlight = true,
                                )
                            }
                        }
                        if (singleCurrency) {
                            Row {
                                TextButton(onClick = { displayCurrency = "৳" }) {
                                    Text("৳ BDT", color = MaterialTheme.colorScheme.onPrimary)
                                }
                                TextButton(onClick = { displayCurrency = "$" }) {
                                    Text("$ USD", color = MaterialTheme.colorScheme.onPrimary)
                                }
                            }
                        }
                    }
                }
            }
            items(state.items, key = { it.product.id }) { item ->
                Column {
                    ProductCard(
                        name = item.product.name,
                        shop = item.product.shopDomain,
                        currentPriceText = formatMoney(item.currentPrice, item.product.currency),
                        // Audit #2, L1.
                        isLowestEver = item.isLowestEver,
                        onClick = { onProductClick(item.product.id) },
                    )
                    Text(
                        text = if (item.saved > 0) {
                            stringResource(
                                R.string.buylist_saved_amount,
                                formatMoney(item.saved, item.product.currency),
                            )
                        } else if (item.saved < 0) {
                            stringResource(R.string.buylist_rose)
                        } else {
                            stringResource(R.string.buylist_no_change)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        // Audit #2, N4: "no change" is neutral — it is
                        // not a rise, so it is not red.
                        color = when {
                            item.saved > 0 -> DropGreen
                            item.saved < 0 -> RiseRed
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    // Audit #2, L6: the screen manages the list, so it
                    // needs its own remove control — previously the user
                    // had to leave for Detail to remove an item.
                    TextButton(
                        onClick = { viewModel.toggleBuyList(item.product) },
                        modifier = Modifier.padding(start = 4.dp),
                    ) {
                        Text(stringResource(R.string.buylist_remove))
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun TotalsLine(label: String, value: String, highlight: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
