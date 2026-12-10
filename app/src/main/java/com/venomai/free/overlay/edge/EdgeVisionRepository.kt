package com.venomai.free.overlay.edge

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.edgeVisionDataStore by preferencesDataStore(name = "venom_edge_vision_prefs")

object EdgeVisionRepository {

    private val KEY_ENABLED = booleanPreferencesKey("edge_enabled")
    private val KEY_ACTIVE_STYLE = stringPreferencesKey("edge_active_style_id")
    private val KEY_SAVED_PREMIUM = stringPreferencesKey("edge_saved_premium_id")
    private val KEY_THICKNESS = floatPreferencesKey("edge_thickness_dp")
    private val KEY_SPEED = floatPreferencesKey("edge_speed")
    private val KEY_GLOW = floatPreferencesKey("edge_glow")
    private val KEY_CUSTOM_COLOR = longPreferencesKey("edge_custom_primary_hex")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _settingsFlow = MutableStateFlow(EdgeVisionSettings())
    val settingsFlow: StateFlow<EdgeVisionSettings> = _settingsFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val appCtx = context.applicationContext
        scope.launch {
            appCtx.edgeVisionDataStore.data.map { prefs ->
                EdgeVisionSettings(
                    enabled = prefs[KEY_ENABLED] ?: true,
                    activeStyleId = prefs[KEY_ACTIVE_STYLE] ?: EdgeStyleRegistry.DEFAULT_STYLE_ID,
                    savedPremiumStyleId = prefs[KEY_SAVED_PREMIUM],
                    thicknessDp = (prefs[KEY_THICKNESS] ?: 3.5f).coerceIn(2f, 8f),
                    speedMultiplier = (prefs[KEY_SPEED] ?: 1.0f).coerceIn(0.4f, 2.5f),
                    glowIntensity = (prefs[KEY_GLOW] ?: 0.85f).coerceIn(0.1f, 1.0f),
                    customPrimaryHex = prefs[KEY_CUSTOM_COLOR]
                )
            }.collect { loaded ->
                _settingsFlow.value = loaded
            }
        }
    }

    suspend fun getSnapshot(context: Context): EdgeVisionSettings {
        init(context)
        return context.applicationContext.edgeVisionDataStore.data.first().let { prefs ->
            EdgeVisionSettings(
                enabled = prefs[KEY_ENABLED] ?: true,
                activeStyleId = prefs[KEY_ACTIVE_STYLE] ?: EdgeStyleRegistry.DEFAULT_STYLE_ID,
                savedPremiumStyleId = prefs[KEY_SAVED_PREMIUM],
                thicknessDp = (prefs[KEY_THICKNESS] ?: 3.5f).coerceIn(2f, 8f),
                speedMultiplier = (prefs[KEY_SPEED] ?: 1.0f).coerceIn(0.4f, 2.5f),
                glowIntensity = (prefs[KEY_GLOW] ?: 0.85f).coerceIn(0.1f, 1.0f),
                customPrimaryHex = prefs[KEY_CUSTOM_COLOR]
            )
        }
    }

    fun update(context: Context, transform: (EdgeVisionSettings) -> EdgeVisionSettings) {
        init(context)
        val appCtx = context.applicationContext
        val updated = transform(_settingsFlow.value)
        _settingsFlow.value = updated
        scope.launch {
            appCtx.edgeVisionDataStore.edit { prefs ->
                prefs[KEY_ENABLED] = updated.enabled
                prefs[KEY_ACTIVE_STYLE] = updated.activeStyleId
                if (updated.savedPremiumStyleId != null) {
                    prefs[KEY_SAVED_PREMIUM] = updated.savedPremiumStyleId
                } else {
                    prefs.remove(KEY_SAVED_PREMIUM)
                }
                prefs[KEY_THICKNESS] = updated.thicknessDp.coerceIn(2f, 8f)
                prefs[KEY_SPEED] = updated.speedMultiplier.coerceIn(0.4f, 2.5f)
                prefs[KEY_GLOW] = updated.glowIntensity.coerceIn(0.1f, 1.0f)
                if (updated.customPrimaryHex != null) {
                    prefs[KEY_CUSTOM_COLOR] = updated.customPrimaryHex
                } else {
                    prefs.remove(KEY_CUSTOM_COLOR)
                }
            }
        }
    }

    fun enforcePlanEntitlement(context: Context, isPaidPlan: Boolean) {
        init(context)
        val current = _settingsFlow.value
        val active = EdgeStyleRegistry.getOrDefault(current.activeStyleId)
        if (!isPaidPlan && active.isPremium) {
            update(context) {
                it.copy(
                    savedPremiumStyleId = active.id,
                    activeStyleId = EdgeStyleRegistry.DEFAULT_STYLE_ID
                )
            }
        } else if (isPaidPlan && current.activeStyleId == EdgeStyleRegistry.DEFAULT_STYLE_ID && current.savedPremiumStyleId != null) {
            val restore = EdgeStyleRegistry.getOrDefault(current.savedPremiumStyleId)
            if (restore.isPremium) {
                update(context) { it.copy(activeStyleId = restore.id) }
            }
        }
    }

    fun resetToDefault(context: Context) {
        update(context) {
            EdgeVisionSettings(enabled = true)
        }
    }
}
