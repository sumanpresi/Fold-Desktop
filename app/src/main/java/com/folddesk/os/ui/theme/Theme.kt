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
import androidx.compose.ui.unit.dp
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

// Windows 11 style: neutral Mica greys, Windows accent blue, 8dp corners.
private val Win11Dark = darkColorScheme(
    primary = Color(0xFF4CC2FF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF0B3A5A),
    onPrimaryContainer = Color(0xFFCCEBFF),
    secondary = Color(0xFF9E9E9E),
    onSecondary = Color(0xFF000000),
    background = Color(0xFF202020),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF2B2B2B),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF383838),
    onSurfaceVariant = Color(0xFFC5C5C5),
    outline = Color(0xFF4A4A4A),
    tertiary = Color(0xFFFCE100),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF4A4300),
    onTertiaryContainer = Color(0xFFFFF4A3),
    secondaryContainer = Color(0xFF383838),
    onSecondaryContainer = Color(0xFFFFFFFF)
)

private val Win11Light = lightColorScheme(
    primary = Color(0xFF005FB8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCE4F7),
    onPrimaryContainer = Color(0xFF003A70),
    secondary = Color(0xFF5F5F5F),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF3F3F3),
    onBackground = Color(0xFF1A1A1A),
    surface = Color(0xFFFBFBFB),
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFF5C5C5C),
    outline = Color(0xFFD1D1D1),
    tertiary = Color(0xFF9D5D00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFF4CE),
    onTertiaryContainer = Color(0xFF4D2E00),
    secondaryContainer = Color(0xFFEDEDED),
    onSecondaryContainer = Color(0xFF1A1A1A)
)

private val Win11Shapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
)

/**
 * The Windows 11 (dark) taskbar and Start menu always have a dark background. With the light colour theme their
 * text used to come out dark-on-dark (unreadable); this gives everything inside them the dark palette.
 */
@Composable
fun DarkChromeIf(dark: Boolean, content: @Composable () -> Unit) {
    if (!dark) { content(); return }
    MaterialTheme(colorScheme = Win11Dark, shapes = MaterialTheme.shapes, typography = MaterialTheme.typography) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Win11Dark.onSurface, content = content)
    }
}

/** Current shell style: "folddesk", "windows11" or "win11light". */
val LocalShellStyle = androidx.compose.runtime.staticCompositionLocalOf { "folddesk" }

/** True for both Windows 11 styles. */
fun isWin11Style(style: String) = style == "windows11" || style == "win11light"

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun FoldDeskTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    shellStyle: String = "folddesk",
    content: @Composable () -> Unit
) {
    val darkTheme = if (shellStyle == "win11light") false else when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = when {
            isWin11Style(shellStyle) -> if (darkTheme) Win11Dark else Win11Light
            darkTheme -> DarkColors
            else -> LightColors
        },
        shapes = if (isWin11Style(shellStyle)) Win11Shapes else androidx.compose.material3.Shapes(),
        typography = FoldDeskTypography,
        content = { androidx.compose.runtime.CompositionLocalProvider(LocalShellStyle provides shellStyle, content = content) }
    )
}
