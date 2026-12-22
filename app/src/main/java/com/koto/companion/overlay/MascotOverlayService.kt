package com.koto.companion.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.koto.companion.KotoApplication
import com.koto.companion.MainActivity
import com.koto.companion.R
import com.koto.companion.domain.model.MascotSkinRules
import com.koto.companion.domain.model.MascotSkinSettings
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.OverlaySettings
import com.koto.companion.voice.KotoVoiceEngine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Optimized desktop screen-pet service using Android WindowManager TYPE_APPLICATION_OVERLAY.
 * - Smart Game Mode & excluded apps monitor via UsageStatsManager (local-only, user-granted).
 * - Adaptive behavior: night sleep schedule, screen-off sleep, low-battery saver, DND mute,
 *   configurable walk frequency, home-screen-only mode, persisted position.
 * - Proactive glass speech bubble for reminders, completed timers, and task summaries.
 * - Zero CPU animation loop when hidden or screen is off.
 */
class MascotOverlayService : LifecycleService() {

    private lateinit var windowManager: WindowManager
    private lateinit var animationController: AnimationController
    private lateinit var movementController: MovementController
    private lateinit var renderer: MascotRenderer
    private lateinit var chatWindow: FloatingChatWindow
    private lateinit var voiceEngine: KotoVoiceEngine
    private lateinit var gameModeMonitor: GameModeMonitor

    private var mascotParams: WindowManager.LayoutParams? = null
    private var menuView: LinearLayout? = null
    private var bubbleView: LinearLayout? = null
    private var isHiddenByUser = false
    private var isScreenOn = true
    private var batteryPercent = 100
    private var currentSettings = OverlaySettings()
    private var currentSkinSettings = MascotSkinSettings()
    private var lastDecision = AdaptiveDecision(
        shouldShowMascot = true,
        shouldRunAnimations = true,
        forceSleep = false,
        soundAllowed = true,
        batterySaverEffective = false
    )
    private var frameLoopScheduled = false
    private var appMonitorScheduled = false

