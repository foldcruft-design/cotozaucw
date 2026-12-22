package com.koto.companion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Assistant
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.koto.companion.domain.model.CapabilityStatus
import com.koto.companion.domain.model.DeviceCapabilityEntry
import com.koto.companion.domain.model.DeviceCapabilityId
import com.koto.companion.domain.model.OnboardingLogic
import com.koto.companion.domain.tools.DeviceCapabilityChecker
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoPrimaryButton
import com.koto.companion.ui.components.KotoSecondaryButton
import com.koto.companion.ui.glass.LiquidGlassContainer
import com.koto.companion.ui.glass.LiquidGlassMaterial
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel

/**
 * Real Device Capabilities & Permissions Center accessible from Settings and Tools Hub.
 * Re-checks every permission automatically on ON_RESUME after returning from Android settings.
 * Zero fake switches — every action triggers an authentic system dialog or settings screen.
 */
@Composable
fun DeviceCapabilitiesScreen(
    vm: KotoViewModel,
    onRequestCapability: (DeviceCapabilityId) -> Unit,
    onOpenOnboarding: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val g = LocalKotoGlass.current
    val safTree by vm.safTreeUri.collectAsState()
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val entries = remember(context, safTree, refreshTick) {
        DeviceCapabilityChecker.inspectAll(context, safTree)
    }
    val grantedCount = remember(entries) { OnboardingLogic.countGranted(entries) }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val bottomPad = maxOf(
        measuredDockDp.dp,
        navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp
    ) + KotoSpacing.lg

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = KotoSpacing.md,
            end = KotoSpacing.md,
            top = KotoSpacing.sm,
            bottom = bottomPad
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LiquidGlassContainer(
                    material = LiquidGlassMaterial.CLEAR,
                    cornerRadius = 16.dp,
                    padding = PaddingValues(0.dp),
                    onClick = onBack,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад", tint = g.textPrimary, modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Возможности устройства",
                        style = MaterialTheme.typography.titleLarge,
                        color = g.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "Активно $grantedCount из ${entries.size} · реальные статусы Android",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary,
                        maxLines = 1
                    )
                }
                LiquidGlassContainer(
                    material = LiquidGlassMaterial.CLEAR,
                    cornerRadius = 16.dp,
                    padding = PaddingValues(0.dp),
                    onClick = { refreshTick++ },
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Проверить заново", tint = g.textPrimary, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        items(entries, key = { it.id.name }) { entry ->
            CapabilityCard(
                entry = entry,
                onAction = { onRequestCapability(entry.id) }
            )
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Повторная настройка",
                    style = MaterialTheme.typography.titleSmall,
                    color = g.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Статусы обновляются автоматически при возврате из настроек Android и при запуске приложения.",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(10.dp))
                KotoSecondaryButton(
                    text = "Открыть мастер настройки",
                    icon = Icons.Outlined.Tune,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenOnboarding
                )
            }
        }
    }
}

@Composable
internal fun CapabilityCard(
    entry: DeviceCapabilityEntry,
    onAction: () -> Unit
) {
    val g = LocalKotoGlass.current
    val (badgeBg, badgeFg) = when (entry.status) {
        CapabilityStatus.GRANTED -> Color(0x2828C76F) to Color(0xFF28C76F)
        CapabilityStatus.DENIED -> Color(0x24F59E0B) to Color(0xFFF59E0B)
        CapabilityStatus.SETUP_REQUIRED -> Color(0x2438BDF8) to Color(0xFF38BDF8)
        CapabilityStatus.UNSUPPORTED -> Color(0x229CA3AF) to g.textTertiary
    }

    KotoGlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = if (g.isDark) 0.10f else 0.45f))
                    .border(1.dp, g.glassBorder.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = capabilityIcon(entry.id),
                    contentDescription = null,
                    tint = if (entry.status == CapabilityStatus.GRANTED) Color(0xFF28C76F) else g.textPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = g.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = entry.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeBg)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = entry.status.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    if (entry.status != CapabilityStatus.UNSUPPORTED) {
                        if (entry.status == CapabilityStatus.GRANTED) {
                            KotoSecondaryButton(
                                text = entry.actionLabel,
                                icon = Icons.Outlined.CheckCircle,
                                onClick = onAction
                            )
                        } else {
                            KotoPrimaryButton(
                                text = entry.actionLabel,
                                onClick = onAction
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun capabilityIcon(id: DeviceCapabilityId): ImageVector = when (id) {
    DeviceCapabilityId.SAF_FILES -> Icons.Outlined.FolderOpen
    DeviceCapabilityId.DOCUMENT_EDIT -> Icons.Outlined.Description
    DeviceCapabilityId.DELETE_WITH_CONFIRM -> Icons.Outlined.DeleteOutline
    DeviceCapabilityId.OVERLAY -> Icons.Outlined.Layers
    DeviceCapabilityId.MICROPHONE -> Icons.Outlined.Mic
    DeviceCapabilityId.NOTIFICATIONS -> Icons.Outlined.Notifications
    DeviceCapabilityId.PHOTOS -> Icons.Outlined.PhotoLibrary
    DeviceCapabilityId.CAMERA -> Icons.Outlined.CameraAlt
    DeviceCapabilityId.DEFAULT_ASSISTANT -> Icons.Outlined.Assistant
}
