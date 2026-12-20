package com.koto.companion.overlay

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * Local-only foreground app inspector using UsageStatsManager after explicit user consent.
 * Never transmits app usage history off the device.
 */
class GameModeMonitor(private val context: Context) {

    private val gameCache = mutableMapOf<String, Boolean>()
    private var lastForegroundPkg: String? = null

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings() {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(intent) }
    }

    fun getForegroundPackage(): String? {
        if (!hasUsageAccess()) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val end = System.currentTimeMillis()
        val start = end - 12_000L
        val events = runCatching { usm.queryEvents(start, end) }.getOrNull() ?: return lastForegroundPkg
        val event = UsageEvents.Event()
        var latestPkg = lastForegroundPkg
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            @Suppress("DEPRECATION")
            val isResumed = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (isResumed && !event.packageName.isNullOrBlank()) {
                latestPkg = event.packageName
            }
        }
        lastForegroundPkg = latestPkg
        return latestPkg
    }

    fun isGamePackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        gameCache[packageName]?.let { return it }
        val isGame = runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            @Suppress("DEPRECATION")
            val legacyGame = (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            val catGame = info.category == ApplicationInfo.CATEGORY_GAME
            legacyGame || catGame
        }.getOrDefault(false)
        gameCache[packageName] = isGame
        return isGame
    }

    fun isDefaultLauncher(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        val launcherPkg = resolved?.activityInfo?.packageName
        return packageName == launcherPkg
    }
}
