package com.koto.companion.data.localai

import com.koto.companion.domain.model.AiProviderType

/**
 * Pure-JVM capability detector that prevents text-only models (such as Qwen3 0.6B Instruct
 * or other bundled text GGUF models) from pretending to analyze attached images.
 */
object VisionCapabilityHelper {

    fun isImageMime(mimeType: String?): Boolean {
        if (mimeType.isNullOrBlank()) return false
        return mimeType.trim().lowercase().startsWith("image/")
    }

    fun isImageFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif", "heic", "heif")
    }

    fun supportsVisionLocal(spec: LocalModelSpec?): Boolean {
        return spec?.supportsVision == true
    }

    fun supportsVisionCloud(provider: AiProviderType, modelName: String): Boolean {
        val m = modelName.trim().lowercase()
        if (m.isEmpty()) return false
        return when (provider) {
            AiProviderType.GEMINI -> m.contains("gemini") && !m.contains("embedding") && !m.contains("aqa")
            AiProviderType.OPENAI -> m.contains("gpt-4o") || m.contains("gpt-4.1") || m.contains("gpt-4.5") || m.contains("gpt-5") || m.contains("o4") || m.contains("o3") || m.contains("vision")
            AiProviderType.ANTHROPIC -> m.contains("claude-3") || m.contains("claude-4") || m.contains("sonnet") || m.contains("opus") || m.contains("haiku")
            AiProviderType.MISTRAL -> m.contains("pixtral") || m.contains("mistral-small-3") || m.contains("mistral-medium-3")
            AiProviderType.OPENROUTER -> m.contains("vision") || m.contains("-vl") || m.contains("vl-") || m.contains("gpt-4o") || m.contains("gemini") || m.contains("claude-3") || m.contains("claude-4") || m.contains("pixtral") || m.contains("gemma-3")
            AiProviderType.XAI -> m.contains("vision") || m.contains("grok-2-vision") || m.contains("grok-4")
            AiProviderType.QWEN -> m.contains("-vl") || m.contains("vl-") || m.contains("qvq")
            AiProviderType.GROQ -> m.contains("vision") || m.contains("llama-4-scout") || m.contains("llama-4-maverick")
            AiProviderType.DEEPSEEK -> m.contains("-vl") || m.contains("vl-")
            AiProviderType.CUSTOM -> m.contains("vision") || m.contains("-vl") || m.contains("vl-") || m.contains("llava") || m.contains("minicpm-v") || m.contains("gemma-3")
        }
    }

    /**
     * Checks tool/function-calling capability on a concrete local model spec.
     * Small pure-text or base/embedding models are not assumed to support tools.
     */
    fun supportsToolsLocal(spec: LocalModelSpec?): Boolean {
        if (spec == null) return false
        val id = spec.id.lowercase()
        val fam = spec.family.lowercase()
        if (id.contains("embed") || id.contains("0.6b")) return false
        return fam.contains("qwen3") ||
            fam.contains("qwen2.5") ||
            fam.contains("llama") ||
            fam.contains("mistral") ||
            spec.purpose == ModelPurpose.CODING ||
            (spec.purpose == ModelPurpose.GENERAL && spec.estimatedRamMb >= 1800L)
    }

    /**
     * Checks tool/function-calling capability on a concrete cloud model name.
     */
    fun supportsToolsCloud(provider: AiProviderType, modelName: String): Boolean {
        val m = modelName.trim().lowercase()
        if (m.isEmpty()) return false
        if (m.contains("embedding") || m.contains("whisper") || m.contains("tts") || m.contains("dall-e") || m.contains("imagen")) {
            return false
        }
        return when (provider) {
            AiProviderType.OPENAI -> m.contains("gpt-4") || m.contains("gpt-5") || m.contains("o3") || m.contains("o4") || m.contains("gpt-3.5-turbo")
            AiProviderType.GEMINI -> m.contains("gemini-1.5") || m.contains("gemini-2") || m.contains("gemini-3")
            AiProviderType.ANTHROPIC -> m.contains("claude-3") || m.contains("claude-4") || m.contains("sonnet") || m.contains("opus") || m.contains("haiku")
            AiProviderType.DEEPSEEK -> m.contains("deepseek-chat") || m.contains("deepseek-v3")
            AiProviderType.MISTRAL -> m.contains("mistral-large") || m.contains("mistral-small") || m.contains("mistral-medium") || m.contains("codestral") || m.contains("ministral")
            AiProviderType.GROQ -> m.contains("llama-3.3") || m.contains("llama-3.1") || m.contains("llama-4") || m.contains("qwen") || m.contains("gpt-oss")
            AiProviderType.OPENROUTER -> m.contains("gpt-4") || m.contains("claude-3") || m.contains("claude-4") || m.contains("gemini-2") || m.contains("qwen") || m.contains("mistral-large") || m.contains("llama-3.3")
            AiProviderType.XAI -> m.contains("grok-2") || m.contains("grok-3") || m.contains("grok-4")
            AiProviderType.QWEN -> m.contains("qwen-plus") || m.contains("qwen-max") || m.contains("qwen-turbo") || m.contains("qwen2.5") || m.contains("qwen3")
            AiProviderType.CUSTOM -> m.contains("tools") || m.contains("function") || m.contains("qwen3") || m.contains("qwen2.5") || m.contains("llama-3.1") || m.contains("llama-3.3")
        }
    }

    fun unsupportedImageMessage(modelLabel: String, isLocal: Boolean): String {
        val scope = if (isLocal) "локальная текстовая модель" else "выбранная модель"
        return "⚠️ $modelLabel ($scope) не поддерживает анализ изображений и фотографий. " +
            "Уберите вложение или переключитесь на мультимодальную модель с поддержкой зрения (например, Google Gemini, GPT-4o, Claude или Qwen-VL)."
    }
}
