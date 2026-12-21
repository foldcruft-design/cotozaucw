package com.koto.companion.ui.glass

import android.os.Build
import com.koto.companion.data.localai.ThermalLevel
import com.koto.companion.domain.model.LiquidGlassSettings

/**
 * Adaptive rendering quality tiers tailored for Snapdragon 8 Gen 2 / Adreno 740
 * and graceful fallback on older Android devices or thermal/power pressure.
 */
enum class LiquidGlassQuality(
    val label: String,
    val allowAgsl: Boolean,
    val allowRenderEffectBlur: Boolean,
    val allowChromaticDispersion: Boolean,
    val allowBackdropSampling: Boolean,
    val blurScale: Float,
    val refractionScale: Float,
    val specularScale: Float
) {
    ULTRA(
        label = "Ultra",
        allowAgsl = true,
        allowRenderEffectBlur = true,
        allowChromaticDispersion = true,
        allowBackdropSampling = true,
        blurScale = 1.0f,
        refractionScale = 1.0f,
        specularScale = 1.0f
    ),
    HIGH(
        label = "High",
        allowAgsl = true,
        allowRenderEffectBlur = true,
        allowChromaticDispersion = false,
        allowBackdropSampling = true,
        blurScale = 0.80f,
        refractionScale = 0.82f,
        specularScale = 0.90f
    ),
    BALANCED(
        label = "Balanced",
        allowAgsl = false,
        allowRenderEffectBlur = true,
        allowChromaticDispersion = false,
        allowBackdropSampling = true,
        blurScale = 0.55f,
        refractionScale = 0.45f,
        specularScale = 0.72f
    ),
    ECO(
        label = "Eco",
        allowAgsl = false,
        allowRenderEffectBlur = false,
        allowChromaticDispersion = false,
        allowBackdropSampling = false,
        blurScale = 0.0f,
        refractionScale = 0.0f,
        specularScale = 0.42f
    )
}

/**
 * Pure-JVM testable quality resolution logic.
 * Automatically steps down optical complexity during thermal throttling, battery saver,
 * reduced transparency accessibility setting, or active local LLM token generation.
 */
object LiquidGlassQualityResolver {

    const val PREF_AUTO = "AUTO"
    const val PREF_ULTRA = "ULTRA"
    const val PREF_HIGH = "HIGH"
    const val PREF_BALANCED = "BALANCED"
    const val PREF_ECO = "ECO"

    fun resolve(
        androidSdk: Int,
        settings: LiquidGlassSettings,
        thermalLevel: ThermalLevel = ThermalLevel.NORMAL,
        isStreamingLocalLlm: Boolean = false,
        isAmoledTheme: Boolean = false
    ): LiquidGlassQuality {
        if (settings.batterySaverEffects || settings.reducedTransparency) {
            return LiquidGlassQuality.ECO
        }
        if (thermalLevel == ThermalLevel.CRITICAL || thermalLevel == ThermalLevel.HOT) {
            return LiquidGlassQuality.ECO
        }

        val maxBySdk = when {
            androidSdk >= Build.VERSION_CODES.TIRAMISU -> LiquidGlassQuality.ULTRA
            androidSdk >= Build.VERSION_CODES.S -> LiquidGlassQuality.BALANCED
            else -> LiquidGlassQuality.ECO
        }

        val preferred = when (settings.qualityPreference.uppercase()) {
            PREF_ULTRA -> LiquidGlassQuality.ULTRA
            PREF_HIGH -> LiquidGlassQuality.HIGH
            PREF_BALANCED -> LiquidGlassQuality.BALANCED
            PREF_ECO -> LiquidGlassQuality.ECO
            else -> if (isAmoledTheme) LiquidGlassQuality.HIGH else LiquidGlassQuality.ULTRA
        }

        // Clamp preference by device SDK capabilities
        var tier = if (preferred.ordinal > maxBySdk.ordinal) preferred else maxBySdk

        // Step down smoothly during warm thermals or heavy local LLM generation to protect tok/s
        if (thermalLevel == ThermalLevel.WARM && tier.ordinal < LiquidGlassQuality.BALANCED.ordinal) {
            tier = LiquidGlassQuality.BALANCED
        } else if (isStreamingLocalLlm && tier == LiquidGlassQuality.ULTRA) {
            tier = LiquidGlassQuality.HIGH
        }

        return tier
    }
}

/**
 * Convenience accessor exposing the resolved quality tier and capability flags at runtime.
 */
object LiquidGlassQualityManager {

    fun currentQuality(
        settings: LiquidGlassSettings,
        thermalLevel: ThermalLevel = ThermalLevel.NORMAL,
        isStreamingLocalLlm: Boolean = false,
        isAmoledTheme: Boolean = false
    ): LiquidGlassQuality = LiquidGlassQualityResolver.resolve(
        androidSdk = Build.VERSION.SDK_INT,
        settings = settings,
        thermalLevel = thermalLevel,
        isStreamingLocalLlm = isStreamingLocalLlm,
        isAmoledTheme = isAmoledTheme
    )

    fun effectiveBlurRadiusDp(
        material: LiquidGlassMaterial,
        settings: LiquidGlassSettings,
        quality: LiquidGlassQuality
    ): Float {
        if (!quality.allowRenderEffectBlur) return 0f
        return (material.blurRadiusDp * settings.blurIntensity * quality.blurScale).coerceIn(0f, 32f)
    }

    fun effectiveRefraction(
        material: LiquidGlassMaterial,
        quality: LiquidGlassQuality
    ): Float = (material.refractionStrength * quality.refractionScale).coerceIn(0f, 1f)

    fun effectiveSpecular(
        material: LiquidGlassMaterial,
        settings: LiquidGlassSettings,
        quality: LiquidGlassQuality
    ): Float = (material.specularIntensity * settings.specularIntensity * quality.specularScale).coerceIn(0f, 1f)
}
