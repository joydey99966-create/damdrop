package com.damdrop.app.ui.add

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.damdrop.app.R
import com.damdrop.app.data.BarcodeSearch
import com.damdrop.app.data.BarcodeShop
import com.google.zxing.ResultPoint
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.DecoratedBarcodeView

/**
 * Full-screen camera scanner (feature 11). One library only: zxing-android-embedded.
 * Decode is continuous and entirely on-device; the first valid read wins and
 * the camera is paused immediately. Torch starts OFF every time this opens.
 */
@Composable
fun BarcodeScannerScreen(
    onBack: () -> Unit,
    onUrlScanned: (String) -> Unit,
    onShopSearch: (String) -> Unit,
) {
    val context = LocalContext.current
    var permitted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionDenied by remember { mutableStateOf(false) }
    var denyPending by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf<String?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    val viewRef = remember { mutableStateOf<DecoratedBarcodeView?>(null) }
    val consumed = remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permitted = granted
        // The system dialog's dismissal also sends a back event that would
        // close the sheet we are about to show. Delay it past that event.
        if (!granted) denyPending = true
    }
    LaunchedEffect(denyPending) {
        if (denyPending) {
            kotlinx.coroutines.delay(400)
            permissionDenied = true
        }
    }
    LaunchedEffect(Unit) {
        if (!permitted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (permitted && scanned == null) {
            CameraPreview(
                viewRef = viewRef,
                onResult = { text ->
                    if (consumed.value) return@CameraPreview
                    if (text.isBlank()) return@CameraPreview
                    if (!BarcodeSearch.isUrl(text) && !BarcodeSearch.isBarcode(text)) return@CameraPreview
                    consumed.value = true
                    viewRef.value?.pause()   // stop the camera on the first valid read
                    scanned = text
                },
            )
            ScanOverlay(
                torchOn = torchOn,
                onToggleTorch = {
                    torchOn = !torchOn
                    if (torchOn) viewRef.value?.setTorchOn() else viewRef.value?.setTorchOff()
                },
                onBack = onBack,
            )
        } else {
            // Permission denied or a read was consumed: the manual sheet below
            // handles both. No blank camera, no error screen.
        }

        if (permissionDenied) {
            ManualBarcodeSheet(
                code = "",
                onCodeChange = {},
                explanation = stringResource(R.string.v4_scan_camera_denied),
                onDismiss = onBack,
                onShop = { shop, code ->
                    BarcodeSearch.searchUrl(shop, code)?.let(onShopSearch)
                },
            )
        }

        scanned?.let { text ->
            if (BarcodeSearch.isUrl(text)) {
                // A QR containing a link goes straight into the existing Add flow.
                LaunchedEffect(text) { onUrlScanned(text) }
            } else {
                ManualBarcodeSheet(
                    code = text,
                    onCodeChange = {},
                    explanation = null,
                    onDismiss = { scanned = null; consumed.value = false; viewRef.value?.resume() },
                    onShop = { shop, code -> BarcodeSearch.searchUrl(shop, code)?.let(onShopSearch) },
                )
            }
        }
    }
}

/** zxing camera view with lifecycle-safe resume/pause (no camera leak). */
@Composable
private fun CameraPreview(
    viewRef: androidx.compose.runtime.MutableState<DecoratedBarcodeView?>,
    onResult: (String) -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            DecoratedBarcodeView(ctx).apply {
                decodeContinuous(object : BarcodeCallback {
                    override fun barcodeResult(result: BarcodeResult) {
                        val text = result.text
                        if (!text.isNullOrBlank()) post { onResult(text) }
                    }

                    override fun possibleResultPoints(resultPoints: List<ResultPoint>) = Unit
                })
                // The lifecycle ON_RESUME may fire before the view reference is
                // available (e.g. after a configuration change). Start here too.
                resume()
            }
        },
        update = { view -> viewRef.value = view },
    )
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewRef.value?.resume()
                Lifecycle.Event.ON_PAUSE -> viewRef.value?.pause()
                Lifecycle.Event.ON_DESTROY -> viewRef.value?.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewRef.value?.pause()
        }
    }
}

