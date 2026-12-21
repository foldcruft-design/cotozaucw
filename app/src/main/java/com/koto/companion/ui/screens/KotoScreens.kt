package com.koto.companion.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koto.companion.data.local.AgentRunEntity
import com.koto.companion.data.local.MemoryEntryEntity
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.data.localai.LocalModelCatalog
import com.koto.companion.data.localai.ModelPurpose
import com.koto.companion.data.localai.VisionCapabilityHelper
import com.koto.companion.domain.model.AgentStepStatus
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.LiquidGlassSettings
import com.koto.companion.domain.model.MascotState
import com.koto.companion.ui.glass.LiquidGlassQualityResolver
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.domain.model.MemoryCategory
import com.koto.companion.domain.model.ResponseStyle
import com.koto.companion.domain.model.WalkFrequency
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.KotoExpandableSection
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoPrimaryButton
import com.koto.companion.ui.components.KotoRichMessage
import com.koto.companion.ui.components.KotoSecondaryButton
import com.koto.companion.ui.components.KotoSegmentedBar
import com.koto.companion.ui.components.KotoStatusIndicator
import com.koto.companion.ui.components.LiquidGlassChatBubble
import com.koto.companion.ui.components.LiquidGlassDropdown
import com.koto.companion.ui.components.LiquidGlassSlider
import com.koto.companion.ui.components.LiquidGlassSurface
import com.koto.companion.ui.components.LiquidGlassSwitch
import com.koto.companion.ui.components.LiquidGlassTextField
import com.koto.companion.ui.components.ModelBrandGlassContainer
import com.koto.companion.ui.components.ModelBrandIconResolver
import com.koto.companion.ui.components.ModelCard
import com.koto.companion.ui.components.ModelCardData
import com.koto.companion.ui.mascot.KotoMascotView
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeCompanionScreen(
    vm: KotoViewModel,
    onOpenChat: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenModels: () -> Unit = {},
    onOpenWorkspace: () -> Unit = {}
) {
    val context = LocalContext.current
    val g = LocalKotoGlass.current
    val mascotState by vm.mascotState.collectAsState()
    val isSpeaking by vm.voiceEngine.isSpeaking.collectAsState()
    val overlay by vm.overlaySettings.collectAsState()
    val agentSnap by vm.agentSnapshot.collectAsState()
    val activeProvider by vm.activeProvider.collectAsState()
    val canDraw = Settings.canDrawOverlays(context)

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val dockBottom = maxOf(measuredDockDp.dp, navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp) + KotoSpacing.lg

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = KotoSpacing.lg + 4.dp, end = KotoSpacing.lg + 4.dp, top = KotoSpacing.lg, bottom = dockBottom),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Minimal top row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Koto",
                    style = MaterialTheme.typography.displaySmall,
                    color = g.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
                KotoStatusIndicator(
                    label = if (agentSnap.isRunning) agentSnap.statusLabel else mascotState.label,
                    active = overlay.enabled || agentSnap.isRunning
                )
            }
        }

        // Open, borderless interactive stage centered on Koto
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(310.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(g.ambientGlow, Color.Transparent),
                            radius = 480f
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                KotoMascotView(
                    state = mascotState,
                    isSpeaking = isSpeaking,
                    agentProgress = if (agentSnap.isRunning) agentSnap.progress else null,
                    batterySaver = overlay.batterySaver,
                    size = 264.dp,
                    onTap = { vm.onMascotTap() },
                    onPet = { vm.onMascotPet() }
                )
            }
        }

        // Quiet subtitle — zero technical clutter
        item {
            Text(
                text = if (overlay.enabled) "Живёт на рабочем столе · ${activeProvider.displayName}"
                else "Нажмите или погладьте · ${activeProvider.displayName}",
                style = MaterialTheme.typography.bodyMedium,
                color = g.textSecondary,
                maxLines = 2
            )
        }

        // Primary action: Launch Koto onto Android Desktop
        item {
            KotoPrimaryButton(
                text = when {
                    !canDraw -> "Разрешить поверх экрана"
                    overlay.enabled -> "Остановить на рабочем столе"
                    else -> "Запустить на рабочем столе"
                },
                icon = Icons.Outlined.Layers,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (!canDraw) {
                        openOverlayPermissionSettings(context)
                    } else {
                        vm.updateOverlaySettings(overlay.copy(enabled = !overlay.enabled))
                    }
                }
            )
        }

        // Compact 4-action row with zero word wrapping
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KotoSecondaryButton(
                    text = "Чат",
                    icon = Icons.Outlined.ChatBubbleOutline,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenChat
                )
                KotoSecondaryButton(
                    text = "Задачи",
                    icon = Icons.Outlined.AutoMode,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenTools
                )
            }
        }

        item {
            KotoSecondaryButton(
                text = "Виджеты Koto Glass",
                icon = Icons.Outlined.Widgets,
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenWidgets
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KotoSecondaryButton(
                    text = "Модели",
                    icon = Icons.Outlined.Layers,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenModels
                )
                KotoSecondaryButton(
                    text = "Workspace",
                    icon = Icons.Outlined.FolderOpen,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenWorkspace
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KotoSecondaryButton(
                    text = if (mascotState == MascotState.SLEEP) "Разбудить" else "Сон",
                    icon = Icons.Outlined.Nightlight,
                    active = mascotState == MascotState.SLEEP,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        vm.setMascotState(
                            if (mascotState == MascotState.SLEEP) MascotState.WAKE else MascotState.SLEEP,
                            if (mascotState == MascotState.SLEEP) 1400 else null
                        )
                    }
                )
                KotoSecondaryButton(
                    text = "Размер ${(overlay.scale * 100).toInt()}%",
                    icon = Icons.Outlined.ZoomIn,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val nextScale = when {
                            overlay.scale < 0.90f -> 1.0f
                            overlay.scale < 1.15f -> 1.25f
                            else -> 0.78f
                        }
                        vm.updateOverlaySettings(overlay.copy(scale = nextScale))
                    }
                )
            }
        }
    }
}

