package com.koto.companion.domain.model

import kotlinx.serialization.Serializable

enum class AiProviderType(
    val displayName: String,
    val shortCode: String,
    val defaultBaseUrl: String,
    val supportsCustomBaseUrl: Boolean,
    val defaultModelHint: String,
    val documentationUrl: String,
    val apiFormat: ApiFormat
) {
    OPENAI(
        displayName = "OpenAI",
        shortCode = "OAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "gpt-4o-mini",
        documentationUrl = "https://platform.openai.com/docs/api-reference",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    GEMINI(
        displayName = "Google Gemini",
        shortCode = "GMN",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        supportsCustomBaseUrl = false,
        defaultModelHint = "gemini-2.5-flash",
        documentationUrl = "https://ai.google.dev/gemini-api/docs",
        apiFormat = ApiFormat.GOOGLE_GEMINI
    ),
    ANTHROPIC(
        displayName = "Anthropic Claude",
        shortCode = "ANT",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        supportsCustomBaseUrl = false,
        defaultModelHint = "claude-3-5-sonnet-20241022",
        documentationUrl = "https://docs.anthropic.com/en/api/messages",
        apiFormat = ApiFormat.ANTHROPIC_MESSAGES
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        shortCode = "DSK",
        defaultBaseUrl = "https://api.deepseek.com",
        supportsCustomBaseUrl = true,
        defaultModelHint = "deepseek-chat",
        documentationUrl = "https://api-docs.deepseek.com/",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    MISTRAL(
        displayName = "Mistral AI",
        shortCode = "MST",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "mistral-small-latest",
        documentationUrl = "https://docs.mistral.ai/api/",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    GROQ(
        displayName = "Groq",
        shortCode = "GRQ",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "llama-3.3-70b-versatile",
        documentationUrl = "https://console.groq.com/docs/api-reference",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        shortCode = "OR",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "openrouter/auto",
        documentationUrl = "https://openrouter.ai/docs/api-reference/overview",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    XAI(
        displayName = "xAI",
        shortCode = "XAI",
        defaultBaseUrl = "https://api.x.ai/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "grok-2-latest",
        documentationUrl = "https://docs.x.ai/api",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    QWEN(
        displayName = "Qwen (DashScope)",
        shortCode = "QWN",
        defaultBaseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
        supportsCustomBaseUrl = true,
        defaultModelHint = "qwen-plus",
        documentationUrl = "https://www.alibabacloud.com/help/en/model-studio/compatibility-of-openai-with-dashscope",
        apiFormat = ApiFormat.OPENAI_COMPATIBLE
    ),
    CUSTOM(
        displayName = "Пользовательский API",
        shortCode = "API",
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

enum class ProviderConnectionStatus(val label: String, val isReady: Boolean = false, val isError: Boolean = false) {
    NOT_CONFIGURED("Не настроен"),
    CONFIGURED("Настроен", isReady = true),
    VERIFIED("Соединение проверено", isReady = true),
    SELECTED("Выбран", isReady = true),
    ACTIVE_NOW("Используется сейчас", isReady = true),
    ERROR("Ошибка подключения", isError = true)
}

data class ProviderSummary(
    val type: AiProviderType,
    val configured: Boolean,
    val model: String,
    val baseUrl: String,
    val isActive: Boolean,
    val connectionStatus: ProviderConnectionStatus = when {
        isActive && configured -> ProviderConnectionStatus.ACTIVE_NOW
        configured -> ProviderConnectionStatus.CONFIGURED
        else -> ProviderConnectionStatus.NOT_CONFIGURED
    },
    val lastError: String? = null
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

/**
 * Clean natural mascot states rendered exclusively via exact reference sprites
 * and proportional organic motion — zero drawn primitives over Koto's face.
 */
enum class MascotState(val label: String) {
    IDLE_BREATHING("Спокойно"),
    BLINK("Отдых"),
    EAR_WIGGLE("Слушает"),
    HEAD_TILT("Интерес"),
    SLEEP("Спит"),
    WAKE("Просыпается"),
    YAWN("Зевает"),
    JOY("Радуется"),
    SURPRISE("Удивление"),
    CURIOUS("Любопытство"),
    CONFUSED("Уточняет"),
    SAD("Грустит"),
    THINKING("Думает"),
    STRETCH("Потягивается"),
    WALK("Гуляет"),
    TAP_REACT("Привет"),
    GAZE_TRACK("Смотрит"),
    PURR("Мурлычет")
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
    DELETE_MEMORY("Удаление памяти"),
    CREATE_CALENDAR("Добавление события")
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

enum class WalkFrequency(val label: String, val minPauseMs: Long, val maxPauseMs: Long) {
    OFF("Выкл", Long.MAX_VALUE, Long.MAX_VALUE),
    RARE("Редко", 16_000L, 28_000L),
    NORMAL("Обычно", 6_000L, 12_000L),
    ACTIVE("Активно", 2_500L, 5_500L)
}

data class OverlaySettings(
    val enabled: Boolean = false,
    val scale: Float = 0.92f,
    val opacity: Float = 1.0f,
    val snapToEdge: Boolean = false,
    val autonomousWalk: Boolean = true,
    val sleepWhenIdle: Boolean = true,
    val disableOnFullscreen: Boolean = true,
    val batterySaver: Boolean = false,
    val smartGameMode: Boolean = true,
    val excludedPackages: Set<String> = emptySet(),
    val homeScreenOnly: Boolean = false,
    val nightModeEnabled: Boolean = true,
    val nightStartHour: Int = 23,
    val nightEndHour: Int = 7,
    val sleepOnScreenOff: Boolean = true,
    val autoBatterySaver: Boolean = true,
    val lowBatteryThreshold: Int = 20,
    val respectDnd: Boolean = true,
    val walkFrequency: WalkFrequency = WalkFrequency.NORMAL,
    val proactiveHintsEnabled: Boolean = true,
    val savedPosX: Int = -1,
    val savedPosY: Int = -1
)

data class VoiceSettings(
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val voiceName: String = "",
    val ttsEnabled: Boolean = true,
    val micEnabled: Boolean = true
)

enum class AppThemeMode(val label: String) {
    SYSTEM("Адаптивная"),
    LIGHT("Light Crystal"),
    DARK("Dark Liquid"),
    AMOLED("Pure AMOLED")
}

enum class GlassBackgroundPreset(val label: String, val isDarkPreferred: Boolean) {
    SILVER_ABSTRACT("Серебро", false),
    FLORAL_MACRO("Цветы", false),
    DARK_FOREST("Лес", true),
    WATER_REFLECTIONS("Вода", true),
    MONO_MINIMAL("Ч/Б", true),
    NATURE_GRADIENT("Природа", false),
    ADAPTIVE_GRADIENT("Градиент", false),
    CUSTOM_GALLERY("Галерея", false)
}

@Serializable
data class LiquidGlassSettings(
    val blurIntensity: Float = DEFAULT_BLUR_INTENSITY,
    val glassOpacity: Float = DEFAULT_GLASS_OPACITY,
    val specularIntensity: Float = DEFAULT_SPECULAR_INTENSITY,
    val refractionStrength: Float = DEFAULT_REFRACTION_STRENGTH,
    val lensThickness: Float = DEFAULT_LENS_THICKNESS,
    val saturation: Float = DEFAULT_SATURATION,
    val dispersionStrength: Float = DEFAULT_DISPERSION_STRENGTH,
    val prismRainbowsEnabled: Boolean = true,
    val materialPreset: String = DEFAULT_MATERIAL_PRESET,
    val backgroundPreset: String = DEFAULT_BACKGROUND_PRESET,
    val customBackgroundPath: String = "",
    val backgroundDimAlpha: Float = DEFAULT_BACKGROUND_DIM,
    val animationsEnabled: Boolean = true,
    val batterySaverEffects: Boolean = false,
    val highContrast: Boolean = false,
    val reducedTransparency: Boolean = false,
    val reducedMotion: Boolean = false,
    val qualityPreference: String = DEFAULT_QUALITY_PREF
) {
    fun normalized(): LiquidGlassSettings = copy(
        blurIntensity = blurIntensity.coerceIn(MIN_BLUR_INTENSITY, MAX_BLUR_INTENSITY),
        glassOpacity = glassOpacity.coerceIn(MIN_GLASS_OPACITY, MAX_GLASS_OPACITY),
        specularIntensity = specularIntensity.coerceIn(MIN_SPECULAR_INTENSITY, MAX_SPECULAR_INTENSITY),
        refractionStrength = refractionStrength.coerceIn(MIN_REFRACTION_STRENGTH, MAX_REFRACTION_STRENGTH),
        lensThickness = lensThickness.coerceIn(MIN_LENS_THICKNESS, MAX_LENS_THICKNESS),
        saturation = saturation.coerceIn(MIN_SATURATION, MAX_SATURATION),
        dispersionStrength = dispersionStrength.coerceIn(MIN_DISPERSION_STRENGTH, MAX_DISPERSION_STRENGTH),
        backgroundDimAlpha = backgroundDimAlpha.coerceIn(MIN_BACKGROUND_DIM, MAX_BACKGROUND_DIM),
        materialPreset = materialPreset.uppercase().takeIf {
            it in VALID_MATERIAL_PRESETS
        } ?: DEFAULT_MATERIAL_PRESET,
        backgroundPreset = backgroundPreset.uppercase().takeIf {
            it in VALID_BACKGROUND_PRESETS
        } ?: DEFAULT_BACKGROUND_PRESET,
        qualityPreference = qualityPreference.uppercase().takeIf {
            it in VALID_QUALITY_PREFS
        } ?: DEFAULT_QUALITY_PREF
    )

    companion object {
        const val MIN_BLUR_INTENSITY = 0.0f
        const val MAX_BLUR_INTENSITY = 1.0f
        const val DEFAULT_BLUR_INTENSITY = 0.42f

        const val MIN_GLASS_OPACITY = 0.20f
        const val MAX_GLASS_OPACITY = 1.0f
        const val DEFAULT_GLASS_OPACITY = 0.36f

        const val MIN_SPECULAR_INTENSITY = 0.0f
        const val MAX_SPECULAR_INTENSITY = 1.0f
        const val DEFAULT_SPECULAR_INTENSITY = 0.88f

        const val MIN_REFRACTION_STRENGTH = 0.0f
        const val MAX_REFRACTION_STRENGTH = 1.5f
        const val DEFAULT_REFRACTION_STRENGTH = 0.86f

        const val MIN_LENS_THICKNESS = 0.25f
        const val MAX_LENS_THICKNESS = 1.75f
        const val DEFAULT_LENS_THICKNESS = 1.0f

        const val MIN_SATURATION = 0.7f
        const val MAX_SATURATION = 1.6f
        const val DEFAULT_SATURATION = 1.24f

        const val MIN_DISPERSION_STRENGTH = 0.0f
        const val MAX_DISPERSION_STRENGTH = 1.5f
        const val DEFAULT_DISPERSION_STRENGTH = 0.82f

        const val MIN_BACKGROUND_DIM = 0.0f
        const val MAX_BACKGROUND_DIM = 0.65f
        const val DEFAULT_BACKGROUND_DIM = 0.16f

        const val DEFAULT_MATERIAL_PRESET = "PRISM"
        val VALID_MATERIAL_PRESETS = setOf("REGULAR", "CLEAR", "CRYSTAL", "PRISM", "TINTED", "AMOLED")

        const val DEFAULT_BACKGROUND_PRESET = "SILVER_ABSTRACT"
        val VALID_BACKGROUND_PRESETS = GlassBackgroundPreset.entries.map { it.name }.toSet()

        const val DEFAULT_QUALITY_PREF = "AUTO"
        val VALID_QUALITY_PREFS = setOf("AUTO", "ULTRA", "HIGH", "BALANCED", "ECO")
    }
}

@Serializable
enum class ResponseStyle(val label: String, val maxTokensMultiplier: Float, val instruction: String) {
    CONCISE(
        label = "Краткий",
        maxTokensMultiplier = 0.6f,
        instruction = "Отвечай максимально кратко и по делу: сначала прямой ответ, затем 1–2 ключевых факта без воды."
    ),
    NORMAL(
        label = "Обычный",
        maxTokensMultiplier = 1.0f,
        instruction = "Сначала давай прямой ответ, затем понятное структурированное объяснение. Адаптируй длину под сложность вопроса."
    ),
    DETAILED(
        label = "Подробный",
        maxTokensMultiplier = 1.6f,
        instruction = "Дай прямой ответ и развёрнутое объяснение с примерами, пошаговым разбором, формулами и таблицами там, где уместно."
    ),
    TECHNICAL(
        label = "Технический",
        maxTokensMultiplier = 1.5f,
        instruction = "Используй точный инженерный стиль: прямой ответ, строгие определения, формулы LaTeX, код с указанием языка, крайние случаи и таблицы параметров."
    )
}

data class PrivacySettings(
    val includeMemoryInPrompts: Boolean = false,
    val includeNotesInPrompts: Boolean = false,
    val includeTasksInPrompts: Boolean = false
)

/* --- Agent Engine Domain Models --- */

enum class ToolRiskLevel { SAFE, CONFIRM_REQUIRED }

enum class AgentStepStatus {
    PENDING,
    RUNNING,
    AWAITING_CONFIRM,
    VERIFIED,
    FAILED,
    CANCELLED
}

@Serializable
data class PlannedToolStep(
    val id: String,
    val toolName: String,
    val title: String,
    val argumentsJson: String = "{}",
    val requiresConfirmation: Boolean = false,
    val reversible: Boolean = false
)

data class AgentStepState(
    val step: PlannedToolStep,
    val status: AgentStepStatus = AgentStepStatus.PENDING,
    val outputMessage: String = "",
    val undoToken: String? = null
)

data class AgentExecutionSnapshot(
    val runId: String = "",
    val goal: String = "",
    val isRunning: Boolean = false,
    val progress: Float = 0f,
    val statusLabel: String = "",
    val steps: List<AgentStepState> = emptyList(),
    val pendingStepConfirmation: AgentStepState? = null,
    val summary: String = "",
    val error: String? = null
)

data class UndoRecord(
    val kind: String, // "delete_note" | "delete_task" | "delete_file" | "rename_file"
    val targetId: String,
    val previousValue: String = ""
)
