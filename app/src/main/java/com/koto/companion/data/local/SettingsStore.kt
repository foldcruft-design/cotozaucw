package com.koto.companion.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.koto.companion.data.localai.PerformanceProfile
import com.koto.companion.data.localai.RouterMode
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.CustomSkinRecord
import com.koto.companion.domain.model.LiquidGlassSettings
import com.koto.companion.domain.model.MascotSkinSettings
import com.koto.companion.domain.model.OverlaySettings
import com.koto.companion.domain.model.PrivacySettings
import com.koto.companion.domain.model.VoiceSettings
import com.koto.companion.domain.model.WalkFrequency
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class LocalAiSettings(
    val routerMode: RouterMode = RouterMode.BALANCED,
    val allowCloudFallback: Boolean = false,
    val selectedLocalModelId: String = "",
    val performanceProfile: PerformanceProfile = PerformanceProfile.BALANCED,
    val ctxOverride: Int = 0, // 0 = auto
    val threadsOverride: Int = 0, // 0 = auto
    val kvCacheType: String = "auto", // "auto" | "f16" | "q8_0" | "q4_0"
    val autoUnloadInGameMode: Boolean = true,
    val autoShrinkCtxOnLowRam: Boolean = true,
    val enableThinking: Boolean = false,
    val responseStyle: com.koto.companion.domain.model.ResponseStyle = com.koto.companion.domain.model.ResponseStyle.NORMAL
)

private val Context.dataStore by preferencesDataStore(name = "koto_preferences")

class SettingsStore(private val context: Context) {

    val activeProviderFlow: Flow<AiProviderType> = context.dataStore.data.map { prefs ->
        val raw = prefs[KEY_ACTIVE_PROVIDER] ?: AiProviderType.GEMINI.name
        runCatching { AiProviderType.valueOf(raw) }.getOrDefault(AiProviderType.GEMINI)
    }

    val themeModeFlow: Flow<AppThemeMode> = context.dataStore.data.map { prefs ->
        val raw = prefs[KEY_THEME_MODE] ?: AppThemeMode.SYSTEM.name
        runCatching { AppThemeMode.valueOf(raw) }.getOrDefault(AppThemeMode.SYSTEM)
    }

    val liquidGlassSettingsFlow: Flow<LiquidGlassSettings> = context.dataStore.data.map { prefs ->
        LiquidGlassSettings(
            blurIntensity = prefs[KEY_GLASS_BLUR] ?: LiquidGlassSettings.DEFAULT_BLUR_INTENSITY,
            glassOpacity = prefs[KEY_GLASS_OPACITY] ?: LiquidGlassSettings.DEFAULT_GLASS_OPACITY,
            specularIntensity = prefs[KEY_GLASS_SPECULAR] ?: LiquidGlassSettings.DEFAULT_SPECULAR_INTENSITY,
            refractionStrength = prefs[KEY_GLASS_REFRACTION] ?: LiquidGlassSettings.DEFAULT_REFRACTION_STRENGTH,
            lensThickness = prefs[KEY_GLASS_THICKNESS] ?: LiquidGlassSettings.DEFAULT_LENS_THICKNESS,
            saturation = prefs[KEY_GLASS_SATURATION] ?: LiquidGlassSettings.DEFAULT_SATURATION,
            dispersionStrength = prefs[KEY_GLASS_DISPERSION] ?: LiquidGlassSettings.DEFAULT_DISPERSION_STRENGTH,
            prismRainbowsEnabled = prefs[KEY_GLASS_PRISM_RAINBOWS] ?: true,
            materialPreset = prefs[KEY_GLASS_MATERIAL_PRESET] ?: LiquidGlassSettings.DEFAULT_MATERIAL_PRESET,
            backgroundPreset = prefs[KEY_BG_PRESET] ?: LiquidGlassSettings.DEFAULT_BACKGROUND_PRESET,
            customBackgroundPath = prefs[KEY_BG_CUSTOM_PATH].orEmpty(),
            backgroundDimAlpha = prefs[KEY_BG_DIM_ALPHA] ?: LiquidGlassSettings.DEFAULT_BACKGROUND_DIM,
            animationsEnabled = prefs[KEY_GLASS_ANIMATIONS] ?: true,
            batterySaverEffects = prefs[KEY_GLASS_BATTERY_SAVER] ?: false,
            highContrast = prefs[KEY_GLASS_HIGH_CONTRAST] ?: false,
            reducedTransparency = prefs[KEY_GLASS_REDUCED_TRANSPARENCY] ?: false,
            reducedMotion = prefs[KEY_GLASS_REDUCED_MOTION] ?: false,
            qualityPreference = prefs[KEY_GLASS_QUALITY_PREF] ?: LiquidGlassSettings.DEFAULT_QUALITY_PREF
        ).normalized()
    }

