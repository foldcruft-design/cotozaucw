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
import androidx.compose.runtime.DisposableEffect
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
 * Three-pass Koto Liquid Glass optical renderer (single authoritative engine):
 * 1. Allocates a dedicated per-instance AGSL RuntimeShader (never shared mutable uniforms)
 *    and releases it automatically on disposal.
 * 2. Samples the shared live in-app [LiquidGlassBackdropState] at exact root coordinates
 *    and chains backdrop blur + convex SDF optical refraction + multi-channel RGB chromatic
 *    dispersion + optional prism rainbow glints on API 33+.
 * 3. Falls back gracefully to RenderEffect blur on API 31–32 and crisp translucent glass
 *    on older APIs / Eco thermal mode. Foreground text, icons, and logos stay razor-sharp.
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
    isInsideBackdropSource: Boolean = false,
    refractionBoost: Float = 1.0f,
    thicknessBoost: Float = 1.0f
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val backdrop = LocalLiquidGlassBackdrop.current
    val insideSource = isInsideBackdropSource || LocalInsideBackdropSource.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(cornerRadius)

    val shaderInstanceKey = remember { LiquidGlassShaderCache.allocateInstanceKey("lens") }
    DisposableEffect(shaderInstanceKey) {
        onDispose {
            LiquidGlassShaderCache.release(shaderInstanceKey)
        }
    }

    var elementPosInRoot by remember { mutableStateOf(Offset.Zero) }
    var elementSize by remember { mutableStateOf(Size.Zero) }

    val effectiveQuality = backdrop?.quality ?: LiquidGlassQualityManager.currentQuality(
        settings = cfg,
        isAmoledTheme = g.isAmoled
    )

    val effectiveMaterial = if (g.isAmoled && material == LiquidGlassMaterial.REGULAR) {
        LiquidGlassMaterial.AMOLED
    } else material

    // Blend material base clarity with user opacity slider (0.20..1.0) without turning glass muddy grey
    val baseOpacity = when {
        cfg.reducedTransparency -> 0.94f
        cfg.highContrast -> (effectiveMaterial.baseOpacity * 0.45f + cfg.glassOpacity * 0.55f).coerceIn(0.68f, 0.96f)
        else -> (effectiveMaterial.baseOpacity * 0.62f + cfg.glassOpacity * 0.38f).coerceIn(0.12f, 0.92f)
    }
    val finalOpacity = (baseOpacity * opacityScale).coerceIn(0.10f, 0.96f)

    val blurDp = LiquidGlassQualityManager.effectiveBlurRadiusDp(effectiveMaterial, cfg, effectiveQuality)
    val blurPx = with(density) { blurDp.dp.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val thicknessPx = with(density) {
        (effectiveMaterial.thicknessDp * cfg.lensThickness * thicknessBoost).coerceIn(6f, 64f).dp.toPx()
    }
    val refraction = (
        LiquidGlassQualityManager.effectiveRefraction(effectiveMaterial, effectiveQuality) *
            cfg.refractionStrength *
            refractionBoost
        ).coerceIn(0f, 1.6f)
    val dispersion = if (effectiveQuality.allowChromaticDispersion && !cfg.highContrast) {
        (effectiveMaterial.chromaticDispersion * cfg.dispersionStrength).coerceIn(0f, 1.6f)
    } else 0f
    val prismEnabled = cfg.prismRainbowsEnabled &&
        effectiveQuality.allowChromaticDispersion &&
        !cfg.highContrast &&
        effectiveMaterial.prismRainbowBoost > 0.05f
    val saturation = (effectiveMaterial.saturation * (cfg.saturation / LiquidGlassSettings.DEFAULT_SATURATION)).coerceIn(0.65f, 1.7f)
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
                val shader = LiquidGlassShaderCache.obtainRefractionShader(shaderInstanceKey)
                shader.setFloatUniform("uSize", elementSize.width, elementSize.height)
                shader.setFloatUniform("uCornerRadius", cornerPx)
                shader.setFloatUniform("uThickness", thicknessPx)
                shader.setFloatUniform("uRefraction", refraction)
                shader.setFloatUniform("uDispersion", dispersion)
                shader.setFloatUniform("uSaturation", saturation)
                shader.setFloatUniform("uOpacity", finalOpacity)
                shader.setFloatUniform("uSpecular", specular)
                shader.setFloatUniform("uInnerShadow", effectiveMaterial.innerShadowAlpha)
                shader.setFloatUniform("uEdgeHighlight", effectiveMaterial.edgeHighlightAlpha)
                shader.setFloatUniform("uIsDark", if (g.isDark) 1f else 0f)
                shader.setFloatUniform("uTouch", interactionState.touchNormalized.x, interactionState.touchNormalized.y)
                shader.setFloatUniform("uTouchStrength", specularStrength)
                shader.setFloatUniform("uPrismEnabled", if (prismEnabled) 1f else 0f)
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

    val fallbackGlassColor = when {
        g.isAmoled -> Color(0xFF0E1117).copy(alpha = (finalOpacity + 0.16f).coerceIn(0.32f, 0.94f))
        g.isDark -> Color(0xFF1A2029).copy(alpha = (finalOpacity + 0.14f).coerceIn(0.24f, 0.90f))
        else -> Color(0xFFF6F9FC).copy(alpha = (finalOpacity + 0.16f).coerceIn(0.26f, 0.90f))
    }

    val borderWidth = if (cfg.highContrast) 1.3.dp else 0.9.dp
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            if (cfg.highContrast) {
                if (g.isDark) Color.White.copy(alpha = 0.62f) else Color(0xFF14171C).copy(alpha = 0.50f)
            } else {
                Color.White.copy(alpha = (if (g.isDark) 0.58f else 0.92f) * (0.42f + 0.58f * specular))
            },
            if (prismEnabled && !cfg.highContrast) {
                Color(0xFFA8D8FF).copy(alpha = 0.42f * effectiveMaterial.edgeHighlightAlpha)
            } else {
                g.glassBorder.copy(alpha = (g.glassBorder.alpha * (0.65f + 0.35f * specular)).coerceIn(0f, 1f))
            },
            if (prismEnabled && !cfg.highContrast) {
                Color(0xFFFFC9E0).copy(alpha = 0.28f * effectiveMaterial.edgeHighlightAlpha)
            } else if (g.isDark) {
                Color.White.copy(alpha = 0.18f * effectiveMaterial.edgeHighlightAlpha)
            } else {
                Color(0xFF14171C).copy(alpha = 0.14f * effectiveMaterial.edgeHighlightAlpha)
            }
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
            // Optical layer: crops exact root-aligned region from shared GraphicsLayer,
            // blurs slightly, then refracts through per-instance AGSL convex lens shader.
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
            // API 31–32 (blur without AGSL shader): delicate adaptive translucent tint
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !effectiveQuality.allowAgsl) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(fallbackGlassColor.copy(alpha = (finalOpacity * 0.65f).coerceIn(0.14f, 0.84f)))
                        .then(
                            if (tintColor.alpha > 0.01f) Modifier.background(tintColor) else Modifier
                        )
                )
            }
        } else {
            // Eco / Android < 12 / non-sampled fallback: clean crisp frosted glass
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                fallbackGlassColor.copy(alpha = (fallbackGlassColor.alpha + 0.08f).coerceAtMost(0.95f)),
                                fallbackGlassColor.copy(alpha = (fallbackGlassColor.alpha - 0.05f).coerceAtLeast(0.14f))
                            )
                        )
                    )
                    .then(
                        if (tintColor.alpha > 0.01f) Modifier.background(tintColor) else Modifier
                    )
            )
        }

        // Crisp bevel reflection, upper meniscus & live touch caustic sheen
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cr = CornerRadius(cornerPx, cornerPx)
            if (specular > 0.04f && !cfg.reducedTransparency) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (if (g.isDark) 0.16f else 0.44f) * specular),
                            Color.Transparent
                        ),
                        endY = size.height * 0.36f
                    ),
                    cornerRadius = cr
                )
                if (effectiveMaterial.innerShadowAlpha > 0.02f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = effectiveMaterial.innerShadowAlpha * (if (g.isDark) 0.38f else 0.10f))
                            ),
                            startY = size.height * 0.66f
                        ),
                        cornerRadius = cr
                    )
                }
                if (specularStrength > 0.02f) {
                    val touchPx = Offset(
                        interactionState.touchNormalized.x * size.width,
                        interactionState.touchNormalized.y * size.height
                    )
                    val radius = (size.maxDimension * 0.58f).coerceAtLeast(52f)
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (if (g.isDark) 0.28f else 0.46f) * specularStrength * specular),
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
                    color = Color.White.copy(alpha = (if (g.isDark) 0.14f else 0.52f) * effectiveMaterial.edgeHighlightAlpha),
                    topLeft = Offset(1.2f, 1.2f),
                    size = Size((size.width - 2.4f).coerceAtLeast(0f), (size.height - 2.4f).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius((cornerPx - 1.2f).coerceAtLeast(0f), (cornerPx - 1.2f).coerceAtLeast(0f)),
                    style = Stroke(width = 1.1f)
                )
            }
        }

        // Crisp optical outer hairline rim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(borderWidth, borderBrush, shape)
        )
    }
}
