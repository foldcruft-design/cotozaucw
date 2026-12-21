package com.koto.companion.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.koto.companion.data.local.LocalModelEntity
import com.koto.companion.data.localai.CompatibilityLevel
import com.koto.companion.data.localai.LocalModelCatalog
import com.koto.companion.data.localai.LocalModelSpec
import com.koto.companion.data.localai.ModelPurpose
import com.koto.companion.data.localai.PerformanceProfile
import com.koto.companion.data.localai.RouterMode
import com.koto.companion.data.localai.VisionCapabilityHelper
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.KotoExpandableSection
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoPrimaryButton
import com.koto.companion.ui.components.KotoSecondaryButton
import com.koto.companion.ui.components.KotoSegmentedBar
import com.koto.companion.ui.components.KotoStatusIndicator
import com.koto.companion.ui.components.LiquidGlassDropdown
import com.koto.companion.ui.components.LiquidGlassSurface
import com.koto.companion.ui.components.LiquidGlassSwitch
import com.koto.companion.ui.components.LiquidGlassTextField
import com.koto.companion.ui.components.ModelBrandIconResolver
import com.koto.companion.ui.components.ModelCard
import com.koto.companion.ui.components.ModelCardData
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel
import java.util.Locale

@Composable
fun LocalModelsScreen(
    vm: KotoViewModel,
    onImportGguf: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val g = LocalKotoGlass.current
    val localSettings by vm.localAiSettings.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val hardware by vm.deviceHardware.collectAsState()
    val storedModels by vm.localModels.collectAsState()
    val activeDownloads by vm.activeDownloads.collectAsState()
    val favoriteIds by vm.favoriteModelIds.collectAsState()

    var filterPurpose by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf("NAME") }

    LaunchedEffect(Unit) { vm.refreshHardwareSnapshot() }

    val storedById = remember(storedModels) { storedModels.associateBy { it.id } }
    val userImported = remember(storedModels, searchQuery, filterPurpose, sortMode, favoriteIds) {
        val q = searchQuery.trim().lowercase()
        val base = storedModels.filter { it.isUserImported }.filter { entity ->
            when (filterPurpose) {
                "FAV" -> favoriteIds.contains(entity.id)
                "COMPACT" -> entity.ramEstimateMb <= 3200L
                "CODING" -> entity.displayName.lowercase().contains("coder") || entity.displayName.lowercase().contains("code")
                "REASONING" -> entity.displayName.lowercase().contains("r1") || entity.displayName.lowercase().contains("think") || entity.displayName.lowercase().contains("reason")
                else -> true
            }
        }.filter {
            q.isEmpty() || it.displayName.lowercase().contains(q) || it.quantization.lowercase().contains(q)
        }
        when (sortMode) {
            "SIZE" -> base.sortedBy { it.fileSizeBytes }
            "SPEED" -> base.sortedByDescending { it.benchTokPerSec }
            "FAV" -> base.sortedByDescending { if (favoriteIds.contains(it.id)) 1 else 0 }
            else -> base.sortedBy { it.displayName }
        }
    }
    val filteredCatalog = remember(filterPurpose, searchQuery, sortMode, favoriteIds, storedById) {
        val q = searchQuery.trim().lowercase()
        val base = LocalModelCatalog.entries.filter { spec ->
            when (filterPurpose) {
                "FAV" -> favoriteIds.contains(spec.id)
                "CODING" -> spec.purpose == ModelPurpose.CODING
                "REASONING" -> spec.purpose == ModelPurpose.REASONING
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

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val fallbackDockDp = navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp
    val dockBottom = maxOf(measuredDockDp.dp, fallbackDockDp) + KotoSpacing.lg

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = KotoSpacing.lg, end = KotoSpacing.lg, top = KotoSpacing.md, bottom = dockBottom),
        verticalArrangement = Arrangement.spacedBy(KotoSpacing.md)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад", tint = g.textPrimary)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Локальные модели", style = MaterialTheme.typography.headlineMedium, color = g.textPrimary)
                    Text(
                        "llama.cpp (ARM64) · автономный инференс GGUF",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                }
                IconButton(onClick = { vm.refreshHardwareSnapshot() }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Обновить", tint = g.textSecondary)
                }
            }
        }

        // Smart Model Router card
        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth(), strong = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Роутер моделей", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                    KotoStatusIndicator(
                        label = localSettings.routerMode.label,
                        active = localSettings.routerMode == RouterMode.OFFLINE || runtime.loadedModelId != null
                    )
                }
                Spacer(Modifier.height(10.dp))
                KotoSegmentedBar(
                    items = listOf(
                        RouterMode.OFFLINE.name to "Offline",
                        RouterMode.BALANCED.name to "Balance",
                        RouterMode.PERFORMANCE.name to "Perf",
                        RouterMode.MANUAL.name to "Manual"
                    ),
                    selectedId = localSettings.routerMode.name,
                    onSelect = { id ->
                        val next = runCatching { RouterMode.valueOf(id) }.getOrDefault(RouterMode.BALANCED)
                        vm.updateLocalAiSettings(localSettings.copy(routerMode = next))
                    }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    localSettings.routerMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (localSettings.routerMode == RouterMode.OFFLINE) "Облако заблокировано"
                            else "Разрешить облачный резерв",
                            style = MaterialTheme.typography.bodyMedium,
                            color = g.textPrimary
                        )
                        Text(
                            if (localSettings.routerMode == RouterMode.OFFLINE)
                                "В режиме Offline запросы к облачным ИИ и веб-поиск не отправляются."
                            else "Используется только если локальная модель недоступна.",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textSecondary
                        )
                    }
                    if (localSettings.routerMode == RouterMode.OFFLINE) {
                        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = g.oliveAccent, modifier = Modifier.size(22.dp))
                    } else {
                        LiquidGlassSwitch(
                            checked = localSettings.allowCloudFallback,
                            onCheckedChange = { vm.updateLocalAiSettings(localSettings.copy(allowCloudFallback = it)) }
                        )
                    }
                }
            }
        }

        // Active Runtime & Benchmark
        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Memory, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(18.dp))
                        Text(
                            runtime.loadedModelName.ifBlank { "Движок готов к загрузке" },
                            style = MaterialTheme.typography.titleMedium,
                            color = g.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        runtime.activeBackend.ifBlank { "CPU" },
                        style = MaterialTheme.typography.labelSmall,
                        color = g.oliveAccent
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(runtime.statusNote, style = MaterialTheme.typography.bodySmall, color = g.textSecondary)
                if (runtime.isLoading || runtime.isGenerating) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                        color = g.oliveAccent,
                        trackColor = g.buttonSubtleBg
                    )
                }
                if (runtime.loadedModelId != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatMini("Загрузка", "${runtime.lastLoadMs} мс")
                        StatMini("Генерация", if (runtime.lastDecodeTokPerSec > 0.0) String.format(Locale.US, "%.1f tok/s", runtime.lastDecodeTokPerSec) else "—")
                        StatMini("Контекст", "${runtime.activeCtx}")
                        StatMini("Потоки", "${runtime.activeThreads}")
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (runtime.isGenerating) {
                            KotoSecondaryButton(
                                text = "Стоп",
                                icon = Icons.Outlined.StopCircle,
                                modifier = Modifier.weight(1f),
                                onClick = { vm.stopLocalGeneration() }
                            )
                        } else {
                            KotoSecondaryButton(
                                text = "Benchmark",
                                icon = Icons.Outlined.Speed,
                                modifier = Modifier.weight(1f),
                                onClick = { runtime.loadedModelId?.let { vm.benchmarkLocalModel(it) } }
                            )
                        }
                        KotoSecondaryButton(
                            text = "Выгрузить",
                            icon = Icons.Outlined.DeleteOutline,
                            modifier = Modifier.weight(1f),
                            onClick = { vm.unloadLocalModel() }
                        )
                    }
                }
            }
        }

        // Hardware & OnePlus Ace 3 optimization
        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (hardware.isOnePlusAce3) "OnePlus Ace 3 (SM8550)" else hardware.modelName.ifBlank { "ARM64 устройство" },
                            style = MaterialTheme.typography.titleMedium,
                            color = g.textPrimary
                        )
                        Text(
                            "${hardware.socName.ifBlank { hardware.abi }} · ${hardware.cpuCores} ядер · ${String.format(Locale.US, "%.1f", hardware.batteryTempC)} °C (${hardware.thermalLevel.label})",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textSecondary
                        )
                    }
                    if (hardware.isOnePlusAce3) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(g.oliveSoft)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Оптим.", style = MaterialTheme.typography.labelSmall, color = g.oliveAccent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatMini("Своб. RAM", "${hardware.availableRamMb / 1024} / ${hardware.totalRamMb / 1024} ГБ")
                    StatMini("Бюджет ИИ", "${String.format(Locale.US, "%.1f", hardware.safeModelBudgetMb / 1024f)} ГБ")
                    StatMini("Своб. диск", "${hardware.freeStorageMb / 1024} ГБ")
                }
                Spacer(Modifier.height(10.dp))
                KotoSegmentedBar(
                    items = listOf(
                        PerformanceProfile.ECO.name to "Eco",
                        PerformanceProfile.BALANCED.name to "Balanced",
                        PerformanceProfile.PERFORMANCE.name to "Perf"
                    ),
                    selectedId = localSettings.performanceProfile.name,
                    onSelect = { id ->
                        val p = runCatching { PerformanceProfile.valueOf(id) }.getOrDefault(PerformanceProfile.BALANCED)
                        vm.updateLocalAiSettings(localSettings.copy(performanceProfile = p))
                    }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    buildString {
                        append(if (hardware.capabilities.nativeLibraryLoaded) "Нативный libkoto_llama.so загружен. " else "Нативная библиотека llama.cpp загружается только в собранном ARM64 APK. ")
                        append(if (hardware.capabilities.vulkanCompiled) "Vulkan скомпилирован (экспериментальный). " else "Бэкенд: CPU ARM64 NEON/FP16/DotProd (Vulkan/NPU отключены до явной сборки).")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = g.textTertiary
                )
            }
        }

        // Expandable advanced parameters
        item {
            KotoExpandableSection(
                title = "Параметры инференса",
                subtitle = "ctx: ${if (localSettings.ctxOverride == 0) "авто" else localSettings.ctxOverride} · потоки: ${if (localSettings.threadsOverride == 0) "авто" else localSettings.threadsOverride} · KV: ${localSettings.kvCacheType}"
            ) {
                Text("Контекст (токены)", style = MaterialTheme.typography.labelMedium, color = g.textPrimary)
                KotoSegmentedBar(
                    items = listOf("0" to "Авто", "1024" to "1K", "2048" to "2K", "4096" to "4K"),
                    selectedId = localSettings.ctxOverride.toString(),
                    onSelect = { vm.updateLocalAiSettings(localSettings.copy(ctxOverride = it.toIntOrNull() ?: 0)) }
                )
                Text("Потоки CPU", style = MaterialTheme.typography.labelMedium, color = g.textPrimary)
                KotoSegmentedBar(
                    items = listOf("0" to "Авто", "3" to "3", "5" to "5", "6" to "6"),
                    selectedId = localSettings.threadsOverride.toString(),
                    onSelect = { vm.updateLocalAiSettings(localSettings.copy(threadsOverride = it.toIntOrNull() ?: 0)) }
                )
                Text("Тип KV-кэша", style = MaterialTheme.typography.labelMedium, color = g.textPrimary)
                KotoSegmentedBar(
                    items = listOf("auto" to "Авто", "f16" to "FP16", "q8_0" to "Q8_0", "q4_0" to "Q4_0"),
                    selectedId = localSettings.kvCacheType,
                    onSelect = { vm.updateLocalAiSettings(localSettings.copy(kvCacheType = it)) }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Авто-выгрузка в игровом режиме", style = MaterialTheme.typography.bodySmall, color = g.textPrimary)
                    LiquidGlassSwitch(
                        checked = localSettings.autoUnloadInGameMode,
                        onCheckedChange = { vm.updateLocalAiSettings(localSettings.copy(autoUnloadInGameMode = it)) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Сжимать контекст при нехватке RAM", style = MaterialTheme.typography.bodySmall, color = g.textPrimary)
                    LiquidGlassSwitch(
                        checked = localSettings.autoShrinkCtxOnLowRam,
                        onCheckedChange = { vm.updateLocalAiSettings(localSettings.copy(autoShrinkCtxOnLowRam = it)) }
                    )
                }
            }
        }

        // SAF GGUF Import
        item {
            KotoPrimaryButton(
                text = "Импортировать локальный .gguf",
                icon = Icons.Outlined.FileUpload,
                modifier = Modifier.fillMaxWidth(),
                onClick = onImportGguf
            )
        }

        // User-imported models
        if (userImported.isNotEmpty()) {
            item {
                Text("Импортированные модели", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
            }
            items(userImported, key = { it.id }) { entity ->
                StoredModelRow(
                    entity = entity,
                    isLoaded = runtime.loadedModelId == entity.id,
                    isSelectedManual = localSettings.selectedLocalModelId == entity.id,
                    isFavorite = favoriteIds.contains(entity.id),
                    onToggleFavorite = { vm.toggleFavoriteModel(entity.id) },
                    onLoad = { vm.loadLocalModel(entity.id) },
                    onVerify = { vm.verifyLocalModel(entity.id) },
                    onBenchmark = { vm.benchmarkLocalModel(entity.id) },
                    onDelete = { vm.deleteLocalModel(entity.id) }
                )
            }
        }

        // Catalog search, filter & sort
        item {
            Column(verticalArrangement = Arrangement.spacedBy(KotoSpacing.sm)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Каталог open-weight моделей", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                    LiquidGlassDropdown(
                        label = "",
                        selectedText = when (sortMode) {
                            "SIZE" -> "Размер"
                            "SPEED" -> "Скорость"
                            "FAV" -> "Избр."
                            else -> "Имя"
                        },
                        options = listOf(
                            "NAME" to "По имени",
                            "SIZE" to "По размеру",
                            "SPEED" to "По скорости",
                            "FAV" to "Избранные"
                        ),
                        onSelect = { sortMode = it }
                    )
                }
                Text(
                    "Веса не вшиваются в APK — загрузка только по HTTPS с разрешённых хостов с проверкой заголовка GGUF.",
                    style = MaterialTheme.typography.labelSmall,
                    color = g.textSecondary
                )
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    padding = PaddingValues(KotoSpacing.xs)
                ) {
                    LiquidGlassTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Поиск по названию, семейству…",
                        singleLine = true,
                        maxLines = 1,
                        leadingIcon = {
                            Icon(Icons.Outlined.Search, contentDescription = null, tint = g.textTertiary, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                KotoSegmentedBar(
                    items = listOf(
                        "ALL" to "Все",
                        "FAV" to "★",
                        "COMPACT" to "Лёгкие",
                        "CODING" to "Код",
                        "REASONING" to "Анализ"
                    ),
                    selectedId = filterPurpose,
                    onSelect = { filterPurpose = it }
                )
            }
        }

        items(filteredCatalog, key = { it.id }) { spec ->
            val stored = storedById[spec.id]
            val progress = activeDownloads[spec.id]
            val compat = LocalModelCatalog.evaluateCompatibility(spec.estimatedRamMb, hardware.safeModelBudgetMb)
            CatalogModelCard(
                spec = spec,
                stored = stored,
                downloadBytes = progress?.bytesDownloaded,
                downloadTotal = progress?.totalBytes ?: spec.fileSizeBytes,
                downloadSpeed = progress?.speedBytesPerSec ?: 0L,
                compat = compat,
                isLoaded = runtime.loadedModelId == spec.id,
                isSelectedManual = localSettings.selectedLocalModelId == spec.id,
                isFavorite = favoriteIds.contains(spec.id),
                onToggleFavorite = { vm.toggleFavoriteModel(spec.id) },
                onDownloadOrResume = { vm.downloadLocalModel(spec) },
                onPause = { vm.pauseLocalModelDownload(spec.id) },
                onLoad = { vm.loadLocalModel(spec.id) },
                onVerify = { vm.verifyLocalModel(spec.id) },
                onBenchmark = { vm.benchmarkLocalModel(spec.id) },
                onDelete = { vm.deleteLocalModel(spec.id) }
            )
        }
    }
}

@Composable
private fun StatMini(label: String, value: String) {
    val g = LocalKotoGlass.current
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = g.textTertiary)
        Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = g.textPrimary, maxLines = 1)
    }
}

