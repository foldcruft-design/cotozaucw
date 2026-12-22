package com.koto.companion.domain.tools

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.koto.companion.domain.model.CapabilityStatus
import com.koto.companion.domain.model.DeviceCapabilityEntry
import com.koto.companion.domain.model.DeviceCapabilityId

/**
 * Evaluates REAL Android runtime permissions, SAF persisted read/write grants,
 * overlay permission, notifications, camera hardware, photo access, and default assistant role.
 * Never returns simulated/cached fake toggles.
 */
object DeviceCapabilityChecker {

    fun inspectAll(context: Context, safTreeUri: String?): List<DeviceCapabilityEntry> {
        val persisted = runCatching { context.contentResolver.persistedUriPermissions }.getOrDefault(emptyList())
        val matchingSaf = persisted.firstOrNull { !safTreeUri.isNullOrBlank() && it.uri.toString() == safTreeUri }
        val safRead = matchingSaf?.isReadPermission == true
        val safWrite = matchingSaf?.isWritePermission == true

        val overlayGranted = Settings.canDrawOverlays(context)
        val micGranted = hasPermission(context, Manifest.permission.RECORD_AUDIO)

        val notifStatus = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                if (hasPermission(context, Manifest.permission.POST_NOTIFICATIONS) &&
                    NotificationManagerCompat.from(context).areNotificationsEnabled()
                ) CapabilityStatus.GRANTED else CapabilityStatus.DENIED
            }
            NotificationManagerCompat.from(context).areNotificationsEnabled() -> CapabilityStatus.GRANTED
            else -> CapabilityStatus.SETUP_REQUIRED
        }

        val photosStatus = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                when {
                    hasPermission(context, Manifest.permission.READ_MEDIA_IMAGES) -> CapabilityStatus.GRANTED
                    hasPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> CapabilityStatus.GRANTED
                    else -> CapabilityStatus.DENIED
                }
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                if (hasPermission(context, Manifest.permission.READ_MEDIA_IMAGES)) CapabilityStatus.GRANTED
                else CapabilityStatus.DENIED
            }
            else -> {
                if (hasPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE)) CapabilityStatus.GRANTED
                else CapabilityStatus.DENIED
            }
        }

        val hasCameraHw = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        val cameraStatus = when {
            !hasCameraHw -> CapabilityStatus.UNSUPPORTED
            hasPermission(context, Manifest.permission.CAMERA) -> CapabilityStatus.GRANTED
            else -> CapabilityStatus.DENIED
        }

        val assistantStatus = checkDefaultAssistantStatus(context)

        return listOf(
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.SAF_FILES,
                title = "Файлы и папки (SAF)",
                reason = "Доступ только к выбранной вами папке через Storage Access Framework без полного доступа к памяти.",
                status = if (safRead) CapabilityStatus.GRANTED else CapabilityStatus.SETUP_REQUIRED,
                optional = true,
                actionLabel = if (safRead) "Сменить папку" else "Выбрать папку"
            ),
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.DOCUMENT_EDIT,
                title = "Чтение и редактирование документов",
                reason = "Позволяет открывать, создавать, копировать, перемещать и сохранять текстовые файлы в выбранной папке.",
                status = when {
                    safRead && safWrite -> CapabilityStatus.GRANTED
                    safRead && !safWrite -> CapabilityStatus.SETUP_REQUIRED
                    else -> CapabilityStatus.SETUP_REQUIRED
                },
                optional = true,
                actionLabel = if (safRead && safWrite) "Обновить" else "Выдать запись"
            ),
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.DELETE_WITH_CONFIRM,
                title = "Удаление файлов с подтверждением",
                reason = "Всегда запрашивает явное подтверждение с именем файла перед удалением через SAF.",
                status = if (safRead && safWrite) CapabilityStatus.GRANTED else CapabilityStatus.SETUP_REQUIRED,
                optional = true,
                actionLabel = if (safRead && safWrite) "Активно" else "Подключить папку"
            ),
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.OVERLAY,
                title = "Оверлей поверх окон",
                reason = "Необходимо для плавающего маскота Koto и компактного окна чата на рабочем столе.",
                status = if (overlayGranted) CapabilityStatus.GRANTED else CapabilityStatus.DENIED,
                optional = true,
                actionLabel = if (overlayGranted) "Открыть настройки" else "Разрешить"
            ),
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.MICROPHONE,
                title = "Микрофон для голосовых команд",
                reason = "Активируется только по вашему нажатию для распознавания речи.",
                status = if (micGranted) CapabilityStatus.GRANTED else CapabilityStatus.DENIED,
                optional = true,
                actionLabel = if (micGranted) "Выдано" else "Разрешить"
            ),
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.NOTIFICATIONS,
                title = "Уведомления и напоминания",
                reason = "Для работы напоминаний, таймеров и уведомления о статусе плавающего маскота.",
                status = notifStatus,
                optional = true,
                actionLabel = if (notifStatus == CapabilityStatus.GRANTED) "Настройки" else "Разрешить"
            ),
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.PHOTOS,
                title = "Доступ к выбранным фото",
                reason = "Позволяет выбирать изображения для анализа, фона стекла и пользовательских скинов.",
                status = photosStatus,
                optional = true,
                actionLabel = if (photosStatus == CapabilityStatus.GRANTED) "Изменить" else "Разрешить"
            ),
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.CAMERA,
                title = "Камера для распознавания изображений",
                reason = "Запрашивается только при съёмке документа или объекта для анализа ИИ.",
                status = cameraStatus,
                optional = true,
                actionLabel = when (cameraStatus) {
                    CapabilityStatus.UNSUPPORTED -> "Недоступно"
                    CapabilityStatus.GRANTED -> "Выдано"
                    else -> "Разрешить"
                }
            ),
            DeviceCapabilityEntry(
                id = DeviceCapabilityId.DEFAULT_ASSISTANT,
                title = "Цифровой помощник по умолчанию",
                reason = "Опционально позволяет вызывать Koto системным жестом помощника, если поддерживается прошивкой.",
                status = assistantStatus,
                optional = true,
                actionLabel = when (assistantStatus) {
                    CapabilityStatus.UNSUPPORTED -> "Не поддерживается"
                    CapabilityStatus.GRANTED -> "Открыть настройки"
                    else -> "Назначить"
                }
            )
        )
    }

    private fun checkDefaultAssistantStatus(context: Context): CapabilityStatus {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java) ?: return CapabilityStatus.UNSUPPORTED
            when {
                !rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) -> CapabilityStatus.UNSUPPORTED
                rm.isRoleHeld(RoleManager.ROLE_ASSISTANT) -> CapabilityStatus.GRANTED
                else -> CapabilityStatus.SETUP_REQUIRED
            }
        } else {
            val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
            val resolved = intent.resolveActivity(context.packageManager)
            if (resolved != null) CapabilityStatus.SETUP_REQUIRED else CapabilityStatus.UNSUPPORTED
        }
    }

    fun photoPermissionsToRequest(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun buildOverlaySettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun buildAppNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildAssistantIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                return rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
            }
        }
        val fallback = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        return fallback.takeIf { it.resolveActivity(context.packageManager) != null }
    }

    private fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
