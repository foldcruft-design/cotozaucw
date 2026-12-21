package com.koto.companion.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.LiquidGlassSettings

/**
 * Unified Koto spacing scale: 4, 8, 12, 16, 24, 32 dp.
 */
object KotoSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/**
 * Koto Liquid Glass optical color tokens.
 * Built strictly around:
 * - OLED Black:    #08090B
 * - Deep Graphite: #14171C
 * - Frost Silver:  #DCE2E8
 * - Crystal White: #F6F8FA
 * - Mist Gray:     #A8B1BC
 * Zero purple or muddy-green accents anywhere.
 */
object KotoColors {
    val OledBlack = Color(0xFF08090B)
    val DeepGraphite = Color(0xFF14171C)
    val FrostSilver = Color(0xFFDCE2E8)
    val CrystalWhite = Color(0xFFF6F8FA)
    val MistGray = Color(0xFFA8B1BC)
    val SlateShadow = Color(0xFF0C0E12)
    val SteelMid = Color(0xFF5D6673)
    val SteelLight = Color(0xFF838E9C)
    val SemanticDangerLight = Color(0xFFC24141)
    val SemanticDangerDark = Color(0xFFE07676)
}

data class KotoGlassPalette(
    val isDark: Boolean,
    val isAmoled: Boolean = false,
    val bgTop: Color,
    val bgBottom: Color,
    val ambientGlow: Color,
    val ambientOrbPrimary: Color,
    val ambientOrbSecondary: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassHighlight: Color,
    val glassRefractionTop: Color,
    val glassRefractionBottom: Color,
    val glassBorder: Color,
    val glassBorderStrong: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val buttonPrimaryBg: Color,
    val buttonPrimaryFg: Color,
    val buttonSubtleBg: Color,
    val buttonSubtleFg: Color,
    /** Neutral crystal/silver accent (retained property name for source compatibility, zero green). */
    val oliveAccent: Color,
    val oliveSoft: Color,
    val danger: Color,
    val dangerSoft: Color
)

private val LightPalette = KotoGlassPalette(
    isDark = false,
    isAmoled = false,
    bgTop = KotoColors.CrystalWhite,
    bgBottom = KotoColors.FrostSilver,
    ambientGlow = Color(0x88FFFFFF),
    ambientOrbPrimary = Color(0x66FFFFFF),
    ambientOrbSecondary = Color(0x4DA8B1BC),
    glassSurface = Color(0xA6F6F8FA),
    glassSurfaceStrong = Color(0xD9FFFFFF),
    glassHighlight = Color(0xE8FFFFFF),
    glassRefractionTop = Color(0x70FFFFFF),
    glassRefractionBottom = Color(0x18DCE2E8),
    glassBorder = Color(0x2214171C),
    glassBorderStrong = Color(0x3814171C),
    divider = Color(0x1414171C),
    textPrimary = KotoColors.DeepGraphite,
    textSecondary = Color(0xFF4A5360),
    textTertiary = Color(0xFF6E7785),
    buttonPrimaryBg = KotoColors.DeepGraphite,
    buttonPrimaryFg = KotoColors.CrystalWhite,
    buttonSubtleBg = Color(0x1614171C),
    buttonSubtleFg = KotoColors.DeepGraphite,
    oliveAccent = KotoColors.DeepGraphite,
    oliveSoft = Color(0x1414171C),
    danger = KotoColors.SemanticDangerLight,
    dangerSoft = Color(0x18C24141)
)

private val DarkPalette = KotoGlassPalette(
    isDark = true,
    isAmoled = false,
    bgTop = Color(0xFF1A1E25),
    bgBottom = KotoColors.DeepGraphite,
    ambientGlow = Color(0x30DCE2E8),
    ambientOrbPrimary = Color(0x24DCE2E8),
    ambientOrbSecondary = Color(0x1EA8B1BC),
    glassSurface = Color(0x8F1C2028),
    glassSurfaceStrong = Color(0xC220252E),
    glassHighlight = Color(0x36FFFFFF),
    glassRefractionTop = Color(0x24FFFFFF),
    glassRefractionBottom = Color(0x0808090B),
    glassBorder = Color(0x24DCE2E8),
    glassBorderStrong = Color(0x3CDCE2E8),
    divider = Color(0x18DCE2E8),
    textPrimary = KotoColors.CrystalWhite,
    textSecondary = KotoColors.MistGray,
    textTertiary = Color(0xFF7E8794),
    buttonPrimaryBg = KotoColors.CrystalWhite,
    buttonPrimaryFg = KotoColors.OledBlack,
    buttonSubtleBg = Color(0x1CDCE2E8),
    buttonSubtleFg = KotoColors.FrostSilver,
    oliveAccent = KotoColors.FrostSilver,
    oliveSoft = Color(0x20DCE2E8),
    danger = KotoColors.SemanticDangerDark,
    dangerSoft = Color(0x22E07676)
)

