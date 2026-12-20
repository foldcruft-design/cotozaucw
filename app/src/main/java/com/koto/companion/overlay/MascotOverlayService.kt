package com.koto.companion.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.koto.companion.KotoApplication
import com.koto.companion.MainActivity
import com.koto.companion.R
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.OverlaySettings
import com.koto.companion.voice.KotoVoiceEngine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Fullscreen desktop screen-pet service using official Android WindowManager TYPE_APPLICATION_OVERLAY.
 * - Zero rectangular background; touches outside Koto pass through to the launcher and apps.
 * - Continues operating when app is minimized.
 * - Autonomous walking, sitting, napping, petting/purr, dragging, and long-press context menu.
 * - Opens compact FloatingChatWindow beside Koto directly on the desktop.
 */
class MascotOverlayService : LifecycleService() {

    private lateinit var windowManager: WindowManager
    private lateinit var animationController: AnimationController
    private lateinit var movementController: MovementController
    private lateinit var renderer: MascotRenderer
    private lateinit var chatWindow: FloatingChatWindow
    private lateinit var voiceEngine: KotoVoiceEngine

    private var mascotParams: WindowManager.LayoutParams? = null
    private var menuView: LinearLayout? = null
    private var isHiddenByUser = false
    private var currentSettings = OverlaySettings()

    private val frameHandler = Handler(Looper.getMainLooper())
    private var lastFrameMs = System.currentTimeMillis()
    private val hideRestoreRunnable = Runnable {
        if (isHiddenByUser) {
            isHiddenByUser = false
            renderer.visibility = View.VISIBLE
            updateNotification()
        }
    }

    private val frameTickRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val dtSec = ((now - lastFrameMs) / 1000f).coerceIn(0.01f, 0.25f)
            lastFrameMs = now

            if (!isHiddenByUser) {
                val dm = resources.displayMetrics
                val mp = mascotParams
                if (mp != null) {
                    val moved = movementController.step(
                        dtSec = dtSec,
                        screenW = dm.widthPixels,
                        screenH = dm.heightPixels,
                        mascotSize = mp.width,
                        autonomousWalk = currentSettings.autonomousWalk && !chatWindow.isShowing(),
                        sleepWhenIdle = currentSettings.sleepWhenIdle
                    )
                    if (moved != null) {
                        mp.x = moved.first
                        mp.y = moved.second
                        runCatching { windowManager.updateViewLayout(renderer, mp) }
                    }
                }
                val tf = animationController.tick(dtSec, currentSettings.batterySaver)
                renderer.updateFrame(tf)
            }

            val intervalMs = if (currentSettings.batterySaver) 66L else 33L
            frameHandler.postDelayed(this, intervalMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        animationController = AnimationController()
        movementController = MovementController(animationController)
        voiceEngine = KotoVoiceEngine(this)
        ensureNotificationChannel()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }

        val app = application as KotoApplication
        chatWindow = FloatingChatWindow(
            context = this,
            windowManager = windowManager,
            onSendCommand = { command ->
                lifecycleScope.launch {
                    animationController.setState(MascotState.THINKING)
                    app.agentEngine.runGoal(command)
                }
            },
            onMicClick = { onResult ->
                voiceEngine.startListening(onResult)
            },
            onCancelAgent = {
                app.agentEngine.stopCurrentTask()
                animationController.setState(MascotState.CONFUSED, 1.4f)
            },
            onClose = {
                movementController.paused = false
                animationController.setState(MascotState.IDLE_BREATHING)
            }
        )

