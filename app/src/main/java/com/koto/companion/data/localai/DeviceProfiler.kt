package com.koto.companion.data.localai

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import kotlinx.serialization.Serializable

@Serializable
enum class PerformanceProfile(
    val label: String,
    val description: String,
    val defaultCtxCap: Int,
    val threadRatio: Float,
    val kvCacheType: String,
    val useVulkanIfAvailable: Boolean,
    val ramReserveFraction: Float
) {
    ECO(
        label = "Экономичный",
        description = "Меньше нагрева и расхода батареи, KV F16, 2–4 потока.",
        defaultCtxCap = 2048,
        threadRatio = 0.35f,
        kvCacheType = "f16",
        useVulkanIfAvailable = false,
        ramReserveFraction = 0.38f
    ),
    BALANCED(
        label = "Сбалансированный",
        description = "Оптимум скорости и памяти для повседневной работы, KV F16, до 4K контекста.",
        defaultCtxCap = 4096,
        threadRatio = 0.55f,
        kvCacheType = "f16",
        useVulkanIfAvailable = false,
        ramReserveFraction = 0.30f
    ),
    PERFORMANCE(
        label = "Максимальный",
        description = "Максимум потоков, контекст до 8K и Vulkan при реальной поддержке.",
        defaultCtxCap = 8192,
        threadRatio = 0.75f,
        kvCacheType = "f16",
        useVulkanIfAvailable = true,
        ramReserveFraction = 0.25f
    )
}

@Serializable
enum class ThermalLevel(val label: String, val shouldThrottle: Boolean, val shouldUnload: Boolean) {
    NORMAL("Нормальная", false, false),
    WARM("Умеренный нагрев", true, false),
    HOT("Сильный нагрев", true, false),
    CRITICAL("Критическая — выгрузка", true, true)
}

@Serializable
data class DeviceHardwareSnapshot(
    val modelName: String,
    val manufacturer: String,
    val socName: String,
    val isOnePlusAce3: Boolean,
    val abi: String,
    val cpuCores: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val safeModelBudgetMb: Long,
    val lowMemoryFlag: Boolean,
    val freeStorageMb: Long,
    val batteryTempC: Float,
    val thermalStatusCode: Int,
    val thermalLevel: ThermalLevel,
    val androidSdk: Int,
    val capabilities: NativeCapabilities
)

@Serializable
data class RuntimeTuning(
    val nCtx: Int,
    val nBatch: Int,
    val nThreads: Int,
    val kvCacheType: String,
    val gpuLayers: Int,
    val useMmap: Boolean,
    val useMlock: Boolean,
    val profileLabel: String,
    val backendLabel: String
)

/**
 * Pure-JVM testable hardware tuning math for OnePlus Ace 3 (Snapdragon 8 Gen 2,
 * 16 GB LPDDR5X, Adreno 740, UFS 4.0) and general ARM64 Android phones.
 */
object DeviceTuningMath {

    fun computeSafeModelBudgetMb(
        totalRamMb: Long,
        availableRamMb: Long,
        profile: PerformanceProfile
    ): Long {
        val minReserveMb = if (totalRamMb >= 12_000L) 4096L else 2048L
        val dynamicReserveMb = (totalRamMb * profile.ramReserveFraction).toLong().coerceAtLeast(minReserveMb)
        val fromTotal = (totalRamMb - dynamicReserveMb).coerceAtLeast(512L)
        val fromAvail = (availableRamMb - 1280L).coerceAtLeast(512L)
        return minOf(fromTotal, fromAvail)
    }

    fun isOnePlusAce3(manufacturer: String, model: String, soc: String): Boolean {
        val m = model.uppercase()
        val s = soc.uppercase()
        return m.contains("PJE110") ||
            m.contains("ACE 3") ||
            m.contains("ONEPLUS 12R") ||
            (manufacturer.equals("OnePlus", ignoreCase = true) && s.contains("SM8550"))
    }

    fun classifyThermal(batteryTempC: Float, thermalStatusCode: Int): ThermalLevel {
        return when {
            thermalStatusCode >= 4 || batteryTempC >= 45.0f -> ThermalLevel.CRITICAL
            thermalStatusCode == 3 || batteryTempC >= 42.0f -> ThermalLevel.HOT
            thermalStatusCode == 2 || batteryTempC >= 39.0f -> ThermalLevel.WARM
            else -> ThermalLevel.NORMAL
        }
    }

