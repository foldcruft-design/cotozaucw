package com.koto.companion.data.localai

import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.LocalAiSettings
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.domain.model.AiStreamEvent
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.PromptMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class LocalRuntimeState(
    val loadedModelId: String? = null,
    val loadedModelName: String = "",
    val loadedArch: String = "",
    val usesEmbeddedTemplate: Boolean = false,
    val isLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val isCancelling: Boolean = false,
    val lastLoadMs: Long = 0L,
    val lastDecodeTokPerSec: Double = 0.0,
    val lastPrefillTokPerSec: Double = 0.0,
    val activeCtx: Int = 0,
    val activeThreads: Int = 0,
    val activeBackend: String = "",
    val activeKvType: String = "",
    val lastErrorCode: String? = null,
    val statusNote: String = "Модель не загружена"
)

/**
 * Coordinates real on-device GGUF inference through LlamaBridge (llama.cpp b5401+ JNI).
 * Enforces:
 * - Strictly 1 loaded model at a time with Mutex serialization (zero load/unload races)
 * - Safe automatic fallback retry on CONTEXT_ALLOC / OOM / GPU failure (reduced ctx + CPU + F16 KV)
 * - Embedded GGUF chat template formatting via llama_model_chat_template
 * - RAM safety headroom & thermal protection
 * - Off-main-thread unload on Game Mode
 * - Zero network requests inside local generation
 */
