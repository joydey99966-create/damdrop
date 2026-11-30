package com.damdrop.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightScheme = lightColorScheme(
    primary = TealPrimary,
    onPrimary = OnPrimaryWhite,
    primaryContainer = Color(0xFFB2DFDB),
    onPrimaryContainer = Color(0xFF003733),
    secondary = TealPrimaryDark,
    onSecondary = OnPrimaryWhite,
    background = Color(0xFFF7FBFA),
    onBackground = Color(0xFF161D1C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF161D1C),
    surfaceVariant = Color(0xFFDCE4E2),
    onSurfaceVariant = Color(0xFF3F4947),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
)

private val DarkScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = OnPrimaryWhite,
    primaryContainer = Color(0xFF00574D),
    onPrimaryContainer = Color(0xFFB2DFDB),
    secondary = TealPrimary,
    onSecondary = OnPrimaryWhite,
    background = Color(0xFF0F1514),
    onBackground = Color(0xFFE0E3E1),
    surface = Color(0xFF161D1C),
    onSurface = Color(0xFFE0E3E1),
    surfaceVariant = Color(0xFF3F4947),
    onSurfaceVariant = Color(0xFFBFC9C6),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
)

/**
 * Light + Dark, follows system by default. Accent teal.
 * Primary #009688 (light) / #00796B (dark); on-primary white.
 */
@Composable
fun DamDropTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkScheme else LightScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = androidx.compose.material3.Typography(),
        content = content,
    )
}

