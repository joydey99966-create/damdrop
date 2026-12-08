package com.damdrop.app.ui.detail
import androidx.compose.material3.TextButton
import com.damdrop.app.ui.theme.damDropSemantic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.damdrop.app.Constants
import com.damdrop.app.R
import com.damdrop.app.data.CheckEvent
import com.damdrop.app.data.CrossShopMatcher
import com.damdrop.app.data.DealScoreCalculator
import com.damdrop.app.data.FakeDiscountVerdict
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.ui.components.DamDropBadge
import com.damdrop.app.ui.components.DamDropTopBar
import com.damdrop.app.ui.components.SectionHeader
import com.damdrop.app.ui.share.ChartImageSpec
import com.damdrop.app.util.DateUtils
import com.damdrop.app.util.MoneyFormatter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

private const val RANGE_7D = 7L
private const val RANGE_30D = 30L
private const val RANGE_90D = 90L
private const val RANGE_365D = 365L
private const val DAY_MS = 86_400_000L

/**
 * Product detail (Phase C rewrite — replaces ProductDetailScreen).
 *
 * Price hierarchy (current biggest, old struck through, % badge), deal
 * score + fake-discount verdict (recomputed live from history), 90-day
 * chart with 7 / 30 / 90 / 365 range selector, notes (max 500 chars) +
 * reminder presets (feature 06), cross-shop panel (feature 09,
 * on-device quick match + link to the full search), coupon panel
 * (feature 10, local JSON only — copy really copies), share deal card
 * (feature 02), pause switch synced with Home, per-product alert
 * settings, history list.
 *
 * No colour literals, no TealPrimary (removed by the theme pack) — all
 * colours from MaterialTheme.colorScheme / damDropSemantic. No gradients.
 */
