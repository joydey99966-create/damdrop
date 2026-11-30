package com.damdrop.app.ui.add

import android.annotation.SuppressLint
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
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.damdrop.app.R
import com.damdrop.app.web.TAP_TO_SELECT_JS

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProductScreen(
    onCancel: () -> Unit,
    onProductSaved: (Long) -> Unit,
    reselectProductId: Long? = null,
    viewModel: AddProductViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()

    androidx.compose.runtime.LaunchedEffect(reselectProductId) {
        if (reselectProductId != null) viewModel.openReselectForProduct(reselectProductId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.add_product_title)) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.urlToLoad == null) {
                // ---- Step 1: paste link ----
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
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
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { viewModel.openPage() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.open_page))
                    }
                }
            } else {
                // ---- Step 2: WebView tap-to-select ----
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

                Box(Modifier.fillMaxSize()) {
                    val urlToLoad = state.urlToLoad!!
                    WebViewHost(
                        url = urlToLoad,
                        onPageStarted = viewModel::onPageStarted,
                        onPageFinished = viewModel::onPageFinished,
                        onPageError = viewModel::onPageError,
                        onSelection = viewModel::onSelection,
                    )
                    if (state.pageState == PageState.Loading) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    }
                }
            }
        }
    }

    // Snackbar-style transient message when tapped element has no price.
    if (state.noPriceInSelection) {
        AlertDialog(
            onDismissRequest = viewModel::dismissNoPrice,
            title = { Text(stringResource(R.string.no_price_found)) },
            confirmButton = { TextButton(onClick = viewModel::dismissNoPrice) { Text(stringResource(R.string.confirm)) } },
        )
    }

    // ---- Confirm price dialog ----
    state.pendingSelection?.let { sel ->
        val parsed = sel.parsed
        AlertDialog(
            onDismissRequest = viewModel::cancelSelection,
            title = { Text(stringResource(R.string.select_price_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.parsed_price), style = MaterialTheme.typography.labelMedium)
                    val amountText = parsed?.let { formatAmount(it.amount) + " " + it.currency }.orEmpty()
                    Text(amountText, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.selected_text), style = MaterialTheme.typography.labelMedium)
                    Text(sel.text, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.product_name), style = MaterialTheme.typography.labelMedium)
                    Text(sel.name, style = MaterialTheme.typography.bodyMedium)
                    if (sel.struckThrough) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.struck_through_warning),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !state.saving && parsed != null && !sel.struckThrough,
                    onClick = { viewModel.confirmSelection(onSaved = onProductSaved, onInvalid = {}) },
                ) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelSelection) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewHost(
    url: String,
    onPageStarted: () -> Unit,
    onPageFinished: () -> Unit,
    onPageError: () -> Unit,
    onSelection: (String) -> Unit,
) {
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

                val bridge = JsBridge { json -> post { onSelection(json) } }
                addJavascriptInterface(bridge, "Android")

                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        onPageStarted()
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        // inject tap-to-select on every finished load
                        view?.evaluateJavascript(TAP_TO_SELECT_JS, null)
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
    )
}

class JsBridge(private val onMessage: (String) -> Unit) {
    @JavascriptInterface
    fun postMessage(json: String) { onMessage(json) }
}

internal fun formatAmount(amount: Double): String {
    val rounded = Math.round(amount * 100.0) / 100.0
    return if (rounded == Math.floor(rounded) && !rounded.isInfinite()) {
        rounded.toLong().toString()
    } else {
        val s = rounded.toString()
        s
    }
}

