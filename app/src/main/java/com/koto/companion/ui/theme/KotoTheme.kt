package com.koto.companion.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koto.companion.domain.model.AppThemeMode

/**
 * Custom Glassmorphism design tokens.
 * Strictly graphite, brushed silver, milky-white, and subtle olive accent matching Koto's eyes.
 * Zero purple hues anywhere in light or dark themes.
 */
data class KotoGlassPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val ambientGlow: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassHighlight: Color,
    val glassBorder: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val buttonPrimaryBg: Color,
    val buttonPrimaryFg: Color,
    val buttonSubtleBg: Color,
    val buttonSubtleFg: Color,
    val oliveAccent: Color,
    val oliveSoft: Color,
    val danger: Color,
    val dangerSoft: Color
)

private val LightPalette = KotoGlassPalette(
    isDark = false,
    bgTop = Color(0xFFFAFBFD),
    bgBottom = Color(0xFFE7EBEF),
    ambientGlow = Color(0x36FFFFFF),
    glassSurface = Color(0xC2FFFFFF),
    glassSurfaceStrong = Color(0xEBFFFFFF),
    glassHighlight = Color(0xE0FFFFFF),
    glassBorder = Color(0x1C171A1F),
    divider = Color(0x12171A1F),
    textPrimary = Color(0xFF14171C),
    textSecondary = Color(0xFF525A66),
    textTertiary = Color(0xFF7B8390),
    buttonPrimaryBg = Color(0xFF181C22),
    buttonPrimaryFg = Color(0xFFFAFBFD),
    buttonSubtleBg = Color(0x12171A1F),
    buttonSubtleFg = Color(0xFF1E232B),
    oliveAccent = Color(0xFF66744E),
    oliveSoft = Color(0x1E66744E),
    danger = Color(0xFFB33E3E),
    dangerSoft = Color(0x18B33E3E)
)

private val DarkPalette = KotoGlassPalette(
    isDark = true,
    bgTop = Color(0xFF1A1E24),
    bgBottom = Color(0xFF0E1115),
    ambientGlow = Color(0x22464F5C),
    glassSurface = Color(0xA621262E),
    glassSurfaceStrong = Color(0xD9262C35),
    glassHighlight = Color(0x22FFFFFF),
    glassBorder = Color(0x26FFFFFF),
    divider = Color(0x16FFFFFF),
    textPrimary = Color(0xFFF3F5F8),
    textSecondary = Color(0xFFA6B0BD),
    textTertiary = Color(0xFF788291),
    buttonPrimaryBg = Color(0xFFF0F3F6),
    buttonPrimaryFg = Color(0xFF13161B),
    buttonSubtleBg = Color(0x1FFFFFFF),
    buttonSubtleFg = Color(0xFFE5E9EE),
    oliveAccent = Color(0xFF9BAA82),
    oliveSoft = Color(0x249BAA82),
    danger = Color(0xFFE07676),
    dangerSoft = Color(0x22E07676)
)

val LocalKotoGlass = staticCompositionLocalOf { LightPalette }

private val LightM3 = lightColorScheme(
    primary = Color(0xFF181C22),
    onPrimary = Color(0xFFFAFBFD),
    secondary = Color(0xFF66744E),
    onSecondary = Color.White,
    background = Color(0xFFF3F5F8),
    onBackground = Color(0xFF14171C),
    surface = Color(0xFFFAFBFD),
    onSurface = Color(0xFF14171C),
    surfaceVariant = Color(0xFFE7EBEF),
    onSurfaceVariant = Color(0xFF525A66),
    outline = Color(0xFFD0D6DE)
)

private val DarkM3 = darkColorScheme(
    primary = Color(0xFFF0F3F6),
    onPrimary = Color(0xFF13161B),
    secondary = Color(0xFF9BAA82),
    onSecondary = Color(0xFF14180F),
    background = Color(0xFF101317),
    onBackground = Color(0xFFF3F5F8),
    surface = Color(0xFF1B2027),
    onSurface = Color(0xFFF3F5F8),
    surfaceVariant = Color(0xFF252B34),
    onSurfaceVariant = Color(0xFFA6B0BD),
    outline = Color(0xFF39414C)
)

private val KotoType = Typography(
    displaySmall = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

private val KotoShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun KotoTheme(
    mode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (mode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    CompositionLocalProvider(LocalKotoGlass provides if (isDark) DarkPalette else LightPalette) {
        MaterialTheme(
            colorScheme = if (isDark) DarkM3 else LightM3,
            typography = KotoType,
            shapes = KotoShapes,
            content = content
        )
    }
}
