package com.koto.companion.data.localai

import com.koto.companion.domain.model.PromptMessage

/**
 * Pure-JVM testable chat prompt formatter supporting ChatML (Qwen/SmolLM3),
 * Llama 3, DeepSeek-R1-Distill, and generic fallback templates.
 */
object LocalChatTemplateFormatter {

    fun format(
        templateFamily: String,
        systemInstruction: String,
        messages: List<PromptMessage>,
        maxPromptChars: Int = 10_000
    ): String {
        // Trim oldest history pairs first while always preserving the latest user turn.
        val trimmed = trimToCharBudget(messages, maxPromptChars)
        return when (templateFamily.lowercase()) {
            "llama3" -> formatLlama3(systemInstruction, trimmed)
            "deepseek" -> formatDeepSeek(systemInstruction, trimmed)
            else -> formatChatMl(systemInstruction, trimmed)
        }
    }

    private fun trimToCharBudget(messages: List<PromptMessage>, maxChars: Int): List<PromptMessage> {
        if (messages.isEmpty()) return emptyList()
        val kept = ArrayDeque<PromptMessage>()
        var total = 0
        for (i in messages.indices.reversed()) {
            val m = messages[i]
            val cost = m.text.length + 32
            if (kept.isNotEmpty() && total + cost > maxChars) break
            kept.addFirst(m)
            total += cost
        }
        return kept.toList()
    }

    private fun formatChatMl(systemInstruction: String, messages: List<PromptMessage>): String = buildString {
        if (systemInstruction.isNotBlank()) {
            append("<|im_start|>system\n")
            append(systemInstruction.trim())
            append("<|im_end|>\n")
        }
        messages.forEach { m ->
            val role = if (m.role == "assistant" || m.role == "model") "assistant" else "user"
            append("<|im_start|>")
            append(role)
            append('\n')
            append(m.text.trim())
            append("<|im_end|>\n")
        }
        append("<|im_start|>assistant\n")
    }

    private fun formatLlama3(systemInstruction: String, messages: List<PromptMessage>): String = buildString {
        if (systemInstruction.isNotBlank()) {
            append("<|start_header_id|>system<|end_header_id|>\n\n")
            append(systemInstruction.trim())
            append("<|eot_id|>")
        }
        messages.forEach { m ->
            val role = if (m.role == "assistant" || m.role == "model") "assistant" else "user"
            append("<|start_header_id|>")
            append(role)
            append("<|end_header_id|>\n\n")
            append(m.text.trim())
            append("<|eot_id|>")
        }
        append("<|start_header_id|>assistant<|end_header_id|>\n\n")
    }

    private fun formatDeepSeek(systemInstruction: String, messages: List<PromptMessage>): String = buildString {
        if (systemInstruction.isNotBlank()) {
            append(systemInstruction.trim())
            append("\n\n")
        }
        messages.forEach { m ->
            if (m.role == "assistant" || m.role == "model") {
                append("<｜Assistant｜>")
                append(m.text.trim())
                append("<｜end▁of▁sentence｜>")
            } else {
                append("<｜User｜>")
                append(m.text.trim())
            }
        }
        append("<｜Assistant｜>")
    }
}
