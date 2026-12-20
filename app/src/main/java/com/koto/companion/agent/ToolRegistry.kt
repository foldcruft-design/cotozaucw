package com.koto.companion.agent

import com.koto.companion.domain.model.ToolRiskLevel

data class ToolDefinition(
    val name: String,
    val description: String,
    val parametersSchema: String,
    val riskLevel: ToolRiskLevel,
    val reversible: Boolean = false
)

/**
 * Central catalog of real tools available to the Koto AgentEngine.
 * Schemas follow OpenAI/Gemini/Anthropic Function Calling conventions.
 */
object ToolRegistry {

    val allTools: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "create_note",
            description = "Создаёт локальную заметку в базе данных Koto.",
            parametersSchema = """{"title":"string","content":"string","folder":"string"}""",
            riskLevel = ToolRiskLevel.SAFE,
            reversible = true
        ),
        ToolDefinition(
            name = "list_notes",
            description = "Возвращает сохранённые заметки пользователя.",
            parametersSchema = """{"query":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "create_task",
            description = "Добавляет задачу в список дел и при необходимости ставит напоминание.",
            parametersSchema = """{"title":"string","reminderMinutes":"int?"}""",
            riskLevel = ToolRiskLevel.SAFE,
            reversible = true
        ),
        ToolDefinition(
            name = "schedule_reminder",
            description = "Запускает таймер или напоминание через WorkManager.",
            parametersSchema = """{"label":"string","minutes":"int"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "search_files",
            description = "Ищет файлы в папке, подключённой пользователем через SAF.",
            parametersSchema = """{"query":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "read_file",
            description = "Читает текстовый документ (TXT, JSON, CSV, MD) или метаданные PDF из SAF.",
            parametersSchema = """{"fileName":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "create_folder",
            description = "Создаёт новую папку внутри SAF-каталога пользователя.",
            parametersSchema = """{"name":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "create_text_file",
            description = "Создаёт новый текстовый файл внутри SAF-каталога.",
            parametersSchema = """{"name":"string","content":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "rename_file",
            description = "Переименовывает файл в SAF (требует подтверждения).",
            parametersSchema = """{"fileName":"string","newName":"string"}""",
            riskLevel = ToolRiskLevel.CONFIRM_REQUIRED,
            reversible = true
        ),
        ToolDefinition(
            name = "copy_file",
            description = "Копирует файл в подпапку внутри SAF.",
            parametersSchema = """{"fileName":"string","targetFolder":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "move_file",
            description = "Перемещает файл в другую папку внутри SAF (требует подтверждения).",
            parametersSchema = """{"fileName":"string","targetFolder":"string"}""",
            riskLevel = ToolRiskLevel.CONFIRM_REQUIRED
        ),
        ToolDefinition(
            name = "sort_files_by_type",
            description = "Раскладывает файлы в SAF по папкам типов (Документы, Изображения, Данные).",
            parametersSchema = """{}""",
            riskLevel = ToolRiskLevel.CONFIRM_REQUIRED
        ),
        ToolDefinition(
            name = "delete_file",
            description = "Удаляет файл в SAF (требует явного подтверждения).",
            parametersSchema = """{"fileName":"string"}""",
            riskLevel = ToolRiskLevel.CONFIRM_REQUIRED
        ),
        ToolDefinition(
            name = "ocr_image",
            description = "Распознаёт текст на прикреплённом изображении через подключённую vision-модель ИИ.",
            parametersSchema = """{"fileName":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "list_calendar_events",
            description = "Показывает ближайшие события из календаря Android.",
            parametersSchema = """{"limit":"int"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "create_calendar_event",
            description = "Создаёт событие в календаре Android (требует подтверждения).",
            parametersSchema = """{"title":"string","inMinutes":"int","durationMinutes":"int"}""",
            riskLevel = ToolRiskLevel.CONFIRM_REQUIRED
        ),
        ToolDefinition(
            name = "open_app",
            description = "Открывает установленное приложение по названию или package name.",
            parametersSchema = """{"appName":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "web_search",
            description = "Выполняет безопасный поиск краткой справки в интернете.",
            parametersSchema = """{"query":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "create_widget",
            description = "Создаёт интерактивный виджет Koto Glass (CHECKLIST, REMINDER, SCHEDULE, TIMER, COUNTDOWN, NOTE, PROGRESS, CALENDAR, HABITS, WEATHER) и сохраняет его в БД и Jetpack Glance.",
            parametersSchema = """{"prompt":"string","template":"string?","title":"string?","tint":"string?","items":"string[]?","minutes":"int?","daysLeft":"int?","city":"string?"}""",
            riskLevel = ToolRiskLevel.SAFE,
            reversible = true
        ),
        ToolDefinition(
            name = "update_widget",
            description = "Обновляет заголовок, прозрачность, оттенок или элементы существующего виджета Koto Glass.",
            parametersSchema = """{"widgetId":"long?","query":"string?","title":"string?","opacity":"float?","tint":"string?","showMascot":"bool?"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "delete_widget",
            description = "Удаляет виджет Koto Glass по ID или названию (требует подтверждения).",
            parametersSchema = """{"widgetId":"long?","query":"string?"}""",
            riskLevel = ToolRiskLevel.CONFIRM_REQUIRED
        ),
        ToolDefinition(
            name = "create_reminder",
            description = "Создаёт напоминание в БД задач и планирует уведомление через WorkManager.",
            parametersSchema = """{"title":"string","minutes":"int"}""",
            riskLevel = ToolRiskLevel.SAFE,
            reversible = true
        ),
        ToolDefinition(
            name = "create_timer",
            description = "Создаёт интерактивный виджет-таймер Koto Glass и запускает уведомление о завершении.",
            parametersSchema = """{"label":"string","minutes":"int"}""",
            riskLevel = ToolRiskLevel.SAFE,
            reversible = true
        ),
        ToolDefinition(
            name = "create_checklist",
            description = "Создаёт виджет списка задач с чекбоксами и синхронизирует пункты с локальной базой задач.",
            parametersSchema = """{"title":"string","items":"string[]"}""",
            riskLevel = ToolRiskLevel.SAFE,
            reversible = true
        ),
        ToolDefinition(
            name = "schedule_task",
            description = "Планирует задачу на указанное время и ставит проактивное напоминание.",
            parametersSchema = """{"title":"string","inMinutes":"int","category":"string?"}""",
            riskLevel = ToolRiskLevel.SAFE,
            reversible = true
        ),
        ToolDefinition(
            name = "workspace_tree",
            description = "Показывает дерево файлов открытого проекта в Koto Workspace (SAF).",
            parametersSchema = """{"maxDepth":"int?"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "workspace_read",
            description = "Читает исходный файл внутри выбранного SAF-проекта.",
            parametersSchema = """{"path":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "workspace_write",
            description = "Создаёт или обновляет файл в SAF-проекте с сохранением версии для отката.",
            parametersSchema = """{"path":"string","content":"string","note":"string?"}""",
            riskLevel = ToolRiskLevel.CONFIRM_REQUIRED,
            reversible = true
        ),
        ToolDefinition(
            name = "workspace_search",
            description = "Выполняет глобальный поиск строки по всем исходникам проекта.",
            parametersSchema = """{"query":"string"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "workspace_index",
            description = "Индексирует структуру проекта, символы и карту зависимостей для RAG.",
            parametersSchema = """{}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "workspace_scaffold",
            description = "Создаёт шаблон проекта (ANDROID_COMPOSE, WEB_APP, PYTHON_TOOL) в SAF-папке.",
            parametersSchema = """{"kind":"string","name":"string"}""",
            riskLevel = ToolRiskLevel.CONFIRM_REQUIRED
        ),
        ToolDefinition(
            name = "workspace_export_zip",
            description = "Собирает ZIP-архив открытого проекта.",
            parametersSchema = """{"name":"string?"}""",
            riskLevel = ToolRiskLevel.SAFE
        ),
        ToolDefinition(
            name = "local_model_status",
            description = "Возвращает статус локального движка llama.cpp, RAM, температуры и скорости tok/s.",
            parametersSchema = """{}""",
            riskLevel = ToolRiskLevel.SAFE
        )
    )

    fun find(name: String): ToolDefinition? = allTools.firstOrNull { it.name == name }

    fun describeForPrompt(): String =
        allTools.joinToString("\n") { "- ${it.name} (${it.riskLevel.name}): ${it.description} | args=${it.parametersSchema}" }
}
