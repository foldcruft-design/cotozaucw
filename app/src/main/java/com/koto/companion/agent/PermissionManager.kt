package com.koto.companion.agent

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Central Android runtime & special-permission gatekeeper for AgentEngine.
 */
class PermissionManager(private val context: Context) {

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun hasNotificationsPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasCalendarPermission(): Boolean {
        val read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        val write = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        return read && write
    }

    fun checkToolPermission(toolName: String, safTreeUri: String?): String? {
        return when (toolName) {
            "search_files", "read_file", "create_folder", "create_text_file",
            "rename_file", "copy_file", "move_file", "sort_files_by_type", "delete_file" -> {
                if (safTreeUri.isNullOrBlank()) {
                    "Не подключена папка Android Storage Access Framework. Откройте вкладку «Инструменты → Файлы» и выберите папку."
                } else null
            }
            "list_calendar_events", "create_calendar_event" -> {
                if (!hasCalendarPermission()) {
                    "Требуется разрешение на доступ к календарю Android."
                } else null
            }
            "schedule_reminder" -> {
                if (!hasNotificationsPermission()) {
                    "Включите разрешение на уведомления для таймеров и напоминаний."
                } else null
            }
            else -> null
        }
    }
}
