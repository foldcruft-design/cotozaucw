package com.koto.companion.widgets

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Safe declarative widget templates supported by Koto Glass & Jetpack Glance.
 * AI generates structured JSON selecting these templates — never arbitrary executable code.
 */
@Serializable
enum class WidgetTemplate(val label: String, val shortHint: String) {
    REMINDER("Напоминание", "Ближайшие дела с отметками"),
    CHECKLIST("Чек-лист задач", "Интерактивные пункты и прогресс"),
    SCHEDULE("Расписание", "Уроки, пары или слоты дня"),
    TIMER("Таймер", "Обратный отсчёт или секундомер"),
    COUNTDOWN("Отсчёт", "Дни и часы до важного события"),
    NOTE("Заметка", "Лаконичная карточка текста"),
    PROGRESS("Прогресс", "Шкала и кольцо выполнения"),
    CALENDAR("Календарь", "Недельная лента и события"),
    HABITS("Привычки", "Трекер серий и выполнений"),
    WEATHER("Погода", "Температура и прогноз на день"),
    CLOCK("Часы", "Время, дата и день недели"),
    QUICK_LAUNCH("Быстрый запуск", "Открыть Koto, чат или модели"),
    LOCAL_MODEL("Локальный ИИ", "Статус модели, RAM, температура и tok/s"),
    AGENT_STATUS("Монитор агента", "Прогресс выполнения активной задачи")
}

@Serializable
enum class WidgetTint(val label: String) {
    FROST_SILVER("Серебристый лёд"),
    GRAPHITE("Графит"),
    MILKY_WHITE("Молочное стекло"),
    SLATE_MIST("Холодный сланец"),
    OLIVE_MIST("Оливковая дымка")
}

@Serializable
enum class WidgetSizeClass(val label: String, val targetCells: String) {
    SMALL("Малый", "2×2"),
    MEDIUM("Средний", "4×2"),
    LARGE("Большой", "4×3")
}

@Serializable
enum class WidgetLayoutMode(val label: String) {
    COMPACT("Компактный"),
    EXPANDED("Расширенный")
}

@Serializable
enum class WidgetContrastMode(val label: String) {
    AUTO("Авто"),
    LIGHT_WALLPAPER("Светлые обои"),
    DARK_WALLPAPER("Тёмные обои")
}

@Serializable
enum class ProgressVisualStyle(val label: String) {
    DOTS("Точечная сетка"),
    BARS("Вертикальные полосы"),
    RING("Кольцо")
}

@Serializable
data class WidgetItem(
    val id: String,
    val label: String,
    val subtitle: String = "",
    val done: Boolean = false,
    val streak: Int = 0,
    val timeLabel: String = ""
)

@Serializable
data class WidgetGlassStyle(
    val opacity: Float = 0.78f,
    val tint: WidgetTint = WidgetTint.FROST_SILVER,
    val sizeClass: WidgetSizeClass = WidgetSizeClass.MEDIUM,
    val cornerRadiusDp: Int = 26,
    val showMascot: Boolean = true,
    val layoutMode: WidgetLayoutMode = WidgetLayoutMode.EXPANDED,
    val contrastMode: WidgetContrastMode = WidgetContrastMode.AUTO,
    val progressStyle: ProgressVisualStyle = ProgressVisualStyle.DOTS
) {
    fun normalized(): WidgetGlassStyle = copy(
        opacity = opacity.coerceIn(0.25f, 0.96f),
        cornerRadiusDp = cornerRadiusDp.coerceIn(24, 32)
    )
}