/** Dimmed frame with coral corner markers, hint, torch and back controls. */
@Composable
private fun ScanOverlay(
    torchOn: Boolean,
    onToggleTorch: () -> Unit,
    onBack: () -> Unit,
) {
    val coral = MaterialTheme.colorScheme.secondary
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(dim))
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.72f)
                .height(220.dp)
                .drawBehind {
                    val s = 48f
                    val t = 8f
                    val w = size.width
                    val h = size.height
                    // top-left
                    drawLine(coral, androidx.compose.ui.geometry.Offset(0f, s), androidx.compose.ui.geometry.Offset(0f, 0f), t)
                    drawLine(coral, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(s, 0f), t)
                    // top-right
                    drawLine(coral, androidx.compose.ui.geometry.Offset(w - s, 0f), androidx.compose.ui.geometry.Offset(w, 0f), t)
                    drawLine(coral, androidx.compose.ui.geometry.Offset(w, 0f), androidx.compose.ui.geometry.Offset(w, s), t)
                    // bottom-left
                    drawLine(coral, androidx.compose.ui.geometry.Offset(0f, h - s), androidx.compose.ui.geometry.Offset(0f, h), t)
                    drawLine(coral, androidx.compose.ui.geometry.Offset(0f, h), androidx.compose.ui.geometry.Offset(s, h), t)
                    // bottom-right
                    drawLine(coral, androidx.compose.ui.geometry.Offset(w - s, h), androidx.compose.ui.geometry.Offset(w, h), t)
                    drawLine(coral, androidx.compose.ui.geometry.Offset(w, h), androidx.compose.ui.geometry.Offset(w, h - s), t)
                },
        )
        Row(
            Modifier.fillMaxWidth().padding(16.dp).align(Alignment.TopStart),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, stringResource(R.string.v4_scan_cancel),
                    tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(24.dp).align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.v4_scan_hint),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.Bold,
            )
            IconButton(
                onClick = onToggleTorch,
                modifier = Modifier.background(
                    if (torchOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surface,
                    RoundedCornerShape(12.dp),
                ).size(56.dp),
            ) {
                Icon(
                    Icons.Filled.FlashlightOn,
                    stringResource(R.string.v4_scan_torch),
                    tint = if (torchOn) MaterialTheme.colorScheme.onSecondary
                    else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * Result / manual-fallback sheet: the code in large text, three shop buttons,
 * and a type-the-code field with the SAME three buttons. Empty code = no URL
 * and disabled buttons (§4.2).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualBarcodeSheet(
    code: String,
    onCodeChange: (String) -> Unit,
    explanation: String?,
    onDismiss: () -> Unit,
    onShop: (BarcodeShop, String) -> Unit,
) {
    var typed by remember { mutableStateOf(code) }
    val effective = typed.ifBlank { code }.trim()
    val canSearch = effective.isNotEmpty()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().padding(24.dp)) {
            Text(
                stringResource(R.string.v4_scan_result_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (explanation != null) {
                Spacer(Modifier.height(8.dp))
                Text(explanation, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                effective.ifBlank { "—" },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(16.dp))
            ShopButtons(effective, canSearch, onShop)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.v4_scan_manual_label), style = MaterialTheme.typography.labelMedium)
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it; onCodeChange(it) },
                label = { Text(stringResource(R.string.v4_scan_manual_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            ShopButtons(typed.trim(), typed.isNotBlank(), onShop)
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.v4_scan_cancel))
            }
        }
    }
}

@Composable
private fun ShopButtons(
    code: String,
    enabled: Boolean,
    onShop: (BarcodeShop, String) -> Unit,
) {
    val pairs = listOf(
        BarcodeShop.DARAZ to stringResource(R.string.v4_scan_daraz),
        BarcodeShop.STAR_TECH to stringResource(R.string.v4_scan_startech),
        BarcodeShop.DAZZLE to stringResource(R.string.v4_scan_dazzle),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        pairs.forEach { (shop, label) ->
            OutlinedButton(
                onClick = { onShop(shop, code) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.v4_scan_search_on, label))
            }
        }
    }
}
