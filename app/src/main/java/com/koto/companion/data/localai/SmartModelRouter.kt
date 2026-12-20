package com.koto.companion.data.localai

import kotlinx.serialization.Serializable

@Serializable
enum class RouterMode(val label: String, val description: String) {
    OFFLINE("Offline", "Строго локально. Любые облачные запросы ИИ и поиск запрещены."),
    BALANCED("Balanced", "Умный выбор между локальными моделями; облако только по разрешению."),
    PERFORMANCE("Performance", "Крупнейшая совместимая локальная модель или облако при разрешении."),
    MANUAL("Manual", "Всегда использовать выбранную пользователем модель.")
}

enum class QueryIntentClass(val label: String) {
    SIMPLE("Простое поручение"),
    CODING("Работа с кодом"),
    REASONING("Сложный анализ"),
    GENERAL("Общий диалог")
}

data class LocalModelCandidate(
    val id: String,
    val displayName: String,
    val purpose: ModelPurpose,
    val estimatedRamMb: Long,
    val fileSizeBytes: Long,
    val isDownloaded: Boolean
)

sealed interface RoutingDecision {
    data class UseLocal(
        val modelId: String,
        val displayName: String,
        val intentClass: QueryIntentClass,
        val reason: String
    ) : RoutingDecision

    data class UseCloud(
        val intentClass: QueryIntentClass,
        val reason: String
    ) : RoutingDecision

    data class Unavailable(
        val intentClass: QueryIntentClass,
        val reason: String
    ) : RoutingDecision
}

/**
 * Pure-JVM testable Smart Model Router.
 * Strictly blocks all cloud routing whenever mode == RouterMode.OFFLINE or !allowCloudFallback.
 */
object SmartModelRouter {

    fun classify(prompt: String): QueryIntentClass {
        val l = prompt.trim().lowercase()
        val codingHits = listOf(
            "kotlin", "java", "python", "gradle", "cmake", "c++", "jni", "html", "css",
            "javascript", "typescript", "react", "compose", "github actions", "workflow",
            "diff", "refactor", "рефакторинг", "код", "скрипт", "ошибк", "баг", "компиляц",
            "функци", "класс ", "файл", "проект", "android"
        ).count { l.contains(it) }
        if (codingHits >= 1) return QueryIntentClass.CODING

        val reasoningHits = listOf(
            "проанализируй", "сравни", "почему", "архитектур", "докажи", "рассужд",
            "составь план", "разбери", "стратеги", "analyze", "compare", "reason"
        ).count { l.contains(it) }
        if (reasoningHits >= 1 || l.length > 260) return QueryIntentClass.REASONING

        if (l.length <= 72) return QueryIntentClass.SIMPLE
        return QueryIntentClass.GENERAL
    }

    fun selectRoute(
        prompt: String,
        mode: RouterMode,
        downloadedModels: List<LocalModelCandidate>,
        selectedManualModelId: String?,
        safeRamBudgetMb: Long,
        allowCloudFallback: Boolean,
        hasCloudKey: Boolean,
        isNetworkConnected: Boolean
    ): RoutingDecision {
        val intent = classify(prompt)
        val ready = downloadedModels.filter { it.isDownloaded && it.estimatedRamMb <= safeRamBudgetMb }
        val cloudUsable = mode != RouterMode.OFFLINE && allowCloudFallback && hasCloudKey && isNetworkConnected

        if (mode == RouterMode.MANUAL) {
            val manual = ready.firstOrNull { it.id == selectedManualModelId }
            if (manual != null) {
                return RoutingDecision.UseLocal(
                    modelId = manual.id,
                    displayName = manual.displayName,
                    intentClass = intent,
                    reason = "Выбрано вручную (${mode.label})"
                )
            }
            if (cloudUsable) {
                return RoutingDecision.UseCloud(intent, "Локальная модель не выбрана — переход на облако")
            }
            return RoutingDecision.Unavailable(
                intent,
                if (mode == RouterMode.OFFLINE) "Режим Offline: скачайте или импортируйте GGUF-модель"
                else "Выберите локальную модель или разрешите облачного провайдера"
            )
        }

        if (mode == RouterMode.OFFLINE) {
            val pick = pickLocalForIntent(intent, ready, preferLargest = false)
            return if (pick != null) {
                RoutingDecision.UseLocal(
                    modelId = pick.id,
                    displayName = pick.displayName,
                    intentClass = intent,
                    reason = "Offline · ${intent.label}"
                )
            } else {
                RoutingDecision.Unavailable(
                    intent,
                    "Режим Offline активен: совместимая локальная GGUF-модель не загружена"
                )
            }
        }

        // BALANCED or PERFORMANCE
        val preferLargest = mode == RouterMode.PERFORMANCE
        val pick = pickLocalForIntent(intent, ready, preferLargest = preferLargest)
        if (pick != null) {
            val isComplex = intent == QueryIntentClass.REASONING && pick.estimatedRamMb < 3500L
            if (isComplex && mode == RouterMode.PERFORMANCE && cloudUsable) {
                return RoutingDecision.UseCloud(intent, "Сложный запрос в режиме Performance — облачная модель")
            }
            return RoutingDecision.UseLocal(
                modelId = pick.id,
                displayName = pick.displayName,
                intentClass = intent,
                reason = "${mode.label} · ${intent.label}"
            )
        }

        if (cloudUsable) {
            return RoutingDecision.UseCloud(intent, "Нет локальной модели под бюджет RAM — разрешённое облако")
        }
        return RoutingDecision.Unavailable(
            intent,
            "Нет скачанной локальной модели под доступную RAM (и облако не разрешено/недоступно)"
        )
    }

    private fun pickLocalForIntent(
        intent: QueryIntentClass,
        ready: List<LocalModelCandidate>,
        preferLargest: Boolean
    ): LocalModelCandidate? {
        if (ready.isEmpty()) return null
        return when (intent) {
            QueryIntentClass.SIMPLE -> ready.minByOrNull { it.estimatedRamMb }
            QueryIntentClass.CODING -> {
                val coders = ready.filter { it.purpose == ModelPurpose.CODING }
                if (coders.isNotEmpty()) {
                    if (preferLargest) coders.maxByOrNull { it.estimatedRamMb }
                    else coders.sortedBy { it.estimatedRamMb }.lastOrNull { it.estimatedRamMb <= 6500L } ?: coders.first()
                } else {
                    if (preferLargest) ready.maxByOrNull { it.estimatedRamMb }
                    else ready.maxByOrNull { it.fileSizeBytes }
                }
            }
            QueryIntentClass.REASONING -> {
                val reasoners = ready.filter { it.purpose == ModelPurpose.REASONING }
                if (reasoners.isNotEmpty()) reasoners.maxByOrNull { it.estimatedRamMb }
                else ready.maxByOrNull { it.estimatedRamMb }
            }
            QueryIntentClass.GENERAL -> {
                if (preferLargest) ready.maxByOrNull { it.estimatedRamMb }
                else ready.sortedBy { it.estimatedRamMb }.let { sorted ->
                    sorted.firstOrNull { it.purpose == ModelPurpose.GENERAL } ?: sorted[sorted.size / 2]
                }
            }
        }
    }
}
