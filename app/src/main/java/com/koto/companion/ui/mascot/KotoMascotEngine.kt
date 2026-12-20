package com.koto.companion.ui.mascot

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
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
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Natural sprite-only Koto mascot renderer.
 * NEVER draws primitive eyes, mouths, or geometric shapes over Koto's face.
 * Preserves exact original proportions (uniform scaleX == scaleY) and uses
 * coordinated turnaround sprites with gentle organic motion around the paw pivot.
 */
@Composable
fun KotoMascotView(
    state: MascotState,
    isSpeaking: Boolean = false,
    agentProgress: Float? = null,
    batterySaver: Boolean = false,
    size: Dp = 240.dp,
    modifier: Modifier = Modifier,
    onTap: () -> Unit = {},
    onPet: () -> Unit = {},
    onLongPress: () -> Unit = {},
    onGazeChange: (dx: Float, dy: Float) -> Unit = { _, _ -> }
) {
    val infinite = rememberInfiniteTransition(label = "koto_organic")
    val breathPeriod = if (batterySaver) 5200 else 3600
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = breathPeriod, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "organic_phase"
    )
    val hop by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 560, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gentle_hop"
    )

    var idlePose by remember { mutableStateOf(MascotPose.FRONT) }
    var gazeX by remember { mutableFloatStateOf(0f) }
    var walkingLeft by remember { mutableStateOf(false) }

    // Natural autonomous look-around between exact original reference poses
    LaunchedEffect(state, batterySaver) {
        if (batterySaver) {
            idlePose = MascotPose.FRONT
            return@LaunchedEffect
        }
        while (true) {
            when (state) {
                MascotState.IDLE_BREATHING, MascotState.BLINK -> {
                    idlePose = MascotPose.FRONT
                    delay(Random.nextLong(3800, 6800))
                    idlePose = if (Random.nextBoolean()) MascotPose.THREE_QUARTER_RIGHT else MascotPose.THREE_QUARTER_LEFT
                    delay(Random.nextLong(1900, 3200))
                }
                MascotState.WALK -> {
                    delay(1800)
                    walkingLeft = !walkingLeft
                }
                else -> {
                    idlePose = MascotPose.FRONT
                    delay(900)
                }
            }
        }
    }

    val pose = when (state) {
        MascotState.WALK -> if (walkingLeft) MascotPose.SIDE_LEFT else MascotPose.SIDE_RIGHT
        MascotState.SLEEP -> MascotPose.SIDE_RIGHT
        MascotState.THINKING -> MascotPose.THREE_QUARTER_RIGHT
        MascotState.CURIOUS -> if (gazeX < -0.2f) MascotPose.THREE_QUARTER_LEFT else MascotPose.THREE_QUARTER_RIGHT
        MascotState.CONFUSED -> MascotPose.THREE_QUARTER_LEFT
        MascotState.SAD -> MascotPose.SIDE_LEFT
        MascotState.EAR_WIGGLE -> MascotPose.THREE_QUARTER_RIGHT
        MascotState.GAZE_TRACK -> when {
            gazeX > 0.30f -> MascotPose.THREE_QUARTER_RIGHT
            gazeX < -0.30f -> MascotPose.THREE_QUARTER_LEFT
            else -> MascotPose.FRONT
        }
        else -> idlePose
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

    // Strictly uniform proportional scaling — zero distortion!
    val uniformBreathScale = 1f + sin(phase) * (if (state == MascotState.SLEEP) 0.012f else 0.016f)
    val stateUniformScale by animateFloatAsState(
        targetValue = when (state) {
            MascotState.JOY -> 1.03f
            MascotState.SURPRISE, MascotState.TAP_REACT -> 1.04f
            MascotState.SLEEP -> 0.96f
            MascotState.SAD -> 0.97f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f),
        label = "state_uniform_scale"
    )
    val targetRotation = when (state) {
        MascotState.HEAD_TILT -> 4.2f + sin(phase) * 1.4f
        MascotState.THINKING -> 2.8f + sin(phase * 1.6f) * 1.8f
        MascotState.EAR_WIGGLE -> sin(phase * 2.4f) * 2.6f
        MascotState.CONFUSED -> -4.5f + sin(phase) * 1.2f
        MascotState.PURR -> sin(phase * 4.5f) * 1.6f
        MascotState.GAZE_TRACK -> gazeX * 4.5f
        MascotState.STRETCH -> sin(phase) * 2.2f
        else -> 0f
    }
    val rotationZ by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 220f),
        label = "rotation_smooth"
    )
    val translateY = when {
        isSpeaking -> -hop * 6f
        state == MascotState.JOY -> -hop * 14f
        state == MascotState.SURPRISE || state == MascotState.TAP_REACT -> -9f
        state == MascotState.WALK -> -abs(sin(phase * 2.2f)) * 7f
        state == MascotState.STRETCH -> -5f
        else -> sin(phase) * -1.8f
    }

    Box(
        modifier = modifier
            .size(size)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val nx = ((change.position.x / size.toPx()) - 0.5f) * 2f
                        gazeX = nx.coerceIn(-1f, 1f)
                        onGazeChange(gazeX, 0f)
                        if (abs(dragAmount.x) + abs(dragAmount.y) > 3f) {
                            onPet()
                        }
                    },
                    onDragEnd = { gazeX = 0f }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Ambient radial daylight & paw contact shadow (strictly behind/below Koto)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (state == MascotState.PURR || state == MascotState.JOY) Color(0x2899A87E)
                        else Color(0x149CA6B4),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.62f),
                    radius = w * 0.46f
                )
            )
            // Soft ground shadow directly beneath paws
            val shadowW = w * 0.58f
            val shadowH = h * 0.055f
            drawOval(
                color = Color(0x26000000),
                topLeft = Offset((w - shadowW) / 2f, h * 0.91f),
                size = Size(shadowW, shadowH)
            )
            // Optional delicate progress halo around character when Agent is executing
            if (agentProgress != null && agentProgress > 0f) {
                val pad = w * 0.04f
                drawArc(
                    color = Color(0x308A9874),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = Size(w - pad * 2, h - pad * 2),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = Color(0xCC7B8862),
                    startAngle = -90f,
                    sweepAngle = (agentProgress.coerceIn(0f, 1f)) * 360f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = Size(w - pad * 2, h - pad * 2),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = uniformBreathScale * stateUniformScale
                    scaleX = s
                    scaleY = s
                    this.rotationZ = rotationZ
                    translationY = translateY
                    transformOrigin = TransformOrigin(0.5f, 0.92f)
                }
        ) {
            Crossfade(
                targetState = drawableRes,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                label = "koto_sprite_crossfade"
            ) { res ->
                Image(
                    painter = painterResource(id = res),
                    contentDescription = "Koto",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
