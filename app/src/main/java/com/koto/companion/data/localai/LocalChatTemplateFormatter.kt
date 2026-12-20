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
        maxPromptChars: Int = 10_000,
        enableThinking: Boolean = false,
        isQwen3: Boolean = false,
        forceNoThinkPrefill: Boolean = false
    ): String {
        // Strip any prior <think>...</think> blocks from conversation history so reasoning never pollutes context
        val sanitized = messages.mapNotNull { m ->
            val cleaned = if (m.role == "assistant" || m.role == "model") {
                StreamingThinkingFilter.stripThinkingBlocks(m.text)
            } else {
                m.text.trim()
            }
            if (cleaned.isBlank()) null else m.copy(text = cleaned)
        }
        val trimmed = trimMessages(sanitized, maxPromptChars)
        return when (templateFamily.lowercase()) {
            "llama3" -> formatLlama3(systemInstruction, trimmed)
            "deepseek" -> formatDeepSeek(systemInstruction, trimmed, enableThinking, forceNoThinkPrefill)
            else -> formatChatMl(systemInstruction, trimmed, isQwen3, enableThinking, forceNoThinkPrefill)
        }
    }

    /**
     * Appends the official Qwen3 empty thinking block or `/no_think` directive to a prompt
     * produced by llama.cpp's embedded chat template when thinking mode is disabled.
     */
    fun applyThinkingControlToRenderedPrompt(
        renderedPrompt: String,
        isQwen3: Boolean,
        enableThinking: Boolean,
        forceNoThinkPrefill: Boolean = false
    ): String {
        if (!isQwen3 && !forceNoThinkPrefill) return renderedPrompt
        return if (!enableThinking || forceNoThinkPrefill) {
            if (renderedPrompt.endsWith("<think>\n\n</think>\n\n")) {
                renderedPrompt
            } else if (renderedPrompt.endsWith("<think>")) {
                "$renderedPrompt\n\n</think>\n\n"
            } else if (renderedPrompt.endsWith("<think>\n")) {
                "$renderedPrompt\n</think>\n\n"
            } else {
                // Inject /no_think into last user turn if possible, AND close empty <think> block at assistant turn start
                val withDirective = injectNoThinkDirective(renderedPrompt)
                if (withDirective.contains("<|im_start|>assistant\n") && withDirective.endsWith("<|im_start|>assistant\n")) {
                    "${withDirective}<think>\n\n</think>\n\n"
                } else {
                    withDirective
                }
            }
        } else {
            renderedPrompt
        }
    }

    private fun injectNoThinkDirective(prompt: String): String {
        val marker = "<|im_end|>\n<|im_start|>assistant"
        val idx = prompt.lastIndexOf(marker)
        if (idx <= 0) return prompt
        val before = prompt.substring(0, idx)
        if (before.endsWith("/no_think") || before.contains("/no_think\n")) return prompt
        return "$before\n/no_think${prompt.substring(idx)}"
    }

    fun trimMessages(messages: List<PromptMessage>, maxChars: Int): List<PromptMessage> {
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

    private fun formatChatMl(
        systemInstruction: String,
        messages: List<PromptMessage>,
        isQwen3: Boolean,
        enableThinking: Boolean,
        forceNoThinkPrefill: Boolean
    ): String = buildString {
        if (systemInstruction.isNotBlank()) {
            append("<|im_start|>system\n")
            append(systemInstruction.trim())
            if (isQwen3 && (!enableThinking || forceNoThinkPrefill)) {
                append("\n/no_think")
            }
            append("<|im_end|>\n")
        } else if (isQwen3 && (!enableThinking || forceNoThinkPrefill)) {
            append("<|im_start|>system\n/no_think<|im_end|>\n")
        }
        messages.forEachIndexed { idx, m ->
            val role = if (m.role == "assistant" || m.role == "model") "assistant" else "user"
            append("<|im_start|>")
            append(role)
            append('\n')
            append(m.text.trim())
            if (isQwen3 && role == "user" && idx == messages.lastIndex && (!enableThinking || forceNoThinkPrefill)) {
                if (!m.text.contains("/no_think")) append(" /no_think")
            }
            append("<|im_end|>\n")
        }
        append("<|im_start|>assistant\n")
        if ((isQwen3 || forceNoThinkPrefill) && (!enableThinking || forceNoThinkPrefill)) {
            // Official Qwen3 enable_thinking=false prefill — forces model to output final answer immediately
            append("<think>\n\n</think>\n\n")
        }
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

    private fun formatDeepSeek(
        systemInstruction: String,
        messages: List<PromptMessage>,
        enableThinking: Boolean,
        forceNoThinkPrefill: Boolean
    ): String = buildString {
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
        if (!enableThinking || forceNoThinkPrefill) {
            append("<think>\n\n</think>\n\n")
        }
    }
}
