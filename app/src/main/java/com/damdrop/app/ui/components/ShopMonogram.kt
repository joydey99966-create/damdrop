package com.damdrop.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.damdrop.app.ui.theme.damDropSemantic

/**
 * Shop monogram tile (visual system §6): a rounded 48dp tile in the shop's
 * theme colour with the shop's initial. Same initials are disambiguated by
 * colour (Daraz coral vs Dazzle teal). No image library, no image column.
 */
@Composable
fun ShopMonogram(shop: String, modifier: Modifier = Modifier) {
    val initial = shop.trim().takeIf { it.isNotBlank() }?.first()?.uppercaseChar()?.toString() ?: "?"
    val (bg, fg) = shopColours(shop)
    Box(
        modifier = modifier
            .size(48.dp)
            .background(bg, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = fg,
        )
    }
}

/** Flat, theme-approved colours; dark text on light fills keeps contrast high. */
@Composable
private fun shopColours(shop: String): Pair<Color, Color> {
    val s = shop.trim().lowercase()
    val semantic = MaterialTheme.damDropSemantic
    return when {
        s.contains("daraz") -> semantic.coralText to MaterialTheme.colorScheme.surface
        s.contains("star") -> semantic.dropText to MaterialTheme.colorScheme.surface
        s.contains("dazzle") -> MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.surface
        s.contains("amazon") -> semantic.targetText to MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
}
