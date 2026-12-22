package com.koto.companion.ui.glass

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.koto.companion.R
import com.koto.companion.domain.model.GlassBackgroundPreset
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.theme.LocalLiquidGlassSettings
import java.io.File

/**
 * Pure-JVM testable resolver mapping [GlassBackgroundPreset] values to offline bundled
 * high-resolution drawable resources inside the APK.
 */
object LiquidGlassBackgroundResolver {

    @DrawableRes
    fun drawableResFor(preset: GlassBackgroundPreset): Int? = when (preset) {
        GlassBackgroundPreset.SILVER_ABSTRACT -> R.drawable.koto_bg_silver
        GlassBackgroundPreset.FLORAL_MACRO -> R.drawable.koto_bg_floral
        GlassBackgroundPreset.DARK_FOREST -> R.drawable.koto_bg_forest
        GlassBackgroundPreset.WATER_REFLECTIONS -> R.drawable.koto_bg_water
        GlassBackgroundPreset.MONO_MINIMAL -> R.drawable.koto_bg_mono
        GlassBackgroundPreset.NATURE_GRADIENT -> R.drawable.koto_bg_nature
        GlassBackgroundPreset.ADAPTIVE_GRADIENT -> null
        GlassBackgroundPreset.CUSTOM_GALLERY -> null
    }

    fun parsePreset(raw: String?): GlassBackgroundPreset =
        GlassBackgroundPreset.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: GlassBackgroundPreset.SILVER_ABSTRACT
}

/**
 * Renders the app's rich offline wallpaper (or user gallery photo copied into app storage)
 * plus an adaptive contrast scrim. MUST be placed INSIDE [LiquidGlassBackdropProvider]'s
 * backdropContent so every optical glass surface genuinely refracts the live wallpaper!
 */
@Composable
fun LiquidGlassWallpaperLayer(modifier: Modifier = Modifier) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val preset = LiquidGlassBackgroundResolver.parsePreset(cfg.backgroundPreset)
    val resId = LiquidGlassBackgroundResolver.drawableResFor(preset)

    val customBitmap = remember(cfg.customBackgroundPath, preset) {
        if (preset == GlassBackgroundPreset.CUSTOM_GALLERY && cfg.customBackgroundPath.isNotBlank()) {
            decodeSampledBitmap(cfg.customBackgroundPath, maxDim = 1440)
        } else null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(g.bgTop, g.bgBottom)))
    ) {
        when {
            g.isAmoled -> {
                // Keep Pure AMOLED truly black with ultra-subtle depth when user enables a photo
                if (preset != GlassBackgroundPreset.ADAPTIVE_GRADIENT && (customBitmap != null || resId != null)) {
                    if (customBitmap != null) {
                        Image(
                            bitmap = customBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.28f,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (resId != null) {
                        Image(
                            painter = painterResource(resId),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.28f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            preset == GlassBackgroundPreset.CUSTOM_GALLERY && customBitmap != null -> {
                Image(
                    bitmap = customBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            resId != null -> {
                Image(
                    painter = painterResource(resId),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                // Smooth silver/graphite atmospheric gradient when user picks "Градиент"
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(g.ambientOrbPrimary.copy(alpha = 0.55f), Color.Transparent),
                            center = Offset(w * 0.18f, h * 0.16f),
                            radius = w * 0.72f
                        ),
                        radius = w * 0.72f,
                        center = Offset(w * 0.18f, h * 0.16f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(g.ambientOrbSecondary.copy(alpha = 0.52f), Color.Transparent),
                            center = Offset(w * 0.85f, h * 0.72f),
                            radius = w * 0.68f
                        ),
                        radius = w * 0.68f,
                        center = Offset(w * 0.85f, h * 0.72f)
                    )
                }
            }
        }

        // Adaptive contrast veil so typography remains legible over any bright or dark photo
        val veilBase = if (g.isAmoled) Color.Black else if (g.isDark) Color(0xFF0A0D12) else Color(0xFFF4F6FA)
        val veilAlpha = when {
            cfg.highContrast -> (cfg.backgroundDimAlpha + 0.34f).coerceIn(0.32f, 0.78f)
            g.isAmoled -> (cfg.backgroundDimAlpha + 0.42f).coerceIn(0.42f, 0.85f)
            else -> cfg.backgroundDimAlpha.coerceIn(0f, 0.65f)
        }
        if (veilAlpha > 0.01f && preset != GlassBackgroundPreset.ADAPTIVE_GRADIENT) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(veilBase.copy(alpha = veilAlpha))
            )
        }
    }
}

private fun decodeSampledBitmap(path: String, maxDim: Int): Bitmap? {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxSide / (sample * 2) >= maxDim) {
            sample *= 2
        }
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
        )
    }.getOrNull()
}