private val AmoledPalette = KotoGlassPalette(
    isDark = true,
    isAmoled = true,
    bgTop = KotoColors.OledBlack,
    bgBottom = Color(0xFF000000),
    ambientGlow = Color(0x1ADCE2E8),
    ambientOrbPrimary = Color(0x18DCE2E8),
    ambientOrbSecondary = Color(0x12A8B1BC),
    glassSurface = Color(0x80101318),
    glassSurfaceStrong = Color(0xB814171C),
    glassHighlight = Color(0x30FFFFFF),
    glassRefractionTop = Color(0x1EFFFFFF),
    glassRefractionBottom = Color(0x06000000),
    glassBorder = Color(0x28DCE2E8),
    glassBorderStrong = Color(0x42FFFFFF),
    divider = Color(0x18DCE2E8),
    textPrimary = KotoColors.CrystalWhite,
    textSecondary = KotoColors.MistGray,
    textTertiary = Color(0xFF737C89),
    buttonPrimaryBg = KotoColors.CrystalWhite,
    buttonPrimaryFg = KotoColors.OledBlack,
    buttonSubtleBg = Color(0x1ADCE2E8),
    buttonSubtleFg = KotoColors.FrostSilver,
    oliveAccent = KotoColors.FrostSilver,
    oliveSoft = Color(0x22DCE2E8),
    danger = KotoColors.SemanticDangerDark,
    dangerSoft = Color(0x22E07676)
)

val LocalKotoGlass = staticCompositionLocalOf { LightPalette }
val LocalLiquidGlassSettings = staticCompositionLocalOf { LiquidGlassSettings() }

private val LightM3 = lightColorScheme(
    primary = KotoColors.DeepGraphite,
    onPrimary = KotoColors.CrystalWhite,
    secondary = KotoColors.SteelMid,
    onSecondary = Color.White,
    background = KotoColors.CrystalWhite,
    onBackground = KotoColors.DeepGraphite,
    surface = KotoColors.CrystalWhite,
    onSurface = KotoColors.DeepGraphite,
    surfaceVariant = KotoColors.FrostSilver,
    onSurfaceVariant = Color(0xFF4A5360),
    outline = Color(0xFFC5CDD7)
)

private val DarkM3 = darkColorScheme(
    primary = KotoColors.CrystalWhite,
    onPrimary = KotoColors.OledBlack,
    secondary = KotoColors.MistGray,
    onSecondary = KotoColors.OledBlack,
    background = KotoColors.DeepGraphite,
    onBackground = KotoColors.CrystalWhite,
    surface = Color(0xFF1A1E24),
    onSurface = KotoColors.CrystalWhite,
    surfaceVariant = Color(0xFF232831),
    onSurfaceVariant = KotoColors.MistGray,
    outline = Color(0xFF39414C)
)

private val AmoledM3 = darkColorScheme(
    primary = KotoColors.CrystalWhite,
    onPrimary = KotoColors.OledBlack,
    secondary = KotoColors.MistGray,
    onSecondary = KotoColors.OledBlack,
    background = KotoColors.OledBlack,
    onBackground = KotoColors.CrystalWhite,
    surface = KotoColors.DeepGraphite,
    onSurface = KotoColors.CrystalWhite,
    surfaceVariant = Color(0xFF1B1F26),
    onSurfaceVariant = KotoColors.MistGray,
    outline = Color(0xFF2E343E)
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
    glassSettings: LiquidGlassSettings = LiquidGlassSettings(),
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val normalizedGlass = glassSettings.normalized()
    val basePalette = when (mode) {
        AppThemeMode.SYSTEM -> if (systemDark) DarkPalette else LightPalette
        AppThemeMode.LIGHT -> LightPalette
        AppThemeMode.DARK -> DarkPalette
        AppThemeMode.AMOLED -> AmoledPalette
    }
    val palette = if (normalizedGlass.highContrast || normalizedGlass.reducedTransparency) {
        basePalette.copy(
            glassSurface = if (normalizedGlass.reducedTransparency) {
                basePalette.glassSurface.copy(alpha = 0.94f)
            } else basePalette.glassSurface.copy(alpha = (basePalette.glassSurface.alpha + 0.14f).coerceAtMost(0.95f)),
            glassSurfaceStrong = if (normalizedGlass.reducedTransparency) {
                basePalette.glassSurfaceStrong.copy(alpha = 0.98f)
            } else basePalette.glassSurfaceStrong.copy(alpha = (basePalette.glassSurfaceStrong.alpha + 0.12f).coerceAtMost(0.98f)),
            textSecondary = if (normalizedGlass.highContrast) basePalette.textPrimary.copy(alpha = 0.88f) else basePalette.textSecondary,
            glassBorder = if (normalizedGlass.highContrast) basePalette.textPrimary.copy(alpha = 0.34f) else basePalette.glassBorder,
            glassBorderStrong = if (normalizedGlass.highContrast) basePalette.textPrimary.copy(alpha = 0.50f) else basePalette.glassBorderStrong
        )
    } else basePalette

    val scheme = when (mode) {
        AppThemeMode.SYSTEM -> if (systemDark) DarkM3 else LightM3
        AppThemeMode.LIGHT -> LightM3
        AppThemeMode.DARK -> DarkM3
        AppThemeMode.AMOLED -> AmoledM3
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !palette.isDark
            controller.isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    CompositionLocalProvider(
        LocalKotoGlass provides palette,
        LocalLiquidGlassSettings provides normalizedGlass
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = KotoType,
            shapes = KotoShapes,
            content = content
        )
    }
}
