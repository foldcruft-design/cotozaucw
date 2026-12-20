package com.koto.companion.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.OverlaySettings
import com.koto.companion.domain.model.PrivacySettings
import com.koto.companion.domain.model.VoiceSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

    val overlaySettingsFlow: Flow<OverlaySettings> = context.dataStore.data.map { prefs ->
        OverlaySettings(
            enabled = prefs[KEY_OVERLAY_ENABLED] ?: false,
            scale = prefs[KEY_OVERLAY_SCALE] ?: 0.92f,
            opacity = prefs[KEY_OVERLAY_OPACITY] ?: 1.0f,
            snapToEdge = prefs[KEY_OVERLAY_SNAP] ?: false,
            autonomousWalk = prefs[KEY_OVERLAY_WALK] ?: true,
            sleepWhenIdle = prefs[KEY_OVERLAY_SLEEP] ?: true,
            disableOnFullscreen = prefs[KEY_OVERLAY_DISABLE_FS] ?: true,
            batterySaver = prefs[KEY_OVERLAY_BATTERY_SAVER] ?: false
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
        private val KEY_VOICE_RATE = floatPreferencesKey("voice_rate")
        private val KEY_VOICE_PITCH = floatPreferencesKey("voice_pitch")
        private val KEY_VOICE_NAME = stringPreferencesKey("voice_name")
        private val KEY_TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        private val KEY_MIC_ENABLED = booleanPreferencesKey("mic_enabled")
        private val KEY_SHARE_MEMORY = booleanPreferencesKey("privacy_share_memory")
        private val KEY_SHARE_NOTES = booleanPreferencesKey("privacy_share_notes")
        private val KEY_SHARE_TASKS = booleanPreferencesKey("privacy_share_tasks")
        private val KEY_SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
    }
}
