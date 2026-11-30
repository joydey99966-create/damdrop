package com.damdrop.app.ui.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.damdrop.app.Constants
import com.damdrop.app.R
import com.damdrop.app.data.CheckEvent
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.ui.add.formatAmount
import com.damdrop.app.ui.theme.TealPrimary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val RANGE_30D = 30L
private const val RANGE_90D = 90L
private const val RANGE_365D = 365L
private const val DAY_MS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDetailScreen(
    productId: Long,
    onBack: () -> Unit,
    onReselectPrice: (Long) -> Unit,
    viewModel: ProductDetailViewModel = viewModel(),
) {
    val stateFlow = remember(productId) { viewModel.stateFor(productId) }
    val state by stateFlow.collectAsState()
    val checking by viewModel.checking.collectAsState()
    val product = state.product
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var rangeDays by remember { mutableStateOf(RANGE_30D) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = { Text(product?.name ?: stringResource(R.string.detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.delete(productId, onBack) }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                    }
                },
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            item {
                if (product != null) {
                    val currency = product.currency
                    Text(stringResource(R.string.current_price), style = MaterialTheme.typography.labelMedium)
                    Text(
                        priceLabel(currency, product.currentPrice),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TealPrimary,
                        fontWeight = FontWeight.Bold,
                    )

                    // change since last check (green = cheaper)
                    val sorted = state.history.sortedBy { it.recordedAt }
                    if (sorted.size >= 2) {
                        val prev = sorted[sorted.size - 2].price
                        val cur = sorted[sorted.size - 1].price
                        val diff = cur - prev
                        val pct = if (prev != 0.0) diff / prev * 100.0 else 0.0
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.change_since_last_check), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.width(8.dp))
                            val good = diff < 0
                            val color = if (good) Color(0xFF2E7D32) else Color(0xFFC62828)
                            Icon(
                                if (good) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                                contentDescription = null, tint = color, modifier = Modifier.height(14.dp),
                            )
                            val sign = if (diff > 0) "+" else ""
                            Text("$sign${formatAmount(pct)}% ($sign${formatAmount(diff)} $currency)", color = color, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    when (product.lastCheckStatus) {
                        Constants.STATUS_FAILED -> StatusCard(stringResource(R.string.check_failed), MaterialTheme.colorScheme.error) {
                            OutlinedButton(onClick = { onReselectPrice(product.id) }) { Text(stringResource(R.string.reselect_price)) }
                        }
                        Constants.STATUS_OUT_OF_STOCK -> StatusCard(stringResource(R.string.status_out_of_stock), MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Spacer(Modifier.height(8.dp))
                    InfoRow(stringResource(R.string.shop), product.shopDomain)
                    InfoRow(stringResource(R.string.product_link), product.url)
                    InfoRow(stringResource(R.string.last_checked), product.lastCheckedAt?.let { RelativeTime.format(it) } ?: stringResource(R.string.last_checked_never))

                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Button(onClick = { viewModel.checkNow(product.id) }, enabled = !checking, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (checking) stringResource(R.string.checking) else stringResource(R.string.check_now))
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(product.url))) } },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.open_in_shop))
                        }
                    }
                }
            }

            // ---- 1-year chart / range / thin-data note ----
            item {
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.chart_title), style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        Text(stringResource(R.string.chart_thin_data), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // ---- summary cards (recomputed from history) ----
            item {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryCard(stringResource(R.string.summary_lowest), priceLabel(product?.currency.orEmpty(), state.stats.lowest?.price), state.stats.lowest?.at, Modifier.weight(1f))
                    SummaryCard(stringResource(R.string.summary_highest), priceLabel(product?.currency.orEmpty(), state.stats.highest?.price), state.stats.highest?.at, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                SummaryCard(stringResource(R.string.summary_average), priceLabel(product?.currency.orEmpty(), state.stats.average), null, Modifier.fillMaxWidth())
            }

            // ---- per-product settings ----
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

// ---------------- helpers ----------------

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
                val color = if (up) Color(0xFFC62828) else Color(0xFF2E7D32)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        contentDescription = null, tint = color,
                        modifier = Modifier.height(14.dp),
                    )
                    val sign = if (up) "+" else ""
                    Text(stringResource(R.string.history_row_change, "$sign${formatAmount(changePct)}%"), color = color, style = MaterialTheme.typography.bodySmall)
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
            Text(value, style = MaterialTheme.typography.titleMedium, color = TealPrimary)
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

private val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
