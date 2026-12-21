package com.koto.companion.ui.glass

import androidx.compose.ui.graphics.Color

/**
 * Physically tuned Koto Liquid Glass material presets.
 * Each material defines independent optical parameters for transparency, refraction,
 * backdrop blur, specular reflection, saturation, chromatic dispersion, thickness shadow,
 * and edge highlight intensity.
 */
enum class LiquidGlassMaterial(
    val displayName: String,
    val baseOpacity: Float,
    val refractionStrength: Float,
    val blurRadiusDp: Float,
    val specularIntensity: Float,
    val saturation: Float,
    val chromaticDispersion: Float,
    val innerShadowAlpha: Float,
    val edgeHighlightAlpha: Float,
    val thicknessDp: Float,
    val defaultTint: Color = Color.Transparent
) {
    /** Adaptive frosted optical glass for standard floating bars, inputs, and controls. */
    REGULAR(
        displayName = "Обычное",
        baseOpacity = 0.62f,
        refractionStrength = 0.58f,
        blurRadiusDp = 18f,
        specularIntensity = 0.72f,
        saturation = 1.18f,
        chromaticDispersion = 0.16f,
        innerShadowAlpha = 0.16f,
        edgeHighlightAlpha = 0.78f,
        thicknessDp = 14f
    ),

    /** Highly transparent optical lens glass with pronounced edge refraction. */
    CLEAR(
        displayName = "Прозрачное",
        baseOpacity = 0.34f,
        refractionStrength = 0.88f,
        blurRadiusDp = 10f,
        specularIntensity = 0.90f,
        saturation = 1.24f,
        chromaticDispersion = 0.28f,
        innerShadowAlpha = 0.12f,
        edgeHighlightAlpha = 0.92f,
        thicknessDp = 16f
    ),

    /** Sharp crystalline glass with crisp reflective edges for light bars and dialogs. */
    CRYSTAL(
        displayName = "Кристалл",
        baseOpacity = 0.74f,
        refractionStrength = 0.66f,
        blurRadiusDp = 22f,
        specularIntensity = 0.96f,
        saturation = 1.14f,
        chromaticDispersion = 0.22f,
        innerShadowAlpha = 0.10f,
        edgeHighlightAlpha = 1.0f,
        thicknessDp = 15f
    ),

    /** Subtly tinted optical glass for active indicators, selected controls, and highlights. */
    TINTED(
        displayName = "Тонированное",
        baseOpacity = 0.68f,
        refractionStrength = 0.52f,
        blurRadiusDp = 16f,
        specularIntensity = 0.78f,
        saturation = 1.28f,
        chromaticDispersion = 0.18f,
        innerShadowAlpha = 0.14f,
        edgeHighlightAlpha = 0.84f,
        thicknessDp = 13f,
        defaultTint = Color(0x18DCE2E8)
    ),

    /** Lightweight OLED-safe glass for Pure AMOLED theme with zero washed-out glow. */
    AMOLED(
        displayName = "AMOLED",
        baseOpacity = 0.78f,
        refractionStrength = 0.30f,
        blurRadiusDp = 8f,
        specularIntensity = 0.48f,
        saturation = 1.05f,
        chromaticDispersion = 0.08f,
        innerShadowAlpha = 0.22f,
        edgeHighlightAlpha = 0.52f,
        thicknessDp = 10f
    )
}
