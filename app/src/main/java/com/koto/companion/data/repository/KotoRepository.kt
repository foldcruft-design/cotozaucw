package com.koto.companion.data.repository

import com.koto.companion.data.ai.AiProviderClient
import com.koto.companion.data.ai.ConversationHistoryBuilder
import com.koto.companion.data.ai.HistoryMessage
import com.koto.companion.data.ai.HistoryValidationResult
import com.koto.companion.data.ai.MessageKind
import com.koto.companion.data.local.ConversationEntity
import com.koto.companion.data.local.HiddenFileEntity
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.MemoryEntryEntity
import com.koto.companion.data.local.MessageEntity
import com.koto.companion.data.local.NoteEntity
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.data.local.TaskEntity
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AiStreamEvent
import com.koto.companion.domain.model.ChatAttachment
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.PrivacySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class KotoMemoryExport(
    val exportedAtMillis: Long,
    val memoryEntries: List<MemoryEntryEntity>,
    val notes: List<NoteEntity>,
    val tasks: List<TaskEntity>
)

class KotoRepository(
    private val db: KotoDatabase,
    val settingsStore: SettingsStore,
    val keystoreVault: KeystoreVault,
    val aiClient: AiProviderClient
) {
    private val exportJson = Json { prettyPrint = true; encodeDefaults = true }

    fun observeConversations(): Flow<List<ConversationEntity>> = db.conversationDao().observeAll()
    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
        db.messageDao().observeForConversation(conversationId)
    fun observeNotes(): Flow<List<NoteEntity>> = db.noteDao().observeAll()
    fun observeTasks(): Flow<List<TaskEntity>> = db.taskDao().observeAll()
    fun observeMemory(): Flow<List<MemoryEntryEntity>> = db.memoryDao().observeAll()
    fun observeHiddenFiles(): Flow<List<HiddenFileEntity>> = db.hiddenFileDao().observeAll()

    suspend fun createConversation(title: String = "Новый диалог"): Long =
        db.conversationDao().insert(ConversationEntity(title = title))

    suspend fun saveMessage(
        conversationId: Long,
        role: String,
        content: String,
        providerName: String = "",
        modelName: String = "",
        attachmentName: String? = null,
        messageKind: String = MessageKind.CHAT,
        isError: Boolean = false,
        tokensPerSec: Double = 0.0
    ): Long {
        val id = db.messageDao().insert(
            MessageEntity(
                conversationId = conversationId,
                role = role,
                content = content,
                providerName = providerName,
                modelName = modelName,
                attachmentName = attachmentName,
                messageKind = messageKind,
                isError = isError,
                tokensPerSec = tokensPerSec
            )
        )
        if (role == "user" && messageKind == MessageKind.CHAT) {
            db.conversationDao().updateMeta(
                id = conversationId,
                title = content.take(44).ifBlank { "Сообщение с вложением" },
                time = System.currentTimeMillis()
            )
        }
        return id
    }

    suspend fun updateMessageContent(id: Long, content: String) {
        db.messageDao().updateContent(id, content)
    }

    suspend fun updateMessageAsError(id: Long, content: String) {
        db.messageDao().updateState(id, content, MessageKind.ERROR, true)
    }

    suspend fun deleteMessage(id: Long) {
        db.messageDao().deleteById(id)
    }

    suspend fun deleteConversation(id: Long) {
        db.messageDao().deleteForConversation(id)
        db.conversationDao().deleteById(id)
    }

    suspend fun upsertNote(note: NoteEntity): Long = db.noteDao().upsert(note)
    suspend fun deleteNote(note: NoteEntity) = db.noteDao().delete(note)

    suspend fun upsertTask(task: TaskEntity): Long = db.taskDao().upsert(task)
    suspend fun updateTask(task: TaskEntity) = db.taskDao().update(task)
    suspend fun deleteTask(task: TaskEntity) = db.taskDao().delete(task)

    suspend fun upsertMemory(entry: MemoryEntryEntity): Long = db.memoryDao().upsert(entry)
    suspend fun deleteMemory(entry: MemoryEntryEntity) = db.memoryDao().delete(entry)
    suspend fun clearAllMemory() = db.memoryDao().clearAll()

    suspend fun setFileHidden(uriString: String, displayName: String, hidden: Boolean) {
        if (hidden) db.hiddenFileDao().upsert(HiddenFileEntity(uriString, displayName, true))
        else db.hiddenFileDao().remove(uriString)
    }

    suspend fun buildSystemPromptWithConsent(
        privacy: PrivacySettings,
        responseStyle: com.koto.companion.domain.model.ResponseStyle = com.koto.companion.domain.model.ResponseStyle.NORMAL,
        userQueryHint: String = ""
    ): String =
        SystemPromptComposer.compose(
            memory = if (privacy.includeMemoryInPrompts) db.memoryDao().getEnabledForAi() else emptyList(),
            notes = if (privacy.includeNotesInPrompts) db.noteDao().getAll().take(12) else emptyList(),
            tasks = if (privacy.includeTasksInPrompts) db.taskDao().getAll().filter { !it.isDone }.take(15) else emptyList(),
            responseStyle = responseStyle,
            calculatorHint = com.koto.companion.domain.math.MathEvaluator.buildCalculatorHint(userQueryHint),
            supportsVision = true
        )

    suspend fun exportMemoryJson(): String {
        val dump = KotoMemoryExport(
            exportedAtMillis = System.currentTimeMillis(),
            memoryEntries = db.memoryDao().getAll(),
            notes = db.noteDao().getAll(),
            tasks = db.taskDao().getAll()
        )
        return exportJson.encodeToString(dump)
    }

    suspend fun streamReply(
        provider: AiProviderType,
        conversationId: Long,
        attachments: List<ChatAttachment>,
        privacy: PrivacySettings,
        excludeMessageIds: Set<Long> = emptySet()
    ): Flow<AiStreamEvent> {
        val apiKey = keystoreVault.getApiKey(provider)
        val baseUrl = settingsStore.observeProviderBaseUrl(provider).first()
        val model = settingsStore.observeProviderModel(provider).first()
        val params: GenerationParams = settingsStore.observeGenerationParams(provider).first()

        val rawHistory = db.messageDao().getForConversation(conversationId)
        val projected = rawHistory.map { msg ->
            HistoryMessage(
                id = msg.id,
                role = msg.role,
                content = msg.content,
                timestamp = msg.timestamp,
                messageKind = msg.messageKind,
                isError = msg.isError
            )
        }

        val requestMessages = ConversationHistoryBuilder.buildRequestMessages(
            uiMessages = projected,
            currentAttachments = attachments,
            maxTurns = ConversationHistoryBuilder.DEFAULT_MAX_TURNS,
            excludeMessageIds = excludeMessageIds
        )

        when (val validation = ConversationHistoryBuilder.validateForProvider(provider.apiFormat, requestMessages)) {
            is HistoryValidationResult.Invalid -> {
                return flowOf(AiStreamEvent.Failed(validation.reason))
            }
            is HistoryValidationResult.Valid -> {
                val localSettings = settingsStore.localAiSettingsFlow.first()
                val sys = buildSystemPromptWithConsent(
                    privacy = privacy,
                    responseStyle = localSettings.responseStyle,
                    userQueryHint = validation.messages.lastOrNull()?.text.orEmpty()
                )
                return aiClient.streamChat(
                    provider = provider,
                    apiKey = apiKey,
                    baseUrl = baseUrl,
                    model = model,
                    systemInstruction = sys,
                    messages = validation.messages,
                    params = params
                )
            }
        }
    }
}

