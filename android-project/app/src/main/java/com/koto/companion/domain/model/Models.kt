package com.koto.companion.domain.model

import kotlinx.serialization.Serializable

enum class AiProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val supportsCustomBaseUrl: Boolean,
    val defaultModelHint: String,
    val documentationUrl: String,
    val apiFormat: ApiFormat
) {
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "gpt-4o-mini",
        documentationUrl = "https://platform.openai.com/docs/api-reference",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        supportsCustomBaseUrl = false,
        defaultModelHint = "gemini-2.5-flash",
        documentationUrl = "https://ai.google.dev/gemini-api/docs",
        apiFormat = ApiFormat.GOOGLE_GEMINI
    ),
    ANTHROPIC(
        displayName = "Anthropic Claude",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        supportsCustomBaseUrl = false,
        defaultModelHint = "claude-3-5-sonnet-20241022",
        documentationUrl = "https://docs.anthropic.com/en/api/messages",
        apiFormat = ApiFormat.ANTHROPIC_MESSAGES
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com",
        supportsCustomBaseUrl = true,
        defaultModelHint = "deepseek-chat",
        documentationUrl = "https://api-docs.deepseek.com/",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    MISTRAL(
        displayName = "Mistral AI",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "mistral-small-latest",
        documentationUrl = "https://docs.mistral.ai/api/",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "llama-3.3-70b-versatile",
        documentationUrl = "https://console.groq.com/docs/api-reference",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "openrouter/auto",
        documentationUrl = "https://openrouter.ai/docs/api-reference/overview",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    XAI(
        displayName = "xAI",
        defaultBaseUrl = "https://api.x.ai/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "grok-2-latest",
        documentationUrl = "https://docs.x.ai/api",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    QWEN(
        displayName = "Qwen (DashScope)",
        defaultBaseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "qwen-plus",
        documentationUrl = "https://www.alibabacloud.com/help/en/model-studio/compatibility-of-openai-with-dashscope",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    CUSTOM(
        displayName = "Пользовательский OpenAI API",
        defaultBaseUrl = "http://10.0.2.2:11434/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "custom-model",
        documentationUrl = "https://platform.openai.com/docs/api-reference/chat",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    )
}

enum class ApiFormat {
    OPENAI_COMPATIBLE,
    GOOGLE_GEMINI,
    ANTHROPIC_MESSAGES
}

@Serializable
data class GenerationParams(
    val temperature: Float = 0.7f,
    val maxTokens: Int = 1024,
    val topP: Float = 0.95f
)

data class ProviderConfig(
    val type: AiProviderType,
    val apiKey: String = "",
    val baseUrl: String = type.defaultBaseUrl,
    val selectedModel: String = "",
    val availableModels: List<String> = emptyList(),
    val params: GenerationParams = GenerationParams()
)

sealed interface AiStreamEvent {
    data class Delta(val text: String) : AiStreamEvent
    data object Completed : AiStreamEvent
    data class Failed(
        val message: String,
        val httpCode: Int? = null,
        val retryAfterSeconds: Int? = null
    ) : AiStreamEvent
}

data class ChatAttachment(
    val displayName: String,
    val mimeType: String,
    val base64Data: String
)

data class PromptMessage(
    val role: String,
    val text: String,
    val attachments: List<ChatAttachment> = emptyList()
)

enum class MemoryCategory(val label: String) {
    PREFERENCE("Предпочтения"),
    FACT("О пользователе"),
    INSTRUCTION("Инструкции ИИ"),
    CHARACTER("Характер Koto")
}

enum class MascotState(val label: String) {
    IDLE_BREATHING("Дыхание"),
    BLINK("Моргание"),
    EAR_WIGGLE("Уши"),
    HEAD_TILT("Наклон головы"),
    SLEEP("Сон"),
    WAKE("Пробуждение"),
    YAWN("Зевание"),
    JOY("Радость"),
    SURPRISE("Удивление"),
    CURIOUS("Любопытство"),
    CONFUSED("Замешательство"),
    SAD("Грусть"),
    THINKING("Размышление"),
    STRETCH("Потягивание"),
    WALK("Ходьба"),
    TAP_REACT("Реакция на нажатие"),
    GAZE_TRACK("Слежение за пальцем"),
    PURR("Мурлыканье")
}

enum class MascotPose {
    FRONT,
    THREE_QUARTER_RIGHT,
    THREE_QUARTER_LEFT,
    SIDE_RIGHT,
    SIDE_LEFT,
    BACK,
    BACK_THREE_QUARTER
}

enum class PendingToolKind(val label: String) {
    DELETE_FILE("Удаление файла"),
    MOVE_FILE("Перемещение файла"),
    RENAME_FILE("Переименование файла"),
    COPY_FILE("Копирование файла"),
    DELETE_MEMORY("Удаление памяти")
}

data class PendingConfirmation(
    val id: String,
    val kind: PendingToolKind,
    val title: String,
    val description: String,
    val onConfirmAction: String,
    val targetUri: String? = null,
    val extraParam: String? = null
)

data class OverlaySettings(
    val enabled: Boolean = false,
    val scale: Float = 0.85f,
    val opacity: Float = 0.96f,
    val snapToEdge: Boolean = true,
    val sleepWhenIdle: Boolean = true,
    val disableOnFullscreen: Boolean = true,
    val batterySaver: Boolean = false
)

data class VoiceSettings(
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.05f,
    val voiceName: String = "",
    val ttsEnabled: Boolean = true,
    val micEnabled: Boolean = true
)

enum class AppThemeMode(val label: String) {
    SYSTEM("Системная"),
    LIGHT("Светлая"),
    DARK("Тёмная")
}

data class PrivacySettings(
    val includeMemoryInPrompts: Boolean = false,
    val includeNotesInPrompts: Boolean = false,
    val includeTasksInPrompts: Boolean = false
)
