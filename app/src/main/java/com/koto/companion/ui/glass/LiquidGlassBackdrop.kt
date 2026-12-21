package com.koto.companion.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.koto.companion.data.localai.ThermalLevel

/**
 * Shared in-app optical backdrop source backed by a single Compose [GraphicsLayer].
 *
 * Floating Liquid Glass controls (navigation dock, top bars, input capsule, buttons,
 * sheets, menus) sample and refract the LIVE scrolling app content behind them from
 * this shared layer — strictly within the app's own rendering pipeline.
 *
 * Zero MediaProjection. Zero Bitmap.createBitmap() per frame or per LLM token.
 */
@Stable
class LiquidGlassBackdropState internal constructor(
    val sourceLayer: GraphicsLayer
) {
    /** Root-space origin of the recorded backdrop layer. */
    var sourceOriginInRoot by mutableStateOf(Offset.Zero)
        internal set

    /** True once at least one valid frame has been recorded into [sourceLayer]. */
    var hasRecordedFrame by mutableStateOf(false)
        internal set

    /** Measured height (in dp) of the floating bottom navigation dock. */
    var measuredDockHeightDp by mutableFloatStateOf(0f)

    /** Resolved adaptive optical quality tier for this frame/context. */
    var quality by mutableStateOf(LiquidGlassQuality.HIGH)

    /** True when the app is actively streaming tokens from a local LLM. */
    var isStreamingLocalLlm by mutableStateOf(false)

    /** Current thermal state reported by DeviceProfiler. */
    var thermalLevel by mutableStateOf(ThermalLevel.NORMAL)

    /** Flag guarding against recursive drawLayer calls. */
    internal var isRecording: Boolean = false
}

val LocalLiquidGlassBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }

/** True inside backdropContent; guards against recursive GraphicsLayer self-sampling. */
val LocalInsideBackdropSource = compositionLocalOf { false }

/** Real measured floating bottom dock height in dp (fallback 0f when dock hidden/unmeasured). */
val LocalMeasuredDockHeightDp = compositionLocalOf { 0f }

@Composable
fun rememberLiquidGlassBackdropState(
    quality: LiquidGlassQuality = LiquidGlassQuality.HIGH,
    thermalLevel: ThermalLevel = ThermalLevel.NORMAL,
    isStreamingLocalLlm: Boolean = false
): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    val state = remember(layer) { LiquidGlassBackdropState(layer) }
    state.quality = quality
    state.thermalLevel = thermalLevel
    state.isStreamingLocalLlm = isStreamingLocalLlm
    return state
}

/**
 * Wraps the app root into two cleanly ordered layers:
 * 1. [backdropContent] — recorded into the shared [GraphicsLayer] AND drawn normally.
 * 2. [overlayContent] — floating optical glass chrome sampling [backdropContent]
 *    for true edge refraction, blur, dispersion, and sharp foreground content.
 */
@Composable
fun LiquidGlassBackdropProvider(
    backdropState: LiquidGlassBackdropState,
    modifier: Modifier = Modifier,
    backdropContent: @Composable BoxScope.() -> Unit,
    overlayContent: @Composable BoxScope.() -> Unit
) {
    CompositionLocalProvider(LocalLiquidGlassBackdrop provides backdropState) {
        Box(modifier = modifier.fillMaxSize()) {
            // Layer 1: App background & scrollable content recorded into shared GraphicsLayer
            CompositionLocalProvider(LocalInsideBackdropSource provides true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coords ->
                            backdropState.sourceOriginInRoot = coords.positionInRoot()
                            val valid = coords.size.width > 0 && coords.size.height > 0
                            if (backdropState.hasRecordedFrame != valid && backdropState.quality.allowBackdropSampling) {
                                backdropState.hasRecordedFrame = valid
                            }
                        }
                        .drawWithContent {
                            if (backdropState.quality.allowBackdropSampling) {
                                backdropState.isRecording = true
                                try {
                                    backdropState.sourceLayer.record {
                                        this@drawWithContent.drawContent()
                                    }
                                } finally {
                                    backdropState.isRecording = false
                                }
                                drawLayer(backdropState.sourceLayer)
                            } else {
                                drawContent()
                            }
                        },
                    content = backdropContent
                )
            }

            // Layer 2: Floating glass chrome & foreground overlays (never recorded recursively!)
            CompositionLocalProvider(LocalInsideBackdropSource provides false) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    content = overlayContent
                )
            }
        }
    }
}
