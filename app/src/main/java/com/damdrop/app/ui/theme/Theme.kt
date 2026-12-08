package com.damdrop.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic colours that have no slot in Material3's ColorScheme.
 * Read them as [MaterialTheme.damDropSemantic] — never hardcode them
 * in a screen or component.
 *
 * Text-colour rule (contrast): [onAccent] (deep purple) is the text
 * colour for small text on green / amber / gold / coral fills — white
 * text fails contrast on those fills. White text is used only on the
 * purple hero / primary fills and on the rise-red fill.
 *
 * Text vs. fill split (audit #3 L4): a colour cannot serve both roles.
 * [drop] / [rise] / [target] are BADGE FILLS (paired with dark text, or
 * white text on [riseFill]). For small TEXT use [dropText] / [rise] /
 * [targetText] — the light fill values fail as text (drop 2.99:1,
 * target 1.79:1 on cream), while the text values pass (6.48:1 / 6.44:1).
 * [rise] is safe in both roles (5.11:1 light / 6.13:1 dark as text).
 * [coralText] is the theme-aware coral for small bold text ("See all",
 * "Checks paused"): darkened coral in light, light coral in dark.
 */
data class DamDropSemanticColors(
    val drop: Color,
    val rise: Color,
    val target: Color,
    val outOfStock: Color,
    val goldBadge: Color,
    val onAccent: Color,
    // Badge fill for rise-red: white text on it is 5.62:1 in both themes.
    // (Dark `rise` #E57373 as a fill with white text is only 2.99:1.)
    val riseFill: Color,
    // Small-text variants of drop / target (see the split above).
    val dropText: Color,
    val targetText: Color,
    // Theme-aware coral text (audit #3 N1).
    val coralText: Color,
)

// ---- Light theme semantic colours (same values as dark) ----
val LightSemanticColors = DamDropSemanticColors(
    drop = DropGreen,
    rise = RiseRed,
    target = TargetAmber,
    outOfStock = OutOfStockGrey,
    goldBadge = TargetAmber,
    onAccent = OnAccentFill,
    riseFill = RiseRed,
    dropText = DropGreenText,
    targetText = TargetAmberText,
    coralText = CoralText,
)

// ---- Dark theme semantic colours (same values as light) ----
val DarkSemanticColors = DamDropSemanticColors(
    drop = DropGreen,
    rise = RiseRed,
    target = TargetAmber,
    outOfStock = OutOfStockGrey,
    goldBadge = TargetAmber,
    onAccent = OnAccentFill,
    riseFill = RiseRed,
    dropText = DropGreenText,
    targetText = TargetAmberText,
    coralText = CoralText,
)

val LocalDamDropSemanticColors = staticCompositionLocalOf { LightSemanticColors }

val MaterialTheme.damDropSemantic: DamDropSemanticColors
    @Composable get() = LocalDamDropSemanticColors.current

// ---- Light theme ----
private val LightScheme = lightColorScheme(
    primary = DeepPurple,
    onPrimary = Color.White,
    primaryContainer = AccentLavender,
    onPrimaryContainer = AccentText,
    secondary = AccentLavender,
    onSecondary = AccentText,
    secondaryContainer = AccentLavender,
    onSecondaryContainer = AccentText,
    tertiary = SurfaceVariant,
    onTertiary = PrimaryText,
    tertiaryContainer = SurfaceVariant,
    onTertiaryContainer = PrimaryText,
    background = SurfaceBackground,
    onBackground = PrimaryText,
    surface = Surface,
    onSurface = PrimaryText,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = MutedText,
    outline = Divider,
    error = ErrorLight,
    onError = Color.White,
)

// ---- Dark theme ----
private val DarkScheme = darkColorScheme(
    primary = AccentLavender,
    onPrimary = AccentText,
    primaryContainer = AccentLavender,
    onPrimaryContainer = AccentText,
    secondary = AccentLavender,
    onSecondary = AccentText,
    secondaryContainer = AccentLavender,
    onSecondaryContainer = AccentText,
    tertiary = SurfaceVariantDark,
    onTertiary = PrimaryTextDark,
    tertiaryContainer = SurfaceVariantDark,
    onTertiaryContainer = PrimaryTextDark,
    background = SurfaceDark,
    onBackground = PrimaryTextDark,
    surface = SurfaceDark,
    onSurface = PrimaryTextDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = MutedTextDark,
    outline = DividerDark,
    error = ErrorDark,
    onError = Color.White,
)

/** How the user wants the theme: follow the system, force light/dark, or schedule by clock time. */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    SCHEDULE,
}

/**
 * Feature 21: pure schedule evaluation. Testable without Android.
 *
 * Semantics (pinned):
 *   - Daytime window (start < end, e.g. 09:00-17:00): dark when start <= now < end.
 *   - Overnight window (start > end, e.g. 18:00-06:00): dark when now >= start OR now < end.
 *   - Degenerate window (start == end): dark all day (zero-length window is meaningless).
 *   - Boundaries are exact: dark starts at start minute, ends at end minute (end exclusive).
 * All times are minutes since midnight (0-1439) in the device's local wall-clock time.
 */
fun isDarkNow(nowMinutes: Int, startMinutes: Int, endMinutes: Int): Boolean {
    return when {
        startMinutes == endMinutes -> true // degenerate: always dark
        startMinutes < endMinutes -> nowMinutes in startMinutes until endMinutes
        else -> nowMinutes >= startMinutes || nowMinutes < endMinutes // overnight
    }
}

/**
 * Orion theme. Pass the stored [ThemeMode] (Settings) — changing it
 * recomposes the whole app immediately, no restart, no white flash.
 * Persist the mode (e.g. a Prefs key) and pass it from MainActivity.
 */
@Composable
fun DamDropTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    DamDropTheme(
        darkTheme = when (themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SCHEDULE -> false // resolved by MainActivity before calling
        },
        content = content,
    )
}

/**
 * Direct dark/light switch. Kept for callers that already resolved the
 * mode (e.g. previews). Prefer the [ThemeMode] overload in app code.
 */
@Composable
fun DamDropTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkScheme else LightScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(LocalDamDropSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DamDropTypography,
            content = content,
        )
    }
}