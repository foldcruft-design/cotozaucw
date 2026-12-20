package com.koto.companion.overlay

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class ProactiveEventKind {
    REMINDER,
    TIMER_DONE,
    AGENT_RESULT,
    SUGGESTION
}

data class ProactiveMessage(
    val id: String,
    val kind: ProactiveEventKind,
    val title: String,
    val body: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Unobtrusive in-app event bus & anti-spam cooldown gate for proactive mascot bubbles.
 */
object ProactiveAssistant {
    private val _events = MutableSharedFlow<ProactiveMessage>(extraBufferCapacity = 16)
    val events: SharedFlow<ProactiveMessage> = _events.asSharedFlow()

    private val lastByKind = mutableMapOf<ProactiveEventKind, Long>()

    fun emit(
        kind: ProactiveEventKind,
        title: String,
        body: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!canEmit(kind, nowMs)) return false
        lastByKind[kind] = nowMs
        _events.tryEmit(
            ProactiveMessage(
                id = "${kind.name}_$nowMs",
                kind = kind,
                title = title.trim(),
                body = body.trim(),
                timestampMs = nowMs
            )
        )
        return true
    }

    fun canEmit(kind: ProactiveEventKind, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = lastByKind[kind] ?: return true
        val cooldownMs = when (kind) {
            ProactiveEventKind.SUGGESTION -> 45 * 60_000L
            ProactiveEventKind.AGENT_RESULT -> 1_500L
            ProactiveEventKind.REMINDER, ProactiveEventKind.TIMER_DONE -> 2_000L
        }
        return (nowMs - last) >= cooldownMs
    }

    fun resetCooldownsForTest() {
        lastByKind.clear()
    }
}
