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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.koto.companion.service.FloatingMascotService
import com.koto.companion.ui.components.ConfirmationSheetDialog
import com.koto.companion.ui.components.ExportJsonDialog
import com.koto.companion.ui.components.KotoBackdrop
import com.koto.companion.ui.screens.ChatScreen
import com.koto.companion.ui.screens.HomeCompanionScreen
import com.koto.companion.ui.screens.MemoryScreen
import com.koto.companion.ui.screens.SettingsProvidersScreen
import com.koto.companion.ui.screens.WorkspaceScreen
import com.koto.companion.ui.theme.KotoTheme
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel

class MainActivity : ComponentActivity() {

    private val vm: KotoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialTab = if (intent?.getBooleanExtra(FloatingMascotService.EXTRA_OPEN_CHAT, false) == true) 1 else 0

        setContent {
            val themeMode by vm.themeMode.collectAsState()
            val pendingConfirm by vm.pendingConfirmation.collectAsState()
            val exportedJson by vm.exportedMemoryJson.collectAsState()
            val statusBanner by vm.statusBanner.collectAsState()
            val chatError by vm.chatError.collectAsState()
            val context = LocalContext.current

            KotoTheme(mode = themeMode) {
                val glass = LocalKotoGlass.current
                val snackbarHostState = remember { SnackbarHostState() }
                var selectedTab by remember { mutableIntStateOf(initialTab) }
                var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) pendingMicAction?.invoke()
                    pendingMicAction = null
                }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { }

                val calendarPermissionLauncher = rememberLauncherForActivityResult(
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
                ) { uri ->
                    if (uri != null) vm.attachUri(uri)
                }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                LaunchedEffect(statusBanner, chatError) {
                    val msg = chatError ?: statusBanner
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        vm.clearBanner()
                    }
                }

                val requestMic: (() -> Unit) -> Unit = { action ->
                    pendingMicAction = action
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }

                KotoBackdrop {
                    Scaffold(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            NavigationBar(containerColor = glass.glassSurfaceStrong) {
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = { Icon(Icons.Outlined.Pets, contentDescription = null) },
                                    label = { Text("Koto") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = { Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null) },
                                    label = { Text("Чат") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
                                    label = { Text("Дела") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    icon = { Icon(Icons.Outlined.Psychology, contentDescription = null) },
                                    label = { Text("Память") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 4,
                                    onClick = { selectedTab = 4 },
                                    icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                    label = { Text("ИИ") }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            when (selectedTab) {
                                0 -> HomeCompanionScreen(
                                    vm = vm,
                                    onOpenChat = { selectedTab = 1 },
                                    onRequestMic = requestMic
                                )
                                1 -> ChatScreen(
                                    vm = vm,
                                    onPickAttachment = {
                                        attachmentLauncher.launch(arrayOf("image/*", "text/*", "application/pdf"))
                                    },
                                    onRequestMic = requestMic
                                )
                                2 -> WorkspaceScreen(
                                    vm = vm,
                                    onPickSafFolder = { safTreeLauncher.launch(null) },
                                    onRequestCalendar = {
                                        calendarPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.READ_CALENDAR,
                                                Manifest.permission.WRITE_CALENDAR
                                            )
                                        )
                                    }
                                )
                                3 -> MemoryScreen(vm = vm)
                                4 -> SettingsProvidersScreen(vm = vm)
                            }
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
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Экспорт памяти Koto"))
                        }
                    )
                }
            }
        }
    }
}
