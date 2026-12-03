package com.damdrop.app.ui.theme

import androidx.compose.ui.graphics.Color

// Vibrant theme v2 (Joy's pick, 2 Dec 2026). Replaces the v1 teal theme.
// Light: warm cream background, deep purple primary, coral secondary,
// teal tertiary. Dark: deep plum base. No gradients anywhere.
// Every colour used by composables comes from MaterialTheme.colorScheme
// or DamDropSemanticColors — never a literal in a screen/component.

// Launcher icon teal #009688 is NOT here: it lives in XML
// (@color/ic_launcher_background) as the adaptive-icon background only.

// ---- Light theme ----
val CreamBackground = Color(0xFFFFF3D9)
val CreamSurface = Color(0xFFFFFDF6)
val CreamSurfaceVariant = Color(0xFFFDEBC2)
val PurpleBlackText = Color(0xFF2B0A4A)
val PurpleMutedText = Color(0xFF5C4A72)
val DeepPurple = Color(0xFF3D008B)
val CoralOrange = Color(0xFFFF6B4A)
// Darkened coral: use for small coral TEXT (e.g. "See all" link).
// White text on #FF6B4A fails contrast; dark text on it passes.
val CoralDark = Color(0xFFE64A19)
val TealAccent = Color(0xFF06A59D)
// Text-safe teal (audit #3 L3): light tertiary as TEXT. #06A59D as text
// is 2.77:1 on cream — fails; #00796B is 4.83:1 on cream background and
// 5.29:1 on cream surface. TealAccent stays the tertiaryContainer fill.
val TealText = Color(0xFF00796B)
val CreamOutline = Color(0xFFD9C8A9)

// ---- Dark theme ----
val PlumBackground = Color(0xFF1E0A33)
val PlumSurface = Color(0xFF2A1045)
val PlumSurfaceVariant = Color(0xFF3A1C5C)
val CreamText = Color(0xFFF5EFE6)
val LavenderText = Color(0xFFC9B8E0)
val LightPurple = Color(0xFFC9A7EB)
val CoralLight = Color(0xFFFF8A65)
val TealLight = Color(0xFF4DB6AC)
// Deep brick (audit #3 B2): dark-mode secondaryContainer fill. CoralLight
// as a dark-scheme fill is unreadable (cream text on it is 2.02:1);
// cream text on DeepBrick is 9.06:1.
val DeepBrick = Color(0xFF6D2C1C)
val PlumOutline = Color(0xFF4A3568)

// ---- Semantic colours (price meaning — same roles in both themes) ----
val DropGreen = Color(0xFF16A34A)
val DropGreenDark = Color(0xFF81C784)
val RiseRed = Color(0xFFC62828)
val RiseRedDark = Color(0xFFE57373)
val TargetAmber = Color(0xFFF9A825)
val TargetAmberDark = Color(0xFFFFD54F)
val OutOfStockGrey = Color(0xFF757575)

// Text variants (audit #3 L4): the fill values fail as small text in
// light mode (drop #16A34A on cream is 2.99:1; target #F9A825 is 1.79:1),
// so text uses these darker values instead — dropText is 6.48:1 and
// targetText 6.44:1 on cream background. In dark mode the text variants
// are the existing Dark values (9.10:1 / 12.98:1 on plum). Rise needs
// no text variant: #C62828 as text is 5.11:1 in light, #E57373 is
// 6.13:1 in dark.
val DropGreenText = Color(0xFF166534)
val TargetAmberText = Color(0xFF92400E)

// Text colour for small text on coral / green / amber / gold fills.
// White fails contrast on those fills; deep purple passes (5:1 or better).
val OnAccentFill = Color(0xFF2B0A4A)

// ---- Error ----
val ErrorLight = Color(0xFFB3261E)
val ErrorDark = Color(0xFFF2B8B5)
val OnErrorDark = Color(0xFF601410)
