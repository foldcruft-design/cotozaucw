package com.koto.companion.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koto.companion.R
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.ui.theme.LocalKotoGlass

/**
 * Pure-JVM testable resolver mapping every supported cloud provider, local model family,
 * user-imported model, unknown GGUF file, and custom API to offline bundled assets:
 * - Official multi-color 192×192 PNGs (drawable-xxxhdpi/ic_brand_*_color.png) rendered WITHOUT tint
 * - Clean monochrome VectorDrawables (drawable/ic_brand_*.xml) with explicit spaced SVG pathData
 *   for monochrome-native brands and theme-adapted badges
 */
object ModelBrandIconResolver {

    enum class BrandKey {
        OPENAI, GEMINI, ANTHROPIC, CLAUDE, DEEPSEEK, MISTRAL, GROQ,
        OPENROUTER, XAI, QWEN, META, GEMMA, PHI, HUGGINGFACE,
        CUSTOM_API, USER_IMPORTED, UNKNOWN_GGUF
    }

    /** True for brands whose official identity is multi-colored (never force-tinted). */
    fun hasNativeColorAsset(key: BrandKey): Boolean = when (key) {
        BrandKey.GEMINI,
        BrandKey.CLAUDE,
        BrandKey.QWEN,
        BrandKey.DEEPSEEK,
        BrandKey.META,
        BrandKey.GEMMA,
        BrandKey.MISTRAL,
        BrandKey.PHI,
        BrandKey.HUGGINGFACE -> true
        else -> false
    }

    fun resolveKeyForProvider(provider: AiProviderType): BrandKey = when (provider) {
        AiProviderType.OPENAI -> BrandKey.OPENAI
        AiProviderType.GEMINI -> BrandKey.GEMINI
        AiProviderType.ANTHROPIC -> BrandKey.ANTHROPIC
        AiProviderType.DEEPSEEK -> BrandKey.DEEPSEEK
        AiProviderType.MISTRAL -> BrandKey.MISTRAL
        AiProviderType.GROQ -> BrandKey.GROQ
        AiProviderType.OPENROUTER -> BrandKey.OPENROUTER
        AiProviderType.XAI -> BrandKey.XAI
        AiProviderType.QWEN -> BrandKey.QWEN
        AiProviderType.CUSTOM -> BrandKey.CUSTOM_API
    }

    fun resolveKeyForLocalModel(
        family: String,
        developer: String = "",
        displayName: String = "",
        isUserImported: Boolean = false
    ): BrandKey {
        val hay = "$family $developer $displayName".lowercase()
        return when {
            hay.contains("deepseek") -> BrandKey.DEEPSEEK
            hay.contains("qwen") || hay.contains("alibaba") -> BrandKey.QWEN
            hay.contains("gemma") -> BrandKey.GEMMA
            hay.contains("gemini") -> BrandKey.GEMINI
            hay.contains("llama") || hay.contains("meta") -> BrandKey.META
            hay.contains("mistral") || hay.contains("mixtral") || hay.contains("codestral") -> BrandKey.MISTRAL
            hay.contains("phi") || hay.contains("microsoft") -> BrandKey.PHI
            hay.contains("claude") || hay.contains("anthropic") -> BrandKey.CLAUDE
            hay.contains("openai") || hay.contains("gpt") -> BrandKey.OPENAI
            hay.contains("grok") || hay.contains("xai") -> BrandKey.XAI
            hay.contains("groq") -> BrandKey.GROQ
            hay.contains("openrouter") -> BrandKey.OPENROUTER
            hay.contains("smollm") || hay.contains("hugging") -> BrandKey.HUGGINGFACE
            isUserImported -> BrandKey.USER_IMPORTED
            else -> BrandKey.UNKNOWN_GGUF
        }
    }

    /** Returns the monochrome VectorDrawable resource (used for mono mode & fallback). */
    @DrawableRes
    fun drawableResFor(key: BrandKey): Int = monoDrawableResFor(key)

    @DrawableRes
    fun monoDrawableResFor(key: BrandKey): Int = when (key) {
        BrandKey.OPENAI -> R.drawable.ic_brand_openai
        BrandKey.GEMINI -> R.drawable.ic_brand_gemini
        BrandKey.ANTHROPIC -> R.drawable.ic_brand_anthropic
        BrandKey.CLAUDE -> R.drawable.ic_brand_claude
        BrandKey.DEEPSEEK -> R.drawable.ic_brand_deepseek
        BrandKey.MISTRAL -> R.drawable.ic_brand_mistral
        BrandKey.GROQ -> R.drawable.ic_brand_groq
        BrandKey.OPENROUTER -> R.drawable.ic_brand_openrouter
        BrandKey.XAI -> R.drawable.ic_brand_xai
        BrandKey.QWEN -> R.drawable.ic_brand_qwen
        BrandKey.META -> R.drawable.ic_brand_meta
        BrandKey.GEMMA -> R.drawable.ic_brand_gemma
        BrandKey.PHI -> R.drawable.ic_brand_phi
        BrandKey.HUGGINGFACE -> R.drawable.ic_brand_huggingface
        BrandKey.CUSTOM_API -> R.drawable.ic_model_custom_api
        BrandKey.USER_IMPORTED -> R.drawable.ic_model_user_imported
        BrandKey.UNKNOWN_GGUF -> R.drawable.ic_model_unknown_gguf
    }