@Composable
fun ChatScreen(
    vm: KotoViewModel,
    isImeOpen: Boolean = false,
    dockVisible: Boolean = true,
    onPickAttachment: () -> Unit,
    onRequestMic: (() -> Unit) -> Unit
) {
    val g = LocalKotoGlass.current
    val clipboard = LocalClipboardManager.current
    val messages by vm.currentMessages.collectAsState()
    val isStreaming by vm.isStreaming.collectAsState()
    val streamingText by vm.streamingText.collectAsState()
    val isSpeaking by vm.voiceEngine.isSpeaking.collectAsState()
    val isListening by vm.voiceEngine.isListening.collectAsState()
    val voiceSettings by vm.voiceSettings.collectAsState()
    val pendingAttachment by vm.pendingAttachment.collectAsState()
    val attachmentVisionWarning by vm.attachmentVisionWarning.collectAsState()
    val mascotState by vm.mascotState.collectAsState()
    val activeModelLabel by vm.activeModelLabel.collectAsState()
    val localAiSettings by vm.localAiSettings.collectAsState()
    val localRuntimeState by vm.localRuntimeState.collectAsState()
    val agentSnap by vm.agentSnapshot.collectAsState()

    var input by remember { mutableStateOf("") }
    var copiedMsgId by remember { mutableStateOf<Long?>(null) }
    var showGenSettings by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, streamingText?.length) {
        val total = messages.size + (if (streamingText != null) 1 else 0)
        if (total > 0) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val nearBottom = total - lastVisible <= 3 || listState.firstVisibleItemIndex == 0
            if (nearBottom) {
                runCatching { listState.animateScrollToItem(total - 1) }
            }
        }
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val dockNoNavDp = if (dockVisible && !isImeOpen) {
        val fallbackDockDp = (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2 + 8).dp
        val fromMeasured = (measuredDockDp.dp - navBarBottom + 6.dp).coerceAtLeast(0.dp)
        maxOf(fromMeasured, fallbackDockDp)
    } else 0.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .then(if (!isImeOpen) Modifier.navigationBarsPadding() else Modifier)
            .padding(
                start = KotoSpacing.md,
                end = KotoSpacing.md,
                top = KotoSpacing.sm,
                bottom = if (isImeOpen) ChatInsetsMath.INPUT_ABOVE_IME_GAP_DP.dp else dockNoNavDp
            )
    ) {
        // Compact optical Liquid Glass header with mascot, real active model & expandable settings
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 22.dp,
            enableBlurLayer = true,
            padding = PaddingValues(horizontal = KotoSpacing.md, vertical = KotoSpacing.sm)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KotoMascotView(
                    state = mascotState,
                    isSpeaking = isSpeaking,
                    agentProgress = if (agentSnap.isRunning) agentSnap.progress else null,
                    size = 46.dp,
                    onTap = { vm.onMascotTap() }
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Koto",
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when {
                        agentSnap.isRunning -> agentSnap.statusLabel
                        localRuntimeState.isThinkingPhase && isStreaming -> "Рассуждает… · $activeModelLabel"
                        isStreaming && localRuntimeState.lastDecodeTokPerSec > 0.1 ->
                            "${"%.1f".format(Locale.US, localRuntimeState.lastDecodeTokPerSec)} tok/s · $activeModelLabel"
                        else -> activeModelLabel
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { showGenSettings = !showGenSettings },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Outlined.Tune,
                        contentDescription = "Параметры ответа",
                        tint = if (showGenSettings || localAiSettings.enableThinking) g.textPrimary else g.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = {
                        vm.updateVoiceSettings(voiceSettings.copy(ttsEnabled = !voiceSettings.ttsEnabled))
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        if (voiceSettings.ttsEnabled) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff,
                        contentDescription = "Озвучка",
                        tint = g.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                KotoSecondaryButton(text = "Новый", onClick = { vm.startNewConversation() })
            }
            AnimatedVisibility(visible = showGenSettings) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = KotoSpacing.sm)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(KotoSpacing.xs + 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val thinkOn = localAiSettings.enableThinking
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (thinkOn) g.buttonPrimaryBg else g.buttonSubtleBg,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { vm.setEnableThinking(!thinkOn) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = KotoSpacing.sm, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(KotoSpacing.xs)
                            ) {
                                Icon(
                                    Icons.Outlined.Psychology,
                                    contentDescription = "Глубокое мышление",
                                    tint = if (thinkOn) g.buttonPrimaryFg else g.textSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (thinkOn) "Мышление: Вкл" else "Мышление: Выкл",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (thinkOn) g.buttonPrimaryFg else g.textSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        ResponseStyle.entries.forEach { st ->
                            val selected = localAiSettings.responseStyle == st
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) g.buttonPrimaryBg else g.buttonSubtleBg,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { vm.setResponseStyle(st) }
                            ) {
                                Text(
                                    text = st.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) g.buttonPrimaryFg else g.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = KotoSpacing.sm, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        // Live Agent plan & execution progress card
        AnimatedVisibility(visible = agentSnap.steps.isNotEmpty() || agentSnap.isRunning) {
            KotoGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                cornerRadius = 18.dp,
                strong = true,
                padding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = agentSnap.statusLabel.ifBlank { "План действий" },
                        style = MaterialTheme.typography.labelMedium,
                        color = g.textPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (agentSnap.isRunning) {
                        Text(
                            "Прервать",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.danger,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { vm.stopStreaming() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    } else {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Скрыть план",
                            tint = g.textTertiary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { vm.agentEngine.clearSummary() }
                        )
                    }
                }
                if (agentSnap.isRunning) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { agentSnap.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                        color = g.oliveAccent,
                        trackColor = g.oliveSoft
                    )
                }
                if (agentSnap.steps.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    agentSnap.steps.forEach { st ->
                        val mark = when (st.status) {
                            AgentStepStatus.VERIFIED -> "✓"
                            AgentStepStatus.FAILED -> "✕"
                            AgentStepStatus.CANCELLED -> "–"
                            AgentStepStatus.AWAITING_CONFIRM -> "?"
                            AgentStepStatus.RUNNING -> "…"
                            AgentStepStatus.PENDING -> "·"
                        }
                        Text(
                            text = "$mark  ${st.step.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (st.status == AgentStepStatus.FAILED) g.danger else g.textSecondary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                agentSnap.pendingStepConfirmation?.let { pending ->
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KotoPrimaryButton(
                            text = "Выполнить",
                            modifier = Modifier.weight(1f),
                            onClick = { vm.agentEngine.approveConfirmation() }
                        )
                        KotoSecondaryButton(
                            text = "Отменить",
                            modifier = Modifier.weight(1f),
                            onClick = { vm.agentEngine.declineConfirmation() }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Readable rich message list with auto-scroll
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty() && streamingText == null) {
                item {
                    KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Напишите задачу или вопрос", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Например: «создай заметку план на завтра», «добавь задачу купить молоко», «таймер 15 минут», «построй график y = sin(x)» или любой вопрос по математике, коду и тексту.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = g.textSecondary
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                val isErrorMsg = msg.isError || msg.messageKind == com.koto.companion.data.ai.MessageKind.ERROR
                AnimatedVisibility(visible = true, enter = fadeIn()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                    ) {
                        LiquidGlassChatBubble(
                            isUser = isUser,
                            isError = isErrorMsg,
                            modifier = if (isUser) Modifier.widthIn(max = 310.dp) else Modifier.fillMaxWidth()
                        ) {
                            KotoRichMessage(
                                markdown = msg.content,
                                isStreaming = false,
                                isUserBubble = isUser,
                                textColor = when {
                                    isUser -> g.buttonPrimaryFg
                                    isErrorMsg -> g.danger
                                    else -> g.textPrimary
                                }
                            )
                            msg.attachmentName?.let { att ->
                                Spacer(Modifier.height(KotoSpacing.xs))
                                Text(
                                    text = "Файл: $att",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUser) g.buttonPrimaryFg.copy(alpha = 0.72f) else g.textSecondary
                                )
                            }
                        }
                        if (!isUser && msg.content.isNotBlank() && !isErrorMsg) {
                            Spacer(Modifier.height(3.dp))
                            Row(
                                modifier = Modifier.padding(start = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val metaParts = buildList {
                                    if (msg.modelName.isNotBlank()) add(msg.modelName)
                                    if (msg.tokensPerSec > 0.1) add("${"%.1f".format(Locale.US, msg.tokensPerSec)} tok/s")
                                }
                                if (metaParts.isNotEmpty()) {
                                    Text(
                                        text = metaParts.joinToString(" · "),
                                        fontSize = 10.sp,
                                        color = g.textTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 170.dp)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            clipboard.setText(AnnotatedString(msg.content))
                                            copiedMsgId = msg.id
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.ContentCopy,
                                        contentDescription = "Копировать",
                                        tint = if (copiedMsgId == msg.id) g.oliveAccent else g.textTertiary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        if (copiedMsgId == msg.id) "Ок" else "Копир.",
                                        fontSize = 10.sp,
                                        color = if (copiedMsgId == msg.id) g.oliveAccent else g.textTertiary
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { vm.voiceEngine.speak(msg.content) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.VolumeUp,
                                        contentDescription = "Озвучить",
                                        tint = g.textTertiary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text("Озвуч.", fontSize = 10.sp, color = g.textTertiary)
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { vm.regenerateMessage(msg) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Refresh,
                                        contentDescription = "Повторить",
                                        tint = g.textTertiary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text("Повтор", fontSize = 10.sp, color = g.textTertiary)
                                }
                            }
                        }
                    }
                }
            }
            streamingText?.let { live ->
                item(key = "streaming_draft") {
                    LiquidGlassChatBubble(
                        isUser = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (live.isEmpty()) {
                            val waitLabel = if (localRuntimeState.isThinkingPhase) {
                                "Анализирую запрос…"
                            } else {
                                "Формирую ответ…"
                            }
                            Text(
                                text = waitLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                color = g.textSecondary
                            )
                        } else {
                            KotoRichMessage(
                                markdown = live,
                                isStreaming = true,
                                textColor = g.textPrimary
                            )
                        }
                    }
                }
            }
        }

        attachmentVisionWarning?.let { warn ->
            Spacer(Modifier.height(6.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = g.danger.copy(alpha = 0.12f)
            ) {
                Text(
                    text = warn,
                    style = MaterialTheme.typography.labelSmall,
                    color = g.danger,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        pendingAttachment?.let { att ->
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Вложение: ${att.displayName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = g.textSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { vm.removeAttachment() }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Убрать", tint = g.textSecondary)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Optical Liquid Glass expandable input capsule
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            strong = true,
            enableBlurLayer = true,
            padding = PaddingValues(horizontal = KotoSpacing.xs + 2.dp, vertical = KotoSpacing.xs + 2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(onClick = onPickAttachment, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.AttachFile, contentDescription = "Файл", tint = g.textSecondary, modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = {
                        if (isListening) vm.voiceEngine.stopListening()
                        else onRequestMic { vm.voiceEngine.startListening { input = it } }
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        if (isListening) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                        contentDescription = "Голос",
                        tint = if (isListening) g.textPrimary else g.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                LiquidGlassTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = "Сообщение…",
                    minLines = 1,
                    maxLines = 6,
                    contentPadding = PaddingValues(horizontal = KotoSpacing.xs, vertical = KotoSpacing.sm),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(KotoSpacing.xs))
                val busy = isStreaming || agentSnap.isRunning
                AnimatedContent(
                    targetState = busy,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "sendStop"
                ) { generating ->
                    if (generating) {
                        Surface(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { vm.stopStreaming() },
                            shape = CircleShape,
                            color = g.dangerSoft
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.StopCircle, contentDescription = "Стоп", tint = g.danger, modifier = Modifier.size(20.dp))
                            }
                        }
                    } else {
                        val canSend = input.isNotBlank() || pendingAttachment != null
                        Surface(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable(enabled = canSend) {
                                    vm.sendMessage(input)
                                    input = ""
                                },
                            shape = CircleShape,
                            color = if (canSend) g.buttonPrimaryBg else g.buttonSubtleBg
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = "Отправить",
                                    tint = if (canSend) g.buttonPrimaryFg else g.textTertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProvidersCatalogScreen(
    vm: KotoViewModel,
    onSelectProvider: (AiProviderType) -> Unit,
    onOpenLocalModels: () -> Unit = {},
    onImportGguf: () -> Unit = {}
) {
    val g = LocalKotoGlass.current
    val catalog by vm.providerCatalog.collectAsState()
    val favoriteIds by vm.favoriteModelIds.collectAsState()
    val storedLocal by vm.localModels.collectAsState()
    val localRuntime by vm.localRuntimeState.collectAsState()

    var section by remember { mutableStateOf("CLOUD") }
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") }
    var sortMode by remember { mutableStateOf("NAME") }

    val storedById = remember(storedLocal) { storedLocal.associateBy { it.id } }

    val filteredCloud = remember(catalog, searchQuery, filterMode, sortMode, favoriteIds) {
        val q = searchQuery.trim().lowercase()
        val base = catalog.filter { item ->
            when (filterMode) {
                "FAV" -> favoriteIds.contains("cloud_${item.type.name}")
                "READY" -> item.configured
                else -> true
            }
        }.filter { item ->
            q.isEmpty() ||
                item.type.displayName.lowercase().contains(q) ||
                item.model.lowercase().contains(q) ||
                item.type.defaultModelHint.lowercase().contains(q)
        }
        when (sortMode) {
            "FAV" -> base.sortedByDescending { if (favoriteIds.contains("cloud_${it.type.name}")) 1 else 0 }
            "READY" -> base.sortedByDescending { if (it.isActive) 2 else if (it.configured) 1 else 0 }
            else -> base.sortedBy { it.type.displayName }
        }
    }

    val filteredLocal = remember(searchQuery, filterMode, sortMode, favoriteIds, storedById) {
        val q = searchQuery.trim().lowercase()
        val base = LocalModelCatalog.entries.filter { spec ->
            when (filterMode) {
                "FAV" -> favoriteIds.contains(spec.id)
                "READY" -> storedById[spec.id]?.status == "READY"
                "CODING" -> spec.purpose == ModelPurpose.CODING
                "COMPACT" -> spec.estimatedRamMb <= 3200L
                else -> true
            }
        }.filter { spec ->
            q.isEmpty() ||
                spec.displayName.lowercase().contains(q) ||
                spec.family.lowercase().contains(q) ||
                spec.developer.lowercase().contains(q) ||
                spec.shortNote.lowercase().contains(q)
        }
        when (sortMode) {
            "SIZE" -> base.sortedBy { it.fileSizeBytes }
            "SPEED" -> base.sortedByDescending { storedById[it.id]?.benchTokPerSec ?: 0.0 }
            "FAV" -> base.sortedByDescending { if (favoriteIds.contains(it.id)) 1 else 0 }
            else -> base.sortedBy { it.displayName }
        }
    }

    val filteredUserImported = remember(storedLocal, searchQuery, filterMode, sortMode, favoriteIds) {
        val q = searchQuery.trim().lowercase()
        val base = storedLocal.filter { it.isUserImported }.filter { entity ->
            when (filterMode) {
                "FAV" -> favoriteIds.contains(entity.id)
                "READY" -> entity.status == "READY"
                "CODING" -> entity.displayName.lowercase().contains("coder") || entity.displayName.lowercase().contains("code")
                "COMPACT" -> entity.ramEstimateMb <= 3200L
                else -> true
            }
        }.filter { entity ->
            q.isEmpty() ||
                entity.displayName.lowercase().contains(q) ||
                entity.quantization.lowercase().contains(q)
        }
        when (sortMode) {
            "SIZE" -> base.sortedBy { it.fileSizeBytes }
            "SPEED" -> base.sortedByDescending { it.benchTokPerSec }
            "FAV" -> base.sortedByDescending { if (favoriteIds.contains(it.id)) 1 else 0 }
            else -> base.sortedBy { it.displayName }
        }
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val dockBottom = maxOf(measuredDockDp.dp, navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp) + KotoSpacing.lg

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = KotoSpacing.lg, end = KotoSpacing.lg, top = KotoSpacing.lg, bottom = dockBottom),
        verticalArrangement = Arrangement.spacedBy(KotoSpacing.md)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Модели ИИ", style = MaterialTheme.typography.headlineMedium, color = g.textPrimary)
                    Text(
                        if (section == "CLOUD") "Облачные провайдеры и API-ключи"
                        else "Офлайн GGUF-модели на устройстве",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary
                    )
                }
                LiquidGlassDropdown(
                    label = "",
                    selectedText = when (sortMode) {
                        "SIZE" -> "Размер"
                        "SPEED" -> "Скорость"
                        "READY" -> "Статус"
                        "FAV" -> "Избр."
                        else -> "Имя"
                    },
                    options = if (section == "CLOUD") {
                        listOf("NAME" to "По имени", "READY" to "По статусу", "FAV" to "Избранные")
                    } else {
                        listOf("NAME" to "По имени", "SIZE" to "По размеру", "SPEED" to "По скорости", "FAV" to "Избранные")
                    },
                    onSelect = { sortMode = it }
                )
            }
        }

        item {
            KotoSegmentedBar(
                items = listOf("CLOUD" to "Облако", "LOCAL" to "Локально"),
                selectedId = section,
                onSelect = {
                    section = it
                    filterMode = "ALL"
                }
            )
        }

        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                padding = PaddingValues(KotoSpacing.xs)
            ) {
                LiquidGlassTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Поиск модели или провайдера…",
                    singleLine = true,
                    maxLines = 1,
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = g.textTertiary, modifier = Modifier.size(18.dp))
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            val filters = if (section == "CLOUD") {
                listOf("ALL" to "Все", "FAV" to "★", "READY" to "Подкл.")
            } else {
                listOf("ALL" to "Все", "FAV" to "★", "READY" to "Готовые", "COMPACT" to "Лёгкие", "CODING" to "Код")
            }
            KotoSegmentedBar(
                items = filters,
                selectedId = filterMode,
                onSelect = { filterMode = it }
            )
        }

        if (section == "LOCAL") {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KotoSpacing.sm)
                ) {
                    KotoPrimaryButton(
                        text = "Менеджер llama.cpp",
                        icon = Icons.Outlined.Memory,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenLocalModels
                    )
                    KotoSecondaryButton(
                        text = "Импорт .gguf",
                        icon = Icons.Outlined.FileUpload,
                        onClick = onImportGguf
                    )
                }
            }
            if (filteredUserImported.isNotEmpty()) {
                item {
                    Text(
                        "Импортированные модели (${filteredUserImported.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary
                    )
                }
                items(filteredUserImported, key = { "imp_${it.id}" }) { entity ->
                    val isLoaded = localRuntime.loadedModelId == entity.id
                    ModelCard(
                        data = ModelCardData(
                            id = entity.id,
                            title = entity.displayName,
                            subtitle = "Пользовательская GGUF",
                            brandKey = ModelBrandIconResolver.resolveKeyForLocalModel(
                                family = "",
                                developer = "",
                                displayName = entity.displayName,
                                isUserImported = true
                            ),
                            quantizationLabel = entity.quantization,
                            fileSizeLabel = LocalModelCatalog.formatSize(entity.fileSizeBytes),
                            ramEstimateLabel = "~${entity.ramEstimateMb} МБ RAM",
                            measuredTokPerSec = entity.benchTokPerSec,
                            statusBadge = if (isLoaded) "Используется" else "Готова",
                            statusIsActive = isLoaded || entity.status == "READY",
                            isFavorite = favoriteIds.contains(entity.id),
                            isHighlighted = isLoaded
                        ),
                        onToggleFavorite = { vm.toggleFavoriteModel(entity.id) },
                        onClick = onOpenLocalModels
                    )
                }
            }
            items(filteredLocal, key = { it.id }) { spec ->
                val stored = storedById[spec.id]
                val isLoaded = localRuntime.loadedModelId == spec.id
                val isReady = stored?.status == "READY"
                ModelCard(
                    data = ModelCardData(
                        id = spec.id,
                        title = spec.displayName,
                        subtitle = "${spec.family} · ${spec.developer} · ${spec.license}",
                        description = spec.shortNote,
                        brandKey = ModelBrandIconResolver.resolveKeyForLocalModel(spec.family, spec.developer, spec.displayName),
                        paramsLabel = spec.paramCountLabel,
                        quantizationLabel = spec.quantization,
                        fileSizeLabel = LocalModelCatalog.formatSize(spec.fileSizeBytes),
                        ramEstimateLabel = "~${String.format(Locale.US, "%.1f", spec.estimatedRamMb / 1024f)} ГБ RAM",
                        measuredTokPerSec = stored?.benchTokPerSec ?: 0.0,
                        supportsVision = VisionCapabilityHelper.supportsVisionLocal(spec),
                        supportsTools = VisionCapabilityHelper.supportsToolsLocal(spec),
                        statusBadge = when {
                            isLoaded -> "Используется"
                            isReady -> "Готова"
                            else -> "GGUF"
                        },
                        statusIsActive = isLoaded || isReady,
                        isFavorite = favoriteIds.contains(spec.id),
                        isHighlighted = isLoaded
                    ),
                    onToggleFavorite = { vm.toggleFavoriteModel(spec.id) },
                    onClick = onOpenLocalModels
                )
            }
        } else {
            items(filteredCloud, key = { it.type.name }) { item ->
                val favKey = "cloud_${item.type.name}"
                val effectiveModel = item.model.ifBlank { item.type.defaultModelHint }
                ModelCard(
                    data = ModelCardData(
                        id = favKey,
                        title = item.type.displayName,
                        subtitle = effectiveModel,
                        brandKey = ModelBrandIconResolver.resolveKeyForProvider(item.type),
                        supportsVision = VisionCapabilityHelper.supportsVisionCloud(item.type, effectiveModel),
                        supportsTools = VisionCapabilityHelper.supportsToolsCloud(item.type, effectiveModel),
                        statusBadge = item.connectionStatus.label,
                        statusIsError = item.connectionStatus.isError,
                        statusIsActive = item.connectionStatus.isReady,
                        isFavorite = favoriteIds.contains(favKey),
                        isHighlighted = item.isActive
                    ),
                    onToggleFavorite = { vm.toggleFavoriteModel(favKey) },
                    onClick = { onSelectProvider(item.type) }
                )
            }
        }
    }
}

@Composable
fun ProviderDetailScreen(
    provider: AiProviderType,
    vm: KotoViewModel,
    onBack: () -> Unit
) {
    val g = LocalKotoGlass.current
    val fetchedModels by vm.fetchedModels.collectAsState()
    var apiKeyInput by remember(provider) { mutableStateOf("") }
    var baseUrl by remember(provider) { mutableStateOf(provider.defaultBaseUrl) }
    var modelName by remember(provider) { mutableStateOf(provider.defaultModelHint) }
    var temperature by remember(provider) { mutableFloatStateOf(0.7f) }
    var maxTokens by remember(provider) { mutableFloatStateOf(1024f) }
    var topP by remember(provider) { mutableFloatStateOf(0.95f) }

    LaunchedEffect(provider) {
        baseUrl = vm.settingsStore.observeProviderBaseUrl(provider).first()
        modelName = vm.settingsStore.observeProviderModel(provider).first()
        val p = vm.settingsStore.observeGenerationParams(provider).first()
        temperature = p.temperature
        maxTokens = p.maxTokens.toFloat()
        topP = p.topP
    }

    val storedMask = remember(provider, apiKeyInput) {
        KeystoreVault.maskKey(vm.vault.getApiKey(provider))
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val dockBottom = maxOf(measuredDockDp.dp, navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp) + KotoSpacing.lg

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = KotoSpacing.lg, end = KotoSpacing.lg, top = KotoSpacing.md, bottom = dockBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KotoSpacing.sm)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад", tint = g.textPrimary)
                }
                ModelBrandGlassContainer(
                    brandKey = ModelBrandIconResolver.resolveKeyForProvider(provider),
                    contentDescription = provider.displayName,
                    size = 42.dp,
                    active = true
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(provider.displayName, style = MaterialTheme.typography.headlineMedium, color = g.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Ключ шифруется в Android Keystore", style = MaterialTheme.typography.labelSmall, color = g.textSecondary)
                }
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = {
                        Text(
                            if (storedMask.isNotEmpty()) "API-ключ ($storedMask)" else "API-ключ",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("Модель", maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (fetchedModels.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Доступные модели:", style = MaterialTheme.typography.labelSmall, color = g.textSecondary)
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        fetchedModels.take(12).forEach { m ->
                            KotoSecondaryButton(
                                text = m,
                                active = modelName == m,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { modelName = m }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                KotoPrimaryButton(
                    text = "Сохранить и сделать активным",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        vm.selectActiveProvider(provider)
                        vm.saveProviderConfig(
                            provider = provider,
                            apiKeyInput = apiKeyInput,
                            baseUrl = baseUrl,
                            model = modelName,
                            params = GenerationParams(temperature, maxTokens.toInt(), topP)
                        )
                        apiKeyInput = ""
                    }
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KotoSecondaryButton(
                        text = "Загрузить модели",
                        modifier = Modifier.weight(1f),
                        onClick = { vm.fetchModels(provider, apiKeyInput, baseUrl) }
                    )
                    KotoSecondaryButton(
                        text = "Проверить",
                        modifier = Modifier.weight(1f),
                        onClick = { vm.testProvider(provider, apiKeyInput, baseUrl, modelName) }
                    )
                }
            }
        }

        // Collapsible Advanced Parameters
        item {
            KotoExpandableSection(
                title = "Расширенные параметры",
                subtitle = "Base URL · Temperature · Max Tokens · Top P"
            ) {
                if (provider.supportsCustomBaseUrl) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text("Temperature: ${"%.2f".format(temperature)}", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Slider(
                    value = temperature,
                    onValueChange = { temperature = it },
                    valueRange = 0f..2f,
                    colors = SliderDefaults.colors(thumbColor = g.oliveAccent, activeTrackColor = g.oliveAccent)
                )
                Text("Max tokens: ${maxTokens.toInt()}", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Slider(
                    value = maxTokens,
                    onValueChange = { maxTokens = it },
                    valueRange = 128f..8192f,
                    colors = SliderDefaults.colors(thumbColor = g.oliveAccent, activeTrackColor = g.oliveAccent)
                )
                Text("Top P: ${"%.2f".format(topP)}", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Slider(
                    value = topP,
                    onValueChange = { topP = it },
                    valueRange = 0.1f..1f,
                    colors = SliderDefaults.colors(thumbColor = g.oliveAccent, activeTrackColor = g.oliveAccent)
                )
            }
        }
    }
}

@Composable
fun WorkspaceScreen(
    vm: KotoViewModel,
    onPickSafFolder: () -> Unit,
    onRequestCalendar: () -> Unit
) {
    val g = LocalKotoGlass.current
    var section by remember { mutableStateOf("tasks") }
    val notes by vm.notes.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val safFiles by vm.safFiles.collectAsState()
    val hiddenFiles by vm.hiddenFiles.collectAsState()
    val hiddenSet = remember(hiddenFiles) { hiddenFiles.filter { it.hidden }.map { it.uriString }.toSet() }
    val safTree by vm.safTreeUri.collectAsState()
    val events by vm.calendarEvents.collectAsState()
    val apps by vm.launchableApps.collectAsState()
    val agentRuns by vm.agentRuns.collectAsState()

    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var taskTitle by remember { mutableStateOf("") }
    var fileSearch by remember { mutableStateOf("") }
    var newFolderName by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 0.dp)
    ) {
        Text("Дела и агент", style = MaterialTheme.typography.headlineMedium, color = g.textPrimary)
        Spacer(Modifier.height(12.dp))
        KotoSegmentedBar(
            items = listOf(
                "tasks" to "Задачи",
                "notes" to "Заметки",
                "files" to "Файлы",
                "history" to "История"
            ),
            selectedId = section,
            onSelect = { section = it }
        )
        Spacer(Modifier.height(12.dp))

        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val measuredDockDp = LocalMeasuredDockHeightDp.current
        val dockBottom = maxOf(measuredDockDp.dp, navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp) + KotoSpacing.lg

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = dockBottom),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (section) {
                "tasks" -> {
                    item {
                        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = taskTitle,
                                onValueChange = { taskTitle = it },
                                label = { Text("Новая задача") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KotoPrimaryButton(
                                    text = "Добавить",
                                    modifier = Modifier.weight(1f),
                                    onClick = { vm.addTask(taskTitle); taskTitle = "" }
                                )
                                KotoSecondaryButton(
                                    text = "Таймер 30 мин",
                                    modifier = Modifier.weight(1f),
                                    onClick = { vm.addTask(taskTitle.ifBlank { "Напоминание" }, 30); taskTitle = "" }
                                )
                            }
                        }
                    }
                    items(tasks, key = { it.id }) { task ->
                        KotoGlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { vm.toggleTask(task) }) {
                                    Icon(
                                        if (task.isDone) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                        contentDescription = "Готово",
                                        tint = if (task.isDone) g.oliveAccent else g.textSecondary
                                    )
                                }
                                Text(task.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = g.textPrimary)
                                IconButton(onClick = { vm.deleteTask(task) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.textTertiary)
                                }
                            }
                        }
                    }
                    item {
                        KotoExpandableSection(title = "Календарь и приложения", subtitle = "Быстрый запуск") {
                            KotoSecondaryButton(
                                text = "Обновить календарь",
                                icon = Icons.Outlined.CalendarMonth,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onRequestCalendar
                            )
                            val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.forLanguageTag("ru"))
                            events.take(5).forEach { ev ->
                                Text("${ev.title} · ${fmt.format(Date(ev.startMillis))}", style = MaterialTheme.typography.bodyMedium, color = g.textSecondary)
                            }
                            HorizontalDivider(color = g.divider)
                            apps.take(8).forEach { app ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { vm.launchApp(app.packageName) }.padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(app.label, modifier = Modifier.weight(1f), color = g.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = g.textTertiary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
                "notes" -> {
                    item {
                        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(value = noteTitle, onValueChange = { noteTitle = it }, label = { Text("Заголовок") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(value = noteBody, onValueChange = { noteBody = it }, label = { Text("Текст") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                            Spacer(Modifier.height(10.dp))
                            KotoPrimaryButton(
                                text = "Сохранить заметку",
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { vm.addNote(noteTitle, noteBody); noteTitle = ""; noteBody = "" }
                            )
                        }
                    }
                    items(notes, key = { it.id }) { note ->
                        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(note.title, style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                                    Spacer(Modifier.height(4.dp))
                                    Text(note.content, style = MaterialTheme.typography.bodyMedium, color = g.textSecondary)
                                }
                                IconButton(onClick = { vm.deleteNote(note) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.textTertiary)
                                }
                            }
                        }
                    }
                }
                "files" -> {
                    item {
                        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Storage Access Framework", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                            Spacer(Modifier.height(4.dp))
                            Text("Koto работает только с папкой, к которой вы явно дали доступ.", style = MaterialTheme.typography.bodyMedium, color = g.textSecondary)
                            Spacer(Modifier.height(12.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KotoPrimaryButton(
                                    text = if (safTree == null) "Выбрать папку" else "Сменить папку",
                                    icon = Icons.Outlined.FolderOpen,
                                    modifier = Modifier.weight(1f),
                                    onClick = onPickSafFolder
                                )
                                if (safTree != null) {
                                    KotoSecondaryButton(
                                        text = "Сортировка",
                                        icon = Icons.AutoMirrored.Outlined.Sort,
                                        onClick = { vm.sortSafFiles() }
                                    )
                                }
                            }
                            if (safTree != null) {
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = fileSearch,
                                    onValueChange = { fileSearch = it; vm.searchSaf(it) },
                                    label = { Text("Поиск") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newFolderName,
                                        onValueChange = { newFolderName = it },
                                        label = { Text("Новая папка") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { vm.createSafFolder(newFolderName); newFolderName = "" }) {
                                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Создать", tint = g.textPrimary)
                                    }
                                }
                                KotoSecondaryButton(
                                    text = if (showHidden) "Скрыть скрытые" else "Показать скрытые",
                                    onClick = { showHidden = !showHidden }
                                )
                            }
                        }
                    }
                    items(safFiles.filter { showHidden || !hiddenSet.contains(it.uriString) }, key = { it.uriString }) { item ->
                        val isHidden = hiddenSet.contains(item.uriString)
                        KotoGlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyLarge, color = g.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (item.isDirectory) "Папка" else "${item.sizeBytes} Б",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = g.textSecondary
                                    )
                                }
                                IconButton(onClick = { vm.toggleFileHidden(item, isHidden) }) {
                                    Icon(if (isHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, contentDescription = "Видимость", tint = g.textSecondary)
                                }
                                IconButton(onClick = { vm.requestFileRename(item, "renamed_${item.name}") }) {
                                    Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = "Переименовать", tint = g.textSecondary)
                                }
                                IconButton(onClick = { vm.requestFileDelete(item) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.danger)
                                }
                            }
                        }
                    }
                }
                "history" -> {
                    if (agentRuns.isEmpty()) {
                        item {
                            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("История агента пуста", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                                Text("Поручения, выполненные Koto через инструменты, появятся здесь с возможностью отмены.", style = MaterialTheme.typography.bodyMedium, color = g.textSecondary)
                            }
                        }
                    } else {
                        val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.forLanguageTag("ru"))
                        items(agentRuns, key = { it.id }) { run: AgentRunEntity ->
                            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(run.goal, style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                                        Text("${run.status} · ${run.stepsCount} шаг. · ${fmt.format(Date(run.timestamp))}", style = MaterialTheme.typography.labelSmall, color = g.textSecondary)
                                    }
                                    if (run.undoKind != null && run.status != "UNDONE") {
                                        IconButton(onClick = { vm.undoAgentRun(run) }) {
                                            Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Отменить", tint = g.oliveAccent)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(run.summary, style = MaterialTheme.typography.bodyMedium, color = g.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsMemoryScreen(vm: KotoViewModel) {
    val g = LocalKotoGlass.current
    val overlay by vm.overlaySettings.collectAsState()
    val voice by vm.voiceSettings.collectAsState()
    val themeMode by vm.themeMode.collectAsState()
    val glassSettings by vm.liquidGlassSettings.collectAsState()
    val privacy by vm.privacySettings.collectAsState()
    val localAi by vm.localAiSettings.collectAsState()
    val entries by vm.memoryEntries.collectAsState()

    var key by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(MemoryCategory.PREFERENCE) }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val dockBottom = maxOf(measuredDockDp.dp, navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp) + KotoSpacing.lg

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = KotoSpacing.lg, end = KotoSpacing.lg, top = KotoSpacing.lg, bottom = dockBottom),
        verticalArrangement = Arrangement.spacedBy(KotoSpacing.md)
    ) {
        item {
            Text("Настройки и память", style = MaterialTheme.typography.headlineMedium, color = g.textPrimary)
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Тема оформления", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(10.dp))
                KotoSegmentedBar(
                    items = AppThemeMode.entries.map { it.name to it.label },
                    selectedId = themeMode.name,
                    onSelect = { name -> vm.setThemeMode(AppThemeMode.valueOf(name)) }
                )
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Стекло Liquid Glass", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(8.dp))
                Text("Интенсивность размытия: ${(glassSettings.blurIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                LiquidGlassSlider(
                    value = glassSettings.blurIntensity,
                    onValueChange = { vm.updateLiquidGlassSettings(glassSettings.copy(blurIntensity = it)) },
                    valueRange = LiquidGlassSettings.MIN_BLUR_INTENSITY..LiquidGlassSettings.MAX_BLUR_INTENSITY
                )
                Text("Прозрачность панелей: ${(glassSettings.glassOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                LiquidGlassSlider(
                    value = glassSettings.glassOpacity,
                    onValueChange = { vm.updateLiquidGlassSettings(glassSettings.copy(glassOpacity = it)) },
                    valueRange = LiquidGlassSettings.MIN_GLASS_OPACITY..LiquidGlassSettings.MAX_GLASS_OPACITY
                )
                Text("Интенсивность бликов: ${(glassSettings.specularIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                LiquidGlassSlider(
                    value = glassSettings.specularIntensity,
                    onValueChange = { vm.updateLiquidGlassSettings(glassSettings.copy(specularIntensity = it)) },
                    valueRange = LiquidGlassSettings.MIN_SPECULAR_INTENSITY..LiquidGlassSettings.MAX_SPECULAR_INTENSITY
                )
                Text("Качество рендеринга", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Spacer(Modifier.height(6.dp))
                KotoSegmentedBar(
                    items = listOf(
                        LiquidGlassQualityResolver.PREF_AUTO to "Авто",
                        LiquidGlassQualityResolver.PREF_ULTRA to "Ultra",
                        LiquidGlassQualityResolver.PREF_HIGH to "High",
                        LiquidGlassQualityResolver.PREF_BALANCED to "Bal",
                        LiquidGlassQualityResolver.PREF_ECO to "Eco"
                    ),
                    selectedId = glassSettings.qualityPreference,
                    onSelect = { pref ->
                        vm.updateLiquidGlassSettings(glassSettings.copy(qualityPreference = pref))
                    }
                )
                Spacer(Modifier.height(8.dp))
                SettingToggleRow("Плавные анимации", glassSettings.animationsEnabled) {
                    vm.updateLiquidGlassSettings(glassSettings.copy(animationsEnabled = it))
                }
                SettingToggleRow("Экономия батареи (Eco)", glassSettings.batterySaverEffects) {
                    vm.updateLiquidGlassSettings(glassSettings.copy(batterySaverEffects = it))
                }
                SettingToggleRow("Высокая контрастность", glassSettings.highContrast) {
                    vm.updateLiquidGlassSettings(glassSettings.copy(highContrast = it))
                }
                SettingToggleRow("Уменьшить прозрачность", glassSettings.reducedTransparency) {
                    vm.updateLiquidGlassSettings(glassSettings.copy(reducedTransparency = it))
                }
                SettingToggleRow("Уменьшить движение", glassSettings.reducedMotion) {
                    vm.updateLiquidGlassSettings(glassSettings.copy(reducedMotion = it))
                }
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Ответы и мышление ИИ", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(8.dp))
                SettingToggleRow("Глубокое мышление (Qwen3 / R1)", localAi.enableThinking) {
                    vm.setEnableThinking(it)
                }
                Text(
                    "По умолчанию выключено: модель отвечает быстрее и не тратит токены на скрытые рассуждения.",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(10.dp))
                Text("Стиль ответа", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Spacer(Modifier.height(6.dp))
                KotoSegmentedBar(
                    items = ResponseStyle.entries.map { it.name to it.label },
                    selectedId = localAi.responseStyle.name,
                    onSelect = { name -> vm.setResponseStyle(ResponseStyle.valueOf(name)) }
                )
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Экранный питомец", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(8.dp))
                SettingToggleRow("Гуляет по рабочему столу", overlay.autonomousWalk) {
                    vm.updateOverlaySettings(overlay.copy(autonomousWalk = it))
                }
                SettingToggleRow("Прикреплять к краям", overlay.snapToEdge) {
                    vm.updateOverlaySettings(overlay.copy(snapToEdge = it))
                }
                SettingToggleRow("Сон при простое", overlay.sleepWhenIdle) {
                    vm.updateOverlaySettings(overlay.copy(sleepWhenIdle = it))
                }
                SettingToggleRow("Экономия аккумулятора", overlay.batterySaver) {
                    vm.updateOverlaySettings(overlay.copy(batterySaver = it))
                }
                Text("Размер: ${(overlay.scale * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Slider(
                    value = overlay.scale,
                    onValueChange = { vm.updateOverlaySettings(overlay.copy(scale = it)) },
                    valueRange = 0.65f..1.45f,
                    colors = SliderDefaults.colors(thumbColor = g.oliveAccent, activeTrackColor = g.oliveAccent)
                )
                Text("Прозрачность: ${(overlay.opacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Slider(
                    value = overlay.opacity,
                    onValueChange = { vm.updateOverlaySettings(overlay.copy(opacity = it)) },
                    valueRange = 0.4f..1f,
                    colors = SliderDefaults.colors(thumbColor = g.oliveAccent, activeTrackColor = g.oliveAccent)
                )
            }
        }

        item {
            val installedApps by vm.launchableApps.collectAsState()
            val hasUsage = vm.hasUsageStatsPermission()
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Умный игровой режим и адаптация", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(6.dp))
                SettingToggleRow("Скрывать в играх (Game Mode)", overlay.smartGameMode) {
                    vm.updateOverlaySettings(overlay.copy(smartGameMode = it))
                }
                SettingToggleRow("Только на домашнем экране", overlay.homeScreenOnly) {
                    vm.updateOverlaySettings(overlay.copy(homeScreenOnly = it))
                }
                SettingToggleRow("Сон при выключенном экране", overlay.sleepOnScreenOff) {
                    vm.updateOverlaySettings(overlay.copy(sleepOnScreenOff = it))
                }
                SettingToggleRow("Ночной режим (${overlay.nightStartHour}:00–${overlay.nightEndHour}:00)", overlay.nightModeEnabled) {
                    vm.updateOverlaySettings(overlay.copy(nightModeEnabled = it))
                }
                SettingToggleRow("Экономия при низком заряде (≤${overlay.lowBatteryThreshold}%)", overlay.autoBatterySaver) {
                    vm.updateOverlaySettings(overlay.copy(autoBatterySaver = it))
                }
                SettingToggleRow("Тишина в режиме «Не беспокоить»", overlay.respectDnd) {
                    vm.updateOverlaySettings(overlay.copy(respectDnd = it))
                }
                SettingToggleRow("Проактивные подсказки", overlay.proactiveHintsEnabled) {
                    vm.updateOverlaySettings(overlay.copy(proactiveHintsEnabled = it))
                }
                Spacer(Modifier.height(6.dp))
                Text("Частота перемещений", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Spacer(Modifier.height(6.dp))
                KotoSegmentedBar(
                    items = WalkFrequency.entries.map { it.name to it.label },
                    selectedId = overlay.walkFrequency.name,
                    onSelect = { name ->
                        vm.updateOverlaySettings(overlay.copy(walkFrequency = WalkFrequency.valueOf(name)))
                    }
                )
                Spacer(Modifier.height(10.dp))
                if (!hasUsage) {
                    KotoSecondaryButton(
                        text = "Разрешить Usage Access (локально)",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { vm.openUsageStatsSettings() }
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    "Исключения приложений (${overlay.excludedPackages.size}): данные обрабатываются только локально на устройстве.",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(6.dp))
                installedApps.take(8).forEach { app ->
                    val excluded = overlay.excludedPackages.contains(app.packageName)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.toggleExcludedApp(app.packageName) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = excluded, onCheckedChange = { vm.toggleExcludedApp(app.packageName) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, color = g.textPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageName, color = g.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Голос", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(6.dp))
                SettingToggleRow("Озвучивание ответов (TTS)", voice.ttsEnabled) {
                    vm.updateVoiceSettings(voice.copy(ttsEnabled = it))
                }
                SettingToggleRow("Микрофон по нажатию", voice.micEnabled) {
                    vm.updateVoiceSettings(voice.copy(micEnabled = it))
                }
                Text("Скорость речи: ${"%.2f".format(voice.speechRate)}x", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Slider(
                    value = voice.speechRate,
                    onValueChange = { vm.updateVoiceSettings(voice.copy(speechRate = it)) },
                    valueRange = 0.6f..1.7f,
                    colors = SliderDefaults.colors(thumbColor = g.oliveAccent, activeTrackColor = g.oliveAccent)
                )
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Локальная память", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                    KotoSecondaryButton(text = "Экспорт JSON", onClick = { vm.exportMemory() })
                }
                Spacer(Modifier.height(6.dp))
                SettingToggleRow("Передавать память в ИИ", privacy.includeMemoryInPrompts) {
                    vm.updatePrivacySettings(privacy.copy(includeMemoryInPrompts = it))
                }
                SettingToggleRow("Передавать заметки", privacy.includeNotesInPrompts) {
                    vm.updatePrivacySettings(privacy.copy(includeNotesInPrompts = it))
                }
                SettingToggleRow("Передавать задачи", privacy.includeTasksInPrompts) {
                    vm.updatePrivacySettings(privacy.copy(includeTasksInPrompts = it))
                }
                Spacer(Modifier.height(8.dp))
                KotoSegmentedBar(
                    items = listOf(
                        MemoryCategory.PREFERENCE.name to "Вкусы",
                        MemoryCategory.FACT.name to "Факты",
                        MemoryCategory.INSTRUCTION.name to "Правила",
                        MemoryCategory.CHARACTER.name to "Стиль"
                    ),
                    selectedId = category.name,
                    onSelect = { name -> category = MemoryCategory.valueOf(name) }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Ключ") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Значение") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                KotoPrimaryButton(
                    text = "Добавить запись",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { vm.addMemory(category, key, value, true); key = ""; value = "" }
                )
            }
        }

        items(entries, key = { it.id }) { entry: MemoryEntryEntity ->
            KotoGlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = entry.enabledForAi, onCheckedChange = { vm.toggleMemoryAiConsent(entry) })
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.key, style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                        Text(entry.value, style = MaterialTheme.typography.bodyLarge, color = g.textPrimary)
                    }
                    IconButton(onClick = { vm.requestDeleteMemory(entry) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.danger)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val g = LocalKotoGlass.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = g.textPrimary,
            modifier = Modifier.weight(1f)
        )
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

private fun openOverlayPermissionSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
