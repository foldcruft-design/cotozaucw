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
    val isThinkingPhase: Boolean = false,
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
        params: GenerationParams,
        enableThinkingOverride: Boolean? = null,
        responseStyleOverride: com.koto.companion.domain.model.ResponseStyle? = null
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
        val archLower = _state.value.loadedArch.lowercase(Locale.US)
        val isQwen3 = spec?.isQwen3() == true || archLower.contains("qwen3")
        val enableThinking = enableThinkingOverride ?: settings.enableThinking
        val responseStyle = responseStyleOverride ?: settings.responseStyle
        val templateFamily = spec?.templateFamily ?: when {
            archLower.contains("llama") -> "llama3"
            archLower.contains("deepseek") -> "deepseek"
            else -> "chatml"
        }

        val sampling = spec?.recommendedSampling(enableThinking, responseStyle)
            ?: LocalSamplingConfig(
                temperature = params.temperature,
                topP = params.topP,
                topK = if (isQwen3) 20 else 40,
                minP = 0.05f,
                repeatPenalty = 1.1f,
                maxTokens = params.maxTokens.coerceIn(192, 1600)
            )

        // Strip any prior reasoning from history before formatting prompt
        val sanitizedMessages = messages.mapNotNull { m ->
            val cleaned = if (m.role == "assistant" || m.role == "model") {
                StreamingThinkingFilter.stripThinkingBlocks(m.text)
            } else {
                m.text.trim()
            }
            if (cleaned.isBlank()) null else m.copy(text = cleaned)
        }

        val promptCharsBudget = (_state.value.activeCtx.coerceAtLeast(1024) * 3).coerceAtMost(14_000)
        val trimmedMessages = LocalChatTemplateFormatter.trimMessages(sanitizedMessages, promptCharsBudget)

        fun buildPrompt(forceNoThink: Boolean): String {
            val sysText = buildString {
                append(systemInstruction.trim())
                if (isQwen3 && (!enableThinking || forceNoThink)) {
                    if (isNotEmpty()) append('\n')
                    append("/no_think")
                }
            }
            return if (_state.value.usesEmbeddedTemplate) {
                val roles = mutableListOf<String>()
                val contents = mutableListOf<String>()
                if (sysText.isNotBlank()) {
                    roles.add("system")
                    contents.add(sysText)
                }
                trimmedMessages.forEachIndexed { idx, m ->
                    val role = if (m.role == "assistant" || m.role == "model") "assistant" else "user"
                    roles.add(role)
                    val txt = if (isQwen3 && role == "user" && idx == trimmedMessages.lastIndex && (!enableThinking || forceNoThink) && !m.text.contains("/no_think")) {
                        "${m.text.trim()} /no_think"
                    } else {
                        m.text.trim()
                    }
                    contents.add(txt)
                }
                val rendered = LlamaBridge.formatChatTemplate(roles.toTypedArray(), contents.toTypedArray(), addAssistant = true)
                if (rendered != null) {
                    LocalChatTemplateFormatter.applyThinkingControlToRenderedPrompt(
                        renderedPrompt = rendered,
                        isQwen3 = isQwen3,
                        enableThinking = enableThinking,
                        forceNoThinkPrefill = forceNoThink
                    )
                } else {
                    LocalChatTemplateFormatter.format(
                        templateFamily = templateFamily,
                        systemInstruction = systemInstruction,
                        messages = trimmedMessages,
                        maxPromptChars = promptCharsBudget,
                        enableThinking = enableThinking,
                        isQwen3 = isQwen3,
                        forceNoThinkPrefill = forceNoThink
                    )
                }
            } else {
                LocalChatTemplateFormatter.format(
                    templateFamily = templateFamily,
                    systemInstruction = systemInstruction,
                    messages = trimmedMessages,
                    maxPromptChars = promptCharsBudget,
                    enableThinking = enableThinking,
                    isQwen3 = isQwen3,
                    forceNoThinkPrefill = forceNoThink
                )
            }
        }

        _state.value = _state.value.copy(
            isGenerating = true,
            isCancelling = false,
            isThinkingPhase = false,
            lastErrorCode = null,
            statusNote = "Генерирую офлайн (${_state.value.loadedModelName})…"
        )

        var emittedVisibleChars = 0
        val primaryFilter = StreamingThinkingFilter(stripThinking = true)
        val formattedPrompt = buildPrompt(forceNoThink = false)

        var genResult = engineMutex.withLock {
            withContext(Dispatchers.IO) {
                LlamaBridge.generateStream(
                    prompt = formattedPrompt,
                    maxTokens = sampling.maxTokens.coerceIn(64, 2048),
                    temperature = sampling.temperature,
                    topP = sampling.topP,
                    topK = sampling.topK,
                    minP = sampling.minP,
                    repeatPenalty = sampling.repeatPenalty,
                    seed = (System.currentTimeMillis() and 0x7FFFFFFFL).toInt(),
                    callback = object : LlamaTokenCallback {
                        override fun onToken(piece: String) {
                            val visible = primaryFilter.feed(piece)
                            if (primaryFilter.isInsideThinking && !_state.value.isThinkingPhase) {
                                _state.value = _state.value.copy(
                                    isThinkingPhase = true,
                                    statusNote = "Обдумываю ответ…"
                                )
                            } else if (!primaryFilter.isInsideThinking && _state.value.isThinkingPhase) {
                                _state.value = _state.value.copy(
                                    isThinkingPhase = false,
                                    statusNote = "Формирую ответ (${_state.value.loadedModelName})…"
                                )
                            }
                            if (visible.isNotEmpty()) {
                                emittedVisibleChars += visible.length
                                trySend(AiStreamEvent.Delta(visible))
                            }
                        }
                    }
                )
            }
        }
        val flushedPrimary = primaryFilter.flush()
        if (flushedPrimary.isNotEmpty()) {
            emittedVisibleChars += flushedPrimary.length
            send(AiStreamEvent.Delta(flushedPrimary))
        }

        // Recovery pass: if the model spent its entire token budget inside <think>...</think>
        // and emitted zero visible final answer, retry cleanly with forced empty <think> prefill!
        if (genResult.ok && !genResult.stopped && emittedVisibleChars == 0 && primaryFilter.hadThinkingContent) {
            _state.value = _state.value.copy(
                isThinkingPhase = false,
                statusNote = "Формирую итоговый ответ без рассуждений…"
            )
            val recoveryFilter = StreamingThinkingFilter(stripThinking = true)
            val recoveryPrompt = buildPrompt(forceNoThink = true)
            genResult = engineMutex.withLock {
                withContext(Dispatchers.IO) {
                    LlamaBridge.generateStream(
                        prompt = recoveryPrompt,
                        maxTokens = maxOf(sampling.maxTokens, 512).coerceIn(256, 1280),
                        temperature = sampling.temperature.coerceAtMost(0.6f),
                        topP = 0.8f,
                        topK = 20,
                        minP = 0.05f,
                        repeatPenalty = sampling.repeatPenalty.coerceAtLeast(1.08f),
                        seed = ((System.currentTimeMillis() + 31L) and 0x7FFFFFFFL).toInt(),
                        callback = object : LlamaTokenCallback {
                            override fun onToken(piece: String) {
                                val visible = recoveryFilter.feed(piece)
                                if (visible.isNotEmpty()) {
                                    emittedVisibleChars += visible.length
                                    trySend(AiStreamEvent.Delta(visible))
                                }
                            }
                        }
                    )
                }
            }
            val flushedRecovery = recoveryFilter.flush()
            if (flushedRecovery.isNotEmpty()) {
                emittedVisibleChars += flushedRecovery.length
                send(AiStreamEvent.Delta(flushedRecovery))
            }
            if (genResult.ok && emittedVisibleChars == 0) {
                send(
                    AiStreamEvent.Delta(
                        "Модель израсходовала лимит токенов на внутренние рассуждения и не успела вывести итоговый ответ. " +
                            "Попробуйте отключить «Глубокое мышление», сократить вопрос или выбрать более крупную модель."
                    )
                )
            }
        }

        _state.value = _state.value.copy(
            isGenerating = false,
            isCancelling = false,
            isThinkingPhase = false,
            lastDecodeTokPerSec = genResult.decodeTokPerSec,
            lastPrefillTokPerSec = genResult.prefillTokPerSec,
            lastErrorCode = genResult.errorCode,
            statusNote = when {
                genResult.ok && genResult.stopped -> "Остановлено пользователем"
                genResult.ok -> String.format(
                    Locale.US,
                    "%.1f tok/s · %d ток. · ctx %d · %s",
                    genResult.decodeTokPerSec,
                    genResult.generatedTokens,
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