object SystemPromptComposer {
    fun compose(
        memory: List<MemoryEntryEntity>,
        notes: List<NoteEntity>,
        tasks: List<TaskEntity>,
        responseStyle: com.koto.companion.domain.model.ResponseStyle = com.koto.companion.domain.model.ResponseStyle.NORMAL,
        calculatorHint: String? = null,
        supportsVision: Boolean = true
    ): String {
        val sb = StringBuilder()
        sb.appendLine(
            "Ты — Koto, спокойный и точный персональный ИИ-помощник. " +
                "Отвечай естественным, грамотным русским языком (или на языке пользователя). " +
                "Сначала давай прямой ответ на вопрос, без лишней воды, бессмысленных повторений и скрытых рассуждений. " +
                "Не выводи теги <think>, </think>, <thought> или служебные маркеры в итоговом ответе. " +
                responseStyle.instruction
        )
        sb.appendLine(
            "Форматирование: используй Markdown/GFM (заголовки, списки, цитаты, таблицы), " +
                "блоки кода с указанием языка (```kotlin ... ```), формулы LaTeX (внутри строки \$...\$, отдельным блоком \$\$...\$\$), " +
                "химические формулы через \\ce{...} (например, \\ce{H2O}), матрицы/системы через \\begin{pmatrix}/\\begin{cases}. " +
                "Если нужен график функции, оформи блок ```plot со строками `expr: sin(x)`, `min: -6.28`, `max: 6.28`, `title: График`. " +
                "Не выполняй разрушительные действия без подтверждения."
        )
        if (!supportsVision) {
            sb.appendLine("Ограничение модели: ты текстовая модель и не видишь изображения; честно сообщай об этом при запросах про фото.")
        }
        if (!calculatorHint.isNullOrBlank()) {
            sb.appendLine("\n$calculatorHint")
        }
        if (memory.isNotEmpty()) {
            sb.appendLine("\nКонтекст памяти, разрешённый пользователем:")
            memory.forEach { sb.appendLine("- [${it.category}] ${it.key}: ${it.value}") }
        }
        if (notes.isNotEmpty()) {
            sb.appendLine("\nЗаметки пользователя:")
            notes.forEach { sb.appendLine("- ${it.title}: ${it.content.take(200)}") }
        }
        if (tasks.isNotEmpty()) {
            sb.appendLine("\nАктивные задачи:")
            tasks.forEach { sb.appendLine("- ${it.title}") }
        }
        return sb.toString().trim()
    }
}
