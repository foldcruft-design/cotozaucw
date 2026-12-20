package com.koto.companion.data.localai

import kotlinx.serialization.Serializable

@Serializable
enum class ModelPurpose(val label: String) {
    FAST("Быстрые задачи"),
    GENERAL("Универсальный чат"),
    CODING("Код и проекты"),
    REASONING("Сложный анализ")
}

@Serializable
enum class RussianSupport(val label: String) {
    EXCELLENT("Отлично"),
    GOOD("Хорошо"),
    BASIC("Базовая")
}

@Serializable
enum class CompatibilityLevel(val label: String) {
    OPTIMAL("Оптимально"),
    COMPATIBLE("Совместимо"),
    TIGHT("Впритык по RAM"),
    TOO_LARGE("Слишком тяжёлая")
}

@Serializable
data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val family: String,
    val developer: String,
    val paramCountLabel: String,
    val quantization: String,
    val fileSizeBytes: Long,
    val estimatedRamMb: Long,
    val purpose: ModelPurpose,
    val russianSupport: RussianSupport,
    val license: String,
    val templateFamily: String, // "chatml" | "llama3" | "deepseek" | "gemma"
    val defaultCtx: Int,
    val fileName: String,
    val downloadUrl: String,
    val expectedSha256: String = "",
    val minLlamaTag: String = "b5401",
    val supportsVision: Boolean = false,
    val supportsThinkingToggle: Boolean = false,
    val defaultTemperature: Float = 0.65f,
    val defaultTopP: Float = 0.85f,
    val defaultTopK: Int = 20,
    val defaultMinP: Float = 0.05f,
    val defaultRepeatPenalty: Float = 1.1f,
    val defaultMaxTokens: Int = 768,
    val shortNote: String
) {
    fun isQwen3(): Boolean = family.equals("Qwen3", ignoreCase = true) || id.startsWith("qwen3", ignoreCase = true)
    fun isDeepSeekR1(): Boolean = family.contains("DeepSeek-R1", ignoreCase = true) || id.startsWith("deepseek-r1", ignoreCase = true)

    /**
     * Returns tuned per-model sampling parameters matching official model cards
     * (e.g. Qwen3 non-thinking: temp 0.7 / top_p 0.8 / top_k 20; thinking: temp 0.6 / top_p 0.95).
     */
    fun recommendedSampling(
        enableThinking: Boolean,
        responseStyle: com.koto.companion.domain.model.ResponseStyle = com.koto.companion.domain.model.ResponseStyle.NORMAL
    ): LocalSamplingConfig {
        val baseMax = (defaultMaxTokens * responseStyle.maxTokensMultiplier).toInt()
        return if (enableThinking && (supportsThinkingToggle || isQwen3() || isDeepSeekR1())) {
            LocalSamplingConfig(
                temperature = if (isQwen3()) 0.6f else defaultTemperature.coerceAtMost(0.65f),
                topP = 0.95f,
                topK = if (isQwen3()) 20 else defaultTopK,
                minP = 0.0f,
                repeatPenalty = 1.05f,
                maxTokens = (baseMax + 512).coerceIn(512, 2048)
            )
        } else {
            LocalSamplingConfig(
                temperature = defaultTemperature,
                topP = defaultTopP,
                topK = defaultTopK,
                minP = defaultMinP,
                repeatPenalty = defaultRepeatPenalty,
                maxTokens = baseMax.coerceIn(192, 1600)
            )
        }
    }
}

data class LocalSamplingConfig(
    val temperature: Float,
    val topP: Float,
    val topK: Int,
    val minP: Float,
    val repeatPenalty: Float,
    val maxTokens: Int
)

/**
 * Curated catalog of open-weight GGUF models verified for llama.cpp b5401+ (incl. Qwen3).
 * Zero model weights are bundled in the APK — users download directly over HTTPS
 * or import their own .gguf files via Storage Access Framework.
 * Note: estimatedRamMb includes weights + F16 KV cache + runtime scratch buffers.
 */
object LocalModelCatalog {

