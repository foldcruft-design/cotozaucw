package com.koto.companion.overlay

import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotState
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Coordinates natural pose selection and uniform motion values for the desktop pet.
 * Zero artificial facial overlays — strictly selects exact reference sprites and organic motion.
 */
class AnimationController {

    var currentState: MascotState = MascotState.IDLE_BREATHING
        private set

    var facingLeft: Boolean = false
        private set

    private var elapsedSec: Float = 0f
    private var stateLockUntilSec: Float = 0f
    private var nextIdleLookSec: Float = 4.0f
    private var idlePose: MascotPose = MascotPose.FRONT

    fun setState(state: MascotState, durationSec: Float? = null) {
        currentState = state
        stateLockUntilSec = if (durationSec != null) elapsedSec + durationSec else Float.MAX_VALUE
        if (durationSec == null && state == MascotState.IDLE_BREATHING) {
            stateLockUntilSec = 0f
        }
    }

    fun setFacing(left: Boolean) {
        facingLeft = left
    }

    fun tick(dtSec: Float, batterySaver: Boolean): FrameTransform {
        elapsedSec += dtSec
        if (stateLockUntilSec in 0.01f..elapsedSec) {
            currentState = MascotState.IDLE_BREATHING
            stateLockUntilSec = 0f
        }

        // Gentle autonomous look-around when sitting quietly
        if (!batterySaver && currentState == MascotState.IDLE_BREATHING && elapsedSec >= nextIdleLookSec) {
            idlePose = when (Random.nextInt(4)) {
                0 -> MascotPose.THREE_QUARTER_RIGHT
                1 -> MascotPose.THREE_QUARTER_LEFT
                else -> MascotPose.FRONT
            }
            nextIdleLookSec = elapsedSec + Random.nextFloat() * 3.5f + 3.0f
        }

        val phase = elapsedSec * (if (batterySaver) 1.2f else 1.75f)
        val pose = when (currentState) {
            MascotState.WALK -> if (facingLeft) MascotPose.SIDE_LEFT else MascotPose.SIDE_RIGHT
            MascotState.SLEEP -> MascotPose.SIDE_RIGHT
            MascotState.THINKING, MascotState.EAR_WIGGLE -> MascotPose.THREE_QUARTER_RIGHT
            MascotState.CONFUSED -> MascotPose.THREE_QUARTER_LEFT
            MascotState.SAD -> MascotPose.SIDE_LEFT
            MascotState.CURIOUS -> if (facingLeft) MascotPose.THREE_QUARTER_LEFT else MascotPose.THREE_QUARTER_RIGHT
            MascotState.IDLE_BREATHING -> idlePose
            else -> MascotPose.FRONT
        }

        // Uniform scaleX == scaleY to avoid stretching or distorting Koto's artwork
        val breathScale = 1f + sin(phase) * (if (currentState == MascotState.SLEEP) 0.010f else 0.014f)
        val stateScale = when (currentState) {
            MascotState.JOY -> 1.03f
            MascotState.SURPRISE, MascotState.TAP_REACT -> 1.045f
            MascotState.SLEEP -> 0.96f
            MascotState.SAD -> 0.97f
            else -> 1f
        }
        val rotationDeg = when (currentState) {
            MascotState.HEAD_TILT -> 4.0f
            MascotState.THINKING -> 2.6f + sin(phase * 1.4f) * 1.8f
            MascotState.EAR_WIGGLE -> sin(phase * 2.2f) * 2.5f
            MascotState.PURR -> sin(phase * 4.2f) * 1.6f
            MascotState.CONFUSED -> -4.2f
            else -> 0f
        }
        val offsetYPx = when (currentState) {
            MascotState.JOY -> -abs(sin(phase * 3.0f)) * 12f
            MascotState.WALK -> -abs(sin(phase * 2.5f)) * 6f
            MascotState.SURPRISE, MascotState.TAP_REACT -> -8f
            MascotState.STRETCH -> -5f
            else -> sin(phase) * -1.4f
        }
        val alphaMultiplier = if (currentState == MascotState.SLEEP) 0.88f else 1.0f

        return FrameTransform(
            pose = pose,
            uniformScale = breathScale * stateScale,
            rotationDeg = rotationDeg,
            offsetYPx = offsetYPx,
            alphaMultiplier = alphaMultiplier
        )
    }

    data class FrameTransform(
        val pose: MascotPose,
        val uniformScale: Float,
        val rotationDeg: Float,
        val offsetYPx: Float,
        val alphaMultiplier: Float
    )
}
