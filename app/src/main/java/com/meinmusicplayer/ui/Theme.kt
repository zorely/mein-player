package com.meinmusicplayer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Mein Player visual identity (finalised 2026-12-21): aurora + music +
 * planet + space + Me In Music + rainbow, simple and generous.
 * Pure black space, a rainbow aurora arc on the planet limb
 * (cyan -> violet -> magenta -> gold), few stars, lots of negative
 * space, thin type. Cover art still drives player gradients per album.
 */
object MeinColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF0C0918)
    val SurfaceVariant = Color(0xFF171126)
    val Accent = Color(0xFFB388FF)
    val AccentSoft = Color(0xFFD3B8FF)
    val Amber = Color(0xFFFFC46B)
    val TextPrimary = Color(0xFFF6F3FF)
    val TextSecondary = Color(0xFFB8B2D9)
    val TextTertiary = Color(0xFF7A7396)
    val Divider = Color(0xFF241B3D)
    val Error = Color(0xFFFF8A8A)

    /** Aurora arc gradient, left (cyan) to right (gold). */
    val Aurora = listOf(
        Color(0xFF3EE6D8),
        Color(0xFF7C6CFF),
        Color(0xFFFF4FD8),
        Color(0xFFFFC46B),
    )
}

private val MeinColorScheme = darkColorScheme(
    primary = MeinColors.Accent,
    onPrimary = Color(0xFF14092E),
    secondary = MeinColors.Amber,
    background = MeinColors.Background,
    onBackground = MeinColors.TextPrimary,
    surface = MeinColors.Surface,
    onSurface = MeinColors.TextPrimary,
    surfaceVariant = MeinColors.SurfaceVariant,
    onSurfaceVariant = MeinColors.TextSecondary,
    outline = MeinColors.Divider,
    error = MeinColors.Error,
)

// PingFang TC is Apple-proprietary and we ship no licensed font file;
// use the system sans (Noto Sans TC on Taiwan devices), its closest
// equivalent, everywhere.
val MeinFontFamily: FontFamily = FontFamily.SansSerif

private val MeinTypography = Typography(
    headlineLarge = TextStyle(fontFamily = MeinFontFamily, fontSize = 30.sp, fontWeight = FontWeight.Light),
    headlineMedium = TextStyle(fontFamily = MeinFontFamily, fontSize = 24.sp, fontWeight = FontWeight.Light),
    titleLarge = TextStyle(fontFamily = MeinFontFamily, fontSize = 20.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontFamily = MeinFontFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontFamily = MeinFontFamily, fontSize = 16.sp, fontWeight = FontWeight.Light),
    bodyMedium = TextStyle(fontFamily = MeinFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Light),
    bodySmall = TextStyle(fontFamily = MeinFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Light),
    labelSmall = TextStyle(fontFamily = MeinFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun MeinPlayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MeinColorScheme, typography = MeinTypography) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalTextStyle provides
                androidx.compose.ui.text.TextStyle(fontFamily = MeinFontFamily),
            content = content,
        )
    }
}
