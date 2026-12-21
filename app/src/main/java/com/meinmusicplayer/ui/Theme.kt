package com.meinmusicplayer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Mein Player original visual identity: deep indigo night, periwinkle
 *  accent, warm amber highlight. Cover art drives gradients per album. */
object MeinColors {
    val Background = Color(0xFF0A0E1A)
    val Surface = Color(0xFF121830)
    val SurfaceVariant = Color(0xFF1B2247)
    val Accent = Color(0xFF8FA2FF)
    val AccentSoft = Color(0xFFB9C4FF)
    val Amber = Color(0xFFFFB454)
    val TextPrimary = Color(0xFFF2F4FF)
    val TextSecondary = Color(0xFFA7AED6)
    val TextTertiary = Color(0xFF6E76A3)
    val Divider = Color(0xFF232A52)
    val Error = Color(0xFFFF8A8A)
}

private val MeinColorScheme = darkColorScheme(
    primary = MeinColors.Accent,
    onPrimary = Color(0xFF0B1026),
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

private val MeinTypography = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun MeinPlayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MeinColorScheme, typography = MeinTypography, content = content)
}
