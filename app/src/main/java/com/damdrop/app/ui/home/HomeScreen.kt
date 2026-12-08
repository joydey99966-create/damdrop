package com.damdrop.app.ui.home
import com.damdrop.app.ui.theme.damDropSemantic

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.damdrop.app.Constants
import com.damdrop.app.Prefs
import com.damdrop.app.R
import com.damdrop.app.data.Product
import com.damdrop.app.ui.components.DamDropBadge
import com.damdrop.app.ui.components.DamDropTopBar
import com.damdrop.app.ui.components.DealScoreBand
import com.damdrop.app.ui.components.EmptyState
import com.damdrop.app.ui.components.ProductCard
import com.damdrop.app.ui.components.SectionHeader
import com.damdrop.app.ui.detail.RelativeTime
import com.damdrop.app.util.DateUtils
import com.damdrop.app.util.MoneyFormatter
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

/** Fixed display-only conversion rate (AGENTS.md). Never stored, never used for alerts. */
private const val BDT_PER_USD = 120.0

/**
 * Home (Phase C rewrite, integration prompt §4).
 *
 * Hero "Total Saved This Month" card (tap → Stats), category chips
 * (All / Tracking / Wishlist / Buy list / Biggest drop today), live
 * search, sort (biggest drop / newest / name), Check Now + pull-to-refresh,
 * product cards via the shared [ProductCard], buy-list summary card
 * (hidden when empty), currency toggle ৳120=$1 (display only), language
 * quick-toggle on the app bar, clipboard-link banner (feature 04).
 *
 * No colour literals here — every colour comes from
 * MaterialTheme.colorScheme / MaterialTheme.damDropSemantic (theme v2).
 * No gradients anywhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onAddProduct: () -> Unit,
    onAddProductWithUrl: (String) -> Unit,
    onOpenProduct: (Long) -> Unit,
    onReselectPrice: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenBuyList: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<Product?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var overflowProduct by remember { mutableStateOf<Product?>(null) }
    // Display currency only: "৳" shows stored amounts as-is, "$" divides
    // ৳ amounts by 120 for display. Other currencies are never converted.
    var displayCurrency by rememberSaveable { mutableStateOf("৳") }
    val bangla = Locale.getDefault().language == "bn"

    // Clipboard banner: check on every resume (foreground-only read).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.checkClipboard(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun displayAmount(amount: Double, currency: String): String =
        if (displayCurrency == "$" && currency == "৳") {
            MoneyFormatter.format(amount / BDT_PER_USD, "$")
        } else {
            MoneyFormatter.format(amount, currency)
        }

    fun showMessage(text: String) { scope.launch { snackbar.showSnackbar(text) } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            DamDropTopBar(
                title = stringResource(R.string.home_title),
                languageLabel = languageToggleLabel(context),
                onLanguageClick = { toggleLanguage(context) },
                onNotificationsClick = onOpenAlerts,
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddProduct) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_product))
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.checkingAll,
            onRefresh = { viewModel.checkAllNow(context) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(Modifier.fillMaxSize()) {
                // ---- clipboard banner (feature 04) ----
                state.clipboardUrl?.let { url ->
                    item {
                        ClipboardBanner(
                            onAdd = {
                                viewModel.dismissClipboard(context)
                                onAddProductWithUrl(url)
                            },
                            onDismiss = { viewModel.dismissClipboard(context) },
                        )
                    }
                }

                // ---- hero: total saved this month (tap → Stats) ----
                item {
                    HeroCard(
                        savedThisMonth = state.savedThisMonth,
                        productsTracked = state.productsTracked,
                        bestDealProductName = state.bestDeal?.let { deal ->
                            state.rows.firstOrNull { it.product.id == deal.productId }?.product?.name
                        },
                        bestDealPercent = state.bestDeal?.dropPercent,
                        displayAmount = ::displayAmount,
                        onClick = onOpenStats,
                    )
                }

                // ---- search + sort + currency + settings ----
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = viewModel::onQueryChange,
                            placeholder = { Text(stringResource(R.string.search_hint)) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            TextButton(onClick = { sortMenuOpen = true }) { Text(sortLabel(state.sort)) }
                            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sort_biggest_drop)) },
                                    onClick = { viewModel.onSortChange(SortOrder.BIGGEST_DROP); sortMenuOpen = false },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sort_newest)) },
                                    onClick = { viewModel.onSortChange(SortOrder.NEWEST); sortMenuOpen = false },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.v4_sort_name)) },
                                    onClick = { viewModel.onSortChange(SortOrder.NAME); sortMenuOpen = false },
                                )
                            }
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Currency toggle (display only, ৳120 = $1).
                        FilterChip(
                            selected = displayCurrency == "৳",
                            onClick = { displayCurrency = "৳" },
                            label = { Text("৳") },
                        )
                        FilterChip(
                            selected = displayCurrency == "$",
                            onClick = { displayCurrency = "$" },
                            label = { Text("$") },
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { viewModel.checkAllNow(context) }) {
                            Text(stringResource(R.string.check_now))
                        }
                    }
                }

                // ---- shop filter chips (feature 12) ----
                // Visible only when products exist. These filter the list; they
                // never navigate (navigation is the persistent bottom bar).
                if (state.shopChips.isNotEmpty()) {
                    item {
                        ShopFilterChips(
                            chips = state.shopChips,
                            selectedKey = state.selectedShop,
                            onChipClick = viewModel::onShopChipClick,
                        )
                    }
                }

                // ---- buy-list summary card (hidden when empty) ----
                if (state.buyListTotals.isNotEmpty()) {
                    item {
                        BuyListSummaryCard(
                            totals = state.buyListTotals,
                            displayAmount = ::displayAmount,
                            onClick = onOpenBuyList,
                        )
                    }
                }

                // ---- biggest-drop header when that tab is active ----
                if (state.tab == HomeTab.BIGGEST_DROP) {
                    item {
                        SectionHeader(
                            title = stringResource(R.string.v4_price_drops_today),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                // ---- list / empty states ----
                if (!state.loading && state.rows.isEmpty()) {
                    item {
                        when {
                            state.tab == HomeTab.BIGGEST_DROP -> EmptyState(
                                message = stringResource(R.string.v4_no_drop_today),
                            )
                            state.tab == HomeTab.BUY_LIST -> EmptyState(
                                message = stringResource(R.string.v4_buy_list_empty),
                                actionLabel = stringResource(R.string.v4_see_all),
                                onActionClick = onOpenBuyList,
                            )
                            state.query.isNotBlank() -> EmptyState(
                                message = stringResource(R.string.no_search_results),
                                subtitle = if (state.selectedShop != null) {
                                    stringResource(R.string.v4_shop_empty_subtitle)
                                } else null,
                                actionLabel = if (state.selectedShop != null) {
                                    stringResource(R.string.v4_shop_clear_filter)
                                } else null,
                                onActionClick = if (state.selectedShop != null) {
                                    { viewModel.onShopChipClick(null) }
                                } else null,
                            )
                            else -> EmptyState(
                                message = stringResource(R.string.empty_title),
                                subtitle = stringResource(R.string.v4_empty_home_subtitle),
                                actionLabel = stringResource(R.string.add_product),
                                onActionClick = onAddProduct,
                            )
                        }
                    }
                } else {
                    items(state.rows, key = { it.product.id }) { row ->
                        SwipeToDeleteItem(
                            row = row,
                            displayCurrency = displayCurrency,
                            displayAmount = ::displayAmount,
                            bangla = bangla,
                            onOpen = { onOpenProduct(row.product.id) },
                            onRequestDelete = { pendingDelete = row.product },
                            onCheckNow = { viewModel.checkNow(row.product.id) },
                            onReselectPrice = { onReselectPrice(row.product.id) },
                            onPauseToggle = { paused -> viewModel.setPaused(row.product, paused) },
                            onUnmute = { viewModel.clearSnooze(row.product.id) },
                            onShare = {
                                viewModel.shareDealCard(context, row.product.id, bangla) { ok ->
                                    if (!ok) showMessage(context.getString(R.string.v4_share_failed))
                                }
                            },
                            onOverflow = { overflowProduct = row.product },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }

    pendingDelete?.let { product ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_message)) },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteProduct(product); pendingDelete = null }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    overflowProduct?.let { product ->
        OverflowMenu(
            product = product,
            onDismiss = { overflowProduct = null },
            onToggleStatus = {
                val next = if (product.status == Constants.STATUS_WISHLIST) {
                    Constants.STATUS_TRACKING
                } else {
                    Constants.STATUS_WISHLIST
                }
                viewModel.setStatus(product, next)
                overflowProduct = null
            },
            onToggleBuyList = {
                viewModel.setBuyList(product, !product.isBuyList)
                overflowProduct = null
            },
            onShare = {
                overflowProduct = null
                viewModel.shareDealCard(context, product.id, bangla) { ok ->
                    if (!ok) showMessage(context.getString(R.string.v4_share_failed))
                }
            },
            onReselect = { overflowProduct = null; onReselectPrice(product.id) },
            onDelete = { overflowProduct = null; pendingDelete = product },
        )
    }
}

// ---------------- pieces ----------------

@Composable
private fun languageToggleLabel(context: Context): String {
    val stored = Prefs.language(context)
    val resolved = if (stored == "en" || stored == "bn") stored else Locale.getDefault().language
    // Label shows the TARGET language.
    return if (resolved == "bn") "EN" else "বাং"
}

private fun toggleLanguage(context: Context) {
    val stored = Prefs.language(context)
    val resolved = if (stored == "en" || stored == "bn") stored else Locale.getDefault().language
    val next = if (resolved == "bn") "en" else "bn"
    Prefs.setLanguage(context, next)
    (context as? Activity)?.recreate()
}

@Composable
private fun sortLabel(sort: SortOrder): String = when (sort) {
    SortOrder.BIGGEST_DROP -> stringResource(R.string.sort_biggest_drop)
    SortOrder.NEWEST -> stringResource(R.string.sort_newest)
    SortOrder.NAME -> stringResource(R.string.v4_sort_name)
}

@Composable
private fun ClipboardBanner(onAdd: () -> Unit, onDismiss: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.v4_clipboard_found),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAdd, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.v4_track))
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.v4_dismiss)) }
            }
        }
    }
}

@Composable
private fun HeroCard(
    savedThisMonth: Map<String, Double>,
    productsTracked: Int,
    bestDealProductName: String?,
    bestDealPercent: Double?,
    displayAmount: (Double, String) -> String,
    onClick: () -> Unit,
) {
    // Hero shows the ৳ total first (the user's currency); other
    // currencies are never converted into it.
    val heroEntry = savedThisMonth.entries.firstOrNull { it.key == "৳" }
        ?: savedThisMonth.entries.firstOrNull()
    // Never show a fake ৳0 when there is nothing to measure — show "—".
    val heroAmount = heroEntry?.let { displayAmount(it.value, it.key) } ?: "—"
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.v4_total_saved_this_month),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = heroAmount,
                // Audit #3 L5: the hero number is displaySmall (36sp)
                // per Type.kt, not headlineMedium (28sp).
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            if (productsTracked == 0) {
                Text(
                    text = stringResource(R.string.v4_empty_home_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                text = "${formatCount(productsTracked)} ${stringResource(R.string.v4_products_tracked)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (bestDealProductName != null && bestDealPercent != null) {
                Text(
                    text = "${stringResource(R.string.v4_best_deal_ever)}: $bestDealProductName " +
                        "(-${MoneyFormatter.formatPercent(bestDealPercent)})",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun formatCount(n: Int): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).format(n)

/**
 * Feature 12: horizontally scrollable shop filter row. All is first; each
 * shop chip shows its count under the current search text. Tapping the
 * selected chip (or All) clears the filter — nothing navigates here.
 */
