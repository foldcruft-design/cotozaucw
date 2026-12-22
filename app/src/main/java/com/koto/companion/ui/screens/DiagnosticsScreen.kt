package com.koto.companion.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.koto.companion.agent.ToolRegistry
import com.koto.companion.domain.model.DiagnosticsReportBuilder
import com.koto.companion.domain.model.DiagnosticsSnapshot
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoPrimaryButton
import com.koto.companion.ui.glass.LiquidGlassContainer
import com.koto.companion.ui.glass.LiquidGlassMaterial
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel
import java.util.Locale

/**
 * Real, secret-free Diagnostics screen displaying live device hardware, RAM, thermal state,
 * native llama.cpp capabilities, active model status, runtime permissions, and agent tools.
 */
@Composable
fun DiagnosticsScreen(
    vm: KotoViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val g = LocalKotoGlass.current
    val hw by vm.deviceHardware.collectAsState()
    val localRuntime by vm.localRuntimeState.collectAsState()
    val agentSnap by vm.agentSnapshot.collectAsState()
    val skinSettings by vm.mascotSkinSettings.collectAsState()

    val appVersion = remember(context) {
        runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            "${pi.versionName ?: "1.0"}"
        }.getOrDefault("1.0")
    }
    val overlayGranted = Settings.canDrawOverlays(context)
    val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true
    val calendarGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    val snapshot = remember(hw, localRuntime, agentSnap, skinSettings.activeSkinId, overlayGranted, micGranted, notifGranted, calendarGranted) {
        val caps = hw.capabilities
        DiagnosticsSnapshot(
            appVersion = appVersion,
            androidSdk = hw.androidSdk,
            deviceModel = hw.modelName,
            manufacturer = hw.manufacturer,
            socName = hw.socName,
            abi = hw.abi,
            cpuCores = hw.cpuCores,
            totalRamMb = hw.totalRamMb,
            availableRamMb = hw.availableRamMb,
            freeStorageMb = hw.freeStorageMb,
            batteryTempC = hw.batteryTempC,
            thermalLabel = hw.thermalLevel.label,
            nativeLibraryLoaded = caps.nativeLibraryLoaded,
            hasLlamaCpp = caps.hasLlamaCpp,
            llamaTag = caps.llamaTag,
            vulkanCompiled = caps.vulkanCompiled,
            gpuOffloadSupported = caps.gpuOffloadSupported,
            npuSupported = caps.npuSupported,
            neon = caps.neon,
            fp16 = caps.fp16,
            dotprod = caps.dotprod,
            i8mm = caps.i8mm,
            loadedModelName = localRuntime.loadedModelName,
            loadedArch = localRuntime.loadedArch,
            activeBackend = localRuntime.activeBackend,
            activeCtx = localRuntime.activeCtx,
            activeKvType = localRuntime.activeKvType,
            lastDecodeTokPerSec = localRuntime.lastDecodeTokPerSec,
            lastErrorCode = localRuntime.lastErrorCode,
            statusNote = localRuntime.statusNote,
            overlayGranted = overlayGranted,
            micGranted = micGranted,
            notificationsGranted = notifGranted,
            calendarGranted = calendarGranted,
            agentToolCount = ToolRegistry.allTools.size,
            lastAgentStatus = agentSnap.error ?: agentSnap.statusLabel,
            activeSkinId = skinSettings.activeSkinId
        )
    }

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
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Назад",
                            tint = g.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Диагностика",
                        style = MaterialTheme.typography.titleLarge,
                        color = g.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "Версия $appVersion · реальные показатели",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary,
                        maxLines = 1
                    )
                }
                LiquidGlassContainer(
                    material = LiquidGlassMaterial.CLEAR,
                    cornerRadius = 16.dp,
                    padding = PaddingValues(0.dp),
                    onClick = { vm.refreshHardwareSnapshot() },
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = "Обновить",
                            tint = g.textPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Устройство", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(6.dp))
                DiagRow("Модель", "${snapshot.manufacturer} ${snapshot.deviceModel}")
                DiagRow("Android API", snapshot.androidSdk.toString())
                DiagRow("ABI / Ядра", "${snapshot.abi} · ${snapshot.cpuCores}")
                DiagRow("RAM (свободно / всего)", "${snapshot.availableRamMb} / ${snapshot.totalRamMb} МБ")
                DiagRow("Свободно на диске", "${snapshot.freeStorageMb} МБ")
                DiagRow("Температура", String.format(Locale.US, "%.1f °C · %s", snapshot.batteryTempC, snapshot.thermalLabel))
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Локальный ИИ (llama.cpp)", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(6.dp))
                DiagRow("Библиотека JNI", if (snapshot.nativeLibraryLoaded) "загружена" else "не найдена")
                DiagRow("llama.cpp", if (snapshot.hasLlamaCpp) snapshot.llamaTag.ifBlank { "встроен" } else "не встроен")
                DiagRow(
                    "SIMD",
                    buildList {
                        if (snapshot.neon) add("NEON")
                        if (snapshot.fp16) add("FP16")
                        if (snapshot.dotprod) add("DOTPROD")
                        if (snapshot.i8mm) add("I8MM")
                    }.ifEmpty { listOf("—") }.joinToString(" · ")
                )
                DiagRow("Vulkan / GPU", if (snapshot.vulkanCompiled && snapshot.gpuOffloadSupported) "доступен (эксперим.)" else "CPU")
                DiagRow("NPU", if (snapshot.npuSupported) "да" else "нет (не поддерживается)")
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = g.divider)
                DiagRow("Модель в RAM", snapshot.loadedModelName.ifBlank { "не загружена" })
                if (snapshot.loadedModelName.isNotBlank()) {
                    DiagRow("Архитектура", snapshot.loadedArch.ifBlank { "—" })
                    DiagRow("Контекст / KV", "ctx ${snapshot.activeCtx} · ${snapshot.activeKvType.ifBlank { "F16" }}")
                    DiagRow("Последняя скорость", String.format(Locale.US, "%.1f tok/s", snapshot.lastDecodeTokPerSec))
                }
                DiagRow("Статус", snapshot.statusNote)
                snapshot.lastErrorCode?.let { code ->
                    DiagRow("Код ошибки", code)
                }
            }
        }

        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Разрешения и агент", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(6.dp))
                DiagRow("Оверлей маскота", if (snapshot.overlayGranted) "разрешён" else "не выдан")
                DiagRow("Микрофон", if (snapshot.micGranted) "разрешён" else "не выдан")
                DiagRow("Уведомления", if (snapshot.notificationsGranted) "разрешены" else "не выданы")
                DiagRow("Календарь", if (snapshot.calendarGranted) "разрешён" else "не выдан")
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = g.divider)
                DiagRow("Инструменты агента", snapshot.agentToolCount.toString())
                DiagRow("Статус агента", snapshot.lastAgentStatus.ifBlank { "—" })
                DiagRow("Активный скин", snapshot.activeSkinId)
            }
        }

        item {
            KotoPrimaryButton(
                text = "Экспортировать отчёт (без ключей)",
                icon = Icons.Outlined.Share,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val text = DiagnosticsReportBuilder.formatPlainText(snapshot)
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Koto Диагностика")
                                putExtra(Intent.EXTRA_TEXT, text)
                            },
                            "Экспорт диагностики Koto"
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    val g = LocalKotoGlass.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = g.textSecondary,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = g.textPrimary
        )
    }
}
