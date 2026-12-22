package com.koto.companion.domain.model

import kotlinx.serialization.Serializable

/**
 * Categories for filtering Koto mascot skins in the gallery.
 */
enum class SkinCategory(val label: String) {
    ALL("Все"),
    FAVORITES("Избранные"),
    CLASSIC("Классика"),
    STYLE("Стиль"),
    FANTASY("Фэнтези"),
    CUSTOM("Свои")
}

/**
 * Unique visual atmosphere assigned to each skin card and fullscreen preview backdrop.
 */
enum class SkinAtmosphere {
    SILVER_MINIMAL,
    GRAPHITE_EXEC,
    DARK_CODE,
    VELVET_SILVER,
    CYBER_NEON,
    ICY_SNOW,
    OBSIDIAN_SHIMMER,
    WARM_COZY,
    ROYAL_GOLD,
    VINTAGE_DETECTIVE,
    CUSTOM_GLASS
}

/**
 * Serializable record for user-imported offline PNG, WebP, or ZIP sprite-pack skins.
 */
@Serializable
data class CustomSkinRecord(
    val id: String,
    val name: String,
    val subtitle: String = "Пользовательский скин",
    val dirName: String,
    val supportedPoseNames: List<String> = listOf(MascotPose.FRONT.name),
    val importedAtMs: Long = 0L
) {
    val supportedPoses: List<MascotPose>
        get() = supportedPoseNames
            .mapNotNull { raw -> runCatching { MascotPose.valueOf(raw) }.getOrNull() }
            .ifEmpty { listOf(MascotPose.FRONT) }
}

/**
 * Full metadata for a built-in or custom mascot skin.
 */
data class MascotSkinSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val description: String,
    val category: SkinCategory,
    val atmosphere: SkinAtmosphere,
    val accentArgb: Long,
    val bgTopArgb: Long,
    val bgBottomArgb: Long,
    val glowArgb: Long,
    val isBuiltIn: Boolean = true,
    val isMultiAngle: Boolean = false,
    val supportedPoses: List<MascotPose> = listOf(MascotPose.FRONT),
    val customDirName: String? = null
)

/**
 * Persisted skin preferences stored in DataStore across restarts.
 */
@Serializable
data class MascotSkinSettings(
    val activeSkinId: String = DEFAULT_SKIN_ID,
    val favoriteSkinIds: Set<String> = emptySet(),
    val autoByTimeOfDay: Boolean = false,
    val animationsDisabled: Boolean = false,
    val previewScale: Float = 1.0f,
    val customSkins: List<CustomSkinRecord> = emptyList()
) {
    fun normalized(): MascotSkinSettings = copy(
        activeSkinId = activeSkinId.trim().lowercase().ifEmpty { DEFAULT_SKIN_ID },
        favoriteSkinIds = favoriteSkinIds.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet(),
        previewScale = previewScale.coerceIn(MIN_PREVIEW_SCALE, MAX_PREVIEW_SCALE),
        customSkins = customSkins
            .filter { it.id.isNotBlank() && it.dirName.isNotBlank() && MascotSkinRules.isSafeDirName(it.dirName) }
            .distinctBy { it.id }
    )

    companion object {
        const val DEFAULT_SKIN_ID = "classic"
        const val MIN_PREVIEW_SCALE = 0.72f
        const val MAX_PREVIEW_SCALE = 1.28f
    }
}

/**
 * Pure-JVM helpers for automatic skin scheduling and safe custom archive import validation.
 */
object MascotSkinRules {
    val builtInIds: Set<String> = setOf(
        "classic", "business", "developer", "gentleman", "cyber",
        "snow", "dark", "cozy", "royal", "detective"
    )

    fun resolveEffectiveSkinId(settings: MascotSkinSettings, hourOfDay: Int): String {
        val normalized = settings.normalized()
        if (normalized.autoByTimeOfDay) {
            return resolveAutoSkinForHour(hourOfDay)
        }
        val exists = normalized.activeSkinId in builtInIds ||
            normalized.customSkins.any { it.id == normalized.activeSkinId }
        return if (exists) normalized.activeSkinId else MascotSkinSettings.DEFAULT_SKIN_ID
    }

    /**
     * Maps local hour (0..23) to a matching atmospheric Koto skin.
     */
    fun resolveAutoSkinForHour(hourOfDay: Int): String {
        val h = ((hourOfDay % 24) + 24) % 24
        return when (h) {
            in 6..10 -> "snow"      // Fresh crisp morning
            in 11..16 -> "business" // Focused daytime
            in 17..20 -> "cozy"     // Warm evening
            in 21..22 -> "cyber"    // Late neon evening
            else -> "dark"          // Quiet night
        }
    }

    fun isSafeDirName(dirName: String): Boolean {
        if (dirName.isBlank() || dirName.length > 80) return false
        if (dirName.contains('/') || dirName.contains('\\') || dirName.contains("..")) return false
        return dirName.all { it.isLetterOrDigit() || it == '_' || it == '-' }
    }

    /**
     * Validates a ZIP entry path against Zip Slip traversal and absolute paths.
     */
    fun isSafeZipEntryName(entryName: String): Boolean {
        val trimmed = entryName.trim()
        if (trimmed.isEmpty() || trimmed.length > 200) return false
        if (trimmed.startsWith("/") || trimmed.startsWith("\\")) return false
        if (trimmed.contains('\u0000')) return false
        // Reject Windows drive prefixes like C:\
        if (trimmed.length >= 2 && trimmed[1] == ':') return false
        val normalized = trimmed.replace('\\', '/')
        val segments = normalized.split('/')
        if (segments.any { it == ".." || it == "." }) return false
        return true
    }

    /**
     * Maps common sprite pack filenames inside a ZIP archive to a MascotPose.
     */
    fun classifyPoseFromFilename(fileName: String): MascotPose? {
        val base = fileName.replace('\\', '/').substringAfterLast('/').substringBeforeLast('.').lowercase()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext != "png" && ext != "webp") return null
        return when {
            base.contains("back_three_quarter") || base.contains("back_tq") -> MascotPose.BACK_THREE_QUARTER
            base.contains("three_quarter_left") || base.contains("tq_left") || base.contains("3q_left") -> MascotPose.THREE_QUARTER_LEFT
            base.contains("three_quarter") || base.contains("tq_right") || base.contains("3q_right") || base.contains("3q") -> MascotPose.THREE_QUARTER_RIGHT
            base.contains("side_left") || base.contains("left_side") || base == "left" -> MascotPose.SIDE_LEFT
            base.contains("side_right") || base.contains("right_side") || base == "right" || base.contains("side") -> MascotPose.SIDE_RIGHT
            base.contains("back") -> MascotPose.BACK
            base.contains("front") || base.contains("idle") || base.contains("main") || base.contains("koto") -> MascotPose.FRONT
            else -> null
        }
    }
}
