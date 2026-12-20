package com.koto.companion.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.koto.companion.R
import com.koto.companion.overlay.ProactiveAssistant
import com.koto.companion.overlay.ProactiveEventKind
import java.util.concurrent.TimeUnit

class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE) ?: "Напоминание Koto"
        val body = inputData.getString(KEY_BODY) ?: "Время выполнить запланированное дело."
        showNotification(applicationContext, title, body)
        val kind = if (title.contains("Таймер", ignoreCase = true)) {
            ProactiveEventKind.TIMER_DONE
        } else {
            ProactiveEventKind.REMINDER
        }
        ProactiveAssistant.emit(kind, title, body)
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "koto_reminders_channel"
        const val KEY_TITLE = "reminder_title"
        const val KEY_BODY = "reminder_body"

        fun taskUniqueName(taskId: Long): String = "koto_task_reminder_$taskId"
        fun widgetTimerUniqueName(widgetId: Long): String = "koto_widget_timer_$widgetId"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.reminders_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.reminders_channel_desc)
                }
                manager.createNotificationChannel(channel)
            }
        }

        fun schedule(
            context: Context,
            title: String,
            body: String,
            delaySeconds: Long,
            uniqueName: String? = null
        ) {
            ensureChannel(context)
            val data = Data.Builder()
                .putString(KEY_TITLE, title)
                .putString(KEY_BODY, body)
                .build()
            val req = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delaySeconds.coerceAtLeast(1L), TimeUnit.SECONDS)
                .setInputData(data)
                .addTag("koto_reminder")
                .apply { if (!uniqueName.isNullOrBlank()) addTag(uniqueName) }
                .build()
            val wm = WorkManager.getInstance(context)
            if (!uniqueName.isNullOrBlank()) {
                wm.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, req)
            } else {
                wm.enqueue(req)
            }
        }

        fun cancelByName(context: Context, uniqueName: String) {
            if (uniqueName.isBlank()) return
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(uniqueName)
            }
        }

        fun cancelTaskReminder(context: Context, taskId: Long) {
            if (taskId > 0L) cancelByName(context, taskUniqueName(taskId))
        }

        fun cancelWidgetTimer(context: Context, widgetId: Long) {
            if (widgetId > 0L) cancelByName(context, widgetTimerUniqueName(widgetId))
        }

        private fun showNotification(context: Context, title: String, body: String) {
            ensureChannel(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher_round)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context)
                .notify((System.currentTimeMillis() and 0x7FFFFFFFL).toInt(), notification)
        }
    }
}
