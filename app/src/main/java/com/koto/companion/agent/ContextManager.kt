package com.koto.companion.agent

import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.SettingsStore
import kotlinx.coroutines.flow.first

data class AgentContextSnapshot(
    val consentedMemoryLines: List<String>,
    val consentedNotesLines: List<String>,
    val consentedTasksLines: List<String>,
    val safConnected: Boolean,
    val safTreeUri: String?,
    val activeProviderName: String
)

/**
 * Builds scoped context strictly honoring user privacy consent toggles.
 */
class ContextManager(
    private val db: KotoDatabase,
    private val settingsStore: SettingsStore
) {
    suspend fun buildSnapshot(): AgentContextSnapshot {
        val privacy = settingsStore.privacySettingsFlow.first()
        val safUri = settingsStore.safTreeUriFlow.first()
        val activeProvider = settingsStore.activeProviderFlow.first()

        val memory = if (privacy.includeMemoryInPrompts) {
            db.memoryDao().getEnabledForAi().map { "${it.key}: ${it.value}" }
        } else emptyList()

        val notes = if (privacy.includeNotesInPrompts) {
            db.noteDao().getAll().take(8).map { "${it.title} — ${it.content.take(120)}" }
        } else emptyList()

        val tasks = if (privacy.includeTasksInPrompts) {
            db.taskDao().getAll().filter { !it.isDone }.take(10).map { it.title }
        } else emptyList()

        return AgentContextSnapshot(
            consentedMemoryLines = memory,
            consentedNotesLines = notes,
            consentedTasksLines = tasks,
            safConnected = !safUri.isNullOrBlank(),
            safTreeUri = safUri,
            activeProviderName = activeProvider.displayName
        )
    }
}
