package com.koto.companion.overlay

import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.WalkFrequency
import kotlin.math.abs
import kotlin.math.sign
import kotlin.random.Random

/**
 * Autonomous screen-pet locomotion controller.
 * Walks Koto gently across the Android home screen, pauses to sit or rest,
 * and stays safely within screen bounds.
 */
class MovementController(
    private val animationController: AnimationController
) {
    private enum class Behavior { SIT, WALK, SLEEP }

    private var behavior = Behavior.SIT
    private var nextDecisionAtMs = System.currentTimeMillis() + 6_000L
    private var targetX = 0
    private var targetY = 0
    private var currentX = 24f
    private var currentY = 300f
    private var lastTouchAtMs = System.currentTimeMillis()

    var paused: Boolean = false

    fun setPosition(x: Int, y: Int) {
        currentX = x.toFloat()
        currentY = y.toFloat()
    }

    fun onUserInteracted() {
        lastTouchAtMs = System.currentTimeMillis()
        if (behavior == Behavior.SLEEP || animationController.currentState == MascotState.SLEEP) {
            behavior = Behavior.SIT
            animationController.setState(MascotState.WAKE, 1.2f)
        }
        nextDecisionAtMs = lastTouchAtMs + 8_000L
    }

    fun nudgeToNearestEdge(screenW: Int, mascotSize: Int): Pair<Int, Int> {
        val destX = if (currentX + mascotSize / 2f < screenW / 2f) 16 else (screenW - mascotSize - 16).coerceAtLeast(16)
        currentX = destX.toFloat()
        targetX = destX
        behavior = Behavior.SIT
        nextDecisionAtMs = System.currentTimeMillis() + 9_000L
        return destX to currentY.toInt()
    }

    /**
     * Advances autonomous movement and returns new (x, y) if changed.
     */
    fun step(
        dtSec: Float,
        screenW: Int,
        screenH: Int,
        mascotSize: Int,
        autonomousWalk: Boolean,
        sleepWhenIdle: Boolean,
        speedPxPerSec: Float = 54f,
        walkFrequency: WalkFrequency = WalkFrequency.NORMAL
    ): Pair<Int, Int>? {
        if (paused || !autonomousWalk || walkFrequency == WalkFrequency.OFF) return null

        val now = System.currentTimeMillis()
        val maxX = (screenW - mascotSize - 16).coerceAtLeast(16)
        val minY = (screenH * 0.14f).toInt()
        val maxY = (screenH - mascotSize - (screenH * 0.12f).toInt()).coerceAtLeast(minY + 16)

        if (sleepWhenIdle && now - lastTouchAtMs > 65_000L && behavior != Behavior.SLEEP) {
            behavior = Behavior.SLEEP
            animationController.setState(MascotState.SLEEP)
            nextDecisionAtMs = now + 24_000L
            return null
        }

        if (now >= nextDecisionAtMs && animationController.currentState !in listOf(
                MascotState.THINKING,
                MascotState.PURR,
                MascotState.JOY
            )
        ) {
            when (Random.nextInt(10)) {
                in 0..4 -> {
                    behavior = Behavior.WALK
                    targetX = Random.nextInt(16, maxX + 1)
                    targetY = Random.nextInt(minY, maxY + 1)
                    animationController.setFacing(targetX < currentX)
                    animationController.setState(MascotState.WALK)
                    nextDecisionAtMs = now + 12_000L
                }
                in 5..8 -> {
                    behavior = Behavior.SIT
                    animationController.setState(MascotState.IDLE_BREATHING)
                    nextDecisionAtMs = now + Random.nextLong(walkFrequency.minPauseMs, walkFrequency.maxPauseMs)
                }
                else -> {
                    if (sleepWhenIdle) {
                        behavior = Behavior.SLEEP
                        animationController.setState(MascotState.SLEEP)
                        nextDecisionAtMs = now + Random.nextLong(10_000L, 16_000L)
                    } else {
                        behavior = Behavior.SIT
                        animationController.setState(MascotState.STRETCH, 2.0f)
                        nextDecisionAtMs = now + walkFrequency.minPauseMs
                    }
                }
            }
        }

        if (behavior != Behavior.WALK) return null

        val dx = targetX - currentX
        val dy = targetY - currentY
        val dist = kotlin.math.hypot(dx, dy)
        if (dist < 6f) {
            currentX = targetX.toFloat()
            currentY = targetY.toFloat()
            behavior = Behavior.SIT
            animationController.setState(MascotState.IDLE_BREATHING)
            nextDecisionAtMs = now + Random.nextLong(walkFrequency.minPauseMs, walkFrequency.maxPauseMs)
            return currentX.toInt() to currentY.toInt()
        }

        val move = (speedPxPerSec * dtSec).coerceAtMost(dist)
        currentX += (dx / dist) * move
        currentY += (dy / dist) * move
        currentX = currentX.coerceIn(16f, maxX.toFloat())
        currentY = currentY.coerceIn(minY.toFloat(), maxY.toFloat())
        if (abs(dx) > 4f) {
            animationController.setFacing(sign(dx) < 0f)
        }
        return currentX.toInt() to currentY.toInt()
    }
}
