package com.koto.companion.ui.mascot

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koto.companion.R
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Interactive Koto mascot renderer preserving 100% of the original reference artwork.
 * Uses extracted transparent turnaround poses + fur-matched procedural eyelid blink/sleep
 * + spring-physics motion layers synced to voice output and touch gestures.
 */
@Composable
fun KotoMascotView(
    state: MascotState,
    isSpeaking: Boolean = false,
    batterySaver: Boolean = false,
    size: Dp = 240.dp,
    modifier: Modifier = Modifier,
    onTap: () -> Unit = {},
    onPet: () -> Unit = {},
    onGazeChange: (dx: Float, dy: Float) -> Unit = { _, _ -> }
) {
    val infinite = rememberInfiniteTransition(label = "koto_life")
    val breathPeriod = if (batterySaver) 4800 else 3200
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = breathPeriod, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "breath_phase"
    )
    val bounce by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "joy_bounce"
    )

    var blinkClosed by remember { mutableStateOf(false) }
    var gazeX by remember { mutableFloatStateOf(0f) }
    var gazeY by remember { mutableFloatStateOf(0f) }
    var petRipple by remember { mutableFloatStateOf(0f) }

    // Natural randomized blinking loop
    LaunchedEffect(state, batterySaver) {
        while (true) {
            if (state == MascotState.SLEEP || state == MascotState.PURR) {
                blinkClosed = true
                delay(1000)
            } else if (state == MascotState.BLINK) {
                blinkClosed = true
                delay(180)
                blinkClosed = false
                delay(320)
            } else {
                blinkClosed = false
                delay(Random.nextLong(2400, 5600))
                if (!batterySaver) {
                    blinkClosed = true
                    delay(140)
                    blinkClosed = false
                }
            }
        }
    }

    // Decay pet ripple
    LaunchedEffect(petRipple) {
        if (petRipple > 0f) {
            delay(450)
            petRipple = 0f
        }
    }

    val pose = remember(state, gazeX) {
        when (state) {
            MascotState.WALK -> if (sin(phase * 1.5f) >= 0f) MascotPose.SIDE_RIGHT else MascotPose.SIDE_LEFT
            MascotState.CURIOUS -> if (gazeX < -0.15f) MascotPose.THREE_QUARTER_LEFT else MascotPose.THREE_QUARTER_RIGHT
            MascotState.THINKING -> MascotPose.THREE_QUARTER_RIGHT
            MascotState.CONFUSED -> MascotPose.THREE_QUARTER_LEFT
            MascotState.SAD -> MascotPose.SIDE_RIGHT
            MascotState.GAZE_TRACK -> when {
                gazeX > 0.35f -> MascotPose.THREE_QUARTER_RIGHT
                gazeX < -0.35f -> MascotPose.THREE_QUARTER_LEFT
                else -> MascotPose.FRONT
            }
            else -> MascotPose.FRONT
        }
    }

    val drawableRes = when (pose) {
        MascotPose.FRONT -> R.drawable.koto_front
        MascotPose.THREE_QUARTER_RIGHT -> R.drawable.koto_three_quarter
        MascotPose.THREE_QUARTER_LEFT -> R.drawable.koto_three_quarter_left
        MascotPose.SIDE_RIGHT -> R.drawable.koto_side_right
        MascotPose.SIDE_LEFT -> R.drawable.koto_side_left
        MascotPose.BACK -> R.drawable.koto_back
        MascotPose.BACK_THREE_QUARTER -> R.drawable.koto_back_three_quarter
    }

    val breathScaleY = 1f + sin(phase) * (if (state == MascotState.SLEEP) 0.018f else 0.025f)
    val breathScaleX = 1f - sin(phase) * 0.014f
    val stateRotation = when (state) {
        MascotState.HEAD_TILT -> 7f + sin(phase) * 2.5f
        MascotState.CURIOUS -> 4f + gazeX * 6f
        MascotState.CONFUSED -> -6.5f + sin(phase) * 1.5f
        MascotState.PURR -> sin(phase * 4f) * 2.4f
        MascotState.EAR_WIGGLE -> sin(phase * 3f) * 3.5f
        MascotState.GAZE_TRACK -> gazeX * 8f
        else -> 0f
    }
    val offsetY = when {
        isSpeaking -> -bounce * 10f
        state == MascotState.JOY -> -bounce * 22f
        state == MascotState.SURPRISE -> -18f
        state == MascotState.TAP_REACT -> -14f
        state == MascotState.WAKE -> -8f
        state == MascotState.STRETCH -> -10f
        state == MascotState.WALK -> -kotlin.math.abs(sin(phase * 3f)) * 12f
        else -> 0f
    }
    val extraScaleY = when (state) {
        MascotState.STRETCH -> 1.07f
        MascotState.YAWN -> 1.04f
        MascotState.SURPRISE -> 1.06f
        MascotState.SAD -> 0.96f
        MascotState.SLEEP -> 0.94f
        else -> 1f
    }
    val extraScaleX = when (state) {
        MascotState.STRETCH -> 0.94f
        MascotState.SLEEP -> 1.04f
        MascotState.PURR -> 1.02f
        else -> 1f
    }

    Box(
        modifier = modifier
            .size(size)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap() })
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val nx = ((change.position.x / size.toPx()) - 0.5f) * 2f
                        val ny = ((change.position.y / size.toPx()) - 0.5f) * 2f
                        gazeX = nx.coerceIn(-1f, 1f)
                        gazeY = ny.coerceIn(-1f, 1f)
                        onGazeChange(gazeX, gazeY)
                        if (kotlin.math.abs(dragAmount.x) + kotlin.math.abs(dragAmount.y) > 4f) {
                            petRipple = 1f
                            onPet()
                        }
                    },
                    onDragEnd = {
                        gazeX = 0f
                        gazeY = 0f
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Soft ground contact shadow matching Koto's exact silhouette
        Canvas(modifier = Modifier.fillMaxSize()) {
            val shadowW = this.size.width * 0.62f
            val shadowH = this.size.height * 0.06f
            drawOval(
                color = Color(0x28000000),
                topLeft = Offset((this.size.width - shadowW) / 2f, this.size.height * 0.93f),
                size = Size(shadowW, shadowH)
            )
            if (petRipple > 0f || state == MascotState.PURR) {
                drawCircle(
                    color = Color(0x229BA68A),
                    radius = this.size.minDimension * 0.44f,
                    style = Stroke(width = 3f)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = breathScaleX * extraScaleX
                    scaleY = breathScaleY * extraScaleY
                    rotationZ = stateRotation
                    translationY = offsetY
                    translationX = gazeX * 6f
                }
        ) {
            Crossfade(
                targetState = drawableRes,
                animationSpec = tween(durationMillis = 180),
                label = "koto_pose_crossfade"
            ) { res ->
                Image(
                    painter = painterResource(id = res),
                    contentDescription = "Koto — ${state.label}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Fur-matched eyelid & subtle speaking lip overlay aligned to koto_front (512x512 coordinates)
            if (pose == MascotPose.FRONT) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    if (blinkClosed || state == MascotState.SLEEP || state == MascotState.PURR) {
                        val lidColorLeft = Color(0xFFB0A9AE)
                        val lidColorRight = Color(0xFFBEB9BC)
                        val lashColor = Color(0xFF28262A)

                        // Left eye center measured from koto_front.png: (204/512, 196/512)
                        val lx = w * 0.398f
                        val ly = h * 0.383f
                        drawRoundRect(
                            color = lidColorLeft,
                            topLeft = Offset(lx - w * 0.058f, ly - h * 0.050f),
                            size = Size(w * 0.116f, h * 0.098f),
                            cornerRadius = CornerRadius(w * 0.045f, w * 0.045f)
                        )
                        val leftCurve = Path().apply {
                            moveTo(lx - w * 0.045f, ly + if (state == MascotState.PURR) 2f else -2f)
                            quadraticTo(
                                lx,
                                ly + if (state == MascotState.PURR) -h * 0.032f else h * 0.025f,
                                lx + w * 0.045f,
                                ly + if (state == MascotState.PURR) 2f else -2f
                            )
                        }
                        drawPath(leftCurve, lashColor, style = Stroke(width = w * 0.011f, cap = StrokeCap.Round))

                        // Right eye center measured from koto_front.png: (315/512, 189/512)
                        val rx = w * 0.615f
                        val ry = h * 0.369f
                        drawRoundRect(
                            color = lidColorRight,
                            topLeft = Offset(rx - w * 0.056f, ry - h * 0.048f),
                            size = Size(w * 0.112f, h * 0.096f),
                            cornerRadius = CornerRadius(w * 0.045f, w * 0.045f)
                        )
                        val rightCurve = Path().apply {
                            moveTo(rx - w * 0.044f, ry + if (state == MascotState.PURR) 2f else -2f)
                            quadraticTo(
                                rx,
                                ry + if (state == MascotState.PURR) -h * 0.030f else h * 0.024f,
                                rx + w * 0.044f,
                                ry + if (state == MascotState.PURR) 2f else -2f
                            )
                        }
                        drawPath(rightCurve, lashColor, style = Stroke(width = w * 0.011f, cap = StrokeCap.Round))
                    }

                    // Subtle yawn / speaking mouth sync
                    if (isSpeaking || state == MascotState.YAWN) {
                        val mouthOpen = if (state == MascotState.YAWN) 0.038f else (0.010f + bounce * 0.016f)
                        drawOval(
                            color = Color(0xFF453638),
                            topLeft = Offset(w * 0.484f, h * 0.502f),
                            size = Size(w * 0.038f, h * mouthOpen)
                        )
                    }
                }
            }
        }
    }
}