        renderer = MascotRenderer(
            context = this,
            animationController = animationController,
            onSingleTap = {
                movementController.onUserInteracted()
                dismissContextMenu()
                if (chatWindow.isShowing()) {
                    chatWindow.hide()
                } else {
                    val mp = mascotParams ?: return@MascotRenderer
                    movementController.paused = true
                    animationController.setState(MascotState.CURIOUS, 1.8f)
                    chatWindow.show(mp.x, mp.y, mp.width)
                }
            },
            onPetted = {
                movementController.onUserInteracted()
            },
            onLongPress = {
                movementController.onUserInteracted()
                showContextMenu()
            },
            onDragStart = {
                movementController.onUserInteracted()
                movementController.paused = true
                dismissContextMenu()
                animationController.setState(MascotState.SURPRISE)
            },
            onDragBy = { dx, dy ->
                val mp = mascotParams ?: return@MascotRenderer
                val dm = resources.displayMetrics
                mp.x = (mp.x + dx).coerceIn(0, (dm.widthPixels - mp.width).coerceAtLeast(0))
                mp.y = (mp.y + dy).coerceIn(0, (dm.heightPixels - mp.height).coerceAtLeast(0))
                movementController.setPosition(mp.x, mp.y)
                runCatching { windowManager.updateViewLayout(renderer, mp) }
            },
            onDragEnd = {
                val mp = mascotParams
                if (mp != null && currentSettings.snapToEdge) {
                    val dm = resources.displayMetrics
                    val (nx, ny) = movementController.nudgeToNearestEdge(dm.widthPixels, mp.width)
                    mp.x = nx
                    mp.y = ny
                    runCatching { windowManager.updateViewLayout(renderer, mp) }
                }
                movementController.paused = chatWindow.isShowing()
                animationController.setState(MascotState.IDLE_BREATHING)
            }
        )

        addMascotWindow()

        lifecycleScope.launch {
            app.settingsStore.overlaySettingsFlow.collectLatest { settings ->
                currentSettings = settings
                applySettings(settings)
            }
        }
        lifecycleScope.launch {
            app.agentEngine.snapshot.collectLatest { snap ->
                renderer.agentProgress = if (snap.isRunning) snap.progress else null
                if (snap.isRunning) {
                    animationController.setState(MascotState.EAR_WIGGLE)
                } else if (snap.error != null) {
                    animationController.setState(MascotState.SAD, 2.2f)
                } else if (snap.summary.isNotBlank()) {
                    animationController.setState(MascotState.JOY, 2.2f)
                }
                if (chatWindow.isShowing()) {
                    chatWindow.renderAgentSnapshot(snap)
                }
            }
        }

        lastFrameMs = System.currentTimeMillis()
        frameHandler.post(frameTickRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_TOGGLE_VISIBILITY -> {
                isHiddenByUser = !isHiddenByUser
                renderer.visibility = if (isHiddenByUser) View.GONE else View.VISIBLE
                if (isHiddenByUser) {
                    chatWindow.hide()
                    dismissContextMenu()
                }
                updateNotification()
            }
            ACTION_TOGGLE_SLEEP -> {
                if (animationController.currentState == MascotState.SLEEP) {
                    movementController.onUserInteracted()
                    animationController.setState(MascotState.WAKE, 1.4f)
                } else {
                    animationController.setState(MascotState.SLEEP)
                }
            }
            ACTION_OPEN_CHAT -> {
                val mp = mascotParams
                if (mp != null && !chatWindow.isShowing()) {
                    isHiddenByUser = false
                    renderer.visibility = View.VISIBLE
                    movementController.paused = true
                    chatWindow.show(mp.x, mp.y, mp.width)
                }
            }
            ACTION_STOP -> {
                lifecycleScope.launch {
                    val store = (application as KotoApplication).settingsStore
                    store.saveOverlaySettings(currentSettings.copy(enabled = false))
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val mp = mascotParams ?: return
        val dm = resources.displayMetrics
        mp.x = mp.x.coerceIn(0, (dm.widthPixels - mp.width).coerceAtLeast(0))
        mp.y = mp.y.coerceIn(0, (dm.heightPixels - mp.height).coerceAtLeast(0))
        movementController.setPosition(mp.x, mp.y)
        runCatching { windowManager.updateViewLayout(renderer, mp) }
    }

    private fun addMascotWindow() {
        val density = resources.displayMetrics.density
        val dm = resources.displayMetrics
        val sizePx = (BASE_SIZE_DP * currentSettings.scale * density).toInt().coerceIn(88, 340)
        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - sizePx - (18 * density).toInt()).coerceAtLeast(16)
            y = (dm.heightPixels * 0.56f).toInt()
        }
        mascotParams = lp
        movementController.setPosition(lp.x, lp.y)
        runCatching { windowManager.addView(renderer, lp) }
    }

    private fun applySettings(settings: OverlaySettings) {
        val mp = mascotParams ?: return
        val density = resources.displayMetrics.density
        val newSize = (BASE_SIZE_DP * settings.scale * density).toInt().coerceIn(88, 340)
        mp.width = newSize
        mp.height = newSize
        renderer.baseOpacity = settings.opacity.coerceIn(0.35f, 1f)
        runCatching { windowManager.updateViewLayout(renderer, mp) }
    }

