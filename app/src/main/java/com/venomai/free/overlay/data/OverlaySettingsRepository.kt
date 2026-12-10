package com.venomai.free.overlay.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.voiceOverlayDataStore by preferencesDataStore(name = "venom_voice_overlay_prefs")

object OverlaySettingsRepository {

    private val KEY_ACTIVE_STYLE_ID = stringPreferencesKey("active_style_id")
    private val KEY_SAVED_PREMIUM_ID = stringPreferencesKey("saved_premium_style_id")
    private val KEY_PER_STYLE_CONFIGS_JSON = stringPreferencesKey("per_style_configs_json")
    private val KEY_CONTINUOUS_VOICE_MODE = booleanPreferencesKey("continuous_voice_mode")
    private val KEY_SHOW_ON_LOCK_SCREEN = booleanPreferencesKey("show_on_lock_screen")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _settingsFlow = MutableStateFlow(OverlaySettings())
    val settingsFlow: StateFlow<OverlaySettings> = _settingsFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val appCtx = context.applicationContext
        scope.launch {
            appCtx.voiceOverlayDataStore.data.map { prefs ->
                val configsMap: Map<String, StyleCustomization> = prefs[KEY_PER_STYLE_CONFIGS_JSON]
                    ?.takeIf { it.isNotBlank() }
                    ?.let { raw ->
                        runCatching { json.decodeFromString<Map<String, StyleCustomization>>(raw) }
                            .getOrNull()
                    } ?: emptyMap()
                OverlaySettings(
                    activeStyleId = prefs[KEY_ACTIVE_STYLE_ID] ?: OverlayStyleRegistry.DEFAULT_STYLE_ID,
                    savedPremiumStyleId = prefs[KEY_SAVED_PREMIUM_ID],
                    perStyleConfigs = configsMap,
                    continuousVoiceMode = prefs[KEY_CONTINUOUS_VOICE_MODE] ?: true,
                    showOnLockScreen = prefs[KEY_SHOW_ON_LOCK_SCREEN] ?: false
                )
            }.collect { loaded ->
                _settingsFlow.value = loaded
            }
        }
    }

    fun update(context: Context, transform: (OverlaySettings) -> OverlaySettings) {
        init(context)
        val appCtx = context.applicationContext
        val updated = transform(_settingsFlow.value)
        _settingsFlow.value = updated
        scope.launch {
            appCtx.voiceOverlayDataStore.edit { prefs ->
                prefs[KEY_ACTIVE_STYLE_ID] = updated.activeStyleId
                if (updated.savedPremiumStyleId != null) {
                    prefs[KEY_SAVED_PREMIUM_ID] = updated.savedPremiumStyleId
                } else {
                    prefs.remove(KEY_SAVED_PREMIUM_ID)
                }
                prefs[KEY_PER_STYLE_CONFIGS_JSON] = json.encodeToString(updated.perStyleConfigs)
                prefs[KEY_CONTINUOUS_VOICE_MODE] = updated.continuousVoiceMode
                prefs[KEY_SHOW_ON_LOCK_SCREEN] = updated.showOnLockScreen
            }
        }
    }

    fun activeStyleConfig(): StyleCustomization {
        val settings = _settingsFlow.value
        val style = OverlayStyleRegistry.getOrDefault(settings.activeStyleId)
        return settings.configFor(style.id, style.defaultConfig)
    }

    fun setActiveStyle(context: Context, styleId: String, isPaidPlan: Boolean): Boolean {
        val style = OverlayStyleRegistry.findByIdOrName(styleId) ?: return false
        if (style.isPremium && !isPaidPlan) return false
        update(context) { cur ->
            cur.copy(
                activeStyleId = style.id,
                savedPremiumStyleId = if (style.isPremium) style.id else cur.savedPremiumStyleId
            )
        }
        return true
    }

    fun updateActiveStyleConfig(
        context: Context,
        transform: (StyleCustomization) -> StyleCustomization
    ) {
        val settings = _settingsFlow.value
        val style = OverlayStyleRegistry.getOrDefault(settings.activeStyleId)
        val currentCfg = settings.configFor(style.id, style.defaultConfig)
        val nextCfg = transform(currentCfg)
        update(context) { cur ->
            cur.copy(perStyleConfigs = cur.perStyleConfigs + (style.id to nextCfg))
        }
    }

    fun resetActiveStyleToDefault(context: Context) {
        val settings = _settingsFlow.value
        val style = OverlayStyleRegistry.getOrDefault(settings.activeStyleId)
        update(context) { cur ->
            cur.copy(perStyleConfigs = cur.perStyleConfigs - style.id)
        }
    }

    fun resetAllToDefault(context: Context) {
        update(context) { cur ->
            cur.copy(
                activeStyleId = OverlayStyleRegistry.DEFAULT_STYLE_ID,
                perStyleConfigs = emptyMap()
            )
        }
    }

    fun enforcePlanEntitlement(context: Context, isPaidPlan: Boolean) {
        init(context)
        val cur = _settingsFlow.value
        val active = OverlayStyleRegistry.getOrDefault(cur.activeStyleId)
        if (!isPaidPlan && active.isPremium) {
            update(context) {
                it.copy(
                    savedPremiumStyleId = active.id,
                    activeStyleId = OverlayStyleRegistry.DEFAULT_STYLE_ID
                )
            }
        } else if (isPaidPlan && cur.activeStyleId == OverlayStyleRegistry.DEFAULT_STYLE_ID && cur.savedPremiumStyleId != null) {
            val saved = OverlayStyleRegistry.getOrDefault(cur.savedPremiumStyleId)
            if (saved.isPremium) {
                update(context) { it.copy(activeStyleId = saved.id) }
            }
        }
    }
}