class LocalInferenceEngine(
    private val db: KotoDatabase,
    private val settingsStore: SettingsStore,
    private val deviceProfiler: DeviceProfiler
) {
    private val engineMutex = Mutex()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(LocalRuntimeState())
    val state: StateFlow<LocalRuntimeState> = _state.asStateFlow()

    suspend fun loadModel(
        modelId: String,
        forceReload: Boolean = false
    ): Result<NativeLoadResult> = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            if (!forceReload && _state.value.loadedModelId == modelId && LlamaBridge.isModelLoaded()) {
                return@withLock Result.success(
                    NativeLoadResult(
                        ok = true,
                        loadMs = _state.value.lastLoadMs,
                        nCtx = _state.value.activeCtx,
                        nThreads = _state.value.activeThreads,
                        kvType = _state.value.activeKvType,
                        archName = _state.value.loadedArch,
                        hasChatTemplate = _state.value.usesEmbeddedTemplate
                    )
                )
            }

            val entity = db.localModelDao().getById(modelId)
                ?: return@withLock Result.failure(IllegalStateException("Модель не найдена в локальном каталоге"))
            val file = File(entity.localPath)
            if (!file.exists() || entity.status != "READY") {
                return@withLock Result.failure(IllegalStateException("Файл модели не готов к запуску (${entity.status})"))
            }
            if (!ModelDownloadManager.verifyGgufHeader(file).valid) {
                db.localModelDao().upsert(entity.copy(status = "CORRUPT", updatedAt = System.currentTimeMillis()))
                return@withLock Result.failure(IllegalStateException("Файл ${entity.displayName} повреждён (ошибка структуры GGUF)."))
            }

            val settings = settingsStore.localAiSettingsFlow.first()
            val hw = deviceProfiler.snapshot(settings.performanceProfile)
            if (hw.thermalLevel.shouldUnload) {
                return@withLock Result.failure(
                    IllegalStateException("Температура устройства слишком высокая (${hw.batteryTempC} °C). Подождите охлаждения.")
                )
            }

            if (entity.ramEstimateMb > hw.safeModelBudgetMb) {
                return@withLock Result.failure(
                    IllegalStateException(
                        "Недостаточно свободной RAM для ${entity.displayName} " +
                            "(оценка ~${entity.ramEstimateMb} МБ, безопасный бюджет ${hw.safeModelBudgetMb} МБ)."
                    )
                )
            }

            val vulkanReady = hw.capabilities.vulkanCompiled && hw.capabilities.gpuOffloadSupported
            val tuning = DeviceTuningMath.recommendTuning(
                profile = settings.performanceProfile,
                cpuCores = hw.cpuCores,
                safeModelBudgetMb = hw.safeModelBudgetMb,
                modelEstimatedRamMb = entity.ramEstimateMb,
                thermalLevel = hw.thermalLevel,
                vulkanReady = vulkanReady,
                isOnePlusAce3 = hw.isOnePlusAce3,
                userCtxOverride = settings.ctxOverride.takeIf { it > 0 },
                userThreadsOverride = settings.threadsOverride.takeIf { it > 0 },
                userKvOverride = settings.kvCacheType.takeIf { it != "auto" }
            )

            val effectiveCtx = if (hw.lowMemoryFlag && settings.autoShrinkCtxOnLowRam) {
                minOf(tuning.nCtx, 1024)
            } else {
                tuning.nCtx
            }

            _state.value = _state.value.copy(
                isLoading = true,
                isCancelling = false,
                lastErrorCode = null,
                statusNote = "Загружаю ${entity.displayName}…"
            )

            var res = LlamaBridge.loadModel(
                path = file.absolutePath,
                nCtx = effectiveCtx,
                nBatch = tuning.nBatch,
                nThreads = tuning.nThreads,
                nGpuLayers = tuning.gpuLayers,
                kvCacheType = tuning.kvCacheType,
                useMmap = tuning.useMmap,
                useMlock = tuning.useMlock
            )

            // Safe automatic fallback retry: CPU backend + halved ctx + F16 KV
            if (!res.ok && res.errorCode in setOf("CONTEXT_ALLOC", "OOM_RAM", "UNKNOWN")) {
                val fallbackCtx = (effectiveCtx / 2).coerceIn(512, 2048)
                val fallbackBatch = minOf(tuning.nBatch, fallbackCtx, 128)
                _state.value = _state.value.copy(
                    statusNote = "Повтор загрузки ${entity.displayName} (CPU · ctx $fallbackCtx · F16)…"
                )
                res = LlamaBridge.loadModel(
                    path = file.absolutePath,
                    nCtx = fallbackCtx,
                    nBatch = fallbackBatch,
                    nThreads = tuning.nThreads.coerceAtMost(4),
                    nGpuLayers = 0,
                    kvCacheType = "f16",
                    useMmap = true,
                    useMlock = false
                )
            }

            if (res.ok) {
                _state.value = LocalRuntimeState(
                    loadedModelId = entity.id,
                    loadedModelName = entity.displayName,
                    loadedArch = res.archName,
                    usesEmbeddedTemplate = res.hasChatTemplate,
                    isLoading = false,
                    isGenerating = false,
                    isCancelling = false,
                    lastLoadMs = res.loadMs,
                    activeCtx = res.nCtx,
                    activeThreads = res.nThreads,
                    activeBackend = if (res.gpuLayers > 0) "Vulkan (эксперим.)" else "CPU ARM64 NEON",
                    activeKvType = res.kvType.uppercase(Locale.US),
                    lastErrorCode = null,
                    statusNote = "Готова · ${res.loadMs} мс · ctx ${res.nCtx} · ${res.kvType.uppercase(Locale.US)}"
                )
                Result.success(res)
            } else {
                val detail = buildString {
                    append(res.error ?: "Ошибка загрузки модели")
                    if (!res.nativeLog.isNullOrBlank()) {
                        append("\n[").append(res.errorCode ?: "ERR").append("] ").append(res.nativeLog.take(180))
                    }
                }
                _state.value = _state.value.copy(
                    loadedModelId = null,
                    loadedModelName = "",
                    isLoading = false,
                    isCancelling = false,
                    lastErrorCode = res.errorCode,
                    statusNote = res.error ?: "Ошибка загрузки модели"
                )
                Result.failure(IllegalStateException(detail))
            }
        }
    }

    fun unloadModel(reason: String = "Модель выгружена из RAM") {
        LlamaBridge.stopGeneration()
        LlamaBridge.unloadModel()
        _state.value = LocalRuntimeState(statusNote = reason)
    }

    fun unloadModelAsync(reason: String = "Модель выгружена из RAM") {
        LlamaBridge.stopGeneration()
        ioScope.launch {
            engineMutex.withLock {
                LlamaBridge.unloadModel()
                _state.value = LocalRuntimeState(statusNote = reason)
            }
        }
    }

    fun stopGeneration() {
        if (_state.value.isGenerating) {
            _state.value = _state.value.copy(isCancelling = true, statusNote = "Останавливаю генерацию…")
        }
        LlamaBridge.stopGeneration()
    }

    fun clearKvCache() {
        ioScope.launch { LlamaBridge.clearKvCache() }
    }

    /**
     * Unloads model asynchronously on Dispatchers.IO so Android's main thread never stalls
     * when Game Mode hides the desktop mascot overlay.
     */
    fun onGameModeChanged(inGame: Boolean) {
        if (inGame && (_state.value.loadedModelId != null || _state.value.isGenerating)) {
            unloadModelAsync("Выгружена для освобождения RAM в игровом режиме")
        }
    }

    fun streamLocalChat(
        modelId: String,
        systemInstruction: String,
        messages: List<PromptMessage>,
        params: GenerationParams
    ): Flow<AiStreamEvent> = channelFlow {
        val loaded = loadModel(modelId)
        if (loaded.isFailure) {
            send(AiStreamEvent.Failed(loaded.exceptionOrNull()?.message ?: "Не удалось запустить локальную модель"))
            return@channelFlow
        }

        val settings = settingsStore.localAiSettingsFlow.first()
        val hw = deviceProfiler.snapshot(settings.performanceProfile)
        if (hw.thermalLevel.shouldUnload) {
            unloadModelAsync("Критическая температура (${hw.batteryTempC} °C)")
            send(AiStreamEvent.Failed("Генерация остановлена из-за перегрева устройства (${hw.batteryTempC} °C)."))
            return@channelFlow
        }

        val spec = LocalModelCatalog.findById(modelId)
        val templateFamily = spec?.templateFamily ?: "chatml"
        val promptCharsBudget = (_state.value.activeCtx.coerceAtLeast(1024) * 3).coerceAtMost(14_000)
        val trimmedMessages = LocalChatTemplateFormatter.trimMessages(messages, promptCharsBudget)

        val formattedPrompt = if (_state.value.usesEmbeddedTemplate) {
            val roles = mutableListOf<String>()
            val contents = mutableListOf<String>()
            if (systemInstruction.isNotBlank()) {
                roles.add("system")
                contents.add(systemInstruction.trim())
            }
            trimmedMessages.forEach { m ->
                roles.add(if (m.role == "assistant" || m.role == "model") "assistant" else "user")
                contents.add(m.text.trim())
            }
            LlamaBridge.formatChatTemplate(roles.toTypedArray(), contents.toTypedArray(), addAssistant = true)
                ?: LocalChatTemplateFormatter.format(templateFamily, systemInstruction, trimmedMessages, promptCharsBudget)
        } else {
            LocalChatTemplateFormatter.format(templateFamily, systemInstruction, trimmedMessages, promptCharsBudget)
        }

        _state.value = _state.value.copy(
            isGenerating = true,
            isCancelling = false,
            lastErrorCode = null,
            statusNote = "Генерирую офлайн (${_state.value.loadedModelName})…"
        )

        val genResult = engineMutex.withLock {
            withContext(Dispatchers.IO) {
                LlamaBridge.generateStream(
                    prompt = formattedPrompt,
                    maxTokens = params.maxTokens.coerceIn(64, 2048),
                    temperature = params.temperature,
                    topP = params.topP,
                    topK = 40,
                    minP = 0.05f,
                    seed = (System.currentTimeMillis() and 0x7FFFFFFFL).toInt(),
                    callback = object : LlamaTokenCallback {
                        override fun onToken(piece: String) {
                            trySend(AiStreamEvent.Delta(piece))
                        }
                    }
                )
            }
        }

        _state.value = _state.value.copy(
            isGenerating = false,
            isCancelling = false,
            lastDecodeTokPerSec = genResult.decodeTokPerSec,
            lastPrefillTokPerSec = genResult.prefillTokPerSec,
            lastErrorCode = genResult.errorCode,
            statusNote = when {
                genResult.ok && genResult.stopped -> "Остановлено пользователем"
                genResult.ok -> String.format(
                    Locale.US,
                    "%.1f tok/s · ctx %d · %s",
                    genResult.decodeTokPerSec,
                    _state.value.activeCtx,
                    _state.value.activeKvType.ifBlank { "F16" }
                )
                else -> genResult.error ?: "Ошибка генерации"
            }
        )

        if (genResult.ok) {
            send(AiStreamEvent.Completed)
        } else {
            send(AiStreamEvent.Failed(genResult.error ?: "Ошибка локального инференса"))
        }
    }

    suspend fun runBenchmark(modelId: String): Result<NativeBenchmarkResult> = withContext(Dispatchers.IO) {
        val loaded = loadModel(modelId)
        if (loaded.isFailure) {
            return@withContext Result.failure(loaded.exceptionOrNull() ?: IllegalStateException("Ошибка загрузки"))
        }
        val beforeRam = deviceProfiler.snapshot().availableRamMb
        _state.value = _state.value.copy(isGenerating = true, isCancelling = false, statusNote = "Выполняю benchmark…")
        val bench = engineMutex.withLock {
            LlamaBridge.runBenchmark(promptTokens = 128, genTokens = 64)
        }
        val afterRam = deviceProfiler.snapshot().availableRamMb
        val ramDelta = (beforeRam - afterRam).coerceAtLeast(0L)

        if (bench.ok) {
            val estRam = (bench.modelSizeBytes / (1024L * 1024L)).coerceAtLeast(ramDelta)
            db.localModelDao().updateBenchmark(
                id = modelId,
                decodeTps = bench.decodeTokPerSec,
                prefillTps = bench.prefillTokPerSec,
                loadMs = bench.loadMs,
                ramMb = estRam,
                updatedAt = System.currentTimeMillis()
            )
            _state.value = _state.value.copy(
                isGenerating = false,
                isCancelling = false,
                lastDecodeTokPerSec = bench.decodeTokPerSec,
                lastPrefillTokPerSec = bench.prefillTokPerSec,
                statusNote = String.format(Locale.US, "Benchmark: %.1f tok/s · %d мс", bench.decodeTokPerSec, bench.loadMs)
            )
            Result.success(bench)
        } else {
            _state.value = _state.value.copy(
                isGenerating = false,
                isCancelling = false,
                statusNote = bench.error ?: "Benchmark не выполнен"
            )
            Result.failure(IllegalStateException(bench.error ?: "Ошибка benchmark"))
        }
    }

    suspend fun getCandidates(): List<LocalModelCandidate> = withContext(Dispatchers.IO) {
        val stored = db.localModelDao().getAll().filter { it.status == "READY" && File(it.localPath).exists() }
        stored.map { entity ->
            val purpose = runCatching { ModelPurpose.valueOf(entity.purpose) }.getOrDefault(ModelPurpose.GENERAL)
            LocalModelCandidate(
                id = entity.id,
                displayName = entity.displayName,
                purpose = purpose,
                estimatedRamMb = entity.ramEstimateMb,
                fileSizeBytes = entity.fileSizeBytes,
                isDownloaded = true
            )
        }
    }

    suspend fun getSettings(): LocalAiSettings = settingsStore.localAiSettingsFlow.first()
}
