package com.damdrop.app.ui.wishlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.damdrop.app.R
import com.damdrop.app.data.Product
import com.damdrop.app.ui.components.EmptyState
import com.damdrop.app.ui.components.DamDropTopBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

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
    return "$currency$text".toBengaliDigits()
}

private fun formatDate(epochMillis: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        .format(Date(epochMillis))
        .toBengaliDigits()

/**
 * Wishlist screen (feature 05).
 *
 * NOTE on shared components: wishlist rows are custom layouts, not
 * ProductCard — a wishlist item has NO current price, NO drop badge and
 * NO chart; it shows the add-time price (priceAtAdd) and a Track button,
 * which ProductCard's price-hierarchy layout does not express. TopBar
 * and EmptyState are the shared components.
 *
 * @param onBack navigate back.
 * @param onAddProduct open the add-product screen (empty state button).
 * @param onProductClick open a product's detail screen (wishlist mode).
 *
 * ASSUMED shared-component signatures (verify against the theme pack):
 * - DamDropTopBar(title, showBack, onBackClick, ...) (theme pack ui/components)
 * - EmptyState(message: String, actionLabel: String? = null, onActionClick: (() -> Unit)? = null)
 *   (theme pack ui/components: one message line, no separate subtitle)
 */
@Composable
fun WishlistScreen(
    viewModel: WishlistViewModel,
    onBack: () -> Unit,
    onAddProduct: () -> Unit,
    onProductClick: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val trackingCount by viewModel.trackingCount.collectAsState()
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = remember { SnackbarHostState() }
    val deletedLabel = stringResource(R.string.wishlist_deleted)
    val undoLabel = stringResource(R.string.screens_undo)
    val trackFailedLabel = stringResource(R.string.wishlist_track_failed)

    // Audit #2, L13: ONE effect drives the shared SnackbarHostState.
    // The old two effects (delete-undo, check-failed) shared the host
    // and cancelled each other: a second delete while the first Undo
    // snackbar was showing restarted its effect, the first showSnackbar
    // was cancelled before clearUndo()/undoDelete() ran, and lastDeleted
    // was overwritten — the first product became unrecoverable. Now the
    // ViewModel queues every deletion (pendingUndos) and this effect
    // shows one snackbar at a time, most recent first: when a new delete
    // restarts the effect mid-snackbar, the cancelled item simply stays
    // queued and gets its own snackbar afterwards. The check-failed
    // message waits until the queue is empty.
    LaunchedEffect(state.pendingUndos, state.checkFailedId) {
        val target = state.pendingUndos.lastOrNull()
        if (target != null) {
            val result = snackbarHostState.showSnackbar(
                message = deletedLabel,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoDelete()
            } else {
                viewModel.clearUndo(target)
            }
            return@LaunchedEffect
        }
        if (state.checkFailedId != null) {
            snackbarHostState.showSnackbar(trackFailedLabel)
            viewModel.clearCheckFailed()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            DamDropTopBar(title = stringResource(R.string.wishlist_title), showBack = true, onBackClick = onBack)

        if (state.loading) {
            Text(
                text = stringResource(R.string.screens_loading),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }

        if (state.items.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.wishlist_empty) + "\n" +
                    stringResource(R.string.wishlist_empty_subtitle),
                actionLabel = stringResource(R.string.wishlist_add_product),
                onActionClick = onAddProduct,
            )
            return@Column
        }

        Text(
            text = stringResource(
                R.string.wishlist_counts,
                state.items.size.toString().toBengaliDigits(),
                trackingCount.toString().toBengaliDigits(),
            ),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.items, key = { it.id }) { product ->
                WishlistRow(
                    product = product,
                    checking = state.checkingId == product.id,
                    onTrack = { viewModel.startTracking(product) },
                    onClick = { onProductClick(product.id) },
                    onOpenShop = { uriHandler.openUri(product.url) },
                    onDelete = { viewModel.delete(product) },
                )
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun WishlistRow(
    product: Product,
    checking: Boolean,
    onTrack: () -> Unit,
    onClick: () -> Unit,
    onOpenShop: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        onClick = onClick,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = product.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!product.note.isNullOrBlank()) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.wishlist_has_note),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = product.shopDomain,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (product.priceAtAdd != null) {
                            stringResource(
                                R.string.wishlist_price_at_add,
                                formatMoney(product.priceAtAdd, product.currency),
                            )
                        } else {
                            stringResource(R.string.wishlist_no_price)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            R.string.wishlist_added_on,
                            formatDate(product.createdAt),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                        text = { Text(stringResource(R.string.wishlist_open_shop)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.OpenInBrowser,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onOpenShop()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.screens_delete)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onTrack,
                enabled = !checking,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (checking) stringResource(R.string.wishlist_track_checking)
                    else stringResource(R.string.wishlist_track_button),
                )
            }
        }
    }
}
