package com.koto.companion.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.koto.companion.domain.model.CustomSkinRecord
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotSkinSettings
import com.koto.companion.domain.model.MascotState
import com.koto.companion.ui.mascot.CustomSkinManager
import kotlin.math.abs

/**
 * Transparent desktop pet View rendering ONLY the active Koto skin's sprites in memory.
 * - Switching skins recycles previous bitmaps immediately to avoid RAM leaks.
 * - Single-angle skins mirror horizontally cleanly when facing/walking left.
 * - Full gesture support: single tap, petting (purr + light haptic), drag, long-press menu.
 */
@SuppressLint("ViewConstructor")
class MascotRenderer(
    context: Context,
    private val animationController: AnimationController,
    private val onSingleTap: () -> Unit,
    private val onPetted: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onDragStart: () -> Unit,
    private val onDragBy: (dx: Int, dy: Int) -> Unit,
    private val onDragEnd: () -> Unit
) : View(context) {

    private val bitmaps = mutableMapOf<MascotPose, Bitmap>()
    private var loadedSkinKey: String = ""
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val progressBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x368A9874
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }
    private val progressFgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xD87B8862L.toInt()
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }

    private val dstRect = RectF()
    private val arcRect = RectF()
    private val longPressHandler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private var currentTransform = AnimationController.FrameTransform(
        pose = MascotPose.FRONT,
        uniformScale = 1f,
        rotationDeg = 0f,
        offsetYPx = 0f,
        alphaMultiplier = 1f
    )
    var baseOpacity: Float = 1f
    var agentProgress: Float? = null

    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var isDragging = false
    private var longPressTriggered = false
    private var petStrokeAccum = 0f
    private var lastPetHapticMs = 0L

    private val longPressRunnable = Runnable {
        if (!isDragging) {
            longPressTriggered = true
            hapticTick()
            onLongPress()
        }
    }

    init {
        setBackgroundColor(0x00000000)
        setActiveSkin(MascotSkinSettings.DEFAULT_SKIN_ID, emptyList())
    }

    /**
     * Loads ONLY the active skin's bitmaps and immediately recycles any previously loaded skin.
     */
    fun setActiveSkin(skinId: String, customSkins: List<CustomSkinRecord>) {
        val normalizedId = skinId.trim().lowercase().ifEmpty { MascotSkinSettings.DEFAULT_SKIN_ID }
        val skinKey = "$normalizedId:${customSkins.firstOrNull { it.id == normalizedId }?.importedAtMs ?: 0L}"
        if (skinKey == loadedSkinKey && bitmaps.isNotEmpty()) return

        recycleBitmaps()
        loadedSkinKey = skinKey

        val posesToLoad = listOf(
            MascotPose.FRONT,
            MascotPose.THREE_QUARTER_RIGHT,
            MascotPose.THREE_QUARTER_LEFT,
            MascotPose.SIDE_RIGHT,
            MascotPose.SIDE_LEFT,
            MascotPose.BACK,
            MascotPose.BACK_THREE_QUARTER
        )
        // Load distinct poses for the active skin; single-angle skins only decode front + mirrored left
        val front = CustomSkinManager.loadActiveSpriteBitmap(context, normalizedId, MascotPose.FRONT, customSkins, maxDimPx = 384)
        if (front != null) bitmaps[MascotPose.FRONT] = front

        posesToLoad.drop(1).forEach { pose ->
            val bmp = CustomSkinManager.loadActiveSpriteBitmap(context, normalizedId, pose, customSkins, maxDimPx = 384)
            if (bmp != null) bitmaps[pose] = bmp
        }
        invalidate()
    }

    fun getCurrentFrontBitmap(): Bitmap? = bitmaps[MascotPose.FRONT]?.takeIf { !it.isRecycled }

    fun updateFrame(transform: AnimationController.FrameTransform) {
        currentTransform = transform
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val sprite = bitmaps[currentTransform.pose]?.takeIf { !it.isRecycled }
            ?: bitmaps[MascotPose.FRONT]?.takeIf { !it.isRecycled }
            ?: return

        // Soft contact shadow directly under Koto's paws (no rectangular card!)
        val shadowRadiusX = w * 0.30f
        shadowPaint.shader = RadialGradient(
            w * 0.5f,
            h * 0.91f,
            shadowRadiusX,
            0x44000000,
            0x00000000,
            Shader.TileMode.CLAMP
        )
        canvas.save()
        canvas.scale(1f, 0.22f, w * 0.5f, h * 0.91f)
        canvas.drawCircle(w * 0.5f, h * 0.91f, shadowRadiusX, shadowPaint)
        canvas.restore()

        val prog = agentProgress
        if (prog != null && prog > 0f) {
            val pad = w * 0.045f
            arcRect.set(pad, pad, w - pad, h - pad)
            canvas.drawArc(arcRect, -90f, 360f, false, progressBgPaint)
            canvas.drawArc(arcRect, -90f, prog.coerceIn(0f, 1f) * 360f, false, progressFgPaint)
        }

        val padX = w * 0.06f
        val padY = h * 0.06f
        dstRect.set(padX, padY, w - padX, h - padY * 0.7f)
        bitmapPaint.alpha = (baseOpacity * currentTransform.alphaMultiplier * 255f).toInt().coerceIn(60, 255)

        canvas.save()
        canvas.translate(0f, currentTransform.offsetYPx)
        canvas.scale(currentTransform.uniformScale, currentTransform.uniformScale, w * 0.5f, h * 0.90f)
        canvas.rotate(currentTransform.rotationDeg, w * 0.5f, h * 0.88f)
        canvas.drawBitmap(sprite, null, dstRect, bitmapPaint)
        canvas.restore()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                isDragging = false
                longPressTriggered = false
                petStrokeAccum = 0f
                longPressHandler.postDelayed(longPressRunnable, longPressTimeout)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val totalDx = event.rawX - downRawX
                val totalDy = event.rawY - downRawY
                val stepDx = event.rawX - lastRawX
                val stepDy = event.rawY - lastRawY
                lastRawX = event.rawX
                lastRawY = event.rawY

                val inHeadZone = event.y < height * 0.62f
                if (inHeadZone && abs(stepDx) > 2f && abs(totalDy) < touchSlop * 2.5f && !isDragging) {
                    petStrokeAccum += abs(stepDx)
                    if (petStrokeAccum > 42f) {
                        longPressHandler.removeCallbacks(longPressRunnable)
                        animationController.setState(MascotState.PURR, 2.2f)
                        val now = System.currentTimeMillis()
                        if (now - lastPetHapticMs > 700L) {
                            lastPetHapticMs = now
                            hapticTick()
                        }
                        onPetted()
                        petStrokeAccum = 0f
                    }
                    return true
                }

                if (!isDragging && (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop)) {
                    longPressHandler.removeCallbacks(longPressRunnable)
                    isDragging = true
                    onDragStart()
                }
                if (isDragging) {
                    onDragBy(stepDx.toInt(), stepDy.toInt())
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                longPressHandler.removeCallbacks(longPressRunnable)
                if (isDragging) {
                    onDragEnd()
                } else if (!longPressTriggered) {
                    performClick()
                    onSingleTap()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                longPressHandler.removeCallbacks(longPressRunnable)
                if (isDragging) onDragEnd()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun hapticTick() {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(24L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }

    private fun recycleBitmaps() {
        bitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        bitmaps.clear()
    }

    fun release() {
        longPressHandler.removeCallbacksAndMessages(null)
        recycleBitmaps()
        loadedSkinKey = ""
    }
}
