package com.damdrop.app.ui.settings

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.damdrop.app.BuildConfig
import com.damdrop.app.Constants
import com.damdrop.app.R
import com.damdrop.app.data.ImportMode
import com.damdrop.app.ui.components.DamDropTopBar
import com.damdrop.app.ui.theme.isDarkNow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Settings (Phase C rewrite — replaces the v1 SettingsScreen).
 *
 * Language + dark-mode toggles (whole app, no restart for theme;
 * language applies via recreate, as in v1), defaults for new products,
 * sale calendar + reminders (feature 01), weekly summary toggle,
 * clipboard-link detection toggle (feature 04), battery exemption,
 * JSON backup export/import + CSV export (Phase B), feature screens,
 * about. Every option works; no dead buttons.
 *
 * The currency display toggle lives on Home (and per-screen in Stats /
 * Buy list) — there is no global display-currency Prefs key, so
 * Settings does not add one.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onThemeChanged: (String) -> Unit,
    onOpenStats: () -> Unit,
    onOpenWishlist: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenBuyList: () -> Unit,
    onOpenSaleEvents: () -> Unit,
    viewModel: SettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val state by viewModel.state.collectAsState()

    var ignoring by remember { mutableStateOf(isIgnoringBattery(context)) }

    // N8: re-read the exemption status when Settings comes back to the
    // foreground — the value read right after launching the system
    // dialog is always the pre-dialog one.
    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ignoring = isIgnoringBattery(context)
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }
    var pctText by remember { mutableStateOf(state.defaultThresholdPercent.toString()) }
    var amountText by remember { mutableStateOf(state.defaultThresholdAbsolute.toString()) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }

    fun message(text: String) { scope.launch { snackbar.showSnackbar(text) } }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(Constants.BACKUP_MIME),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = viewModel.exportJson(context)
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    ?: throw IllegalArgumentException("Cannot write file")
                message(context.getString(R.string.export_done))
            }.onFailure { message(context.getString(R.string.v4_export_failed)) }
        }
    }
    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val csv = viewModel.exportCsv(context)
                context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                    ?: throw IllegalArgumentException("Cannot write file")
                message(context.getString(R.string.export_done))
            }.onFailure { message(context.getString(R.string.v4_export_failed)) }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImport = uri
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            DamDropTopBar(
                title = stringResource(R.string.settings_title),
                showBack = true,
                onBackClick = onBack,
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Section(stringResource(R.string.settings_language)) {
                Choice(state.language == "system", stringResource(R.string.language_system)) {
                    viewModel.setLanguage("system"); (context as? Activity)?.recreate()
                }
                Choice(state.language == "en", stringResource(R.string.language_english)) {
                    viewModel.setLanguage("en"); (context as? Activity)?.recreate()
                }
                Choice(state.language == "bn", stringResource(R.string.language_bangla)) {
                    viewModel.setLanguage("bn"); (context as? Activity)?.recreate()
                }
            }

            Section(stringResource(R.string.settings_theme)) {
                Choice(state.theme == "system", stringResource(R.string.theme_system)) {
                    viewModel.setTheme("system"); onThemeChanged("system")
                }
                Choice(state.theme == "light", stringResource(R.string.theme_light)) {
                    viewModel.setTheme("light"); onThemeChanged("light")
                }
                Choice(state.theme == "dark", stringResource(R.string.theme_dark)) {
                    viewModel.setTheme("dark"); onThemeChanged("dark")
                }
                Choice(state.theme == "schedule", stringResource(R.string.theme_schedule)) {
                    viewModel.setTheme("schedule"); onThemeChanged("schedule")
                }
                if (state.theme == "schedule") {
                    var startDisplay by remember { mutableStateOf(formatScheduleTime(state.themeScheduleStart, context)) }
                    var endDisplay by remember { mutableStateOf(formatScheduleTime(state.themeScheduleEnd, context)) }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.theme_schedule_start),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val calendar = Calendar.getInstance()
                                calendar.set(Calendar.HOUR_OF_DAY, state.themeScheduleStart / 60)
                                calendar.set(Calendar.MINUTE, state.themeScheduleStart % 60)
                                TimePickerDialog(
                                    context,
                                    { _, hourOfDay, minute ->
                                        val newMinutes = hourOfDay * 60 + minute
                                        viewModel.setThemeScheduleStart(newMinutes)
                                        startDisplay = formatScheduleTime(newMinutes, context)
                                    },
                                    calendar.get(Calendar.HOUR_OF_DAY),
                                    calendar.get(Calendar.MINUTE),
                                    true,
                                ).show()
                            },
                        ) {
                            Text(startDisplay)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.theme_schedule_end),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val calendar = Calendar.getInstance()
                                calendar.set(Calendar.HOUR_OF_DAY, state.themeScheduleEnd / 60)
                                calendar.set(Calendar.MINUTE, state.themeScheduleEnd % 60)
                                TimePickerDialog(
                                    context,
                                    { _, hourOfDay, minute ->
                                        val newMinutes = hourOfDay * 60 + minute
                                        viewModel.setThemeScheduleEnd(newMinutes)
                                        endDisplay = formatScheduleTime(newMinutes, context)
                                    },
                                    calendar.get(Calendar.HOUR_OF_DAY),
                                    calendar.get(Calendar.MINUTE),
                                    true,
                                ).show()
                            },
                        ) {
                            Text(endDisplay)
                        }
                    }
                    val now = java.time.LocalDateTime.now(java.time.ZoneId.systemDefault())
                    val nowMinutes = now.hour * 60 + now.minute
                    val isDark = isDarkNow(nowMinutes, state.themeScheduleStart, state.themeScheduleEnd)
                    val boundary = if (isDark) state.themeScheduleEnd else state.themeScheduleStart
                    val boundaryText = formatScheduleTime(boundary, context)
                    val statusText = if (isDark) {
                        stringResource(R.string.theme_schedule_status_dark, boundaryText)
                    } else {
                        stringResource(R.string.theme_schedule_status_light, boundaryText)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Section(stringResource(R.string.settings_defaults)) {
                Text(stringResource(R.string.check_interval), style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth()) {
                    IntervalChoice(Constants.INTERVAL_15_MIN, stringResource(R.string.interval_15m), state.defaultInterval) {
                        viewModel.setDefaultInterval(it)
                    }
                    IntervalChoice(Constants.INTERVAL_1_HOUR, stringResource(R.string.interval_1h), state.defaultInterval) {
                        viewModel.setDefaultInterval(it)
                    }
                    IntervalChoice(Constants.INTERVAL_6_HOURS, stringResource(R.string.interval_6h), state.defaultInterval) {
                        viewModel.setDefaultInterval(it)
                    }
                }
                Text(stringResource(R.string.threshold), style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = pctText,
                        onValueChange = {
                            pctText = it
                            it.toDoubleOrNull()?.let { v -> viewModel.setDefaultThresholdPercent(v) }
                        },
                        label = { Text(stringResource(R.string.threshold_percent)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f), singleLine = true,
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = {
                            amountText = it
                            it.toDoubleOrNull()?.let { v -> viewModel.setDefaultThresholdAbsolute(v) }
                        },
                        label = { Text(stringResource(R.string.threshold_amount_plain)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f), singleLine = true,
                    )
                }
                ToggleRow(stringResource(R.string.v4_alerts), state.alertsEnabled) {
                    viewModel.setAlertsEnabled(it)
                }
            }

            Section(stringResource(R.string.v4_sale_calendar)) {
                val next = state.nextSale
                if (next != null) {
                    val (event, days) = next
                    Text(
                        if (days == 0) {
                            stringResource(R.string.v4_sale_live)
                        } else {
                            stringResource(R.string.v4_sale_in_days, event.name, days)
                        },
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.v4_sale_check_products, state.trackingCount),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    )
                }
                ToggleRow(stringResource(R.string.v4_sale_reminders), state.saleRemindersEnabled) {
                    viewModel.setSaleRemindersEnabled(it)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenSaleEvents, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.v4_see_all))
                }
            }

            Section(stringResource(R.string.v4_blocked_codes)) {
                if (state.blockedCodes.isEmpty()) {
                    Text(
                        stringResource(R.string.v4_no_blocked_codes),
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    // B5: the unblock UI lives here (SaleEventsScreen says so,
                    // and the field plan §2.14 step needs it). Unblocking
                    // makes the code visible in the coupons list again.
                    state.blockedCodes.forEach { blocked ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(blocked.code, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                                Text(blocked.shop, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(onClick = {
                                viewModel.unblockCouponCode(blocked.shop, blocked.code)
                                message(context.getString(R.string.v4_code_unblocked))
                            }) {
                                Text(stringResource(R.string.v4_unblock))
                            }
                        }
                    }
                }
            }

            Section(stringResource(R.string.v4_weekly_summary)) {
                ToggleRow(stringResource(R.string.v4_weekly_summary), state.weeklyDigestEnabled) {
                    viewModel.setWeeklyDigestEnabled(it)
                }
            }

            Section(stringResource(R.string.v4_clipboard_detect)) {
                ToggleRow(stringResource(R.string.v4_clipboard_detect), state.clipboardEnabled) {
                    viewModel.setClipboardEnabled(it)
                }
            }

            Section(stringResource(R.string.battery_title)) {
                Text(stringResource(R.string.battery_explanation), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (ignoring) stringResource(R.string.battery_status_not_optimized) else stringResource(R.string.battery_status_optimized),
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                if (!ignoring) {
                    Button(
                        onClick = {
                            requestExemption(context)
                            ignoring = isIgnoringBattery(context)
                            viewModel.setBatteryExemptionAsked(true)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.battery_request_button))
                    }
                    Spacer(Modifier.height(6.dp))
                }
                OutlinedButton(
                    onClick = { openBatterySettings(context); ignoring = isIgnoringBattery(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.battery_open_settings))
                }
            }

            Section(stringResource(R.string.settings_backup)) {
                Button(
                    onClick = {
                        val name = Constants.BACKUP_FILE_PREFIX + "-" +
                            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) + ".json"
                        exportJsonLauncher.launch(name)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.export_backup)) }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        val name = Constants.BACKUP_FILE_PREFIX + "-" +
                            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) + ".csv"
                        exportCsvLauncher.launch(name)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.v4_export_csv)) }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf(Constants.BACKUP_MIME, "application/*", "*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.import_backup))
                }
            }

            // Tools card (§5): shortcuts to other sections, not alert settings.
            Section(stringResource(R.string.v4_features)) {
                FeatureRow(stringResource(R.string.stats_title), onOpenStats)
                FeatureRow(stringResource(R.string.v4_coupons), onOpenSaleEvents)
                FeatureRow(stringResource(R.string.sale_title), onOpenSaleEvents)
            }

            Section(stringResource(R.string.about_title)) {
                Text(stringResource(R.string.app_name), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.about_text), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
            }
        }
    }

    pendingImport?.let { uri ->
        ImportModeDialog(
            onDismiss = { pendingImport = null },
            onChoose = { mode ->
                pendingImport = null
                scope.launch {
                    val result = viewModel.importBackup(context, uri, mode)
                    if (result != null) {
                        message(
                            context.getString(
                                R.string.import_done,
                                result.products, result.pricePoints, result.skippedDuplicates,
                            ),
                        )
                    } else {
                        message(context.getString(R.string.import_error))
                    }
                }
            },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun Choice(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun IntervalChoice(value: Int, label: String, current: Int, onClick: (Int) -> Unit) =
    FilterChip(selected = current == value, onClick = { onClick(value) }, label = { Text(label) })

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun FeatureRow(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label)
    }
}

@Composable
private fun ImportModeDialog(onDismiss: () -> Unit, onChoose: (ImportMode) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_mode_title)) },
        text = { Text(stringResource(R.string.import_mode_text)) },
        confirmButton = {
            Button(onClick = { onChoose(ImportMode.REPLACE) }) { Text(stringResource(R.string.import_replace)) }
        },
        dismissButton = {
            Row {
                OutlinedButton(onClick = { onChoose(ImportMode.MERGE) }) { Text(stringResource(R.string.import_merge)) }
                Spacer(Modifier.height(4.dp))
                androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

private fun isIgnoringBattery(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun requestExemption(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:" + context.packageName)
    }
    runCatching { context.startActivity(intent) }.onFailure { openBatterySettings(context) }
}

private fun openBatterySettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
}

/** Formats minutes-since-midnight as "HH:mm" with Bengali digits in Bangla mode. */
private fun formatScheduleTime(minutes: Int, context: Context): String {
    val locale = context.resources.configuration.locales[0]
    val hour = minutes / 60
    val minute = minutes % 60
    val text = "${"%02d".format(Locale.US, hour)}:${"%02d".format(Locale.US, minute)}"
    return if (locale.language == "bn") text.toBengaliDigits() else text
}

private fun String.toBengaliDigits(): String {
    val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
    return map { if (it in '0'..'9') bn[it - '0'] else it }.joinToString("")
}
