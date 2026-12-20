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
 * Premium graphite & silver Glassmorphism palette.
 * Strictly avoids purple gradients or oversaturated neon accents.
 */
data class KotoGlassPalette(
    val backgroundStart: Color,
    val backgroundEnd: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val oliveAccent: Color,
    val danger: Color
)

private val LightGlass = KotoGlassPalette(
    backgroundStart = Color(0xFFF2F4F7),
    backgroundEnd = Color(0xFFE1E5EB),
    glassSurface = Color(0xB8FFFFFF),
    glassSurfaceStrong = Color(0xE6FFFFFF),
    glassBorder = Color(0x401E2228),
    textPrimary = Color(0xFF171A1F),
    textSecondary = Color(0xFF555D69),
    oliveAccent = Color(0xFF6B7752),
    danger = Color(0xFFB33A3A)
)

private val DarkGlass = KotoGlassPalette(
    backgroundStart = Color(0xFF16191D),
    backgroundEnd = Color(0xFF0E1013),
    glassSurface = Color(0x9923272E),
    glassSurfaceStrong = Color(0xCC282D35),
    glassBorder = Color(0x28FFFFFF),
    textPrimary = Color(0xFFF2F4F7),
    textSecondary = Color(0xFFA0A8B4),
    oliveAccent = Color(0xFF9BA882),
    danger = Color(0xFFE06C6C)
)

val LocalKotoGlass = staticCompositionLocalOf { LightGlass }

private val LightColors = lightColorScheme(
    primary = Color(0xFF2B3038),
    onPrimary = Color(0xFFF8F9FA),
    secondary = Color(0xFF6B7752),
    onSecondary = Color.White,
    background = Color(0xFFEEF0F3),
    onBackground = Color(0xFF171A1F),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF171A1F),
    surfaceVariant = Color(0xFFE4E7EC),
    onSurfaceVariant = Color(0xFF555D69),
    outline = Color(0xFFCBD1DA)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE4E7EC),
    onPrimary = Color(0xFF171A1F),
    secondary = Color(0xFF9BA882),
    onSecondary = Color(0xFF14180F),
    background = Color(0xFF121417),
    onBackground = Color(0xFFF2F4F7),
    surface = Color(0xFF1C2026),
    onSurface = Color(0xFFF2F4F7),
    surfaceVariant = Color(0xFF262B33),
    onSurfaceVariant = Color(0xFFA0A8B4),
    outline = Color(0xFF39404A)
)

private val KotoTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
    val glass = if (isDark) DarkGlass else LightGlass
    val colors = if (isDark) DarkColors else LightColors

    CompositionLocalProvider(LocalKotoGlass provides glass) {
        MaterialTheme(
            colorScheme = colors,
            typography = KotoTypography,
            shapes = KotoShapes,
            content = content
        )
    }
}
