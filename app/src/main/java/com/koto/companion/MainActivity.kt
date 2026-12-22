package com.koto.companion

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.DeviceCapabilityId
import com.koto.companion.domain.model.OnboardingLogic
import com.koto.companion.domain.tools.DeviceCapabilityChecker
import com.koto.companion.overlay.MascotOverlayService
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.ConfirmationSheetDialog
import com.koto.companion.ui.components.DockDestination
import com.koto.companion.ui.components.ExportJsonDialog
import com.koto.companion.ui.components.KotoBackdrop
import com.koto.companion.ui.components.LiquidGlassNavigation
import com.koto.companion.ui.screens.ChatScreen
import com.koto.companion.ui.screens.DeviceCapabilitiesScreen
import com.koto.companion.ui.screens.DiagnosticsScreen
import com.koto.companion.ui.screens.GlassPreviewScreen
import com.koto.companion.ui.screens.HomeCompanionScreen
import com.koto.companion.ui.screens.KotoToolDestination
import com.koto.companion.ui.screens.KotoWorkspaceScreen
import com.koto.companion.ui.screens.LocalModelsScreen
import com.koto.companion.ui.screens.OnboardingScreen
import com.koto.companion.ui.screens.ProviderDetailScreen
import com.koto.companion.ui.screens.ProvidersCatalogScreen
import com.koto.companion.ui.screens.SettingsMemoryScreen
import com.koto.companion.ui.screens.ToolsHubScreen
import com.koto.companion.ui.screens.WidgetStudioScreen
import com.koto.companion.ui.screens.WorkspaceScreen
import androidx.compose.runtime.CompositionLocalProvider
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.ui.glass.LiquidGlassBackdropProvider
import com.koto.companion.ui.glass.LiquidGlassQualityManager
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.glass.rememberLiquidGlassBackdropState
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.KotoTheme
import com.koto.companion.ui.viewmodel.KotoViewModel
import com.koto.companion.widgets.EXTRA_OPEN_WIDGETS

class MainActivity : ComponentActivity() {

