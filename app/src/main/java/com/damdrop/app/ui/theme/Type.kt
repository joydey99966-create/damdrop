package com.damdrop.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Typography scale (theme v2 §5). System default sans-serif — Android
 * renders Bangla with Noto Sans Bengali automatically. No bundled font.
 * Never fix a text container to an exact height that only fits English;
 * Bangla text is often taller/wider.
 */
val DamDropTypography = Typography(
    // Hero "Total Saved" number: white on purple, 36sp bold.
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp,
    ),
    // Current price on the detail screen: 32sp bold, purple.
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp,
    ),
    // Audit #3 L5: the app uses these six slots (56 bodyMedium uses
    // alone) but Type.kt never defined them, so they fell back to M3
    // defaults. Values are the audit-specified theme-v2 scale; the two
    // headline weights are 700 because every headline call site already
    // passes FontWeight.Bold explicitly, so nothing renders differently.
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
    // Body copy: 14sp.
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    // Price on home list items + section headers: 22sp bold, purple.
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    // Product name: 16sp medium.
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
    // Shop name / secondary info: 12sp, secondary colour.
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    ),
    // Buttons: 14sp medium.
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    // Audit #3 L5 (see the note above): labelMedium / labelSmall were
    // also M3 fallbacks. Note: labelMedium here is 14sp, not stock M3's
    // 12sp — the audit's theme-v2 value; it changes the two labelMedium
    // call sites (Detail "current price" label, Add selected-text label)
    // from 12sp to 14sp.
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    ),
)
