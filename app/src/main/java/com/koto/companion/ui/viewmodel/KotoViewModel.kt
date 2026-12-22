package com.koto.companion.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.koto.companion.KotoApplication
import com.koto.companion.data.ai.ConversationHistoryBuilder
import com.koto.companion.data.ai.HistoryMessage
import com.koto.companion.data.ai.MessageKind
import com.koto.companion.data.local.AgentCheckpointEntity
import com.koto.companion.data.local.AgentRunEntity
import com.koto.companion.data.local.ConversationEntity
import com.koto.companion.data.local.HiddenFileEntity
import com.koto.companion.data.local.LocalAiSettings
import com.koto.companion.data.local.LocalModelEntity
import com.koto.companion.data.local.MemoryEntryEntity
import com.koto.companion.data.local.MessageEntity
import com.koto.companion.data.local.NoteEntity
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.data.local.TaskEntity
import com.koto.companion.data.local.WorkspaceIndexEntity
import com.koto.companion.data.local.WorkspaceSnapshotEntity
import com.koto.companion.data.localai.ActiveDownloadState
import com.koto.companion.data.localai.DeviceHardwareSnapshot
import com.koto.companion.data.localai.LocalModelSpec
import com.koto.companion.data.localai.LocalRuntimeState
import com.koto.companion.data.localai.RouterMode
import com.koto.companion.data.localai.RoutingDecision
import com.koto.companion.data.localai.SmartModelRouter
import com.koto.companion.data.repository.SystemPromptComposer
import com.koto.companion.domain.model.AgentExecutionSnapshot
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AiStreamEvent
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.ChatAttachment
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.MascotSkinRules
import com.koto.companion.domain.model.MascotSkinSettings
import com.koto.companion.domain.model.MascotState
import com.koto.companion.ui.mascot.CustomSkinManager
import com.koto.companion.ui.mascot.MascotSkinCatalog
import com.koto.companion.ui.mascot.SkinImportResult
import com.koto.companion.domain.model.MemoryCategory
import com.koto.companion.domain.model.OverlaySettings
import com.koto.companion.domain.model.PendingConfirmation
import com.koto.companion.domain.model.PendingToolKind
import com.koto.companion.domain.model.PrivacySettings
import com.koto.companion.domain.model.ProviderSummary
import com.koto.companion.domain.model.VoiceSettings
import com.koto.companion.domain.tools.CalendarAndAppsHelper
import com.koto.companion.domain.tools.CalendarEventItem
import com.koto.companion.domain.tools.LaunchableApp
import com.koto.companion.domain.tools.SafFileItem
import com.koto.companion.domain.tools.SafFileManager
import com.koto.companion.overlay.GameModeMonitor
import com.koto.companion.overlay.MascotOverlayService
import com.koto.companion.service.ReminderWorker
import com.koto.companion.voice.KotoVoiceEngine
import com.koto.companion.widgets.KotoWidgetManager
import com.koto.companion.widgets.WidgetSpec
import com.koto.companion.widgets.WidgetSpecParser
import com.koto.companion.workspace.ProjectScaffoldKind
import com.koto.companion.workspace.WorkspaceNode
import com.koto.companion.workspace.WorkspaceSearchHit
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class KotoViewModel(app: Application) : AndroidViewModel(app) {

    private val kotoApp = app as KotoApplication
    private val repo = kotoApp.repository
    val settingsStore = kotoApp.settingsStore
    val vault = kotoApp.keystoreVault
    val agentEngine = kotoApp.agentEngine
    val permissionManager = kotoApp.permissionManager
    val safManager = SafFileManager(app)
    val calendarApps = CalendarAndAppsHelper(app)
    val voiceEngine = KotoVoiceEngine(app)

    val activeProvider = settingsStore.activeProviderFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiProviderType.GEMINI)
    val themeMode = settingsStore.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppThemeMode.SYSTEM)
    val liquidGlassSettings = settingsStore.liquidGlassSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.koto.companion.domain.model.LiquidGlassSettings())
    val favoriteModelIds = settingsStore.favoriteModelIdsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val mascotSkinSettings = settingsStore.mascotSkinSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, MascotSkinSettings())
    val overlaySettings = settingsStore.overlaySettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, OverlaySettings())
    val voiceSettings = settingsStore.voiceSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, VoiceSettings())
    val privacySettings = settingsStore.privacySettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, PrivacySettings())
    val safTreeUri = settingsStore.safTreeUriFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val onboardingCompletedVersion: StateFlow<Int> = settingsStore.onboardingVersionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, -1)

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsStore.setOnboardingCompletedVersion(SettingsStore.CURRENT_ONBOARDING_VERSION)
        }
    }

    fun showStatus(message: String) {
        _statusBanner.value = message
    }

    fun showError(message: String) {
        _chatError.value = message
    }

    val deviceProfiler = kotoApp.deviceProfiler
    val modelDownloadManager = kotoApp.modelDownloadManager
    val localInferenceEngine = kotoApp.localInferenceEngine
    val workspaceManager = kotoApp.workspaceManager
    val checkpointManager = kotoApp.checkpointManager

    val localAiSettings: StateFlow<LocalAiSettings> = settingsStore.localAiSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, LocalAiSettings())
    val localModels: StateFlow<List<LocalModelEntity>> = modelDownloadManager.observeModels()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val activeDownloads: StateFlow<Map<String, ActiveDownloadState>> = modelDownloadManager.activeDownloads
    val localRuntimeState: StateFlow<LocalRuntimeState> = localInferenceEngine.state
    val recentCheckpoints: StateFlow<List<AgentCheckpointEntity>> = checkpointManager.observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _deviceHardware = MutableStateFlow(deviceProfiler.snapshot())
    val deviceHardware: StateFlow<DeviceHardwareSnapshot> = _deviceHardware.asStateFlow()

    private val _workspaceTree = MutableStateFlow<List<WorkspaceNode>>(emptyList())
    val workspaceTree: StateFlow<List<WorkspaceNode>> = _workspaceTree.asStateFlow()
    private val _workspaceOpenPath = MutableStateFlow<String?>(null)
    val workspaceOpenPath: StateFlow<String?> = _workspaceOpenPath.asStateFlow()
    private val _workspaceOriginalText = MutableStateFlow("")
    val workspaceOriginalText: StateFlow<String> = _workspaceOriginalText.asStateFlow()
    private val _workspaceEditorText = MutableStateFlow("")
    val workspaceEditorText: StateFlow<String> = _workspaceEditorText.asStateFlow()
    private val _workspaceSearchHits = MutableStateFlow<List<WorkspaceSearchHit>>(emptyList())
    val workspaceSearchHits: StateFlow<List<WorkspaceSearchHit>> = _workspaceSearchHits.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val workspaceSnapshots: StateFlow<List<WorkspaceSnapshotEntity>> = safTreeUri
        .flatMapLatest { uri -> if (uri.isNullOrBlank()) flowOf(emptyList()) else workspaceManager.observeSnapshots(uri) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val workspaceIndexEntries: StateFlow<List<WorkspaceIndexEntity>> = safTreeUri
        .flatMapLatest { uri -> if (uri.isNullOrBlank()) flowOf(emptyList()) else workspaceManager.observeIndex(uri) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conversations: StateFlow<List<ConversationEntity>> = repo.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notes: StateFlow<List<NoteEntity>> = repo.observeNotes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tasks: StateFlow<List<TaskEntity>> = repo.observeTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val memoryEntries: StateFlow<List<MemoryEntryEntity>> = repo.observeMemory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val hiddenFiles: StateFlow<List<HiddenFileEntity>> = repo.observeHiddenFiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val agentRuns: StateFlow<List<AgentRunEntity>> = agentEngine.taskHistory.observeRuns()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val agentSnapshot: StateFlow<AgentExecutionSnapshot> = agentEngine.snapshot
    val widgets: StateFlow<List<WidgetSpec>> = KotoWidgetManager.observeAll(kotoApp.database)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val gameModeMonitor = GameModeMonitor(app)

    private val _currentConversationId = MutableStateFlow<Long?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val currentMessages: StateFlow<List<MessageEntity>> = _currentConversationId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeMessages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _providerCatalog = MutableStateFlow<List<ProviderSummary>>(emptyList())
    val providerCatalog: StateFlow<List<ProviderSummary>> = _providerCatalog.asStateFlow()
    private val _verifiedProviders = MutableStateFlow<Set<AiProviderType>>(emptySet())
    private val _providerErrors = MutableStateFlow<Map<AiProviderType, String>>(emptyMap())

    private val _mascotState = MutableStateFlow(MascotState.IDLE_BREATHING)
    val mascotState: StateFlow<MascotState> = _mascotState.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val _streamingText = MutableStateFlow<String?>(null)
    val streamingText: StateFlow<String?> = _streamingText.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<ChatAttachment?>(null)
    val pendingAttachment: StateFlow<ChatAttachment?> = _pendingAttachment.asStateFlow()

    private val _activeModelLabel = MutableStateFlow("Auto")
    val activeModelLabel: StateFlow<String> = _activeModelLabel.asStateFlow()

    private val _attachmentVisionWarning = MutableStateFlow<String?>(null)
    val attachmentVisionWarning: StateFlow<String?> = _attachmentVisionWarning.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _safFiles = MutableStateFlow<List<SafFileItem>>(emptyList())
    val safFiles: StateFlow<List<SafFileItem>> = _safFiles.asStateFlow()

    private val _calendarEvents = MutableStateFlow<List<CalendarEventItem>>(emptyList())
    val calendarEvents: StateFlow<List<CalendarEventItem>> = _calendarEvents.asStateFlow()

    private val _launchableApps = MutableStateFlow<List<LaunchableApp>>(emptyList())
    val launchableApps: StateFlow<List<LaunchableApp>> = _launchableApps.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _fetchedModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedModels: StateFlow<List<String>> = _fetchedModels.asStateFlow()

    private val _exportedMemoryJson = MutableStateFlow<String?>(null)
    val exportedMemoryJson: StateFlow<String?> = _exportedMemoryJson.asStateFlow()

    private var streamJob: Job? = null
    private var reactResetJob: Job? = null
    private var lastStreamMeta: Triple<Long, String, String>? = null
    private val streamingBuffer = StringBuilder()

    init {
        viewModelScope.launch { voiceSettings.collect { voiceEngine.applySettings(it) } }
        viewModelScope.launch {
            safTreeUri.collect { uri ->
                if (!uri.isNullOrBlank()) {
                    _safFiles.value = safManager.listDirectory(uri)
                    _workspaceTree.value = workspaceManager.loadTree(uri)
                } else {
                    _workspaceTree.value = emptyList()
                }
            }
        }
        viewModelScope.launch {
            localRuntimeState.collect { rt ->
                when {
                    rt.isLoading -> _mascotState.value = MascotState.CURIOUS
                    rt.isGenerating -> _mascotState.value = MascotState.THINKING
                }
                refreshActiveModelLabel()
            }
        }
        viewModelScope.launch {
            localAiSettings.collect { refreshActiveModelLabel() }
        }
        viewModelScope.launch {
            activeProvider.collect { refreshActiveModelLabel() }
        }
        viewModelScope.launch {
            agentSnapshot.collect { snap ->
                if (snap.isRunning) {
                    _mascotState.value = MascotState.EAR_WIGGLE
                } else if (snap.error != null) {
                    setMascotState(MascotState.SAD, 2000)
                } else if (snap.summary.isNotBlank()) {
                    setMascotState(MascotState.JOY, 2000)
                }
            }
        }
        viewModelScope.launch {
            activeProvider.collect { refreshProviderCatalog() }
        }
        viewModelScope.launch {
            _launchableApps.value = calendarApps.getLaunchableApps()
            refreshCalendar()
            refreshProviderCatalog()
            refreshHardwareSnapshot()
        }
    }

    fun refreshProviderCatalog() {
        viewModelScope.launch {
            val active = activeProvider.value
            val verifiedSet = _verifiedProviders.value
            val errors = _providerErrors.value
            val localRt = localRuntimeState.value
            val localActiveNow = localRt.loadedModelId != null && localAiSettings.value.routerMode != RouterMode.MANUAL
            val list = AiProviderType.entries.map { type ->
                val baseUrl = settingsStore.observeProviderBaseUrl(type).first()
                val model = settingsStore.observeProviderModel(type).first()
                val hasKey = vault.hasApiKey(type)
                val isVerified = verifiedSet.contains(type)
                // CUSTOM API must NOT be treated as configured solely because a default Base URL exists.
                val configured = if (type == AiProviderType.CUSTOM) {
                    hasKey || isVerified
                } else {
                    hasKey
                }
                val isSelected = type == active
                val err = errors[type]
                val status = when {
                    !err.isNullOrBlank() -> com.koto.companion.domain.model.ProviderConnectionStatus.ERROR
                    isSelected && configured && !localActiveNow -> com.koto.companion.domain.model.ProviderConnectionStatus.ACTIVE_NOW
                    isSelected && configured -> com.koto.companion.domain.model.ProviderConnectionStatus.SELECTED
                    isVerified -> com.koto.companion.domain.model.ProviderConnectionStatus.VERIFIED
                    configured -> com.koto.companion.domain.model.ProviderConnectionStatus.CONFIGURED
                    isSelected -> com.koto.companion.domain.model.ProviderConnectionStatus.SELECTED
                    else -> com.koto.companion.domain.model.ProviderConnectionStatus.NOT_CONFIGURED
                }
                ProviderSummary(
                    type = type,
                    configured = configured,
                    model = model,
                    baseUrl = baseUrl,
                    isActive = isSelected,
                    connectionStatus = status,
                    lastError = err
                )
            }
            _providerCatalog.value = list
        }
    }

    fun setMascotState(state: MascotState, autoResetAfterMs: Long? = null) {
        reactResetJob?.cancel()
        _mascotState.value = state
        if (autoResetAfterMs != null) {
            reactResetJob = viewModelScope.launch {
                delay(autoResetAfterMs)
                if (!_isStreaming.value && !agentSnapshot.value.isRunning) {
                    _mascotState.value = MascotState.IDLE_BREATHING
                }
            }
        }
    }

    fun onMascotTap() {
        val next = if (_mascotState.value == MascotState.SLEEP) MascotState.WAKE else MascotState.JOY
        setMascotState(next, 1500)
    }

    fun onMascotPet() {
        if (_mascotState.value != MascotState.PURR) {
            setMascotState(MascotState.PURR, 2100)
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
        _chatError.value = null
    }

    fun clearExportDialog() {
        _exportedMemoryJson.value = null
    }

    fun startNewConversation() {
        stopStreaming()
        viewModelScope.launch {
            _currentConversationId.value = repo.createConversation("Новый диалог")
            _chatError.value = null
            _streamingText.value = null
            agentEngine.clearSummary()
            setMascotState(MascotState.CURIOUS, 1400)
        }
    }

    private fun refreshActiveModelLabel() {
        viewModelScope.launch {
            val rt = localRuntimeState.value
            val cfg = localAiSettings.value
            val provider = activeProvider.value
            val cloudModel = settingsStore.observeProviderModel(provider).first()
            val label = when {
                rt.loadedModelName.isNotBlank() -> "${rt.loadedModelName} · Локально"
                cfg.routerMode == RouterMode.OFFLINE || !cfg.allowCloudFallback -> {
                    val chosen = cfg.selectedLocalModelId.takeIf { it.isNotBlank() }?.let { id ->
                        localModels.value.firstOrNull { it.id == id }?.displayName
                            ?: com.koto.companion.data.localai.LocalModelCatalog.findById(id)?.displayName
                    } ?: localModels.value.firstOrNull { it.status == "READY" }?.displayName
                    if (chosen != null) "$chosen · Локально" else "Offline (нет GGUF)"
                }
                cfg.selectedLocalModelId.isNotBlank() -> {
                    val localName = localModels.value.firstOrNull { it.id == cfg.selectedLocalModelId }?.displayName
                        ?: com.koto.companion.data.localai.LocalModelCatalog.findById(cfg.selectedLocalModelId)?.displayName
                    if (localName != null) "$localName · Локально" else "${provider.displayName} · $cloudModel"
                }
                else -> "${provider.displayName} · $cloudModel"
            }
            _activeModelLabel.value = label
            updateAttachmentVisionWarning(_pendingAttachment.value)
        }
    }

    private suspend fun updateAttachmentVisionWarning(att: ChatAttachment?) {
        if (att == null || !com.koto.companion.data.localai.VisionCapabilityHelper.isImageMime(att.mimeType) &&
            !com.koto.companion.data.localai.VisionCapabilityHelper.isImageFileName(att.displayName)
        ) {
            _attachmentVisionWarning.value = null
            return
        }
        val cfg = localAiSettings.value
        val provider = activeProvider.value
        val cloudModel = settingsStore.observeProviderModel(provider).first()
        val rt = localRuntimeState.value
        val localModelId = rt.loadedModelId ?: cfg.selectedLocalModelId.ifBlank { null }
        val localSpec = localModelId?.let { com.koto.companion.data.localai.LocalModelCatalog.findById(it) }
        val usingLocal = localSpec != null || cfg.routerMode == RouterMode.OFFLINE || !cfg.allowCloudFallback
        _attachmentVisionWarning.value = if (usingLocal) {
            val name = rt.loadedModelName.ifBlank { localSpec?.displayName ?: "Локальная модель" }
            if (!com.koto.companion.data.localai.VisionCapabilityHelper.supportsVisionLocal(localSpec)) {
                com.koto.companion.data.localai.VisionCapabilityHelper.unsupportedImageMessage(name, isLocal = true)
            } else null
        } else {
            if (!com.koto.companion.data.localai.VisionCapabilityHelper.supportsVisionCloud(provider, cloudModel)) {
                com.koto.companion.data.localai.VisionCapabilityHelper.unsupportedImageMessage("${provider.displayName} ($cloudModel)", isLocal = false)
            } else null
        }
    }

    fun setEnableThinking(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.saveLocalAiSettings(localAiSettings.value.copy(enableThinking = enabled))
        }
    }

    fun setResponseStyle(style: com.koto.companion.domain.model.ResponseStyle) {
        viewModelScope.launch {
            settingsStore.saveLocalAiSettings(localAiSettings.value.copy(responseStyle = style))
        }
    }

    fun updateLiquidGlassSettings(settings: com.koto.companion.domain.model.LiquidGlassSettings) {
        viewModelScope.launch {
            settingsStore.saveLiquidGlassSettings(settings)
        }
    }

    fun toggleFavoriteModel(modelId: String) {
        viewModelScope.launch {
            settingsStore.toggleFavoriteModel(modelId)
        }
    }

    /**
     * Copies a user-selected gallery image into internal app storage (downscaled to max 1920px)
     * so custom backgrounds remain available offline even if the original photo or URI grant changes.
     */
    fun saveCustomBackgroundFromUri(uri: Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val resolver = app.contentResolver
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
                }
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxSide / (sample * 2) >= 1600) sample *= 2
                val decoded = resolver.openInputStream(uri)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(
                        stream,
                        null,
                        android.graphics.BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                        }
                    )
                } ?: error("Не удалось открыть выбранное изображение")

                val targetFile = java.io.File(app.filesDir, "koto_custom_bg.jpg")
                java.io.FileOutputStream(targetFile).use { out ->
                    decoded.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
                }
                decoded.recycle()

                settingsStore.saveLiquidGlassSettings(
                    liquidGlassSettings.value.copy(
                        backgroundPreset = com.koto.companion.domain.model.GlassBackgroundPreset.CUSTOM_GALLERY.name,
                        customBackgroundPath = targetFile.absolutePath
                    )
                )
                _statusBanner.value = "Фон из галереи сохранён"
            }.onFailure { err ->
                _chatError.value = err.message ?: "Не удалось сохранить фон из галереи"
            }
        }
    }

    fun attachUri(uri: Uri) {
        viewModelScope.launch {
            safManager.readAttachment(uri).fold(
                onSuccess = {
                    _pendingAttachment.value = it
                    updateAttachmentVisionWarning(it)
                    _statusBanner.value = "Прикреплено: ${it.displayName}"
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось прочитать файл" }
            )
        }
    }

    fun removeAttachment() {
        _pendingAttachment.value = null
        _attachmentVisionWarning.value = null
    }

    fun regenerateMessage(assistantMsg: MessageEntity) {
        if (_isStreaming.value) return
        viewModelScope.launch {
            val convId = assistantMsg.conversationId
            val all = kotoApp.database.messageDao().getForConversation(convId)
            val idx = all.indexOfFirst { it.id == assistantMsg.id }
            val userMsg = if (idx > 0) all.subList(0, idx).lastOrNull { it.role == "user" && !it.isError } else null
            if (userMsg == null) {
                _chatError.value = "Не найден исходный запрос для повторной генерации."
                return@launch
            }
            repo.deleteMessage(assistantMsg.id)
            dispatchReplyForUserPrompt(convId = convId, text = userMsg.content, att = null, forceAgent = false)
        }
    }

    /**
     * Routes user commands through the AgentEngine first for actionable intents
     * (notes, tasks, timers, SAF files, calendar, apps, web search); falls back cleanly
     * to streaming AI conversation when no tool execution is required.
     */
    fun sendMessage(rawText: String, forceAgent: Boolean = false) {
        val text = rawText.trim()
        val att = _pendingAttachment.value
        if (text.isEmpty() && att == null) return
        if (_isStreaming.value) return

        _chatError.value = null
        viewModelScope.launch {
            val convId = _currentConversationId.value ?: repo.createConversation(text.take(36).ifEmpty { "Новый диалог" }).also {
                _currentConversationId.value = it
            }
            repo.saveMessage(
                conversationId = convId,
                role = "user",
                content = text.ifEmpty { "Проанализируй вложение: ${att?.displayName}" },
                attachmentName = att?.displayName,
                messageKind = MessageKind.CHAT,
                isError = false
            )
            _pendingAttachment.value = null
            _attachmentVisionWarning.value = null
            dispatchReplyForUserPrompt(convId = convId, text = text, att = att, forceAgent = forceAgent)
        }
    }

    private suspend fun dispatchReplyForUserPrompt(
        convId: Long,
        text: String,
        att: ChatAttachment?,
        forceAgent: Boolean
    ) {
        val provider = activeProvider.value
        val model = settingsStore.observeProviderModel(provider).first()

        // 1. Direct exact calculator answer so tiny local models never hallucinate arithmetic
        if (att == null && !forceAgent) {
            val mathRes = com.koto.companion.domain.math.MathEvaluator.tryEvaluateDirectQuery(text)
            if (mathRes != null) {
                val reply = "**${mathRes.formattedValue}**\n\nВычислено встроенным калькулятором Koto: `${mathRes.expression} = ${mathRes.formattedValue}`."
                repo.saveMessage(
                    conversationId = convId,
                    role = "assistant",
                    content = reply,
                    providerName = "Калькулятор Koto",
                    modelName = "Точный расчёт",
                    messageKind = MessageKind.CHAT,
                    isError = false
                )
                setMascotState(MascotState.JOY, 1400)
                if (voiceSettings.value.ttsEnabled) voiceEngine.speak(mathRes.formattedValue)
                return
            }
        }

        // 2. Agent workflow for actionable intents
        val shouldPlan = forceAgent || looksLikeAgentCommand(text)
        if (shouldPlan && att == null) {
            setMascotState(MascotState.EAR_WIGGLE)
            val job = agentEngine.runGoal(text)
            job.join()
            val snap = agentEngine.snapshot.value
            if (snap.steps.isNotEmpty() && snap.summary.isNotBlank()) {
                repo.saveMessage(
                    conversationId = convId,
                    role = "assistant",
                    content = snap.summary,
                    providerName = "Агент Koto",
                    modelName = "${snap.steps.size} шаг.",
                    messageKind = MessageKind.AGENT_REPORT,
                    isError = snap.error != null
                )
                if (voiceSettings.value.ttsEnabled) voiceEngine.speak(snap.summary)
                return
            }
        }

        // 3. Smart Model Router decision — strictly honors OFFLINE cloud blocking!
        val localCfg = settingsStore.localAiSettingsFlow.first()
        val hw = deviceProfiler.snapshot(localCfg.performanceProfile)
        _deviceHardware.value = hw
        val candidates = localInferenceEngine.getCandidates()
        val decision = SmartModelRouter.selectRoute(
            prompt = text,
            mode = localCfg.routerMode,
            downloadedModels = candidates,
            selectedManualModelId = localCfg.selectedLocalModelId.ifBlank { null },
            safeRamBudgetMb = hw.safeModelBudgetMb,
            allowCloudFallback = localCfg.allowCloudFallback,
            hasCloudKey = vault.hasApiKey(provider),
            isNetworkConnected = isNetworkOnline()
        )

        // 4. Image capability guard — refuse silently pretending text-only models see photos
        val isImageAttachment = att != null && (
            com.koto.companion.data.localai.VisionCapabilityHelper.isImageMime(att.mimeType) ||
                com.koto.companion.data.localai.VisionCapabilityHelper.isImageFileName(att.displayName)
            )
        if (isImageAttachment) {
            when (decision) {
                is RoutingDecision.UseLocal -> {
                    val spec = com.koto.companion.data.localai.LocalModelCatalog.findById(decision.modelId)
                    if (!com.koto.companion.data.localai.VisionCapabilityHelper.supportsVisionLocal(spec)) {
                        val msg = com.koto.companion.data.localai.VisionCapabilityHelper.unsupportedImageMessage(decision.displayName, isLocal = true)
                        _chatError.value = msg
                        repo.saveMessage(
                            conversationId = convId,
                            role = "assistant",
                            content = msg,
                            providerName = "Локальная модель",
                            modelName = decision.displayName,
                            messageKind = MessageKind.SYSTEM_NOTICE,
                            isError = false
                        )
                        setMascotState(MascotState.CONFUSED, 2000)
                        return
                    }
                }
                is RoutingDecision.UseCloud -> {
                    if (!com.koto.companion.data.localai.VisionCapabilityHelper.supportsVisionCloud(provider, model)) {
                        val msg = com.koto.companion.data.localai.VisionCapabilityHelper.unsupportedImageMessage("${provider.displayName} ($model)", isLocal = false)
                        _chatError.value = msg
                        repo.saveMessage(
                            conversationId = convId,
                            role = "assistant",
                            content = msg,
                            providerName = provider.displayName,
                            modelName = model,
                            messageKind = MessageKind.SYSTEM_NOTICE,
                            isError = false
                        )
                        setMascotState(MascotState.CONFUSED, 2000)
                        return
                    }
                }
                is RoutingDecision.Unavailable -> Unit
            }
        }

        val usedLocal: Boolean
        val streamFlow = when (decision) {
            is RoutingDecision.UseLocal -> {
                usedLocal = true
                val spec = com.koto.companion.data.localai.LocalModelCatalog.findById(decision.modelId)
                val sysBase = SystemPromptComposer.compose(
                    memory = if (privacySettings.value.includeMemoryInPrompts) kotoApp.database.memoryDao().getEnabledForAi() else emptyList(),
                    notes = if (privacySettings.value.includeNotesInPrompts) kotoApp.database.noteDao().getAll() else emptyList(),
                    tasks = if (privacySettings.value.includeTasksInPrompts) kotoApp.database.taskDao().getAll() else emptyList(),
                    responseStyle = localCfg.responseStyle,
                    calculatorHint = com.koto.companion.domain.math.MathEvaluator.buildCalculatorHint(text),
                    supportsVision = spec?.supportsVision == true
                )
                val rag = safTreeUri.value?.takeIf { it.isNotBlank() }?.let { uri ->
                    workspaceManager.buildRagContext(uri, text, charBudget = 3200)
                }.orEmpty()
                val fullSystem = if (rag.isNotBlank()) "$sysBase\n\n$rag" else sysBase
                val rawHistory = kotoApp.database.messageDao().getForConversation(convId).map {
                    HistoryMessage(
                        id = it.id,
                        role = it.role,
                        content = it.content,
                        timestamp = it.timestamp,
                        messageKind = it.messageKind,
                        isError = it.isError
                    )
                }
                val reqMsgs = ConversationHistoryBuilder.buildRequestMessages(rawHistory, listOfNotNull(att))
                lastStreamMeta = Triple(convId, "Локально", decision.displayName)
                _activeModelLabel.value = "${decision.displayName} · Локально"
                localInferenceEngine.streamLocalChat(
                    modelId = decision.modelId,
                    systemInstruction = fullSystem,
                    messages = reqMsgs,
                    params = GenerationParams(
                        temperature = spec?.defaultTemperature ?: 0.7f,
                        maxTokens = spec?.defaultMaxTokens ?: 768,
                        topP = spec?.defaultTopP ?: 0.8f
                    ),
                    enableThinkingOverride = localCfg.enableThinking,
                    responseStyleOverride = localCfg.responseStyle
                )
            }
            is RoutingDecision.UseCloud -> {
                usedLocal = false
                lastStreamMeta = Triple(convId, provider.displayName, model)
                _activeModelLabel.value = "${provider.displayName} · $model"
                repo.streamReply(
                    provider = provider,
                    conversationId = convId,
                    attachments = listOfNotNull(att),
                    privacy = privacySettings.value
                )
            }
            is RoutingDecision.Unavailable -> {
                _chatError.value = decision.reason
                repo.saveMessage(
                    conversationId = convId,
                    role = "assistant",
                    content = decision.reason,
                    providerName = "Роутер Koto",
                    modelName = localCfg.routerMode.label,
                    messageKind = MessageKind.ERROR,
                    isError = true
                )
                setMascotState(MascotState.CONFUSED, 2000)
                return
            }
        }

        val streamProviderLabel = lastStreamMeta?.second ?: provider.displayName
        val streamModelLabel = lastStreamMeta?.third ?: model

        // Standard streaming AI reply — wrap BOTH local & cloud streams in StreamingThinkingFilter
        val streamThinkingFilter = com.koto.companion.data.localai.StreamingThinkingFilter(stripThinking = true)
        _isStreaming.value = true
        streamingBuffer.clear()
        _streamingText.value = ""
        setMascotState(MascotState.THINKING)

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            streamFlow.collect { event ->
                when (event) {
                    is AiStreamEvent.Delta -> {
                        val visible = streamThinkingFilter.feed(event.text)
                        if (visible.isNotEmpty()) {
                            streamingBuffer.append(visible)
                            _streamingText.value = streamingBuffer.toString()
                        }
                    }
                    is AiStreamEvent.Completed -> {
                        val tail = streamThinkingFilter.flush()
                        if (tail.isNotEmpty()) streamingBuffer.append(tail)
                        val finalReply = com.koto.companion.data.localai.StreamingThinkingFilter
                            .stripThinkingBlocks(streamingBuffer.toString())
                        val tps = if (usedLocal) localRuntimeState.value.lastDecodeTokPerSec else 0.0
                        streamingBuffer.clear()
                        _streamingText.value = null
                        _isStreaming.value = false
                        lastStreamMeta = null

                        if (finalReply.isNotEmpty()) {
                            repo.saveMessage(
                                conversationId = convId,
                                role = "assistant",
                                content = finalReply,
                                providerName = streamProviderLabel,
                                modelName = streamModelLabel,
                                messageKind = MessageKind.CHAT,
                                isError = false,
                                tokensPerSec = tps
                            )
                            setMascotState(MascotState.JOY, 1600)
                            if (voiceSettings.value.ttsEnabled) {
                                voiceEngine.speak(finalReply)
                            }
                        } else {
                            _chatError.value = "Модель вернула пустой итоговый ответ. Попробуйте отключить «Глубокое мышление» или повторить запрос."
                            setMascotState(MascotState.CONFUSED, 2000)
                        }
                    }
                    is AiStreamEvent.Failed -> {
                        val tail = streamThinkingFilter.flush()
                        if (tail.isNotEmpty()) streamingBuffer.append(tail)
                        val partial = com.koto.companion.data.localai.StreamingThinkingFilter
                            .stripThinkingBlocks(streamingBuffer.toString())
                        val tps = if (usedLocal) localRuntimeState.value.lastDecodeTokPerSec else 0.0
                        streamingBuffer.clear()
                        _streamingText.value = null
                        _isStreaming.value = false
                        lastStreamMeta = null
                        _chatError.value = event.message
                        setMascotState(MascotState.CONFUSED, 2200)

                        if (partial.isNotEmpty()) {
                            repo.saveMessage(
                                conversationId = convId,
                                role = "assistant",
                                content = partial,
                                providerName = streamProviderLabel,
                                modelName = streamModelLabel,
                                messageKind = MessageKind.CHAT,
                                isError = false,
                                tokensPerSec = tps
                            )
                        }
                        repo.saveMessage(
                            conversationId = convId,
                            role = "assistant",
                            content = event.message,
                            providerName = streamProviderLabel,
                            modelName = streamModelLabel,
                            messageKind = MessageKind.ERROR,
                            isError = true
                        )
                    }
                }
            }
        }
    }

    private fun looksLikeAgentCommand(text: String): Boolean {
        val l = text.lowercase()
        val keywords = listOf(
            "заметка", "создай заметку", "запиши заметку",
            "задача", "добавь задачу", "список дел",
            "таймер", "напомни через", "напоминание",
            "виджет", "чек-лист", "чеклист", "запланируй",
            "найди файл", "поиск файл", "создай папку", "отсортируй файлы",
            "календар", "открой ", "запусти ", "найди в интернете", "поищи "
        )
        return keywords.any { l.contains(it) }
    }

    fun stopStreaming() {
        streamJob?.cancel()
        localInferenceEngine.stopGeneration()
        agentEngine.stopCurrentTask()
        val partial = streamingBuffer.toString().trim()
        val meta = lastStreamMeta
        streamingBuffer.clear()
        _streamingText.value = null
        _isStreaming.value = false
        lastStreamMeta = null
        if (partial.isNotEmpty() && meta != null) {
            viewModelScope.launch {
                repo.saveMessage(
                    conversationId = meta.first,
                    role = "assistant",
                    content = partial,
                    providerName = meta.second,
                    modelName = meta.third,
                    messageKind = MessageKind.CHAT,
                    isError = false
                )
            }
        }
        setMascotState(MascotState.IDLE_BREATHING)
    }

    fun undoAgentRun(run: AgentRunEntity) {
        viewModelScope.launch {
            agentEngine.taskHistory.undoRun(run).fold(
                onSuccess = { _statusBanner.value = it },
                onFailure = { _chatError.value = it.message }
            )
        }
    }

    fun addNote(title: String, content: String, folder: String = "Общие") {
        if (title.isBlank() && content.isBlank()) return
        viewModelScope.launch {
            repo.upsertNote(NoteEntity(title = title.trim().ifEmpty { "Заметка" }, content = content.trim(), folder = folder))
            _statusBanner.value = "Заметка сохранена"
        }
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch { repo.deleteNote(note) }
    }

    fun addTask(title: String, reminderMinutes: Int? = null) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val due = reminderMinutes?.let { System.currentTimeMillis() + it * 60_000L }
            val savedId = repo.upsertTask(TaskEntity(title = title.trim(), dueAtMillis = due))
            if (reminderMinutes != null && reminderMinutes > 0) {
                ReminderWorker.schedule(
                    getApplication(),
                    "Koto напоминает",
                    title.trim(),
                    reminderMinutes * 60L,
                    uniqueName = ReminderWorker.taskUniqueName(savedId)
                )
            }
            _statusBanner.value = if (reminderMinutes != null) "Задача и таймер созданы" else "Задача добавлена"
        }
    }

    fun scheduleQuickTimer(minutes: Int, label: String) {
        ReminderWorker.schedule(getApplication(), "Таймер Koto", label.ifBlank { "Прошло $minutes мин." }, minutes.coerceAtLeast(1) * 60L)
        _statusBanner.value = "Таймер запущен на $minutes мин."
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch {
            val nextDone = !task.isDone
            repo.updateTask(task.copy(isDone = nextDone))
            if (nextDone) {
                ReminderWorker.cancelTaskReminder(getApplication(), task.id)
            }
        }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch {
            ReminderWorker.cancelTaskReminder(getApplication(), task.id)
            repo.deleteTask(task)
        }
    }

    fun addMemory(category: MemoryCategory, key: String, value: String, enabledForAi: Boolean) {
        if (key.isBlank() || value.isBlank()) return
        viewModelScope.launch {
            repo.upsertMemory(MemoryEntryEntity(category = category.name, key = key.trim(), value = value.trim(), enabledForAi = enabledForAi))
            _statusBanner.value = "Запись сохранена"
        }
    }

    fun toggleMemoryAiConsent(entry: MemoryEntryEntity) {
        viewModelScope.launch { repo.upsertMemory(entry.copy(enabledForAi = !entry.enabledForAi)) }
    }

    fun requestDeleteMemory(entry: MemoryEntryEntity) {
        _pendingConfirmation.value = PendingConfirmation(
            id = entry.id.toString(),
            kind = PendingToolKind.DELETE_MEMORY,
            title = "Удалить запись памяти?",
            description = "Запись «${entry.key}» будет удалена из локальной базы данных.",
            onConfirmAction = "delete_memory"
        )
    }

    fun exportMemory() {
        viewModelScope.launch { _exportedMemoryJson.value = repo.exportMemoryJson() }
    }

    fun onSafTreePicked(uri: Uri) {
        viewModelScope.launch {
            settingsStore.saveSafTreeUri(uri.toString())
            _safFiles.value = safManager.listDirectory(uri.toString())
            _statusBanner.value = "Папка подключена"
        }
    }

    fun searchSaf(query: String) {
        val tree = safTreeUri.value ?: return
        viewModelScope.launch { _safFiles.value = safManager.searchFiles(tree, query) }
    }

    fun createSafFolder(name: String) {
        val tree = safTreeUri.value ?: return
        viewModelScope.launch {
            safManager.createFolder(tree, name).fold(
                onSuccess = {
                    _safFiles.value = safManager.listDirectory(tree)
                    _statusBanner.value = "Папка «$name» создана"
                },
                onFailure = { _chatError.value = it.message }
            )
        }
    }

    fun sortSafFiles() {
        val tree = safTreeUri.value ?: return
        viewModelScope.launch {
            safManager.sortFilesByType(tree).fold(
                onSuccess = {
                    _safFiles.value = safManager.listDirectory(tree)
                    _statusBanner.value = it
                },
                onFailure = { _chatError.value = it.message }
            )
        }
    }

    fun toggleFileHidden(item: SafFileItem, currentlyHidden: Boolean) {
        viewModelScope.launch { repo.setFileHidden(item.uriString, item.name, !currentlyHidden) }
    }

    fun requestFileDelete(item: SafFileItem) {
        _pendingConfirmation.value = PendingConfirmation(
            id = item.uriString,
            kind = PendingToolKind.DELETE_FILE,
            title = "Удалить «${item.name}»?",
            description = "Файл будет безвозвратно удалён через Storage Access Framework.",
            onConfirmAction = "delete_file",
            targetUri = item.uriString
        )
    }

    fun requestFileRename(item: SafFileItem, newName: String) {
        _pendingConfirmation.value = PendingConfirmation(
            id = item.uriString,
            kind = PendingToolKind.RENAME_FILE,
            title = "Переименовать файл?",
            description = "«${item.name}» будет переименован в «$newName».",
            onConfirmAction = "rename_file",
            targetUri = item.uriString,
            extraParam = newName
        )
    }

    fun createSafTextFile(name: String, content: String) {
        val tree = safTreeUri.value ?: run {
            _chatError.value = "Сначала подключите папку через SAF"
            return
        }
        viewModelScope.launch {
            safManager.createTextFile(tree, name, content).fold(
                onSuccess = { item ->
                    _safFiles.value = safManager.listDirectory(tree)
                    _statusBanner.value = "Файл «${item.name}» создан (${item.sizeBytes} Б)"
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось создать файл" }
            )
        }
    }

    fun readSafFileText(item: SafFileItem, onLoaded: (String) -> Unit) {
        viewModelScope.launch {
            safManager.readTextPreview(item.uriString, item.mimeType, maxChars = 64_000).fold(
                onSuccess = { onLoaded(it) },
                onFailure = { _chatError.value = it.message ?: "Не удалось прочитать файл" }
            )
        }
    }

    fun saveSafFileText(item: SafFileItem, content: String) {
        viewModelScope.launch {
            safManager.overwriteTextFile(item.uriString, content).fold(
                onSuccess = { verifiedBytes ->
                    safTreeUri.value?.let { _safFiles.value = safManager.listDirectory(it) }
                    _statusBanner.value = "Сохранено «${item.name}» ($verifiedBytes Б, проверено)"
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось сохранить файл" }
            )
        }
    }

    fun copySafFile(item: SafFileItem, targetFolder: String) {
        val tree = safTreeUri.value ?: run {
            _chatError.value = "Сначала подключите папку через SAF"
            return
        }
        val cleanFolder = targetFolder.trim().ifEmpty { "Копии" }
        viewModelScope.launch {
            safManager.copyFileToFolder(item.uriString, tree, cleanFolder).fold(
                onSuccess = {
                    _safFiles.value = safManager.listDirectory(tree)
                    _statusBanner.value = "Скопировано в «$cleanFolder» (SHA-256 проверен)"
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось скопировать файл" }
            )
        }
    }

    fun moveSafFile(item: SafFileItem, targetFolder: String) {
        val tree = safTreeUri.value ?: run {
            _chatError.value = "Сначала подключите папку через SAF"
            return
        }
        val cleanFolder = targetFolder.trim().ifEmpty { "Архив" }
        viewModelScope.launch {
            safManager.moveFileToFolder(item.uriString, tree, cleanFolder).fold(
                onSuccess = {
                    _safFiles.value = safManager.listDirectory(tree)
                    _statusBanner.value = "Перемещено в «$cleanFolder» (SHA-256 проверен)"
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось переместить файл" }
            )
        }
    }

    fun confirmPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        viewModelScope.launch {
            when (pending.onConfirmAction) {
                "delete_memory" -> {
                    val id = pending.id.toLongOrNull() ?: return@launch
                    memoryEntries.value.firstOrNull { it.id == id }?.let { repo.deleteMemory(it) }
                    _statusBanner.value = "Запись удалена"
                }
                "delete_file" -> {
                    val uri = pending.targetUri ?: return@launch
                    safManager.deleteItem(uri).fold(
                        onSuccess = {
                            safTreeUri.value?.let { _safFiles.value = safManager.listDirectory(it) }
                            _statusBanner.value = "Файл удалён"
                        },
                        onFailure = {
                            _chatError.value = it.message ?: "Не удалось удалить файл"
                        }
                    )
                }
                "rename_file" -> {
                    val uri = pending.targetUri ?: return@launch
                    val newName = pending.extraParam ?: return@launch
                    safManager.renameItem(uri, newName).fold(
                        onSuccess = {
                            safTreeUri.value?.let { _safFiles.value = safManager.listDirectory(it) }
                            _statusBanner.value = "Файл переименован в «$newName»"
                        },
                        onFailure = {
                            _chatError.value = it.message ?: "Не удалось переименовать файл"
                        }
                    )
                }
            }
        }
    }

    fun dismissConfirmation() {
        _pendingConfirmation.value = null
    }

    fun refreshCalendar() {
        _calendarEvents.value = calendarApps.getUpcomingEvents()
    }

    fun launchApp(packageName: String) {
        calendarApps.launchApp(packageName)
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun updateOverlaySettings(settings: OverlaySettings) {
        viewModelScope.launch {
            settingsStore.saveOverlaySettings(settings)
            if (settings.enabled) MascotOverlayService.start(getApplication())
            else MascotOverlayService.stop(getApplication())
        }
    }

    fun toggleExcludedApp(packageName: String) {
        val current = overlaySettings.value
        val nextSet = if (current.excludedPackages.contains(packageName)) {
            current.excludedPackages - packageName
        } else {
            current.excludedPackages + packageName
        }
        updateOverlaySettings(current.copy(excludedPackages = nextSet))
    }

    fun hasUsageStatsPermission(): Boolean = gameModeMonitor.hasUsageAccess()

    fun openUsageStatsSettings() {
        gameModeMonitor.openUsageAccessSettings()
    }

    fun saveWidget(spec: WidgetSpec) {
        viewModelScope.launch {
            KotoWidgetManager.saveWidget(getApplication(), kotoApp.database, spec)
            _statusBanner.value = "Виджет «${spec.title}» сохранён"
        }
    }

    fun deleteWidget(widgetId: Long) {
        viewModelScope.launch {
            KotoWidgetManager.deleteWidget(getApplication(), kotoApp.database, widgetId)
            _statusBanner.value = "Виджет удалён"
        }
    }

    fun toggleWidgetItem(widgetId: Long, itemId: String) {
        viewModelScope.launch {
            KotoWidgetManager.toggleItemDone(getApplication(), kotoApp.database, widgetId, itemId)
        }
    }

    fun toggleWidgetTimer(widgetId: Long) {
        viewModelScope.launch {
            KotoWidgetManager.toggleTimer(getApplication(), kotoApp.database, widgetId)
        }
    }

    fun resetWidgetTimer(widgetId: Long) {
        viewModelScope.launch {
            KotoWidgetManager.resetTimer(getApplication(), kotoApp.database, widgetId)
        }
    }

    fun bumpWidgetProgress(widgetId: Long, delta: Int) {
        viewModelScope.launch {
            KotoWidgetManager.bumpProgress(getApplication(), kotoApp.database, widgetId, delta)
        }
    }

    fun refreshWidgetWeather(widgetId: Long) {
        viewModelScope.launch {
            KotoWidgetManager.refreshWeather(getApplication(), kotoApp.database, widgetId).fold(
                onSuccess = { _statusBanner.value = "Погода обновлена: ${it.weatherCity}" },
                onFailure = { _chatError.value = it.message ?: "Не удалось обновить погоду" }
            )
        }
    }

    fun pinKotoWidgetToHomeScreen(widgetId: Long? = null) {
        val ok = KotoWidgetManager.requestPinToHomeScreen(getApplication(), widgetId)
        _statusBanner.value = if (ok) {
            "Подтвердите размещение виджета Koto Glass на рабочем столе"
        } else {
            "Добавьте виджет Koto Glass вручную через меню рабочего стола"
        }
    }

    fun generateWidgetWithAi(prompt: String, onResult: (WidgetSpec) -> Unit) {
        viewModelScope.launch {
            val localCfg = settingsStore.localAiSettingsFlow.first()
            val provider = activeProvider.value
            val apiKey = vault.getApiKey(provider)
            val candidates = kotoApp.localInferenceEngine.getCandidates()
            val safeBudget = kotoApp.deviceProfiler.snapshot(localCfg.performanceProfile).safeModelBudgetMb
            val route = com.koto.companion.data.localai.SmartModelRouter.selectRoute(
                prompt = prompt,
                mode = localCfg.routerMode,
                downloadedModels = candidates,
                selectedManualModelId = localCfg.selectedLocalModelId,
                safeRamBudgetMb = safeBudget,
                allowCloudFallback = localCfg.allowCloudFallback,
                hasCloudKey = apiKey.isNotBlank(),
                isNetworkConnected = localCfg.routerMode != com.koto.companion.data.localai.RouterMode.OFFLINE
            )

            val sys = """
                Ты — дизайнер виджетов Koto Glass. Сгенерируй ТОЛЬКО JSON-объект без markdown:
                {"template":"REMINDER|CHECKLIST|SCHEDULE|TIMER|COUNTDOWN|NOTE|PROGRESS|CALENDAR|HABITS|WEATHER","title":"...","subtitle":"...","items":[{"id":"1","label":"...","timeLabel":"09:00","streak":0}],"noteBody":"...","minutes":25,"daysLeft":14,"weatherCity":"...","style":{"opacity":0.78,"tint":"FROST_SILVER|GRAPHITE|MILKY_WHITE|SLATE_MIST|OLIVE_MIST","cornerRadiusDp":28,"showMascot":true,"layoutMode":"EXPANDED|COMPACT","contrastMode":"AUTO|LIGHT_WALLPAPER|DARK_WALLPAPER","progressStyle":"DOTS|BARS|RING"}}
                Никакого исполняемого кода, никаких фиолетовых оттенков.
            """.trimIndent()
            val sb = StringBuilder()
            val sourceLabel = when (route) {
                is com.koto.companion.data.localai.RoutingDecision.UseLocal -> {
                    kotoApp.localInferenceEngine.streamLocalChat(
                        modelId = route.modelId,
                        systemInstruction = sys,
                        messages = listOf(com.koto.companion.domain.model.PromptMessage(role = "user", text = prompt)),
                        params = GenerationParams(temperature = 0.2f, maxTokens = 512, topP = 0.9f)
                    ).collect { ev ->
                        if (ev is AiStreamEvent.Delta) sb.append(ev.text)
                    }
                    route.displayName
                }
                is com.koto.companion.data.localai.RoutingDecision.UseCloud -> {
                    if (localCfg.routerMode == com.koto.companion.data.localai.RouterMode.OFFLINE || !localCfg.allowCloudFallback) {
                        val local = WidgetSpecParser.generateFromPrompt(prompt)
                        onResult(local)
                        _statusBanner.value = "Шаблон «${local.template.label}» собран локально (Offline)"
                        return@launch
                    }
                    val baseUrl = settingsStore.observeProviderBaseUrl(provider).first()
                    val model = settingsStore.observeProviderModel(provider).first()
                    repo.aiClient.streamChat(
                        provider = provider,
                        apiKey = apiKey,
                        baseUrl = baseUrl,
                        model = model,
                        systemInstruction = sys,
                        messages = listOf(com.koto.companion.domain.model.PromptMessage(role = "user", text = prompt)),
                        params = GenerationParams(temperature = 0.2f, maxTokens = 700, topP = 0.9f)
                    ).collect { ev ->
                        if (ev is AiStreamEvent.Delta) sb.append(ev.text)
                    }
                    model
                }
                is com.koto.companion.data.localai.RoutingDecision.Unavailable -> {
                    val local = WidgetSpecParser.generateFromPrompt(prompt)
                    onResult(local)
                    _statusBanner.value = "Шаблон «${local.template.label}» собран локально"
                    return@launch
                }
            }

            val parsed = WidgetSpecParser.parseFromAiJson(sb.toString())
                ?: WidgetSpecParser.generateFromPrompt(prompt)
            onResult(parsed)
            _statusBanner.value = "Виджет «${parsed.title}» готов ($sourceLabel)"
        }
    }

    fun updateVoiceSettings(settings: VoiceSettings) {
        viewModelScope.launch { settingsStore.saveVoiceSettings(settings) }
    }

    fun updatePrivacySettings(settings: PrivacySettings) {
        viewModelScope.launch { settingsStore.savePrivacySettings(settings) }
    }

    fun selectActiveProvider(provider: AiProviderType) {
        viewModelScope.launch {
            settingsStore.setActiveProvider(provider)
            _fetchedModels.value = emptyList()
            refreshProviderCatalog()
        }
    }

    fun saveProviderConfig(
        provider: AiProviderType,
        apiKeyInput: String,
        baseUrl: String,
        model: String,
        params: GenerationParams
    ) {
        viewModelScope.launch {
            if (apiKeyInput.isNotBlank()) vault.saveApiKey(provider, apiKeyInput)
            settingsStore.setProviderConfig(provider, baseUrl, model, params)
            // Config changed: clear stale verification/error until re-tested
            _verifiedProviders.value = _verifiedProviders.value - provider
            _providerErrors.value = _providerErrors.value - provider
            refreshProviderCatalog()
            _statusBanner.value = "Настройки ${provider.displayName} сохранены"
        }
    }

    fun fetchModels(provider: AiProviderType, apiKeyOverride: String, baseUrl: String) {
        val key = apiKeyOverride.ifBlank { vault.getApiKey(provider) }
        viewModelScope.launch {
            repo.aiClient.fetchAvailableModels(provider, key, baseUrl).fold(
                onSuccess = {
                    _fetchedModels.value = it
                    _verifiedProviders.value = _verifiedProviders.value + provider
                    _providerErrors.value = _providerErrors.value - provider
                    refreshProviderCatalog()
                    _statusBanner.value = "Загружено моделей: ${it.size}"
                },
                onFailure = {
                    val msg = it.message ?: "Ошибка загрузки моделей"
                    _providerErrors.value = _providerErrors.value + (provider to msg)
                    refreshProviderCatalog()
                    _chatError.value = msg
                }
            )
        }
    }

    fun testProvider(provider: AiProviderType, apiKeyOverride: String, baseUrl: String, model: String) {
        val key = apiKeyOverride.ifBlank { vault.getApiKey(provider) }
        viewModelScope.launch {
            repo.aiClient.testConnection(provider, key, baseUrl, model).fold(
                onSuccess = {
                    _verifiedProviders.value = _verifiedProviders.value + provider
                    _providerErrors.value = _providerErrors.value - provider
                    refreshProviderCatalog()
                    _statusBanner.value = it
                    setMascotState(MascotState.JOY, 1500)
                },
                onFailure = {
                    val msg = it.message ?: "Не удалось подключиться"
                    _verifiedProviders.value = _verifiedProviders.value - provider
                    _providerErrors.value = _providerErrors.value + (provider to msg)
                    refreshProviderCatalog()
                    _chatError.value = msg
                    setMascotState(MascotState.SAD, 1800)
                }
            )
        }
    }

    // ---- Local AI (llama.cpp) & Smart Model Router ----

    fun refreshHardwareSnapshot() {
        _deviceHardware.value = deviceProfiler.snapshot(localAiSettings.value.performanceProfile)
    }

    fun updateLocalAiSettings(settings: LocalAiSettings) {
        viewModelScope.launch {
            settingsStore.saveLocalAiSettings(settings)
            _deviceHardware.value = deviceProfiler.snapshot(settings.performanceProfile)
        }
    }

    fun downloadLocalModel(spec: LocalModelSpec) {
        modelDownloadManager.startOrResume(spec) { err -> _chatError.value = err }
        _statusBanner.value = "Загрузка ${spec.displayName}…"
    }

    fun pauseLocalModelDownload(modelId: String) {
        modelDownloadManager.pause(modelId)
    }

    fun verifyLocalModel(modelId: String) {
        viewModelScope.launch {
            modelDownloadManager.verifyIntegrity(modelId).fold(
                onSuccess = { _statusBanner.value = it },
                onFailure = { _chatError.value = it.message ?: "Ошибка проверки GGUF" }
            )
        }
    }

    fun deleteLocalModel(modelId: String) {
        viewModelScope.launch {
            if (localRuntimeState.value.loadedModelId == modelId) {
                localInferenceEngine.unloadModel("Модель удалена")
            }
            modelDownloadManager.deleteModel(modelId)
            _statusBanner.value = "Файл модели удалён"
        }
    }

    fun importLocalModelFromSaf(uri: Uri) {
        viewModelScope.launch {
            _statusBanner.value = "Импортирую .gguf…"
            modelDownloadManager.importFromSaf(uri).fold(
                onSuccess = {
                    val cur = localAiSettings.value
                    settingsStore.saveLocalAiSettings(cur.copy(selectedLocalModelId = it.id))
                    _statusBanner.value = "Импортирована: ${it.displayName}"
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось импортировать GGUF" }
            )
        }
    }

    fun loadLocalModel(modelId: String) {
        viewModelScope.launch {
            val cur = localAiSettings.value
            settingsStore.saveLocalAiSettings(cur.copy(selectedLocalModelId = modelId))
            localInferenceEngine.loadModel(modelId).fold(
                onSuccess = { res ->
                    _statusBanner.value = "Модель готова · ${res.loadMs} мс · ctx ${res.nCtx}"
                    setMascotState(MascotState.JOY, 1500)
                },
                onFailure = {
                    _chatError.value = it.message ?: "Не удалось загрузить модель"
                    setMascotState(MascotState.SAD, 1800)
                }
            )
        }
    }

    fun unloadLocalModel() {
        localInferenceEngine.unloadModel("Модель выгружена из RAM")
        refreshHardwareSnapshot()
        _statusBanner.value = "RAM освобождена"
    }

    fun stopLocalGeneration() {
        localInferenceEngine.stopGeneration()
    }

    fun benchmarkLocalModel(modelId: String) {
        viewModelScope.launch {
            localInferenceEngine.runBenchmark(modelId).fold(
                onSuccess = { b ->
                    _statusBanner.value = String.format(
                        java.util.Locale.US,
                        "Benchmark: %.1f tok/s · prefill %.1f · %d мс",
                        b.decodeTokPerSec, b.prefillTokPerSec, b.loadMs
                    )
                    refreshHardwareSnapshot()
                },
                onFailure = { _chatError.value = it.message ?: "Ошибка benchmark" }
            )
        }
    }

    fun resumeLatestAgentCheckpoint() {
        val hasResumable = recentCheckpoints.value.any { it.status in listOf("RUNNING", "PAUSED", "FAILED") }
        if (!hasResumable) {
            _statusBanner.value = "Нет незавершённых задач для продолжения"
            return
        }
        agentEngine.resumeLatestCheckpoint()
        _statusBanner.value = "Возобновляю выполнение агента…"
    }

    // ---- Koto Workspace Mobile IDE (SAF-confined) ----

    fun refreshWorkspaceTree() {
        val uri = safTreeUri.value ?: return
        viewModelScope.launch { _workspaceTree.value = workspaceManager.loadTree(uri) }
    }

    fun openWorkspaceFile(relativePath: String) {
        val uri = safTreeUri.value ?: return
        viewModelScope.launch {
            workspaceManager.readFile(uri, relativePath).fold(
                onSuccess = { content ->
                    _workspaceOpenPath.value = relativePath
                    _workspaceOriginalText.value = content
                    _workspaceEditorText.value = content
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось открыть файл" }
            )
        }
    }

    fun updateWorkspaceEditorText(text: String) {
        _workspaceEditorText.value = text
    }

    fun createWorkspaceFile(relativePath: String) {
        val uri = safTreeUri.value ?: return
        viewModelScope.launch {
            workspaceManager.writeFile(uri, relativePath, "", note = "Создание файла").fold(
                onSuccess = { safe ->
                    _workspaceOpenPath.value = safe
                    _workspaceOriginalText.value = ""
                    _workspaceEditorText.value = ""
                    _workspaceTree.value = workspaceManager.loadTree(uri)
                    _statusBanner.value = "Создан файл $safe"
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось создать файл" }
            )
        }
    }

    fun saveWorkspaceFile() {
        val uri = safTreeUri.value ?: return
        val path = _workspaceOpenPath.value ?: return
        val content = _workspaceEditorText.value
        viewModelScope.launch {
            workspaceManager.writeFile(uri, path, content, note = "Сохранение в редакторе").fold(
                onSuccess = {
                    _workspaceOriginalText.value = content
                    _workspaceTree.value = workspaceManager.loadTree(uri)
                    _statusBanner.value = "Сохранено (копия в истории версий)"
                },
                onFailure = { _chatError.value = it.message ?: "Ошибка сохранения" }
            )
        }
    }

    fun deleteWorkspaceFile(relativePath: String) {
        val uri = safTreeUri.value ?: return
        viewModelScope.launch {
            workspaceManager.deleteFile(uri, relativePath).fold(
                onSuccess = {
                    if (_workspaceOpenPath.value == relativePath) {
                        _workspaceOpenPath.value = null
                        _workspaceOriginalText.value = ""
                        _workspaceEditorText.value = ""
                    }
                    _workspaceTree.value = workspaceManager.loadTree(uri)
                    _statusBanner.value = "Файл удалён (резервная копия сохранена)"
                },
                onFailure = { _chatError.value = it.message ?: "Ошибка удаления" }
            )
        }
    }

    fun restoreWorkspaceSnapshot(snapshotId: Long) {
        val uri = safTreeUri.value ?: return
        viewModelScope.launch {
            workspaceManager.restoreSnapshot(uri, snapshotId).fold(
                onSuccess = { restoredPath ->
                    openWorkspaceFile(restoredPath)
                    _statusBanner.value = "Восстановлен $restoredPath"
                },
                onFailure = { _chatError.value = it.message ?: "Ошибка восстановления" }
            )
        }
    }

    fun searchWorkspace(query: String) {
        val uri = safTreeUri.value ?: return
        viewModelScope.launch {
            _workspaceSearchHits.value = workspaceManager.searchInProject(uri, query)
        }
    }

    fun indexWorkspaceProject() {
        val uri = safTreeUri.value ?: return
        viewModelScope.launch {
            workspaceManager.indexProject(uri).fold(
                onSuccess = { count -> _statusBanner.value = "Проиндексировано файлов: $count" },
                onFailure = { _chatError.value = it.message ?: "Ошибка индексации" }
            )
        }
    }

    fun scaffoldWorkspaceProject(kind: ProjectScaffoldKind, appName: String) {
        val uri = safTreeUri.value ?: return
        viewModelScope.launch {
            workspaceManager.scaffoldProject(uri, kind, appName).fold(
                onSuccess = { count ->
                    _workspaceTree.value = workspaceManager.loadTree(uri)
                    _statusBanner.value = "Создан шаблон ${kind.label} ($count файл.)"
                },
                onFailure = { _chatError.value = it.message ?: "Ошибка создания шаблона" }
            )
        }
    }

    fun exportWorkspaceZip() {
        val uri = safTreeUri.value ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            workspaceManager.exportProjectZip(uri, "koto-workspace").fold(
                onSuccess = { file ->
                    runCatching {
                        val contentUri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, contentUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = Intent.createChooser(shareIntent, "Экспорт проекта ZIP").apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        app.startActivity(chooser)
                    }.onFailure {
                        _statusBanner.value = "ZIP создан: ${file.name}"
                    }
                },
                onFailure = { _chatError.value = it.message ?: "Ошибка экспорта ZIP" }
            )
        }
    }

    fun runWorkspaceAgentGoal(goal: String) {
        val path = _workspaceOpenPath.value
        val contextual = if (!path.isNullOrBlank()) "$goal (активный файл: $path)" else goal
        agentEngine.runGoal(contextual)
    }

    fun selectMascotSkin(skinId: String) {
        viewModelScope.launch {
            val current = mascotSkinSettings.value
            val updated = current.copy(activeSkinId = skinId, autoByTimeOfDay = false).normalized()
            settingsStore.saveMascotSkinSettings(updated)
            triggerWidgetRefresh()
            val name = MascotSkinCatalog.findById(updated.activeSkinId, updated.customSkins).name
            _statusBanner.value = "Скин «$name» применён"
        }
    }

    fun resetMascotSkinToClassic() {
        viewModelScope.launch {
            val current = mascotSkinSettings.value
            val updated = current.copy(
                activeSkinId = MascotSkinSettings.DEFAULT_SKIN_ID,
                autoByTimeOfDay = false
            ).normalized()
            settingsStore.saveMascotSkinSettings(updated)
            triggerWidgetRefresh()
            _statusBanner.value = "Возвращён стандартный Koto"
        }
    }

    fun toggleFavoriteSkin(skinId: String) {
        viewModelScope.launch {
            val id = skinId.trim().lowercase()
            if (id.isEmpty()) return@launch
            val current = mascotSkinSettings.value
            val nextFavs = current.favoriteSkinIds.toMutableSet().apply {
                if (!add(id)) remove(id)
            }
            settingsStore.saveMascotSkinSettings(current.copy(favoriteSkinIds = nextFavs))
        }
    }

    fun setSkinAutoByTime(enabled: Boolean) {
        viewModelScope.launch {
            val current = mascotSkinSettings.value
            settingsStore.saveMascotSkinSettings(current.copy(autoByTimeOfDay = enabled))
            triggerWidgetRefresh()
            _statusBanner.value = if (enabled) "Автосмена скинов по времени включена" else "Автосмена скинов отключена"
        }
    }

    fun setSkinAnimationsDisabled(disabled: Boolean) {
        viewModelScope.launch {
            val current = mascotSkinSettings.value
            settingsStore.saveMascotSkinSettings(current.copy(animationsDisabled = disabled))
        }
    }

    fun setSkinPreviewScale(scale: Float) {
        viewModelScope.launch {
            val current = mascotSkinSettings.value
            settingsStore.saveMascotSkinSettings(current.copy(previewScale = scale).normalized())
        }
    }

    fun pickRandomMascotSkin() {
        val current = mascotSkinSettings.value
        val all = MascotSkinCatalog.allSkins(current.customSkins)
        val pool = all.filter { it.id != current.activeSkinId }.ifEmpty { all }
        val chosen = pool.random()
        selectMascotSkin(chosen.id)
    }

    fun importCustomSkin(uri: Uri, onImported: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                CustomSkinManager.importFromUri(app, uri)
            }
            when (result) {
                is SkinImportResult.Success -> {
                    val current = mascotSkinSettings.value
                    val updated = current.copy(
                        customSkins = listOf(result.record) + current.customSkins.filterNot { it.id == result.record.id }
                    ).normalized()
                    settingsStore.saveMascotSkinSettings(updated)
                    _statusBanner.value = "Скин «${result.record.name}» импортирован"
                    onImported?.invoke(result.record.id)
                }
                is SkinImportResult.Failure -> {
                    _chatError.value = result.reason
                }
            }
        }
    }

    fun deleteCustomSkin(skinId: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val current = mascotSkinSettings.value
            val target = current.customSkins.firstOrNull { it.id == skinId } ?: return@launch
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                CustomSkinManager.deleteCustomSkin(app, target.dirName)
            }
            val nextActive = if (current.activeSkinId == skinId) MascotSkinSettings.DEFAULT_SKIN_ID else current.activeSkinId
            val updated = current.copy(
                activeSkinId = nextActive,
                favoriteSkinIds = current.favoriteSkinIds - skinId,
                customSkins = current.customSkins.filterNot { it.id == skinId }
            ).normalized()
            settingsStore.saveMascotSkinSettings(updated)
            triggerWidgetRefresh()
            _statusBanner.value = "Скин «${target.name}» удалён"
        }
    }

    fun resolveEffectiveSkinId(): String {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return MascotSkinRules.resolveEffectiveSkinId(mascotSkinSettings.value, hour)
    }

    private fun triggerWidgetRefresh() {
        viewModelScope.launch {
            runCatching { KotoWidgetManager.refreshAllGlanceWidgets(getApplication()) }
        }
    }

    private fun isNetworkOnline(): Boolean {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java) ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onCleared() {
        voiceEngine.release()
        super.onCleared()
    }
}
