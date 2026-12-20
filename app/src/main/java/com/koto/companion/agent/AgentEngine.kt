package com.koto.companion.agent

import com.koto.companion.data.local.AgentOperationEntity
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.domain.model.AgentExecutionSnapshot
import com.koto.companion.domain.model.AgentStepState
import com.koto.companion.domain.model.AgentStepStatus
import com.koto.companion.domain.model.PlannedToolStep
import com.koto.companion.domain.model.UndoRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Pure-JVM testable idempotency key builder for agent step execution.
 */
object AgentOperationKeys {
    fun buildOpId(runId: String, stepIndex: Int, step: PlannedToolStep): String {
        val raw = "$runId:$stepIndex:${step.toolName}:${step.argumentsJson.hashCode()}"
        return raw.replace(Regex("[^A-Za-z0-9:_-]"), "_")
    }

    /**
     * Resolves simple placeholders (e.g. `{{prev_output}}`, `{{prev_id}}`) in step arguments
     * so sequential multi-step plans pass outputs cleanly from earlier verified steps.
     */
    fun substitutePreviousOutputs(
        argumentsJson: String,
        previousOutput: String,
        previousCreatedId: String?
    ): String {
        var result = argumentsJson
        if (result.contains("{{prev_output}}")) {
            val escaped = previousOutput.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            result = result.replace("{{prev_output}}", escaped)
        }
        if (result.contains("{{prev_id}}") && !previousCreatedId.isNullOrBlank()) {
            result = result.replace("{{prev_id}}", previousCreatedId)
        }
        return result
    }
}

/**
 * Antigravity-inspired autonomous AgentEngine.
 * Pipeline: Intent -> ContextManager -> TaskPlanner -> PermissionManager
 *           -> Confirmation (for risky ops) -> Idempotency ledger check
 *           -> ToolExecutor -> TaskVerifier -> TaskHistory.
 * Stops dependent subsequent steps immediately on failure so partial errors never cascade.
 */
