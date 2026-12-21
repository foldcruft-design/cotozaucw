package com.koto.companion.ui.glass

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koto.companion.domain.model.LiquidGlassSettings
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.theme.LocalLiquidGlassSettings

/**
 * Three-pass Koto Liquid Glass optical renderer:
 * 1. Samples the live shared in-app backdrop [LiquidGlassBackdropState] at this element's root position.
 * 2. Applies AGSL SDF optical refraction + chromatic dispersion + thickness shadow + touch specular
 *    chained after backdrop blur on API 33+ (Android 13+), RenderEffect blur on API 31–32 (Android 12),
 *    or a crisp GPU frosted fallback on older APIs / Eco mode.
 * 3. Keeps foreground text, logos, and icons strictly OUTSIDE the effect layer — razor sharp.
 */
@Composable
fun LiquidGlassOpticalSubstrate(
    material: LiquidGlassMaterial,
    cornerRadius: Dp,
    interactionState: LiquidGlassInteractionState,
    specularStrength: Float,
    modifier: Modifier = Modifier,
    overrideTint: Color? = null,
    sampleBackdrop: Boolean = true,
    opacityScale: Float = 1.0f,
    isInsideBackdropSource: Boolean = false
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val backdrop = LocalLiquidGlassBackdrop.current
    val insideSource = isInsideBackdropSource || LocalInsideBackdropSource.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(cornerRadius)

    var elementPosInRoot by remember { mutableStateOf(Offset.Zero) }
    var elementSize by remember { mutableStateOf(Size.Zero) }

    val effectiveQuality = backdrop?.quality ?: LiquidGlassQualityManager.currentQuality(
        settings = cfg,
        isAmoledTheme = g.isAmoled
    )

    val effectiveMaterial = if (g.isAmoled && material == LiquidGlassMaterial.REGULAR) {
        LiquidGlassMaterial.AMOLED
    } else material

    // User opacity preference (0.20f..1.0f) balanced cleanly against material preset
    val baseOpacity = when {
        cfg.reducedTransparency -> 0.94f
        cfg.highContrast -> (effectiveMaterial.baseOpacity * 0.45f + cfg.glassOpacity * 0.55f).coerceIn(0.76f, 0.96f)
        else -> (effectiveMaterial.baseOpacity * 0.48f + cfg.glassOpacity * 0.52f).coerceIn(
            LiquidGlassSettings.MIN_GLASS_OPACITY,
            0.96f
        )
    }
    val finalOpacity = (baseOpacity * opacityScale).coerceIn(0.18f, 0.96f)

    val blurDp = LiquidGlassQualityManager.effectiveBlurRadiusDp(effectiveMaterial, cfg, effectiveQuality)
    val blurPx = with(density) { blurDp.dp.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val thicknessPx = with(density) { effectiveMaterial.thicknessDp.dp.toPx() }
    val refraction = LiquidGlassQualityManager.effectiveRefraction(effectiveMaterial, effectiveQuality)
    val dispersion = if (effectiveQuality.allowChromaticDispersion && !cfg.highContrast) {
        effectiveMaterial.chromaticDispersion
    } else 0f
    val specular = LiquidGlassQualityManager.effectiveSpecular(effectiveMaterial, cfg, effectiveQuality)
    val tintColor = overrideTint ?: effectiveMaterial.defaultTint

    val canSampleLiveBackdrop = sampleBackdrop &&
        !insideSource &&
        backdrop != null &&
        backdrop.hasRecordedFrame &&
        !backdrop.isRecording &&
        effectiveQuality.allowBackdropSampling &&
        !cfg.reducedTransparency &&
        elementSize.width > 1f &&
        elementSize.height > 1f

    val buildComposeEffect: () -> androidx.compose.ui.graphics.RenderEffect? = {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                effectiveQuality.allowAgsl &&
                canSampleLiveBackdrop &&
                !cfg.reducedTransparency -> {
                val shader = LiquidGlassShaderCache.obtainRefractionShader()
                shader.setFloatUniform("uSize", elementSize.width, elementSize.height)
                shader.setFloatUniform("uCornerRadius", cornerPx)
                shader.setFloatUniform("uThickness", thicknessPx)
                shader.setFloatUniform("uRefraction", refraction)
                shader.setFloatUniform("uDispersion", dispersion)
                shader.setFloatUniform("uSaturation", effectiveMaterial.saturation)
                shader.setFloatUniform("uOpacity", finalOpacity)
                shader.setFloatUniform("uSpecular", specular)
                shader.setFloatUniform("uInnerShadow", effectiveMaterial.innerShadowAlpha)
                shader.setFloatUniform("uEdgeHighlight", effectiveMaterial.edgeHighlightAlpha)
                shader.setFloatUniform("uIsDark", if (g.isDark) 1f else 0f)
                shader.setFloatUniform("uTouch", interactionState.touchNormalized.x, interactionState.touchNormalized.y)
                shader.setFloatUniform("uTouchStrength", specularStrength)
                shader.setFloatUniform("uTint", tintColor.red, tintColor.green, tintColor.blue, tintColor.alpha)

                val refractEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                if (blurPx > 0.75f) {
                    val blurEffect = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                    RenderEffect.createChainEffect(refractEffect, blurEffect).asComposeRenderEffect()
                } else {
                    refractEffect.asComposeRenderEffect()
                }
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                effectiveQuality.allowRenderEffectBlur &&
                blurPx > 0.75f -> {
                RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
            }

            else -> null
        }
    }

    val glassBaseColor = when {
        g.isAmoled -> Color(0xFF0E1014).copy(alpha = finalOpacity)
        g.isDark -> Color(0xFF1A1E25).copy(alpha = finalOpacity)
        else -> Color(0xFFF6F8FA).copy(alpha = finalOpacity)
    }

    val borderWidth = if (cfg.highContrast) 1.25.dp else 0.85.dp
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            if (cfg.highContrast) {
                if (g.isDark) Color.White.copy(alpha = 0.55f) else Color(0xFF14171C).copy(alpha = 0.45f)
            } else {
                g.glassHighlight.copy(alpha = (g.glassHighlight.alpha * (0.45f + 0.65f * specular)).coerceIn(0f, 1f))
            },
            g.glassBorder.copy(alpha = (g.glassBorder.alpha * (0.7f + 0.4f * specular)).coerceIn(0f, 1f)),
            if (g.isDark) Color.White.copy(alpha = 0.08f * effectiveMaterial.edgeHighlightAlpha)
            else Color(0xFF14171C).copy(alpha = 0.10f * effectiveMaterial.edgeHighlightAlpha)
        ),
        start = Offset.Zero,
        end = Offset(elementSize.width.coerceAtLeast(300f), elementSize.height.coerceAtLeast(160f))
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                elementPosInRoot = coords.positionInRoot()
                elementSize = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
            }
            .clip(shape)
    ) {
        if (canSampleLiveBackdrop && backdrop != null) {
            val offsetX = backdrop.sourceOriginInRoot.x - elementPosInRoot.x
            val offsetY = backdrop.sourceOriginInRoot.y - elementPosInRoot.y
            // Optical layer: samples live backdrop, applies blur + AGSL SDF refraction + dispersion
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                        renderEffect = buildComposeEffect()
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    withTransform({ translate(left = offsetX, top = offsetY) }) {
                        drawLayer(backdrop.sourceLayer)
                    }
                }
            }
            // On API 31–32 (blur without AGSL shader), add adaptive tint & specular rim on top of blur
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !effectiveQuality.allowAgsl) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(glassBaseColor.copy(alpha = (finalOpacity * 0.72f).coerceIn(0.22f, 0.92f)))
                        .then(
                            if (tintColor.alpha > 0.01f) Modifier.background(tintColor) else Modifier
                        )
                )
            }
        } else {
            // Eco / Android < 12 / non-sampled fallback: clean GPU translucent frosted glass
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                glassBaseColor.copy(alpha = (finalOpacity + 0.06f).coerceAtMost(0.96f)),
                                glassBaseColor.copy(alpha = (finalOpacity - 0.04f).coerceAtLeast(0.18f))
                            )
                        )
                    )
                    .then(
                        if (tintColor.alpha > 0.01f) Modifier.background(tintColor) else Modifier
                    )
            )
        }

        // Crisp bevel reflection, inner meniscus & dynamic touch specular (CPU-cheap vector overlay)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cr = CornerRadius(cornerPx, cornerPx)
            if (specular > 0.04f && !cfg.reducedTransparency) {
                // Upper lens meniscus sheen
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (if (g.isDark) 0.12f else 0.36f) * specular),
                            Color.Transparent
                        ),
                        endY = size.height * 0.44f
                    ),
                    cornerRadius = cr
                )
                // Inner thickness bottom shadow
                if (effectiveMaterial.innerShadowAlpha > 0.02f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = effectiveMaterial.innerShadowAlpha * (if (g.isDark) 0.45f else 0.14f))
                            ),
                            startY = size.height * 0.62f
                        ),
                        cornerRadius = cr
                    )
                }
                // Touch-driven dynamic specular sheen when user presses or drags
                if (specularStrength > 0.02f) {
                    val touchPx = Offset(
                        interactionState.touchNormalized.x * size.width,
                        interactionState.touchNormalized.y * size.height
                    )
                    val radius = (size.maxDimension * 0.62f).coerceAtLeast(48f)
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (if (g.isDark) 0.22f else 0.38f) * specularStrength * specular),
                                Color.Transparent
                            ),
                            center = touchPx,
                            radius = radius
                        ),
                        cornerRadius = cr
                    )
                }
                // Inner hairline bevel glint
                drawRoundRect(
                    color = Color.White.copy(alpha = (if (g.isDark) 0.10f else 0.45f) * effectiveMaterial.edgeHighlightAlpha),
                    topLeft = Offset(1f, 1f),
                    size = Size((size.width - 2f).coerceAtLeast(0f), (size.height - 2f).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius((cornerPx - 1f).coerceAtLeast(0f), (cornerPx - 1f).coerceAtLeast(0f)),
                    style = Stroke(width = 1f)
                )
            }
        }

        // Crisp optical outer hairline border
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(borderWidth, borderBrush, shape)
        )
    }
}
