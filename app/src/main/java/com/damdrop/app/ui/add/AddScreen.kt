package com.damdrop.app.ui.add

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.damdrop.app.R
import com.damdrop.app.data.Product
import com.damdrop.app.ui.components.DamDropTopBar
import com.damdrop.app.util.MoneyFormatter
import com.damdrop.app.web.PriceExtractor
import com.damdrop.app.web.TAP_TO_SELECT_JS

/**
 * Add product (Phase C rewrite — replaces AddProductScreen).
 *
 * Paste link → auto-detect (PriceExtractor) → confirm bar with Save →
 * manual tap fallback. A manual tap always overrides an auto-detection.
 * HIGH/MEDIUM detection shows the confirm bar; LOW / nothing found shows
 * the tap instruction ("দামের ওপর ট্যাপ করুন") and the tap flow works
 * exactly as in v1. Never saves a price the user did not confirm.
 *
 * Share-to-add: MainActivity passes the shared URL as [initialUrl];
 * it is opened immediately. Re-select passes [reselectProductId].
 */
@Composable
fun AddScreen(
    onCancel: () -> Unit,
    onProductSaved: (Long) -> Unit,
    onScanBarcode: () -> Unit = {},
    initialUrl: String? = null,
    reselectProductId: Long? = null,
    onOpenDuplicateProduct: (Long) -> Unit = {},
    viewModel: AddViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(initialUrl) {
        if (initialUrl != null) viewModel.openWithUrl(initialUrl)
    }
    LaunchedEffect(reselectProductId) {
        if (reselectProductId != null) viewModel.openReselectForProduct(reselectProductId)
    }

    Scaffold(
        topBar = {
            DamDropTopBar(
                title = stringResource(R.string.add_product_title),
                showBack = true,
                onBackClick = onCancel,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.urlToLoad == null) {
                // ---- Step 1: paste link (top of screen, no empty gap) ----
                Column(
                    Modifier.fillMaxSize().padding(16.dp),
                ) {
                    OutlinedTextField(
                        value = state.link,
                        onValueChange = viewModel::onLinkChange,
                        label = { Text(stringResource(R.string.paste_link_hint)) },
                        singleLine = true,
                        isError = state.pageState == PageState.Error,
                        supportingText = {
                            if (state.pageState == PageState.Error) Text(stringResource(R.string.invalid_link))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.v4_add_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = false, onClick = {}, label = { Text("Daraz") })
                        FilterChip(selected = false, onClick = {}, label = { Text("Star Tech") })
                        FilterChip(selected = false, onClick = {}, label = { Text("Dazzle") })
                    }
                    Spacer(Modifier.height(20.dp))
                    androidx.compose.material3.HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.v4_how_it_works),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.v4_how_step_1), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.v4_how_step_2), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.v4_how_step_3), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(24.dp))
                    OutlinedButton(
                        onClick = {
                            val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val text = clip?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                            if (!text.isNullOrBlank()) viewModel.onLinkChange(text)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.v4_paste))
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { viewModel.openPage() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.open_page))
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onScanBarcode, modifier = Modifier.fillMaxWidth()) {
                        Icon(
                            Icons.Filled.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.v4_scan_barcode))
                    }
                }
            } else {
                // ---- Step 2: WebView + confirm bar ----
                // Tap instruction banner (always visible while tapping is possible).
                Surface(color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.tap_price_instruction),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                if (state.pageState == PageState.Loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (state.pageState == PageState.Error) {
                    Column(Modifier.padding(12.dp)) {
                        Text(stringResource(R.string.page_load_error), color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { viewModel.openPage() }) { Text(stringResource(R.string.retry)) }
                    }
                }

                Box(Modifier.fillMaxSize().weight(1f)) {
                    val urlToLoad = state.urlToLoad!!
                    WebViewHost(
                        url = urlToLoad,
                        redetectRequest = state.redetectRequest,
                        onPageStarted = viewModel::onPageStarted,
                        onPageFinished = viewModel::onPageFinished,
                        onPageTitle = viewModel::onPageTitle,
                        onPageError = viewModel::onPageError,
                        onSelection = viewModel::onSelection,
                        onDetection = viewModel::onDetection,
                    )
                    if (state.pageState == PageState.Loading) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    }
                }

                // Auto-detect ran but found nothing confident: offer a retry.
                if (state.urlToLoad != null && state.detection == null &&
                    state.pendingSelection == null && state.detectionRan &&
                    state.pageState == PageState.Ready
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.no_price_found),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewModel.requestRedetect() }) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }

                // ---- Feature 20: duplicate product dialog ----
                if (state.duplicateProduct != null) {
                    DuplicateProductDialog(
                        product = state.duplicateProduct!!,
                        onOpenProduct = { onOpenDuplicateProduct(state.duplicateProduct!!.id) },
                        onAddAnyway = { viewModel.confirmDuplicate() },
                        onDismiss = { viewModel.dismissDuplicate() },
                    )
                } else {
                    // ---- Confirm bar (detection OR manual tap; tap wins) ----
                    val selection = state.pendingSelection
                    val detection = state.detection
                    when {
                        selection != null -> {
                            val parsed = selection.parsed
                            ConfirmBar(
                                priceText = parsed?.let {
                                    MoneyFormatter.format(it.amount, it.currency)
                                }.orEmpty(),
                                oldPriceText = null,
                                selectedText = selection.text,
                                isStruckThrough = selection.isStruckThrough,
                                name = state.productName,
                                onNameChange = viewModel::onProductNameChange,
                                saving = state.saving,
                                saveEnabled = parsed != null && !selection.isStruckThrough,
                                onSave = { viewModel.confirmSelection(onSaved = onProductSaved, onInvalid = {}) },
                                onTapDifferent = { viewModel.cancelSelection() },
                            )
                        }
                        detection != null -> {
                            ConfirmBar(
                                priceText = MoneyFormatter.format(detection.price, detection.currency),
                                oldPriceText = detection.originalPrice?.let {
                                    MoneyFormatter.format(it, detection.originalCurrency ?: detection.currency)
                                },
                                selectedText = null,
                                isStruckThrough = false,
                                name = state.productName,
                                onNameChange = viewModel::onProductNameChange,
                                saving = state.saving,
                                saveEnabled = true,
                                onSave = { viewModel.confirmDetection(onSaved = onProductSaved, onInvalid = {}) },
                                onTapDifferent = { viewModel.cancelDetection() },
                            )
                        }
                    }
                }
            }
        }
    }

    // Transient message when a tapped element has no price.
    if (state.noPriceInSelection) {
        AlertDialog(
            onDismissRequest = viewModel::dismissNoPrice,
            title = { Text(stringResource(R.string.no_price_found)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissNoPrice) { Text(stringResource(R.string.confirm)) }
            },
        )
    }
}