@Composable
private fun ShopFilterChips(
    chips: List<com.damdrop.app.data.ShopChip>,
    selectedKey: String?,
    onChipClick: (String?) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selectedKey == null,
            onClick = { onChipClick(null) },
            label = { Text(stringResource(R.string.v4_shop_all)) },
        )
        chips.forEach { chip ->
            val label = when {
                chip.key.contains("daraz") -> stringResource(R.string.v4_shop_daraz)
                chip.key.contains("startech") || chip.key.contains("star tech") ->
                    stringResource(R.string.v4_shop_startech)
                chip.key.contains("dazzle") -> stringResource(R.string.v4_shop_dazzle)
                else -> chip.label
            }
            FilterChip(
                selected = selectedKey == chip.key,
                onClick = { onChipClick(chip.key) },
                label = { Text("$label (${formatCount(chip.count)})") },
            )
        }
    }
}

@Composable
private fun TabChips(
    tab: HomeTab,
    trackingCount: Int,
    wishlistCount: Int,
    onTabChange: (HomeTab) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = tab == HomeTab.ALL,
            onClick = { onTabChange(HomeTab.ALL) },
            label = { Text(stringResource(R.string.alerts_filter_all)) },
        )
        FilterChip(
            selected = tab == HomeTab.TRACKING,
            onClick = { onTabChange(HomeTab.TRACKING) },
            label = { Text(stringResource(R.string.v4_tab_tracking, trackingCount)) },
        )
        FilterChip(
            selected = tab == HomeTab.WISHLIST,
            onClick = { onTabChange(HomeTab.WISHLIST) },
            label = { Text(stringResource(R.string.v4_tab_wishlist, wishlistCount)) },
        )
        FilterChip(
            selected = tab == HomeTab.BUY_LIST,
            onClick = { onTabChange(HomeTab.BUY_LIST) },
            label = { Text(stringResource(R.string.v4_buy_list)) },
        )
        FilterChip(
            selected = tab == HomeTab.BIGGEST_DROP,
            onClick = { onTabChange(HomeTab.BIGGEST_DROP) },
            label = { Text(stringResource(R.string.v4_biggest_drop_today)) },
        )
    }
}