@Composable
fun DetailScreen(
    productId: Long,
    onBack: () -> Unit,
    onReselectPrice: (Long) -> Unit,
    onOpenCrossShop: (Long) -> Unit,
    onOpenSaleEvents: () -> Unit,
    onAddProduct: () -> Unit,
    viewModel: DetailViewModel = viewModel(),
) {
    val stateFlow = remember(productId) { viewModel.stateFor(productId) }
    val state by stateFlow.collectAsState()
    val checking by viewModel.checking.collectAsState()
    val product = state.product
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var rangeDays by remember { mutableStateOf(RANGE_90D) }
    var chartSharing by remember { mutableStateOf(false) }
    var csvSharing by remember { mutableStateOf(false) }
    // The in-app language toggle changes the Activity config, not Locale.getDefault().
    val currentLocale = LocalContext.current.resources.configuration.locales[0]
    val bangla = currentLocale.language == "bn"

    LaunchedEffect(productId) { viewModel.loadCoupons(productId) }

    fun showMessage(text: String) { scope.launch { snackbarHost.showSnackbar(text) } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            DamDropTopBar(
                title = product?.name ?: stringResource(R.string.detail_title),
                showBack = true,
                onBackClick = onBack,
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            item {
                if (product != null) {
                    val currency = product.currency
                    Text(stringResource(R.string.current_price), style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            priceLabel(currency, product.currentPrice),
                            // Audit #3 L5: the detail current price is
                            // headlineLarge (32sp) per Type.kt, not
                            // headlineMedium (28sp).
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        val previous = state.history.sortedBy { it.recordedAt }.dropLast(1).lastOrNull()?.price
                            ?: product.originalShownPrice
                        if (previous != null && product.currentPrice != null && previous != product.currentPrice) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = priceLabel(currency, previous),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                textDecoration = TextDecoration.LineThrough,
                            )
                        }
                    }

                    // % badge + lowest-ever gold badge (rule: current <= lowest).
                    val sorted = state.history.sortedBy { it.recordedAt }
                    val semantic = MaterialTheme.damDropSemantic
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (sorted.size >= 2) {
                            val prev = sorted[sorted.size - 2].price
                            val cur = sorted[sorted.size - 1].price
                            val pct = if (prev != 0.0) (cur - prev) / prev * 100.0 else 0.0
                            if (pct != 0.0) {
                                val down = pct < 0
                                DamDropBadge(
                                    text = "${if (down) "-" else "+"}${MoneyFormatter.formatPercent(kotlin.math.abs(pct))}",
                                    // Audit #3 L2: rise-red badge fill must
                                    // be riseFill — white text on dark
                                    // `rise` (#E57373) is 2.99:1; on
                                    // riseFill (#C62828) it is 5.62:1.
                                    fill = if (down) semantic.drop else semantic.riseFill,
                                    darkText = down,
                                )
                            }
                        }
                        val lowest = state.lowestSeen
                        if (product.currentPrice != null && lowest != null && product.currentPrice <= lowest) {
                            DamDropBadge(
                                text = stringResource(R.string.summary_lowest),
                                fill = semantic.goldBadge,
                                darkText = true,
                            )
                        }
                    }

                    // change since last check (green = cheaper)
                    if (sorted.size >= 2) {
                        val prev = sorted[sorted.size - 2].price
                        val cur = sorted[sorted.size - 1].price
                        val diff = cur - prev
                        val pct = if (prev != 0.0) diff / prev * 100.0 else 0.0
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Text(stringResource(R.string.change_since_last_check), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.width(8.dp))
                            val good = diff < 0
                            // Audit #3 L4: text variant, not the fill —
                            // light `drop` as text is 2.99:1; dropText
                            // is 6.48:1. (`rise` is safe as text.)
                            val color = if (good) semantic.dropText else semantic.rise
                            Icon(
                                if (good) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                                contentDescription = null, tint = color, modifier = Modifier.height(14.dp),
                            )
                            val sign = if (diff > 0) "+" else ""
                            Text(
                                "$sign${formatAmount(pct)}% ($sign${formatAmount(diff)} $currency)",
                                color = color, style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    when (product.lastCheckStatus) {
                        Constants.STATUS_FAILED -> StatusCard(stringResource(R.string.check_failed), MaterialTheme.colorScheme.error) {
                            OutlinedButton(onClick = { onReselectPrice(product.id) }) {
                                Text(stringResource(R.string.reselect_price))
                            }
                        }
                        Constants.STATUS_OUT_OF_STOCK -> StatusCard(
                            stringResource(R.string.status_out_of_stock),
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    InfoRow(stringResource(R.string.shop), product.shopDomain)
                    InfoRow(stringResource(R.string.product_link), product.url)
                    InfoRow(
                        stringResource(R.string.last_checked),
                        product.lastCheckedAt?.let { RelativeTime.format(it) }
                            ?: stringResource(R.string.last_checked_never),
                    )
                    InfoRow(
                        stringResource(R.string.v4_tracking_started),
                        DateUtils.formatDate(product.createdAt),
                    )
                    product.priceAtAdd?.let {
                        Text(
                            stringResource(R.string.v4_price_at_add, priceLabel(currency, it)),
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { viewModel.checkNow(product.id) },
                            enabled = !checking && !product.paused,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (checking) stringResource(R.string.checking) else stringResource(R.string.check_now))
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(product.url)))
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.open_in_shop))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                viewModel.shareDealCard(context, product.id, bangla) { ok ->
                                    if (!ok) showMessage(context.getString(R.string.v4_share_failed))
                                }
                            },
                            enabled = product.currentPrice != null,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.v4_share_deal_card))
                        }
                        OutlinedButton(
                            onClick = { viewModel.delete(productId, onBack) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.delete))
                        }
                    }

                    // Pause switch (synced with Home via Room).
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.v4_check_paused),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Switch(
                            checked = !product.paused,
                            onCheckedChange = { checked -> viewModel.setPaused(product.id, !checked) },
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val next = if (product.status == Constants.STATUS_WISHLIST) {
                                    Constants.STATUS_TRACKING
                                } else {
                                    Constants.STATUS_WISHLIST
                                }
                                viewModel.setStatus(product.id, next)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                if (product.status == Constants.STATUS_WISHLIST) {
                                    stringResource(R.string.v4_track)
                                } else {
                                    stringResource(R.string.v4_add_to_wishlist)
                                },
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.setBuyList(product.id, !product.isBuyList) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                if (product.isBuyList) {
                                    stringResource(R.string.v4_remove_from_buy_list)
                                } else {
                                    stringResource(R.string.v4_add_to_buy_list)
                                },
                            )
                        }
                    }
                }
            }

            // ---- deal score + fake-discount verdict (live from history) ----
            item {
                Spacer(Modifier.height(20.dp))
                if (product != null) {
                    DealScoreCard(
                        product = product,
                        state = state,
                    )
                }
            }

            // ---- chart / range / thin-data note ----
            item {
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.chart_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    // Feature 15: the shared image is ALWAYS the 90-day chart,
                    // independent of the range selected above. No chart with
                    // fewer than 2 points in that window.
                    val last90 = state.history.filter {
                        it.recordedAt >= System.currentTimeMillis() - ChartImageSpec.WINDOW_DAYS * ChartImageSpec.DAY_MS
                    }
                    if (product != null && last90.size >= 2) {
                        OutlinedButton(
                            onClick = {
                                chartSharing = true
                                viewModel.shareChart(context, product.id, bangla) { ok ->
                                    chartSharing = false
                                    if (!ok) showMessage(context.getString(R.string.v4_share_failed))
                                }
                            },
                            enabled = !chartSharing,
                        ) {
                            if (chartSharing) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Icon(Icons.Filled.Share, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.v4_share_chart))
                        }
                        // Feature 22: export price history as CSV. Visible whenever the
                        // product has at least 1 price point; always exports the full
                        // history regardless of the selected chart range.
                        if (state.history.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    csvSharing = true
                                    viewModel.sharePriceHistoryCsv(context, product.id, bangla) { ok ->
                                        csvSharing = false
                                        if (!ok) showMessage(context.getString(R.string.v4_share_failed))
                                    }
                                },
                                enabled = !csvSharing,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.FileDownload, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.v4_export_price_history))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RangeChip(rangeDays, RANGE_7D, stringResource(R.string.v4_chart_range_7d)) { rangeDays = it }
                    RangeChip(rangeDays, RANGE_30D, stringResource(R.string.chart_range_30d)) { rangeDays = it }
                    RangeChip(rangeDays, RANGE_90D, stringResource(R.string.chart_range_3m)) { rangeDays = it }
                    RangeChip(rangeDays, RANGE_365D, stringResource(R.string.chart_range_1y)) { rangeDays = it }
                }

                val currency = product?.currency.orEmpty()
                if (state.stats.currencyChanged) {
                    Text(stringResource(R.string.chart_currency_warning), color = MaterialTheme.colorScheme.error)
                } else {
                    val cutoff = System.currentTimeMillis() - rangeDays * DAY_MS
                    val visible = state.history.filter { it.recordedAt >= cutoff }
                    if (visible.isNotEmpty()) {
                        PriceChart(
                            points = visible,
                            currency = currency,
                            currentPrice = product?.currentPrice,
                            stats = state.stats,
                            lowLabel = stringResource(R.string.chart_low_marker, priceLabel(currency, state.stats.lowest?.price)),
                            highLabel = stringResource(R.string.chart_high_marker, priceLabel(currency, state.stats.highest?.price)),
                            currentLabel = stringResource(R.string.chart_current, priceLabel(currency, product?.currentPrice)),
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                        )
                    } else {
                        Text(stringResource(R.string.chart_thin_data), style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.history.size < 3) {
                        Text(
                            stringResource(R.string.chart_thin_data),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ---- summary cards (recomputed from history) ----
            item {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryCard(
                        stringResource(R.string.summary_lowest),
                        priceLabel(product?.currency.orEmpty(), state.stats.lowest?.price),
                        state.stats.lowest?.at, Modifier.weight(1f),
                    )
                    SummaryCard(
                        stringResource(R.string.summary_highest),
                        priceLabel(product?.currency.orEmpty(), state.stats.highest?.price),
                        state.stats.highest?.at, Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                SummaryCard(
                    stringResource(R.string.summary_average),
                    priceLabel(product?.currency.orEmpty(), state.stats.average),
                    null, Modifier.fillMaxWidth(),
                )
            }

            // ---- notes + reminders (feature 06) ----
            item {
                Spacer(Modifier.height(20.dp))
                if (product != null) {
                    NotesCard(
                        product = product,
                        onSave = { note, reminderAt, pastError ->
                            if (reminderAt != null && reminderAt <= System.currentTimeMillis()) {
                                pastError()
                            } else {
                                viewModel.saveNote(product.id, note, reminderAt, context)
                                scope.launch {
                                    snackbarHost.showSnackbar(context.getString(R.string.saved))
                                }
                            }
                        },
                    )
                }
            }

            // ---- cross-shop panel (feature 09) ----
            item {
                Spacer(Modifier.height(20.dp))
                if (product != null) {
                    CrossShopPanel(
                        product = product,
                        matches = state.crossShopMatches,
                        searched = state.crossShopSearched,
                        onSearch = { viewModel.quickCrossShop(product.id) },
                        onOpenFullSearch = { onOpenCrossShop(product.id) },
                        onAddLink = onAddProduct,
                    )
                }
            }

            // ---- coupons panel (feature 10) ----
            item {
                Spacer(Modifier.height(20.dp))
                if (product != null) {
                    CouponPanel(
                        product = product,
                        coupons = state.coupons,
                        onCopy = { code ->
                            val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clip?.setPrimaryClip(ClipData.newPlainText("coupon", code))
                            showMessage(context.getString(R.string.v4_copied))
                        },
                        onBlock = { shop, code -> viewModel.blockCoupon(shop, code, product.id) },
                        onManage = onOpenSaleEvents,
                    )
                }
            }

            // ---- per-product alert settings ----
            item {
                Spacer(Modifier.height(20.dp))
                if (product != null) {
                    SettingsSection(
                        product = product,
                        currency = product.currency,
                        onSave = { drop, rise, targetOn, target, pct, amount, interval ->
                            viewModel.saveSettings(product.id, drop, rise, targetOn, target, pct, amount, interval) {
                                scope.launch { snackbarHost.showSnackbar(context.getString(R.string.saved)) }
                            }
                        },
                    )
                }
            }

            // ---- snooze alerts (feature 13) ----
            item {
                if (product != null) {
                    Spacer(Modifier.height(20.dp))
                    SnoozeSection(
                        snoozedUntil = product.snoozedUntil,
                        onSet = { days -> viewModel.setSnooze(product.id, days) },
                    )
                }
            }

            // ---- history list (price points + status rows) ----
            item {
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
            }

            items(historyItems(state.history, state.events)) { item ->
                when (item) {
                    is HistoryItem.Price -> HistoryPriceRow(item.point, item.changePct, product?.currency.orEmpty())
                    is HistoryItem.Status -> HistoryStatusRow(item.event)
                }
            }
        }
    }
}

// ---------------- snooze alerts (feature 13) ----------------

/**
 * Mute this product's price alerts for 7 / 30 days, or turn them back on.
 * Checks/history/chart keep running - only notifications are suppressed.
 * The date line uses the device locale, so Bangla mode shows Bengali digits.
 */
@Composable
private fun SnoozeSection(
    snoozedUntil: Long?,
    onSet: (Int?) -> Unit,
) {
    // Use the Activity's configured locale, not Locale.getDefault(): the
    // in-app language toggle changes resources via createConfigurationContext.
    val locale = LocalContext.current.resources.configuration.locales[0]
    val remaining = snoozedUntil?.minus(System.currentTimeMillis())
    // The exact start day is not stored, so infer the visible selection from
    // the remaining time. This only drives highlight, never the stored value.
    val activeDays = when {
        remaining == null || remaining <= 0L -> null
        remaining <= 7L * DAY_MS -> 7
        else -> 30
    }
    val active = activeDays != null
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            SectionHeader(title = stringResource(R.string.v4_snooze_alerts_title))
            if (active) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.v4_snoozed_until, DateUtils.formatDate(snoozedUntil!!, locale)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.v4_snooze_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeDays == 7,
                    onClick = { onSet(7) },
                    label = { Text(stringResource(R.string.v4_snooze_7d)) },
                )
                FilterChip(
                    selected = activeDays == 30,
                    onClick = { onSet(30) },
                    label = { Text(stringResource(R.string.v4_snooze_30d)) },
                )
                FilterChip(
                    selected = !active,
                    onClick = { onSet(null) },
                    label = { Text(stringResource(R.string.v4_snooze_off)) },
                )
            }
            if (active) {
                TextButton(onClick = { onSet(null) }) {
                    Text(stringResource(R.string.v4_unmute))
                }
            }
        }
    }
}

