package com.folddesk.os.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0B192C),
    primaryContainer = Color(0xFF1E3A5F),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF283548),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF475569),
    // Without these, Material 3 falls back to its default purple palette for warning/conflict banners.
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF1F1300),
    tertiaryContainer = Color(0xFF4A3708),
    onTertiaryContainer = Color(0xFFFDE68A),
    secondaryContainer = Color(0xFF334155),
    onSecondaryContainer = Color(0xFFE2E8F0)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF475569),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF334155),
    outline = Color(0xFF94A3B8),
    tertiary = Color(0xFFB45309),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A)
)

/**
 * Compact desktop type scale taken from the design prototype (Inter 11-15px, tight line heights).
 * Material's phone defaults (16sp body, 22sp titles) made every window look oversized on the Fold.
 */
private fun ts(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

val FoldDeskTypography = Typography(
    displayLarge = ts(40, 46, FontWeight.Bold),
    displayMedium = ts(32, 38, FontWeight.Bold),
    displaySmall = ts(26, 32, FontWeight.Bold),
    headlineLarge = ts(24, 30, FontWeight.SemiBold),
    headlineMedium = ts(20, 26, FontWeight.SemiBold),
    headlineSmall = ts(18, 24, FontWeight.SemiBold),
    titleLarge = ts(16, 22, FontWeight.SemiBold),
    titleMedium = ts(14, 20, FontWeight.SemiBold),
    titleSmall = ts(13, 18, FontWeight.SemiBold),
    bodyLarge = ts(14, 20),
    bodyMedium = ts(13, 18),
    bodySmall = ts(12, 16),
    labelLarge = ts(13, 18, FontWeight.Medium),
    labelMedium = ts(12, 16, FontWeight.Medium),
    labelSmall = ts(11, 14, FontWeight.Medium)
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun FoldDeskTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = FoldDeskTypography,
        content = content
    )
}
