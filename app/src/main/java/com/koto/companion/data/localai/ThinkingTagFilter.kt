package com.koto.companion.data.localai

/**
 * Pure-JVM stateful streaming filter that strips model reasoning tags (<think>...</think>,
 * <thought>...</thought>, <reasoning>...</reasoning>) and control stop tokens even when tags
 * are split across arbitrary token boundaries (e.g. "<th" + "ink>" or "</thi" + "nk>").
 *
 * Guarantees that:
 * - Internal reasoning is NEVER emitted into visible chat text, saved history, or TTS.
 * - Trailing partial tags are buffered until resolved or flushed.
 * - Tracks whether any reasoning tokens were seen so callers can detect when a small model
 *   exhausted its entire token budget inside <think> without producing a final answer.
 */
class StreamingThinkingFilter(
    private val stripThinking: Boolean = true
) {
    private val pending = StringBuilder()
    private val thinkingBuffer = StringBuilder()
    private var inThinking = false
    private var activeCloseTag: String? = null
    private var sawThinkingBlock = false
    private var sawLeadingWhitespaceAfterClose = false

    val isInsideThinking: Boolean get() = inThinking
    val hadThinkingContent: Boolean get() = sawThinkingBlock || thinkingBuffer.isNotEmpty()
    val thinkingCharCount: Int get() = thinkingBuffer.length

    fun feed(piece: String): String {
        if (piece.isEmpty()) return ""
        pending.append(piece)
        return drain(isFinal = false)
    }

    fun flush(): String = drain(isFinal = true)

    fun capturedThinkingPreview(maxChars: Int = 240): String =
        thinkingBuffer.toString().trim().take(maxChars)

    private fun drain(isFinal: Boolean): String {
        val out = StringBuilder()
        while (pending.isNotEmpty()) {
            // Strip any stray control stop markers anywhere outside or inside thinking
            val stopHit = findEarliestToken(pending, CONTROL_TOKENS)
            if (stopHit != null && stopHit.index == 0) {
                pending.delete(0, stopHit.token.length)
                continue
            }

            if (inThinking) {
                val closeTag = activeCloseTag ?: "</think>"
                val closeIdx = indexOfIgnoreCase(pending, closeTag)
                if (closeIdx >= 0) {
                    thinkingBuffer.append(pending, 0, closeIdx)
                    pending.delete(0, closeIdx + closeTag.length)
                    inThinking = false
                    activeCloseTag = null
                    sawThinkingBlock = true
                    sawLeadingWhitespaceAfterClose = true
                    continue
                }
                if (isFinal) {
                    thinkingBuffer.append(pending)
                    pending.clear()
                    sawThinkingBlock = true
                    break
                }
                // Hold back tail that could be a prefix of closeTag or control token
                val hold = maxPotentialPrefixLength(pending, listOf(closeTag) + CONTROL_TOKENS)
                val safeEnd = (pending.length - hold).coerceAtLeast(0)
                if (safeEnd > 0) {
                    thinkingBuffer.append(pending, 0, safeEnd)
                    pending.delete(0, safeEnd)
                }
                break
            } else {
                val openHit = if (stripThinking) findEarliestTokenIgnoreCase(pending, OPEN_THINK_TAGS) else null
                val orphanCloseHit = if (stripThinking) findEarliestTokenIgnoreCase(pending, CLOSE_THINK_TAGS) else null
                val earliest = listOfNotNull(openHit, orphanCloseHit, stopHit).minByOrNull { it.index }

                if (earliest != null) {
                    if (earliest.index > 0) {
                        appendVisible(out, pending.substring(0, earliest.index))
                        pending.delete(0, earliest.index)
                        continue
                    }
                    when {
                        openHit != null && openHit.index == 0 -> {
                            val closeTag = MATCHING_CLOSE[openHit.token.lowercase()] ?: "</think>"
                            pending.delete(0, openHit.token.length)
                            inThinking = true
                            activeCloseTag = closeTag
                            sawThinkingBlock = true
                        }
                        orphanCloseHit != null && orphanCloseHit.index == 0 -> {
                            // Models like Qwen3 with prefilled `<think>` emit a closing `</think>` with no opening tag
                            if (!sawThinkingBlock && out.isNotEmpty()) {
                                thinkingBuffer.append(out)
                                out.clear()
                            }
                            pending.delete(0, orphanCloseHit.token.length)
                            sawThinkingBlock = true
                            sawLeadingWhitespaceAfterClose = true
                        }
                        stopHit != null && stopHit.index == 0 -> {
                            pending.delete(0, stopHit.token.length)
                        }
                    }
                    continue
                }

                if (isFinal) {
                    appendVisible(out, pending.toString())
                    pending.clear()
                    break
                }

                val candidates = if (stripThinking) ALL_PREFIX_CANDIDATES else CONTROL_TOKENS
                val hold = maxPotentialPrefixLength(pending, candidates)
                val safeEnd = (pending.length - hold).coerceAtLeast(0)
                if (safeEnd > 0) {
                    appendVisible(out, pending.substring(0, safeEnd))
                    pending.delete(0, safeEnd)
                }
                break
            }
        }
        return out.toString()
    }

    private fun appendVisible(out: StringBuilder, chunk: String) {
        if (chunk.isEmpty()) return
        if (sawLeadingWhitespaceAfterClose) {
            val trimmed = chunk.trimStart('\r', '\n', ' ', '\t')
            if (trimmed.isEmpty()) return
            sawLeadingWhitespaceAfterClose = false
            out.append(trimmed)
        } else {
            out.append(chunk)
        }
    }

    private data class TokenHit(val index: Int, val token: String)

    private fun findEarliestToken(sb: CharSequence, tokens: List<String>): TokenHit? {
        var best: TokenHit? = null
        for (t in tokens) {
            val idx = sb.indexOf(t)
            if (idx >= 0 && (best == null || idx < best.index)) {
                best = TokenHit(idx, t)
            }
        }
        return best
    }

    private fun findEarliestTokenIgnoreCase(sb: CharSequence, tokens: List<String>): TokenHit? {
        var best: TokenHit? = null
        for (t in tokens) {
            val idx = indexOfIgnoreCase(sb, t)
            if (idx >= 0 && (best == null || idx < best.index)) {
                best = TokenHit(idx, t)
            }
        }
        return best
    }

    private fun indexOfIgnoreCase(haystack: CharSequence, needle: String): Int {
        val hLen = haystack.length
        val nLen = needle.length
        if (nLen == 0 || nLen > hLen) return -1
        for (i in 0..(hLen - nLen)) {
            var matched = true
            for (j in 0 until nLen) {
                if (!haystack[i + j].equals(needle[j], ignoreCase = true)) {
                    matched = false
                    break
                }
            }
            if (matched) return i
        }
        return -1
    }

    private fun maxPotentialPrefixLength(sb: CharSequence, tokens: List<String>): Int {
        var maxHold = 0
        val sbLen = sb.length
        for (tok in tokens) {
            val maxCheck = minOf(tok.length - 1, sbLen)
            for (len in maxCheck downTo 1) {
                if (endsWithIgnoreCase(sb, tok.substring(0, len))) {
                    if (len > maxHold) maxHold = len
                    break
                }
            }
        }
        return maxHold
    }

    private fun endsWithIgnoreCase(sb: CharSequence, prefix: String): Boolean {
        val offset = sb.length - prefix.length
        if (offset < 0) return false
        for (i in prefix.indices) {
            if (!sb[offset + i].equals(prefix[i], ignoreCase = true)) return false
        }
        return true
    }

    companion object {
        private val OPEN_THINK_TAGS = listOf(
            "<think>",
            "<thought>",
            "<reasoning>",
            "<|think|>",
            "<analysis>"
        )
        private val CLOSE_THINK_TAGS = listOf(
            "</think>",
            "</thought>",
            "</reasoning>",
            "<|/think|>",
            "</analysis>"
        )
        private val MATCHING_CLOSE = mapOf(
            "<think>" to "</think>",
            "<thought>" to "</thought>",
            "<reasoning>" to "</reasoning>",
            "<|think|>" to "<|/think|>",
            "<analysis>" to "</analysis>"
        )
        private val CONTROL_TOKENS = listOf(
            "<|im_end|>",
            "<|im_start|>",
            "<|endoftext|>",
            "<|eot_id|>",
            "<｜end▁of▁sentence｜>",
            "<|end|>",
            "/no_think",
            "/think"
        )
        private val ALL_PREFIX_CANDIDATES = OPEN_THINK_TAGS + CLOSE_THINK_TAGS + CONTROL_TOKENS

        /**
         * Stateless sanitizer for persisted history, TTS, and message display.
         */
        fun stripThinkingBlocks(raw: String): String {
            if (raw.isEmpty()) return ""
            val filter = StreamingThinkingFilter(stripThinking = true)
            val cleaned = filter.feed(raw) + filter.flush()
            return cleaned
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
        }

        /**
         * Returns true if text looks like it contains reasoning markup or control tags.
         */
        fun containsThinkingOrControlTags(text: String): Boolean {
            if (text.isBlank()) return false
            val l = text.lowercase()
            return OPEN_THINK_TAGS.any { l.contains(it) } ||
                CLOSE_THINK_TAGS.any { l.contains(it) } ||
                CONTROL_TOKENS.any { text.contains(it) }
        }
    }
}
