package com.koto.companion.data.localai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

@Serializable
data class NativeCapabilities(
    val nativeLibraryLoaded: Boolean = false,
    val hasLlamaCpp: Boolean = false,
    val vulkanCompiled: Boolean = false,
    val gpuOffloadSupported: Boolean = false,
    val npuSupported: Boolean = false,
    val arm64: Boolean = false,
    val neon: Boolean = false,
    val fp16: Boolean = false,
    val dotprod: Boolean = false,
    val i8mm: Boolean = false,
    val llamaTag: String = "",
    val loadError: String? = null
)

data class NativeLoadResult(
    val ok: Boolean,
    val loadMs: Long = 0L,
    val modelSizeBytes: Long = 0L,
    val nCtx: Int = 0,
    val nThreads: Int = 0,
    val gpuLayers: Int = 0,
    val kvType: String = "f16",
    val archName: String = "",
    val hasChatTemplate: Boolean = false,
    val errorCode: String? = null,
    val error: String? = null,
    val nativeLog: String? = null
)

data class NativeGenerateResult(
    val ok: Boolean,
    val stopped: Boolean = false,
    val promptTokens: Int = 0,
    val generatedTokens: Int = 0,
    val prefillTokPerSec: Double = 0.0,
    val decodeTokPerSec: Double = 0.0,
    val errorCode: String? = null,
    val error: String? = null,
    val nativeLog: String? = null
)

data class NativeBenchmarkResult(
    val ok: Boolean,
    val promptTokens: Int = 0,
    val genTokens: Int = 0,
    val prefillTokPerSec: Double = 0.0,
    val decodeTokPerSec: Double = 0.0,
    val loadMs: Long = 0L,
    val modelSizeBytes: Long = 0L,
    val gpuLayers: Int = 0,
    val error: String? = null
)

interface LlamaTokenCallback {
    fun onToken(piece: String)
}

/**
 * Thin JNI wrapper around libkoto_llama.so (llama.cpp b5401+).
 * Gracefully reports missing native binaries in JVM tests or non-ARM64 environments
 * without ever simulating or faking inference results.
 */
object LlamaBridge {
    private val json = Json { ignoreUnknownKeys = true }

    private val libraryLoadError: String? = try {
        System.loadLibrary("koto_llama")
        null
    } catch (t: UnsatisfiedLinkError) {
        t.message ?: "libkoto_llama.so не найдена"
    } catch (t: SecurityException) {
        t.message ?: "Загрузка libkoto_llama.so запрещена"
    }

    val isLibraryLoaded: Boolean
        get() = libraryLoadError == null