class AgentEngine(
    private val contextManager: ContextManager,
    private val planner: TaskPlanner,
    private val permissionManager: PermissionManager,
    private val executor: ToolExecutor,
    private val verifier: TaskVerifier,
    val taskHistory: TaskHistory,
    val checkpointManager: CheckpointManager? = null,
    private val db: KotoDatabase? = null
) {
    companion object {
        const val MAX_STEPS = 12
        const val MAX_RETRIES_PER_STEP = 1
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val json = Json { encodeDefaults = true }

    private val _snapshot = MutableStateFlow(AgentExecutionSnapshot())
    val snapshot: StateFlow<AgentExecutionSnapshot> = _snapshot.asStateFlow()

    private var activeJob: Job? = null
    private var confirmGate: CompletableDeferred<Boolean>? = null

    fun runGoal(goal: String): Job {
        stopCurrentTask()
        val runId = UUID.randomUUID().toString()
        val job = scope.launch {
            _snapshot.value = AgentExecutionSnapshot(
                runId = runId,
                goal = goal,
                isRunning = true,
                progress = 0.08f,
                statusLabel = "Составляю план…"
            )

            val ctx = contextManager.buildSnapshot()
            val planned = planner.plan(goal, ctx).take(MAX_STEPS)
            if (planned.isEmpty()) {
                _snapshot.value = AgentExecutionSnapshot(
                    runId = runId,
                    goal = goal,
                    isRunning = false,
                    progress = 0f,
                    statusLabel = "Нужен обычный диалог ИИ",
                    summary = ""
                )
                return@launch
            }

            executeSteps(runId, goal, planned, startIndex = 0, ctx = ctx)
        }
        activeJob = job
        return job
    }

    fun resumeLatestCheckpoint(): Job {
        stopCurrentTask()
        val job = scope.launch {
            val cp = checkpointManager?.loadLatestResumable() ?: return@launch
            val steps = checkpointManager.decodeSteps(cp.stepsJson)
            if (steps.isEmpty()) return@launch
            val ctx = contextManager.buildSnapshot()
            executeSteps(
                runId = cp.runId,
                goal = cp.goal,
                planned = steps.take(MAX_STEPS),
                startIndex = cp.currentStepIndex.coerceIn(0, steps.lastIndex),
                ctx = ctx
            )
        }
        activeJob = job
        return job
    }

    private suspend fun executeSteps(
        runId: String,
        goal: String,
        planned: List<PlannedToolStep>,
        startIndex: Int,
        ctx: AgentContextSnapshot
    ) {
        val states = planned.mapIndexed { idx, step ->
            if (idx < startIndex) AgentStepState(step, status = AgentStepStatus.VERIFIED, outputMessage = "Выполнено ранее")
            else AgentStepState(step)
        }.toMutableList()

        _snapshot.value = AgentExecutionSnapshot(
            runId = runId,
            goal = goal,
            isRunning = true,
            progress = (0.15f + (startIndex.toFloat() / states.size) * 0.7f).coerceAtMost(0.9f),
            statusLabel = if (startIndex > 0) "Продолжаю задачу с шага ${startIndex + 1}" else "План готов (${states.size} шаг.)",
            steps = states.toList()
        )

        var lastUndo: UndoRecord? = null
        var lastOutputMessage = ""
        var lastCreatedId: String? = null
        var failed = false
        val errorLog = StringBuilder()

        for (i in startIndex until states.size) {
            val st = states[i]
            val opId = AgentOperationKeys.buildOpId(runId, i, st.step)

            // Idempotency check: never repeat an already completed operation when resuming
            val priorOp = db?.agentOperationDao()?.getById(opId)
            if (priorOp != null && priorOp.status == "COMPLETED") {
                states[i] = st.copy(
                    status = AgentStepStatus.VERIFIED,
                    outputMessage = priorOp.resultSummary.ifBlank { "Уже выполнено (пропущено при повторе)" }
                )
                lastOutputMessage = priorOp.resultSummary
                lastCreatedId = priorOp.createdId
                _snapshot.value = _snapshot.value.copy(steps = states.toList())
                continue
            }

            checkpointManager?.save(
                runId = runId,
                goal = goal,
                currentStepIndex = i,
                steps = planned,
                summarySoFar = states.take(i).joinToString("; ") { it.outputMessage.ifBlank { it.step.title } },
                workspaceUri = ctx.safTreeUri.orEmpty(),
                status = "RUNNING",
                errorLog = errorLog.toString()
            )

            val permError = permissionManager.checkToolPermission(st.step.toolName, ctx.safTreeUri)
            if (permError != null) {
                states[i] = st.copy(status = AgentStepStatus.FAILED, outputMessage = permError)
                errorLog.appendLine("[$i] permission: $permError")
                db?.agentOperationDao()?.upsert(
                    AgentOperationEntity(opId, runId, st.step.toolName, "FAILED", permError)
                )
                failed = true
                // Stop dependent subsequent steps
                for (j in (i + 1) until states.size) {
                    states[j] = states[j].copy(
                        status = AgentStepStatus.CANCELLED,
                        outputMessage = "Остановлено из-за ошибки шага ${i + 1}"
                    )
                }
                _snapshot.value = _snapshot.value.copy(steps = states.toList(), statusLabel = permError)
                break
            }

            if (st.step.requiresConfirmation) {
                states[i] = st.copy(status = AgentStepStatus.AWAITING_CONFIRM)
                val gate = CompletableDeferred<Boolean>()
                confirmGate = gate
                _snapshot.value = _snapshot.value.copy(
                    steps = states.toList(),
                    pendingStepConfirmation = states[i],
                    statusLabel = "Жду подтверждения: ${st.step.title}"
                )
                val allowed = gate.await()
                confirmGate = null
                _snapshot.value = _snapshot.value.copy(pendingStepConfirmation = null)
                if (!allowed) {
                    states[i] = st.copy(status = AgentStepStatus.CANCELLED, outputMessage = "Отменено пользователем")
                    db?.agentOperationDao()?.upsert(
                        AgentOperationEntity(opId, runId, st.step.toolName, "CANCELLED", "Отменено пользователем")
                    )
                    for (j in (i + 1) until states.size) {
                        states[j] = states[j].copy(
                            status = AgentStepStatus.CANCELLED,
                            outputMessage = "Пропущено после отмены шага ${i + 1}"
                        )
                    }
                    _snapshot.value = _snapshot.value.copy(steps = states.toList())
                    break
                }
            }

            states[i] = st.copy(status = AgentStepStatus.RUNNING)
            _snapshot.value = _snapshot.value.copy(
                steps = states.toList(),
                progress = 0.25f + (i.toFloat() / states.size) * 0.65f,
                statusLabel = st.step.title
            )

            val resolvedArgs = AgentOperationKeys.substitutePreviousOutputs(
                argumentsJson = st.step.argumentsJson,
                previousOutput = lastOutputMessage,
                previousCreatedId = lastCreatedId
            )

            var succeeded = false
            var lastMessage = ""
            var stepCreatedId: String? = null
            for (attempt in 0..MAX_RETRIES_PER_STEP) {
                val exec = executor.execute(st.step.toolName, resolvedArgs, ctx.safTreeUri)
                val verified = verifier.verify(st.step.toolName, exec.message, exec.createdId, ctx.safTreeUri)
                lastMessage = exec.message.ifBlank { verified.note }
                stepCreatedId = exec.createdId
                if (exec.success && verified.verified) {
                    if (exec.undo != null) lastUndo = exec.undo
                    succeeded = true
                    break
                }
                if (attempt < MAX_RETRIES_PER_STEP) {
                    errorLog.appendLine("[$i] retry: $lastMessage")
                }
            }

            if (succeeded) {
                lastOutputMessage = lastMessage
                lastCreatedId = stepCreatedId
                states[i] = st.copy(status = AgentStepStatus.VERIFIED, outputMessage = lastMessage)
                db?.agentOperationDao()?.upsert(
                    AgentOperationEntity(opId, runId, st.step.toolName, "COMPLETED", lastMessage, stepCreatedId)
                )
            } else {
                failed = true
                errorLog.appendLine("[$i] failed: $lastMessage")
                states[i] = st.copy(status = AgentStepStatus.FAILED, outputMessage = lastMessage)
                db?.agentOperationDao()?.upsert(
                    AgentOperationEntity(opId, runId, st.step.toolName, "FAILED", lastMessage, stepCreatedId)
                )
                // Stop dependent subsequent steps cleanly
                for (j in (i + 1) until states.size) {
                    states[j] = states[j].copy(
                        status = AgentStepStatus.CANCELLED,
                        outputMessage = "Остановлено из-за сбоя шага ${i + 1}"
                    )
                }
                _snapshot.value = _snapshot.value.copy(steps = states.toList())
                break
            }
            _snapshot.value = _snapshot.value.copy(steps = states.toList())
        }

        val doneSummary = states.joinToString("\n") { s ->
            val prefix = when (s.status) {
                AgentStepStatus.VERIFIED -> "Готово"
                AgentStepStatus.FAILED -> "Ошибка"
                AgentStepStatus.CANCELLED -> "Отменено"
                else -> "Шаг"
            }
            "$prefix: ${s.outputMessage.ifBlank { s.step.title }}"
        }

        checkpointManager?.save(
            runId = runId,
            goal = goal,
            currentStepIndex = if (failed) states.indexOfFirst { it.status == AgentStepStatus.FAILED }.coerceAtLeast(0) else states.size,
            steps = planned,
            summarySoFar = doneSummary,
            workspaceUri = ctx.safTreeUri.orEmpty(),
            status = if (failed) "FAILED" else "VERIFIED",
            errorLog = errorLog.toString()
        )

        taskHistory.record(
            goal = goal,
            summary = doneSummary,
            status = if (failed) "FAILED" else "VERIFIED",
            stepsCount = states.size,
            stepsJson = json.encodeToString(planned),
            undo = lastUndo
        )

        _snapshot.value = _snapshot.value.copy(
            isRunning = false,
            progress = 1f,
            statusLabel = if (failed) "Остановлено из-за ошибки" else "Выполнено",
            summary = doneSummary,
            error = if (failed) "Выполнение прервано на шаге с ошибкой" else null
        )
    }

    fun approveConfirmation() {
        confirmGate?.complete(true)
    }

    fun declineConfirmation() {
        confirmGate?.complete(false)
    }

    fun stopCurrentTask() {
        confirmGate?.complete(false)
        confirmGate = null
        activeJob?.cancel()
        activeJob = null
        if (_snapshot.value.isRunning) {
            _snapshot.value = _snapshot.value.copy(
                isRunning = false,
                pendingStepConfirmation = null,
                statusLabel = "Задача прервана"
            )
        }
    }

    fun clearSummary() {
        _snapshot.value = AgentExecutionSnapshot()
    }
}