    val allowedDownloadHosts = setOf(
        "huggingface.co",
        "cdn-lfs.huggingface.co",
        "cdn-lfs-us-1.huggingface.co",
        "cdn-lfs-eu-1.huggingface.co"
    )

    val entries: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "qwen3-0.6b-q4km",
            displayName = "Qwen3 0.6B Instruct",
            family = "Qwen3",
            developer = "Alibaba Qwen",
            paramCountLabel = "0.6B",
            quantization = "Q4_K_M",
            fileSizeBytes = 397_000_000L,
            estimatedRamMb = 900L,
            purpose = ModelPurpose.FAST,
            russianSupport = RussianSupport.GOOD,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 4096,
            fileName = "Qwen3-0.6B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.7f,
            defaultTopP = 0.8f,
            defaultTopK = 20,
            defaultMinP = 0.05f,
            defaultRepeatPenalty = 1.15f,
            defaultMaxTokens = 640,
            shortNote = "Сверхбыстрая текстовая модель (без анализа фото) для заметок, вопросов и мгновенного отклика."
        ),
        LocalModelSpec(
            id = "qwen3-1.7b-q4km",
            displayName = "Qwen3 1.7B Instruct",
            family = "Qwen3",
            developer = "Alibaba Qwen",
            paramCountLabel = "1.7B",
            quantization = "Q4_K_M",
            fileSizeBytes = 1_110_000_000L,
            estimatedRamMb = 1900L,
            purpose = ModelPurpose.FAST,
            russianSupport = RussianSupport.EXCELLENT,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 4096,
            fileName = "Qwen3-1.7B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.7f,
            defaultTopP = 0.8f,
            defaultTopK = 20,
            defaultMinP = 0.05f,
            defaultRepeatPenalty = 1.12f,
            defaultMaxTokens = 832,
            shortNote = "Отличный баланс скорости и качества на русском языке для повседневных задач."
        ),
        LocalModelSpec(
            id = "qwen3-4b-q4km",
            displayName = "Qwen3 4B Instruct",
            family = "Qwen3",
            developer = "Alibaba Qwen",
            paramCountLabel = "4B",
            quantization = "Q4_K_M",
            fileSizeBytes = 2_500_000_000L,
            estimatedRamMb = 3600L,
            purpose = ModelPurpose.GENERAL,
            russianSupport = RussianSupport.EXCELLENT,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 4096,
            fileName = "Qwen3-4B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.7f,
            defaultTopP = 0.8f,
            defaultTopK = 20,
            defaultMinP = 0.05f,
            defaultRepeatPenalty = 1.08f,
            defaultMaxTokens = 1024,
            shortNote = "Рекомендуемая универсальная модель для OnePlus Ace 3 (16 ГБ)."
        ),
        LocalModelSpec(
            id = "qwen3-8b-q4km",
            displayName = "Qwen3 8B Instruct",
            family = "Qwen3",
            developer = "Alibaba Qwen",
            paramCountLabel = "8B",
            quantization = "Q4_K_M",
            fileSizeBytes = 5_030_000_000L,
            estimatedRamMb = 6400L,
            purpose = ModelPurpose.REASONING,
            russianSupport = RussianSupport.EXCELLENT,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 4096,
            fileName = "Qwen3-8B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3-8B-GGUF/resolve/main/Qwen3-8B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.7f,
            defaultTopP = 0.8f,
            defaultTopK = 20,
            defaultMinP = 0.05f,
            defaultRepeatPenalty = 1.06f,
            defaultMaxTokens = 1152,
            shortNote = "Высокое качество анализа, планирования и русского текста на 16 ГБ RAM."
        ),
        LocalModelSpec(
            id = "qwen3-14b-q4km",
            displayName = "Qwen3 14B Instruct",
            family = "Qwen3",
            developer = "Alibaba Qwen",
            paramCountLabel = "14B",
            quantization = "Q4_K_M",
            fileSizeBytes = 9_000_000_000L,
            estimatedRamMb = 10_600L,
            purpose = ModelPurpose.REASONING,
            russianSupport = RussianSupport.EXCELLENT,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 2048,
            fileName = "Qwen3-14B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3-14B-GGUF/resolve/main/Qwen3-14B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.65f,
            defaultTopP = 0.8f,
            defaultTopK = 20,
            defaultMinP = 0.05f,
            defaultRepeatPenalty = 1.05f,
            defaultMaxTokens = 1024,
            shortNote = "Тяжёлая флагманская модель. Требует свободного запаса RAM на 16 ГБ устройствах."
        ),
        LocalModelSpec(
            id = "qwen25-coder-1.5b-q5km",
            displayName = "Qwen2.5-Coder 1.5B",
            family = "Qwen2.5-Coder",
            developer = "Alibaba Qwen",
            paramCountLabel = "1.5B",
            quantization = "Q5_K_M",
            fileSizeBytes = 1_160_000_000L,
            estimatedRamMb = 1950L,
            purpose = ModelPurpose.CODING,
            russianSupport = RussianSupport.GOOD,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 4096,
            fileName = "qwen2.5-coder-1.5b-instruct-q5_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/main/qwen2.5-coder-1.5b-instruct-q5_k_m.gguf",
            supportsVision = false,
            defaultTemperature = 0.25f,
            defaultTopP = 0.9f,
            defaultTopK = 40,
            defaultRepeatPenalty = 1.05f,
            defaultMaxTokens = 1024,
            shortNote = "Компактный помощник для Kotlin, Python, JS/HTML и быстрых правок кода."
        ),
        LocalModelSpec(
            id = "qwen25-coder-7b-q4km",
            displayName = "Qwen2.5-Coder 7B",
            family = "Qwen2.5-Coder",
            developer = "Alibaba Qwen",
            paramCountLabel = "7B",
            quantization = "Q4_K_M",
            fileSizeBytes = 4_680_000_000L,
            estimatedRamMb = 6000L,
            purpose = ModelPurpose.CODING,
            russianSupport = RussianSupport.EXCELLENT,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 4096,
            fileName = "qwen2.5-coder-7b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-7B-Instruct-GGUF/resolve/main/qwen2.5-coder-7b-instruct-q4_k_m.gguf",
            supportsVision = false,
            defaultTemperature = 0.2f,
            defaultTopP = 0.9f,
            defaultTopK = 40,
            defaultRepeatPenalty = 1.05f,
            defaultMaxTokens = 1280,
            shortNote = "Основная модель программирования для Koto Workspace и генерации проектов."
        ),
        LocalModelSpec(
            id = "qwen25-coder-14b-q4km",
            displayName = "Qwen2.5-Coder 14B",
            family = "Qwen2.5-Coder",
            developer = "Alibaba Qwen",
            paramCountLabel = "14B",
            quantization = "Q4_K_M",
            fileSizeBytes = 8_990_000_000L,
            estimatedRamMb = 10_500L,
            purpose = ModelPurpose.CODING,
            russianSupport = RussianSupport.EXCELLENT,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 2048,
            fileName = "qwen2.5-coder-14b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-14B-Instruct-GGUF/resolve/main/qwen2.5-coder-14b-instruct-q4_k_m.gguf",
            supportsVision = false,
            defaultTemperature = 0.2f,
            defaultTopP = 0.9f,
            defaultTopK = 40,
            defaultRepeatPenalty = 1.05f,
            defaultMaxTokens = 1280,
            shortNote = "Продвинутый рефакторинг и архитектура; включать только с запасом RAM."
        ),
        LocalModelSpec(
            id = "smollm3-3b-q4km",
            displayName = "SmolLM3 3B",
            family = "SmolLM3",
            developer = "HuggingFaceTB",
            paramCountLabel = "3B",
            quantization = "Q4_K_M",
            fileSizeBytes = 1_920_000_000L,
            estimatedRamMb = 2900L,
            purpose = ModelPurpose.GENERAL,
            russianSupport = RussianSupport.GOOD,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 4096,
            fileName = "SmolLM3-3B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/ggml-org/SmolLM3-3B-GGUF/resolve/main/SmolLM3-3B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.65f,
            defaultTopP = 0.9f,
            defaultTopK = 40,
            defaultRepeatPenalty = 1.1f,
            defaultMaxTokens = 896,
            shortNote = "Экономичная модель с длинным контекстом и открытыми весами Apache-2.0."
        ),
        LocalModelSpec(
            id = "deepseek-r1-distill-1.5b-q4km",
            displayName = "DeepSeek-R1-Distill 1.5B",
            family = "DeepSeek-R1-Distill",
            developer = "DeepSeek / Qwen",
            paramCountLabel = "1.5B",
            quantization = "Q4_K_M",
            fileSizeBytes = 1_120_000_000L,
            estimatedRamMb = 1900L,
            purpose = ModelPurpose.REASONING,
            russianSupport = RussianSupport.GOOD,
            license = "MIT",
            templateFamily = "deepseek",
            defaultCtx = 4096,
            fileName = "DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/DeepSeek-R1-Distill-Qwen-1.5B-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.6f,
            defaultTopP = 0.95f,
            defaultTopK = 40,
            defaultRepeatPenalty = 1.08f,
            defaultMaxTokens = 1024,
            shortNote = "Компактная модель рассуждений для пошагового планирования задач."
        ),
        LocalModelSpec(
            id = "deepseek-r1-distill-7b-q4km",
            displayName = "DeepSeek-R1-Distill 7B",
            family = "DeepSeek-R1-Distill",
            developer = "DeepSeek / Qwen",
            paramCountLabel = "7B",
            quantization = "Q4_K_M",
            fileSizeBytes = 4_680_000_000L,
            estimatedRamMb = 6000L,
            purpose = ModelPurpose.REASONING,
            russianSupport = RussianSupport.EXCELLENT,
            license = "MIT",
            templateFamily = "deepseek",
            defaultCtx = 4096,
            fileName = "DeepSeek-R1-Distill-Qwen-7B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/DeepSeek-R1-Distill-Qwen-7B-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-7B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.6f,
            defaultTopP = 0.95f,
            defaultTopK = 40,
            defaultRepeatPenalty = 1.05f,
            defaultMaxTokens = 1152,
            shortNote = "Глубокое пошаговое рассуждение и поиск ошибок в сложных проектах."
        ),
        LocalModelSpec(
            id = "deepseek-r1-distill-8b-q4km",
            displayName = "DeepSeek-R1-Distill Llama 8B",
            family = "DeepSeek-R1-Distill",
            developer = "DeepSeek / Meta",
            paramCountLabel = "8B",
            quantization = "Q4_K_M",
            fileSizeBytes = 4_920_000_000L,
            estimatedRamMb = 6300L,
            purpose = ModelPurpose.REASONING,
            russianSupport = RussianSupport.GOOD,
            license = "MIT",
            templateFamily = "deepseek",
            defaultCtx = 4096,
            fileName = "DeepSeek-R1-Distill-Llama-8B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/DeepSeek-R1-Distill-Llama-8B-GGUF/resolve/main/DeepSeek-R1-Distill-Llama-8B-Q4_K_M.gguf",
            supportsVision = false,
            supportsThinkingToggle = true,
            defaultTemperature = 0.6f,
            defaultTopP = 0.95f,
            defaultTopK = 40,
            defaultRepeatPenalty = 1.05f,
            defaultMaxTokens = 1152,
            shortNote = "Альтернативная ветка на базе Llama-3 8B для логических и инженерных задач."
        )
    )

    fun findById(id: String): LocalModelSpec? = entries.firstOrNull { it.id == id }

    fun evaluateCompatibility(estimatedRamMb: Long, safeBudgetMb: Long): CompatibilityLevel {
        return when {
            estimatedRamMb <= (safeBudgetMb * 0.60).toLong() -> CompatibilityLevel.OPTIMAL
            estimatedRamMb <= (safeBudgetMb * 0.85).toLong() -> CompatibilityLevel.COMPATIBLE
            estimatedRamMb <= safeBudgetMb -> CompatibilityLevel.TIGHT
            else -> CompatibilityLevel.TOO_LARGE
        }
    }

    fun formatSize(bytes: Long): String {
        val gb = bytes / 1_073_741_824.0
        return if (gb >= 1.0) String.format(java.util.Locale.US, "%.2f ГБ", gb)
        else "${bytes / (1024L * 1024L)} МБ"
    }
}
