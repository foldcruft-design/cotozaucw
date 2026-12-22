package com.koto.companion.ui.glass

import androidx.compose.ui.graphics.Color

/**
 * Physically tuned Koto Liquid Glass material presets.
 * Includes the next-gen [PRISM] lens material with ultra-clear center transparency,
 * volumetric convex refraction, and adjustable RGB chromatic dispersion.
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
    val prismRainbowBoost: Float = 0f,
    val defaultTint: Color = Color.Transparent
) {
    /** Adaptive clear optical glass for standard floating bars, inputs, and controls. */
    REGULAR(
        displayName = "Обычное",
        baseOpacity = 0.34f,
        refractionStrength = 0.68f,
        blurRadiusDp = 12f,
        specularIntensity = 0.80f,
        saturation = 1.20f,
        chromaticDispersion = 0.10f,
        innerShadowAlpha = 0.14f,
        edgeHighlightAlpha = 0.86f,
        thicknessDp = 18f,
        prismRainbowBoost = 0.06f
    ),

    /** Highly transparent convex lens glass with crisp edge distortion. */
    CLEAR(
        displayName = "Прозрачное",
        baseOpacity = 0.18f,
        refractionStrength = 0.94f,
        blurRadiusDp = 5f,
        specularIntensity = 0.94f,
        saturation = 1.26f,
        chromaticDispersion = 0.18f,
        innerShadowAlpha = 0.10f,
        edgeHighlightAlpha = 0.94f,
        thicknessDp = 22f,
        prismRainbowBoost = 0.12f
    ),

    /** Sharp crystalline optical glass with luminous beveled rim reflections. */
    CRYSTAL(
        displayName = "Кристалл",
        baseOpacity = 0.42f,
        refractionStrength = 0.78f,
        blurRadiusDp = 14f,
        specularIntensity = 1.0f,
        saturation = 1.18f,
        chromaticDispersion = 0.16f,
        innerShadowAlpha = 0.10f,
        edgeHighlightAlpha = 0.96f,
        thicknessDp = 20f,
        prismRainbowBoost = 0.14f
    ),

    /** High-dispersion refractive prism glass inspired by physical curved crystal optics. */
    PRISM(
        displayName = "Prism Glass",
        baseOpacity = 0.15f,
        refractionStrength = 1.08f,
        blurRadiusDp = 3.5f,
        specularIntensity = 1.0f,
        saturation = 1.32f,
        chromaticDispersion = 0.28f,
        innerShadowAlpha = 0.12f,
        edgeHighlightAlpha = 0.98f,
        thicknessDp = 24f,
        prismRainbowBoost = 0.22f
    ),

    /** Subtly tinted optical glass for active controls and selected pills. */
    TINTED(
        displayName = "Тонированное",
        baseOpacity = 0.48f,
        refractionStrength = 0.56f,
        blurRadiusDp = 11f,
        specularIntensity = 0.82f,
        saturation = 1.28f,
        chromaticDispersion = 0.08f,
        innerShadowAlpha = 0.14f,
        edgeHighlightAlpha = 0.86f,
        thicknessDp = 16f,
        prismRainbowBoost = 0.05f,
        defaultTint = Color(0x1ADCE4EC)
    ),

    /** Lightweight OLED-safe glass for Pure AMOLED theme with crisp hairline highlights. */
    AMOLED(
        displayName = "AMOLED",
        baseOpacity = 0.62f,
        refractionStrength = 0.42f,
        blurRadiusDp = 6f,
        specularIntensity = 0.58f,
        saturation = 1.08f,
        chromaticDispersion = 0.05f,
        innerShadowAlpha = 0.22f,
        edgeHighlightAlpha = 0.62f,
        thicknessDp = 12f,
        prismRainbowBoost = 0.02f
    );

    companion object {
        fun fromName(name: String?): LiquidGlassMaterial =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PRISM
    }
}