    private fun showContextMenu() {
        dismissContextMenu()
        val mp = mascotParams ?: return
        val dm = resources.displayMetrics
        val density = dm.density
        val menuW = (196 * density).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 18 * density
                setColor(0xEE1A1E24.toInt())
                setStroke((1 * density).toInt(), 0x32FFFFFF)
            }
            elevation = 12 * density
            setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
        }

        val items = listOf(
            (if (animationController.currentState == MascotState.SLEEP) "Разбудить" else "Уложить спать") to {
                if (animationController.currentState == MascotState.SLEEP) {
                    movementController.onUserInteracted()
                    animationController.setState(MascotState.WAKE, 1.4f)
                } else {
                    animationController.setState(MascotState.SLEEP)
                }
            },
            "Перейти к краю" to {
                val (nx, ny) = movementController.nudgeToNearestEdge(dm.widthPixels, mp.width)
                mp.x = nx
                mp.y = ny
                runCatching { windowManager.updateViewLayout(renderer, mp) }
            },
            "Увеличить размер" to { updateScale(+0.14f) },
            "Уменьшить размер" to { updateScale(-0.14f) },
            "Скрыть на 5 минут" to {
                isHiddenByUser = true
                renderer.visibility = View.GONE
                frameHandler.postDelayed(hideRestoreRunnable, 5 * 60_000L)
                updateNotification()
            },
            "Открыть приложение" to {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                )
            },
            "Отключить маскота" to {
                lifecycleScope.launch {
                    (application as KotoApplication).settingsStore
                        .saveOverlaySettings(currentSettings.copy(enabled = false))
                    stopSelf()
                }
            }
        )

        items.forEach { (label, action) ->
            card.addView(TextView(this).apply {
                text = label
                setTextColor(if (label.startsWith("Отключить")) 0xFFE07A7A.toInt() else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                setOnClickListener {
                    dismissContextMenu()
                    action()
                }
            })
        }

        val lp = WindowManager.LayoutParams(
            menuW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (mp.x - (menuW - mp.width) / 2).coerceIn(16, (dm.widthPixels - menuW - 16).coerceAtLeast(16))
            y = (mp.y - (260 * density).toInt()).coerceAtLeast((48 * density).toInt())
        }
        menuView = card
        runCatching { windowManager.addView(card, lp) }
    }

    private fun updateScale(delta: Float) {
        val next = (currentSettings.scale + delta).coerceIn(0.65f, 1.45f)
        lifecycleScope.launch {
            (application as KotoApplication).settingsStore.saveOverlaySettings(currentSettings.copy(scale = next))
        }
    }

    private fun dismissContextMenu() {
        menuView?.let { runCatching { windowManager.removeView(it) } }
        menuView = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.overlay_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.overlay_channel_desc)
                    setShowBadge(false)
                }
            )
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggle = PendingIntent.getService(
            this, 2, Intent(this, MascotOverlayService::class.java).setAction(ACTION_TOGGLE_VISIBILITY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 3, Intent(this, MascotOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("Koto на рабочем столе")
            .setContentText(if (isHiddenByUser) "Маскот временно скрыт" else "Нажмите на Koto для чата · удерживайте для меню")
            .setContentIntent(openApp)
            .addAction(0, if (isHiddenByUser) "Показать" else "Скрыть", toggle)
            .addAction(0, "Остановить", stop)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    override fun onDestroy() {
        frameHandler.removeCallbacksAndMessages(null)
        dismissContextMenu()
        chatWindow.hide()
        runCatching { windowManager.removeView(renderer) }
        renderer.release()
        voiceEngine.release()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "koto_overlay_channel"
        const val NOTIFICATION_ID = 1042
        const val ACTION_TOGGLE_VISIBILITY = "com.koto.companion.action.TOGGLE_OVERLAY"
        const val ACTION_TOGGLE_SLEEP = "com.koto.companion.action.SLEEP_OVERLAY"
        const val ACTION_OPEN_CHAT = "com.koto.companion.action.CHAT_OVERLAY"
        const val ACTION_STOP = "com.koto.companion.action.STOP_OVERLAY"
        const val EXTRA_OPEN_CHAT = "extra_open_chat"
        private const val BASE_SIZE_DP = 116

        fun start(context: Context) {
            val intent = Intent(context, MascotOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MascotOverlayService::class.java))
        }
    }
}
