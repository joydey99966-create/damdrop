package com.damdrop.app.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.damdrop.app.R
import com.damdrop.app.ui.components.EmptyState
import com.damdrop.app.ui.components.SectionHeader
import com.damdrop.app.ui.components.DamDropTopBar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

// Semantic colours taken from the fake-discount prompt (verified values).
// MERGE NOTE: replace these three with theme tokens when Theme.kt lands
// if it exposes equivalents; the hex values themselves are spec-locked.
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

private fun formatPercent(value: Double): String =
    "${"%.0f".format(Locale.US, value)}%".toBengaliDigits()

/**
 * Stats dashboard screen (feature 07).
 *
 * @param onBack navigate back.
 * @param onAddProduct open the add-product screen (empty state button).
 * @param onProductClick open a product's detail screen (best-deal card).
 *
 * ASSUMED shared-component signatures (verify against the theme pack):
 * - DamDropTopBar(title, showBack, onBackClick, ...) (theme pack ui/components)
 * - EmptyState(message: String, actionLabel: String? = null, onActionClick: (() -> Unit)? = null)
 *   (theme pack ui/components: one message line, no separate subtitle)
 * - SectionHeader(title: String)
 */
@Composable
fun StatsScreen(
    viewModel: StatsViewModel,
    onBack: () -> Unit,
    onAddProduct: () -> Unit,
    onProductClick: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    // The in-app language toggle changes the Activity config locale.
    val bangla = context.resources.configuration.locales[0].language == "bn"
    var sharingYearly by remember { mutableStateOf(false) }
    // Currency toggle: shown only when every total is in a single currency.
    var displayCurrency by rememberSaveable { mutableStateOf("৳") }

    Column(modifier = Modifier.fillMaxSize()) {
        DamDropTopBar(title = stringResource(R.string.stats_title), showBack = true, onBackClick = onBack)

        if (state.loading) {
            Text(
                text = stringResource(R.string.screens_loading),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }

        if (!state.hasProducts) {
            EmptyState(
                message = stringResource(R.string.stats_no_products) + "\n" +
                    stringResource(R.string.stats_no_products_subtitle),
                actionLabel = stringResource(R.string.stats_add_product),
                onActionClick = onAddProduct,
            )
            return@Column
        }

        val singleCurrency = (state.totalsAllTime.map { it.currency } +
            state.totalsThisMonth.map { it.currency }).toSet().size <= 1
        // Audit #2, N10: the toggle converts totals — with no totals at
        // all it has nothing to convert, so hide it (an empty set is
        // trivially "single currency").
        val showCurrencyToggle = singleCurrency &&
            (state.totalsAllTime.isNotEmpty() || state.totalsThisMonth.isNotEmpty())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Hero card: total saved (purple fill, white text).
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.stats_total_saved),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.stats_this_month) + " " +
                            totalsText(state.totalsThisMonth, displayCurrency),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.stats_all_time) + " " +
                            totalsText(state.totalsAllTime, displayCurrency),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (showCurrencyToggle) {
                        Spacer(modifier = Modifier.height(8.dp))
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

            // Feature 16: yearly review sits below the hero, above the grid.
            // Shown ONLY when at least one real saving exists this calendar
            // year — never an empty / ৳0 / "not enough data" card.
            if (state.yearlyTotals.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(
                                R.string.v4_yearly_saved,
                                yearlyTotalsText(state.yearlyTotals),
                            ),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                R.string.v4_yearly_from_products,
                                state.yearlyProductCount.toString().toBengaliDigits(),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                sharingYearly = true
                                viewModel.shareYearlyReview(context, bangla) {
                                    sharingYearly = false
                                }
                            },
                            enabled = !sharingYearly,
                        ) {
                            if (sharingYearly) {
                                CircularProgressIndicator(
                                    Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Icon(Icons.Filled.Share, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.v4_yearly_share))
                        }
                    }
                }
            }

            // 2-column stat grid.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCell(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.stats_products_tracked),
                    value = state.productsTracked.toString().toBengaliDigits(),
                    sub = if (state.wishlistCount > 0) {
                        stringResource(R.string.stats_wishlist_count, state.wishlistCount.toString().toBengaliDigits())
                    } else {
                        null
                    },
                )
                StatCell(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.stats_checked_today),
                    value = state.checkedToday.toString().toBengaliDigits(),
                    sub = null,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCell(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.stats_avg_discount),
                    value = state.averageDiscount?.let { formatPercent(it) } ?: "—",
                    sub = if (state.averageDiscount == null) {
                        stringResource(R.string.stats_not_enough_data)
                    } else {
                        null
                    },
                )
                StatCell(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.stats_most_tracked_shop),
                    value = state.mostTrackedShop
                        ?: stringResource(R.string.stats_not_enough_data),
                    sub = if (state.mostTrackedShop != null) {
                        stringResource(
                            R.string.stats_shop_product_count,
                            state.mostTrackedShopCount.toString().toBengaliDigits(),
                        )
                    } else {
                        null
                    },
                )
            }

            // Best deal ever card.
            val bestDeal = state.bestDeal
            if (bestDeal != null) {
                SectionHeader(title = stringResource(R.string.stats_best_deal))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    onClick = { onProductClick(bestDeal.productId) },
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = bestDeal.productName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = bestDeal.shop,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            // Audit #2, N10: "↓ -10%" double-marks the
                            // direction — the arrow already says "down".
                            text = "↓ ${formatPercent(bestDeal.dropPercent)} • " +
                                stringResource(
                                    R.string.stats_best_deal_saved,
                                    formatMoneyConverted(bestDeal.saved, bestDeal.currency, displayCurrency),
                                ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = DropGreen,
                            fontWeight = FontWeight.Bold,
                        )
                        // Audit #2, L1/N10: the best-deal card is not a
                        // ProductCard, but the lowest-ever badge rule
                        // still applies to it.
                        if (bestDeal.isLowestEver) {
                            Text(
                                text = stringResource(R.string.summary_lowest),
                                style = MaterialTheme.typography.bodyMedium,
                                color = DropGreen,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.stats_no_best_deal),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onAddProduct, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.stats_add_product))
            }
        }
    }
}

private fun totalsText(totals: List<CurrencyTotal>, displayCurrency: String): String {
    if (totals.isEmpty()) return "—"
    return totals.joinToString(" • ") {
        formatMoneyConverted(it.amount, it.currency, displayCurrency)
    }
}

/** Yearly totals are NEVER converted or mixed: one line item per currency. */
private fun yearlyTotalsText(totals: List<CurrencyTotal>): String =
    totals.joinToString("\n") { formatMoney(it.amount, it.currency) }

@Composable
private fun StatCell(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    sub: String?,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            if (sub != null) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