    fun getCapabilities(): NativeCapabilities {
        if (!isLibraryLoaded) {
            return NativeCapabilities(
                nativeLibraryLoaded = false,
                loadError = libraryLoadError
            )
        }
        val raw = runCatching { nativeGetCapabilitiesJson() }.getOrElse {
            return NativeCapabilities(nativeLibraryLoaded = true, loadError = it.message)
        }
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            NativeCapabilities(
                nativeLibraryLoaded = true,
                hasLlamaCpp = obj["hasLlamaCpp"]?.jsonPrimitive?.booleanOrNull ?: false,
                vulkanCompiled = obj["vulkanCompiled"]?.jsonPrimitive?.booleanOrNull ?: false,
                gpuOffloadSupported = obj["gpuOffloadSupported"]?.jsonPrimitive?.booleanOrNull ?: false,
                npuSupported = obj["npuSupported"]?.jsonPrimitive?.booleanOrNull ?: false,
                arm64 = obj["arm64"]?.jsonPrimitive?.booleanOrNull ?: false,
                neon = obj["neon"]?.jsonPrimitive?.booleanOrNull ?: false,
                fp16 = obj["fp16"]?.jsonPrimitive?.booleanOrNull ?: false,
                dotprod = obj["dotprod"]?.jsonPrimitive?.booleanOrNull ?: false,
                i8mm = obj["i8mm"]?.jsonPrimitive?.booleanOrNull ?: false,
                llamaTag = obj["llamaTag"]?.jsonPrimitive?.content ?: ""
            )
        }.getOrElse {
            NativeCapabilities(nativeLibraryLoaded = true, loadError = it.message)
        }
    }

    fun loadModel(
        path: String,
        nCtx: Int,
        nBatch: Int,
        nThreads: Int,
        nGpuLayers: Int,
        kvCacheType: String,
        useMmap: Boolean,
        useMlock: Boolean
    ): NativeLoadResult {
        if (!isLibraryLoaded) {
            return NativeLoadResult(
                ok = false,
                errorCode = "NO_LIBRARY",
                error = "Нативная библиотека llama.cpp недоступна (${libraryLoadError ?: "arm64-v8a required"})."
            )
        }
        val raw = nativeLoadModel(path, nCtx, nBatch, nThreads, nGpuLayers, kvCacheType, useMmap, useMlock)
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            NativeLoadResult(
                ok = obj["ok"]?.jsonPrimitive?.booleanOrNull ?: false,
                loadMs = obj["loadMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                modelSizeBytes = obj["modelSizeBytes"]?.jsonPrimitive?.longOrNull ?: 0L,
                nCtx = obj["nCtx"]?.jsonPrimitive?.intOrNull ?: nCtx,
                nThreads = obj["nThreads"]?.jsonPrimitive?.intOrNull ?: nThreads,
                gpuLayers = obj["gpuLayers"]?.jsonPrimitive?.intOrNull ?: 0,
                kvType = obj["kvType"]?.jsonPrimitive?.content ?: kvCacheType,
                archName = obj["archName"]?.jsonPrimitive?.content.orEmpty(),
                hasChatTemplate = obj["hasChatTemplate"]?.jsonPrimitive?.booleanOrNull ?: false,
                errorCode = obj["errorCode"]?.jsonPrimitive?.content,
                error = obj["error"]?.jsonPrimitive?.content,
                nativeLog = obj["nativeLog"]?.jsonPrimitive?.content
            )
        }.getOrElse {
            NativeLoadResult(ok = false, errorCode = "JNI_PARSE", error = "Ошибка ответа JNI: ${it.message}")
        }
    }

    fun unloadModel() {
        if (isLibraryLoaded) runCatching { nativeUnloadModel() }
    }

    fun stopGeneration() {
        if (isLibraryLoaded) runCatching { nativeStop() }
    }

    fun clearKvCache() {
        if (isLibraryLoaded) runCatching { nativeClearKvCache() }
    }

    fun isModelLoaded(): Boolean =
        isLibraryLoaded && runCatching { nativeIsModelLoaded() }.getOrDefault(false)

    fun formatChatTemplate(
        roles: Array<String>,
        contents: Array<String>,
        addAssistant: Boolean = true
    ): String? {
        if (!isLibraryLoaded || roles.isEmpty() || roles.size != contents.size) return null
        return runCatching { nativeFormatChatTemplate(roles, contents, addAssistant) }.getOrNull()
    }

    fun generateStream(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        minP: Float,
        repeatPenalty: Float = 1.08f,
        seed: Int,
        callback: LlamaTokenCallback
    ): NativeGenerateResult {
        if (!isLibraryLoaded) {
            return NativeGenerateResult(ok = false, errorCode = "NO_LIBRARY", error = "Нативный движок llama.cpp недоступен")
        }
        val raw = nativeGenerateStream(prompt, maxTokens, temperature, topP, topK, minP, repeatPenalty, seed, callback)
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            NativeGenerateResult(
                ok = obj["ok"]?.jsonPrimitive?.booleanOrNull ?: false,
                stopped = obj["stopped"]?.jsonPrimitive?.booleanOrNull ?: false,
                promptTokens = obj["promptTokens"]?.jsonPrimitive?.intOrNull ?: 0,
                generatedTokens = obj["generatedTokens"]?.jsonPrimitive?.intOrNull ?: 0,
                prefillTokPerSec = obj["prefillTokPerSec"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                decodeTokPerSec = obj["decodeTokPerSec"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                errorCode = obj["errorCode"]?.jsonPrimitive?.content,
                error = obj["error"]?.jsonPrimitive?.content,
                nativeLog = obj["nativeLog"]?.jsonPrimitive?.content
            )
        }.getOrElse {
            NativeGenerateResult(ok = false, errorCode = "JNI_PARSE", error = "Ошибка генерации JNI: ${it.message}")
        }
    }

    fun runBenchmark(promptTokens: Int = 128, genTokens: Int = 64): NativeBenchmarkResult {
        if (!isLibraryLoaded) {
            return NativeBenchmarkResult(ok = false, error = "Нативный движок llama.cpp недоступен")
        }
        val raw = nativeRunBenchmark(promptTokens, genTokens)
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            NativeBenchmarkResult(
                ok = obj["ok"]?.jsonPrimitive?.booleanOrNull ?: false,
                promptTokens = obj["promptTokens"]?.jsonPrimitive?.intOrNull ?: 0,
                genTokens = obj["genTokens"]?.jsonPrimitive?.intOrNull ?: 0,
                prefillTokPerSec = obj["prefillTokPerSec"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                decodeTokPerSec = obj["decodeTokPerSec"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                loadMs = obj["loadMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                modelSizeBytes = obj["modelSizeBytes"]?.jsonPrimitive?.longOrNull ?: 0L,
                gpuLayers = obj["gpuLayers"]?.jsonPrimitive?.intOrNull ?: 0,
                error = obj["error"]?.jsonPrimitive?.content
            )
        }.getOrElse {
            NativeBenchmarkResult(ok = false, error = "Ошибка benchmark JNI: ${it.message}")
        }
    }

    private external fun nativeGetCapabilitiesJson(): String
    private external fun nativeLoadModel(
        path: String,
        nCtx: Int,
        nBatch: Int,
        nThreads: Int,
        nGpuLayers: Int,
        kvCacheType: String,
        useMmap: Boolean,
        useMlock: Boolean
    ): String
    private external fun nativeUnloadModel()
    private external fun nativeStop()
    private external fun nativeClearKvCache()
    private external fun nativeIsModelLoaded(): Boolean
    private external fun nativeFormatChatTemplate(
        roles: Array<String>,
        contents: Array<String>,
        addAssistant: Boolean
    ): String?
    private external fun nativeGenerateStream(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        minP: Float,
        repeatPenalty: Float,
        seed: Int,
        callback: LlamaTokenCallback
    ): String
    private external fun nativeRunBenchmark(promptTokens: Int, genTokens: Int): String
}
