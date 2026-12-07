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

private val LightSemanticColors = DamDropSemanticColors(
    drop = DropGreen,
    rise = RiseRed,
    target = TargetAmber,
    outOfStock = OutOfStockGrey,
    goldBadge = TargetAmber,
    onAccent = OnAccentFill,
    riseFill = RiseRed,
    dropText = DropGreenText,
    targetText = TargetAmberText,
    coralText = CoralDark,
)

private val DarkSemanticColors = DamDropSemanticColors(
    drop = DropGreenDark,
    rise = RiseRedDark,
    target = TargetAmberDark,
    outOfStock = OutOfStockGrey,
    goldBadge = TargetAmberDark,
    onAccent = OnAccentFill,
    riseFill = RiseRed,
    dropText = DropGreenDark,
    targetText = TargetAmberDark,
    coralText = CoralLight,
)

val LocalDamDropSemanticColors = staticCompositionLocalOf { LightSemanticColors }

val MaterialTheme.damDropSemantic: DamDropSemanticColors
    @Composable get() = LocalDamDropSemanticColors.current

private val LightScheme = lightColorScheme(
    primary = DeepPurple,
    onPrimary = Color.White,
    primaryContainer = DeepPurple,
    onPrimaryContainer = Color.White,
    secondary = CoralOrange,
    // Audit #3 L1: white on coral is 2.82:1 — the Add-screen confirm
    // button fell into this trap. Deep purple on coral is 5.99:1.
    // `onSecondary` is unused by M3 defaults (the FAB uses
    // primaryContainer/onPrimaryContainer); text on coral fills must
    // use damDropSemantic.onAccent instead.
    onSecondary = OnAccentFill,
    secondaryContainer = CoralOrange,
    onSecondaryContainer = OnAccentFill,
    // Audit #3 L3: TealAccent #06A59D as text is 2.77:1 on cream.
    // TealText #00796B is 4.83:1 on cream background, 5.29:1 on surface.
    // tertiaryContainer stays TealAccent (a fill with dark-purple text).
    tertiary = TealText,
    onTertiary = OnAccentFill,
    tertiaryContainer = TealAccent,
    onTertiaryContainer = OnAccentFill,
    background = CreamBackground,
    onBackground = PurpleBlackText,
    surface = CreamSurface,
    onSurface = PurpleBlackText,
    surfaceVariant = CreamSurfaceVariant,
    onSurfaceVariant = PurpleMutedText,
    outline = CreamOutline,
    error = ErrorLight,
    onError = Color.White,
)

private val DarkScheme = darkColorScheme(
    primary = LightPurple,
    onPrimary = PurpleBlackText,
    primaryContainer = DeepPurple,
    onPrimaryContainer = Color.White,
    secondary = CoralLight,
    onSecondary = PurpleBlackText,
    // Audit #3 B2: CoralLight as a dark-scheme fill is unreadable —
    // cream text on it is 2.02:1 and the Dismiss button 1.13:1, so the
    // clipboard banner fails in dark mode. DeepBrick with cream text
    // is 9.06:1. Do NOT put OnAccentFill here: dark purple on DeepBrick
    // is 1.63:1.
    secondaryContainer = DeepBrick,
    onSecondaryContainer = CreamText,
    tertiary = TealLight,
    onTertiary = OnAccentFill,
    tertiaryContainer = TealLight,
    onTertiaryContainer = OnAccentFill,
    background = PlumBackground,
    onBackground = CreamText,
    surface = PlumSurface,
    onSurface = CreamText,
    surfaceVariant = PlumSurfaceVariant,
    onSurfaceVariant = LavenderText,
    outline = PlumOutline,
    error = ErrorDark,
    onError = OnErrorDark,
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
 * Vibrant theme v2. Pass the stored [ThemeMode] (Settings) — changing it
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
