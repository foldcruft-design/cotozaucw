package com.koto.companion.ui.mascot

import android.graphics.Bitmap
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koto.companion.domain.model.CustomSkinRecord
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotSkinSettings
import com.koto.companion.domain.model.MascotState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Natural sprite-only Koto mascot renderer with full multi-skin support.
 * - NEVER draws primitive eyes, mouths, or geometric shapes over Koto's face.
 * - Loads ONLY the active skin's drawable (or custom PNG/WebP/ZIP bitmap) into memory.
 * - Gracefully mirrors single-angle skins horizontally when facing/walking left.
 * - Preserves exact original proportions (uniform |scaleX| == scaleY).
 */
@Composable
fun KotoMascotView(
    state: MascotState,
    skinId: String = MascotSkinSettings.DEFAULT_SKIN_ID,
    customSkins: List<CustomSkinRecord> = emptyList(),
    forcedPose: MascotPose? = null,
    animationsEnabled: Boolean = true,
    isSpeaking: Boolean = false,
    agentProgress: Float? = null,
    batterySaver: Boolean = false,
    glowTint: Color? = null,
    size: Dp = 240.dp,
    modifier: Modifier = Modifier,
    onTap: () -> Unit = {},
    onPet: () -> Unit = {},
    onLongPress: () -> Unit = {},
    onGazeChange: (dx: Float, dy: Float) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val skinSpec = remember(skinId, customSkins) {
        MascotSkinCatalog.findById(skinId, customSkins)
    }

    val motionOn = animationsEnabled && !batterySaver
    val phase: Float
    val hop: Float
    if (animationsEnabled) {
        val infinite = rememberInfiniteTransition(label = "koto_organic")
        val breathPeriod = if (batterySaver) 5200 else 3600
        val animatedPhase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = breathPeriod, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "organic_phase"
        )
        val animatedHop by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 560, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "gentle_hop"
        )
        phase = animatedPhase
        hop = animatedHop
    } else {
        phase = 0f
        hop = 0f
    }

    var idlePose by remember(skinSpec.id) { mutableStateOf(MascotPose.FRONT) }
    var gazeX by remember { mutableFloatStateOf(0f) }
    var walkingLeft by remember { mutableStateOf(false) }

    // Natural autonomous look-around only when animations are enabled and pose isn't manually forced
    LaunchedEffect(state, motionOn, forcedPose, skinSpec.id) {
        if (!motionOn || forcedPose != null) {
            idlePose = MascotPose.FRONT
            return@LaunchedEffect
        }
        while (true) {
            when (state) {
                MascotState.IDLE_BREATHING, MascotState.BLINK -> {
                    idlePose = MascotPose.FRONT
                    delay(Random.nextLong(3800, 6800))
                    if (skinSpec.isMultiAngle) {
                        idlePose = if (Random.nextBoolean()) MascotPose.THREE_QUARTER_RIGHT else MascotPose.THREE_QUARTER_LEFT
                        delay(Random.nextLong(1900, 3200))
                    } else {
                        delay(2600)
                    }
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

    val pose = forcedPose ?: when (state) {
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

    val resolvedBuiltIn = remember(skinSpec.id, pose) {
        MascotSkinCatalog.resolveBuiltInDrawable(skinSpec.id, pose)
    }

    // Load ONLY active custom skin bitmap (disposed automatically when skin or pose changes!)
    var customBitmap by remember(skinSpec.id, skinSpec.customDirName, pose) { mutableStateOf<Bitmap?>(null) }
    DisposableEffect(skinSpec.id, skinSpec.customDirName, pose) {
        val loaded = if (!skinSpec.isBuiltIn && skinSpec.customDirName != null) {
            CustomSkinManager.loadPoseBitmap(context, skinSpec.customDirName, pose)
        } else {
            null
        }
        customBitmap = loaded
        onDispose {
            if (loaded != null && !loaded.isRecycled) {
                loaded.recycle()
            }
            if (customBitmap === loaded) customBitmap = null
        }
    }

    val mirrorX = if (skinSpec.isBuiltIn) {
        resolvedBuiltIn.mirrorX
    } else {
        (pose == MascotPose.SIDE_LEFT || pose == MascotPose.THREE_QUARTER_LEFT) && pose !in skinSpec.supportedPoses
    }

    // Strictly uniform proportional scaling — zero distortion!
    val uniformBreathScale = if (!animationsEnabled) 1f else {
        1f + sin(phase) * (if (state == MascotState.SLEEP) 0.012f else 0.016f)
    }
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
    val targetRotation = if (!animationsEnabled) 0f else when (state) {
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
    val translateY = if (!animationsEnabled) 0f else when {
        isSpeaking -> -hop * 6f
        state == MascotState.JOY -> -hop * 14f
        state == MascotState.SURPRISE || state == MascotState.TAP_REACT -> -9f
        state == MascotState.WALK -> -abs(sin(phase * 2.2f)) * 7f
        state == MascotState.STRETCH -> -5f
        else -> sin(phase) * -1.8f
    }

    val effectiveGlow = glowTint ?: Color(skinSpec.glowArgb.toInt())
    val accentRing = Color(skinSpec.accentArgb.toInt())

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
        // Ambient radial glow & soft paw contact shadow (strictly behind/below Koto)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (state == MascotState.PURR || state == MascotState.JOY) effectiveGlow.copy(alpha = 0.34f)
                        else effectiveGlow.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.62f),
                    radius = w * 0.46f
                )
            )
            val shadowW = w * 0.56f
            val shadowH = h * 0.052f
            drawOval(
                color = Color(0x2E000000),
                topLeft = Offset((w - shadowW) / 2f, h * 0.905f),
                size = Size(shadowW, shadowH)
            )
            if (agentProgress != null && agentProgress > 0f) {
                val pad = w * 0.04f
                drawArc(
                    color = accentRing.copy(alpha = 0.24f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = Size(w - pad * 2, h - pad * 2),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = accentRing.copy(alpha = 0.85f),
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
                    scaleX = if (mirrorX) -s else s
                    scaleY = s
                    this.rotationZ = if (mirrorX) -rotationZ else rotationZ
                    translationY = translateY
                    transformOrigin = TransformOrigin(0.5f, 0.92f)
                }
        ) {
            val activeCustom = customBitmap
            if (!skinSpec.isBuiltIn && activeCustom != null && !activeCustom.isRecycled) {
                Image(
                    bitmap = activeCustom.asImageBitmap(),
                    contentDescription = skinSpec.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Crossfade(
                    targetState = resolvedBuiltIn.resId,
                    animationSpec = tween(durationMillis = if (animationsEnabled) 260 else 0, easing = FastOutSlowInEasing),
                    label = "koto_sprite_crossfade"
                ) { res ->
                    Image(
                        painter = painterResource(id = res),
                        contentDescription = skinSpec.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
