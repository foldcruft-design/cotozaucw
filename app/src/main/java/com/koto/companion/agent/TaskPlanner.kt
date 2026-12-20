package com.koto.companion.agent

import com.koto.companion.data.ai.AiProviderClient
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.domain.model.AiStreamEvent
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.PlannedToolStep
import com.koto.companion.domain.model.PromptMessage
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Decomposes complex user goals into structured tool execution steps.
 * Supports LLM structured JSON / Function Calling plans AND a reliable offline
 * Russian/English deterministic planner when no API key is configured.
 */
class TaskPlanner(
    private val aiClient: AiProviderClient,
    private val settingsStore: SettingsStore,
    private val vault: KeystoreVault,
    private val localEngine: com.koto.companion.data.localai.LocalInferenceEngine? = null,
    private val deviceProfiler: com.koto.companion.data.localai.DeviceProfiler? = null
) {

    suspend fun plan(goal: String, context: AgentContextSnapshot): List<PlannedToolStep> {
        val localSteps = planLocally(goal)
        if (localSteps.isNotEmpty()) return localSteps

        val localSettings = settingsStore.localAiSettingsFlow.first()
        val provider = settingsStore.activeProviderFlow.first()
        val apiKey = vault.getApiKey(provider)
        val candidates = localEngine?.getCandidates().orEmpty()
        val safeBudget = deviceProfiler?.snapshot(localSettings.performanceProfile)?.safeModelBudgetMb ?: 0L

        val route = com.koto.companion.data.localai.SmartModelRouter.selectRoute(
            prompt = goal,
            mode = localSettings.routerMode,
            downloadedModels = candidates,
            selectedManualModelId = localSettings.selectedLocalModelId,
            safeRamBudgetMb = safeBudget,
            allowCloudFallback = localSettings.allowCloudFallback,
            hasCloudKey = apiKey.isNotBlank(),
            isNetworkConnected = localSettings.routerMode != com.koto.companion.data.localai.RouterMode.OFFLINE
        )

        val systemPrompt = """
            Ты — планировщик задач Koto (в стиле Google Antigravity).
            Разбей поручение пользователя на 1–5 шагов, используя только перечисленные инструменты.
            Ответь СТРОГО валидным JSON-массивом без markdown-пояснений:
            [{"tool":"имя_инструмента","title":"краткое описание шага","args":{...}}]
            Если инструменты не нужны, верни [].

            Доступные инструменты:
            ${ToolRegistry.describeForPrompt()}
        """.trimIndent()

        val userPrompt = buildString {
            appendLine("Поручение: $goal")
            appendLine("SAF подключён: ${context.safConnected}")
            if (context.consentedTasksLines.isNotEmpty()) {
                appendLine("Задачи: ${context.consentedTasksLines.joinToString("; ")}")
            }
        }

        val sb = StringBuilder()
        when (route) {
            is com.koto.companion.data.localai.RoutingDecision.UseLocal -> {
                val engine = localEngine ?: return emptyList()
                engine.streamLocalChat(
                    modelId = route.modelId,
                    systemInstruction = systemPrompt,
                    messages = listOf(PromptMessage(role = "user", text = userPrompt)),
                    params = GenerationParams(temperature = 0.1f, maxTokens = 512, topP = 0.9f)
                ).collect { ev ->
                    if (ev is AiStreamEvent.Delta) sb.append(ev.text)
                }
            }
            is com.koto.companion.data.localai.RoutingDecision.UseCloud -> {
                if (localSettings.routerMode == com.koto.companion.data.localai.RouterMode.OFFLINE || !localSettings.allowCloudFallback) {
                    return emptyList()
                }
                val baseUrl = settingsStore.observeProviderBaseUrl(provider).first()
                val model = settingsStore.observeProviderModel(provider).first()
                aiClient.streamChat(
                    provider = provider,
                    apiKey = apiKey,
                    baseUrl = baseUrl,
                    model = model,
                    systemInstruction = systemPrompt,
                    messages = listOf(PromptMessage(role = "user", text = userPrompt)),
                    params = GenerationParams(temperature = 0.1f, maxTokens = 800, topP = 0.9f)
                ).collect { ev ->
                    if (ev is AiStreamEvent.Delta) sb.append(ev.text)
                }
            }
            is com.koto.companion.data.localai.RoutingDecision.Unavailable -> return emptyList()
        }

        return TaskPlanParser.parse(sb.toString())
    }

    fun parseJsonPlan(raw: String): List<PlannedToolStep> = TaskPlanParser.parse(raw)

    private fun planLocally(goal: String): List<PlannedToolStep> {
        val lower = goal.trim().lowercase()
        val steps = mutableListOf<PlannedToolStep>()

        fun add(tool: String, title: String, args: String) {
            val def = ToolRegistry.find(tool) ?: return
            steps.add(
                PlannedToolStep(
                    id = UUID.randomUUID().toString(),
                    toolName = tool,
                    title = title,
                    argumentsJson = args,
                    requiresConfirmation = def.riskLevel == com.koto.companion.domain.model.ToolRiskLevel.CONFIRM_REQUIRED,
                    reversible = def.reversible
                )
            )
        }

        if (lower.startsWith("заметка") || lower.contains("создай заметку") || lower.contains("запиши заметку")) {
            val text = goal.replace(Regex("(?i)(создай заметку|запиши заметку|заметка[:\\s]*)"), "").trim()
                .ifEmpty { "Новая заметка" }
            val args = buildJsonObject {
                put("title", text.take(40))
                put("content", text)
                put("folder", "Агент")
            }.toString()
            add("create_note", "Создать заметку «${text.take(28)}»", args)
        }

        if (lower.startsWith("задача") || lower.contains("добавь задачу") || lower.contains("список дел")) {
            val text = goal.replace(Regex("(?i)(добавь задачу|задача[:\\s]*|в список дел)"), "").trim()
                .ifEmpty { "Новая задача" }
            val mins = Regex("(\\d+)\\s*(мин|m)").find(lower)?.groupValues?.get(1)?.toIntOrNull()
            val args = buildJsonObject {
                put("title", text)
                if (mins != null) put("reminderMinutes", mins)
            }.toString()
            add("create_task", "Добавить задачу «${text.take(28)}»", args)
        }

        if (lower.contains("таймер") || lower.contains("напомни через")) {
            val mins = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 5
            val args = buildJsonObject {
                put("label", goal.take(60))
                put("minutes", mins.coerceIn(1, 720))
            }.toString()
            add("schedule_reminder", "Поставить таймер на $mins мин.", args)
        }

        if (lower.contains("отсортируй файлы") || lower.contains("разложи файлы")) {
            add("sort_files_by_type", "Отсортировать файлы по папкам", "{}")
        } else if (lower.contains("найди файл") || lower.contains("поиск файл")) {
            val q = goal.replace(Regex("(?i)(найди файл|поиск файлов|поиск файл)"), "").trim()
            val args = buildJsonObject { put("query", q) }.toString()
            add("search_files", "Поиск файлов «$q»", args)
        }

        if (lower.contains("создай папку")) {
            val name = goal.replace(Regex("(?i)создай папку"), "").trim().ifEmpty { "KotoFolder" }
            val args = buildJsonObject { put("name", name) }.toString()
            add("create_folder", "Создать папку «$name»", args)
        }

        if (lower.contains("календар")) {
            add("list_calendar_events", "Проверить события календаря", """{"limit":8}""")
        }

        if (lower.startsWith("открой ") || lower.contains("запусти ")) {
            val name = goal.replace(Regex("(?i)^(открой|запусти)\\s+"), "").trim()
            val args = buildJsonObject { put("appName", name) }.toString()
            add("open_app", "Открыть приложение «$name»", args)
        }

        if (lower.startsWith("найди в интернете") || lower.startsWith("поищи ")) {
            val q = goal.replace(Regex("(?i)^(найди в интернете|поищи)\\s+"), "").trim()
            val args = buildJsonObject { put("query", q) }.toString()
            add("web_search", "Поиск в интернете «$q»", args)
        }

        if (lower.contains("виджет") || lower.contains("widget")) {
            if (lower.contains("удали виджет") || lower.contains("delete widget")) {
                val q = goal.replace(Regex("(?i)(удали виджет|delete widget)"), "").trim()
                val args = buildJsonObject { put("query", q) }.toString()
                add("delete_widget", "Удалить виджет «$q»", args)
            } else {
                val args = buildJsonObject { put("prompt", goal) }.toString()
                add("create_widget", "Создать виджет Koto Glass", args)
            }
        } else if (lower.contains("чек-лист") || lower.contains("чеклист") || lower.contains("checklist")) {
            val title = goal.substringBefore(":").replace(Regex("(?i)(создай|сделай)\\s+"), "").trim().ifEmpty { "Чек-лист" }
            val args = buildJsonObject { put("title", title.take(40)) }.toString()
            add("create_checklist", "Создать чек-лист «${title.take(28)}»", args)
        } else if (lower.contains("таймер")) {
            val mins = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 5
            val args = buildJsonObject {
                put("label", goal.take(48))
                put("minutes", mins.coerceIn(1, 720))
            }.toString()
            add("create_timer", "Создать таймер-виджет на $mins мин.", args)
        } else if (lower.contains("напомни через") || lower.contains("напоминание")) {
            val mins = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 15
            val args = buildJsonObject {
                put("title", goal.take(60))
                put("minutes", mins.coerceIn(1, 1440))
            }.toString()
            add("create_reminder", "Поставить напоминание через $mins мин.", args)
        } else if (lower.contains("запланируй") || lower.contains("schedule")) {
            val mins = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 60
            val args = buildJsonObject {
                put("title", goal.take(60))
                put("inMinutes", mins.coerceIn(1, 10080))
            }.toString()
            add("schedule_task", "Запланировать задачу на $mins мин.", args)
        }

        if (lower.contains("проиндексируй проект") || lower.contains("индекс проекта")) {
            add("workspace_index", "Проиндексировать проект для RAG", "{}")
        } else if (lower.contains("дерево проекта") || lower.contains("структура проекта")) {
            add("workspace_tree", "Показать структуру проекта", """{"maxDepth":4}""")
        } else if (lower.contains("найди в проекте") || lower.contains("поиск в проекте")) {
            val q = goal.replace(Regex("(?i)(найди в проекте|поиск в проекте)"), "").trim()
            val args = buildJsonObject { put("query", q) }.toString()
            add("workspace_search", "Поиск «$q» по проекту", args)
        } else if (lower.contains("экспортируй zip") || lower.contains("собери zip") || lower.contains("архив проекта")) {
            add("workspace_export_zip", "Создать ZIP-архив проекта", """{"name":"koto-project"}""")
        } else if (lower.contains("статус модели") || lower.contains("статус llama") || lower.contains("локальная модель")) {
            add("local_model_status", "Проверить статус локального движка", "{}")
        }

        return steps
    }
}

/**
 * Stateless JSON plan parser reusable in JVM unit tests without Android context.
 */
object TaskPlanParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): List<PlannedToolStep> {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start == -1 || end <= start) return emptyList()

        return runCatching {
            val arr = json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonArray
            arr.mapNotNull { el ->
                val obj = el.jsonObject
                val name = obj["tool"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val def = ToolRegistry.find(name) ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.content ?: def.description
                val argsStr = obj["args"]?.toString() ?: "{}"
                PlannedToolStep(
                    id = UUID.randomUUID().toString(),
                    toolName = name,
                    title = title,
                    argumentsJson = argsStr,
                    requiresConfirmation = def.riskLevel == com.koto.companion.domain.model.ToolRiskLevel.CONFIRM_REQUIRED,
                    reversible = def.reversible
                )
            }
        }.getOrDefault(emptyList())
    }
}
