package com.koto.companion.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.room.withTransaction
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.data.local.WidgetBindingEntity
import com.koto.companion.data.local.WidgetEntity
import com.koto.companion.data.localai.RouterMode
import com.koto.companion.service.ReminderWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Pure-JVM testable resolver ensuring every Android AppWidgetId maps strictly
 * to its own bound WidgetSpec instance rather than collapsing to widgets.firstOrNull().
 */
object WidgetBindingResolver {
    fun resolve(
        appWidgetId: Int,
        bindings: Map<Int, Long>,
        widgets: List<WidgetSpec>
    ): WidgetSpec? {
        if (widgets.isEmpty()) return null
        val boundWidgetId = bindings[appWidgetId] ?: return null
        return widgets.firstOrNull { it.id == boundWidgetId }
    }
}

/**
 * Coordinates Koto Glass widget persistence in Room (with transactions),
 * independent per-AppWidgetId Glance bindings, real-time timer WorkManager jobs,
 * AppWidget pinning, and strictly Offline-aware weather refresh.
 */
object KotoWidgetManager {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    fun observeAll(db: KotoDatabase): Flow<List<WidgetSpec>> =
        db.widgetDao().observeAll().map { rows ->
            rows.mapNotNull { row ->
                WidgetSpecParser.decodeSpec(row.specJson)?.copy(id = row.id)
            }
        }

    suspend fun getAll(db: KotoDatabase): List<WidgetSpec> =
        db.widgetDao().getAll().mapNotNull { row ->
            WidgetSpecParser.decodeSpec(row.specJson)?.copy(id = row.id)
        }

    suspend fun getById(db: KotoDatabase, id: Long): WidgetSpec? {
        val row = db.widgetDao().getById(id) ?: return null
        return WidgetSpecParser.decodeSpec(row.specJson)?.copy(id = row.id)
    }

