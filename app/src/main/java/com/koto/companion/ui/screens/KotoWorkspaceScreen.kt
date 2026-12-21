package com.koto.companion.ui.screens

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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoPrimaryButton
import com.koto.companion.ui.components.KotoSecondaryButton
import com.koto.companion.ui.components.KotoSegmentedBar
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel
import com.koto.companion.workspace.DiffLineKind
import com.koto.companion.workspace.ProjectScaffoldKind
import com.koto.companion.workspace.WorkspaceDiffEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KotoWorkspaceScreen(
    vm: KotoViewModel,
    onPickWorkspaceFolder: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val g = LocalKotoGlass.current
    val treeUri by vm.safTreeUri.collectAsState()
    val nodes by vm.workspaceTree.collectAsState()
    val openPath by vm.workspaceOpenPath.collectAsState()
    val originalText by vm.workspaceOriginalText.collectAsState()
    val editorText by vm.workspaceEditorText.collectAsState()
    val searchHits by vm.workspaceSearchHits.collectAsState()
    val snapshots by vm.workspaceSnapshots.collectAsState()
    val indexEntries by vm.workspaceIndexEntries.collectAsState()
    val agentSnap by vm.agentSnapshot.collectAsState()

    var activeSection by remember { mutableStateOf("FILES") }
    var searchQuery by remember { mutableStateOf("") }
    var aiTaskPrompt by remember { mutableStateOf("") }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFilePath by remember { mutableStateOf("") }
    var scaffoldName by remember { mutableStateOf("MyKotoApp") }

    val diffLines = remember(openPath, originalText, editorText) {
        if (openPath == null) emptyList()
        else WorkspaceDiffEngine.computeDiff(openPath.orEmpty(), originalText, editorText)
    }

    val keywordColor = g.oliveAccent
    val commentColor = g.textTertiary
    val stringColor = g.textSecondary
    val codeHighlighter = remember(keywordColor, commentColor, stringColor) {
        CodeSyntaxVisualTransformation(
            keywordColor = keywordColor,
            commentColor = commentColor,
            stringColor = stringColor
        )
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val dockBottom = maxOf(measuredDockDp.dp, navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp) + 16.dp

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = dockBottom),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Text("Koto Workspace", style = MaterialTheme.typography.headlineMedium, color = g.textPrimary)
                    Text(
                        if (treeUri != null) "${nodes.count { !it.isDirectory }} файл. · песочница SAF"
                        else "Мобильная среда проектов (SAF)",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                }
                if (treeUri != null) {
                    IconButton(onClick = { vm.refreshWorkspaceTree() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Обновить", tint = g.textSecondary)
                    }
                }
            }
        }

        // Folder connect / honest compiler notice
        if (treeUri == null) {
            item {
                KotoGlassCard(modifier = Modifier.fillMaxWidth(), strong = true) {
                    Text("Подключите папку проекта", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Все операции чтения, записи, diff, резервных копий и RAG-индексации строго ограничены выбранной вами папкой через Storage Access Framework. Без shell, без root и без выхода за пределы проекта.",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    KotoPrimaryButton(
                        text = "Выбрать папку проекта (SAF)",
                        icon = Icons.Outlined.FolderOpen,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onPickWorkspaceFolder
                    )
                }
            }
        } else {
            item {
                KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Локальная компиляция Gradle/APK на телефоне недоступна без JDK и Android SDK — редактируйте код здесь и экспортируйте ZIP или запускайте сборку через GitHub Actions.",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KotoSecondaryButton(
                            text = "Сменить папку",
                            icon = Icons.Outlined.FolderOpen,
                            modifier = Modifier.weight(1f),
                            onClick = onPickWorkspaceFolder
                        )
                        KotoSecondaryButton(
                            text = "Экспорт ZIP",
                            icon = Icons.Outlined.Archive,
                            modifier = Modifier.weight(1f),
                            onClick = { vm.exportWorkspaceZip() }
                        )
                    }
                }
            }

            // Section selector
            item {
                KotoSegmentedBar(
                    items = listOf(
                        "FILES" to "Файлы",
                        "EDITOR" to "Код",
                        "DIFF" to "Diff",
                        "SEARCH" to "Поиск",
                        "INDEX" to "Индекс"
                    ),
                    selectedId = activeSection,
                    onSelect = { activeSection = it }
                )
            }

            when (activeSection) {
                "FILES" -> {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KotoPrimaryButton(
                                text = "Новый файл",
                                icon = Icons.Outlined.Add,
                                modifier = Modifier.weight(1f),
                                onClick = { showNewFileDialog = true }
                            )
                            KotoSecondaryButton(
                                text = "Индексировать",
                                icon = Icons.Outlined.Code,
                                modifier = Modifier.weight(1f),
                                onClick = { vm.indexWorkspaceProject() }
                            )
                        }
                    }
                    item {
                        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Создать шаблон проекта", style = MaterialTheme.typography.labelMedium, color = g.textPrimary)
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = scaffoldName,
                                onValueChange = { scaffoldName = it },
                                label = { Text("Название папки") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = g.oliveAccent,
                                    unfocusedBorderColor = g.glassBorder
                                )
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ProjectScaffoldKind.entries.forEach { kind ->
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { vm.scaffoldWorkspaceProject(kind, scaffoldName) },
                                        color = g.buttonSubtleBg,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            when (kind) {
                                                ProjectScaffoldKind.ANDROID_COMPOSE -> "Android"
                                                ProjectScaffoldKind.WEB_APP -> "Web"
                                                ProjectScaffoldKind.PYTHON_TOOL -> "Python"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = g.textPrimary,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items(nodes, key = { it.relativePath }) { node ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    if (!node.isDirectory) {
                                        vm.openWorkspaceFile(node.relativePath)
                                        activeSection = "EDITOR"
                                    }
                                },
                            color = if (openPath == node.relativePath) g.oliveSoft else g.glassSurface,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (12 + node.depth * 14).dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (node.isDirectory) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile,
                                    contentDescription = null,
                                    tint = if (node.isDirectory) g.oliveAccent else g.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    node.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = g.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!node.isDirectory) {
                                    Text(node.language, style = MaterialTheme.typography.labelSmall, color = g.textTertiary)
                                }
                            }
                        }
                    }
                }

                "EDITOR" -> {
                    item {
                        KotoGlassCard(modifier = Modifier.fillMaxWidth(), strong = true) {
                            if (openPath == null) {
                                Text("Выберите файл во вкладке «Файлы» или создайте новый.", style = MaterialTheme.typography.bodyMedium, color = g.textSecondary)
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(openPath.orEmpty(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = g.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val changed = editorText != originalText
                                        Text(
                                            "${editorText.lines().size} строк · ${if (changed) "не сохранено" else "сохранено"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (changed) g.oliveAccent else g.textTertiary
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        IconButton(onClick = { vm.saveWorkspaceFile() }, modifier = Modifier.size(36.dp)) {
                                            Icon(Icons.Outlined.Save, contentDescription = "Сохранить", tint = g.textPrimary)
                                        }
                                        IconButton(onClick = { openPath?.let { vm.deleteWorkspaceFile(it) } }, modifier = Modifier.size(36.dp)) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить", tint = g.danger)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(320.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(g.buttonSubtleBg)
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp)
                                ) {
                                    BasicTextField(
                                        value = editorText,
                                        onValueChange = { vm.updateWorkspaceEditorText(it) },
                                        textStyle = TextStyle(
                                            color = g.textPrimary,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp
                                        ),
                                        cursorBrush = SolidColor(g.oliveAccent),
                                        visualTransformation = codeHighlighter,
                                        modifier = Modifier.width(680.dp)
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = aiTaskPrompt,
                                        onValueChange = { aiTaskPrompt = it },
                                        placeholder = { Text("Задача для ИИ по файлу/проекту…", maxLines = 1) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = g.oliveAccent,
                                            unfocusedBorderColor = g.glassBorder
                                        )
                                    )
                                    IconButton(
                                        onClick = {
                                            val q = aiTaskPrompt.trim()
                                            if (q.isNotEmpty()) {
                                                vm.runWorkspaceAgentGoal(q)
                                                aiTaskPrompt = ""
                                            }
                                        }
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Отправить", tint = g.oliveAccent)
                                    }
                                }
                                if (agentSnap.summary.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(agentSnap.summary, style = MaterialTheme.typography.labelSmall, color = g.textSecondary)
                                }
                            }
                        }
                    }
                }

                "DIFF" -> {
                    item {
                        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Текущий Diff", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                            Spacer(Modifier.height(6.dp))
                            if (openPath == null) {
                                Text("Откройте файл для сравнения изменений.", style = MaterialTheme.typography.bodySmall, color = g.textSecondary)
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(g.buttonSubtleBg)
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    diffLines.take(120).forEach { line ->
                                        val prefix = when (line.kind) {
                                            DiffLineKind.ADDED -> "+ "
                                            DiffLineKind.REMOVED -> "- "
                                            DiffLineKind.HEADER -> ""
                                            DiffLineKind.CONTEXT -> "  "
                                        }
                                        Text(
                                            prefix + line.text,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = when (line.kind) {
                                                DiffLineKind.ADDED -> g.oliveAccent
                                                DiffLineKind.REMOVED -> g.danger
                                                DiffLineKind.HEADER -> g.textTertiary
                                                DiffLineKind.CONTEXT -> g.textPrimary
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.History, contentDescription = null, tint = g.textSecondary, modifier = Modifier.size(18.dp))
                            Text("История версий (${snapshots.size})", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                        }
                    }
                    items(snapshots, key = { it.id }) { snap ->
                        val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.forLanguageTag("ru"))
                        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(snap.relativePath, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = g.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${snap.note} · ${fmt.format(Date(snap.createdAt))}", style = MaterialTheme.typography.labelSmall, color = g.textSecondary)
                                }
                                IconButton(onClick = { vm.restoreWorkspaceSnapshot(snap.id) }) {
                                    Icon(Icons.Outlined.Restore, contentDescription = "Восстановить", tint = g.oliveAccent)
                                }
                            }
                        }
                    }
                }

                "SEARCH" -> {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Поиск по всему проекту…") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = g.oliveAccent,
                                    unfocusedBorderColor = g.glassBorder
                                )
                            )
                            KotoPrimaryButton(
                                text = "Найти",
                                icon = Icons.Outlined.Search,
                                onClick = { vm.searchWorkspace(searchQuery) }
                            )
                        }
                    }
                    items(searchHits, key = { "${it.relativePath}:${it.lineNumber}:${it.linePreview.hashCode()}" }) { hit ->
                        KotoGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                vm.openWorkspaceFile(hit.relativePath)
                                activeSection = "EDITOR"
                            }
                        ) {
                            Text("${hit.relativePath}:${hit.lineNumber}", style = MaterialTheme.typography.labelSmall, color = g.oliveAccent, fontWeight = FontWeight.SemiBold)
                            Text(hit.linePreview, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = g.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                "INDEX" -> {
                    item {
                        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Локальный RAG-индекс проекта", style = MaterialTheme.typography.titleMedium, color = g.textPrimary)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Проиндексировано файлов: ${indexEntries.size}. Индекс используется для извлечения символов, импортов и компактного контекста при запросах к локальным моделям.",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textSecondary
                            )
                            Spacer(Modifier.height(10.dp))
                            KotoPrimaryButton(
                                text = "Обновить индекс проекта",
                                icon = Icons.Outlined.Refresh,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { vm.indexWorkspaceProject() }
                            )
                        }
                    }
                    items(indexEntries, key = { it.id }) { entry ->
                        KotoGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                vm.openWorkspaceFile(entry.relativePath)
                                activeSection = "EDITOR"
                            }
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(entry.relativePath, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = g.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("${entry.language} · ${entry.lineCount} стр.", style = MaterialTheme.typography.labelSmall, color = g.oliveAccent)
                            }
                            if (entry.summary.isNotBlank()) {
                                Text(entry.summary, style = MaterialTheme.typography.labelSmall, color = g.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = g.glassSurfaceStrong,
            title = { Text("Новый файл", color = g.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newFilePath,
                    onValueChange = { newFilePath = it },
                    placeholder = { Text("src/Main.kt") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = g.oliveAccent,
                        unfocusedBorderColor = g.glassBorder
                    )
                )
            },
            confirmButton = {
                KotoPrimaryButton(
                    text = "Создать",
                    onClick = {
                        val path = newFilePath.trim()
                        if (path.isNotEmpty()) {
                            vm.createWorkspaceFile(path)
                            activeSection = "EDITOR"
                        }
                        newFilePath = ""
                        showNewFileDialog = false
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) {
                    Text("Отмена", color = g.textSecondary)
                }
            }
        )
    }
}

private class CodeSyntaxVisualTransformation(
    private val keywordColor: androidx.compose.ui.graphics.Color,
    private val commentColor: androidx.compose.ui.graphics.Color,
    private val stringColor: androidx.compose.ui.graphics.Color
) : VisualTransformation {
    private val keywordRegex = Regex("\\b(fun|val|var|class|object|interface|enum|data|return|if|else|when|for|while|import|package|suspend|private|public|override|def|async|await|const|let|function|export)\\b")
    private val stringRegex = Regex("\"([^\"\\\\]|\\\\.)*\"")
    private val commentRegex = Regex("//[^\\n]*|#[^\\n]*")

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val annotated = buildAnnotatedString {
            append(raw)
            keywordRegex.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
            }
            stringRegex.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = stringColor), m.range.first, m.range.last + 1)
            }
            commentRegex.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = commentColor), m.range.first, m.range.last + 1)
            }
        }
        return TransformedText(annotated, OffsetMapping.Identity)
    }
}
