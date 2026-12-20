package com.koto.companion.data.ai

import com.koto.companion.domain.model.ApiFormat
import com.koto.companion.domain.model.ChatAttachment
import com.koto.companion.domain.model.PromptMessage

/**
 * Classifies UI chat messages so non-conversational entries
 * (errors, loading placeholders, system notices, local agent reports)
 * are strictly separated from the AI model request history.
 */
object MessageKind {
    const val CHAT = "chat"
    const val ERROR = "error"
    const val SYSTEM_NOTICE = "system_notice"
    const val AGENT_REPORT = "agent_report"
    const val LOADING = "loading"
}

/**
 * Pure-JVM projection of a persisted chat message for history building and unit testing.
 */
data class HistoryMessage(
    val id: Long,
    val role: String,
    val content: String,
    val timestamp: Long,
    val messageKind: String = MessageKind.CHAT,
    val isError: Boolean = false
)

sealed interface HistoryValidationResult {
    data class Valid(val messages: List<PromptMessage>) : HistoryValidationResult
    data class Invalid(val reason: String) : HistoryValidationResult
}

/**
 * Sanitizes, deduplicates, orders, and validates conversation history before
 * serializing requests for Gemini, Anthropic, and OpenAI-compatible APIs.
 *
 * Guarantees:
 * - Never includes empty/blank assistant or user turns.
 * - Excludes UI-only errors, loading placeholders, system notices, and agent reports.
 * - Orders deterministically by (timestamp, id).
 * - Deduplicates consecutive identical turns.
 * - Merges consecutive same-role turns so Gemini/Anthropic alternation holds.
 * - Starts with a "user" turn (for strict providers) and ALWAYS ends with a "user" turn.
 * - Attaches pending files strictly to the final "user" turn.
 */
object ConversationHistoryBuilder {

    const val DEFAULT_MAX_TURNS = 18

    fun buildRequestMessages(
        uiMessages: List<HistoryMessage>,
        currentAttachments: List<ChatAttachment> = emptyList(),
        maxTurns: Int = DEFAULT_MAX_TURNS,
        excludeMessageIds: Set<Long> = emptySet()
    ): List<PromptMessage> {
        val eligible = uiMessages
            .asSequence()
            .filter { it.id !in excludeMessageIds }
            .filter { it.messageKind == MessageKind.CHAT && !it.isError }
            .mapNotNull { msg ->
                val normalizedRole = normalizeRole(msg.role) ?: return@mapNotNull null
                val raw = if (normalizedRole == "assistant") {
                    com.koto.companion.data.localai.StreamingThinkingFilter.stripThinkingBlocks(msg.content)
                } else {
                    msg.content
                }
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                HistoryMessage(
                    id = msg.id,
                    role = normalizedRole,
                    content = trimmed,
                    timestamp = msg.timestamp,
                    messageKind = msg.messageKind,
                    isError = false
                )
            }
            .sortedWith(compareBy<HistoryMessage> { it.timestamp }.thenBy { it.id })
            .toList()

        // Remove accidental consecutive duplicate turns (e.g. rapid double-tap or retry)
        val deduped = ArrayList<HistoryMessage>(eligible.size)
        for (msg in eligible) {
            val prev = deduped.lastOrNull()
            if (prev != null && prev.role == msg.role && prev.content == msg.content) {
                continue
            }
            deduped.add(msg)
        }

        // Apply sliding window keeping most recent turns
        val windowed = if (maxTurns > 0 && deduped.size > maxTurns) {
            deduped.takeLast(maxTurns)
        } else {
            deduped
        }

        // Merge consecutive turns with the same role so alternation is strictly preserved
        val merged = ArrayList<PromptMessage>(windowed.size)
        for (msg in windowed) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.role == msg.role) {
                merged[merged.lastIndex] = prev.copy(text = "${prev.text}\n\n${msg.content}")
            } else {
                merged.add(PromptMessage(role = msg.role, text = msg.content))
            }
        }

        // Drop leading assistant/model turns so conversations begin cleanly with user input
        val startIndex = merged.indexOfFirst { it.role == "user" }
        if (startIndex == -1) return emptyList()
        val trimmedList = merged.subList(startIndex, merged.size).toMutableList()

        // Drop trailing assistant/model turns — prevents HTTP 400 "Requests ending with a model turn"
        while (trimmedList.isNotEmpty() && trimmedList.last().role != "user") {
            trimmedList.removeAt(trimmedList.lastIndex)
        }
        if (trimmedList.isEmpty()) return emptyList()

        // Attach current turn files strictly to the final user turn
        if (currentAttachments.isNotEmpty()) {
            val lastIdx = trimmedList.lastIndex
            trimmedList[lastIdx] = trimmedList[lastIdx].copy(attachments = currentAttachments)
        }

        return trimmedList
    }

    fun validateForProvider(
        format: ApiFormat,
        messages: List<PromptMessage>
    ): HistoryValidationResult {
        if (messages.isEmpty()) {
            return HistoryValidationResult.Invalid("История запроса пуста — нечего отправить модели.")
        }
        messages.forEachIndexed { index, msg ->
            if (msg.role != "user" && msg.role != "assistant") {
                return HistoryValidationResult.Invalid("Недопустимая роль сообщения #$index: ${msg.role}")
            }
            if (msg.text.isBlank() && msg.attachments.isEmpty()) {
                return HistoryValidationResult.Invalid("Пустое сообщение #$index в истории запроса.")
            }
        }
        if (messages.last().role != "user") {
            return HistoryValidationResult.Invalid(
                "Запрос не может завершаться сообщением модели (role=${messages.last().role})."
            )
        }
        if (format == ApiFormat.GOOGLE_GEMINI || format == ApiFormat.ANTHROPIC_MESSAGES) {
            if (messages.first().role != "user") {
                return HistoryValidationResult.Invalid(
                    "Диалог для ${format.name} должен начинаться с сообщения пользователя."
                )
            }
            for (i in 1 until messages.size) {
                if (messages[i].role == messages[i - 1].role) {
                    return HistoryValidationResult.Invalid(
                        "Нарушено чередование ролей перед сообщением #$i (${messages[i].role})."
                    )
                }
            }
        }
        return HistoryValidationResult.Valid(messages)
    }

    fun normalizeRole(rawRole: String): String? = when (rawRole.trim().lowercase()) {
        "user" -> "user"
        "assistant", "model" -> "assistant"
        else -> null
    }

    /**
     * Redacts API keys or bearer tokens if they ever appear in an exception or server error string.
     */
    fun redactSensitiveParams(text: String): String {
        return text
            .replace(Regex("([?&]key=)[^&\\s]+", RegexOption.IGNORE_CASE), "$1[REDACTED]")
            .replace(Regex("(Bearer\\s+)[A-Za-z0-9._\\-]+", RegexOption.IGNORE_CASE), "$1[REDACTED]")
            .replace(Regex("\\b(sk-[A-Za-z0-9_\\-]{8,})"), "[REDACTED]")
            .replace(Regex("\\b(AIza[A-Za-z0-9_\\-]{16,})"), "[REDACTED]")
    }
}
