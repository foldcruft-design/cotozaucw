package com.koto.companion.data.localai

import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.LocalAiSettings
import com.koto.companion.data.local.LocalModelEntity
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.domain.model.AiStreamEvent
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.PromptMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class LocalRuntimeState(
    val loadedModelId: String? = null,
    val loadedModelName: String = "",
    val isLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val lastLoadMs: Long = 0L,
    val lastDecodeTokPerSec: Double = 0.0,
    val lastPrefillTokPerSec: Double = 0.0,
    val activeCtx: Int = 0,
    val activeThreads: Int = 0,
    val activeBackend: String = "",
    val activeKvType: String = "",
    val statusNote: String = "Модель не загружена"
)

/**
 * Coordinates real on-device GGUF inference through LlamaBridge (llama.cpp JNI).
 * Enforces:
 * - Strictly 1 loaded model at a time
 * - RAM safety headroom & automatic context shrink under pressure
 * - Thermal throttling / critical auto-unload
 * - Game-mode automatic unload
 * - Zero network requests inside local generation
 */
class LocalInferenceEngine(
    private val db: KotoDatabase,
    private val settingsStore: SettingsStore,
    private val deviceProfiler: DeviceProfiler
) {
    private val _state = MutableStateFlow(LocalRuntimeState())
    val state: StateFlow<LocalRuntimeState> = _state.asStateFlow()

    suspend fun loadModel(
        modelId: String,
        forceReload: Boolean = false
    ): Result<NativeLoadResult> = withContext(Dispatchers.IO) {
        if (!forceReload && _state.value.loadedModelId == modelId && LlamaBridge.isModelLoaded()) {
            return@withContext Result.success(
                NativeLoadResult(
                    ok = true,
                    loadMs = _state.value.lastLoadMs,
                    nCtx = _state.value.activeCtx,
                    nThreads = _state.value.activeThreads,
                    kvType = _state.value.activeKvType
                )
            )
        }

        val entity = db.localModelDao().getById(modelId)
            ?: return@withContext Result.failure(IllegalStateException("Модель не найдена в локальном каталоге"))
        val file = File(entity.localPath)
        if (!file.exists() || entity.status != "READY") {
            return@withContext Result.failure(IllegalStateException("Файл модели не готов к запуску (${entity.status})"))
        }

        val settings = settingsStore.localAiSettingsFlow.first()
        val hw = deviceProfiler.snapshot(settings.performanceProfile)
        if (hw.thermalLevel.shouldUnload) {
            return@withContext Result.failure(
                IllegalStateException("Температура устройства слишком высокая (${hw.batteryTempC} °C). Подождите охлаждения.")
            )
        }

        if (entity.ramEstimateMb > hw.safeModelBudgetMb) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Недостаточно свободной RAM для ${entity.displayName} " +
                        "(нужно ~${entity.ramEstimateMb} МБ, безопасный бюджет ${hw.safeModelBudgetMb} МБ)."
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
            statusNote = "Загружаю ${entity.displayName}…"
        )

        val res = LlamaBridge.loadModel(
            path = file.absolutePath,
            nCtx = effectiveCtx,
            nBatch = tuning.nBatch,
            nThreads = tuning.nThreads,
            nGpuLayers = tuning.gpuLayers,
            kvCacheType = tuning.kvCacheType,
            useMmap = tuning.useMmap,
            useMlock = tuning.useMlock
        )

        if (res.ok) {
            _state.value = LocalRuntimeState(
                loadedModelId = entity.id,
                loadedModelName = entity.displayName,
                isLoading = false,
                isGenerating = false,
                lastLoadMs = res.loadMs,
                activeCtx = res.nCtx,
                activeThreads = res.nThreads,
                activeBackend = if (res.gpuLayers > 0) "Vulkan (эксперим.)" else "CPU ARM64 NEON",
                activeKvType = res.kvType,
                statusNote = "Готова · ${res.loadMs} мс · ctx ${res.nCtx}"
            )
            Result.success(res)
        } else {
            _state.value = _state.value.copy(
                isLoading = false,
                statusNote = res.error ?: "Ошибка загрузки модели"
            )
            Result.failure(IllegalStateException(res.error ?: "Не удалось загрузить GGUF-модель"))
        }
    }

    fun unloadModel(reason: String = "Модель выгружена из RAM") {
        LlamaBridge.unloadModel()
        _state.value = LocalRuntimeState(statusNote = reason)
    }

    fun stopGeneration() {
        LlamaBridge.stopGeneration()
    }

    fun clearKvCache() {
        LlamaBridge.clearKvCache()
    }

    fun onGameModeChanged(inGame: Boolean) {
        if (inGame && _state.value.loadedModelId != null) {
            unloadModel("Выгружена для освобождения RAM в игровом режиме")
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
            unloadModel("Критическая температура (${hw.batteryTempC} °C)")
            send(AiStreamEvent.Failed("Генерация остановлена из-за перегрева устройства (${hw.batteryTempC} °C)."))
            return@channelFlow
        }

        val spec = LocalModelCatalog.findById(modelId)
        val templateFamily = spec?.templateFamily ?: "chatml"
        val promptCharsBudget = (_state.value.activeCtx.coerceAtLeast(1024) * 3).coerceAtMost(14_000)
        val formattedPrompt = LocalChatTemplateFormatter.format(
            templateFamily = templateFamily,
            systemInstruction = systemInstruction,
            messages = messages,
            maxPromptChars = promptCharsBudget
        )

        _state.value = _state.value.copy(isGenerating = true, statusNote = "Генерирую офлайн…")

        val genResult = withContext(Dispatchers.IO) {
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

        _state.value = _state.value.copy(
            isGenerating = false,
            lastDecodeTokPerSec = genResult.decodeTokPerSec,
            lastPrefillTokPerSec = genResult.prefillTokPerSec,
            statusNote = if (genResult.ok) {
                String.format(Locale.US, "%.1f tok/s · ctx %d", genResult.decodeTokPerSec, _state.value.activeCtx)
            } else {
                genResult.error ?: "Ошибка генерации"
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
        _state.value = _state.value.copy(isGenerating = true, statusNote = "Выполняю benchmark…")
        val bench = LlamaBridge.runBenchmark(promptTokens = 128, genTokens = 64)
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
                lastDecodeTokPerSec = bench.decodeTokPerSec,
                lastPrefillTokPerSec = bench.prefillTokPerSec,
                statusNote = String.format(Locale.US, "Benchmark: %.1f tok/s · %d мс", bench.decodeTokPerSec, bench.loadMs)
            )
            Result.success(bench)
        } else {
            _state.value = _state.value.copy(isGenerating = false, statusNote = bench.error ?: "Benchmark не выполнен")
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
