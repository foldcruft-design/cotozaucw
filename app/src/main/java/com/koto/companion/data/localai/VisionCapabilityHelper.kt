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
        return when (provider) {
            AiProviderType.GEMINI -> true
            AiProviderType.OPENAI -> m.contains("gpt-4o") || m.contains("gpt-4.1") || m.contains("o4") || m.contains("o3") || m.contains("vision") || m.contains("gpt-5")
            AiProviderType.ANTHROPIC -> m.contains("claude-3") || m.contains("claude-4") || m.contains("sonnet") || m.contains("opus") || m.contains("haiku")
            AiProviderType.MISTRAL -> m.contains("pixtral")
            AiProviderType.OPENROUTER -> m.contains("vision") || m.contains("vl") || m.contains("gpt-4o") || m.contains("gemini") || m.contains("claude")
            AiProviderType.XAI -> m.contains("vision") || m.contains("grok-2-vision")
            AiProviderType.QWEN -> m.contains("vl")
            AiProviderType.GROQ -> m.contains("vision") || m.contains("llama-4")
            AiProviderType.DEEPSEEK -> m.contains("vl")
            AiProviderType.CUSTOM -> m.contains("vision") || m.contains("vl") || m.contains("llava") || m.contains("gemma-3")
        }
    }

    fun unsupportedImageMessage(modelLabel: String, isLocal: Boolean): String {
        val scope = if (isLocal) "локальная текстовая модель" else "выбранная модель"
        return "⚠️ $modelLabel ($scope) не поддерживает анализ изображений и фотографий. " +
            "Уберите вложение или переключитесь на мультимодальную модель с поддержкой зрения (например, Google Gemini, GPT-4o, Claude или Qwen-VL)."
    }
}
