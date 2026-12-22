package com.koto.companion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.glass.LiquidGlassContainer
import com.koto.companion.ui.glass.LiquidGlassMaterial
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel

enum class KotoToolDestination {
    FILES,
    DEVICE_CAPABILITIES,
    WIDGETS,
    PROJECTS,
    DOCUMENT_ANALYSIS,
    IMAGE_VISION,
    AUTOMATIONS,
    REMINDERS,
    MEMORY,
    LOCAL_DIAGNOSTICS,
    AGENT_HISTORY
}

private data class ToolCatalogCardSpec(
    val destination: KotoToolDestination,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

/**
 * Unified Tools Hub catalog opened from Home screen ("Инструменты") and floating mascot overlay.
 * Every card opens a real working screen or Android picker — zero dead stubs.
 */
@Composable
fun ToolsHubScreen(
    vm: KotoViewModel,
    onOpenTool: (KotoToolDestination) -> Unit,
    onBack: () -> Unit
) {
    val g = LocalKotoGlass.current
    val safTree by vm.safTreeUri.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val agentRuns by vm.agentRuns.collectAsState()
    val memories by vm.memoryEntries.collectAsState()
    val localRuntime by vm.localRuntimeState.collectAsState()

    val catalog = listOf(
        ToolCatalogCardSpec(
            KotoToolDestination.FILES,
            "Файловый менеджер",
            if (safTree != null) "Папка подключена" else "Выбрать через SAF",
            Icons.Outlined.FolderOpen
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.DEVICE_CAPABILITIES,
            "Управление устройством",
            "Разрешения и оверлей",
            Icons.Outlined.Security
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.WIDGETS,
            "Создание виджетов",
            "Glance Liquid Glass",
            Icons.Outlined.Widgets
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.PROJECTS,
            "Работа с проектами",
            "Индекс, diff, превью",
            Icons.Outlined.Code
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.DOCUMENT_ANALYSIS,
            "Анализ документов",
            "TXT, MD, JSON, PDF",
            Icons.Outlined.Description
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.IMAGE_VISION,
            "Распознавание изображений",
            "Выбор фото для ИИ",
            Icons.Outlined.ImageSearch
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.AUTOMATIONS,
            "Автоматизации",
            "Игровой/ночной режим",
            Icons.Outlined.AutoMode
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.REMINDERS,
            "Напоминания",
            "Активно: ${tasks.count { !it.isDone }}",
            Icons.Outlined.NotificationsActive
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.MEMORY,
            "Память",
            "Записей: ${memories.size}",
            Icons.Outlined.Psychology
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.LOCAL_DIAGNOSTICS,
            "Диагностика моделей",
            localRuntime.loadedModelName.ifBlank { "RAM, CPU, llama.cpp" },
            Icons.Outlined.Memory
        ),
        ToolCatalogCardSpec(
            KotoToolDestination.AGENT_HISTORY,
            "История агента",
            "Запусков: ${agentRuns.size}",
            Icons.Outlined.History
        )
    )

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val bottomPad = maxOf(
        measuredDockDp.dp,
        navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp
    ) + KotoSpacing.lg

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = KotoSpacing.md,
            end = KotoSpacing.md,
            top = KotoSpacing.sm,
            bottom = bottomPad
        ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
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
                        text = "Инструменты",
                        style = MaterialTheme.typography.titleLarge,
                        color = g.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "${catalog.size} рабочих разделов Koto",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        items(catalog, key = { it.destination.name }) { spec ->
            LiquidGlassContainer(
                modifier = Modifier.fillMaxWidth(),
                material = if (g.isAmoled) LiquidGlassMaterial.AMOLED else LiquidGlassMaterial.REGULAR,
                cornerRadius = 20.dp,
                padding = PaddingValues(14.dp),
                onClick = { onOpenTool(spec.destination) }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = if (g.isDark) 0.10f else 0.45f))
                            .border(1.dp, g.glassBorder.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = null,
                            tint = g.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = spec.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = g.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = spec.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
