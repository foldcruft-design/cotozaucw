package com.koto.companion.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.automirrored.outlined.Undo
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
import com.koto.companion.domain.model.AgentStepStatus
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.MemoryCategory
import com.koto.companion.domain.model.ResponseStyle
import com.koto.companion.domain.model.WalkFrequency
import com.koto.companion.ui.components.KotoExpandableSection
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoPrimaryButton
import com.koto.companion.ui.components.KotoRichMessage
import com.koto.companion.ui.components.KotoSecondaryButton
import com.koto.companion.ui.components.KotoSegmentedBar
import com.koto.companion.ui.components.KotoStatusIndicator
import com.koto.companion.ui.mascot.KotoMascotView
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 112.dp),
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp)
    ) {
        // Compact header with small Koto avatar and REAL active model label
        KotoGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp,
            padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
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
                IconButton(onClick = {
                    vm.updateVoiceSettings(voiceSettings.copy(ttsEnabled = !voiceSettings.ttsEnabled))
                }) {
                    Icon(
                        if (voiceSettings.ttsEnabled) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff,
                        contentDescription = "Озвучка",
                        tint = g.textPrimary
                    )
                }
                KotoSecondaryButton(text = "Новый", onClick = { vm.startNewConversation() })
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val thinkOn = localAiSettings.enableThinking
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (thinkOn) g.oliveSoft else g.buttonSubtleBg,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { vm.setEnableThinking(!thinkOn) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Psychology,
                            contentDescription = "Глубокое мышление",
                            tint = if (thinkOn) g.oliveAccent else g.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (thinkOn) "Мышление: Вкл" else "Мышление: Выкл",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (thinkOn) g.oliveAccent else g.textSecondary,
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
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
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
                        Surface(
                            modifier = Modifier.widthIn(max = 330.dp),
                            shape = RoundedCornerShape(
                                topStart = 20.dp,
                                topEnd = 20.dp,
                                bottomStart = if (isUser) 20.dp else 6.dp,
                                bottomEnd = if (isUser) 6.dp else 20.dp
                            ),
                            color = if (isUser) g.buttonPrimaryBg else g.glassSurfaceStrong
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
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
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Файл: $att",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isUser) g.buttonPrimaryFg.copy(alpha = 0.72f) else g.oliveAccent
                                    )
                                }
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Surface(
                            modifier = Modifier.widthIn(max = 330.dp),
                            shape = RoundedCornerShape(
                                topStart = 20.dp,
                                topEnd = 20.dp,
                                bottomStart = 6.dp,
                                bottomEnd = 20.dp
                            ),
                            color = g.glassSurfaceStrong
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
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

        // Full-width input row with attach, mic, send
        KotoGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 22.dp,
            strong = true,
            padding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPickAttachment) {
                    Icon(Icons.Outlined.AttachFile, contentDescription = "Файл", tint = g.textSecondary)
                }
                IconButton(onClick = {
                    if (isListening) vm.voiceEngine.stopListening()
                    else onRequestMic { vm.voiceEngine.startListening { input = it } }
                }) {
                    Icon(
                        if (isListening) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                        contentDescription = "Голос",
                        tint = if (isListening) g.oliveAccent else g.textSecondary
                    )
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = {
                        Text(
                            "Сообщение…",
                            color = g.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.weight(1f),
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = g.textPrimary,
                        unfocusedTextColor = g.textPrimary
                    )
                )
                if (isStreaming || agentSnap.isRunning) {
                    IconButton(onClick = { vm.stopStreaming() }) {
                        Icon(Icons.Outlined.StopCircle, contentDescription = "Стоп", tint = g.danger)
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (input.isNotBlank() || pendingAttachment != null) {
                                    vm.sendMessage(input)
                                    input = ""
                                }
                            },
                        shape = CircleShape,
                        color = g.buttonPrimaryBg
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "Отправить",
                                tint = g.buttonPrimaryFg,
                                modifier = Modifier.size(18.dp)
                            )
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
    onSelectProvider: (AiProviderType) -> Unit
) {
    val g = LocalKotoGlass.current
    val catalog by vm.providerCatalog.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(bottom = 6.dp)) {
                Text("Провайдеры ИИ", style = MaterialTheme.typography.headlineMedium, color = g.textPrimary)
                Text(
                    "Выберите провайдера для настройки ключа и модели",
                    style = MaterialTheme.typography.bodyMedium,
                    color = g.textSecondary
                )
            }
        }
        items(catalog, key = { it.type.name }) { item ->
            KotoGlassCard(
                modifier = Modifier.fillMaxWidth(),
                strong = item.isActive,
                onClick = { onSelectProvider(item.type) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = if (item.isActive) g.buttonPrimaryBg else g.buttonSubtleBg
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = item.type.shortCode,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (item.isActive) g.buttonPrimaryFg else g.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.type.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = g.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.model.ifBlank { item.type.defaultModelHint },
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        KotoStatusIndicator(
                            label = when {
                                item.isActive && item.configured -> "Активен · ключ сохранён"
                                item.configured -> "Подключён"
                                else -> "Не настроен"
                            },
                            active = item.configured
                        )
                    }
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = g.textTertiary
                    )
                }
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

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад", tint = g.textPrimary)
                }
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

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 112.dp),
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
    val privacy by vm.privacySettings.collectAsState()
    val localAi by vm.localAiSettings.collectAsState()
    val entries by vm.memoryEntries.collectAsState()

    var key by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(MemoryCategory.PREFERENCE) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = g.oliveAccent
            )
        )
    }
}

private fun openOverlayPermissionSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