    fun recommendTuning(
        profile: PerformanceProfile,
        cpuCores: Int,
        safeModelBudgetMb: Long,
        modelEstimatedRamMb: Long,
        thermalLevel: ThermalLevel,
        vulkanReady: Boolean,
        isOnePlusAce3: Boolean,
        userCtxOverride: Int? = null,
        userThreadsOverride: Int? = null,
        userKvOverride: String? = null
    ): RuntimeTuning {
        val cores = cpuCores.coerceAtLeast(2)
        // On Snapdragon 8 Gen 2 (1x X3 + 4x A715 + 3x A510), 4-5 perf threads beat 8 threads due to memory bandwidth & little cores.
        val rawThreads = if (isOnePlusAce3) {
            when (profile) {
                PerformanceProfile.ECO -> 3
                PerformanceProfile.BALANCED -> 5
                PerformanceProfile.PERFORMANCE -> 6
            }
        } else {
            (cores * profile.threadRatio).toInt().coerceIn(2, 6)
        }
        val throttledThreads = if (thermalLevel.shouldThrottle) (rawThreads - 1).coerceAtLeast(2) else rawThreads
        val finalThreads = (userThreadsOverride ?: throttledThreads).coerceIn(1, 8)

        val headroomMb = (safeModelBudgetMb - modelEstimatedRamMb).coerceAtLeast(0L)
        val baseCtx = when {
            thermalLevel == ThermalLevel.HOT -> minOf(profile.defaultCtxCap, 2048)
            headroomMb < 768L -> 1024
            headroomMb < 1536L -> minOf(profile.defaultCtxCap, 2048)
            headroomMb < 3072L -> minOf(profile.defaultCtxCap, 4096)
            else -> profile.defaultCtxCap
        }
        val finalCtx = (userCtxOverride ?: baseCtx).coerceIn(512, 16384)
        val finalBatch = when {
            finalCtx >= 8192 -> 512
            finalCtx >= 4096 -> 256
            else -> 128
        }
        val finalKv = userKvOverride?.takeIf { it in setOf("f16", "q8_0", "q4_0") } ?: when {
            headroomMb < 1200L -> "q4_0"
            else -> profile.kvCacheType
        }
        val gpuLayers = if (profile.useVulkanIfAvailable && vulkanReady && !thermalLevel.shouldThrottle) 99 else 0
        val backendLabel = if (gpuLayers > 0) "Vulkan (эксперим.)" else "CPU ARM64 NEON"

        return RuntimeTuning(
            nCtx = finalCtx,
            nBatch = finalBatch,
            nThreads = finalThreads,
            kvCacheType = finalKv,
            gpuLayers = gpuLayers,
            useMmap = true,
            useMlock = false,
            profileLabel = profile.label,
            backendLabel = backendLabel
        )
    }
}

class DeviceProfiler(private val context: Context) {

    fun snapshot(profile: PerformanceProfile = PerformanceProfile.BALANCED): DeviceHardwareSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)

        val totalRamMb = mi.totalMem / (1024L * 1024L)
        val availRamMb = mi.availMem / (1024L * 1024L)
        val safeBudgetMb = DeviceTuningMath.computeSafeModelBudgetMb(totalRamMb, availRamMb, profile)

        val freeStorageMb = runCatching {
            val dir = context.getExternalFilesDir(null) ?: Environment.getDataDirectory()
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes / (1024L * 1024L)
        }.getOrDefault(0L)

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
        val batteryTempC = tempTenths / 10f

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { pm?.currentThermalStatus ?: 0 }.getOrDefault(0)
        } else 0

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.ifBlank { Build.HARDWARE }
        } else Build.HARDWARE

        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val caps = LlamaBridge.getCapabilities()

        return DeviceHardwareSnapshot(
            modelName = Build.MODEL ?: "Android",
            manufacturer = Build.MANUFACTURER ?: "Unknown",
            socName = socModel ?: "ARM64",
            isOnePlusAce3 = DeviceTuningMath.isOnePlusAce3(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty(), socModel.orEmpty()),
            abi = abi,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            safeModelBudgetMb = safeBudgetMb,
            lowMemoryFlag = mi.lowMemory,
            freeStorageMb = freeStorageMb,
            batteryTempC = batteryTempC,
            thermalStatusCode = thermalCode,
            thermalLevel = DeviceTuningMath.classifyThermal(batteryTempC, thermalCode),
            androidSdk = Build.VERSION.SDK_INT,
            capabilities = caps
        )
    }
}
