package com.koto.companion.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.koto.companion.data.local.MemoryEntryEntity
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.MemoryCategory
import com.koto.companion.ui.components.GlassPanel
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
    onRequestMic: (() -> Unit) -> Unit
) {
    val glass = LocalKotoGlass.current
    val mascotState by vm.mascotState.collectAsState()
    val isSpeaking by vm.voiceEngine.isSpeaking.collectAsState()
    val isListening by vm.voiceEngine.isListening.collectAsState()
    val overlay by vm.overlaySettings.collectAsState()
    val provider by vm.activeProvider.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val notes by vm.notes.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Koto", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "${mascotState.label} · ${provider.displayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.textSecondary
                    )
                }
                OutlinedButton(onClick = onOpenChat) {
                    Text("Чат")
                }
            }
        }

        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(276.dp),
                    contentAlignment = Alignment.Center
                ) {
                    KotoMascotView(
                        state = mascotState,
                        isSpeaking = isSpeaking,
                        batterySaver = overlay.batterySaver,
                        size = 250.dp,
                        onTap = { vm.onMascotTap() },
                        onPet = { vm.onMascotPet() }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Нажмите или погладьте Koto, чтобы взаимодействовать",
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.textSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        MascotState.IDLE_BREATHING,
                        MascotState.JOY,
                        MascotState.CURIOUS,
                        MascotState.THINKING,
                        MascotState.SLEEP,
                        MascotState.YAWN,
                        MascotState.STRETCH,
                        MascotState.WALK,
                        MascotState.PURR,
                        MascotState.SURPRISE,
                        MascotState.CONFUSED,
                        MascotState.SAD,
                        MascotState.HEAD_TILT,
                        MascotState.EAR_WIGGLE
                    ).forEach { st ->
                        FilterChip(
                            selected = mascotState == st,
                            onClick = { vm.setMascotState(st) },
                            label = { Text(st.label) }
                        )
                    }
                }
            }
        }

        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Быстрые действия", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (isListening) {
                                vm.voiceEngine.stopListening()
                            } else {
                                onRequestMic {
                                    vm.voiceEngine.startListening { transcript ->
                                        vm.sendMessage(transcript)
                                        onOpenChat()
                                    }
                                }
                            }
                        }
                    ) {
                        Icon(
                            if (isListening) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isListening) "Стоп" else "Голос")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { vm.scheduleQuickTimer(15, "Короткий перерыв") }
                    ) {
                        Text("Таймер 15 мин")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        "Активных задач: ${tasks.count { !it.isDone }}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.textSecondary
                    )
                    Text(
                        "Заметок: ${notes.size}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.textSecondary
                    )
                }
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
    val glass = LocalKotoGlass.current
    val messages by vm.currentMessages.collectAsState()
    val isStreaming by vm.isStreaming.collectAsState()
    val isSpeaking by vm.voiceEngine.isSpeaking.collectAsState()
    val isListening by vm.voiceEngine.isListening.collectAsState()
    val voiceSettings by vm.voiceSettings.collectAsState()
    val pendingAttachment by vm.pendingAttachment.collectAsState()
    val mascotState by vm.mascotState.collectAsState()
    val activeProvider by vm.activeProvider.collectAsState()

    var input by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KotoMascotView(
                        state = mascotState,
                        isSpeaking = isSpeaking,
                        size = 56.dp,
                        onTap = { vm.onMascotTap() },
                        onPet = { vm.onMascotPet() }
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Диалог с Koto", style = MaterialTheme.typography.titleMedium)
                        Text(activeProvider.displayName, style = MaterialTheme.typography.labelMedium, color = glass.textSecondary)
                    }
                }
                Row {
                    IconButton(onClick = {
                        vm.updateVoiceSettings(voiceSettings.copy(ttsEnabled = !voiceSettings.ttsEnabled))
                    }) {
                        Icon(
                            if (voiceSettings.ttsEnabled) Icons.Outlined.VolumeUp else Icons.Outlined.VolumeOff,
                            contentDescription = "Озвучка"
                        )
                    }
                    TextButton(onClick = { vm.startNewConversation() }) {
                        Text("Новый")
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    GlassPanel(modifier = Modifier.fillMaxWidth()) {
                        Text("Спросите о чём угодно", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Koto помогает с учёбой, переводом, кодом, расписанием, изображениями и документами. Перед началом подключите API-ключ в разделе «Настройки».",
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.textSecondary
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    GlassPanel(
                        modifier = Modifier.fillMaxWidth(0.88f),
                        strong = isUser,
                        cornerRadius = 18.dp
                    ) {
                        Text(
                            if (isUser) "Вы" else "Koto · ${msg.modelName.ifEmpty { msg.providerName }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.textSecondary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            msg.content.ifEmpty { if (isStreaming) "Думаю…" else "" },
                            style = MaterialTheme.typography.bodyLarge
                        )
                        msg.attachmentName?.let { attName ->
                            Spacer(Modifier.height(4.dp))
                            Text("Вложение: $attName", style = MaterialTheme.typography.labelMedium, color = glass.oliveAccent)
                        }
                    }
                }
            }
        }

        pendingAttachment?.let { att ->
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Файл: ${att.displayName}", style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { vm.removeAttachment() }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Убрать")
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onPickAttachment) {
                Icon(Icons.Outlined.AttachFile, contentDescription = "Прикрепить файл")
            }
            IconButton(onClick = {
                if (isListening) vm.voiceEngine.stopListening()
                else onRequestMic {
                    vm.voiceEngine.startListening { input = it }
                }
            }) {
                Icon(
                    if (isListening) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                    contentDescription = "Голосовой ввод"
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Напишите Koto…") },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f),
                maxLines = 4
            )
            if (isStreaming) {
                IconButton(onClick = { vm.stopStreaming() }) {
                    Icon(Icons.Outlined.StopCircle, contentDescription = "Остановить")
                }
            } else {
                IconButton(onClick = {
                    if (input.isNotBlank() || pendingAttachment != null) {
                        vm.sendMessage(input)
                        input = ""
                    }
                }) {
                    Icon(Icons.Outlined.Send, contentDescription = "Отправить")
                }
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
    val glass = LocalKotoGlass.current
    var section by remember { mutableStateOf("tasks") }
    val notes by vm.notes.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val safFiles by vm.safFiles.collectAsState()
    val hiddenFiles by vm.hiddenFiles.collectAsState()
    val hiddenSet = remember(hiddenFiles) { hiddenFiles.filter { it.hidden }.map { it.uriString }.toSet() }
    val safTree by vm.safTreeUri.collectAsState()
    val events by vm.calendarEvents.collectAsState()
    val apps by vm.launchableApps.collectAsState()

    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var taskTitle by remember { mutableStateOf("") }
    var fileSearch by remember { mutableStateOf("") }
    var newFolderName by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Инструменты", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "tasks" to "Задачи",
                "notes" to "Заметки",
                "files" to "Файлы SAF",
                "calendar" to "Календарь",
                "apps" to "Приложения"
            ).forEach { (id, label) ->
                FilterChip(selected = section == id, onClick = { section = id }, label = { Text(label) })
            }
        }
        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (section) {
                "tasks" -> {
                    item {
                        GlassPanel(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = taskTitle,
                                onValueChange = { taskTitle = it },
                                label = { Text("Новая задача") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    vm.addTask(taskTitle)
                                    taskTitle = ""
                                }) { Text("Добавить") }
                                OutlinedButton(onClick = {
                                    vm.addTask(taskTitle.ifBlank { "Напоминание" }, reminderMinutes = 30)
                                    taskTitle = ""
                                }) { Text("+30 мин") }
                            }
                        }
                    }
                    items(tasks, key = { it.id }) { task ->
                        GlassPanel(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { vm.toggleTask(task) }) {
                                    Icon(
                                        if (task.isDone) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                        contentDescription = "Выполнено"
                                    )
                                }
                                Text(task.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                IconButton(onClick = { vm.deleteTask(task) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить")
                                }
                            }
                        }
                    }
                }
                "notes" -> {
                    item {
                        GlassPanel(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = noteTitle,
                                onValueChange = { noteTitle = it },
                                label = { Text("Заголовок") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = noteBody,
                                onValueChange = { noteBody = it },
                                label = { Text("Текст заметки") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 3
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                vm.addNote(noteTitle, noteBody)
                                noteTitle = ""
                                noteBody = ""
                            }) { Text("Сохранить заметку") }
                        }
                    }
                    items(notes, key = { it.id }) { note ->
                        GlassPanel(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(note.title, style = MaterialTheme.typography.titleMedium)
                                    Text(note.content, style = MaterialTheme.typography.bodyMedium, color = glass.textSecondary)
                                }
                                IconButton(onClick = { vm.deleteNote(note) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить")
                                }
                            }
                        }
                    }
                }
                "files" -> {
                    item {
                        GlassPanel(modifier = Modifier.fillMaxWidth()) {
                            Text("Storage Access Framework", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Koto работает только с папками, к которым вы явно дали доступ.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = glass.textSecondary
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onPickSafFolder) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (safTree == null) "Выбрать папку" else "Сменить")
                                }
                                OutlinedButton(onClick = { showHidden = !showHidden }) {
                                    Text(if (showHidden) "Скрыть скрытые" else "Показать скрытые")
                                }
                            }
                            if (safTree != null) {
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = fileSearch,
                                    onValueChange = {
                                        fileSearch = it
                                        vm.searchSaf(it)
                                    },
                                    label = { Text("Поиск файлов") },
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
                                    IconButton(onClick = {
                                        vm.createSafFolder(newFolderName)
                                        newFolderName = ""
                                    }) {
                                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Создать папку")
                                    }
                                }
                            }
                        }
                    }
                    items(safFiles.filter { showHidden || !hiddenSet.contains(it.uriString) }, key = { it.uriString }) { item ->
                        val isHidden = hiddenSet.contains(item.uriString)
                        GlassPanel(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.Medium)
                                    Text(
                                        if (item.isDirectory) "Папка" else "${item.sizeBytes} байт",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = glass.textSecondary
                                    )
                                }
                                IconButton(onClick = { vm.toggleFileHidden(item, isHidden) }) {
                                    Icon(
                                        if (isHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                        contentDescription = "Видимость в Koto"
                                    )
                                }
                                IconButton(onClick = { vm.requestFileRename(item, "renamed_${item.name}") }) {
                                    Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = "Переименовать")
                                }
                                IconButton(onClick = { vm.requestFileDelete(item) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить")
                                }
                            }
                        }
                    }
                }
                "calendar" -> {
                    item {
                        GlassPanel(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Календарь", style = MaterialTheme.typography.titleMedium)
                                Button(onClick = onRequestCalendar) {
                                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Обновить")
                                }
                            }
                        }
                    }
                    if (events.isEmpty()) {
                        item {
                            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                                Text("События не загружены или разрешение ещё не предоставлено.", color = glass.textSecondary)
                            }
                        }
                    } else {
                        val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale("ru"))
                        items(events, key = { it.id }) { ev ->
                            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                                Text(ev.title, style = MaterialTheme.typography.titleMedium)
                                Text(fmt.format(Date(ev.startMillis)), style = MaterialTheme.typography.labelMedium, color = glass.textSecondary)
                            }
                        }
                    }
                }
                "apps" -> {
                    items(apps, key = { it.packageName }) { app ->
                        GlassPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.launchApp(app.packageName) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyLarge)
                                    Text(app.packageName, style = MaterialTheme.typography.labelMedium, color = glass.textSecondary)
                                }
                                Icon(Icons.Outlined.OpenInNew, contentDescription = "Открыть")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryScreen(vm: KotoViewModel) {
    val glass = LocalKotoGlass.current
    val entries by vm.memoryEntries.collectAsState()
    val privacy by vm.privacySettings.collectAsState()

    var category by remember { mutableStateOf(MemoryCategory.PREFERENCE) }
    var key by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Память", style = MaterialTheme.typography.headlineMedium)
                OutlinedButton(onClick = { vm.exportMemory() }) {
                    Text("Экспорт JSON")
                }
            }
        }

        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Согласие на передачу контекста ИИ", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Передавать выбранные факты памяти", modifier = Modifier.weight(1f))
                    Switch(
                        checked = privacy.includeMemoryInPrompts,
                        onCheckedChange = { vm.updatePrivacySettings(privacy.copy(includeMemoryInPrompts = it)) }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Передавать заметки", modifier = Modifier.weight(1f))
                    Switch(
                        checked = privacy.includeNotesInPrompts,
                        onCheckedChange = { vm.updatePrivacySettings(privacy.copy(includeNotesInPrompts = it)) }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Передавать активные задачи", modifier = Modifier.weight(1f))
                    Switch(
                        checked = privacy.includeTasksInPrompts,
                        onCheckedChange = { vm.updatePrivacySettings(privacy.copy(includeTasksInPrompts = it)) }
                    )
                }
            }
        }

        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Добавить запись", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MemoryCategory.entries.forEach { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat.label) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Ключ / тема") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Значение") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    vm.addMemory(category, key, value, enabledForAi = true)
                    key = ""
                    value = ""
                }) { Text("Сохранить") }
            }
        }

        items(entries, key = { it.id }) { entry: MemoryEntryEntity ->
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = entry.enabledForAi, onCheckedChange = { vm.toggleMemoryAiConsent(entry) })
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${entry.key} · ${entry.category}", style = MaterialTheme.typography.labelMedium, color = glass.textSecondary)
                        Text(entry.value, style = MaterialTheme.typography.bodyLarge)
                    }
                    IconButton(onClick = { vm.requestDeleteMemory(entry) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить")
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsProvidersScreen(vm: KotoViewModel) {
    val context = LocalContext.current
    val glass = LocalKotoGlass.current
    val activeProvider by vm.activeProvider.collectAsState()
    val themeMode by vm.themeMode.collectAsState()
    val overlay by vm.overlaySettings.collectAsState()
    val voice by vm.voiceSettings.collectAsState()
    val fetchedModels by vm.fetchedModels.collectAsState()

    var apiKeyInput by remember(activeProvider) { mutableStateOf("") }
    var baseUrl by remember(activeProvider) { mutableStateOf(activeProvider.defaultBaseUrl) }
    var modelName by remember(activeProvider) { mutableStateOf(activeProvider.defaultModelHint) }
    var temperature by remember(activeProvider) { mutableFloatStateOf(0.7f) }
    var maxTokens by remember(activeProvider) { mutableFloatStateOf(1024f) }

    LaunchedEffect(activeProvider) {
        baseUrl = vm.settingsStore.observeProviderBaseUrl(activeProvider).first()
        modelName = vm.settingsStore.observeProviderModel(activeProvider).first()
        val p = vm.settingsStore.observeGenerationParams(activeProvider).first()
        temperature = p.temperature
        maxTokens = p.maxTokens.toFloat()
    }

    val storedMask = remember(activeProvider, apiKeyInput) {
        KeystoreVault.maskKey(vm.vault.getApiKey(activeProvider))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Настройки и ИИ", style = MaterialTheme.typography.headlineMedium)
        }

        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Провайдер ИИ", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiProviderType.entries.forEach { provider ->
                        FilterChip(
                            selected = activeProvider == provider,
                            onClick = { vm.selectActiveProvider(provider) },
                            label = { Text(provider.displayName) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text(if (storedMask.isNotEmpty()) "API-ключ (сохранён: $storedMask)" else "API-ключ (Android Keystore)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (activeProvider.supportsCustomBaseUrl) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base URL") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("Модель") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (fetchedModels.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        fetchedModels.take(15).forEach { m ->
                            FilterChip(selected = modelName == m, onClick = { modelName = m }, label = { Text(m) })
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Temperature: ${"%.2f".format(temperature)}", style = MaterialTheme.typography.labelMedium)
                Slider(value = temperature, onValueChange = { temperature = it }, valueRange = 0f..2f)
                Text("Max tokens: ${maxTokens.toInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(value = maxTokens, onValueChange = { maxTokens = it }, valueRange = 128f..8192f)

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        vm.saveProviderConfig(
                            provider = activeProvider,
                            apiKeyInput = apiKeyInput,
                            baseUrl = baseUrl,
                            model = modelName,
                            params = GenerationParams(temperature = temperature, maxTokens = maxTokens.toInt())
                        )
                        apiKeyInput = ""
                    }) { Text("Сохранить") }
                    OutlinedButton(onClick = { vm.fetchModels(activeProvider, apiKeyInput, baseUrl) }) {
                        Text("Модели")
                    }
                    OutlinedButton(onClick = { vm.testProvider(activeProvider, apiKeyInput, baseUrl, modelName) }) {
                        Text("Проверить")
                    }
                }
            }
        }

        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Layers, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Плавающий маскот", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Отображает Koto поверх других приложений через официальный механизм Android.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.textSecondary
                )
                Spacer(Modifier.height(8.dp))
                val canDraw = Settings.canDrawOverlays(context)
                if (!canDraw) {
                    OutlinedButton(onClick = { openOverlayPermissionSettings(context) }) {
                        Text("Выдать разрешение поверх окон")
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Включить поверх приложений", modifier = Modifier.weight(1f))
                        Switch(checked = overlay.enabled, onCheckedChange = { vm.updateOverlaySettings(overlay.copy(enabled = it)) })
                    }
                }
                Text("Размер: ${(overlay.scale * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = overlay.scale, onValueChange = { vm.updateOverlaySettings(overlay.copy(scale = it)) }, valueRange = 0.5f..1.4f)
                Text("Прозрачность: ${(overlay.opacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = overlay.opacity, onValueChange = { vm.updateOverlaySettings(overlay.copy(opacity = it)) }, valueRange = 0.35f..1f)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Прилипание к краю", modifier = Modifier.weight(1f))
                    Switch(checked = overlay.snapToEdge, onCheckedChange = { vm.updateOverlaySettings(overlay.copy(snapToEdge = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Экономия аккумулятора", modifier = Modifier.weight(1f))
                    Switch(checked = overlay.batterySaver, onCheckedChange = { vm.updateOverlaySettings(overlay.copy(batterySaver = it)) })
                }
            }
        }

        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Голос и озвучка", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Озвучивать ответы Koto", modifier = Modifier.weight(1f))
                    Switch(checked = voice.ttsEnabled, onCheckedChange = { vm.updateVoiceSettings(voice.copy(ttsEnabled = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Микрофон (только по нажатию)", modifier = Modifier.weight(1f))
                    Switch(checked = voice.micEnabled, onCheckedChange = { vm.updateVoiceSettings(voice.copy(micEnabled = it)) })
                }
                Text("Скорость речи: ${"%.2f".format(voice.speechRate)}x", style = MaterialTheme.typography.labelMedium)
                Slider(value = voice.speechRate, onValueChange = { vm.updateVoiceSettings(voice.copy(speechRate = it)) }, valueRange = 0.6f..1.8f)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text("Тема оформления", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(selected = themeMode == mode, onClick = { vm.setThemeMode(mode) }, label = { Text(mode.label) })
                    }
                }
            }
        }
    }
}

private fun openOverlayPermissionSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
