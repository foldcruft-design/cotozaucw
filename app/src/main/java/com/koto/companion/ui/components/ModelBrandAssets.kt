package com.koto.companion.ui.components

import androidx.annotation.DrawableRes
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koto.companion.R
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.ui.theme.LocalKotoGlass

/**
 * Pure-JVM testable resolver mapping every supported cloud provider, local model family,
 * user-imported model, unknown GGUF file, and custom API to an offline bundled VectorDrawable.
 */
object ModelBrandIconResolver {

    enum class BrandKey {
        OPENAI, GEMINI, ANTHROPIC, CLAUDE, DEEPSEEK, MISTRAL, GROQ,
        OPENROUTER, XAI, QWEN, META, GEMMA, PHI, HUGGINGFACE,
        CUSTOM_API, USER_IMPORTED, UNKNOWN_GGUF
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

    @DrawableRes
    fun drawableResFor(key: BrandKey): Int = when (key) {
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
}

/**
 * Optical Liquid Glass container holding a crisp offline AI brand VectorDrawable.
 * Automatically adapts foreground contrast and specular highlights to Light, Dark, and AMOLED themes.
 */
@Composable
fun ModelBrandGlassContainer(
    brandKey: ModelBrandIconResolver.BrandKey,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    active: Boolean = false
) {
    val g = LocalKotoGlass.current
    val shape = RoundedCornerShape(size * 0.30f)
    val bgBrush = if (active) {
        Brush.linearGradient(
            colors = listOf(
                g.buttonPrimaryBg,
                g.buttonPrimaryBg.copy(alpha = 0.84f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                if (g.isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.92f),
                if (g.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFDCE2E8).copy(alpha = 0.55f)
            )
        )
    }
    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            if (active) g.glassHighlight else g.glassHighlight.copy(alpha = 0.9f),
            g.glassBorder
        )
    )
    val tint = if (active) g.buttonPrimaryFg else g.textPrimary

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bgBrush)
            .border(0.9.dp, borderBrush, shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = ModelBrandIconResolver.drawableResFor(brandKey)),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}