@Composable
private fun ConfirmBar(
    priceText: String,
    oldPriceText: String?,
    selectedText: String?,
    isStruckThrough: Boolean,
    name: String,
    onNameChange: (String) -> Unit,
    saving: Boolean,
    saveEnabled: Boolean,
    onSave: () -> Unit,
    onTapDifferent: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(stringResource(R.string.parsed_price), style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = priceText,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                if (oldPriceText != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = oldPriceText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        textDecoration = TextDecoration.LineThrough,
                    )
                }
            }
            if (selectedText != null) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.selected_text), style = MaterialTheme.typography.labelMedium)
                Text(selectedText, style = MaterialTheme.typography.bodyMedium)
            }
            if (isStruckThrough) {
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.struck_through_warning),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.product_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSave,
                    enabled = !saving && saveEnabled && name.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                ) {
                    Text(stringResource(R.string.confirm))
                }
                OutlinedButton(onClick = onTapDifferent, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.reselect_price))
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewHost(
    url: String,
    redetectRequest: Int,
    onPageStarted: () -> Unit,
    onPageFinished: () -> Unit,
    onPageTitle: (String?) -> Unit,
    onPageError: () -> Unit,
    onSelection: (String) -> Unit,
    onDetection: (String?) -> Unit,
) {
    val lastRedetect = remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.userAgentString = settings.userAgentString + " DamDrop"

                val bridge = JsBridge(
                    onMessage = { json -> post { onSelection(json) } },
                    onDetection = { json -> post { onDetection(json) } },
                )
                addJavascriptInterface(bridge, "Android")

                webChromeClient = object : WebChromeClient() {
                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        onPageTitle(title)
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        onPageStarted()
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        // Tap-to-select first, then auto-detect. The
                        // extractor reports via window.Android.onDetectionResult.
                        view?.evaluateJavascript(TAP_TO_SELECT_JS, null)
                        view?.evaluateJavascript(PriceExtractor.extractorJs(), null)
                        onPageFinished()
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?,
                        error: android.webkit.WebResourceError?,
                    ) {
                        if (request?.isForMainFrame == true) onPageError()
                    }
                }
                loadUrl(url)
            }
        },
        update = { view ->
            // Retry button: re-run the auto-detector on the live page.
            if (redetectRequest != lastRedetect.intValue) {
                lastRedetect.intValue = redetectRequest
                if (redetectRequest > 0) {
                    view.evaluateJavascript(PriceExtractor.extractorJs(), null)
                }
            }
        },
    )
}

class JsBridge(
    private val onMessage: (String) -> Unit,
    private val onDetection: (String?) -> Unit,
) {
    @JavascriptInterface
    fun postMessage(json: String) {
        onMessage(json)
    }

    @JavascriptInterface
    fun onDetectionResult(json: String?) {
        onDetection(json)
    }
}

/** Feature 20: dialog shown when the pasted URL matches an already-tracked product. */
@Composable
private fun DuplicateProductDialog(
    product: Product,
    onOpenProduct: () -> Unit,
    onAddAnyway: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.duplicate_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Text(
                text = stringResource(
                    R.string.duplicate_body,
                    product.name,
                    product.shopDomain,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onOpenProduct,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
            ) {
                Text(stringResource(R.string.duplicate_open_product))
            }
        },
        dismissButton = {
            Row {
                OutlinedButton(onClick = onAddAnyway) {
                    Text(stringResource(R.string.duplicate_add_anyway))
                }
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
    )
}