@Serializable
data class WidgetSpec(
    val id: Long = 0,
    val title: String,
    val subtitle: String = "",
    val template: WidgetTemplate,
    val items: List<WidgetItem> = emptyList(),
    val noteBody: String = "",
    val targetEpochMillis: Long? = null,
    val timerDurationSeconds: Long = 1500L,
    val timerRemainingSeconds: Long = 1500L,
    val timerRunning: Boolean = false,
    val timerUpdatedAtMillis: Long = System.currentTimeMillis(),
    val weatherCity: String = "",
    val weatherTempC: Int? = null,
    val weatherCondition: String = "",
    val weatherHighC: Int? = null,
    val weatherLowC: Int? = null,
    val weatherHumidity: Int? = null,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 4,
    val style: WidgetGlassStyle = WidgetGlassStyle(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun completionRatio(): Float {
        return when (template) {
            WidgetTemplate.CHECKLIST, WidgetTemplate.REMINDER, WidgetTemplate.HABITS -> {
                if (items.isEmpty()) 0f else items.count { it.done }.toFloat() / items.size.toFloat()
            }
            WidgetTemplate.PROGRESS -> {
                if (progressTotal <= 0) 0f else (progressCurrent.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
            }
            WidgetTemplate.TIMER -> {
                if (timerDurationSeconds <= 0L) 0f
                else (1f - effectiveTimerRemainingSeconds().toFloat() / timerDurationSeconds.toFloat()).coerceIn(0f, 1f)
            }
            else -> if (progressTotal <= 0) 0f else (progressCurrent.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
        }
    }

    fun effectiveTimerRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        if (!timerRunning) return timerRemainingSeconds.coerceAtLeast(0L)
        val elapsedSec = ((nowMs - timerUpdatedAtMillis) / 1000L).coerceAtLeast(0L)
        return (timerRemainingSeconds - elapsedSec).coerceAtLeast(0L)
    }

    fun sanitized(): WidgetSpec = copy(
        title = title.trim().ifBlank { template.label }.take(64),
        subtitle = subtitle.trim().take(96),
        noteBody = noteBody.trim().take(600),
        items = items.take(12).mapIndexed { idx, it ->
            it.copy(
                id = it.id.ifBlank { "i_${idx + 1}" }.take(24),
                label = it.label.trim().ifBlank { "Пункт ${idx + 1}" }.take(80),
                subtitle = it.subtitle.trim().take(64),
                timeLabel = it.timeLabel.trim().take(24),
                streak = it.streak.coerceIn(0, 9999)
            )
        },
        timerDurationSeconds = timerDurationSeconds.coerceIn(10L, 86400L),
        timerRemainingSeconds = timerRemainingSeconds.coerceIn(0L, 86400L),
        progressTotal = progressTotal.coerceIn(1, 10000),
        progressCurrent = progressCurrent.coerceIn(0, progressTotal.coerceIn(1, 10000)),
        style = style.normalized()
    )
}

/**
 * Color tokens for Koto Glass (strictly zero purple accents).
 * Adapts contrast cleanly to light or dark wallpapers using translucent layers & silver rim highlights.
 */
data class KotoGlassPalette(
    val isLightSurface: Boolean,
    val surfaceArgb: Long,
    val topHighlightArgb: Long,
    val rimBorderArgb: Long,
    val subtleChipArgb: Long,
    val primaryTextArgb: Long,
    val secondaryTextArgb: Long,
    val accentArgb: Long,
    val accentTextArgb: Long,
    val progressTrackArgb: Long
)

object KotoGlassTokens {
    fun resolve(style: WidgetGlassStyle, systemDark: Boolean): KotoGlassPalette {
        val norm = style.normalized()
        val effectiveDark = when (norm.contrastMode) {
            WidgetContrastMode.DARK_WALLPAPER -> true
            WidgetContrastMode.LIGHT_WALLPAPER -> false
            WidgetContrastMode.AUTO -> when (norm.tint) {
                WidgetTint.GRAPHITE, WidgetTint.SLATE_MIST -> true
                WidgetTint.MILKY_WHITE -> false
                WidgetTint.FROST_SILVER, WidgetTint.OLIVE_MIST -> systemDark
            }
        }

        val alphaByte = (norm.opacity * 255f).toInt().coerceIn(64, 246).toLong()

        val baseRgb: Long = when (norm.tint) {
            WidgetTint.FROST_SILVER -> if (effectiveDark) 0x22262EL else 0xEAEEF3L
            WidgetTint.GRAPHITE -> if (effectiveDark) 0x171A20L else 0x2D323BL
            WidgetTint.MILKY_WHITE -> if (effectiveDark) 0xDDE2E8L else 0xF5F6F8L
            WidgetTint.SLATE_MIST -> if (effectiveDark) 0x1E2836L else 0xDFE8F1L
            WidgetTint.OLIVE_MIST -> if (effectiveDark) 0x20261EL else 0xE7ECE4L
        }

        val useLightText = effectiveDark || norm.tint == WidgetTint.GRAPHITE
        val surface: Long = (alphaByte shl 24) or baseRgb
        val topHighlight: Long = if (useLightText) 0x26FFFFFFL else 0x99FFFFFFL
        val rimBorder: Long = if (useLightText) 0x3DFFFFFFL else 0x80FFFFFFL
        val chip: Long = if (useLightText) 0x24FFFFFFL else 0x140E1318L
        val primaryText: Long = if (useLightText) 0xFFF3F5F8L else 0xFF15191FL
        val secondaryText: Long = if (useLightText) 0xFFB8C0CCL else 0xFF4F5967L
        val accent: Long = when (norm.tint) {
            WidgetTint.SLATE_MIST -> if (useLightText) 0xFFDCE2E8L else 0xFF28313CL
            else -> if (useLightText) 0xFFF6F8FAL else 0xFF14171CL
        }
        val accentText: Long = if (useLightText) 0xFF08090BL else 0xFFFFFFFFL
        val track: Long = if (useLightText) 0x2EFFFFFFL else 0x22171B22L

        return KotoGlassPalette(
            isLightSurface = !useLightText,
            surfaceArgb = surface,
            topHighlightArgb = topHighlight,
            rimBorderArgb = rimBorder,
            subtleChipArgb = chip,
            primaryTextArgb = primaryText,
            secondaryTextArgb = secondaryText,
            accentArgb = accent,
            accentTextArgb = accentText,
            progressTrackArgb = track
        )
    }
}

/**
 * Pure-JVM safe parser & local prompt-to-widget builder.
 * Validates against strict template enum and discards any unknown keys or code snippets.
 */
object WidgetSpecParser {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeSpec(spec: WidgetSpec): String = json.encodeToString(spec.sanitized())

    fun decodeSpec(raw: String): WidgetSpec? = runCatching {
        json.decodeFromString<WidgetSpec>(raw).sanitized()
    }.getOrNull()

    fun parseFromAiJson(raw: String): WidgetSpec? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start == -1 || end <= start) return null
        return runCatching {
            val obj = json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonObject
            parseJsonObject(obj)
        }.getOrNull()
    }

    fun parseJsonObject(obj: JsonObject): WidgetSpec? {
        val tplName = obj["template"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase()
            ?: return null
        val template = runCatching { WidgetTemplate.valueOf(tplName) }.getOrNull() ?: return null
        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { template.label }
        val subtitle = obj["subtitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val noteBody = obj["noteBody"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { obj["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty() }

        val itemsArray: JsonArray? = runCatching { obj["items"]?.jsonArray }.getOrNull()
        val items = itemsArray?.mapIndexedNotNull { idx, el ->
            when (el) {
                is JsonObject -> {
                    val label = el["label"]?.jsonPrimitive?.contentOrNull
                        ?: el["title"]?.jsonPrimitive?.contentOrNull ?: return@mapIndexedNotNull null
                    WidgetItem(
                        id = el["id"]?.jsonPrimitive?.contentOrNull ?: "i_${idx + 1}",
                        label = label,
                        subtitle = el["subtitle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        done = el["done"]?.jsonPrimitive?.booleanOrNull ?: false,
                        streak = el["streak"]?.jsonPrimitive?.intOrNull ?: 0,
                        timeLabel = el["timeLabel"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                }
                else -> {
                    val label = runCatching { el.jsonPrimitive.contentOrNull }.getOrNull()
                        ?: return@mapIndexedNotNull null
                    WidgetItem(id = "i_${idx + 1}", label = label)
                }
            }
        }.orEmpty()

        val styleObj = runCatching { obj["style"]?.jsonObject }.getOrNull()
        val style = WidgetGlassStyle(
            opacity = styleObj?.get("opacity")?.jsonPrimitive?.floatOrNull ?: 0.78f,
            tint = styleObj?.get("tint")?.jsonPrimitive?.contentOrNull?.uppercase()?.let { t ->
                runCatching { WidgetTint.valueOf(t) }.getOrNull()
            } ?: defaultTintForTemplate(template),
            sizeClass = styleObj?.get("sizeClass")?.jsonPrimitive?.contentOrNull?.uppercase()?.let { s ->
                runCatching { WidgetSizeClass.valueOf(s) }.getOrNull()
            } ?: WidgetSizeClass.MEDIUM,
            cornerRadiusDp = styleObj?.get("cornerRadiusDp")?.jsonPrimitive?.intOrNull ?: 26,
            showMascot = styleObj?.get("showMascot")?.jsonPrimitive?.booleanOrNull ?: true,
            layoutMode = styleObj?.get("layoutMode")?.jsonPrimitive?.contentOrNull?.uppercase()?.let { l ->
                runCatching { WidgetLayoutMode.valueOf(l) }.getOrNull()
            } ?: WidgetLayoutMode.EXPANDED,
            contrastMode = styleObj?.get("contrastMode")?.jsonPrimitive?.contentOrNull?.uppercase()?.let { c ->
                runCatching { WidgetContrastMode.valueOf(c) }.getOrNull()
            } ?: WidgetContrastMode.AUTO,
            progressStyle = styleObj?.get("progressStyle")?.jsonPrimitive?.contentOrNull?.uppercase()?.let { p ->
                runCatching { ProgressVisualStyle.valueOf(p) }.getOrNull()
            } ?: if (template == WidgetTemplate.COUNTDOWN) ProgressVisualStyle.DOTS else ProgressVisualStyle.RING
        )

        val timerSecs = obj["timerDurationSeconds"]?.jsonPrimitive?.longOrNull
            ?: obj["minutes"]?.jsonPrimitive?.longOrNull?.times(60L)
            ?: 1500L

        val daysLeft = obj["daysLeft"]?.jsonPrimitive?.longOrNull
        val targetEpoch = obj["targetEpochMillis"]?.jsonPrimitive?.longOrNull
            ?: daysLeft?.let { System.currentTimeMillis() + it.coerceIn(0L, 3650L) * 86_400_000L }

        return WidgetSpec(
            title = title,
            subtitle = subtitle,
            template = template,
            items = items,
            noteBody = noteBody,
            targetEpochMillis = targetEpoch,
            timerDurationSeconds = timerSecs,
            timerRemainingSeconds = timerSecs,
            timerRunning = false,
            weatherCity = obj["weatherCity"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            weatherTempC = obj["weatherTempC"]?.jsonPrimitive?.intOrNull,
            weatherCondition = obj["weatherCondition"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            weatherHighC = obj["weatherHighC"]?.jsonPrimitive?.intOrNull,
            weatherLowC = obj["weatherLowC"]?.jsonPrimitive?.intOrNull,
            weatherHumidity = obj["weatherHumidity"]?.jsonPrimitive?.intOrNull,
            progressCurrent = obj["progressCurrent"]?.jsonPrimitive?.intOrNull ?: 0,
            progressTotal = obj["progressTotal"]?.jsonPrimitive?.intOrNull ?: items.size.coerceAtLeast(4),
            style = style
        ).sanitized()
    }

    fun defaultTintForTemplate(template: WidgetTemplate): WidgetTint = when (template) {
        WidgetTemplate.CHECKLIST, WidgetTemplate.REMINDER, WidgetTemplate.LOCAL_MODEL -> WidgetTint.GRAPHITE
        WidgetTemplate.CALENDAR, WidgetTemplate.NOTE -> WidgetTint.MILKY_WHITE
        WidgetTemplate.COUNTDOWN, WidgetTemplate.TIMER, WidgetTemplate.AGENT_STATUS -> WidgetTint.SLATE_MIST
        WidgetTemplate.HABITS, WidgetTemplate.PROGRESS -> WidgetTint.OLIVE_MIST
        WidgetTemplate.SCHEDULE, WidgetTemplate.WEATHER, WidgetTemplate.CLOCK -> WidgetTint.FROST_SILVER
        WidgetTemplate.QUICK_LAUNCH -> WidgetTint.GRAPHITE
    }

    /**
     * Deterministic offline natural-language builder in Russian/English so widget generation
     * always works immediately even before connecting an AI provider key.
     */
    fun generateFromPrompt(prompt: String, nowMs: Long = System.currentTimeMillis()): WidgetSpec {
        val raw = prompt.trim()
        val lower = raw.lowercase()
        val template = when {
            listOf("локальн", "llama", "gguf", "tok/s", "нейросеть на телефон").any { lower.contains(it) } -> WidgetTemplate.LOCAL_MODEL
            listOf("агент", "поручени", "монитор задач", "agent status").any { lower.contains(it) } -> WidgetTemplate.AGENT_STATUS
            listOf("часы", "время", "clock", "time").any { lower.contains(it) } -> WidgetTemplate.CLOCK
            listOf("быстрый запуск", "открыть koto", "quick launch", "ярлык").any { lower.contains(it) } -> WidgetTemplate.QUICK_LAUNCH
            listOf("погод", "weather", "температ").any { lower.contains(it) } -> WidgetTemplate.WEATHER
            listOf("привыч", "habit", "трекер").any { lower.contains(it) } -> WidgetTemplate.HABITS
            listOf("расписан", "урок", "пар", "schedule", "lesson").any { lower.contains(it) } -> WidgetTemplate.SCHEDULE
            listOf("отсч", "countdown", "до экзамен", "до отпуск", "дней до").any { lower.contains(it) } -> WidgetTemplate.COUNTDOWN
            listOf("таймер", "секундомер", "pomodoro", "timer", "помодоро").any { lower.contains(it) } -> WidgetTemplate.TIMER
            listOf("календар", "calendar", "недел").any { lower.contains(it) } -> WidgetTemplate.CALENDAR
            listOf("прогресс", "goal", "progress", "цел").any { lower.contains(it) } -> WidgetTemplate.PROGRESS
            listOf("напомин", "reminder").any { lower.contains(it) } -> WidgetTemplate.REMINDER
            listOf("заметк", "note").any { lower.contains(it) } -> WidgetTemplate.NOTE
            else -> WidgetTemplate.CHECKLIST
        }

        val items = when (template) {
            WidgetTemplate.CHECKLIST, WidgetTemplate.REMINDER -> {
                extractListItems(raw).ifEmpty {
                    listOf("Утренний план", "Завершить основной шаг", "Проверить заметки")
                }.mapIndexed { idx, s -> WidgetItem("i_${idx + 1}", s) }
            }
            WidgetTemplate.LOCAL_MODEL -> listOf(
                WidgetItem("lm_1", "Движок", timeLabel = "llama.cpp"),
                WidgetItem("lm_2", "Бэкенд", timeLabel = "NEON"),
                WidgetItem("lm_3", "Квантование", timeLabel = "Q4_K_M")
            )
            WidgetTemplate.AGENT_STATUS -> listOf(
                WidgetItem("ag_1", "Планировщик", timeLabel = "Готов"),
                WidgetItem("ag_2", "Workspace", timeLabel = "SAF")
            )
            WidgetTemplate.SCHEDULE -> {
                extractListItems(raw).ifEmpty {
                    listOf("Математика", "Физика", "Английский язык", "Проектная работа")
                }.mapIndexed { idx, s ->
                    val hour = 9 + idx * 2
                    WidgetItem("s_${idx + 1}", s, timeLabel = String.format("%02d:00", hour))
                }
            }
            WidgetTemplate.HABITS -> {
                extractListItems(raw).ifEmpty {
                    listOf("Стакан воды утром", "Чтение 20 минут", "Прогулка")
                }.mapIndexed { idx, s -> WidgetItem("h_${idx + 1}", s, streak = 1 + idx) }
            }
            WidgetTemplate.CALENDAR -> {
                extractListItems(raw).ifEmpty {
                    listOf("Утренний фокус", "Созвон по проекту", "Вечерний отдых")
                }.mapIndexed { idx, s ->
                    val h = 10 + idx * 3
                    WidgetItem("c_${idx + 1}", s, timeLabel = String.format("%02d:00", h))
                }
            }
            else -> emptyList()
        }

        val mins = Regex("(\\d+)\\s*(мин|min|m\\b)").find(lower)?.groupValues?.get(1)?.toLongOrNull() ?: 25L
        val days = Regex("(\\d+)\\s*(дн|day|д\\b)").find(lower)?.groupValues?.get(1)?.toLongOrNull() ?: 14L
        val cleanTitle = raw.replace(Regex("(?i)^(создай|сделай|добавь|собери|покажи)\\s+(мне\\s+)?(виджет\\s+)?"), "")
            .trim()
            .ifEmpty { template.label }
            .take(36)

        return WidgetSpec(
            title = cleanTitle.replaceFirstChar { it.uppercase() },
            subtitle = when (template) {
                WidgetTemplate.LOCAL_MODEL -> "Офлайн ARM64 · статус RAM"
                WidgetTemplate.AGENT_STATUS -> "Ожидание поручений"
                WidgetTemplate.COUNTDOWN -> "$days дн. осталось"
                WidgetTemplate.TIMER -> "$mins мин."
                WidgetTemplate.WEATHER -> "Нажмите для обновления"
                WidgetTemplate.HABITS -> "Серия привычек"
                WidgetTemplate.SCHEDULE -> "Сегодня"
                WidgetTemplate.CALENDAR -> "Ближайшие события"
                WidgetTemplate.CLOCK -> "Локальное время"
                WidgetTemplate.QUICK_LAUNCH -> "Чат, модели и проекты"
                else -> "Koto Glass"
            },
            template = template,
            items = items,
            noteBody = if (template == WidgetTemplate.NOTE) raw else "",
            targetEpochMillis = if (template == WidgetTemplate.COUNTDOWN) nowMs + days * 86_400_000L else null,
            timerDurationSeconds = mins * 60L,
            timerRemainingSeconds = mins * 60L,
            weatherCity = if (template == WidgetTemplate.WEATHER) extractCity(raw) else "",
            progressCurrent = if (template == WidgetTemplate.PROGRESS) 3 else 0,
            progressTotal = if (template == WidgetTemplate.PROGRESS) 4 else items.size.coerceAtLeast(4),
            style = WidgetGlassStyle(
                tint = defaultTintForTemplate(template),
                opacity = if (template == WidgetTemplate.WEATHER) 0.72f else 0.80f,
                cornerRadiusDp = 28,
                showMascot = template != WidgetTemplate.WEATHER,
                progressStyle = when (template) {
                    WidgetTemplate.COUNTDOWN -> ProgressVisualStyle.DOTS
                    WidgetTemplate.PROGRESS -> ProgressVisualStyle.RING
                    else -> ProgressVisualStyle.BARS
                }
            ),
            updatedAtMillis = nowMs
        ).sanitized()
    }

    private fun extractListItems(raw: String): List<String> {
        val afterColon = raw.substringAfter(":", "")
        val source = if (afterColon.isNotBlank()) afterColon else return emptyList()
        return source.split(",", ";", "\n")
            .map { it.trim().trimStart('-', '•', '*').trim() }
            .filter { it.isNotBlank() }
            .take(8)
    }

    private fun extractCity(raw: String): String {
        val match = Regex("(?i)(?:в|для|in|for)\\s+([А-Яа-яA-Za-z\\-]{2,24})").find(raw)
        return match?.groupValues?.get(1)?.replaceFirstChar { it.uppercase() } ?: "Москва"
    }
}