@Composable
private fun BuyListSummaryCard(
    totals: Map<String, com.damdrop.app.data.BuyListTotal>,
    displayAmount: (Double, String) -> String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            SectionHeader(
                title = stringResource(R.string.v4_buy_list),
                actionLabel = stringResource(R.string.v4_see_all),
                onActionClick = onClick,
            )
            totals.forEach { (currency, total) ->
                Text(
                    text = "${stringResource(R.string.v4_total_now)}: ${displayAmount(total.now, currency)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${stringResource(R.string.v4_total_before)}: ${displayAmount(total.before, currency)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (total.saved > 0) {
                    Text(
                        text = "↓ ${displayAmount(total.saved, currency)}",
                        style = MaterialTheme.typography.bodyMedium,
                        // Audit #3 L4: text variant, not the fill — light
                        // `drop` as text is 2.99:1; dropText is 6.48:1.
                        color = MaterialTheme.damDropSemantic.dropText,
                        fontWeight = FontWeight.Bold,
                    )
                } else if (total.saved < 0) {
                    Text(
                        text = stringResource(R.string.v4_costs_more, displayAmount(-total.saved, currency)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.damDropSemantic.rise,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDeleteItem(
    row: ProductRow,
    displayCurrency: String,
    displayAmount: (Double, String) -> String,
    bangla: Boolean,
    onOpen: () -> Unit,
    onRequestDelete: () -> Unit,
    onCheckNow: () -> Unit,
    onReselectPrice: () -> Unit,
    onPauseToggle: (Boolean) -> Unit,
    onUnmute: () -> Unit,
    onShare: () -> Unit,
    onOverflow: () -> Unit,
) {
    val product = row.product
    // In-app language toggle changes the Activity config locale; honour it
    // for the snooze date so Bangla mode shows Bengali digits.
    val dateLocale = LocalContext.current.resources.configuration.locales[0]
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart || value == SwipeToDismissBoxValue.StartToEnd) {
                onRequestDelete(); false
            } else {
                true
            }
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    text = stringResource(R.string.delete),
                    color = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        },
    ) {
        val current = row.currentPrice
        val lowest = row.lowestSeen
        // Gold badge rule (AGENTS.md): ONLY when current <= recorded lowest.
        val isLowestEver = current != null && lowest != null && current <= lowest
        val dropBadge = row.changeSinceLastCheckPct
            ?.takeIf { it < 0 }
            ?.let { "-${MoneyFormatter.formatPercent(kotlin.math.abs(it))}" }
        val dealBand = when (product.dealBand) {
            "BEST" -> DealScoreBand.BEST
            "GOOD" -> DealScoreBand.GOOD
            "WAIT" -> DealScoreBand.WAIT
            "DONT_BUY" -> DealScoreBand.DONT_BUY
            else -> null
        }
        val dealBadge = if (product.dealScore != null && product.dealScore >= 0 && dealBand != null) {
            val label = when (dealBand) {
                DealScoreBand.BEST -> stringResource(R.string.v4_deal_best_short)
                DealScoreBand.GOOD -> stringResource(R.string.v4_deal_good)
                DealScoreBand.WAIT -> stringResource(R.string.v4_deal_wait_short)
                DealScoreBand.DONT_BUY -> stringResource(R.string.v4_deal_dont_buy_short)
            }
            "${product.dealScore} · $label"
        } else {
            null
        }
        val fakeBadge = when (product.fakeVerdict) {
            "CONFIRMED_FAKE" -> stringResource(R.string.v4_fake_discount_badge)
            "SUSPECTED" -> stringResource(R.string.v4_fake_discount_suspected)
            else -> null
        }
        ProductCard(
            name = product.name,
            shop = product.shopDomain,
            currentPriceText = current?.let { displayAmount(it, product.currency) } ?: "—",
            modifier = Modifier.padding(horizontal = 12.dp),
            oldPriceText = row.previousPrice?.let { displayAmount(it, product.currency) },
            dropBadgeText = dropBadge,
            subtitleText = lowest?.let {
                "${stringResource(R.string.lowest_seen)}: ${displayAmount(it, product.currency)}"
            },
            isLowestEver = isLowestEver,
            fakeDiscountBadgeText = fakeBadge,
            dealScoreBadgeText = dealBadge,
            dealScoreBand = dealBand,
            hasNote = !product.note.isNullOrBlank(),
            reminderText = product.reminderAt?.let { RelativeTime.format(it) },
            lastCheckedText = stringResource(
                R.string.v4_last_check_time,
                row.lastCheckedAt?.let { RelativeTime.format(it) }
                    ?: stringResource(R.string.last_checked_never),
            ),
            nextCheckText = row.nextCheckAt?.let {
                stringResource(R.string.v4_next_check, DateUtils.formatTime(it))
            },
            paused = product.paused,
            // Feature 13: caller-formatted line, Bengali digits via the locale.
            snoozeLine = product.snoozedUntil
                ?.takeIf { it > System.currentTimeMillis() }
                ?.let { stringResource(R.string.v4_snoozed_until, DateUtils.formatDate(it, dateLocale)) },
            onCheckNow = onCheckNow,
            onPauseToggle = onPauseToggle,
            onUnmute = onUnmute,
            onShareClick = onShare,
            onOverflowClick = onOverflow,
            onClick = onOpen,
        )
        if (product.lastCheckStatus == Constants.STATUS_FAILED) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.check_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onReselectPrice) { Text(stringResource(R.string.reselect_price)) }
            }
        }
        if (product.lastCheckStatus == Constants.STATUS_OUT_OF_STOCK) {
            Text(
                text = stringResource(R.string.status_out_of_stock),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun OverflowMenu(
    product: Product,
    onDismiss: () -> Unit,
    onToggleStatus: () -> Unit,
    onToggleBuyList: () -> Unit,
    onShare: () -> Unit,
    onReselect: () -> Unit,
    onDelete: () -> Unit,
) {
    // Anchored to the top bar area: the menu is shown from the screen's
    // overflow state, positioned by the DropdownMenu default placement.
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (product.status == Constants.STATUS_WISHLIST) {
                            stringResource(R.string.v4_track)
                        } else {
                            stringResource(R.string.v4_add_to_wishlist)
                        },
                    )
                },
                onClick = onToggleStatus,
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (product.isBuyList) {
                            stringResource(R.string.v4_remove_from_buy_list)
                        } else {
                            stringResource(R.string.v4_add_to_buy_list)
                        },
                    )
                },
                onClick = onToggleBuyList,
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.v4_share)) },
                onClick = onShare,
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.reselect_price)) },
                onClick = onReselect,
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete)) },
                onClick = onDelete,
            )
        }
    }
}
