package com.damdrop.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.damdrop.app.R

/** The five persistent destinations, in demo order. Detail/Add/Settings are not tabs. */
enum class PrimaryTab(val route: String, val labelRes: Int, val icon: ImageVector) {
    HOME("home", R.string.v4_nav_home, Icons.Filled.Home),
    STATS("stats", R.string.v4_nav_stats, Icons.Filled.BarChart),
    WISHLIST("wishlist", R.string.v4_nav_wishlist, Icons.Filled.ListAlt),
    ALERTS("alerts", R.string.v4_nav_alerts, Icons.Filled.Notifications),
    BUY_LIST("buylist", R.string.v4_nav_buylist, Icons.Filled.ShoppingCart),
}

/**
 * Persistent bottom navigation (v4 demo §2). Selected tab: purple icon+label
 * on light, cream on dark, with a soft coral-tinted pill behind the icon.
 * Unselected tabs are muted. Hairline divider on top; white/plum container.
 */
@Composable
fun DamDropBottomNav(
    currentRoute: String,
    onNavigate: (String) -> Unit,
) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
        ) {
            PrimaryTab.entries.forEach { tab ->
                val selected = currentRoute == tab.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { onNavigate(tab.route) },
                    icon = { TabIcon(tab.icon, stringResource(tab.labelRes), selected) },
                    label = {
                        Text(
                            text = stringResource(tab.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                )
            }
        }
    }
}

/** Icon with a soft coral-tinted pill behind the selected tab. */
@Composable
private fun TabIcon(icon: ImageVector, label: String, selected: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (selected) {
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 10.dp, vertical = 2.dp)
        } else {
            Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
        },
    ) {
        Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(20.dp))
    }
}
