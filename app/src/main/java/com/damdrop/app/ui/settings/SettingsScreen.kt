package com.damdrop.app.ui.settings

import android.app.Activity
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.damdrop.app.BuildConfig
import com.damdrop.app.Constants
import com.damdrop.app.Prefs
import com.damdrop.app.R
import com.damdrop.app.data.BackupRepository
import com.damdrop.app.data.ImportMode
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Complete Phase-4 Settings. Every option works; no dead buttons. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onThemeChanged: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var ignoring by remember { mutableStateOf(isIgnoringBattery(context)) }
    var language by remember { mutableStateOf(Prefs.language(context)) }
    var theme by remember { mutableStateOf(Prefs.theme(context)) }
    var interval by remember { mutableStateOf(Prefs.defaultInterval(context)) }
    var pctText by remember { mutableStateOf(Prefs.defaultThresholdPercent(context).toString()) }
    var amountText by remember { mutableStateOf(Prefs.defaultThresholdAbsolute(context).toString()) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }

    fun message(text: String) { scope.launch { snackbar.showSnackbar(text) } }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Constants.BACKUP_MIME)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = BackupRepository.exportJson(context)
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    ?: throw IllegalArgumentException("Cannot write file")
                message(context.getString(R.string.export_done))
            }.onFailure { message(context.getString(R.string.import_error)) }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImport = uri
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Section(stringResource(R.string.settings_language)) {
                Choice(language == "system", stringResource(R.string.language_system)) {
                    language = "system"; Prefs.setLanguage(context, "system"); (context as? Activity)?.recreate()
                }
                Choice(language == "en", stringResource(R.string.language_english)) {
                    language = "en"; Prefs.setLanguage(context, "en"); (context as? Activity)?.recreate()
                }
                Choice(language == "bn", stringResource(R.string.language_bangla)) {
                    language = "bn"; Prefs.setLanguage(context, "bn"); (context as? Activity)?.recreate()
                }
            }

            Section(stringResource(R.string.settings_theme)) {
                Choice(theme == "system", stringResource(R.string.theme_system)) { theme = "system"; Prefs.setTheme(context, "system"); onThemeChanged("system") }
                Choice(theme == "light", stringResource(R.string.theme_light)) { theme = "light"; Prefs.setTheme(context, "light"); onThemeChanged("light") }
                Choice(theme == "dark", stringResource(R.string.theme_dark)) { theme = "dark"; Prefs.setTheme(context, "dark"); onThemeChanged("dark") }
            }

            Section(stringResource(R.string.settings_defaults)) {
                Text(stringResource(R.string.check_interval), style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth()) {
                    IntervalChoice(Constants.INTERVAL_15_MIN, stringResource(R.string.interval_15m), interval) { interval = it; Prefs.setDefaultInterval(context, it) }
                    IntervalChoice(Constants.INTERVAL_1_HOUR, stringResource(R.string.interval_1h), interval) { interval = it; Prefs.setDefaultInterval(context, it) }
                    IntervalChoice(Constants.INTERVAL_6_HOURS, stringResource(R.string.interval_6h), interval) { interval = it; Prefs.setDefaultInterval(context, it) }
                }
                Text(stringResource(R.string.threshold), style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = pctText, onValueChange = { pctText = it; pctText.toDoubleOrNull()?.let { v -> Prefs.setDefaultThresholdPercent(context, v) } },
                        label = { Text(stringResource(R.string.threshold_percent)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f), singleLine = true,
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = amountText, onValueChange = { amountText = it; amountText.toDoubleOrNull()?.let { v -> Prefs.setDefaultThresholdAbsolute(context, v) } },
                        label = { Text(stringResource(R.string.threshold_amount_plain)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f), singleLine = true,
                    )
                }
            }

            Section(stringResource(R.string.battery_title)) {
                Text(stringResource(R.string.battery_explanation), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (ignoring) stringResource(R.string.battery_status_not_optimized) else stringResource(R.string.battery_status_optimized),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                if (!ignoring) {
                    Button(onClick = { requestExemption(context); ignoring = isIgnoringBattery(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.battery_request_button))
                    }
                    Spacer(Modifier.height(6.dp))
                }
                OutlinedButton(onClick = { openBatterySettings(context); ignoring = isIgnoringBattery(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.battery_open_settings))
                }
            }

            Section(stringResource(R.string.settings_backup)) {
                Button(
                    onClick = {
                        val name = Constants.BACKUP_FILE_PREFIX + "-" + SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) + ".json"
                        exportLauncher.launch(name)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.export_backup)) }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { importLauncher.launch(arrayOf(Constants.BACKUP_MIME, "application/*", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.import_backup))
                }
            }

            Section(stringResource(R.string.about_title)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.about_text), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    pendingImport?.let { uri ->
        ImportModeDialog(
            onDismiss = { pendingImport = null },
            onChoose = { mode ->
                pendingImport = null
                scope.launch {
                    runCatching { BackupRepository.import(context, uri, mode) }
                        .onSuccess { r -> message(context.getString(R.string.import_done, r.products, r.pricePoints, r.skippedDuplicates)) }
                        .onFailure { message(context.getString(R.string.import_error)) }
                }
            },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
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
private fun ImportModeDialog(onDismiss: () -> Unit, onChoose: (ImportMode) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_mode_title)) },
        text = { Text(stringResource(R.string.import_mode_text)) },
        confirmButton = { Button(onClick = { onChoose(ImportMode.REPLACE) }) { Text(stringResource(R.string.import_replace)) } },
        dismissButton = {
            Row {
                OutlinedButton(onClick = { onChoose(ImportMode.MERGE) }) { Text(stringResource(R.string.import_merge)) }
                Spacer(Modifier.height(4.dp))
                TextButtonCompat(onDismiss)
            }
        },
    )
}

@Composable
private fun TextButtonCompat(onDismiss: () -> Unit) =
    androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }

private fun isIgnoringBattery(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun requestExemption(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:" + context.packageName) }
    runCatching { context.startActivity(intent) }.onFailure { openBatterySettings(context) }
}

private fun openBatterySettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
}
