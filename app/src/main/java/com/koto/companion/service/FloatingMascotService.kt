package com.koto.companion.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.koto.companion.KotoApplication
import com.koto.companion.MainActivity
import com.koto.companion.R
import com.koto.companion.domain.model.OverlaySettings
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Optional floating mascot overlay using official Android WindowManager TYPE_APPLICATION_OVERLAY.
 * Requires explicit SYSTEM_ALERT_WINDOW permission granted by the user.
 */
class FloatingMascotService : LifecycleService() {

    private var windowManager: WindowManager? = null
    private var overlayView: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isHiddenByUser = false
    private var currentSettings = OverlaySettings()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val idleSleepRunnable = Runnable {
        if (currentSettings.sleepWhenIdle && !isHiddenByUser) {
            overlayView?.alpha = (currentSettings.opacity * 0.58f).coerceIn(0.25f, 1f)
            overlayView?.setImageResource(R.drawable.koto_side_right)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        ensureNotificationChannel()

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }

        val settingsStore = (application as KotoApplication).settingsStore
        lifecycleScope.launch {
            settingsStore.overlaySettingsFlow.collectLatest { settings ->
                currentSettings = settings
                applyOverlaySettings(settings)
            }
        }
        createOverlayView()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_TOGGLE_VISIBILITY -> {
                isHiddenByUser = !isHiddenByUser
                overlayView?.visibility = if (isHiddenByUser) View.GONE else View.VISIBLE
                updateNotification()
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

    private fun createOverlayView() {
        val density = resources.displayMetrics.density
        val sizePx = (BASE_SIZE_DP * currentSettings.scale * density).toInt().coerceIn(72, 360)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * density).toInt()
            y = (220 * density).toInt()
        }

        val imageView = ImageView(this).apply {
            setImageResource(R.drawable.koto_front)
            alpha = currentSettings.opacity
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Koto"
        }

        var initialX = 0
        var initialY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false

        imageView.setOnTouchListener { view, event ->
            resetIdleTimer()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { windowManager?.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        view.performClick()
                        openChatActivity()
                    } else if (currentSettings.snapToEdge) {
                        val screenWidth = resources.displayMetrics.widthPixels
                        params.x = if (params.x + params.width / 2 < screenWidth / 2) 0
                        else screenWidth - params.width
                        runCatching { windowManager?.updateViewLayout(view, params) }
                    }
                    true
                }
                else -> false
            }
        }

        layoutParams = params
        overlayView = imageView
        runCatching { windowManager?.addView(imageView, params) }
        resetIdleTimer()
    }

    private fun applyOverlaySettings(settings: OverlaySettings) {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val density = resources.displayMetrics.density
        val newSize = (BASE_SIZE_DP * settings.scale * density).toInt().coerceIn(72, 360)
        params.width = newSize
        params.height = newSize
        view.alpha = settings.opacity.coerceIn(0.25f, 1f)
        runCatching { windowManager?.updateViewLayout(view, params) }
        resetIdleTimer()
    }

    private fun resetIdleTimer() {
        mainHandler.removeCallbacks(idleSleepRunnable)
        overlayView?.setImageResource(R.drawable.koto_front)
        overlayView?.alpha = currentSettings.opacity.coerceIn(0.25f, 1f)
        if (currentSettings.sleepWhenIdle) {
            val timeout = if (currentSettings.batterySaver) 12_000L else 25_000L
            mainHandler.postDelayed(idleSleepRunnable, timeout)
        }
    }

    private fun openChatActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_CHAT, true)
        }
        startActivity(intent)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).putExtra(EXTRA_OPEN_CHAT, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingMascotService::class.java).setAction(ACTION_TOGGLE_VISIBILITY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, FloatingMascotService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleLabel = if (isHiddenByUser) getString(R.string.action_show_mascot) else getString(R.string.action_hide_mascot)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("Koto — плавающий режим")
            .setContentText(if (isHiddenByUser) "Маскот скрыт" else "Нажмите на Koto для общения")
            .setContentIntent(openIntent)
            .addAction(0, toggleLabel, toggleIntent)
            .addAction(0, getString(R.string.action_stop_overlay), stopIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(idleSleepRunnable)
        overlayView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        overlayView = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "koto_overlay_channel"
        const val NOTIFICATION_ID = 1042
        const val ACTION_TOGGLE_VISIBILITY = "com.koto.companion.action.TOGGLE_OVERLAY"
        const val ACTION_STOP = "com.koto.companion.action.STOP_OVERLAY"
        const val EXTRA_OPEN_CHAT = "extra_open_chat"
        private const val BASE_SIZE_DP = 112

        fun start(context: Context) {
            val intent = Intent(context, FloatingMascotService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingMascotService::class.java))
        }
    }
}