@Composable
private fun StoredModelRow(
    entity: LocalModelEntity,
    isLoaded: Boolean,
    isSelectedManual: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onLoad: () -> Unit,
    onVerify: () -> Unit,
    onBenchmark: () -> Unit,
    onDelete: () -> Unit
) {
    val g = LocalKotoGlass.current
    val brandKey = remember(entity.displayName, entity.isUserImported) {
        ModelBrandIconResolver.resolveKeyForLocalModel(
            family = "",
            developer = "",
            displayName = entity.displayName,
            isUserImported = entity.isUserImported
        )
    }
    ModelCard(
        data = ModelCardData(
            id = entity.id,
            title = entity.displayName,
            subtitle = "Импортированная GGUF",
            brandKey = brandKey,
            quantizationLabel = entity.quantization,
            fileSizeLabel = LocalModelCatalog.formatSize(entity.fileSizeBytes),
            ramEstimateLabel = "~${entity.ramEstimateMb} МБ RAM",
            measuredTokPerSec = entity.benchTokPerSec,
            statusBadge = if (isLoaded) "Активна" else "Готова",
            statusIsActive = isLoaded,
            isFavorite = isFavorite,
            isHighlighted = isLoaded || isSelectedManual
        ),
        onToggleFavorite = onToggleFavorite
    ) {
        KotoSecondaryButton(
            text = if (isLoaded) "Активна" else "Загрузить",
            icon = Icons.Outlined.PlayArrow,
            active = isLoaded,
            modifier = Modifier.weight(1f),
            onClick = onLoad
        )
        KotoSecondaryButton(
            text = "Bench",
            icon = Icons.Outlined.Speed,
            modifier = Modifier.weight(0.8f),
            onClick = onBenchmark
        )
        IconButton(onClick = onVerify, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.VerifiedUser, contentDescription = "Проверить", tint = g.textSecondary)
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.danger)
        }
    }
}