    val favoriteModelIdsFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        val raw = prefs[KEY_FAVORITE_MODELS].orEmpty()
        raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    val mascotSkinSettingsFlow: Flow<MascotSkinSettings> = context.dataStore.data.map { prefs ->
        val favs = prefs[KEY_SKIN_FAVORITES].orEmpty()
            .split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val rawCustom = prefs[KEY_SKIN_CUSTOM_JSON].orEmpty()
        val customRecords: List<CustomSkinRecord> = if (rawCustom.isBlank()) {
            emptyList()
        } else {
            runCatching { skinJson.decodeFromString<List<CustomSkinRecord>>(rawCustom) }
                .getOrDefault(emptyList())
        }
        MascotSkinSettings(
            activeSkinId = prefs[KEY_SKIN_ACTIVE_ID] ?: MascotSkinSettings.DEFAULT_SKIN_ID,
            favoriteSkinIds = favs,
            autoByTimeOfDay = prefs[KEY_SKIN_AUTO_TIME] ?: false,
            animationsDisabled = prefs[KEY_SKIN_ANIM_DISABLED] ?: false,
            previewScale = prefs[KEY_SKIN_PREVIEW_SCALE] ?: 1.0f,
            customSkins = customRecords
        ).normalized()
    }

    val overlaySettingsFlow: Flow<OverlaySettings> = context.dataStore.data.map { prefs ->
        val rawExcluded = prefs[KEY_OVERLAY_EXCLUDED_PKGS].orEmpty()
        val excluded = rawExcluded.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val rawWalkFreq = prefs[KEY_OVERLAY_WALK_FREQ] ?: WalkFrequency.NORMAL.name
        val walkFreq = runCatching { WalkFrequency.valueOf(rawWalkFreq) }.getOrDefault(WalkFrequency.NORMAL)
        OverlaySettings(
            enabled = prefs[KEY_OVERLAY_ENABLED] ?: false,
            scale = prefs[KEY_OVERLAY_SCALE] ?: 0.92f,
            opacity = prefs[KEY_OVERLAY_OPACITY] ?: 1.0f,
            snapToEdge = prefs[KEY_OVERLAY_SNAP] ?: false,
            autonomousWalk = prefs[KEY_OVERLAY_WALK] ?: true,
            sleepWhenIdle = prefs[KEY_OVERLAY_SLEEP] ?: true,
            disableOnFullscreen = prefs[KEY_OVERLAY_DISABLE_FS] ?: true,
            batterySaver = prefs[KEY_OVERLAY_BATTERY_SAVER] ?: false,
            smartGameMode = prefs[KEY_OVERLAY_GAME_MODE] ?: true,
            excludedPackages = excluded,
            homeScreenOnly = prefs[KEY_OVERLAY_HOME_ONLY] ?: false,
            nightModeEnabled = prefs[KEY_OVERLAY_NIGHT_ENABLED] ?: true,
            nightStartHour = prefs[KEY_OVERLAY_NIGHT_START] ?: 23,
            nightEndHour = prefs[KEY_OVERLAY_NIGHT_END] ?: 7,
            sleepOnScreenOff = prefs[KEY_OVERLAY_SLEEP_SCREEN_OFF] ?: true,
            autoBatterySaver = prefs[KEY_OVERLAY_AUTO_BATTERY] ?: true,
            lowBatteryThreshold = prefs[KEY_OVERLAY_BATTERY_THRESH] ?: 20,
            respectDnd = prefs[KEY_OVERLAY_RESPECT_DND] ?: true,
            walkFrequency = walkFreq,
            proactiveHintsEnabled = prefs[KEY_OVERLAY_PROACTIVE] ?: true,
            savedPosX = prefs[KEY_OVERLAY_POS_X] ?: -1,
            savedPosY = prefs[KEY_OVERLAY_POS_Y] ?: -1
        )
    }

