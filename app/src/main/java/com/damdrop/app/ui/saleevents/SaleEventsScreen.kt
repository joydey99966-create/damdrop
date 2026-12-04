package com.damdrop.app.ui.saleevents

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.damdrop.app.R
import com.damdrop.app.data.Coupon
import com.damdrop.app.data.SaleEvent
import com.damdrop.app.ui.components.EmptyState
import com.damdrop.app.ui.components.SectionHeader
import com.damdrop.app.ui.components.DamDropTopBar
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun isBangla(): Boolean = Locale.getDefault().language == "bn"

private fun String.toBengaliDigits(): String {
    if (!isBangla()) return this
    val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
    return map { if (it in '0'..'9') bn[it - '0'] else it }.joinToString("")
}

private fun formatFullDate(month: Int, day: Int, year: Int?): String {
    val cal = Calendar.getInstance()
    cal.set(Calendar.YEAR, year ?: 2026)
    cal.set(Calendar.MONTH, month - 1)
    cal.set(Calendar.DAY_OF_MONTH, day)
    val pattern = if (year == null) "d MMM" else "d MMM yyyy"
    return SimpleDateFormat(pattern, Locale.getDefault())
        .format(cal.time).toBengaliDigits()
}

private fun formatDayMonth(month: Int, day: Int): String {
    val cal = Calendar.getInstance()
    // Audit #2, N12: a lenient Calendar in a non-leap year rolls 29 Feb
    // to 1 Mar. Pin the year to a leap year (2024) — the year is never
    // shown here, only the day + month.
    cal.set(Calendar.YEAR, 2024)
    cal.set(Calendar.MONTH, month - 1)
    cal.set(Calendar.DAY_OF_MONTH, day)
    return SimpleDateFormat("d MMM", Locale.getDefault())
        .format(cal.time).toBengaliDigits()
}

private fun formatExpiry(expiry: LocalDate?): String {
    if (expiry == null) return ""
    return SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        .format(Date.from(expiry.atStartOfDay(ZoneId.systemDefault()).toInstant()))
        .toBengaliDigits()
}

