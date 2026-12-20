package com.koto.companion.agent

import com.koto.companion.data.local.AgentCheckpointEntity
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.domain.model.PlannedToolStep
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists multi-step autonomous agent state in Room so large project tasks
 * can survive process death or app restarts and be cleanly resumed.
 */
class CheckpointManager(private val db: KotoDatabase) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun observeRecent(): Flow<List<AgentCheckpointEntity>> =
        db.agentCheckpointDao().observeRecent()

    suspend fun save(
        runId: String,
        goal: String,
        currentStepIndex: Int,
        steps: List<PlannedToolStep>,
        summarySoFar: String,
        workspaceUri: String,
        status: String,
        errorLog: String = ""
    ) {
        db.agentCheckpointDao().upsert(
            AgentCheckpointEntity(
                runId = runId,
                goal = goal,
                currentStepIndex = currentStepIndex,
                stepsJson = json.encodeToString(steps),
                summarySoFar = summarySoFar,
                workspaceUri = workspaceUri,
                status = status,
                errorLog = errorLog,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun loadLatestResumable(): AgentCheckpointEntity? =
        db.agentCheckpointDao().getLatestResumable()

    suspend fun loadById(runId: String): AgentCheckpointEntity? =
        db.agentCheckpointDao().getById(runId)

    fun decodeSteps(stepsJson: String): List<PlannedToolStep> =
        runCatching { json.decodeFromString<List<PlannedToolStep>>(stepsJson) }.getOrDefault(emptyList())

    suspend fun delete(runId: String) {
        db.agentCheckpointDao().deleteById(runId)
    }
}
