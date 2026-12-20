package com.koto.companion.agent

import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.NoteEntity
import com.koto.companion.data.local.TaskEntity
import com.koto.companion.domain.model.UndoRecord
import com.koto.companion.domain.tools.CalendarAndAppsHelper
import com.koto.companion.domain.tools.SafFileManager
import com.koto.companion.overlay.ProactiveAssistant
import com.koto.companion.overlay.ProactiveEventKind
import com.koto.companion.service.ReminderWorker
import com.koto.companion.widgets.KotoWidgetManager
import com.koto.companion.widgets.WidgetGlassStyle
import com.koto.companion.widgets.WidgetItem
import com.koto.companion.widgets.WidgetSpec
import com.koto.companion.widgets.WidgetSpecParser
import com.koto.companion.widgets.WidgetTemplate
import com.koto.companion.widgets.WidgetTint
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ToolExecutionResult(
    val success: Boolean,
    val message: String,
    val createdId: String? = null,
    val undo: UndoRecord? = null
)

/**
 * Safely executes verified AgentEngine tools using official Android APIs and SAF.
 * Never fabricates results — returns clear explanations for any Android limitation.
 */
class ToolExecutor(
    private val context: Context,
    private val db: KotoDatabase,
    private val safManager: SafFileManager,
    private val calendarApps: CalendarAndAppsHelper,
    private val workspaceManager: com.koto.companion.workspace.KotoWorkspaceManager? = null,
    private val localEngine: com.koto.companion.data.localai.LocalInferenceEngine? = null,
    private val deviceProfiler: com.koto.companion.data.localai.DeviceProfiler? = null,
    private val settingsStore: com.koto.companion.data.local.SettingsStore? = null
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun execute(
        toolName: String,
        argumentsJson: String,
        safTreeUri: String?
    ): ToolExecutionResult {
        val args = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
        fun str(key: String): String = args?.get(key)?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        fun intVal(key: String): Int? = args?.get(key)?.jsonPrimitive?.intOrNull

        return try {
            when (toolName) {
                "create_note" -> {
                    val title = str("title").ifEmpty { "Заметка Koto" }
                    val content = str("content").ifEmpty { title }
                    val folder = str("folder").ifEmpty { "Общие" }
                    val id = db.noteDao().upsert(NoteEntity(title = title, content = content, folder = folder))
                    ToolExecutionResult(
                        success = true,
                        message = "Создана заметка «$title».",
                        createdId = id.toString(),
                        undo = UndoRecord("delete_note", id.toString())
                    )
                }
                "list_notes" -> {
                    val q = str("query").lowercase()
                    val notes = db.noteDao().getAll().filter {
                        q.isEmpty() || it.title.lowercase().contains(q) || it.content.lowercase().contains(q)
                    }.take(8)
                    val msg = if (notes.isEmpty()) "Заметки не найдены."
                    else notes.joinToString("\n") { "• ${it.title}: ${it.content.take(60)}" }
                    ToolExecutionResult(true, msg)
                }
                "create_task" -> {
                    val title = str("title").ifEmpty { "Новая задача" }
                    val reminderMins = intVal("reminderMinutes")
                    val due = reminderMins?.let { System.currentTimeMillis() + it * 60_000L }
                    val id = db.taskDao().upsert(TaskEntity(title = title, dueAtMillis = due))
                    if (reminderMins != null && reminderMins > 0) {
                        ReminderWorker.schedule(
                            context,
                            "Koto напоминает",
                            title,
                            reminderMins * 60L,
                            uniqueName = ReminderWorker.taskUniqueName(id)
                        )
                    }
                    ToolExecutionResult(
                        success = true,
                        message = if (reminderMins != null) "Задача «$title» добавлена с таймером на $reminderMins мин."
                        else "Задача «$title» добавлена.",
                        createdId = id.toString(),
                        undo = UndoRecord("delete_task", id.toString())
                    )
                }
                "schedule_reminder" -> {
                    val mins = (intVal("minutes") ?: 5).coerceAtLeast(1)
                    val label = str("label").ifEmpty { "Таймер на $mins мин." }
                    ReminderWorker.schedule(context, "Таймер Koto", label, mins * 60L)
                    ToolExecutionResult(true, "Таймер запущен: «$label» ($mins мин.).")
                }
                "search_files" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val found = safManager.searchFiles(tree, str("query"))
                    val msg = if (found.isEmpty()) "Подходящие файлы не найдены."
                    else found.take(12).joinToString("\n") { "• ${it.name}" }
                    ToolExecutionResult(true, msg)
                }
                "read_file" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val targetName = str("fileName").lowercase()
                    val match = safManager.listDirectory(tree).firstOrNull {
                        it.name.lowercase().contains(targetName) && !it.isDirectory
                    } ?: return ToolExecutionResult(false, "Файл «${str("fileName")}» не найден в SAF-папке.")
                    val text = safManager.readTextPreview(match.uriString, match.mimeType)
                    text.fold(
                        onSuccess = { ToolExecutionResult(true, it) },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка чтения") }
                    )
                }
                "create_folder" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val name = str("name").ifEmpty { "Новая папка" }
                    safManager.createFolder(tree, name).fold(
                        onSuccess = {
                            ToolExecutionResult(true, "Папка «${it.name}» создана.", createdId = it.uriString, undo = UndoRecord("delete_file", it.uriString))
                        },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Не удалось создать папку") }
                    )
                }
                "create_text_file" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val name = str("name").ifEmpty { "document.txt" }
                    val content = str("content")
                    safManager.createTextFile(tree, name, content).fold(
                        onSuccess = {
                            ToolExecutionResult(true, "Документ «${it.name}» создан.", createdId = it.uriString, undo = UndoRecord("delete_file", it.uriString))
                        },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка создания файла") }
                    )
                }
                "rename_file" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val target = safManager.listDirectory(tree).firstOrNull {
                        it.name.lowercase().contains(str("fileName").lowercase())
                    } ?: return ToolExecutionResult(false, "Файл не найден.")
                    val newName = str("newName").ifEmpty { return ToolExecutionResult(false, "Не указано новое имя.") }
                    safManager.renameItem(target.uriString, newName).fold(
                        onSuccess = {
                            ToolExecutionResult(true, "Файл «${target.name}» переименован в «$newName».", undo = UndoRecord("rename_file", target.uriString, target.name))
                        },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка переименования") }
                    )
                }
                "copy_file" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val target = safManager.listDirectory(tree).firstOrNull {
                        it.name.lowercase().contains(str("fileName").lowercase())
                    } ?: return ToolExecutionResult(false, "Файл не найден.")
                    val folder = str("targetFolder").ifEmpty { "Копии" }
                    safManager.copyFileToFolder(target.uriString, tree, folder).fold(
                        onSuccess = { ToolExecutionResult(true, "Файл «${target.name}» скопирован в «$folder».") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка копирования") }
                    )
                }
                "move_file" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val target = safManager.listDirectory(tree).firstOrNull {
                        it.name.lowercase().contains(str("fileName").lowercase())
                    } ?: return ToolExecutionResult(false, "Файл не найден.")
                    val folder = str("targetFolder").ifEmpty { "Перемещённые" }
                    safManager.moveFileToFolder(target.uriString, tree, folder).fold(
                        onSuccess = { ToolExecutionResult(true, "Файл «${target.name}» перемещён в «$folder».") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка перемещения") }
                    )
                }
                "sort_files_by_type" -> {
                    val tree = safTreeUri ?: return noSaf()
                    safManager.sortFilesByType(tree).fold(
                        onSuccess = { ToolExecutionResult(true, it) },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка сортировки") }
                    )
                }
                "delete_file" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val target = safManager.listDirectory(tree).firstOrNull {
                        it.name.lowercase().contains(str("fileName").lowercase())
                    } ?: return ToolExecutionResult(false, "Файл не найден.")
                    safManager.deleteItem(target.uriString).fold(
                        onSuccess = { ToolExecutionResult(true, "Файл «${target.name}» удалён.") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка удаления") }
                    )
                }
                "ocr_image" -> {
                    ToolExecutionResult(
                        false,
                        "Для точного OCR (включая кириллицу) прикрепите изображение в чате при активной vision-модели ИИ (Gemini / GPT-4o / Claude). Офлайн-распознавание кириллицы без дополнительной модели весом ~40 МБ недоступно."
                    )
                }
                "list_calendar_events" -> {
                    val events = calendarApps.getUpcomingEvents(intVal("limit") ?: 8)
                    if (events.isEmpty()) ToolExecutionResult(true, "Ближайших событий не найдено.")
                    else {
                        val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.forLanguageTag("ru"))
                        val lines = events.joinToString("\n") { "• ${it.title} (${fmt.format(Date(it.startMillis))})" }
                        ToolExecutionResult(true, lines)
                    }
                }
                "create_calendar_event" -> {
                    val title = str("title").ifEmpty { "Событие Koto" }
                    val inMins = intVal("inMinutes") ?: 60
                    val dur = intVal("durationMinutes") ?: 60
                    val start = System.currentTimeMillis() + inMins * 60_000L
                    calendarApps.insertEvent(title, start, dur).fold(
                        onSuccess = { ToolExecutionResult(true, "Событие «$title» добавлено в календарь.") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка календаря") }
                    )
                }
                "open_app" -> {
                    val query = str("appName").lowercase()
                    val app = calendarApps.getLaunchableApps().firstOrNull {
                        it.label.lowercase().contains(query) || it.packageName.lowercase() == query
                    } ?: return ToolExecutionResult(false, "Приложение «${str("appName")}» не найдено.")
                    val ok = calendarApps.launchApp(app.packageName)
                    ToolExecutionResult(ok, if (ok) "Открываю «${app.label}»." else "Android заблокировал запуск приложения.")
                }
                "web_search" -> webSearch(str("query"))
                "create_widget" -> {
                    val parsed = args?.let { WidgetSpecParser.parseJsonObject(it) }
                    val spec = parsed ?: WidgetSpecParser.generateFromPrompt(
                        str("prompt").ifBlank { str("title").ifBlank { "Список задач" } }
                    )
                    val id = KotoWidgetManager.saveWidget(context, db, spec)
                    ProactiveAssistant.emit(
                        ProactiveEventKind.AGENT_RESULT,
                        "Виджет создан",
                        "«${spec.title}» добавлен в Koto Glass"
                    )
                    ToolExecutionResult(
                        success = true,
                        message = "Создан виджет Koto Glass «${spec.title}» (${spec.template.label}).",
                        createdId = id.toString(),
                        undo = UndoRecord("delete_widget", id.toString())
                    )
                }
                "update_widget" -> {
                    val reqId = args?.get("widgetId")?.jsonPrimitive?.longOrNull
                    val query = str("query").lowercase()
                    val existing = when {
                        reqId != null -> KotoWidgetManager.getById(db, reqId)
                        query.isNotBlank() -> KotoWidgetManager.getAll(db).firstOrNull {
                            it.title.lowercase().contains(query) || it.template.label.lowercase().contains(query)
                        }
                        else -> KotoWidgetManager.getAll(db).firstOrNull()
                    } ?: return ToolExecutionResult(false, "Виджет для обновления не найден.")

                    val newTitle = str("title").ifBlank { existing.title }
                    val newOpacity = args?.get("opacity")?.jsonPrimitive?.floatOrNull ?: existing.style.opacity
                    val newTint = str("tint").uppercase().let { t ->
                        runCatching { WidgetTint.valueOf(t) }.getOrNull()
                    } ?: existing.style.tint
                    val showMascot = args?.get("showMascot")?.jsonPrimitive?.booleanOrNull ?: existing.style.showMascot

                    val updated = existing.copy(
                        title = newTitle,
                        style = existing.style.copy(opacity = newOpacity, tint = newTint, showMascot = showMascot)
                    )
                    val savedId = KotoWidgetManager.saveWidget(context, db, updated)
                    ToolExecutionResult(
                        success = true,
                        message = "Виджет «${updated.title}» обновлён.",
                        createdId = savedId.toString()
                    )
                }
                "delete_widget" -> {
                    val reqId = args?.get("widgetId")?.jsonPrimitive?.longOrNull
                    val query = str("query").lowercase()
                    val target = when {
                        reqId != null -> KotoWidgetManager.getById(db, reqId)
                        query.isNotBlank() -> KotoWidgetManager.getAll(db).firstOrNull {
                            it.title.lowercase().contains(query)
                        }
                        else -> null
                    } ?: return ToolExecutionResult(false, "Виджет для удаления не найден.")
                    KotoWidgetManager.deleteWidget(context, db, target.id)
                    ToolExecutionResult(true, "Виджет «${target.title}» удалён.")
                }
                "create_reminder" -> {
                    val title = str("title").ifEmpty { "Напоминание" }
                    val mins = (intVal("minutes") ?: 15).coerceAtLeast(1)
                    val due = System.currentTimeMillis() + mins * 60_000L
                    val id = db.taskDao().upsert(
                        TaskEntity(title = title, dueAtMillis = due, category = "Напоминание")
                    )
                    ReminderWorker.schedule(
                        context,
                        "Koto напоминает",
                        title,
                        mins * 60L,
                        uniqueName = ReminderWorker.taskUniqueName(id)
                    )
                    ToolExecutionResult(
                        success = true,
                        message = "Напоминание «$title» поставлено на $mins мин.",
                        createdId = id.toString(),
                        undo = UndoRecord("delete_task", id.toString())
                    )
                }
                "create_timer" -> {
                    val mins = (intVal("minutes") ?: 10).coerceIn(1, 720)
                    val label = str("label").ifEmpty { "Таймер $mins мин." }
                    val secs = mins * 60L
                    val spec = WidgetSpec(
                        title = label,
                        subtitle = "$mins мин.",
                        template = WidgetTemplate.TIMER,
                        timerDurationSeconds = secs,
                        timerRemainingSeconds = secs,
                        timerRunning = true,
                        timerUpdatedAtMillis = System.currentTimeMillis(),
                        style = WidgetGlassStyle(tint = WidgetTint.SLATE_MIST)
                    )
                    val id = KotoWidgetManager.saveWidget(context, db, spec)
                    ReminderWorker.schedule(
                        context,
                        "Таймер Koto",
                        label,
                        secs,
                        uniqueName = ReminderWorker.widgetTimerUniqueName(id)
                    )
                    ToolExecutionResult(
                        success = true,
                        message = "Таймер «$label» ($mins мин.) запущен и добавлен как виджет.",
                        createdId = id.toString(),
                        undo = UndoRecord("delete_widget", id.toString())
                    )
                }
                "create_checklist" -> {
                    val title = str("title").ifEmpty { "Список задач" }
                    val rawItems = runCatching {
                        args?.get("items")?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
                    }.getOrNull().orEmpty().filter { it.isNotBlank() }
                    val finalItems = rawItems.ifEmpty { listOf("Шаг 1", "Шаг 2", "Шаг 3") }
                    finalItems.forEach { label ->
                        db.taskDao().upsert(TaskEntity(title = label, category = title))
                    }
                    val spec = WidgetSpec(
                        title = title,
                        subtitle = "0/${finalItems.size} выполнено",
                        template = WidgetTemplate.CHECKLIST,
                        items = finalItems.mapIndexed { i, label -> WidgetItem("c_${i + 1}", label) },
                        progressTotal = finalItems.size,
                        style = WidgetGlassStyle(tint = WidgetTint.GRAPHITE)
                    )
                    val id = KotoWidgetManager.saveWidget(context, db, spec)
                    ToolExecutionResult(
                        success = true,
                        message = "Чек-лист «$title» (${finalItems.size} п.) создан и синхронизирован с задачами.",
                        createdId = id.toString(),
                        undo = UndoRecord("delete_widget", id.toString())
                    )
                }
                "schedule_task" -> {
                    val title = str("title").ifEmpty { "Запланированное дело" }
                    val inMins = (intVal("inMinutes") ?: 60).coerceAtLeast(1)
                    val cat = str("category").ifEmpty { "Расписание" }
                    val due = System.currentTimeMillis() + inMins * 60_000L
                    val id = db.taskDao().upsert(TaskEntity(title = title, dueAtMillis = due, category = cat))
                    ReminderWorker.schedule(
                        context,
                        "Пора: $title",
                        "Запланированное дело Koto",
                        inMins * 60L,
                        uniqueName = ReminderWorker.taskUniqueName(id)
                    )
                    ToolExecutionResult(
                        success = true,
                        message = "Задача «$title» запланирована через $inMins мин.",
                        createdId = id.toString(),
                        undo = UndoRecord("delete_task", id.toString())
                    )
                }
                "workspace_tree" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val wm = workspaceManager ?: return ToolExecutionResult(false, "Модуль Workspace не инициализирован.")
                    val depth = (intVal("maxDepth") ?: 4).coerceIn(1, 6)
                    val nodes = wm.loadTree(tree, maxDepth = depth, maxNodes = 80)
                    if (nodes.isEmpty()) ToolExecutionResult(true, "Папка проекта пуста.")
                    else ToolExecutionResult(true, nodes.joinToString("\n") { "  ".repeat(it.depth) + (if (it.isDirectory) "▸ " else "· ") + it.name })
                }
                "workspace_read" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val wm = workspaceManager ?: return ToolExecutionResult(false, "Модуль Workspace не инициализирован.")
                    val path = str("path")
                    wm.readFile(tree, path, maxBytes = 12_000).fold(
                        onSuccess = { ToolExecutionResult(true, "Файл $path:\n$it") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка чтения") }
                    )
                }
                "workspace_write" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val wm = workspaceManager ?: return ToolExecutionResult(false, "Модуль Workspace не инициализирован.")
                    val path = str("path")
                    val content = str("content")
                    val note = str("note").ifEmpty { "Правка агента Koto" }
                    wm.writeFile(tree, path, content, note).fold(
                        onSuccess = { ToolExecutionResult(true, "Файл «$it» сохранён (предыдущая версия сохранена в истории).") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка записи файла") }
                    )
                }
                "workspace_search" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val wm = workspaceManager ?: return ToolExecutionResult(false, "Модуль Workspace не инициализирован.")
                    val hits = wm.searchInProject(tree, str("query"), maxHits = 20)
                    if (hits.isEmpty()) ToolExecutionResult(true, "Совпадений в проекте не найдено.")
                    else ToolExecutionResult(true, hits.joinToString("\n") { "${it.relativePath}:${it.lineNumber}  ${it.linePreview}" })
                }
                "workspace_index" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val wm = workspaceManager ?: return ToolExecutionResult(false, "Модуль Workspace не инициализирован.")
                    wm.indexProject(tree).fold(
                        onSuccess = { ToolExecutionResult(true, "Проиндексировано файлов проекта: $it (символы, импорты и RAG готовы).") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка индексации") }
                    )
                }
                "workspace_scaffold" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val wm = workspaceManager ?: return ToolExecutionResult(false, "Модуль Workspace не инициализирован.")
                    val kindRaw = str("kind").uppercase()
                    val kind = runCatching { com.koto.companion.workspace.ProjectScaffoldKind.valueOf(kindRaw) }
                        .getOrDefault(com.koto.companion.workspace.ProjectScaffoldKind.WEB_APP)
                    val name = str("name").ifEmpty { "KotoProject" }
                    wm.scaffoldProject(tree, kind, name).fold(
                        onSuccess = { ToolExecutionResult(true, "Создан шаблон ${kind.label} «$name» ($it файлов).") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка создания шаблона") }
                    )
                }
                "workspace_export_zip" -> {
                    val tree = safTreeUri ?: return noSaf()
                    val wm = workspaceManager ?: return ToolExecutionResult(false, "Модуль Workspace не инициализирован.")
                    val name = str("name").ifEmpty { "koto-workspace" }
                    wm.exportProjectZip(tree, name).fold(
                        onSuccess = { ToolExecutionResult(true, "ZIP-архив создан: ${it.name} (${it.length() / 1024} КБ).") },
                        onFailure = { ToolExecutionResult(false, it.message ?: "Ошибка сборки ZIP") }
                    )
                }
                "local_model_status" -> {
                    val eng = localEngine?.state?.value
                    val hw = deviceProfiler?.snapshot()
                    val status = buildString {
                        val tag = hw?.capabilities?.llamaTag?.ifBlank { "b5401" } ?: "b5401"
                        appendLine("Движок: ${if (hw?.capabilities?.hasLlamaCpp == true) "llama.cpp ($tag)" else "нативный модуль не собран"}")
                        if (eng != null) {
                            appendLine("Модель: ${eng.loadedModelName.ifBlank { "не загружена" }}")
                            appendLine("Статус: ${eng.statusNote}")
                        }
                        if (hw != null) {
                            appendLine("RAM: свободно ${hw.availableRamMb} / ${hw.totalRamMb} МБ (бюджет ${hw.safeModelBudgetMb} МБ)")
                            append("Температура: ${hw.batteryTempC} °C (${hw.thermalLevel.label})")
                        }
                    }
                    ToolExecutionResult(true, status.trim())
                }
                else -> ToolExecutionResult(false, "Неизвестный инструмент: $toolName")
            }
        } catch (e: Exception) {
            ToolExecutionResult(false, "Ошибка выполнения $toolName: ${e.message ?: "unknown"}")
        }
    }

    private suspend fun webSearch(query: String): ToolExecutionResult = withContext(Dispatchers.IO) {
        val localMode = settingsStore?.localAiSettingsFlow?.let { flow ->
            runCatching { flow.first() }.getOrNull()
        }
        if (localMode?.routerMode == com.koto.companion.data.localai.RouterMode.OFFLINE) {
            return@withContext ToolExecutionResult(false, "Поиск в интернете заблокирован: активен режим Offline.")
        }
        if (query.isBlank()) return@withContext ToolExecutionResult(false, "Укажите поисковый запрос.")
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
            .header("User-Agent", "KotoCompanion/1.0")
            .get()
            .build()
        runCatching {
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("HTTP ${res.code}")
                val obj = json.parseToJsonElement(body).jsonObject
                val abs = obj["AbstractText"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val heading = obj["Heading"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (abs.isNotBlank()) ToolExecutionResult(true, "$heading: $abs")
                else ToolExecutionResult(true, "Краткая справка не найдена для «$query». Попробуйте уточнить запрос в чате с ИИ.")
            }
        }.getOrElse {
            ToolExecutionResult(false, "Нет доступа к поиску (${it.message ?: "offline"}).")
        }
    }

    private fun noSaf() = ToolExecutionResult(
        false,
        "Сначала подключите папку через Android Storage Access Framework (вкладка «Дела → Файлы»)."
    )
}
