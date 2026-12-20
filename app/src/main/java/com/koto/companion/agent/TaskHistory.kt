package com.koto.companion.agent

import com.koto.companion.data.local.AgentRunEntity
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.domain.model.UndoRecord
import com.koto.companion.domain.tools.SafFileManager
import kotlinx.coroutines.flow.Flow

/**
 * Persists agent executions and executes reversible Undo operations.
 */
class TaskHistory(
    private val db: KotoDatabase,
    private val safManager: SafFileManager
) {
    fun observeRuns(): Flow<List<AgentRunEntity>> = db.agentRunDao().observeRecent()

    suspend fun record(
        goal: String,
        summary: String,
        status: String,
        stepsCount: Int,
        stepsJson: String,
        undo: UndoRecord?
    ): Long = db.agentRunDao().insert(
        AgentRunEntity(
            goal = goal,
            summary = summary,
            status = status,
            stepsCount = stepsCount,
            stepsJson = stepsJson,
            undoKind = undo?.kind,
            undoTargetId = undo?.targetId,
            undoPreviousValue = undo?.previousValue
        )
    )

    suspend fun undoRun(run: AgentRunEntity): Result<String> {
        val kind = run.undoKind ?: return Result.failure(IllegalStateException("Эта операция необратима"))
        val target = run.undoTargetId ?: return Result.failure(IllegalStateException("Нет данных для отмены"))
        val result = when (kind) {
            "delete_note" -> {
                val id = target.toLongOrNull() ?: return Result.failure(IllegalArgumentException("Неверный ID заметки"))
                db.noteDao().deleteById(id)
                Result.success("Заметка удалена (отмена выполнена)")
            }
            "delete_task" -> {
                val id = target.toLongOrNull() ?: return Result.failure(IllegalArgumentException("Неверный ID задачи"))
                db.taskDao().deleteById(id)
                Result.success("Задача удалена (отмена выполнена)")
            }
            "rename_file" -> {
                val prev = run.undoPreviousValue.orEmpty()
                if (prev.isBlank()) return Result.failure(IllegalStateException("Исходное имя не сохранено"))
                safManager.renameItem(target, prev).map { "Возвращено исходное имя «$prev»" }
            }
            "delete_file" -> {
                safManager.deleteItem(target).map { "Созданный файл удалён" }
            }
            "delete_widget" -> {
                val id = target.toLongOrNull() ?: return Result.failure(IllegalArgumentException("Неверный ID виджета"))
                db.widgetDao().deleteById(id)
                Result.success("Виджет удалён (отмена выполнена)")
            }
            else -> Result.failure(IllegalStateException("Неизвестный тип отмены: $kind"))
        }
        if (result.isSuccess) {
            db.agentRunDao().updateStatus(run.id, "UNDONE")
        }
        return result
    }
}
