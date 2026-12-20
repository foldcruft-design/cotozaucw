package com.koto.companion.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.WidgetEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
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
import java.util.concurrent.TimeUnit

/**
 * Coordinates Koto Glass widget persistence in Room, real-time Glance updates,
 * interactive item mutations, AppWidget pinning, and optional weather refresh.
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

    suspend fun saveWidget(context: Context, db: KotoDatabase, spec: WidgetSpec): Long {
        val clean = spec.sanitized().copy(updatedAtMillis = System.currentTimeMillis())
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
        val savedId = db.widgetDao().upsert(entity)
        val finalized = clean.copy(id = savedId)
        db.widgetDao().upsert(
            entity.copy(
                id = savedId,
                specJson = WidgetSpecParser.encodeSpec(finalized)
            )
        )
        refreshAllGlanceWidgets(context)
        return savedId
    }

    suspend fun deleteWidget(context: Context, db: KotoDatabase, widgetId: Long) {
        db.widgetDao().deleteById(widgetId)
        refreshAllGlanceWidgets(context)
    }

    suspend fun toggleItemDone(context: Context, db: KotoDatabase, widgetId: Long, itemId: String) {
        val spec = getById(db, widgetId) ?: return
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
        saveWidget(
            context,
            db,
            spec.copy(
                items = updatedItems,
                progressCurrent = doneCount,
                progressTotal = updatedItems.size.coerceAtLeast(1)
            )
        )
    }

    suspend fun toggleTimer(context: Context, db: KotoDatabase, widgetId: Long) {
        val spec = getById(db, widgetId) ?: return
        val now = System.currentTimeMillis()
        val updated = if (spec.timerRunning) {
            val remaining = spec.effectiveTimerRemainingSeconds(now)
            spec.copy(timerRunning = false, timerRemainingSeconds = remaining, timerUpdatedAtMillis = now)
        } else {
            val startFrom = if (spec.timerRemainingSeconds <= 0L) spec.timerDurationSeconds else spec.timerRemainingSeconds
            spec.copy(timerRunning = true, timerRemainingSeconds = startFrom, timerUpdatedAtMillis = now)
        }
        saveWidget(context, db, updated)
    }

    suspend fun resetTimer(context: Context, db: KotoDatabase, widgetId: Long) {
        val spec = getById(db, widgetId) ?: return
        saveWidget(
            context,
            db,
            spec.copy(
                timerRunning = false,
                timerRemainingSeconds = spec.timerDurationSeconds,
                timerUpdatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun bumpProgress(context: Context, db: KotoDatabase, widgetId: Long, delta: Int) {
        val spec = getById(db, widgetId) ?: return
        val next = (spec.progressCurrent + delta).coerceIn(0, spec.progressTotal.coerceAtLeast(1))
        saveWidget(context, db, spec.copy(progressCurrent = next))
    }

    suspend fun refreshWeather(context: Context, db: KotoDatabase, widgetId: Long): Result<WidgetSpec> =
        withContext(Dispatchers.IO) {
            val spec = getById(db, widgetId)
                ?: return@withContext Result.failure(IllegalArgumentException("Виджет не найден"))
            val city = spec.weatherCity.ifBlank { "Москва" }
            runCatching {
                val encodedCity = URLEncoder.encode(city, "UTF-8")
                val geoReq = Request.Builder()
                    .url("https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=ru")
                    .header("User-Agent", "KotoCompanion/1.0")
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
                    .header("User-Agent", "KotoCompanion/1.0")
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

    fun requestPinToHomeScreen(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, KotoGlanceWidgetReceiver::class.java)
        val callback = Intent(context, KotoGlanceWidgetReceiver::class.java)
        return manager.requestPinAppWidget(provider, null, null)
            .also { _ -> callback.action = AppWidgetManager.ACTION_APPWIDGET_UPDATE }
    }

    suspend fun refreshAllGlanceWidgets(context: Context) {
        runCatching { KotoGlanceWidget().updateAll(context) }
    }

    fun formatDuration(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        val h = s / 3600L
        val m = (s % 3600L) / 60L
        val rem = s % 60L
        return if (h > 0) String.format("%d:%02d:%02d", h, m, rem)
        else String.format("%02d:%02d", m, rem)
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
}