    suspend fun bindAppWidget(context: Context, db: KotoDatabase, appWidgetId: Int, widgetId: Long) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || widgetId <= 0L) return
        db.withTransaction {
            db.widgetBindingDao().bind(WidgetBindingEntity(appWidgetId = appWidgetId, widgetId = widgetId))
            db.widgetDao().setPinned(widgetId, true, System.currentTimeMillis())
        }
        refreshGlanceForAppWidget(context, appWidgetId)
    }

    suspend fun unbindAppWidget(db: KotoDatabase, appWidgetId: Int) {
        db.widgetBindingDao().unbindAppWidget(appWidgetId)
    }

    suspend fun resolveWidgetForAppWidget(db: KotoDatabase, appWidgetId: Int): WidgetSpec? {
        val boundId = db.widgetBindingDao().getWidgetId(appWidgetId) ?: return null
        return getById(db, boundId)
    }

    suspend fun getBindingsMap(db: KotoDatabase): Map<Int, Long> =
        db.widgetBindingDao().getAll().associate { it.appWidgetId to it.widgetId }

    suspend fun saveWidget(
        context: Context,
        db: KotoDatabase,
        spec: WidgetSpec,
        bindToAppWidgetId: Int? = null
    ): Long {
        val clean = spec.sanitized().copy(updatedAtMillis = System.currentTimeMillis())
        val savedId = db.withTransaction {
            val existing = if (clean.id > 0) db.widgetDao().getById(clean.id) else null
            val entity = WidgetEntity(
                id = if (existing != null) clean.id else 0,
                title = clean.title,
                template = clean.template.name,
                specJson = WidgetSpecParser.encodeSpec(clean),
                isPinned = existing?.isPinned ?: false,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
            val id = db.widgetDao().upsert(entity)
            val finalized = clean.copy(id = id)
            db.widgetDao().upsert(
                entity.copy(
                    id = id,
                    specJson = WidgetSpecParser.encodeSpec(finalized)
                )
            )
            if (bindToAppWidgetId != null && bindToAppWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                db.widgetBindingDao().bind(WidgetBindingEntity(bindToAppWidgetId, id))
            }
            id
        }
        refreshAllGlanceWidgets(context)
        return savedId
    }

    suspend fun deleteWidget(context: Context, db: KotoDatabase, widgetId: Long) {
        ReminderWorker.cancelWidgetTimer(context, widgetId)
        db.withTransaction {
            db.widgetBindingDao().unbindByWidgetId(widgetId)
            db.widgetDao().deleteById(widgetId)
        }
        refreshAllGlanceWidgets(context)
    }

    suspend fun toggleItemDone(context: Context, db: KotoDatabase, widgetId: Long, itemId: String) {
        val updated = db.withTransaction {
            val spec = getById(db, widgetId) ?: return@withTransaction null
            val updatedItems = spec.items.map { item ->
                if (item.id == itemId) {
                    val nowDone = !item.done
                    val nextStreak = if (spec.template == WidgetTemplate.HABITS) {
                        if (nowDone) item.streak + 1 else (item.streak - 1).coerceAtLeast(0)
                    } else {
                        item.streak
                    }
                    item.copy(done = nowDone, streak = nextStreak)
                } else {
                    item
                }
            }
            val doneCount = updatedItems.count { it.done }
            val next = spec.copy(
                items = updatedItems,
                progressCurrent = doneCount,
                progressTotal = updatedItems.size.coerceAtLeast(1),
                updatedAtMillis = System.currentTimeMillis()
            )
            val existing = db.widgetDao().getById(widgetId) ?: return@withTransaction null
            db.widgetDao().upsert(
                existing.copy(
                    specJson = WidgetSpecParser.encodeSpec(next),
                    updatedAt = next.updatedAtMillis
                )
            )
            next
        }
        if (updated != null) refreshAllGlanceWidgets(context)
    }

    suspend fun toggleTimer(context: Context, db: KotoDatabase, widgetId: Long) {
        val now = System.currentTimeMillis()
        val updated = db.withTransaction {
            val spec = getById(db, widgetId) ?: return@withTransaction null
            val next = if (spec.timerRunning) {
                val remaining = spec.effectiveTimerRemainingSeconds(now)
                spec.copy(timerRunning = false, timerRemainingSeconds = remaining, timerUpdatedAtMillis = now, updatedAtMillis = now)
            } else {
                val startFrom = if (spec.timerRemainingSeconds <= 0L) spec.timerDurationSeconds else spec.timerRemainingSeconds
                spec.copy(timerRunning = true, timerRemainingSeconds = startFrom, timerUpdatedAtMillis = now, updatedAtMillis = now)
            }
            val existing = db.widgetDao().getById(widgetId) ?: return@withTransaction null
            db.widgetDao().upsert(
                existing.copy(
                    specJson = WidgetSpecParser.encodeSpec(next),
                    updatedAt = now
                )
            )
            next
        } ?: return

        if (updated.timerRunning && updated.timerRemainingSeconds > 0L) {
            ReminderWorker.schedule(
                context = context,
                title = "Таймер Koto",
                body = "Завершён: ${updated.title}",
                delaySeconds = updated.timerRemainingSeconds,
                uniqueName = ReminderWorker.widgetTimerUniqueName(widgetId)
            )
        } else {
            ReminderWorker.cancelWidgetTimer(context, widgetId)
        }
        refreshAllGlanceWidgets(context)
    }

    suspend fun resetTimer(context: Context, db: KotoDatabase, widgetId: Long) {
        ReminderWorker.cancelWidgetTimer(context, widgetId)
        val now = System.currentTimeMillis()
        val updated = db.withTransaction {
            val spec = getById(db, widgetId) ?: return@withTransaction null
            val next = spec.copy(
                timerRunning = false,
                timerRemainingSeconds = spec.timerDurationSeconds,
                timerUpdatedAtMillis = now,
                updatedAtMillis = now
            )
            val existing = db.widgetDao().getById(widgetId) ?: return@withTransaction null
            db.widgetDao().upsert(existing.copy(specJson = WidgetSpecParser.encodeSpec(next), updatedAt = now))
            next
        }
        if (updated != null) refreshAllGlanceWidgets(context)
    }

    suspend fun bumpProgress(context: Context, db: KotoDatabase, widgetId: Long, delta: Int) {
        val now = System.currentTimeMillis()
        val updated = db.withTransaction {
            val spec = getById(db, widgetId) ?: return@withTransaction null
            val nextVal = (spec.progressCurrent + delta).coerceIn(0, spec.progressTotal.coerceAtLeast(1))
            val next = spec.copy(progressCurrent = nextVal, updatedAtMillis = now)
            val existing = db.widgetDao().getById(widgetId) ?: return@withTransaction null
            db.widgetDao().upsert(existing.copy(specJson = WidgetSpecParser.encodeSpec(next), updatedAt = now))
            next
        }
        if (updated != null) refreshAllGlanceWidgets(context)
    }

    suspend fun refreshWeather(context: Context, db: KotoDatabase, widgetId: Long): Result<WidgetSpec> =
        withContext(Dispatchers.IO) {
            val localSettings = runCatching { SettingsStore(context).localAiSettingsFlow.first() }.getOrNull()
            if (localSettings?.routerMode == RouterMode.OFFLINE) {
                return@withContext Result.failure(
                    IllegalStateException("Обновление погоды заблокировано: включён режим Offline.")
                )
            }
            val spec = getById(db, widgetId)
                ?: return@withContext Result.failure(IllegalArgumentException("Виджет не найден"))
            val city = spec.weatherCity.ifBlank { "Москва" }
            runCatching {
                val encodedCity = URLEncoder.encode(city, "UTF-8")
                val geoReq = Request.Builder()
                    .url("https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=ru")
                    .header("User-Agent", "KotoCompanion/2.1")
                    .build()
                val geoBody = http.newCall(geoReq).execute().use { res ->
                    if (!res.isSuccessful) error("HTTP ${res.code}")
                    res.body?.string().orEmpty()
                }
                val first = json.parseToJsonElement(geoBody).jsonObject["results"]
                    ?.jsonArray?.firstOrNull()?.jsonObject
                    ?: error("Город «$city» не найден")
                val lat = first["latitude"]?.jsonPrimitive?.doubleOrNull ?: error("Нет координат")
                val lon = first["longitude"]?.jsonPrimitive?.doubleOrNull ?: error("Нет координат")
                val displayCity = first["name"]?.jsonPrimitive?.content ?: city

                val wxReq = Request.Builder()
                    .url(
                        "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                            "&current=temperature_2m,relative_humidity_2m,weather_code" +
                            "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
                    )
                    .header("User-Agent", "KotoCompanion/2.1")
                    .build()
                val wxBody = http.newCall(wxReq).execute().use { res ->
                    if (!res.isSuccessful) error("HTTP ${res.code}")
                    res.body?.string().orEmpty()
                }
                val root = json.parseToJsonElement(wxBody).jsonObject
                val cur = root["current"]?.jsonObject
                val daily = root["daily"]?.jsonObject
                val temp = cur?.get("temperature_2m")?.jsonPrimitive?.doubleOrNull?.toInt()
                val humidity = cur?.get("relative_humidity_2m")?.jsonPrimitive?.intOrNull
                val code = cur?.get("weather_code")?.jsonPrimitive?.intOrNull ?: 0
                val high = daily?.get("temperature_2m_max")?.jsonArray?.firstOrNull()?.jsonPrimitive?.doubleOrNull?.toInt()
                val low = daily?.get("temperature_2m_min")?.jsonArray?.firstOrNull()?.jsonPrimitive?.doubleOrNull?.toInt()

                val updated = spec.copy(
                    weatherCity = displayCity,
                    weatherTempC = temp,
                    weatherCondition = weatherCodeToRu(code),
                    weatherHighC = high,
                    weatherLowC = low,
                    weatherHumidity = humidity,
                    subtitle = displayCity
                )
                saveWidget(context, db, updated)
                updated
            }
        }

    fun requestPinToHomeScreen(context: Context, widgetId: Long? = null): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, KotoGlanceWidgetReceiver::class.java)
        val callbackIntent = Intent(context, KotoGlanceWidgetReceiver::class.java).apply {
            action = ACTION_WIDGET_PINNED
            if (widgetId != null && widgetId > 0L) putExtra(EXTRA_PIN_WIDGET_ID, widgetId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        val successCallback = PendingIntent.getBroadcast(
            context,
            (widgetId ?: 0L).toInt(),
            callbackIntent,
            flags
        )
        return manager.requestPinAppWidget(provider, null, successCallback)
    }

    suspend fun refreshGlanceForAppWidget(context: Context, appWidgetId: Int) {
        runCatching {
            val mgr = GlanceAppWidgetManager(context)
            val glanceId = mgr.getGlanceIdBy(appWidgetId)
            KotoGlanceWidget().update(context, glanceId)
        }
    }

    suspend fun refreshAllGlanceWidgets(context: Context) {
        runCatching { KotoGlanceWidget().updateAll(context) }
    }

    fun formatDuration(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        val h = s / 3600L
        val m = (s % 3600L) / 60L
        val rem = s % 60L
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, rem)
        else String.format(Locale.US, "%02d:%02d", m, rem)
    }

    private fun weatherCodeToRu(code: Int): String = when (code) {
        0 -> "Ясно"
        1, 2 -> "Переменная облачность"
        3 -> "Облачно"
        45, 48 -> "Туман"
        51, 53, 55, 61, 63, 65, 80, 81, 82 -> "Дождь"
        71, 73, 75, 77, 85, 86 -> "Снег"
        95, 96, 99 -> "Гроза"
        else -> "Малооблачно"
    }

    const val ACTION_WIDGET_PINNED = "com.koto.companion.action.WIDGET_PINNED"
    const val EXTRA_PIN_WIDGET_ID = "extra_pin_widget_id"
}