    val voiceSettingsFlow: Flow<VoiceSettings> = context.dataStore.data.map { prefs ->
        VoiceSettings(
            speechRate = prefs[KEY_VOICE_RATE] ?: 1.0f,
            speechPitch = prefs[KEY_VOICE_PITCH] ?: 1.0f,
            voiceName = prefs[KEY_VOICE_NAME] ?: "",
            ttsEnabled = prefs[KEY_TTS_ENABLED] ?: true,
            micEnabled = prefs[KEY_MIC_ENABLED] ?: true
        )
    }

    val privacySettingsFlow: Flow<PrivacySettings> = context.dataStore.data.map { prefs ->
        PrivacySettings(
            includeMemoryInPrompts = prefs[KEY_SHARE_MEMORY] ?: false,
            includeNotesInPrompts = prefs[KEY_SHARE_NOTES] ?: false,
            includeTasksInPrompts = prefs[KEY_SHARE_TASKS] ?: false
        )
    }

    val safTreeUriFlow: Flow<String?> = context.dataStore.data.map { it[KEY_SAF_TREE_URI] }

    val onboardingVersionFlow: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_VERSION] ?: 0
    }

    val localAiSettingsFlow: Flow<LocalAiSettings> = context.dataStore.data.map { prefs ->
        val rawRouter = prefs[KEY_ROUTER_MODE] ?: RouterMode.BALANCED.name
        val rawProfile = prefs[KEY_PERF_PROFILE] ?: PerformanceProfile.BALANCED.name
        val rawStyle = prefs[KEY_RESPONSE_STYLE] ?: com.koto.companion.domain.model.ResponseStyle.NORMAL.name
        LocalAiSettings(
            routerMode = runCatching { RouterMode.valueOf(rawRouter) }.getOrDefault(RouterMode.BALANCED),
            allowCloudFallback = prefs[KEY_ALLOW_CLOUD_FALLBACK] ?: false,
            selectedLocalModelId = prefs[KEY_SELECTED_LOCAL_MODEL].orEmpty(),
            performanceProfile = runCatching { PerformanceProfile.valueOf(rawProfile) }.getOrDefault(PerformanceProfile.BALANCED),
            ctxOverride = prefs[KEY_LOCAL_CTX_OVERRIDE] ?: 0,
            threadsOverride = prefs[KEY_LOCAL_THREADS_OVERRIDE] ?: 0,
            kvCacheType = prefs[KEY_LOCAL_KV_CACHE] ?: "auto",
            autoUnloadInGameMode = prefs[KEY_AUTO_UNLOAD_GAME] ?: true,
            autoShrinkCtxOnLowRam = prefs[KEY_AUTO_SHRINK_CTX] ?: true,
            enableThinking = prefs[KEY_ENABLE_THINKING] ?: false,
            responseStyle = runCatching { com.koto.companion.domain.model.ResponseStyle.valueOf(rawStyle) }
                .getOrDefault(com.koto.companion.domain.model.ResponseStyle.NORMAL)
        )
    }

    fun observeProviderBaseUrl(type: AiProviderType): Flow<String> = context.dataStore.data.map {
        it[stringPreferencesKey("base_url_${type.name}")] ?: type.defaultBaseUrl
    }

    fun observeProviderModel(type: AiProviderType): Flow<String> = context.dataStore.data.map {
        it[stringPreferencesKey("model_${type.name}")] ?: type.defaultModelHint
    }

    fun observeGenerationParams(type: AiProviderType): Flow<GenerationParams> = context.dataStore.data.map { prefs ->
        GenerationParams(
            temperature = prefs[floatPreferencesKey("temp_${type.name}")] ?: 0.7f,
            maxTokens = prefs[intPreferencesKey("max_tokens_${type.name}")] ?: 1024,
            topP = prefs[floatPreferencesKey("top_p_${type.name}")] ?: 0.95f
        )
    }

    suspend fun setActiveProvider(type: AiProviderType) {
        context.dataStore.edit { it[KEY_ACTIVE_PROVIDER] = type.name }
    }

    suspend fun setProviderConfig(
        type: AiProviderType,
        baseUrl: String,
        model: String,
        params: GenerationParams
    ) {
        context.dataStore.edit { prefs ->
            prefs[stringPreferencesKey("base_url_${type.name}")] = baseUrl.trim()
            prefs[stringPreferencesKey("model_${type.name}")] = model.trim()
            prefs[floatPreferencesKey("temp_${type.name}")] = params.temperature.coerceIn(0f, 2f)
            prefs[intPreferencesKey("max_tokens_${type.name}")] = params.maxTokens.coerceIn(64, 16384)
            prefs[floatPreferencesKey("top_p_${type.name}")] = params.topP.coerceIn(0.1f, 1f)
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun saveLiquidGlassSettings(settings: LiquidGlassSettings) {
        val n = settings.normalized()
        context.dataStore.edit { prefs ->
            prefs[KEY_GLASS_BLUR] = n.blurIntensity
            prefs[KEY_GLASS_OPACITY] = n.glassOpacity
            prefs[KEY_GLASS_SPECULAR] = n.specularIntensity
            prefs[KEY_GLASS_REFRACTION] = n.refractionStrength
            prefs[KEY_GLASS_THICKNESS] = n.lensThickness
            prefs[KEY_GLASS_SATURATION] = n.saturation
            prefs[KEY_GLASS_DISPERSION] = n.dispersionStrength
            prefs[KEY_GLASS_PRISM_RAINBOWS] = n.prismRainbowsEnabled
            prefs[KEY_GLASS_MATERIAL_PRESET] = n.materialPreset
            prefs[KEY_BG_PRESET] = n.backgroundPreset
            prefs[KEY_BG_CUSTOM_PATH] = n.customBackgroundPath
            prefs[KEY_BG_DIM_ALPHA] = n.backgroundDimAlpha
            prefs[KEY_GLASS_ANIMATIONS] = n.animationsEnabled
            prefs[KEY_GLASS_BATTERY_SAVER] = n.batterySaverEffects
            prefs[KEY_GLASS_HIGH_CONTRAST] = n.highContrast
            prefs[KEY_GLASS_REDUCED_TRANSPARENCY] = n.reducedTransparency
            prefs[KEY_GLASS_REDUCED_MOTION] = n.reducedMotion
            prefs[KEY_GLASS_QUALITY_PREF] = n.qualityPreference
        }
    }

    suspend fun toggleFavoriteModel(modelId: String) {
        val id = modelId.trim()
        if (id.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_FAVORITE_MODELS].orEmpty()
                .split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
            if (!current.add(id)) current.remove(id)
            prefs[KEY_FAVORITE_MODELS] = current.sorted().joinToString(",")
        }
    }

    suspend fun saveMascotSkinSettings(settings: MascotSkinSettings) {
        val n = settings.normalized()
        context.dataStore.edit { prefs ->
            prefs[KEY_SKIN_ACTIVE_ID] = n.activeSkinId
            prefs[KEY_SKIN_FAVORITES] = n.favoriteSkinIds.sorted().joinToString(",")
            prefs[KEY_SKIN_AUTO_TIME] = n.autoByTimeOfDay
            prefs[KEY_SKIN_ANIM_DISABLED] = n.animationsDisabled
            prefs[KEY_SKIN_PREVIEW_SCALE] = n.previewScale
            prefs[KEY_SKIN_CUSTOM_JSON] = runCatching { skinJson.encodeToString(n.customSkins) }.getOrDefault("[]")
        }
    }

    suspend fun saveOverlaySettings(settings: OverlaySettings) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_ENABLED] = settings.enabled
            prefs[KEY_OVERLAY_SCALE] = settings.scale
            prefs[KEY_OVERLAY_OPACITY] = settings.opacity
            prefs[KEY_OVERLAY_SNAP] = settings.snapToEdge
            prefs[KEY_OVERLAY_WALK] = settings.autonomousWalk
            prefs[KEY_OVERLAY_SLEEP] = settings.sleepWhenIdle
            prefs[KEY_OVERLAY_DISABLE_FS] = settings.disableOnFullscreen
            prefs[KEY_OVERLAY_BATTERY_SAVER] = settings.batterySaver
            prefs[KEY_OVERLAY_GAME_MODE] = settings.smartGameMode
            prefs[KEY_OVERLAY_EXCLUDED_PKGS] = settings.excludedPackages.sorted().joinToString(",")
            prefs[KEY_OVERLAY_HOME_ONLY] = settings.homeScreenOnly
            prefs[KEY_OVERLAY_NIGHT_ENABLED] = settings.nightModeEnabled
            prefs[KEY_OVERLAY_NIGHT_START] = settings.nightStartHour.coerceIn(0, 23)
            prefs[KEY_OVERLAY_NIGHT_END] = settings.nightEndHour.coerceIn(0, 23)
            prefs[KEY_OVERLAY_SLEEP_SCREEN_OFF] = settings.sleepOnScreenOff
            prefs[KEY_OVERLAY_AUTO_BATTERY] = settings.autoBatterySaver
            prefs[KEY_OVERLAY_BATTERY_THRESH] = settings.lowBatteryThreshold.coerceIn(5, 50)
            prefs[KEY_OVERLAY_RESPECT_DND] = settings.respectDnd
            prefs[KEY_OVERLAY_WALK_FREQ] = settings.walkFrequency.name
            prefs[KEY_OVERLAY_PROACTIVE] = settings.proactiveHintsEnabled
            if (settings.savedPosX >= 0) prefs[KEY_OVERLAY_POS_X] = settings.savedPosX
            if (settings.savedPosY >= 0) prefs[KEY_OVERLAY_POS_Y] = settings.savedPosY
        }
    }

    suspend fun saveMascotPosition(x: Int, y: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_POS_X] = x.coerceAtLeast(0)
            prefs[KEY_OVERLAY_POS_Y] = y.coerceAtLeast(0)
        }
    }

    suspend fun saveVoiceSettings(settings: VoiceSettings) {
        context.dataStore.edit { prefs ->
            prefs[KEY_VOICE_RATE] = settings.speechRate
            prefs[KEY_VOICE_PITCH] = settings.speechPitch
            prefs[KEY_VOICE_NAME] = settings.voiceName
            prefs[KEY_TTS_ENABLED] = settings.ttsEnabled
            prefs[KEY_MIC_ENABLED] = settings.micEnabled
        }
    }

    suspend fun savePrivacySettings(settings: PrivacySettings) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SHARE_MEMORY] = settings.includeMemoryInPrompts
            prefs[KEY_SHARE_NOTES] = settings.includeNotesInPrompts
            prefs[KEY_SHARE_TASKS] = settings.includeTasksInPrompts
        }
    }

    suspend fun saveSafTreeUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri == null) prefs.remove(KEY_SAF_TREE_URI)
            else prefs[KEY_SAF_TREE_URI] = uri
        }
    }

    suspend fun setOnboardingCompletedVersion(version: Int = CURRENT_ONBOARDING_VERSION) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_VERSION] = version
        }
    }

    suspend fun saveLocalAiSettings(settings: LocalAiSettings) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ROUTER_MODE] = settings.routerMode.name
            prefs[KEY_ALLOW_CLOUD_FALLBACK] = settings.allowCloudFallback
            prefs[KEY_SELECTED_LOCAL_MODEL] = settings.selectedLocalModelId
            prefs[KEY_PERF_PROFILE] = settings.performanceProfile.name
            prefs[KEY_LOCAL_CTX_OVERRIDE] = settings.ctxOverride
            prefs[KEY_LOCAL_THREADS_OVERRIDE] = settings.threadsOverride
            prefs[KEY_LOCAL_KV_CACHE] = settings.kvCacheType
            prefs[KEY_AUTO_UNLOAD_GAME] = settings.autoUnloadInGameMode
            prefs[KEY_AUTO_SHRINK_CTX] = settings.autoShrinkCtxOnLowRam
            prefs[KEY_ENABLE_THINKING] = settings.enableThinking
            prefs[KEY_RESPONSE_STYLE] = settings.responseStyle.name
        }
    }

    companion object {
        private val KEY_ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        private val KEY_OVERLAY_SCALE = floatPreferencesKey("overlay_scale")
        private val KEY_OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        private val KEY_OVERLAY_SNAP = booleanPreferencesKey("overlay_snap")
        private val KEY_OVERLAY_WALK = booleanPreferencesKey("overlay_walk")
        private val KEY_OVERLAY_SLEEP = booleanPreferencesKey("overlay_sleep")
        private val KEY_OVERLAY_DISABLE_FS = booleanPreferencesKey("overlay_disable_fs")
        private val KEY_OVERLAY_BATTERY_SAVER = booleanPreferencesKey("overlay_battery_saver")
        private val KEY_OVERLAY_GAME_MODE = booleanPreferencesKey("overlay_game_mode")
        private val KEY_OVERLAY_EXCLUDED_PKGS = stringPreferencesKey("overlay_excluded_pkgs")
        private val KEY_OVERLAY_HOME_ONLY = booleanPreferencesKey("overlay_home_only")
        private val KEY_OVERLAY_NIGHT_ENABLED = booleanPreferencesKey("overlay_night_enabled")
        private val KEY_OVERLAY_NIGHT_START = intPreferencesKey("overlay_night_start")
        private val KEY_OVERLAY_NIGHT_END = intPreferencesKey("overlay_night_end")
        private val KEY_OVERLAY_SLEEP_SCREEN_OFF = booleanPreferencesKey("overlay_sleep_screen_off")
        private val KEY_OVERLAY_AUTO_BATTERY = booleanPreferencesKey("overlay_auto_battery")
        private val KEY_OVERLAY_BATTERY_THRESH = intPreferencesKey("overlay_battery_thresh")
        private val KEY_OVERLAY_RESPECT_DND = booleanPreferencesKey("overlay_respect_dnd")
        private val KEY_OVERLAY_WALK_FREQ = stringPreferencesKey("overlay_walk_freq")
        private val KEY_OVERLAY_PROACTIVE = booleanPreferencesKey("overlay_proactive")
        private val KEY_OVERLAY_POS_X = intPreferencesKey("overlay_pos_x")
        private val KEY_OVERLAY_POS_Y = intPreferencesKey("overlay_pos_y")
        private val KEY_VOICE_RATE = floatPreferencesKey("voice_rate")
        private val KEY_VOICE_PITCH = floatPreferencesKey("voice_pitch")
        private val KEY_VOICE_NAME = stringPreferencesKey("voice_name")
        private val KEY_TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        private val KEY_MIC_ENABLED = booleanPreferencesKey("mic_enabled")
        private val KEY_SHARE_MEMORY = booleanPreferencesKey("privacy_share_memory")
        private val KEY_SHARE_NOTES = booleanPreferencesKey("privacy_share_notes")
        private val KEY_SHARE_TASKS = booleanPreferencesKey("privacy_share_tasks")
        private val KEY_SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        private val KEY_ROUTER_MODE = stringPreferencesKey("local_router_mode")
        private val KEY_ALLOW_CLOUD_FALLBACK = booleanPreferencesKey("local_allow_cloud")
        private val KEY_SELECTED_LOCAL_MODEL = stringPreferencesKey("local_selected_model")
        private val KEY_PERF_PROFILE = stringPreferencesKey("local_perf_profile")
        private val KEY_LOCAL_CTX_OVERRIDE = intPreferencesKey("local_ctx_override")
        private val KEY_LOCAL_THREADS_OVERRIDE = intPreferencesKey("local_threads_override")
        private val KEY_LOCAL_KV_CACHE = stringPreferencesKey("local_kv_cache")
        private val KEY_AUTO_UNLOAD_GAME = booleanPreferencesKey("local_auto_unload_game")
        private val KEY_AUTO_SHRINK_CTX = booleanPreferencesKey("local_auto_shrink_ctx")
        private val KEY_ENABLE_THINKING = booleanPreferencesKey("local_enable_thinking")
        private val KEY_RESPONSE_STYLE = stringPreferencesKey("local_response_style")
        private val KEY_GLASS_BLUR = floatPreferencesKey("glass_blur")
        private val KEY_GLASS_OPACITY = floatPreferencesKey("glass_opacity")
        private val KEY_GLASS_SPECULAR = floatPreferencesKey("glass_specular")
        private val KEY_GLASS_REFRACTION = floatPreferencesKey("glass_refraction")
        private val KEY_GLASS_THICKNESS = floatPreferencesKey("glass_thickness")
        private val KEY_GLASS_SATURATION = floatPreferencesKey("glass_saturation")
        private val KEY_GLASS_DISPERSION = floatPreferencesKey("glass_dispersion")
        private val KEY_GLASS_PRISM_RAINBOWS = booleanPreferencesKey("glass_prism_rainbows")
        private val KEY_GLASS_MATERIAL_PRESET = stringPreferencesKey("glass_material_preset")
        private val KEY_BG_PRESET = stringPreferencesKey("bg_preset")
        private val KEY_BG_CUSTOM_PATH = stringPreferencesKey("bg_custom_path")
        private val KEY_BG_DIM_ALPHA = floatPreferencesKey("bg_dim_alpha")
        private val KEY_GLASS_ANIMATIONS = booleanPreferencesKey("glass_animations")
        private val KEY_GLASS_BATTERY_SAVER = booleanPreferencesKey("glass_battery_saver")
        private val KEY_GLASS_HIGH_CONTRAST = booleanPreferencesKey("glass_high_contrast")
        private val KEY_GLASS_REDUCED_TRANSPARENCY = booleanPreferencesKey("glass_reduced_transparency")
        private val KEY_GLASS_REDUCED_MOTION = booleanPreferencesKey("glass_reduced_motion")
        private val KEY_GLASS_QUALITY_PREF = stringPreferencesKey("glass_quality_pref")
        private val KEY_FAVORITE_MODELS = stringPreferencesKey("favorite_model_ids")
        private val KEY_SKIN_ACTIVE_ID = stringPreferencesKey("skin_active_id")
        private val KEY_SKIN_FAVORITES = stringPreferencesKey("skin_favorites")
        private val KEY_SKIN_AUTO_TIME = booleanPreferencesKey("skin_auto_time")
        private val KEY_SKIN_ANIM_DISABLED = booleanPreferencesKey("skin_anim_disabled")
        private val KEY_SKIN_PREVIEW_SCALE = floatPreferencesKey("skin_preview_scale")
        private val KEY_SKIN_CUSTOM_JSON = stringPreferencesKey("skin_custom_json")
        private val KEY_ONBOARDING_VERSION = intPreferencesKey("onboarding_completed_version")
        const val CURRENT_ONBOARDING_VERSION = 2
        private val skinJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