@Composable
private fun CatalogModelCard(
    spec: LocalModelSpec,
    stored: LocalModelEntity?,
    downloadBytes: Long?,
    downloadTotal: Long,
    downloadSpeed: Long,
    compat: CompatibilityLevel,
    isLoaded: Boolean,
    isSelectedManual: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onDownloadOrResume: () -> Unit,
    onPause: () -> Unit,
    onLoad: () -> Unit,
    onVerify: () -> Unit,
    onBenchmark: () -> Unit,
    onDelete: () -> Unit
) {
    val g = LocalKotoGlass.current
    val isDownloading = downloadBytes != null || stored?.status == "DOWNLOADING"
    val isReady = stored?.status == "READY"
    val isPaused = !isDownloading && stored?.status == "PAUSED" && (stored.downloadedBytes > 0L)
    val done = downloadBytes ?: stored?.downloadedBytes ?: 0L
    val ratio = if (isDownloading && downloadTotal > 0L) (done.toFloat() / downloadTotal.toFloat()).coerceIn(0f, 1f) else null
    val dlDetail = if (isDownloading) {
        "${LocalModelCatalog.formatSize(done)} / ${LocalModelCatalog.formatSize(downloadTotal)}" +
            if (downloadSpeed > 0L) " · ${LocalModelCatalog.formatSize(downloadSpeed)}/с" else ""
    } else null

    val brandKey = remember(spec.family, spec.developer, spec.displayName) {
        ModelBrandIconResolver.resolveKeyForLocalModel(
            family = spec.family,
            developer = spec.developer,
            displayName = spec.displayName
        )
    }

    ModelCard(
        data = ModelCardData(
            id = spec.id,
            title = spec.displayName,
            subtitle = "${spec.family} · ${spec.developer} · ${spec.license} · ${spec.russianSupport.label}",
            description = spec.shortNote,
            brandKey = brandKey,
            paramsLabel = spec.paramCountLabel,
            quantizationLabel = spec.quantization,
            fileSizeLabel = LocalModelCatalog.formatSize(spec.fileSizeBytes),
            ramEstimateLabel = "~${String.format(Locale.US, "%.1f", spec.estimatedRamMb / 1024f)} ГБ RAM",
            measuredTokPerSec = stored?.benchTokPerSec ?: 0.0,
            supportsVision = VisionCapabilityHelper.supportsVisionLocal(spec),
            supportsTools = VisionCapabilityHelper.supportsToolsLocal(spec),
            statusBadge = when {
                isLoaded -> "Активна"
                isReady -> "Готова"
                isDownloading -> "Загрузка"
                isPaused -> "Пауза"
                else -> compat.label
            },
            statusIsError = !isLoaded && !isReady && compat == CompatibilityLevel.TOO_LARGE,
            statusIsActive = isLoaded || isReady || compat == CompatibilityLevel.OPTIMAL,
            downloadProgress = ratio,
            downloadDetail = dlDetail,
            isFavorite = isFavorite,
            isHighlighted = isLoaded || isSelectedManual
        ),
        onToggleFavorite = onToggleFavorite
    ) {
        when {
            isDownloading -> {
                KotoSecondaryButton(
                    text = "Пауза",
                    icon = Icons.Outlined.Pause,
                    modifier = Modifier.weight(1f),
                    onClick = onPause
                )
            }
            isReady -> {
                KotoPrimaryButton(
                    text = if (isLoaded) "Активна" else "Загрузить",
                    icon = Icons.Outlined.PlayArrow,
                    modifier = Modifier.weight(1f),
                    onClick = onLoad
                )
                KotoSecondaryButton(
                    text = "Bench",
                    icon = Icons.Outlined.Speed,
                    modifier = Modifier.weight(0.75f),
                    onClick = onBenchmark
                )
                IconButton(onClick = onVerify, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = "Проверить GGUF", tint = g.textSecondary)
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.danger)
                }
            }
            isPaused -> {
                KotoPrimaryButton(
                    text = "Продолжить",
                    icon = Icons.Outlined.Download,
                    modifier = Modifier.weight(1f),
                    onClick = onDownloadOrResume
                )
                IconButton(onClick = onDelete, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.danger)
                }
            }
            else -> {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onDownloadOrResume),
                    color = g.buttonSubtleBg,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Скачать (${LocalModelCatalog.formatSize(spec.fileSizeBytes)})", style = MaterialTheme.typography.labelMedium, color = g.textPrimary, maxLines = 1)
                    }
                }
            }
        }
    }
}