    private val vm: KotoViewModel by viewModels()
    private val pendingOverlayIntent = mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingOverlayIntent.value = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val openWidgetsOnLaunch = intent?.getBooleanExtra(EXTRA_OPEN_WIDGETS, false) == true
        val openWorkspaceOnLaunch = intent?.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_WORKSPACE, false) == true
        val openModelsOnLaunch = intent?.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_MODELS, false) == true
        val openToolsOnLaunch = intent?.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_TOOLS, false) == true
        val openAttachOnLaunch = intent?.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_ATTACH, false) == true
        val initialTab = if (
            intent?.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_CHAT, false) == true || openAttachOnLaunch
        ) 1 else 0

        setContent {
            val themeMode by vm.themeMode.collectAsState()
            val glassSettings by vm.liquidGlassSettings.collectAsState()
            val pendingConfirm by vm.pendingConfirmation.collectAsState()
            val exportedJson by vm.exportedMemoryJson.collectAsState()
            val statusBanner by vm.statusBanner.collectAsState()
            val chatError by vm.chatError.collectAsState()
            val hardware by vm.deviceHardware.collectAsState()
            val isStreaming by vm.isStreaming.collectAsState()
            val localRuntime by vm.localRuntimeState.collectAsState()
            val onboardingVersion by vm.onboardingCompletedVersion.collectAsState()
            val incomingIntent by pendingOverlayIntent
            val context = LocalContext.current
            val density = LocalDensity.current

            KotoTheme(mode = themeMode, glassSettings = glassSettings) {
                val snackbarHostState = remember { SnackbarHostState() }
                var selectedTab by remember { mutableIntStateOf(initialTab) }
                var editingProvider by remember { mutableStateOf<AiProviderType?>(null) }
                var showWidgetStudio by remember { mutableStateOf(openWidgetsOnLaunch) }
                var showLocalModels by remember { mutableStateOf(openModelsOnLaunch) }
                var showKotoWorkspace by remember { mutableStateOf(openWorkspaceOnLaunch) }
                var showToolsHub by remember { mutableStateOf(openToolsOnLaunch) }
                var showDeviceCapabilities by remember { mutableStateOf(false) }
                var showOnboardingManual by remember { mutableStateOf(false) }
                var workspaceInitialSection by remember { mutableStateOf("tasks") }
                var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }

                val micLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) pendingMicAction?.invoke()
                    else vm.showStatus("Доступ к микрофону отклонён")
                    pendingMicAction = null
                }

                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    vm.showStatus(if (granted) "Уведомления разрешены" else "Уведомления не разрешены")
                }

                val cameraLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    vm.showStatus(if (granted) "Камера разрешена" else "Доступ к камере отклонён")
                }

                val photosLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    val anyGranted = results.values.any { it }
                    vm.showStatus(if (anyGranted) "Доступ к фото обновлён" else "Доступ к фото не выдан")
                }

                val assistantLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    vm.showStatus("Статус помощника по умолчанию обновлён")
                }

                val calendarLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { vm.refreshCalendar() }

                val safTreeLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    if (uri != null) {
                        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
                        vm.onSafTreePicked(uri)
                    }
                }

                val attachmentLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri -> if (uri != null) vm.attachUri(uri) }

                val docAnalysisLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        vm.attachUri(uri)
                        showToolsHub = false
                        selectedTab = 1
                        vm.showStatus("Документ прикреплён для анализа в чате")
                    }
                }

                val imageVisionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        vm.attachUri(uri)
                        showToolsHub = false
                        selectedTab = 1
                        vm.showStatus("Изображение прикреплено для распознавания")
                    }
                }

                val ggufImportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri -> if (uri != null) vm.importLocalModelFromSaf(uri) }

                val bgPhotoPickerLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickVisualMedia()
                ) { uri -> if (uri != null) vm.saveCustomBackgroundFromUri(uri) }

                var showGlassPreview by remember { mutableStateOf(false) }
                var showSkinsGallery by remember { mutableStateOf(false) }
                var showDiagnostics by remember { mutableStateOf(false) }

                val customSkinImportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri -> if (uri != null) vm.importCustomSkin(uri) }

                val clearOverlayScreens: () -> Unit = {
                    showGlassPreview = false
                    showDiagnostics = false
                    showSkinsGallery = false
                    showWidgetStudio = false
                    showLocalModels = false
                    showKotoWorkspace = false
                    showToolsHub = false
                    showDeviceCapabilities = false
                }

                val handleRequestCapability: (DeviceCapabilityId) -> Unit = { capId ->
                    when (capId) {
                        DeviceCapabilityId.SAF_FILES,
                        DeviceCapabilityId.DOCUMENT_EDIT,
                        DeviceCapabilityId.DELETE_WITH_CONFIRM -> safTreeLauncher.launch(null)
                        DeviceCapabilityId.OVERLAY -> runCatching {
                            context.startActivity(DeviceCapabilityChecker.buildOverlaySettingsIntent(context))
                        }.onFailure {
                            vm.showError("Не удалось открыть настройки оверлея на этой прошивке")
                        }
                        DeviceCapabilityId.MICROPHONE -> micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        DeviceCapabilityId.NOTIFICATIONS -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                runCatching {
                                    context.startActivity(DeviceCapabilityChecker.buildAppNotificationSettingsIntent(context))
                                }
                            }
                        }
                        DeviceCapabilityId.PHOTOS -> photosLauncher.launch(DeviceCapabilityChecker.photoPermissionsToRequest())
                        DeviceCapabilityId.CAMERA -> cameraLauncher.launch(Manifest.permission.CAMERA)
                        DeviceCapabilityId.DEFAULT_ASSISTANT -> {
                            val assistantIntent = DeviceCapabilityChecker.buildAssistantIntent(context)
                            if (assistantIntent != null) {
                                runCatching { assistantLauncher.launch(assistantIntent) }
                                    .onFailure { vm.showError("Прошивка заблокировала выбор помощника по умолчанию") }
                            } else {
                                vm.showStatus("Смена цифрового помощника не поддерживается на этой прошивке")
                            }
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    if (openAttachOnLaunch) {
                        attachmentLauncher.launch(arrayOf("image/*", "text/*", "application/pdf", "application/json"))
                    }
                }

                LaunchedEffect(incomingIntent) {
                    val next = incomingIntent ?: return@LaunchedEffect
                    pendingOverlayIntent.value = null
                    when {
                        next.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_ATTACH, false) -> {
                            clearOverlayScreens()
                            selectedTab = 1
                            attachmentLauncher.launch(arrayOf("image/*", "text/*", "application/pdf", "application/json"))
                        }
                        next.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_TOOLS, false) -> {
                            clearOverlayScreens()
                            showToolsHub = true
                        }
                        next.getBooleanExtra(EXTRA_OPEN_WIDGETS, false) -> {
                            clearOverlayScreens()
                            showWidgetStudio = true
                        }
                        next.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_WORKSPACE, false) -> {
                            clearOverlayScreens()
                            showKotoWorkspace = true
                        }
                        next.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_MODELS, false) -> {
                            clearOverlayScreens()
                            showLocalModels = true
                        }
                        next.getBooleanExtra(MascotOverlayService.EXTRA_OPEN_CHAT, false) -> {
                            clearOverlayScreens()
                            selectedTab = 1
                        }
                    }
                }

                val isOnboardingActive = showOnboardingManual || (
                    onboardingVersion >= 0 &&
                        OnboardingLogic.shouldShowOnboarding(onboardingVersion, SettingsStore.CURRENT_ONBOARDING_VERSION)
                    )

                LaunchedEffect(statusBanner, chatError) {
                    val msg = chatError ?: statusBanner
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        vm.clearBanner()
                    }
                }

                val requestMic: (() -> Unit) -> Unit = { action ->
                    pendingMicAction = action
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }

                val destinations = remember {
                    listOf(
                        DockDestination("Koto", Icons.Outlined.Pets),
                        DockDestination("Чат", Icons.Outlined.ChatBubbleOutline),
                        DockDestination("Дела", Icons.Outlined.FolderOpen),
                        DockDestination("ИИ", Icons.Outlined.Hub),
                        DockDestination("Опции", Icons.Outlined.Tune)
                    )
                }

                val isStreamingLocalLlm = isStreaming && localRuntime.loadedModelId != null
                val resolvedQuality = remember(glassSettings, hardware.thermalLevel, isStreamingLocalLlm, themeMode) {
                    LiquidGlassQualityManager.currentQuality(
                        settings = glassSettings,
                        thermalLevel = hardware.thermalLevel,
                        isStreamingLocalLlm = isStreamingLocalLlm,
                        isAmoledTheme = themeMode == AppThemeMode.AMOLED
                    )
                }
                val backdropState = rememberLiquidGlassBackdropState(
                    quality = resolvedQuality,
                    thermalLevel = hardware.thermalLevel,
                    isStreamingLocalLlm = isStreamingLocalLlm
                )

                // Single source of truth for WindowInsets — zero double application!
                val imeBottomPx = WindowInsets.ime.getBottom(density)
                val isImeOpen = ChatInsetsMath.isImeOpen(imeBottomPx)
                val navBarBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val dockVisible = !isImeOpen && !isOnboardingActive
                val fallbackDockReserveDp = ChatInsetsMath.dockReserveDp(navBarBottomDp.value.toInt(), dockVisible)
                val effectiveDockHeightDp = if (dockVisible && backdropState.measuredDockHeightDp > 0f) {
                    maxOf(backdropState.measuredDockHeightDp, fallbackDockReserveDp.toFloat())
                } else {
                    fallbackDockReserveDp.toFloat()
                }
                val snackbarBottomDp = if (isImeOpen) KotoSpacing.sm else {
                    effectiveDockHeightDp.dp + KotoSpacing.xs
                }

                CompositionLocalProvider(LocalMeasuredDockHeightDp provides effectiveDockHeightDp) {
                    Scaffold(
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier
                                    .imePadding()
                                    .padding(horizontal = KotoSpacing.md, vertical = KotoSpacing.sm)
                                    .padding(bottom = snackbarBottomDp)
                            )
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                        ) {
                            // CRITICAL: KotoBackdrop (real wallpaper + contrast veil) is NOW INSIDE
                            // backdropContent so the shared GraphicsLayer records BOTH wallpaper AND
                            // scrolling UI content — floating glass controls genuinely refract it!
                            LiquidGlassBackdropProvider(
                                backdropState = backdropState,
                                backdropContent = {
                                    KotoBackdrop {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .statusBarsPadding()
                                        ) {
                                            when {
                                                isOnboardingActive -> OnboardingScreen(
                                                    vm = vm,
                                                    onRequestCapability = handleRequestCapability,
                                                    onFinish = {
                                                        showOnboardingManual = false
                                                        vm.completeOnboarding()
                                                    }
                                                )
                                                showDeviceCapabilities -> DeviceCapabilitiesScreen(
                                                    vm = vm,
                                                    onRequestCapability = handleRequestCapability,
                                                    onOpenOnboarding = {
                                                        showDeviceCapabilities = false
                                                        showOnboardingManual = true
                                                    },
                                                    onBack = { showDeviceCapabilities = false }
                                                )
                                                showToolsHub -> ToolsHubScreen(
                                                    vm = vm,
                                                    onOpenTool = { destination ->
                                                        when (destination) {
                                                            KotoToolDestination.FILES -> {
                                                                showToolsHub = false
                                                                workspaceInitialSection = "files"
                                                                selectedTab = 2
                                                            }
                                                            KotoToolDestination.DEVICE_CAPABILITIES -> {
                                                                showToolsHub = false
                                                                showDeviceCapabilities = true
                                                            }
                                                            KotoToolDestination.WIDGETS -> {
                                                                showToolsHub = false
                                                                showWidgetStudio = true
                                                            }
                                                            KotoToolDestination.PROJECTS -> {
                                                                showToolsHub = false
                                                                showKotoWorkspace = true
                                                            }
                                                            KotoToolDestination.DOCUMENT_ANALYSIS -> {
                                                                docAnalysisLauncher.launch(
                                                                    arrayOf("text/*", "application/pdf", "application/json", "text/markdown")
                                                                )
                                                            }
                                                            KotoToolDestination.IMAGE_VISION -> {
                                                                imageVisionLauncher.launch(arrayOf("image/*"))
                                                            }
                                                            KotoToolDestination.AUTOMATIONS -> {
                                                                showToolsHub = false
                                                                workspaceInitialSection = "automations"
                                                                selectedTab = 2
                                                            }
                                                            KotoToolDestination.REMINDERS -> {
                                                                showToolsHub = false
                                                                workspaceInitialSection = "tasks"
                                                                selectedTab = 2
                                                            }
                                                            KotoToolDestination.MEMORY -> {
                                                                showToolsHub = false
                                                                selectedTab = 4
                                                            }
                                                            KotoToolDestination.LOCAL_DIAGNOSTICS -> {
                                                                showToolsHub = false
                                                                showDiagnostics = true
                                                            }
                                                            KotoToolDestination.AGENT_HISTORY -> {
                                                                showToolsHub = false
                                                                workspaceInitialSection = "history"
                                                                selectedTab = 2
                                                            }
                                                        }
                                                    },
                                                    onBack = { showToolsHub = false }
                                                )
                                                showGlassPreview -> GlassPreviewScreen(
                                                    vm = vm,
                                                    onBack = { showGlassPreview = false }
                                                )
                                                showDiagnostics -> DiagnosticsScreen(
                                                    vm = vm,
                                                    onBack = { showDiagnostics = false }
                                                )
                                                showSkinsGallery -> com.koto.companion.ui.screens.SkinsGalleryScreen(
                                                    vm = vm,
                                                    onImportCustomSkin = {
                                                        customSkinImportLauncher.launch(
                                                            arrayOf("image/png", "image/webp", "application/zip", "application/x-zip-compressed", "*/*")
                                                        )
                                                    },
                                                    onBack = { showSkinsGallery = false }
                                                )
                                                showWidgetStudio -> WidgetStudioScreen(vm = vm)
                                                showLocalModels -> LocalModelsScreen(
                                                    vm = vm,
                                                    onImportGguf = { ggufImportLauncher.launch(arrayOf("*/*")) },
                                                    onBack = { showLocalModels = false }
                                                )
                                                showKotoWorkspace -> KotoWorkspaceScreen(
                                                    vm = vm,
                                                    onPickWorkspaceFolder = { safTreeLauncher.launch(null) },
                                                    onBack = { showKotoWorkspace = false }
                                                )
                                                selectedTab == 0 -> HomeCompanionScreen(
                                                    vm = vm,
                                                    onOpenChat = { selectedTab = 1 },
                                                    onOpenTools = {
                                                        workspaceInitialSection = "tasks"
                                                        selectedTab = 2
                                                    },
                                                    onOpenWidgets = { showWidgetStudio = true },
                                                    onOpenModels = { showLocalModels = true },
                                                    onOpenWorkspace = { showKotoWorkspace = true },
                                                    onOpenSettings = { selectedTab = 4 },
                                                    onOpenGlassPreview = { showGlassPreview = true },
                                                    onOpenSkins = { showSkinsGallery = true },
                                                    onOpenToolsHub = { showToolsHub = true },
                                                    onOpenDeviceCapabilities = { showDeviceCapabilities = true },
                                                    onRequestMic = requestMic,
                                                    onSendQuickPrompt = { prompt ->
                                                        vm.sendMessage(prompt)
                                                        selectedTab = 1
                                                    }
                                                )
                                                selectedTab == 1 -> ChatScreen(
                                                    vm = vm,
                                                    isImeOpen = isImeOpen,
                                                    dockVisible = dockVisible,
                                                    onPickAttachment = {
                                                        attachmentLauncher.launch(arrayOf("image/*", "text/*", "application/pdf", "application/json"))
                                                    },
                                                    onRequestMic = requestMic
                                                )
                                                selectedTab == 2 -> WorkspaceScreen(
                                                    vm = vm,
                                                    initialSection = workspaceInitialSection,
                                                    onPickSafFolder = { safTreeLauncher.launch(null) },
                                                    onRequestCalendar = {
                                                        calendarLauncher.launch(
                                                            arrayOf(
                                                                Manifest.permission.READ_CALENDAR,
                                                                Manifest.permission.WRITE_CALENDAR
                                                            )
                                                        )
                                                    }
                                                )
                                                selectedTab == 3 -> {
                                                    val detail = editingProvider
                                                    if (detail != null) {
                                                        ProviderDetailScreen(
                                                            provider = detail,
                                                            vm = vm,
                                                            onBack = { editingProvider = null }
                                                        )
                                                    } else {
                                                        ProvidersCatalogScreen(
                                                            vm = vm,
                                                            onSelectProvider = { editingProvider = it },
                                                            onOpenLocalModels = { showLocalModels = true },
                                                            onImportGguf = { ggufImportLauncher.launch(arrayOf("*/*")) }
                                                        )
                                                    }
                                                }
                                                else -> SettingsMemoryScreen(
                                                    vm = vm,
                                                    onPickCustomBackground = {
                                                        bgPhotoPickerLauncher.launch(
                                                            androidx.activity.result.PickVisualMediaRequest(
                                                                ActivityResultContracts.PickVisualMedia.ImageOnly
                                                            )
                                                        )
                                                    },
                                                    onOpenGlassPreview = { showGlassPreview = true },
                                                    onOpenDiagnostics = { showDiagnostics = true },
                                                    onOpenDeviceCapabilities = { showDeviceCapabilities = true }
                                                )
                                            }
                                        }
                                    }
                                },
                                overlayContent = {
                                    LiquidGlassNavigation(
                                        destinations = destinations,
                                        selectedIndex = selectedTab,
                                        visible = dockVisible,
                                        onSelect = {
                                            clearOverlayScreens()
                                            if (it != 3) editingProvider = null
                                            selectedTab = it
                                        },
                                        onMeasuredHeightDp = { h ->
                                            if (h > 0f && kotlin.math.abs(backdropState.measuredDockHeightDp - h) > 0.5f) {
                                                backdropState.measuredDockHeightDp = h
                                            }
                                        },
                                        modifier = Modifier.align(Alignment.BottomCenter)
                                    )
                                }
                            )
                        }
                    }
                }

                pendingConfirm?.let { confirm ->
                    ConfirmationSheetDialog(
                        pending = confirm,
                        onConfirm = { vm.confirmPendingAction() },
                        onDismiss = { vm.dismissConfirmation() }
                    )
                }

                exportedJson?.let { jsonDump ->
                    ExportJsonDialog(
                        jsonText = jsonDump,
                        onDismiss = { vm.clearExportDialog() },
                        onShare = { text ->
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    },
                                    "Экспорт памяти Koto"
                                )
                            )
                        }
                    )
                }
            }
        }
    }
}
