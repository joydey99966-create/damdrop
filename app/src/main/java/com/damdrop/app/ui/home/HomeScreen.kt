package com.damdrop.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.damdrop.app.Constants
import com.damdrop.app.R
import com.damdrop.app.data.Product
import com.damdrop.app.ui.add.formatAmount
import com.damdrop.app.ui.detail.RelativeTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onAddProduct: () -> Unit,
    onOpenProduct: (Long) -> Unit,
    onReselectPrice: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    var pendingDelete by remember { mutableStateOf<Product?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_title)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddProduct) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_product))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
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
                        DropdownMenuItem(text = { Text(stringResource(R.string.sort_newest)) }, onClick = { viewModel.onSortChange(SortOrder.NEWEST); sortMenuOpen = false })
                        DropdownMenuItem(text = { Text(stringResource(R.string.sort_biggest_drop)) }, onClick = { viewModel.onSortChange(SortOrder.BIGGEST_DROP); sortMenuOpen = false })
                        DropdownMenuItem(text = { Text(stringResource(R.string.sort_lowest_price)) }, onClick = { viewModel.onSortChange(SortOrder.LOWEST_PRICE); sortMenuOpen = false })
                    }
                }
            }

            if (!state.loading && state.rows.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.empty_subtitle), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onAddProduct) { Text(stringResource(R.string.add_product)) }
                }
            } else if (state.query.isNotBlank() && state.rows.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.no_search_results))
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    items(state.rows, key = { it.product.id }) { row ->
                        SwipeToDeleteItem(
                            row = row,
                            onOpen = { onOpenProduct(row.product.id) },
                            onRequestDelete = { pendingDelete = row.product },
                            onCheckNow = { viewModel.checkNow(row.product.id) },
                            onReselectPrice = { onReselectPrice(row.product.id) },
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
                TextButton(onClick = { viewModel.deleteProduct(product); pendingDelete = null }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDeleteItem(
    row: ProductRow,
    onOpen: () -> Unit,
    onRequestDelete: () -> Unit,
    onCheckNow: () -> Unit,
    onReselectPrice: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart || value == SwipeToDismissBoxValue.StartToEnd) { onRequestDelete(); false } else true
        }
    )
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.error).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onError)
            }
        },
    ) {
        ProductCard(row = row, onOpen = onOpen, onDelete = onRequestDelete, onCheckNow = onCheckNow, onReselectPrice = onReselectPrice)
    }
}

@Composable
private fun ProductCard(
    row: ProductRow,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onCheckNow: () -> Unit,
    onReselectPrice: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Text(row.product.shopDomain.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.product.name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    Text(row.product.shopDomain, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(priceLabel(row.product.currency, row.currentPrice), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        ChangeBadge(row)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(R.string.lowest_seen) + ": " + priceLabel(row.product.currency, row.lowestSeen), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.last_checked) + ": " + lastCheckedLabel(row.lastCheckedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // ---- Phase 2 status ----
                    when (row.product.lastCheckStatus) {
                        Constants.STATUS_FAILED -> {
                            Text(stringResource(R.string.check_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = onReselectPrice) { Text(stringResource(R.string.reselect_price)) }
                        }
                        Constants.STATUS_OUT_OF_STOCK -> Text(stringResource(R.string.status_out_of_stock), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onCheckNow) { Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.check_now)) }
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete)) }
                }
            }
        }
    }
}

@Composable
private fun ChangeBadge(row: ProductRow) {
    val pct = row.changeSinceLastCheckPct ?: return
    val up = row.changeDirection > 0
    val down = row.changeDirection < 0
    val color = when {
        up -> MaterialTheme.colorScheme.error
        down -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (up) Icon(Icons.Filled.ArrowUpward, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        if (down) Icon(Icons.Filled.ArrowDownward, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        val sign = if (pct > 0) "+" else ""
        Text("$sign${formatAmount(pct)}%", style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun sortLabel(sort: SortOrder): String = when (sort) {
    SortOrder.NEWEST -> stringResource(R.string.sort_newest)
    SortOrder.BIGGEST_DROP -> stringResource(R.string.sort_biggest_drop)
    SortOrder.LOWEST_PRICE -> stringResource(R.string.sort_lowest_price)
}

private fun priceLabel(currency: String, amount: Double?): String =
    if (amount == null) "—" else (currency + formatAmount(amount)).trim()

@Composable
private fun lastCheckedLabel(ts: Long?): String =
    if (ts == null) stringResource(R.string.last_checked_never) else RelativeTime.format(ts)

