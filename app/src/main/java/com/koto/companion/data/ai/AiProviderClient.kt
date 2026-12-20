package com.koto.companion.data.ai

import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AiStreamEvent
import com.koto.companion.domain.model.ApiFormat
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.PromptMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Universal streaming AI client supporting:
 * OpenAI, Google Gemini, Anthropic Claude, DeepSeek, Mistral AI,
 * Groq, OpenRouter, xAI, Qwen (DashScope), and any OpenAI-compatible API.
 */
class AiProviderClient {

    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun fetchAvailableModels(
        provider: AiProviderType,
        apiKey: String,
        baseUrl: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() && provider != AiProviderType.CUSTOM) {
            return@withContext Result.failure(IllegalArgumentException("Укажите API-ключ для ${provider.displayName}"))
        }
        val cleanBase = baseUrl.trim().trimEnd('/').ifEmpty { provider.defaultBaseUrl }
        val request = when (provider.apiFormat) {
            ApiFormat.GOOGLE_GEMINI -> {
                Request.Builder()
                    .url("$cleanBase/models?key=$apiKey")
                    .get()
                    .build()
            }
            ApiFormat.ANTHROPIC_MESSAGES -> {
                Request.Builder()
                    .url("$cleanBase/models")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .get()
                    .build()
            }
            ApiFormat.OPENAI_COMPATIBLE -> {
                Request.Builder()
                    .url("$cleanBase/models")
                    .apply {
                        if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey")
                        if (provider == AiProviderType.OPENROUTER) {
                            header("HTTP-Referer", "https://koto.companion.app")
                            header("X-Title", "Koto AI Companion")
                        }
                    }
                    .get()
                    .build()
            }
        }

