package com.koto.companion.domain.model

/**
 * Pure-JVM diagnostics snapshot used for on-device status display and secret-free export.
 * Never holds API keys, OAuth tokens, file contents, or chat messages.
 */
data class DiagnosticsSnapshot(
    val appVersion: String,
    val androidSdk: Int,
    val deviceModel: String,
    val manufacturer: String,
    val socName: String,
    val abi: String,
    val cpuCores: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val freeStorageMb: Long,
    val batteryTempC: Float,
    val thermalLabel: String,
    val nativeLibraryLoaded: Boolean,
    val hasLlamaCpp: Boolean,
    val llamaTag: String,
    val vulkanCompiled: Boolean,
    val gpuOffloadSupported: Boolean,
    val npuSupported: Boolean,
    val neon: Boolean,
    val fp16: Boolean,
    val dotprod: Boolean,
    val i8mm: Boolean,
    val loadedModelName: String,
    val loadedArch: String,
    val activeBackend: String,
    val activeCtx: Int,
    val activeKvType: String,
    val lastDecodeTokPerSec: Double,
    val lastErrorCode: String?,
    val statusNote: String,
    val overlayGranted: Boolean,
    val micGranted: Boolean,
    val notificationsGranted: Boolean,
    val calendarGranted: Boolean,
    val agentToolCount: Int,
    val lastAgentStatus: String,
    val activeSkinId: String
)

object DiagnosticsReportBuilder {

    private val secretPatterns = listOf(
        Regex("(?i)(api[_-]?key|bearer|token|secret|password)\\s*[:=]\\s*\\S+"),
        Regex("sk-[A-Za-z0-9_-]{12,}"),
        Regex("AIza[0-9A-Za-z_-]{20,}")
    )

    fun scrubSecrets(input: String): String {
        var out = input
        for (pattern in secretPatterns) {
            out = pattern.replace(out, "[REDACTED]")
        }
        return out
    }

    fun formatPlainText(s: DiagnosticsSnapshot): String = buildString {
        appendLine("Koto Android Companion — Отчёт диагностики")
        appendLine("Версия приложения: ${s.appVersion}")
        appendLine()
        appendLine("[Устройство]")
        appendLine("Модель: ${s.manufacturer} ${s.deviceModel}")
        appendLine("Android API: ${s.androidSdk}")
        appendLine("SoC: ${s.socName.ifBlank { "—" }}")
        appendLine("ABI / Ядра: ${s.abi} · ${s.cpuCores}")
        appendLine("RAM: свободно ${s.availableRamMb} МБ из ${s.totalRamMb} МБ")
        appendLine("Память: свободно ${s.freeStorageMb} МБ")
        appendLine("Температура батареи: ${s.batteryTempC} °C (${s.thermalLabel})")
        appendLine()
        appendLine("[Локальный ИИ (llama.cpp)]")
        appendLine("Библиотека загружена: ${yesNo(s.nativeLibraryLoaded)}")
        appendLine("llama.cpp встроен: ${yesNo(s.hasLlamaCpp)} (${s.llamaTag.ifBlank { "—" }})")
        appendLine("CPU SIMD: NEON=${yesNo(s.neon)}, FP16=${yesNo(s.fp16)}, DOTPROD=${yesNo(s.dotprod)}, I8MM=${yesNo(s.i8mm)}")
        appendLine("Vulkan скомпилирован: ${yesNo(s.vulkanCompiled)}, GPU offload: ${yesNo(s.gpuOffloadSupported)}")
        appendLine("NPU поддерживается: ${yesNo(s.npuSupported)}")
        appendLine("Загруженная модель: ${s.loadedModelName.ifBlank { "нет" }}")
        if (s.loadedModelName.isNotBlank()) {
            appendLine("Архитектура: ${s.loadedArch.ifBlank { "—" }}")
            appendLine("Бэкенд: ${s.activeBackend.ifBlank { "CPU" }} · ctx ${s.activeCtx} · KV ${s.activeKvType.ifBlank { "F16" }}")
            appendLine("Последняя скорость: ${"%.1f".format(s.lastDecodeTokPerSec)} tok/s")
        }
        appendLine("Статус: ${scrubSecrets(s.statusNote)}")
        if (!s.lastErrorCode.isNullOrBlank()) {
            appendLine("Код ошибки: ${scrubSecrets(s.lastErrorCode)}")
        }
        appendLine()
        appendLine("[Разрешения]")
        appendLine("Оверлей поверх окон: ${yesNo(s.overlayGranted)}")
        appendLine("Микрофон: ${yesNo(s.micGranted)}")
        appendLine("Уведомления: ${yesNo(s.notificationsGranted)}")
        appendLine("Календарь: ${yesNo(s.calendarGranted)}")
        appendLine()
        appendLine("[Агент и интерфейс]")
        appendLine("Инструменты агента: ${s.agentToolCount}")
        appendLine("Последний статус агента: ${scrubSecrets(s.lastAgentStatus.ifBlank { "—" })}")
        appendLine("Активный скин маскота: ${s.activeSkinId}")
    }.trimEnd()

    private fun yesNo(v: Boolean): String = if (v) "да" else "нет"
}
