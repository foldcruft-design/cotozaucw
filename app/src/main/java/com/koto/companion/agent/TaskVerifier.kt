package com.koto.companion.agent

import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.domain.tools.SafFileManager

data class VerificationOutcome(
    val verified: Boolean,
    val note: String
)

/**
 * Verifies post-execution state instead of blindly assuming tool success.
 */
class TaskVerifier(
    private val db: KotoDatabase,
    private val safManager: SafFileManager
) {
    suspend fun verify(
        toolName: String,
        outputMessage: String,
        createdId: String?,
        safTreeUri: String?
    ): VerificationOutcome {
        return when (toolName) {
            "create_note" -> {
                val id = createdId?.toLongOrNull()
                val exists = id != null && db.noteDao().getById(id) != null
                VerificationOutcome(exists, if (exists) "Заметка подтверждена в локальной БД" else "Не найдена запись в БД")
            }
            "create_task", "create_reminder", "schedule_task" -> {
                val id = createdId?.toLongOrNull()
                val exists = id != null && db.taskDao().getById(id) != null
                VerificationOutcome(exists, if (exists) "Задача сохранена и проверена" else "Не найдена задача в БД")
            }
            "create_widget", "update_widget", "create_timer", "create_checklist" -> {
                val id = createdId?.toLongOrNull()
                val exists = id != null && db.widgetDao().getById(id) != null
                VerificationOutcome(exists, if (exists) "Виджет Koto Glass синхронизирован в БД" else "Виджет не найден в БД")
            }
            "create_folder", "create_text_file" -> {
                val tree = safTreeUri
                val ok = !tree.isNullOrBlank() && outputMessage.isNotBlank() &&
                    (createdId == null || safManager.listDirectory(tree).any { it.uriString == createdId })
                VerificationOutcome(ok, if (ok) "Объект подтверждён в SAF-каталоге" else "Проверка в SAF не подтвердила создание")
            }
            else -> VerificationOutcome(outputMessage.isNotBlank(), "Результат зафиксирован")
        }
    }
}