/**
 * Sale calendar (feature 01) + coupons (feature 10) screen.
 *
 * Top: next-sale countdown card (hidden when no sale is within 7 days;
 * "Sale is live!" on the day itself). Then the events list (toggle per
 * event; custom events can be added / edited / deleted, built-ins only
 * disabled). Then coupons grouped by tracked shop, with tap-to-copy and
 * block-from-row; import via the Storage Access Framework picker.
 *
 * The "Blocked codes" list itself lives in Settings (wiring track) and
 * reads the same blocklist through this ViewModel.
 *
 * @param onBack navigate back.
 * @param onCouponsShopFilter open the coupons view filtered to a shop
 *   (optional; null = this screen already shows all coupons).
 *
 * ASSUMED shared-component signatures (verify against the theme pack):
 * - DamDropTopBar(title, showBack, onBackClick, ...) (theme pack ui/components)
 * - EmptyState(message: String, actionLabel: String? = null, onActionClick: (() -> Unit)? = null)
 *   (theme pack ui/components: one message line, no separate subtitle)
 * - SectionHeader(title: String)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaleEventsScreen(
    viewModel: SaleEventsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var showAddDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<SaleEvent?>(null) }
    // Audit #2, L7: "Remove all coupons" wipes the table AND deletes the
    // stored coupons.json with no undo — it needs a confirmation first.
    var showRemoveAllConfirm by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importCoupons(uri)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DamDropTopBar(title = stringResource(R.string.sale_title), showBack = true, onBackClick = onBack)

        if (state.loading) {
            Text(
                text = stringResource(R.string.screens_loading),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Countdown card: only when the next sale is within 7 days.
            val next = state.nextEvent
            val days = state.daysUntilNext
            if (next != null && days != null && days <= 7) {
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
                                text = if (days == 0) {
                                    stringResource(R.string.sale_live, next.name)
                                } else {
                                    stringResource(
                                        R.string.sale_countdown,
                                        next.name,
                                        days.toString().toBengaliDigits(),
                                    )
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.sale_countdown_hint),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.sale_events_header)) }

            items(state.events, key = { it.id }) { event ->
                EventRow(
                    event = event,
                    onToggle = { viewModel.toggleEvent(event) },
                    onEdit = { editTarget = event },
                    onDelete = { viewModel.deleteEvent(event) },
                )
            }

            item {
                Button(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = null)
                    Text(stringResource(R.string.sale_add_custom))
                }
            }

            item { SectionHeader(title = stringResource(R.string.coupon_title)) }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (state.coupons.isEmpty()) {
                            stringResource(R.string.coupon_available_none)
                        } else {
                            stringResource(
                                R.string.coupon_available_count,
                                state.coupons.size.toString().toBengaliDigits(),
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { importLauncher.launch(arrayOf("application/json")) }) {
                        Text(stringResource(R.string.coupon_import))
                    }
                }
            }

            if (state.importSummary.shown) {
                item {
                    // Audit #2, N6: the summary had no dismiss — it
                    // persisted indefinitely.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.coupon_import_summary,
                                state.importSummary.imported.toString().toBengaliDigits(),
                                state.importSummary.skipped.toString().toBengaliDigits(),
                                state.importSummary.expired.toString().toBengaliDigits(),
                                state.importSummary.blocked.toString().toBengaliDigits(),
                                state.importSummary.hiddenNoShop.toString().toBengaliDigits(),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { viewModel.clearImportSummary() }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.screens_dismiss),
                            )
                        }
                    }
                }
            }
            if (state.importError) {
                item {
                    Text(
                        text = stringResource(R.string.coupon_error_broken_file),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (!state.hasImportedFile && state.coupons.isEmpty()) {
                item {
                    EmptyState(
                        message = stringResource(R.string.coupon_empty_no_file),
                        subtitle = stringResource(R.string.coupon_empty_no_file_subtitle),
                        actionLabel = stringResource(R.string.coupon_import),
                        onActionClick = { importLauncher.launch(arrayOf("application/json")) },
                    )
                }
            } else if (state.coupons.isEmpty()) {
                item {
                    EmptyState(
                        message = stringResource(R.string.coupon_empty_no_match),
                        subtitle = stringResource(R.string.coupon_empty_no_match_subtitle),
                        actionLabel = stringResource(R.string.coupon_import),
                        onActionClick = { importLauncher.launch(arrayOf("application/json")) },
                    )
                }
            } else {
                val grouped = state.coupons.groupBy { it.shop }
                for ((shop, coupons) in grouped) {
                    item {
                        SectionHeader(title = shop)
                    }
                    items(coupons, key = { it.shop to it.code }) { coupon ->
                        CouponRow(
                            coupon = coupon,
                            onCopy = { copyToClipboard(context, coupon.code) },
                            onBlock = { viewModel.blockCoupon(coupon.shop, coupon.code) },
                            onOpenLink = coupon.link?.let { link -> { uriHandler.openUri(link) } },
                        )
                    }
                }
                item {
                    TextButton(
                        onClick = { showRemoveAllConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.coupon_remove_all))
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    // Audit #2, L7: confirm before wiping every coupon + the stored file.
    if (showRemoveAllConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveAllConfirm = false },
            title = {
                Text(
                    stringResource(
                        R.string.coupon_remove_all_title,
                        state.coupons.size.toString().toBengaliDigits(),
                    ),
                )
            },
            text = { Text(stringResource(R.string.coupon_remove_all_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showRemoveAllConfirm = false
                    viewModel.removeAllCoupons()
                }) {
                    Text(stringResource(R.string.coupon_remove_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveAllConfirm = false }) {
                    Text(stringResource(R.string.screens_cancel))
                }
            },
        )
    }

    if (showAddDialog) {
        EventEditDialog(
            event = null,
            onDismiss = { showAddDialog = false },
            onSave = { name, month, day, year, shop ->
                viewModel.addCustomEvent(name, month, day, year, shop)
                showAddDialog = false
            },
        )
    }
    val target = editTarget
    if (target != null) {
        EventEditDialog(
            event = target,
            onDismiss = { editTarget = null },
            onSave = { _, month, day, year, _ ->
                viewModel.editEventDate(target, month, day, year)
                editTarget = null
            },
        )
    }
}

private fun copyToClipboard(context: Context, code: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("coupon", code))
}

@Composable
private fun EventRow(
    event: SaleEvent,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    // Always show a full date with year so same-named events
                    // in different years (Eid 2026/2027) are distinguishable.
                    text = formatFullDate(event.month, event.day, event.year) +
                        (event.shop.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = event.enabled, onCheckedChange = { onToggle() })
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.screens_more_options),
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sale_edit)) },
                    leadingIcon = { Icon(imageVector = Icons.Filled.Edit, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onEdit()
                    },
                )
                if (!event.isBuiltIn) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.screens_delete)) },
                        leadingIcon = { Icon(imageVector = Icons.Filled.Delete, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CouponRow(
    coupon: Coupon,
    onCopy: () -> Unit,
    onBlock: () -> Unit,
    onOpenLink: (() -> Unit)?,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        onClick = onCopy,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = coupon.code,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f, fill = false),
                )
                IconButton(onClick = onCopy) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = stringResource(R.string.coupon_copy),
                    )
                }
                if (onOpenLink != null) {
                    IconButton(onClick = onOpenLink) {
                        Icon(
                            imageVector = Icons.Filled.OpenInBrowser,
                            contentDescription = stringResource(R.string.coupon_open_link),
                        )
                    }
                }
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.screens_more_options),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.coupon_block)) },
                        leadingIcon = { Icon(imageVector = Icons.Filled.Block, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onBlock()
                        },
                    )
                }
            }
            Text(text = coupon.title, style = MaterialTheme.typography.bodyMedium)
            coupon.discountText?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row {
                coupon.minSpend?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = stringResource(R.string.coupon_min_spend, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = if (coupon.expiry == null) {
                        stringResource(R.string.coupon_no_expiry)
                    } else {
                        val days = java.time.temporal.ChronoUnit.DAYS
                            .between(LocalDate.now(), coupon.expiry)
                        if (days in 0..7) {
                            stringResource(R.string.coupon_expires_in_days, days.toString().toBengaliDigits())
                        } else {
                            formatExpiry(coupon.expiry)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventEditDialog(
    event: SaleEvent?,
    onDismiss: () -> Unit,
    onSave: (name: String, month: Int, day: Int, year: Int?, shop: String) -> Unit,
) {
    var name by remember { mutableStateOf(event?.name ?: "") }
    var shop by remember { mutableStateOf(event?.shop ?: "") }
    var showDatePicker by remember { mutableStateOf(false) }
    val initialDate = remember {
        val cal = Calendar.getInstance()
        if (event != null) {
            cal.set(Calendar.MONTH, event.month - 1)
            cal.set(Calendar.DAY_OF_MONTH, event.day)
            event.year?.let { cal.set(Calendar.YEAR, it) }
        }
        cal.timeInMillis
    }
    var pickedDateMillis by remember { mutableStateOf(initialDate) }
    val pickedLabel = remember(pickedDateMillis) {
        SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(pickedDateMillis))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (event == null) stringResource(R.string.sale_add_custom)
                else stringResource(R.string.sale_edit),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (event == null) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.sale_custom_name)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = shop,
                        onValueChange = { shop = it },
                        label = { Text(stringResource(R.string.sale_custom_shop)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(onClick = { showDatePicker = true }) {
                    Text(pickedLabel.toBengaliDigits())
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = event != null || name.isNotBlank(),
                onClick = {
                    val cal = Calendar.getInstance()
                    cal.timeInMillis = pickedDateMillis
                    onSave(
                        name,
                        cal.get(Calendar.MONTH) + 1,
                        cal.get(Calendar.DAY_OF_MONTH),
                        // Audit #2, L8: the date picker lets the user pick
                        // a full date INCLUDING a year, but the old code
                        // threw it away for new events (event?.year is null
                        // for a new event, so every custom event became
                        // yearly). A new event — and any edit of a custom
                        // event — keeps the picked year: it is a one-off
                        // date. Built-ins keep their stored year (null =
                        // yearly, a year = that one-off year).
                        if (event == null || !event.isBuiltIn) cal.get(Calendar.YEAR) else event.year,
                        shop,
                    )
                },
            ) {
                Text(stringResource(R.string.screens_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.screens_cancel))
            }
        },
    )

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = pickedDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { pickedDateMillis = it }
                    showDatePicker = false
                }) {
                    Text(stringResource(R.string.screens_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.screens_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
