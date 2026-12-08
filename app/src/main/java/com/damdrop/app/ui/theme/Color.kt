package com.damdrop.app.ui.theme

import androidx.compose.ui.graphics.Color

// Orion theme (7 Dec 2026). Replaces vibrant v2.
// Light theme: pure white #FFFFFF background, deep purple #3D008B primary,
// lavender #B8B9F5 accent, near-black #111827 primary text.
// Dark theme: true black #000000 background, #1C1C1E surface, #FFFFFF
// primary text, lavender #B8B9F5 accent.
// No gradients anywhere. Every colour used by composables comes from
// MaterialTheme.colorScheme or DamDropSemanticColors — never a literal
// in a screen/component.

// ==== Light theme ====
val SurfaceBackground = Color(0xFFFFFFFF)   // pure white background
val Surface = Color(0xFFF2F2F5)             // card / sheet surface
val SurfaceVariant = Color(0xFFEDEDF0)      // subtle surface differentiation
val Divider = Color(0xFFE0E0E5)             // hairlines
val PrimaryText = Color(0xFF111827)         // near-black headings / body text
val MutedText = Color(0xFF6B6B73)           // secondary / caption text
val DeepPurple = Color(0xFF3D008B)          // brand primary, price text
val AccentLavender = Color(0xFFB8B9F5)      // active fills, chips, nav pill
val AccentText = Color(0xFF1B1B2E)          // dark text / icons on lavender

// ---- Dark theme ----
val SurfaceDark = Color(0xFF000000)         // pure black OLED black
val SurfaceDarkVariant = Color(0xFF1C1C1E)  // card / sheet surface
val SurfaceVariantDark = Color(0xFF232326)  // subtle surface differentiation
val DividerDark = Color(0xFF2A2A2E)         // hairlines
val PrimaryTextDark = Color(0xFFFFFFFF)     // white primary text
val MutedTextDark = Color(0xFF9C9CA3)       // muted secondary text

// ---- Semantic colours (price meaning — same values in both themes) ----
val DropGreen = Color(0xFF16A34A)
val RiseRed = Color(0xFFC62828)
val TargetAmber = Color(0xFFF9A825)
val OutOfStockGrey = Color(0xFF757575)

// Text variants for small text on green / amber / gold fills. White fails
// contrast on those fills; these darker values pass on both light and dark
// surfaces.
val DropGreenText = Color(0xFF166534)
val TargetAmberText = Color(0xFF92400E)

// Text colour for small text on coral / green / amber / gold fills.
// Dark purple passes (5:1 or better) on all of them.
val OnAccentFill = Color(0xFF1B1B2E)

// Coral-text replacement for "checks paused"-style small text. Coral
// #FF6B4A is retired; use this deep red-brown instead.
val CoralText = Color(0xFFB03A2E)

// ---- Error ----
val ErrorLight = Color(0xFFB3261E)
val ErrorDark = Color(0xFFB03A2E)
val OnErrorDark = Color(0xFF601410)