        try {
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException(formatHttpError(response.code, bodyStr, response.header("Retry-After"))))
                }
                val models = parseModelsResponse(provider.apiFormat, bodyStr)
                if (models.isEmpty()) {
                    Result.failure(IOException("Провайдер вернул пустой список моделей"))
                } else {
                    Result.success(models.sorted())
                }
            }
        } catch (e: IOException) {
            Result.failure(IOException("Нет соединения с сервером: ${e.message ?: "проверьте интернет"}"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun testConnection(
        provider: AiProviderType,
        apiKey: String,
        baseUrl: String,
        model: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val result = fetchAvailableModels(provider, apiKey, baseUrl)
        result.fold(
            onSuccess = { models ->
                val matched = if (model.isNotBlank() && models.contains(model)) {
                    "Модель «$model» доступна."
                } else {
                    "Найдено моделей: ${models.size}."
                }
                Result.success("Подключение успешно! $matched")
            },
            onFailure = { err -> Result.failure(err) }
        )
    }

    fun streamChat(
        provider: AiProviderType,
        apiKey: String,
        baseUrl: String,
        model: String,
        systemInstruction: String,
        messages: List<PromptMessage>,
        params: GenerationParams
    ): Flow<AiStreamEvent> = flow {
        if (apiKey.isBlank() && provider != AiProviderType.CUSTOM) {
            emit(AiStreamEvent.Failed("Не задан API-ключ для ${provider.displayName}. Откройте «Провайдеры»."))
            return@flow
        }
        val cleanBase = baseUrl.trim().trimEnd('/').ifEmpty { provider.defaultBaseUrl }
        val resolvedModel = model.trim().ifEmpty { provider.defaultModelHint }

        val request = try {
            buildStreamingRequest(
                provider = provider,
                apiKey = apiKey,
                cleanBase = cleanBase,
                model = resolvedModel,
                systemInstruction = systemInstruction,
                messages = messages,
                params = params
            )
        } catch (e: Exception) {
            emit(AiStreamEvent.Failed("Ошибка формирования запроса: ${e.message}"))
            return@flow
        }

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string().orEmpty()
                    val retryAfter = response.header("Retry-After")?.toIntOrNull()
                    emit(
                        AiStreamEvent.Failed(
                            message = formatHttpError(response.code, errBody, response.header("Retry-After")),
                            httpCode = response.code,
                            retryAfterSeconds = retryAfter
                        )
                    )
                    return@flow
                }

                val reader: BufferedReader = response.body?.byteStream()?.bufferedReader()
                    ?: run {
                        emit(AiStreamEvent.Failed("Пустой ответ от сервера"))
                        return@flow
                    }

                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val raw = line?.trim().orEmpty()
                    if (raw.isEmpty() || raw.startsWith(":")) continue
                    if (!raw.startsWith("data:")) continue
                    val data = raw.removePrefix("data:").trim()
                    if (data == "[DONE]") break

                    val delta = SseDeltaParser.extractDelta(provider.apiFormat, data, json)
                    if (!delta.isNullOrEmpty()) {
                        emit(AiStreamEvent.Delta(delta))
                    }
                }
                emit(AiStreamEvent.Completed)
            }
        } catch (e: IOException) {
            emit(AiStreamEvent.Failed("Ошибка сети: проверьте интернет-соединение (${e.message ?: "timeout"})"))
        } catch (e: Exception) {
            emit(AiStreamEvent.Failed("Непредвиденная ошибка: ${e.message ?: "unknown"}"))
        }
    }.flowOn(Dispatchers.IO)

    private fun buildStreamingRequest(
        provider: AiProviderType,
        apiKey: String,
        cleanBase: String,
        model: String,
        systemInstruction: String,
        messages: List<PromptMessage>,
        params: GenerationParams
    ): Request {
        return when (provider.apiFormat) {
            ApiFormat.OPENAI_COMPATIBLE -> {
                val payload = buildJsonObject {
                    put("model", model)
                    put("stream", true)
                    put("temperature", params.temperature)
                    put("top_p", params.topP)
                    put("max_tokens", params.maxTokens)
                    putJsonArray("messages") {
                        if (systemInstruction.isNotBlank()) {
                            add(buildJsonObject {
                                put("role", "system")
                                put("content", systemInstruction)
                            })
                        }
                        messages.forEach { msg ->
                            add(buildJsonObject {
                                put("role", msg.role)
                                if (msg.attachments.isEmpty()) {
                                    put("content", msg.text)
                                } else {
                                    putJsonArray("content") {
                                        add(buildJsonObject {
                                            put("type", "text")
                                            put("text", msg.text)
                                        })
                                        msg.attachments.filter { it.mimeType.startsWith("image/") }.forEach { att ->
                                            add(buildJsonObject {
                                                put("type", "image_url")
                                                putJsonObject("image_url") {
                                                    put("url", "data:${att.mimeType};base64,${att.base64Data}")
                                                }
                                            })
                                        }
                                    }
                                }
                            })
                        }
                    }
                }
                Request.Builder()
                    .url("$cleanBase/chat/completions")
                    .header("Accept", "text/event-stream")
                    .apply {
                        if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey")
                        if (provider == AiProviderType.OPENROUTER) {
                            header("HTTP-Referer", "https://koto.companion.app")
                            header("X-Title", "Koto AI Companion")
                        }
                    }
                    .post(payload.toString().toRequestBody(mediaType))
                    .build()
            }

            ApiFormat.GOOGLE_GEMINI -> {
                val modelPath = if (model.startsWith("models/")) model else "models/$model"
                val payload = buildJsonObject {
                    if (systemInstruction.isNotBlank()) {
                        putJsonObject("systemInstruction") {
                            putJsonArray("parts") {
                                add(buildJsonObject { put("text", systemInstruction) })
                            }
                        }
                    }
                    putJsonArray("contents") {
                        messages.forEach { msg ->
                            val geminiRole = if (msg.role == "assistant") "model" else "user"
                            add(buildJsonObject {
                                put("role", geminiRole)
                                putJsonArray("parts") {
                                    add(buildJsonObject { put("text", msg.text) })
                                    msg.attachments.forEach { att ->
                                        add(buildJsonObject {
                                            putJsonObject("inlineData") {
                                                put("mimeType", att.mimeType)
                                                put("data", att.base64Data)
                                            }
                                        })
                                    }
                                }
                            })
                        }
                    }
                    putJsonObject("generationConfig") {
                        put("temperature", params.temperature)
                        put("topP", params.topP)
                        put("maxOutputTokens", params.maxTokens)
                    }
                }
                Request.Builder()
                    .url("$cleanBase/$modelPath:streamGenerateContent?alt=sse&key=$apiKey")
                    .header("Accept", "text/event-stream")
                    .post(payload.toString().toRequestBody(mediaType))
                    .build()
            }

            ApiFormat.ANTHROPIC_MESSAGES -> {
                val payload = buildJsonObject {
                    put("model", model)
                    put("max_tokens", params.maxTokens)
                    put("temperature", params.temperature.coerceIn(0f, 1f))
                    put("stream", true)
                    if (systemInstruction.isNotBlank()) {
                        put("system", systemInstruction)
                    }
                    putJsonArray("messages") {
                        messages.forEach { msg ->
                            val role = if (msg.role == "assistant") "assistant" else "user"
                            add(buildJsonObject {
                                put("role", role)
                                if (msg.attachments.isEmpty()) {
                                    put("content", msg.text)
                                } else {
                                    putJsonArray("content") {
                                        msg.attachments.filter { it.mimeType.startsWith("image/") }.forEach { att ->
                                            add(buildJsonObject {
                                                put("type", "image")
                                                putJsonObject("source") {
                                                    put("type", "base64")
                                                    put("media_type", att.mimeType)
                                                    put("data", att.base64Data)
                                                }
                                            })
                                        }
                                        add(buildJsonObject {
                                            put("type", "text")
                                            put("text", msg.text)
                                        })
                                    }
                                }
                            })
                        }
                    }
                }
                Request.Builder()
                    .url("$cleanBase/messages")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .header("Accept", "text/event-stream")
                    .post(payload.toString().toRequestBody(mediaType))
                    .build()
            }
        }
    }

    private fun parseModelsResponse(format: ApiFormat, body: String): List<String> {
        val root = json.parseToJsonElement(body).jsonObject
        return when (format) {
            ApiFormat.GOOGLE_GEMINI -> {
                val models = root["models"]?.jsonArray ?: JsonArray(emptyList())
                models.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                    if (methods.isNotEmpty() && !methods.contains("generateContent")) return@mapNotNull null
                    obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")
                }
            }
            ApiFormat.ANTHROPIC_MESSAGES, ApiFormat.OPENAI_COMPATIBLE -> {
                val data = root["data"]?.jsonArray ?: JsonArray(emptyList())
                data.mapNotNull { elem ->
                    elem.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                }
            }
        }
    }

    private fun formatHttpError(code: Int, body: String, retryAfter: String?): String {
        val serverMsg = runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            val errObj = root["error"]
            when (errObj) {
                is JsonObject -> errObj["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> errObj.contentOrNull
                else -> root["message"]?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()

        return when (code) {
            401 -> "Неверный API-ключ или доступ отклонён (HTTP 401). ${serverMsg.orEmpty()}".trim()
            403 -> "Доступ запрещён (HTTP 403). Проверьте права ключа. ${serverMsg.orEmpty()}".trim()
            404 -> "Модель или адрес API не найдены (HTTP 404). ${serverMsg.orEmpty()}".trim()
            429 -> {
                val waitHint = if (!retryAfter.isNullOrBlank()) " Повторите через $retryAfter сек." else ""
                "Превышен лимит запросов (HTTP 429).$waitHint ${serverMsg.orEmpty()}".trim()
            }
            in 500..599 -> "Временная ошибка сервера провайдера (HTTP $code). ${serverMsg.orEmpty()}".trim()
            else -> "Ошибка API (HTTP $code). ${serverMsg ?: body.take(180)}".trim()
        }
    }

    companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
    }
}

object SseDeltaParser {
    fun extractDelta(format: ApiFormat, dataJson: String, json: Json = Json { ignoreUnknownKeys = true }): String? {
        return runCatching {
            val obj = json.parseToJsonElement(dataJson).jsonObject
            when (format) {
                ApiFormat.OPENAI_COMPATIBLE -> {
                    val choices = obj["choices"]?.jsonArray ?: return null
                    val first = choices.firstOrNull()?.jsonObject ?: return null
                    val delta = first["delta"]?.jsonObject ?: return null
                    delta["content"]?.jsonPrimitive?.contentOrNull
                }
                ApiFormat.GOOGLE_GEMINI -> {
                    val candidates = obj["candidates"]?.jsonArray ?: return null
                    val content = candidates.firstOrNull()?.jsonObject?.get("content")?.jsonObject ?: return null
                    val parts = content["parts"]?.jsonArray ?: return null
                    parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("")
                }
                ApiFormat.ANTHROPIC_MESSAGES -> {
                    val type = obj["type"]?.jsonPrimitive?.contentOrNull
                    if (type != "content_block_delta") return null
                    obj["delta"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
                }
            }
        }.getOrNull()
    }
}