    private val frameHandler = Handler(Looper.getMainLooper())
    private var lastFrameMs = System.currentTimeMillis()

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    reevaluateAdaptiveState(forcePkgCheck = false)
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    reevaluateAdaptiveState(forcePkgCheck = true)
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    if (level >= 0 && scale > 0) {
                        batteryPercent = (level * 100) / scale
                    }
                }
            }
        }
    }

    private val hideRestoreRunnable = Runnable {
        if (isHiddenByUser) {
            isHiddenByUser = false
            reevaluateAdaptiveState(forcePkgCheck = true)
            updateNotification()
        }
    }

    private val dismissBubbleRunnable = Runnable {
        dismissProactiveBubble()
    }

    private val appMonitorRunnable = object : Runnable {
        override fun run() {
            if (!isScreenOn) {
                appMonitorScheduled = false
                return
            }
            reevaluateAdaptiveState(forcePkgCheck = true)
            val delay = if (lastDecision.batterySaverEffective) 4_000L else 2_000L
            frameHandler.postDelayed(this, delay)
        }
    }

    private val frameTickRunnable = object : Runnable {
        override fun run() {
            frameLoopScheduled = false
            if (!lastDecision.shouldRunAnimations || !lastDecision.shouldShowMascot) {
                return
            }

            val now = System.currentTimeMillis()
            val dtSec = ((now - lastFrameMs) / 1000f).coerceIn(0.01f, 0.25f)
            lastFrameMs = now

            if (lastDecision.forceSleep && animationController.currentState != MascotState.SLEEP) {
                animationController.setState(MascotState.SLEEP)
            }

            val dm = resources.displayMetrics
            val mp = mascotParams
            if (mp != null) {
                val moved = movementController.step(
                    dtSec = dtSec,
                    screenW = dm.widthPixels,
                    screenH = dm.heightPixels,
                    mascotSize = mp.width,
                    autonomousWalk = AdaptiveBehaviorEvaluator.shouldAutonomousWalk(currentSettings, lastDecision) && !chatWindow.isShowing(),
                    sleepWhenIdle = currentSettings.sleepWhenIdle || lastDecision.forceSleep,
                    walkFrequency = currentSettings.walkFrequency
                )
                if (moved != null) {
                    mp.x = moved.first
                    mp.y = moved.second
                    runCatching { windowManager.updateViewLayout(renderer, mp) }
                }
            }

            val tf = animationController.tick(dtSec, lastDecision.batterySaverEffective)
            renderer.updateFrame(tf)

            val intervalMs = when {
                lastDecision.forceSleep -> 120L
                lastDecision.batterySaverEffective -> 66L
                else -> 33L
            }
            frameLoopScheduled = true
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
        gameModeMonitor = GameModeMonitor(this)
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

        registerSystemReceivers()

        val app = application as KotoApplication
        chatWindow = FloatingChatWindow(
            context = this,
            windowManager = windowManager,
            onSendCommand = { command ->
                handleOverlayCommand(app, command)
            },
            onMicClick = { onResult ->
                if (lastDecision.soundAllowed) {
                    voiceEngine.startListening(onResult)
                }
            },
            onCancelAgent = {
                overlayStreamJob?.cancel()
                app.agentEngine.stopCurrentTask()
                app.localInferenceEngine.stopGeneration()
                chatWindow.setGenerating(false)
                animationController.setState(MascotState.CONFUSED, 1.4f)
            },
            onApproveStep = { app.agentEngine.approveConfirmation() },
            onDeclineStep = { app.agentEngine.declineConfirmation() },
            onOpenAttach = {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(EXTRA_OPEN_ATTACH, true)
                    }
                )
            },
            onOpenWorkspace = {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(EXTRA_OPEN_WORKSPACE, true)
                    }
                )
            },
            onOpenModels = {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(EXTRA_OPEN_MODELS, true)
                    }
                )
            },
            onOpenWidgets = {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(com.koto.companion.widgets.EXTRA_OPEN_WIDGETS, true)
                    }
                )
            },
            onOpenTools = {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(EXTRA_OPEN_TOOLS, true)
                    }
                )
            },
            onClose = {
                movementController.paused = false
                animationController.setState(MascotState.IDLE_BREATHING)
            },
            onSpeak = { txt ->
                if (lastDecision.soundAllowed) voiceEngine.speak(txt)
            },
            onRegenerate = { prompt ->
                handleOverlayCommand(app, prompt, isRegenerate = true)
            }
        )

        renderer = MascotRenderer(
            context = this,
            animationController = animationController,
            onSingleTap = {
                movementController.onUserInteracted()
                dismissContextMenu()
                dismissProactiveBubble()
                if (chatWindow.isShowing()) {
                    chatWindow.hide()
                } else {
                    val mp = mascotParams ?: return@MascotRenderer
                    movementController.paused = true
                    animationController.setState(MascotState.CURIOUS, 1.8f)
                    val rt = app.localInferenceEngine.state.value
                    val label = if (rt.loadedModelName.isNotBlank()) "${rt.loadedModelName} · Локально" else rt.statusNote
                    chatWindow.show(mp.x, mp.y, mp.width, activeModelLabel = label, skinAvatar = renderer.getCurrentFrontBitmap())
                }
            },
            onPetted = {
                movementController.onUserInteracted()
                dismissProactiveBubble()
            },
            onLongPress = {
                movementController.onUserInteracted()
                dismissProactiveBubble()
                showContextMenu()
            },
            onDragStart = {
                movementController.onUserInteracted()
                movementController.paused = true
                dismissContextMenu()
                dismissProactiveBubble()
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
                if (mp != null) {
                    if (currentSettings.snapToEdge) {
                        val dm = resources.displayMetrics
                        val (nx, ny) = movementController.nudgeToNearestEdge(dm.widthPixels, mp.width)
                        mp.x = nx
                        mp.y = ny
                        runCatching { windowManager.updateViewLayout(renderer, mp) }
                    }
                    persistPosition(mp.x, mp.y)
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
                reevaluateAdaptiveState(forcePkgCheck = true)
            }
        }
        lifecycleScope.launch {
            app.settingsStore.mascotSkinSettingsFlow.collectLatest { skins ->
                currentSkinSettings = skins
                applyActiveSkin(skins)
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
                    if (currentSettings.proactiveHintsEnabled && !chatWindow.isShowing()) {
                        showProactiveBubble("Готово", snap.summary)
                    }
                }
                if (chatWindow.isShowing()) {
                    chatWindow.renderAgentSnapshot(snap)
                }
            }
        }
        lifecycleScope.launch {
            app.localInferenceEngine.state.collectLatest { rt ->
                if (rt.isGenerating) {
                    animationController.setState(MascotState.THINKING)
                } else if (rt.isLoading) {
                    animationController.setState(MascotState.CURIOUS)
                }
                if (chatWindow.isShowing()) {
                    val label = if (rt.loadedModelName.isNotBlank()) "${rt.loadedModelName} · ${rt.statusNote}" else rt.statusNote
                    chatWindow.updateRuntimeLabel(label)
                }
            }
        }
        lifecycleScope.launch {
            ProactiveAssistant.events.collectLatest { msg ->
                if (!currentSettings.proactiveHintsEnabled || !lastDecision.shouldShowMascot) return@collectLatest
                animationController.setState(
                    if (msg.kind == ProactiveEventKind.TIMER_DONE) MascotState.JOY else MascotState.CURIOUS,
                    2.0f
                )
                showProactiveBubble(msg.title, msg.body)
                if (lastDecision.soundAllowed && msg.kind == ProactiveEventKind.TIMER_DONE) {
                    voiceEngine.speak("${msg.title}. ${msg.body}")
                }
            }
        }

        lastFrameMs = System.currentTimeMillis()
        reevaluateAdaptiveState(forcePkgCheck = true)
        scheduleAppMonitor()
    }

    private var overlayStreamJob: kotlinx.coroutines.Job? = null
    private val overlayHistory = mutableListOf<com.koto.companion.domain.model.PromptMessage>()

    private fun handleOverlayCommand(app: KotoApplication, command: String, isRegenerate: Boolean = false) {
        val text = command.trim()
        if (text.isEmpty()) return
        overlayStreamJob?.cancel()
        overlayStreamJob = lifecycleScope.launch {
            animationController.setState(MascotState.THINKING)

            // 1. Direct calculator evaluation so small local models never miss arithmetic
            val mathRes = com.koto.companion.domain.math.MathEvaluator.tryEvaluateDirectQuery(text)
            if (mathRes != null) {
                val reply = "**${mathRes.formattedValue}**\n\nКалькулятор Koto: `${mathRes.expression} = ${mathRes.formattedValue}`"
                chatWindow.appendMessage(isUser = false, text = reply, modelLabel = "Калькулятор")
                animationController.setState(MascotState.JOY, 1.5f)
                if (lastDecision.soundAllowed) voiceEngine.speak(mathRes.formattedValue)
                return@launch
            }

            // 2. Actionable agent intents
            val l = text.lowercase()
            val isAgent = listOf(
                "заметка", "создай заметку", "запиши заметку", "задача", "добавь задачу",
                "таймер", "напомни", "виджет", "чек-лист", "чеклист", "запланируй",
                "найди файл", "создай папку", "отсортируй файлы", "проиндексируй проект",
                "календар", "открой ", "запусти "
            ).any { l.contains(it) }
            if (isAgent) {
                app.agentEngine.runGoal(text)
                return@launch
            }

            // 3. Regular chat via SmartModelRouter (strict OFFLINE enforcement!)
            val cfg = app.settingsStore.localAiSettingsFlow.first()
            val provider = app.settingsStore.activeProviderFlow.first()
            val cloudModel = app.settingsStore.observeProviderModel(provider).first()
            val hw = app.deviceProfiler.snapshot(cfg.performanceProfile)
            val candidates = app.localInferenceEngine.getCandidates()
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            val netOk = cm?.getNetworkCapabilities(cm.activeNetwork)
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val decision = com.koto.companion.data.localai.SmartModelRouter.selectRoute(
                prompt = text,
                mode = cfg.routerMode,
                downloadedModels = candidates,
                selectedManualModelId = cfg.selectedLocalModelId.ifBlank { null },
                safeRamBudgetMb = hw.safeModelBudgetMb,
                allowCloudFallback = cfg.allowCloudFallback,
                hasCloudKey = app.keystoreVault.hasApiKey(provider),
                isNetworkConnected = netOk
            )

            if (isRegenerate) {
                while (overlayHistory.isNotEmpty() && overlayHistory.last().role == "assistant") {
                    overlayHistory.removeAt(overlayHistory.lastIndex)
                }
                if (overlayHistory.lastOrNull()?.role == "user" && overlayHistory.lastOrNull()?.text == text) {
                    overlayHistory.removeAt(overlayHistory.lastIndex)
                }
            } else if (overlayHistory.lastOrNull()?.role == "user") {
                overlayHistory.removeAt(overlayHistory.lastIndex)
            }
            overlayHistory.add(com.koto.companion.domain.model.PromptMessage(role = "user", text = text))
            if (overlayHistory.size > 10) overlayHistory.removeAt(0)

            val filter = com.koto.companion.data.localai.StreamingThinkingFilter(stripThinking = true)
            val acc = StringBuilder()
            var lastRenderMs = 0L
            chatWindow.setGenerating(true)
            chatWindow.updateStreamingMessage("", isFinal = false)

            val (modelLabel, isLocal, flow) = when (decision) {
                is com.koto.companion.data.localai.RoutingDecision.UseLocal -> {
                    val spec = com.koto.companion.data.localai.LocalModelCatalog.findById(decision.modelId)
                    val sys = com.koto.companion.data.repository.SystemPromptComposer.compose(
                        memory = emptyList(),
                        notes = emptyList(),
                        tasks = emptyList(),
                        responseStyle = cfg.responseStyle,
                        calculatorHint = com.koto.companion.domain.math.MathEvaluator.buildCalculatorHint(text),
                        supportsVision = spec?.supportsVision == true
                    )
                    chatWindow.updateRuntimeLabel("${decision.displayName} · Локально")
                    Triple(
                        decision.displayName,
                        true,
                        app.localInferenceEngine.streamLocalChat(
                            modelId = decision.modelId,
                            systemInstruction = sys,
                            messages = overlayHistory.toList(),
                            params = com.koto.companion.domain.model.GenerationParams(
                                temperature = spec?.defaultTemperature ?: 0.7f,
                                maxTokens = spec?.defaultMaxTokens ?: 640,
                                topP = spec?.defaultTopP ?: 0.8f
                            ),
                            enableThinkingOverride = cfg.enableThinking,
                            responseStyleOverride = cfg.responseStyle
                        )
                    )
                }
                is com.koto.companion.data.localai.RoutingDecision.UseCloud -> {
                    val key = app.keystoreVault.getApiKey(provider)
                    val base = app.settingsStore.observeProviderBaseUrl(provider).first()
                    val sys = com.koto.companion.data.repository.SystemPromptComposer.compose(
                        memory = emptyList(),
                        notes = emptyList(),
                        tasks = emptyList(),
                        responseStyle = cfg.responseStyle,
                        calculatorHint = com.koto.companion.domain.math.MathEvaluator.buildCalculatorHint(text),
                        supportsVision = true
                    )
                    chatWindow.updateRuntimeLabel("${provider.displayName} · $cloudModel")
                    Triple(
                        cloudModel,
                        false,
                        app.repository.aiClient.streamChat(
                            provider = provider,
                            apiKey = key,
                            baseUrl = base,
                            model = cloudModel,
                            systemInstruction = sys,
                            messages = overlayHistory.toList(),
                            params = com.koto.companion.domain.model.GenerationParams()
                        )
                    )
                }
                is com.koto.companion.data.localai.RoutingDecision.Unavailable -> {
                    chatWindow.setGenerating(false)
                    chatWindow.updateStreamingMessage(decision.reason, isFinal = true)
                    animationController.setState(MascotState.CONFUSED, 1.8f)
                    return@launch
                }
            }

            flow.collect { ev ->
                when (ev) {
                    is com.koto.companion.domain.model.AiStreamEvent.Delta -> {
                        val vis = filter.feed(ev.text)
                        if (vis.isNotEmpty()) {
                            acc.append(vis)
                            val now = System.currentTimeMillis()
                            if (now - lastRenderMs > 120L) {
                                lastRenderMs = now
                                chatWindow.updateStreamingMessage(acc.toString(), isFinal = false)
                            }
                        }
                    }
                    is com.koto.companion.domain.model.AiStreamEvent.Completed -> {
                        val tail = filter.flush()
                        if (tail.isNotEmpty()) acc.append(tail)
                        val clean = com.koto.companion.data.localai.StreamingThinkingFilter.stripThinkingBlocks(acc.toString())
                        val tps = if (isLocal) app.localInferenceEngine.state.value.lastDecodeTokPerSec else 0.0
                        chatWindow.setGenerating(false)
                        if (clean.isNotEmpty()) {
                            overlayHistory.add(com.koto.companion.domain.model.PromptMessage(role = "assistant", text = clean))
                            chatWindow.updateStreamingMessage(clean, isFinal = true, tokPerSec = tps, modelLabel = modelLabel)
                            animationController.setState(MascotState.JOY, 1.5f)
                            if (lastDecision.soundAllowed) voiceEngine.speak(clean)
                        } else {
                            chatWindow.updateStreamingMessage("Модель не сформировала итоговый ответ.", isFinal = true)
                            animationController.setState(MascotState.CONFUSED, 1.8f)
                        }
                    }
                    is com.koto.companion.domain.model.AiStreamEvent.Failed -> {
                        chatWindow.setGenerating(false)
                        chatWindow.updateStreamingMessage(ev.message, isFinal = true, modelLabel = modelLabel)
                        animationController.setState(MascotState.CONFUSED, 1.8f)
                    }
                }
            }
        }
    }

    private fun registerSystemReceivers() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                systemStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    private fun scheduleAppMonitor() {
        if (appMonitorScheduled) return
        appMonitorScheduled = true
        frameHandler.postDelayed(appMonitorRunnable, 1_500L)
    }

    private fun ensureFrameLoopRunning() {
        if (!frameLoopScheduled && lastDecision.shouldRunAnimations && lastDecision.shouldShowMascot) {
            lastFrameMs = System.currentTimeMillis()
            frameLoopScheduled = true
            frameHandler.post(frameTickRunnable)
        }
    }

    private fun stopFrameLoop() {
        frameHandler.removeCallbacks(frameTickRunnable)
        frameLoopScheduled = false
    }

    private fun reevaluateAdaptiveState(forcePkgCheck: Boolean) {
        val fgPkg = if (forcePkgCheck && isScreenOn && (
                currentSettings.smartGameMode ||
                    currentSettings.excludedPackages.isNotEmpty() ||
                    currentSettings.homeScreenOnly
                )
        ) {
            gameModeMonitor.getForegroundPackage()
        } else {
            null
        }
        val inGame = fgPkg != null && gameModeMonitor.isGamePackage(fgPkg)
        if (inGame && currentSettings.smartGameMode) {
            (application as? KotoApplication)?.localInferenceEngine?.onGameModeChanged(true)
        }
        val inExcluded = fgPkg != null && currentSettings.excludedPackages.contains(fgPkg)
        val onHome = fgPkg == null || gameModeMonitor.isDefaultLauncher(fgPkg)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndActive = nm != null && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL

        val prev = lastDecision
        lastDecision = AdaptiveBehaviorEvaluator.evaluate(
            settings = currentSettings,
            isHiddenByUser = isHiddenByUser,
            isScreenOn = isScreenOn,
            isInGame = inGame,
            isInExcludedApp = inExcluded,
            isOnHomeScreen = onHome,
            currentHour = hour,
            batteryPercent = batteryPercent,
            isDndActive = dndActive
        )

        if (!lastDecision.shouldShowMascot) {
            renderer.visibility = View.GONE
            chatWindow.hide()
            dismissContextMenu()
            dismissProactiveBubble()
            stopFrameLoop()
        } else {
            renderer.visibility = View.VISIBLE
            ensureFrameLoopRunning()
        }

        if (isScreenOn && !appMonitorScheduled) {
            scheduleAppMonitor()
        }

        if (prev.hideReason != lastDecision.hideReason) {
            updateNotification()
        }
        if (currentSkinSettings.autoByTimeOfDay) {
            applyActiveSkin(currentSkinSettings)
        }
    }

    private fun applyActiveSkin(skins: MascotSkinSettings) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val effectiveId = MascotSkinRules.resolveEffectiveSkinId(skins, hour)
        renderer.setActiveSkin(effectiveId, skins.customSkins)
        if (chatWindow.isShowing()) {
            chatWindow.updateSkinAvatar(renderer.getCurrentFrontBitmap())
        }
    }

    private fun persistPosition(x: Int, y: Int) {
        lifecycleScope.launch {
            (application as KotoApplication).settingsStore.saveMascotPosition(x, y)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_TOGGLE_VISIBILITY -> {
                isHiddenByUser = !isHiddenByUser
                reevaluateAdaptiveState(forcePkgCheck = true)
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
                    reevaluateAdaptiveState(forcePkgCheck = false)
                    movementController.paused = true
                    chatWindow.show(mp.x, mp.y, mp.width, skinAvatar = renderer.getCurrentFrontBitmap())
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
        val defaultX = (dm.widthPixels - sizePx - (18 * density).toInt()).coerceAtLeast(16)
        val defaultY = (dm.heightPixels * 0.56f).toInt()
        val initialX = if (currentSettings.savedPosX >= 0) {
            currentSettings.savedPosX.coerceIn(0, (dm.widthPixels - sizePx).coerceAtLeast(0))
        } else defaultX
        val initialY = if (currentSettings.savedPosY >= 0) {
            currentSettings.savedPosY.coerceIn(0, (dm.heightPixels - sizePx).coerceAtLeast(0))
        } else defaultY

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
            x = initialX
            y = initialY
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

    private fun showProactiveBubble(title: String, body: String) {
        dismissProactiveBubble()
        val mp = mascotParams ?: return
        if (!lastDecision.shouldShowMascot) return
        val dm = resources.displayMetrics
        val density = dm.density
        val bubbleW = (224 * density).toInt().coerceAtMost(dm.widthPixels - (32 * density).toInt())

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 20 * density
                setColor(0xE81C2128L.toInt())
                setStroke((1 * density).toInt(), 0x45FFFFFF)
            }
            elevation = 10 * density
            setPadding((12 * density).toInt(), (9 * density).toInt(), (12 * density).toInt(), (9 * density).toInt())
            setOnClickListener {
                dismissProactiveBubble()
                if (!chatWindow.isShowing()) {
                    movementController.paused = true
                    chatWindow.show(mp.x, mp.y, mp.width, skinAvatar = renderer.getCurrentFrontBitmap())
                }
            }
        }
        card.addView(TextView(this).apply {
            text = title
            setTextColor(0xFFE7ECF2L.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
        })
        card.addView(TextView(this).apply {
            text = body.take(110)
            setTextColor(0xFFB8C0CCL.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 2
        })

        val lp = WindowManager.LayoutParams(
            bubbleW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (mp.x - (bubbleW - mp.width) / 2).coerceIn(16, (dm.widthPixels - bubbleW - 16).coerceAtLeast(16))
            y = (mp.y - (74 * density).toInt()).coerceAtLeast((44 * density).toInt())
        }
        bubbleView = card
        runCatching { windowManager.addView(card, lp) }
        frameHandler.removeCallbacks(dismissBubbleRunnable)
        frameHandler.postDelayed(dismissBubbleRunnable, 6_500L)
    }

    private fun dismissProactiveBubble() {
        frameHandler.removeCallbacks(dismissBubbleRunnable)
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
    }

    private fun showContextMenu() {
        dismissContextMenu()
        val mp = mascotParams ?: return
        val dm = resources.displayMetrics
        val density = dm.density
        val menuW = (204 * density).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 20 * density
                setColor(0xEE1A1E24L.toInt())
                setStroke((1 * density).toInt(), 0x3AFFFFFF)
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
                persistPosition(nx, ny)
            },
            "Увеличить размер" to { updateScale(+0.14f) },
            "Уменьшить размер" to { updateScale(-0.14f) },
            "Скрыть на 5 минут" to {
                isHiddenByUser = true
                reevaluateAdaptiveState(forcePkgCheck = false)
                frameHandler.postDelayed(hideRestoreRunnable, 5 * 60_000L)
                updateNotification()
            },
            "Открыть виджеты" to {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(com.koto.companion.widgets.EXTRA_OPEN_WIDGETS, true)
                    }
                )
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
                setTextColor(if (label.startsWith("Отключить")) 0xFFE07A7AL.toInt() else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding((12 * density).toInt(), (9 * density).toInt(), (12 * density).toInt(), (9 * density).toInt())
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
            y = (mp.y - (290 * density).toInt()).coerceAtLeast((48 * density).toInt())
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
        val subtitle = lastDecision.hideReason ?: if (isHiddenByUser) "Маскот временно скрыт" else "Нажмите для чата · удерживайте для меню"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("Koto на рабочем столе")
            .setContentText(subtitle)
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
        stopFrameLoop()
        frameHandler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(systemStateReceiver) }
        dismissProactiveBubble()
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
        const val EXTRA_OPEN_WORKSPACE = "extra_open_workspace"
        const val EXTRA_OPEN_MODELS = "extra_open_models"
        const val EXTRA_OPEN_TOOLS = "extra_open_tools"
        const val EXTRA_OPEN_ATTACH = "extra_open_attach"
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
