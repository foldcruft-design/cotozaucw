package com.koto.companion.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.koto.companion.KotoApplication
import com.koto.companion.data.local.ConversationEntity
import com.koto.companion.data.local.HiddenFileEntity
import com.koto.companion.data.local.MemoryEntryEntity
import com.koto.companion.data.local.MessageEntity
import com.koto.companion.data.local.NoteEntity
import com.koto.companion.data.local.TaskEntity
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AiStreamEvent
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.ChatAttachment
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.MemoryCategory
import com.koto.companion.domain.model.OverlaySettings
import com.koto.companion.domain.model.PendingConfirmation
import com.koto.companion.domain.model.PendingToolKind
import com.koto.companion.domain.model.PrivacySettings
import com.koto.companion.domain.model.VoiceSettings
import com.koto.companion.domain.tools.CalendarAndAppsHelper
import com.koto.companion.domain.tools.CalendarEventItem
import com.koto.companion.domain.tools.LaunchableApp
import com.koto.companion.domain.tools.SafFileItem
import com.koto.companion.domain.tools.SafFileManager
import com.koto.companion.service.FloatingMascotService
import com.koto.companion.service.ReminderWorker
import com.koto.companion.voice.KotoVoiceEngine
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
    val safManager = SafFileManager(app)
    val calendarApps = CalendarAndAppsHelper(app)
    val voiceEngine = KotoVoiceEngine(app)

    val activeProvider = settingsStore.activeProviderFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiProviderType.GEMINI)
    val themeMode = settingsStore.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppThemeMode.SYSTEM)
    val overlaySettings = settingsStore.overlaySettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, OverlaySettings())
    val voiceSettings = settingsStore.voiceSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, VoiceSettings())
    val privacySettings = settingsStore.privacySettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, PrivacySettings())
    val safTreeUri = settingsStore.safTreeUriFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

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

    private val _currentConversationId = MutableStateFlow<Long?>(null)
    val currentConversationId: StateFlow<Long?> = _currentConversationId.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val currentMessages: StateFlow<List<MessageEntity>> = _currentConversationId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeMessages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _mascotState = MutableStateFlow(MascotState.IDLE_BREATHING)
    val mascotState: StateFlow<MascotState> = _mascotState.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<ChatAttachment?>(null)
    val pendingAttachment: StateFlow<ChatAttachment?> = _pendingAttachment.asStateFlow()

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

    init {
        viewModelScope.launch {
            voiceSettings.collect { voiceEngine.applySettings(it) }
        }
        viewModelScope.launch {
            safTreeUri.collect { uri ->
                if (!uri.isNullOrBlank()) _safFiles.value = safManager.listDirectory(uri)
            }
        }
        viewModelScope.launch {
            _launchableApps.value = calendarApps.getLaunchableApps()
            refreshCalendar()
        }
    }

    fun setMascotState(state: MascotState, autoResetAfterMs: Long? = null) {
        reactResetJob?.cancel()
        _mascotState.value = state
        if (autoResetAfterMs != null) {
            reactResetJob = viewModelScope.launch {
                delay(autoResetAfterMs)
                if (!_isStreaming.value) _mascotState.value = MascotState.IDLE_BREATHING
            }
        }
    }

    fun onMascotTap() {
        val next = if (_mascotState.value == MascotState.SLEEP) MascotState.WAKE else MascotState.JOY
        setMascotState(next, 1600)
    }

    fun onMascotPet() {
        if (_mascotState.value != MascotState.PURR) {
            setMascotState(MascotState.PURR, 2200)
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
        viewModelScope.launch {
            _currentConversationId.value = repo.createConversation("Новый диалог")
            setMascotState(MascotState.CURIOUS, 1400)
        }
    }

    fun selectConversation(id: Long) {
        _currentConversationId.value = id
    }

    fun attachUri(uri: Uri) {
        viewModelScope.launch {
            safManager.readAttachment(uri).fold(
                onSuccess = {
                    _pendingAttachment.value = it
                    _statusBanner.value = "Прикреплено: ${it.displayName}"
                },
                onFailure = { _chatError.value = it.message ?: "Не удалось прочитать файл" }
            )
        }
    }

    fun removeAttachment() {
        _pendingAttachment.value = null
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val att = _pendingAttachment.value
        if (text.isEmpty() && att == null) return

        _chatError.value = null
        viewModelScope.launch {
            val convId = _currentConversationId.value ?: repo.createConversation(text.take(36)).also {
                _currentConversationId.value = it
            }
            val provider = activeProvider.value
            val model = settingsStore.observeProviderModel(provider).first()
            repo.saveMessage(
                conversationId = convId,
                role = "user",
                content = text.ifEmpty { "Проанализируй прикреплённый файл: ${att?.displayName}" },
                attachmentName = att?.displayName
            )
            _pendingAttachment.value = null
            _isStreaming.value = true
            setMascotState(MascotState.THINKING)

            val assistantMsgId = repo.saveMessage(
                conversationId = convId,
                role = "assistant",
                content = "",
                providerName = provider.displayName,
                modelName = model
            )

            val accumulated = StringBuilder()
            streamJob?.cancel()
            streamJob = viewModelScope.launch {
                repo.streamReply(
                    provider = provider,
                    conversationId = convId,
                    attachments = listOfNotNull(att),
                    privacy = privacySettings.value
                ).collect { event ->
                    when (event) {
                        is AiStreamEvent.Delta -> {
                            accumulated.append(event.text)
                            repo.updateMessageContent(assistantMsgId, accumulated.toString())
                        }
                        is AiStreamEvent.Completed -> {
                            _isStreaming.value = false
                            setMascotState(MascotState.JOY, 1800)
                            val finalReply = accumulated.toString()
                            if (voiceSettings.value.ttsEnabled && finalReply.isNotBlank()) {
                                voiceEngine.speak(finalReply)
                            }
                        }
                        is AiStreamEvent.Failed -> {
                            _isStreaming.value = false
                            _chatError.value = event.message
                            setMascotState(MascotState.CONFUSED, 2500)
                            if (accumulated.isEmpty()) {
                                repo.updateMessageContent(assistantMsgId, event.message)
                            }
                        }
                    }
                }
            }
        }
    }

    fun stopStreaming() {
        streamJob?.cancel()
        _isStreaming.value = false
        setMascotState(MascotState.IDLE_BREATHING)
    }

    fun addNote(title: String, content: String, folder: String = "Общие") {
        if (title.isBlank() && content.isBlank()) return
        viewModelScope.launch {
            repo.upsertNote(NoteEntity(title = title.trim().ifEmpty { "Заметка" }, content = content.trim(), folder = folder))
            _statusBanner.value = "Заметка сохранена"
            setMascotState(MascotState.JOY, 1100)
        }
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch { repo.deleteNote(note) }
    }

    fun addTask(title: String, reminderMinutes: Int? = null) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val due = reminderMinutes?.let { System.currentTimeMillis() + it * 60_000L }
            repo.upsertTask(TaskEntity(title = title.trim(), dueAtMillis = due))
            if (reminderMinutes != null && reminderMinutes > 0) {
                ReminderWorker.schedule(
                    getApplication(),
                    title = "Koto напоминает",
                    body = title.trim(),
                    delaySeconds = reminderMinutes * 60L
                )
            }
            _statusBanner.value = if (reminderMinutes != null) "Задача и таймер созданы" else "Задача добавлена"
            setMascotState(MascotState.JOY, 1100)
        }
    }

    fun scheduleQuickTimer(minutes: Int, label: String) {
        ReminderWorker.schedule(
            getApplication(),
            title = "Таймер завершён",
            body = label.ifBlank { "Прошло $minutes мин." },
            delaySeconds = minutes.coerceAtLeast(1) * 60L
        )
        _statusBanner.value = "Таймер запущен на $minutes мин."
        setMascotState(MascotState.SURPRISE, 1100)
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch { repo.updateTask(task.copy(isDone = !task.isDone)) }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch { repo.deleteTask(task) }
    }

    fun addMemory(category: MemoryCategory, key: String, value: String, enabledForAi: Boolean) {
        if (key.isBlank() || value.isBlank()) return
        viewModelScope.launch {
            repo.upsertMemory(
                MemoryEntryEntity(
                    category = category.name,
                    key = key.trim(),
                    value = value.trim(),
                    enabledForAi = enabledForAi
                )
            )
            _statusBanner.value = "Запись добавлена в память"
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
            _statusBanner.value = "Папка подключена через SAF"
        }
    }

    fun searchSaf(query: String) {
        val tree = safTreeUri.value ?: return
        viewModelScope.launch {
            _safFiles.value = safManager.searchFiles(tree, query)
        }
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

    fun toggleFileHidden(item: SafFileItem, currentlyHidden: Boolean) {
        viewModelScope.launch {
            repo.setFileHidden(item.uriString, item.name, !currentlyHidden)
        }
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
                    safManager.deleteItem(uri)
                    safTreeUri.value?.let { _safFiles.value = safManager.listDirectory(it) }
                    _statusBanner.value = "Файл удалён"
                }
                "rename_file" -> {
                    val uri = pending.targetUri ?: return@launch
                    val newName = pending.extraParam ?: return@launch
                    safManager.renameItem(uri, newName)
                    safTreeUri.value?.let { _safFiles.value = safManager.listDirectory(it) }
                    _statusBanner.value = "Файл переименован"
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
            if (settings.enabled) FloatingMascotService.start(getApplication())
            else FloatingMascotService.stop(getApplication())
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
            if (apiKeyInput.isNotBlank()) {
                vault.saveApiKey(provider, apiKeyInput)
            }
            settingsStore.setProviderConfig(provider, baseUrl, model, params)
            _statusBanner.value = "Настройки ${provider.displayName} сохранены"
        }
    }

    fun fetchModels(provider: AiProviderType, apiKeyOverride: String, baseUrl: String) {
        val key = apiKeyOverride.ifBlank { vault.getApiKey(provider) }
        viewModelScope.launch {
            repo.aiClient.fetchAvailableModels(provider, key, baseUrl).fold(
                onSuccess = {
                    _fetchedModels.value = it
                    _statusBanner.value = "Загружено моделей: ${it.size}"
                },
                onFailure = { _chatError.value = it.message ?: "Ошибка загрузки моделей" }
            )
        }
    }

    fun testProvider(provider: AiProviderType, apiKeyOverride: String, baseUrl: String, model: String) {
        val key = apiKeyOverride.ifBlank { vault.getApiKey(provider) }
        viewModelScope.launch {
            repo.aiClient.testConnection(provider, key, baseUrl, model).fold(
                onSuccess = {
                    _statusBanner.value = it
                    setMascotState(MascotState.JOY, 1500)
                },
                onFailure = {
                    _chatError.value = it.message ?: "Не удалось подключиться"
                    setMascotState(MascotState.SAD, 1800)
                }
            )
        }
    }

    override fun onCleared() {
        voiceEngine.release()
        super.onCleared()
    }
}