    /** Returns the high-resolution transparent PNG resource rendered from official SVGs. */
    @DrawableRes
    fun colorDrawableResFor(key: BrandKey): Int = when (key) {
        BrandKey.OPENAI -> R.drawable.ic_brand_openai_color
        BrandKey.GEMINI -> R.drawable.ic_brand_gemini_color
        BrandKey.ANTHROPIC -> R.drawable.ic_brand_anthropic_color
        BrandKey.CLAUDE -> R.drawable.ic_brand_claude_color
        BrandKey.DEEPSEEK -> R.drawable.ic_brand_deepseek_color
        BrandKey.MISTRAL -> R.drawable.ic_brand_mistral_color
        BrandKey.GROQ -> R.drawable.ic_brand_groq_color
        BrandKey.OPENROUTER -> R.drawable.ic_brand_openrouter_color
        BrandKey.XAI -> R.drawable.ic_brand_xai_color
        BrandKey.QWEN -> R.drawable.ic_brand_qwen_color
        BrandKey.META -> R.drawable.ic_brand_meta_color
        BrandKey.GEMMA -> R.drawable.ic_brand_gemma_color
        BrandKey.PHI -> R.drawable.ic_brand_phi_color
        BrandKey.HUGGINGFACE -> R.drawable.ic_brand_huggingface_color
        BrandKey.CUSTOM_API -> R.drawable.ic_model_custom_api
        BrandKey.USER_IMPORTED -> R.drawable.ic_model_user_imported
        BrandKey.UNKNOWN_GGUF -> R.drawable.ic_model_unknown_gguf
    }
}

/**
 * Clean, calm brand emblem container (no glass-on-glass nested blur).
 * - Multi-color logos render with ZERO tint so original brand gradients & colors stay exact.
 * - Monochrome-native brands and Koto custom icons adapt cleanly to Light Crystal / Dark Liquid / AMOLED.
 */
@Composable
fun ModelBrandGlassContainer(
    brandKey: ModelBrandIconResolver.BrandKey,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    active: Boolean = false,
    monochrome: Boolean = false
) {
    val g = LocalKotoGlass.current
    val shape = RoundedCornerShape(size * 0.28f)
    val showNativeColor = !monochrome && ModelBrandIconResolver.hasNativeColorAsset(brandKey)

    val containerBg = when {
        showNativeColor && g.isDark -> Color(0xFFFFFFFF).copy(alpha = 0.94f)
        showNativeColor -> Color(0xFFF6F8FA)
        active -> g.buttonPrimaryBg
        g.isAmoled -> Color(0xFF161A22)
        g.isDark -> Color(0xFF232833)
        else -> Color(0xFFEBEFF4)
    }
    val borderColor = when {
        active -> g.glassBorderStrong
        showNativeColor && g.isDark -> Color.White.copy(alpha = 0.28f)
        else -> g.divider
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerBg)
            .border(0.75.dp, borderColor, shape),
        contentAlignment = Alignment.Center
    ) {
        if (showNativeColor) {
            Image(
                painter = painterResource(id = ModelBrandIconResolver.colorDrawableResFor(brandKey)),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                colorFilter = null, // Preserve original official brand colors and gradients!
                modifier = Modifier.size(size * 0.62f)
            )
        } else {
            val monoTint = if (active) g.buttonPrimaryFg else g.textPrimary
            if (brandKey in setOf(
                    ModelBrandIconResolver.BrandKey.CUSTOM_API,
                    ModelBrandIconResolver.BrandKey.USER_IMPORTED,
                    ModelBrandIconResolver.BrandKey.UNKNOWN_GGUF
                )
            ) {
                Icon(
                    painter = painterResource(id = ModelBrandIconResolver.monoDrawableResFor(brandKey)),
                    contentDescription = contentDescription,
                    tint = monoTint,
                    modifier = Modifier.size(size * 0.56f)
                )
            } else {
                Image(
                    painter = painterResource(id = ModelBrandIconResolver.colorDrawableResFor(brandKey)),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(monoTint),
                    modifier = Modifier.size(size * 0.56f)
                )
            }
        }
    }
}
