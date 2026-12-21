package com.koto.companion.ui.glass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Tracks touch/drag coordinates inside a Liquid Glass surface so specular highlights
 * and caustic reflections shift dynamically under the user's finger without running
 * any idle background animations.
 */
@Stable
class LiquidGlassInteractionState {
    /** Normalized [0..1] touch position inside the surface bounds. */
    var touchNormalized by mutableStateOf(Offset(0.32f, 0.18f))
        internal set

    /** True while the user is pressing or dragging on the surface. */
    var isPressed by mutableStateOf(false)
        internal set

    /** Normalized drag offset [-1..1] for subtle optical tilt/parallax. */
    var dragDeltaNormalized by mutableStateOf(Offset.Zero)
        internal set

    internal fun updateTouch(pos: Offset, width: Float, height: Float, down: Boolean) {
        val nw = width.coerceAtLeast(1f)
        val nh = height.coerceAtLeast(1f)
        val nx = (pos.x / nw).coerceIn(0f, 1f)
        val ny = (pos.y / nh).coerceIn(0f, 1f)
        touchNormalized = Offset(nx, ny)
        dragDeltaNormalized = Offset((nx - 0.5f) * 2f, (ny - 0.5f) * 2f)
        isPressed = down
    }

    internal fun release() {
        isPressed = false
        dragDeltaNormalized = Offset.Zero
    }
}

@Composable
fun rememberLiquidGlassInteractionState(): LiquidGlassInteractionState =
    remember { LiquidGlassInteractionState() }

/**
 * Non-consuming pointer observer that updates [state] during press and drag gestures
 * so underlying clickables, scrolling, and text inputs continue to work seamlessly.
 */
fun Modifier.liquidGlassTouchSpecular(
    state: LiquidGlassInteractionState,
    enabled: Boolean = true
): Modifier = if (!enabled) this else this.pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        state.updateTouch(down.position, size.width.toFloat(), size.height.toFloat(), down = true)
        do {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
            if (pointer != null && pointer.pressed) {
                state.updateTouch(pointer.position, size.width.toFloat(), size.height.toFloat(), down = true)
            }
        } while (event.changes.any { it.pressed })
        state.release()
    }
}

/**
 * Animated touch reflection intensity [0..1] settling cleanly to 0 when idle.
 */
@Composable
fun rememberAnimatedSpecularStrength(
    state: LiquidGlassInteractionState,
    animationsEnabled: Boolean
): Float {
    val target = if (state.isPressed) 1f else 0f
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = if (animationsEnabled) {
            spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.78f)
        } else {
            spring(stiffness = Spring.StiffnessHigh)
        },
        label = "glassSpecularStrength"
    )
    return animated
}