// ---------------- deal score + fake discount ----------------

@Composable
private fun DealScoreCard(product: Product, state: DetailUiState) {
    val deal = state.dealScore
    val fake = state.fakeDiscount
    val semantic = MaterialTheme.damDropSemantic
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (deal == null || fake == null) {
                Text(stringResource(R.string.v4_deal_not_enough), style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            if (deal.band == DealScoreCalculator.Band.NO_DATA) {
                Text(stringResource(R.string.v4_deal_not_enough), style = MaterialTheme.typography.bodyMedium)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${deal.score}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (deal.band) {
                            DealScoreCalculator.Band.BEST -> stringResource(R.string.v4_deal_best)
                            DealScoreCalculator.Band.GOOD -> stringResource(R.string.v4_deal_good)
                            DealScoreCalculator.Band.WAIT -> stringResource(R.string.v4_deal_wait)
                            DealScoreCalculator.Band.DONT_BUY -> stringResource(R.string.v4_deal_dont_buy)
                            DealScoreCalculator.Band.NO_DATA -> ""
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            when (fake.verdict) {
                FakeDiscountVerdict.CONFIRMED_FAKE -> {
                    Text(
                        stringResource(R.string.v4_fake_discount_detected),
                        color = semantic.rise, style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    fake.baseline?.let {
                        Text(stringResource(R.string.v4_normal_price, priceLabel(product.currency, it)))
                    }
                    fake.peak7?.let {
                        Text(stringResource(R.string.v4_raised_to, priceLabel(product.currency, it)))
                    }
                    product.currentPrice?.let {
                        Text(stringResource(R.string.v4_now_price, priceLabel(product.currency, it)))
                    }
                    fake.realDiscountPercent?.let {
                        Text(stringResource(R.string.v4_real_discount, MoneyFormatter.formatPercent(it)))
                    }
                }
                FakeDiscountVerdict.SUSPECTED -> {
                    Text(
                        stringResource(R.string.v4_fake_discount_suspected),
                        // Audit #3 L4 (extra site, same rule — found by
                        // grep, not listed in the audit): light `target`
                        // as text is 1.79:1; targetText is 6.44:1.
                        color = semantic.targetText, style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    fake.baseline?.let {
                        Text(stringResource(R.string.v4_normal_price, priceLabel(product.currency, it)))
                    }
                    fake.peak7?.let {
                        Text(stringResource(R.string.v4_raised_to, priceLabel(product.currency, it)))
                    }
                    product.currentPrice?.let {
                        Text(stringResource(R.string.v4_now_price, priceLabel(product.currency, it)))
                    }
                    fake.realDiscountPercent?.let {
                        Text(stringResource(R.string.v4_real_discount, MoneyFormatter.formatPercent(it)))
                    }
                }
                FakeDiscountVerdict.NONE -> {
                    fake.realDiscountPercent?.let {
                        Text(stringResource(R.string.v4_real_discount, MoneyFormatter.formatPercent(it)))
                    }
                }
                FakeDiscountVerdict.NOT_ENOUGH_DATA -> {
                    Text(
                        stringResource(R.string.v4_fake_discount_not_enough),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (fake.unverifiedOriginal && product.originalShownPrice != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(
                        R.string.v4_unverified_original,
                        priceLabel(product.currency, product.originalShownPrice),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------- notes + reminders ----------------

@Composable
private fun NotesCard(product: Product, onSave: (String, Long?, () -> Unit) -> Unit) {
    var note by remember(product.id) { mutableStateOf(product.note.orEmpty()) }
    var reminderAt by remember(product.id) { mutableStateOf(product.reminderAt) }
    // Which preset chip is selected. A stored reminder time is shown as
    // text below; it is not mapped back to a preset (times drift).
    var selectedPreset by remember(product.id) { mutableStateOf<ReminderPreset?>(null) }
    var pastError by remember { mutableStateOf(false) }

    fun togglePreset(preset: ReminderPreset) {
        if (selectedPreset == preset) {
            selectedPreset = null
            reminderAt = null
        } else {
            selectedPreset = preset
            reminderAt = preset.atMillis()
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.v4_note), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(MAX_NOTE_CHARS) },
                label = { Text(stringResource(R.string.v4_add_note)) },
                modifier = Modifier.fillMaxWidth(),
                supportingText = {
                    Text(
                        stringResource(
                            R.string.v4_note_counter,
                            note.length.toString(),
                            MAX_NOTE_CHARS.toString(),
                        ),
                    )
                },
            )
            Text(stringResource(R.string.v4_remind_me), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ReminderChip(
                    label = stringResource(R.string.v4_reminder_1h),
                    selected = selectedPreset == ReminderPreset.ONE_HOUR,
                    onClick = { togglePreset(ReminderPreset.ONE_HOUR) },
                )
                ReminderChip(
                    label = stringResource(R.string.v4_reminder_tomorrow),
                    selected = selectedPreset == ReminderPreset.TOMORROW_9AM,
                    onClick = { togglePreset(ReminderPreset.TOMORROW_9AM) },
                )
                ReminderChip(
                    label = stringResource(R.string.v4_reminder_3d),
                    selected = selectedPreset == ReminderPreset.THREE_DAYS,
                    onClick = { togglePreset(ReminderPreset.THREE_DAYS) },
                )
                ReminderChip(
                    label = stringResource(R.string.v4_reminder_1w),
                    selected = selectedPreset == ReminderPreset.ONE_WEEK,
                    onClick = { togglePreset(ReminderPreset.ONE_WEEK) },
                )
            }
            if (pastError) {
                Text(
                    stringResource(R.string.v4_past_time_error),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (reminderAt != null) {
                Text(
                    "${stringResource(R.string.v4_remind_me)}: ${DateUtils.formatDateTime(reminderAt!!)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    pastError = false
                    onSave(note, reminderAt) { pastError = true }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.save))
            }
        }
    }
}

private enum class ReminderPreset {
    ONE_HOUR,
    TOMORROW_9AM,
    THREE_DAYS,
    ONE_WEEK,
    ;

    /** Absolute fire time for this preset, computed at tap time. */
    fun atMillis(): Long {
        val now = System.currentTimeMillis()
        return when (this) {
            ONE_HOUR -> now + 3_600_000L
            TOMORROW_9AM -> {
                val zone = ZoneId.systemDefault()
                val tomorrowNine = ZonedDateTime.now(zone).plusDays(1)
                    .withHour(9).withMinute(0).withSecond(0).withNano(0)
                tomorrowNine.toInstant().toEpochMilli()
            }
            THREE_DAYS -> now + 3L * DAY_MS
            ONE_WEEK -> now + 7L * DAY_MS
        }
    }
}

@Composable
private fun ReminderChip(label: String, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })

// ---------------- cross-shop panel ----------------

@Composable
private fun CrossShopPanel(
    product: Product,
    matches: List<CrossShopMatcher.Candidate>,
    searched: Boolean,
    onSearch: () -> Unit,
    onOpenFullSearch: () -> Unit,
    onAddLink: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            SectionHeader(title = stringResource(R.string.v4_search_other_shops))
            Spacer(Modifier.height(8.dp))
            product.lastCrossShopSearchAt?.let {
                Text(
                    stringResource(R.string.v4_last_searched, RelativeTime.format(it)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (searched && matches.isEmpty()) {
                Text(
                    stringResource(R.string.v4_no_confident_match),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            matches.forEach { candidate ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(candidate.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "${candidate.shop} · ${MoneyFormatter.format(candidate.price, candidate.currency)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    DamDropBadge(
                        text = if (candidate.confidence == CrossShopMatcher.Confidence.STRONG) {
                            stringResource(R.string.v4_confident_match)
                        } else {
                            stringResource(R.string.v4_possible_match)
                        },
                        fill = if (candidate.confidence == CrossShopMatcher.Confidence.STRONG) {
                            MaterialTheme.damDropSemantic.drop
                        } else {
                            MaterialTheme.damDropSemantic.target
                        },
                        darkText = true,
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { runCatching { uriHandler.openUri(candidate.url) } }) {
                        Text(stringResource(R.string.v4_link_action))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSearch, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.v4_search_other_shops))
                }
                OutlinedButton(onClick = onOpenFullSearch, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.v4_see_all))
                }
            }
            TextButton(onClick = onAddLink) { Text(stringResource(R.string.v4_add_link_manually)) }
        }
    }
}

// ---------------- coupons panel ----------------

@Composable
private fun CouponPanel(
    product: Product,
    coupons: List<com.damdrop.app.data.Coupon>,
    onCopy: (String) -> Unit,
    onBlock: (String, String) -> Unit,
    onManage: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            SectionHeader(
                title = stringResource(R.string.v4_coupons),
                actionLabel = stringResource(R.string.v4_import),
                onActionClick = onManage,
            )
            Spacer(Modifier.height(8.dp))
            if (coupons.isEmpty()) {
                Text(
                    stringResource(R.string.v4_no_coupons_for_tracked_shops),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.v4_coupon_file_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            coupons.forEach { coupon ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(coupon.code, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        coupon.discountText?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            text = coupon.expiry?.let { expiry ->
                                val days = ChronoUnit.DAYS.between(LocalDate.now(), expiry)
                                if (days < 0) {
                                    stringResource(R.string.v4_no_expiry)
                                } else {
                                    stringResource(R.string.v4_ends_in_days, days.toInt())
                                }
                            } ?: stringResource(R.string.v4_no_expiry),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { onCopy(coupon.code) }) {
                        Text(stringResource(R.string.v4_copy))
                    }
                    TextButton(onClick = { onBlock(coupon.shop, coupon.code) }) {
                        Text(stringResource(R.string.v4_dont_show_again))
                    }
                }
            }
        }
    }
}

// ---------------- helpers (adapted from v1, TealPrimary removed) ----------------

private sealed class HistoryItem {
    data class Price(val point: PricePoint, val changePct: Double?) : HistoryItem()
    data class Status(val event: CheckEvent) : HistoryItem()
}

private fun historyItems(points: List<PricePoint>, events: List<CheckEvent>): List<HistoryItem> {
    val asc = points.sortedBy { it.recordedAt }
    val pctByTime = asc.mapIndexed { i, p ->
        val pct = if (i > 0 && asc[i - 1].price != 0.0) ((p.price - asc[i - 1].price) / asc[i - 1].price) * 100.0 else null
        p.recordedAt to pct
    }.toMap()
    val priceItems = asc.map { HistoryItem.Price(it, pctByTime[it.recordedAt]) }
    val statusItems = events.map { HistoryItem.Status(it) }
    return (priceItems + statusItems).sortedByDescending {
        when (it) {
            is HistoryItem.Price -> it.point.recordedAt
            is HistoryItem.Status -> it.event.recordedAt
        }
    }
}

@Composable
private fun HistoryPriceRow(point: PricePoint, changePct: Double?, currency: String) {
    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(priceLabel(point.currency.ifEmpty { currency }, point.price), style = MaterialTheme.typography.titleMedium)
                Text(dateFmt.format(Date(point.recordedAt)), style = MaterialTheme.typography.bodySmall)
            }
            if (changePct != null && changePct != 0.0) {
                val up = changePct > 0
                val semantic = MaterialTheme.damDropSemantic
                // Audit #3 L4 (extra site, same rule — found by grep, not
                // listed in the audit): the % text is bodySmall on the
                // card surface; light `drop` as text is 2.99:1, dropText
                // is 7.09:1 on surface. (The arrow icon shares the tint.)
                val color = if (up) semantic.rise else semantic.dropText
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        contentDescription = null, tint = color,
                        modifier = Modifier.height(14.dp),
                    )
                    val sign = if (up) "+" else ""
                    Text(
                        stringResource(R.string.history_row_change, "$sign${formatAmount(changePct)}%"),
                        color = color, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryStatusRow(event: CheckEvent) {
    val text = when (event.type) {
        Constants.STATUS_OUT_OF_STOCK -> stringResource(R.string.history_status_out_of_stock)
        else -> stringResource(R.string.history_status_failed)
    }
    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(dateFmt.format(Date(event.recordedAt)), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RangeChip(current: Long, value: Long, label: String, onClick: (Long) -> Unit) {
    FilterChip(selected = current == value, onClick = { onClick(value) }, label = { Text(label) })
}

@Composable
private fun SummaryCard(label: String, value: String, at: Long?, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (at != null) Text(stringResource(R.string.summary_on, dateFmt.format(Date(at))), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SettingsSection(
    product: Product,
    currency: String,
    onSave: (Boolean, Boolean, Boolean, Double?, Double, Double, Int) -> Unit,
) {
    var drop by remember(product.id) { mutableStateOf(product.alertDropEnabled) }
    var rise by remember(product.id) { mutableStateOf(product.alertRiseEnabled) }
    var targetOn by remember(product.id) { mutableStateOf(product.alertTargetEnabled) }
    var targetText by remember(product.id) { mutableStateOf(product.targetPrice?.let { formatAmount(it) }.orEmpty()) }
    var pctText by remember(product.id) { mutableStateOf(formatAmount(product.thresholdPercent)) }
    var amountText by remember(product.id) { mutableStateOf(formatAmount(product.thresholdAbsolute)) }
    var interval by remember(product.id) { mutableStateOf(product.intervalMinutes) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.alert_settings_title), style = MaterialTheme.typography.titleMedium)
            ToggleRow(stringResource(R.string.drop_alert), drop) { drop = it; onSave(drop, rise, targetOn, targetText.toDoubleOrNull(), pctText.toDoubleOrNull() ?: 3.0, amountText.toDoubleOrNull() ?: 50.0, interval) }
            ToggleRow(stringResource(R.string.rise_alert), rise) { rise = it; onSave(drop, rise, targetOn, targetText.toDoubleOrNull(), pctText.toDoubleOrNull() ?: 3.0, amountText.toDoubleOrNull() ?: 50.0, interval) }
            ToggleRow(stringResource(R.string.target_alert), targetOn) { targetOn = it; onSave(drop, rise, targetOn, targetText.toDoubleOrNull(), pctText.toDoubleOrNull() ?: 3.0, amountText.toDoubleOrNull() ?: 50.0, interval) }
            OutlinedTextField(
                value = targetText, onValueChange = { targetText = it },
                label = { Text(stringResource(R.string.target_price)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Text(stringResource(R.string.threshold), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = pctText, onValueChange = { pctText = it },
                    label = { Text(stringResource(R.string.threshold_percent)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f), singleLine = true,
                )
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = amountText, onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.threshold_amount, currency)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f), singleLine = true,
                )
            }
            Text(stringResource(R.string.check_interval), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IntervalChip(Constants.INTERVAL_15_MIN, stringResource(R.string.interval_15m), interval) {
                    interval = it; onSave(drop, rise, targetOn, targetText.toDoubleOrNull(), pctText.toDoubleOrNull() ?: 3.0, amountText.toDoubleOrNull() ?: 50.0, interval)
                }
                IntervalChip(Constants.INTERVAL_1_HOUR, stringResource(R.string.interval_1h), interval) {
                    interval = it; onSave(drop, rise, targetOn, targetText.toDoubleOrNull(), pctText.toDoubleOrNull() ?: 3.0, amountText.toDoubleOrNull() ?: 50.0, interval)
                }
                IntervalChip(Constants.INTERVAL_6_HOURS, stringResource(R.string.interval_6h), interval) {
                    interval = it; onSave(drop, rise, targetOn, targetText.toDoubleOrNull(), pctText.toDoubleOrNull() ?: 3.0, amountText.toDoubleOrNull() ?: 50.0, interval)
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onSave(drop, rise, targetOn, targetText.toDoubleOrNull(), pctText.toDoubleOrNull() ?: 3.0, amountText.toDoubleOrNull() ?: 50.0, interval) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun IntervalChip(value: Int, label: String, current: Int, onClick: (Int) -> Unit) =
    FilterChip(selected = current == value, onClick = { onClick(value) }, label = { Text(label) })

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun StatusCard(message: String, color: Color, extra: (@Composable () -> Unit)? = null) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp)) {
            Text(message, color = color, style = MaterialTheme.typography.bodyMedium)
            if (extra != null) { Spacer(Modifier.height(8.dp)); extra() }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(Modifier.padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { stringResource(R.string.not_available) }, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun priceLabel(currency: String, amount: Double?): String =
    if (amount == null) "—" else (currency + formatAmount(amount)).trim()

internal fun formatAmount(amount: Double): String {
    val rounded = Math.round(amount * 100.0) / 100.0
    return if (rounded == Math.floor(rounded) && !rounded.isInfinite()) {
        rounded.toLong().toString()
    } else {
        rounded.toString()
    }
}

private val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
