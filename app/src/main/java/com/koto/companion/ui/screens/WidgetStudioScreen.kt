package com.koto.companion.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koto.companion.R
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoPrimaryButton
import com.koto.companion.ui.components.KotoSecondaryButton
import com.koto.companion.ui.components.KotoSegmentedBar
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel
import com.koto.companion.widgets.KotoGlassTokens
import com.koto.companion.widgets.KotoWidgetManager
import com.koto.companion.widgets.ProgressVisualStyle
import com.koto.companion.widgets.WidgetContrastMode
import com.koto.companion.widgets.WidgetLayoutMode
import com.koto.companion.widgets.WidgetSizeClass
import com.koto.companion.widgets.WidgetSpec
import com.koto.companion.widgets.WidgetSpecParser
import com.koto.companion.widgets.WidgetTemplate
import com.koto.companion.widgets.WidgetTint
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Interactive Koto Glass Widget Studio & Live Editor.
 * Allows AI or manual creation, styling, live preview on light/dark wallpapers,
 * interactive widget testing, editing, deletion, and pinning to Android home screen.
 */
@Composable
fun WidgetStudioScreen(vm: KotoViewModel) {
    val g = LocalKotoGlass.current
    val widgets by vm.widgets.collectAsState()
    val systemDark = isSystemInDarkTheme()

    var prompt by remember { mutableStateOf("") }
    var previewBgMode by remember { mutableStateOf(if (systemDark) "dark" else "light") }
    var draft by remember {
        mutableStateOf(
            WidgetSpecParser.generateFromPrompt("Чек-лист дня: Завершить модуль, Проверить макеты, Написать заметку")
        )
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val dockBottom = maxOf(measuredDockDp.dp, navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp) + KotoSpacing.lg

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = KotoSpacing.lg, end = KotoSpacing.lg, top = KotoSpacing.lg, bottom = dockBottom),
        verticalArrangement = Arrangement.spacedBy(KotoSpacing.md)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Виджеты Koto Glass", style = MaterialTheme.typography.headlineMedium, color = g.textPrimary)
                    Text(
                        "Создавайте и настраивайте интерактивные виджеты Jetpack Glance",
                        style = MaterialTheme.typography.bodyMedium,
                        color = g.textSecondary
                    )
                }
                IconButton(onClick = { vm.pinKotoWidgetToHomeScreen(draft.id.takeIf { it > 0L }) }) {
                    Icon(Icons.Outlined.PushPin, contentDescription = "На рабочий стол", tint = g.oliveAccent)
                }
            }
        }

        // AI prompt generator card
        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Генератор по описанию", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Например: таймер 25 мин или погода в Казани") },
                    maxLines = 2
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KotoPrimaryButton(
                        text = "Сгенерировать",
                        modifier = Modifier.weight(1f),
                        icon = Icons.Outlined.AutoAwesome,
                        onClick = {
                            if (prompt.isNotBlank()) {
                                vm.generateWidgetWithAi(prompt) { generated ->
                                    draft = generated
                                }
                                prompt = ""
                            }
                        }
                    )
                    KotoSecondaryButton(
                        text = "Сохранить",
                        icon = Icons.Outlined.Add,
                        onClick = { vm.saveWidget(draft) }
                    )
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(WidgetTemplate.entries) { tpl ->
                        val selected = draft.template == tpl
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) g.buttonPrimaryBg else g.buttonSubtleBg)
                                .clickable {
                                    draft = draft.copy(
                                        template = tpl,
                                        title = tpl.label,
                                        style = draft.style.copy(tint = WidgetSpecParser.defaultTintForTemplate(tpl))
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                tpl.label,
                                color = if (selected) g.buttonPrimaryFg else g.textPrimary,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }

        // Live preview stage over selectable wallpaper
        item {
            val previewDark = previewBgMode == "dark"
            val wallpaperBrush = when (previewBgMode) {
                "light" -> Brush.linearGradient(listOf(Color(0xFFE7ECF2), Color(0xFFD5DCE6), Color(0xFFF3F5F8)))
                "slate" -> Brush.linearGradient(listOf(Color(0xFF283444), Color(0xFF42546A), Color(0xFF1F2833)))
                else -> Brush.linearGradient(listOf(Color(0xFF101318), Color(0xFF1A2029), Color(0xFF0E1115)))
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KotoSegmentedBar(
                    items = listOf("dark" to "Тёмный фон", "slate" to "Сланец", "light" to "Светлый фон"),
                    selectedId = previewBgMode,
                    onSelect = { previewBgMode = it }
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(wallpaperBrush)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    KotoGlassWidgetPreviewCard(
                        spec = draft,
                        systemDark = previewDark,
                        onToggleItem = { itemId ->
                            val nextItems = draft.items.map {
                                if (it.id == itemId) it.copy(
                                    done = !it.done,
                                    streak = if (draft.template == WidgetTemplate.HABITS) {
                                        if (!it.done) it.streak + 1 else (it.streak - 1).coerceAtLeast(0)
                                    } else it.streak
                                ) else it
                            }
                            draft = draft.copy(
                                items = nextItems,
                                progressCurrent = nextItems.count { it.done },
                                progressTotal = nextItems.size.coerceAtLeast(1)
                            )
                        },
                        onTimerToggle = {
                            draft = draft.copy(timerRunning = !draft.timerRunning, timerUpdatedAtMillis = System.currentTimeMillis())
                        },
                        onTimerReset = {
                            draft = draft.copy(timerRunning = false, timerRemainingSeconds = draft.timerDurationSeconds)
                        },
                        onBumpProgress = { delta ->
                            draft = draft.copy(progressCurrent = (draft.progressCurrent + delta).coerceIn(0, draft.progressTotal))
                        },
                        onRefreshWeather = {
                            if (draft.id > 0) vm.refreshWidgetWeather(draft.id)
                        }
                    )
                }
            }
        }

        // Koto Glass editor customization card
        item {
            KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Стиль Koto Glass", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { draft = draft.copy(title = it) },
                    label = { Text("Заголовок виджета") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                Text("Оттенок стекла", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(WidgetTint.entries) { tint ->
                        val active = draft.style.tint == tint
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) g.oliveAccent else g.buttonSubtleBg)
                                .clickable { draft = draft.copy(style = draft.style.copy(tint = tint)) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(tint.label, color = if (active) Color.White else g.textPrimary, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Прозрачность: ${(draft.style.opacity * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = g.textSecondary
                )
                Slider(
                    value = draft.style.opacity,
                    onValueChange = { draft = draft.copy(style = draft.style.copy(opacity = it)) },
                    valueRange = 0.25f..0.96f,
                    colors = SliderDefaults.colors(thumbColor = g.oliveAccent, activeTrackColor = g.oliveAccent)
                )
                Text(
                    "Скругление: ${draft.style.cornerRadiusDp} dp",
                    style = MaterialTheme.typography.labelMedium,
                    color = g.textSecondary
                )
                Slider(
                    value = draft.style.cornerRadiusDp.toFloat(),
                    onValueChange = { draft = draft.copy(style = draft.style.copy(cornerRadiusDp = it.toInt())) },
                    valueRange = 24f..32f,
                    steps = 7,
                    colors = SliderDefaults.colors(thumbColor = g.oliveAccent, activeTrackColor = g.oliveAccent)
                )
                Spacer(Modifier.height(6.dp))
                KotoSegmentedBar(
                    items = WidgetSizeClass.entries.map { it.name to "${it.label} (${it.targetCells})" },
                    selectedId = draft.style.sizeClass.name,
                    onSelect = { name -> draft = draft.copy(style = draft.style.copy(sizeClass = WidgetSizeClass.valueOf(name))) }
                )
                Spacer(Modifier.height(8.dp))
                KotoSegmentedBar(
                    items = WidgetLayoutMode.entries.map { it.name to it.label },
                    selectedId = draft.style.layoutMode.name,
                    onSelect = { name -> draft = draft.copy(style = draft.style.copy(layoutMode = WidgetLayoutMode.valueOf(name))) }
                )
                Spacer(Modifier.height(8.dp))
                KotoSegmentedBar(
                    items = WidgetContrastMode.entries.map { it.name to it.label },
                    selectedId = draft.style.contrastMode.name,
                    onSelect = { name -> draft = draft.copy(style = draft.style.copy(contrastMode = WidgetContrastMode.valueOf(name))) }
                )
                if (draft.template == WidgetTemplate.COUNTDOWN || draft.template == WidgetTemplate.PROGRESS) {
                    Spacer(Modifier.height(8.dp))
                    KotoSegmentedBar(
                        items = ProgressVisualStyle.entries.map { it.name to it.label },
                        selectedId = draft.style.progressStyle.name,
                        onSelect = { name ->
                            draft = draft.copy(style = draft.style.copy(progressStyle = ProgressVisualStyle.valueOf(name)))
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Миниатюра маскота Koto", style = MaterialTheme.typography.bodyMedium, color = g.textPrimary)
                    Switch(
                        checked = draft.style.showMascot,
                        onCheckedChange = { draft = draft.copy(style = draft.style.copy(showMascot = it)) },
                        colors = SwitchDefaults.colors(checkedTrackColor = g.oliveAccent)
                    )
                }
            }
        }

        // Saved interactive widgets list
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Сохранённые виджеты (${widgets.size})", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                KotoSecondaryButton(
                    text = "На экран",
                    icon = Icons.Outlined.PushPin,
                    onClick = { vm.pinKotoWidgetToHomeScreen(draft.id.takeIf { it > 0L }) }
                )
            }
        }

        if (widgets.isEmpty()) {
            item {
                KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Сохранённых виджетов пока нет. Настройте предпросмотр выше и нажмите «Сохранить» — виджет сразу станет доступен в Jetpack Glance.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = g.textSecondary
                    )
                }
            }
        } else {
            items(widgets, key = { it.id }) { spec ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    KotoGlassWidgetPreviewCard(
                        spec = spec,
                        systemDark = systemDark,
                        onToggleItem = { itemId -> vm.toggleWidgetItem(spec.id, itemId) },
                        onTimerToggle = { vm.toggleWidgetTimer(spec.id) },
                        onTimerReset = { vm.resetWidgetTimer(spec.id) },
                        onBumpProgress = { delta -> vm.bumpWidgetProgress(spec.id, delta) },
                        onRefreshWeather = { vm.refreshWidgetWeather(spec.id) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(onClick = { draft = spec }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Редактировать", tint = g.textSecondary)
                        }
                        IconButton(onClick = { vm.deleteWidget(spec.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.danger)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KotoGlassWidgetPreviewCard(
    spec: WidgetSpec,
    systemDark: Boolean,
    onToggleItem: (String) -> Unit,
    onTimerToggle: () -> Unit,
    onTimerReset: () -> Unit,
    onBumpProgress: (Int) -> Unit,
    onRefreshWeather: () -> Unit
) {
    val palette = KotoGlassTokens.resolve(spec.style, systemDark)
    val shape = RoundedCornerShape(spec.style.cornerRadiusDp.dp)
    val surfaceColor = Color(palette.surfaceArgb.toInt())
    val highlight = Color(palette.topHighlightArgb.toInt())
    val rim = Color(palette.rimBorderArgb.toInt())
    val primary = Color(palette.primaryTextArgb.toInt())
    val secondary = Color(palette.secondaryTextArgb.toInt())
    val accent = Color(palette.accentArgb.toInt())
    val accentText = Color(palette.accentTextArgb.toInt())
    val track = Color(palette.progressTrackArgb.toInt())
    val chip = Color(palette.subtleChipArgb.toInt())
    val isCompact = spec.style.layoutMode == WidgetLayoutMode.COMPACT

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.22f))
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        highlight.copy(alpha = highlight.alpha * 0.45f),
                        surfaceColor,
                        surfaceColor
                    )
                )
            )
            .border(1.dp, rim, shape)
            .padding(if (isCompact) 12.dp else 16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (spec.style.showMascot) {
                    Image(
                        painter = painterResource(id = R.drawable.koto_front),
                        contentDescription = "Koto",
                        modifier = Modifier.size(if (isCompact) 28.dp else 34.dp).clip(CircleShape)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        spec.title,
                        color = primary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (isCompact) 14.sp else 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isCompact && spec.subtitle.isNotBlank()) {
                        Text(spec.subtitle, color = secondary, fontSize = 11.sp, maxLines = 1)
                    }
                }
                if (spec.template == WidgetTemplate.WEATHER) {
                    IconButton(onClick = onRefreshWeather, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Обновить", tint = secondary)
                    }
                }
            }

            when (spec.template) {
                WidgetTemplate.CHECKLIST, WidgetTemplate.REMINDER -> {
                    val visible = spec.items.take(if (isCompact) 2 else 4)
                    visible.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleItem(item.id) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(if (item.done) accent else Color.Transparent)
                                    .border(1.5.dp, if (item.done) accent else secondary.copy(alpha = 0.6f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.done) Icon(Icons.Outlined.Check, contentDescription = null, tint = accentText, modifier = Modifier.size(13.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                item.label,
                                color = if (item.done) secondary else primary,
                                textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        "${spec.items.count { it.done }}/${spec.items.size} выполнено",
                        color = secondary,
                        fontSize = 11.sp
                    )
                }
                WidgetTemplate.HABITS -> {
                    spec.items.take(if (isCompact) 2 else 4).forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleItem(item.id) }
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (item.done) accent else chip),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.done) Icon(Icons.Outlined.Check, contentDescription = null, tint = accentText, modifier = Modifier.size(12.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(item.label, color = primary, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                            Text("${item.streak} дн.", color = secondary, fontSize = 11.sp)
                        }
                    }
                }
                WidgetTemplate.SCHEDULE -> {
                    spec.items.take(if (isCompact) 2 else 4).forEach { item ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(item.timeLabel.ifBlank { "—" }, color = secondary, fontSize = 12.sp, modifier = Modifier.width(48.dp))
                            Text(item.label, color = primary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                WidgetTemplate.CALENDAR -> {
                    val fmt = SimpleDateFormat("EE", Locale.forLanguageTag("ru"))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        for (offset in -2..2) {
                            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, offset) }
                            val isToday = offset == 0
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isToday) accent else Color.Transparent)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(fmt.format(c.time).take(2).uppercase(), color = if (isToday) accentText else secondary, fontSize = 9.sp)
                                Text(c.get(Calendar.DAY_OF_MONTH).toString(), color = if (isToday) accentText else primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    spec.items.take(2).forEach { item ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(item.timeLabel.ifBlank { "—" }, color = secondary, fontSize = 11.sp, modifier = Modifier.width(44.dp))
                            Text(item.label, color = primary, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                WidgetTemplate.TIMER -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            KotoWidgetManager.formatDuration(spec.effectiveTimerRemainingSeconds()),
                            color = primary,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accent)
                                    .clickable { onTimerToggle() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(if (spec.timerRunning) "Пауза" else "Старт", color = accentText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(chip)
                                    .clickable { onTimerReset() }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text("Сброс", color = primary, fontSize = 12.sp)
                            }
                        }
                    }
                }
                WidgetTemplate.COUNTDOWN -> {
                    val target = spec.targetEpochMillis ?: (System.currentTimeMillis() + 14 * 86_400_000L)
                    val days = ((target - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0L)
                    val ratio = ((30 - days.coerceAtMost(30L)) / 30f).coerceIn(0.08f, 1f)
                    Text("$days дн. осталось", color = primary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    ProgressVisualMeter(spec.style.progressStyle, ratio, accent, track)
                }
                WidgetTemplate.PROGRESS -> {
                    val ratio = spec.completionRatio()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${(ratio * 100).toInt()}%", color = primary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(chip).clickable { onBumpProgress(-1) }.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) { Text("−", color = primary, fontWeight = FontWeight.Bold) }
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(accent).clickable { onBumpProgress(+1) }.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) { Text("+", color = accentText, fontWeight = FontWeight.Bold) }
                        }
                    }
                    ProgressVisualMeter(spec.style.progressStyle, ratio, accent, track)
                    Text("${spec.progressCurrent} из ${spec.progressTotal}", color = secondary, fontSize = 11.sp)
                }
                WidgetTemplate.WEATHER -> {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(spec.weatherTempC?.let { "$it°" } ?: "—°", color = primary, fontSize = 38.sp, fontWeight = FontWeight.SemiBold)
                        Text(spec.weatherCondition.ifBlank { "Нажмите обновить" }, color = secondary, fontSize = 12.sp)
                        if (spec.weatherHighC != null && spec.weatherLowC != null) {
                            Text("Макс ${spec.weatherHighC}° · Мин ${spec.weatherLowC}°", color = secondary, fontSize = 11.sp)
                        }
                    }
                }
                WidgetTemplate.CLOCK -> {
                    val now = java.util.Date()
                    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.forLanguageTag("ru")) }
                    val dateFmt = remember { SimpleDateFormat("EEEE, d MMMM", Locale.forLanguageTag("ru")) }
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(timeFmt.format(now), color = primary, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                        Text(dateFmt.format(now).replaceFirstChar { it.uppercase() }, color = secondary, fontSize = 12.sp)
                    }
                }
                WidgetTemplate.QUICK_LAUNCH -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent)
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Чат Koto", color = accentText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(chip)
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Модели", color = primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                WidgetTemplate.NOTE -> {
                    Text(spec.noteBody.ifBlank { "Заметка пуста" }, color = primary, fontSize = 13.sp, maxLines = 4)
                }
                WidgetTemplate.LOCAL_MODEL -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Офлайн llama.cpp", color = primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(spec.subtitle.ifBlank { "ARM64 · готово к загрузке GGUF" }, color = secondary, fontSize = 12.sp, maxLines = 2)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            spec.items.take(2).forEach { item ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(chip)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(item.label, color = primary, fontSize = 11.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                WidgetTemplate.AGENT_STATUS -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(spec.subtitle.ifBlank { "Ожидание поручений" }, color = primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                        ProgressVisualMeter(spec.style.progressStyle, if (spec.progressTotal > 0) spec.completionRatio() else 0.25f, accent, track)
                        spec.items.take(2).forEach { item ->
                            Text("· ${item.label}", color = secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressVisualMeter(
    style: ProgressVisualStyle,
    ratio: Float,
    accent: Color,
    track: Color
) {
    when (style) {
        ProgressVisualStyle.DOTS -> {
            val cols = 12
            val filled = (cols * 2 * ratio).toInt().coerceIn(0, cols * 2)
            Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
                val stepX = size.width / cols
                var idx = 0
                for (r in 0 until 2) {
                    for (c in 0 until cols) {
                        drawCircle(
                            color = if (idx < filled) accent else track,
                            radius = 3.5.dp.toPx(),
                            center = Offset(c * stepX + stepX / 2f, r * 12.dp.toPx() + 6.dp.toPx())
                        )
                        idx++
                    }
                }
            }
        }
        ProgressVisualStyle.BARS -> {
            val bars = 16
            val filled = (bars * ratio).toInt().coerceIn(0, bars)
            Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
                val stepX = size.width / bars
                for (i in 0 until bars) {
                    drawRect(
                        color = if (i < filled) accent else track,
                        topLeft = Offset(i * stepX + 1.5.dp.toPx(), 2.dp.toPx()),
                        size = Size((stepX - 3.dp.toPx()).coerceAtLeast(2f), size.height - 4.dp.toPx())
                    )
                }
            }
        }
        ProgressVisualStyle.RING -> {
            Canvas(modifier = Modifier.size(48.dp)) {
                val stroke = 6.dp.toPx()
                drawArc(
                    color = track,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * ratio.coerceIn(0f, 1f),
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
    }
}
