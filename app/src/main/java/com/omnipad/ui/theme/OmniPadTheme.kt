package com.omnipad.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Status colours (Shizuku chip, batteries, active state): readable on the near-black surfaces. */
object StatusColors {
    val Ready = Color(0xFF7EE2A8)
    val Warning = Color(0xFFFFB547)
    val Error = Color(0xFFFF5A5F)
    /** Dark text on a filled accent (primary pill buttons, badges). */
    val OnAccent = Color(0xFF0B1A3A)
}

/** Fallback when the wallpaper colours are not available: the approved blue #B0C6FF. */
private val FallbackDark = darkColorScheme(
    primary = Color(0xFFB0C6FF),
    onPrimary = Color(0xFF0B1A3A),
    primaryContainer = Color(0xFF2B4678),
    onPrimaryContainer = Color(0xFFD9E2FF),
    secondaryContainer = Color(0xFF3E4759),
    background = Color(0xFF111318),
    surface = Color(0xFF111318),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF1A1C22),
    surfaceContainer = Color(0xFF1D2027),
    surfaceContainerHigh = Color(0xFF22252D),
    surfaceContainerHighest = Color(0xFF2A2D36),
    onSurface = Color(0xFFE3E2E9),
    onSurfaceVariant = Color(0xFFC5C6D0),
    outline = Color(0xFF8F909A),
    outlineVariant = Color(0xFF44474F),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private fun appTypography(): Typography {
    val base = Typography()
    return base.copy(
        headlineMedium = base.headlineMedium.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineSmall = base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    )
}

/** Small uppercase label above a group ("JEU", "ACTIF"...). */
val OverlineStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)

/**
 * OmniPad's theme: always dark, colours from the wallpaper (Material You, Android 12+), near-black surfaces
 * derived from the scheme's own neutral roles so they stay subtly tinted, large rounded corners, bold titles.
 */
@Composable
fun OmniPadTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = runCatching { dynamicDarkColorScheme(context) }.getOrDefault(FallbackDark)
    MaterialTheme(colorScheme = scheme, shapes = AppShapes, typography = appTypography()) {
        // Text and icons without an explicit colour must be light on the dark screens (Compose's default is black
        // outside a Surface: titles and card texts were nearly invisible).
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
    }
}
