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
    private val KEY_CUSTOM_SECONDARY = longPreferencesKey("edge_custom_secondary_hex")
    private val KEY_CUSTOM_TERTIARY = longPreferencesKey("edge_custom_tertiary_hex")
    private val KEY_CORNER_RADIUS_DP = floatPreferencesKey("edge_corner_radius_dp")
    private val KEY_DIRECTION = stringPreferencesKey("edge_direction")
    private val KEY_VOICE_TRIGGER = booleanPreferencesKey("edge_trigger_voice_listening")
    private val KEY_NOTCH_CURVE = booleanPreferencesKey("edge_notch_curve_enabled")
    private val KEY_CAMERA_HALO = booleanPreferencesKey("edge_camera_halo_sync_enabled")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _settingsFlow = MutableStateFlow(EdgeVisionSettings())
    val settingsFlow: StateFlow<EdgeVisionSettings> = _settingsFlow.asStateFlow()

    @Volatile
    private var initialized = false

    private fun parseDirection(raw: String?): EdgeGlowDirection =
        EdgeGlowDirection.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: EdgeGlowDirection.CLOCKWISE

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
                    thicknessDp = (prefs[KEY_THICKNESS] ?: 3.5f).coerceIn(2f, 10f),
                    speedMultiplier = (prefs[KEY_SPEED] ?: 0.65f).coerceIn(0.2f, 2.5f),
                    glowIntensity = (prefs[KEY_GLOW] ?: 0.85f).coerceIn(0.1f, 1.0f),
                    customPrimaryHex = prefs[KEY_CUSTOM_COLOR],
                    customSecondaryHex = prefs[KEY_CUSTOM_SECONDARY],
                    customTertiaryHex = prefs[KEY_CUSTOM_TERTIARY],
                    cornerRadiusOverrideDp = prefs[KEY_CORNER_RADIUS_DP] ?: -1f,
                    direction = parseDirection(prefs[KEY_DIRECTION]),
                    triggerOnVoiceListening = prefs[KEY_VOICE_TRIGGER] ?: false,
                    notchCurveEnabled = prefs[KEY_NOTCH_CURVE] ?: false,
                    cameraHaloSyncEnabled = prefs[KEY_CAMERA_HALO] ?: false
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
                thicknessDp = (prefs[KEY_THICKNESS] ?: 3.5f).coerceIn(2f, 10f),
                speedMultiplier = (prefs[KEY_SPEED] ?: 0.65f).coerceIn(0.2f, 2.5f),
                glowIntensity = (prefs[KEY_GLOW] ?: 0.85f).coerceIn(0.1f, 1.0f),
                customPrimaryHex = prefs[KEY_CUSTOM_COLOR],
                customSecondaryHex = prefs[KEY_CUSTOM_SECONDARY],
                customTertiaryHex = prefs[KEY_CUSTOM_TERTIARY],
                cornerRadiusOverrideDp = prefs[KEY_CORNER_RADIUS_DP] ?: -1f,
                direction = parseDirection(prefs[KEY_DIRECTION]),
                triggerOnVoiceListening = prefs[KEY_VOICE_TRIGGER] ?: false,
                notchCurveEnabled = prefs[KEY_NOTCH_CURVE] ?: false,
                cameraHaloSyncEnabled = prefs[KEY_CAMERA_HALO] ?: false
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
                prefs[KEY_THICKNESS] = updated.thicknessDp.coerceIn(2f, 10f)
                prefs[KEY_SPEED] = updated.speedMultiplier.coerceIn(0.2f, 2.5f)
                prefs[KEY_GLOW] = updated.glowIntensity.coerceIn(0.1f, 1.0f)
                if (updated.customPrimaryHex != null) {
                    prefs[KEY_CUSTOM_COLOR] = updated.customPrimaryHex
                } else {
                    prefs.remove(KEY_CUSTOM_COLOR)
                }
                if (updated.customSecondaryHex != null) {
                    prefs[KEY_CUSTOM_SECONDARY] = updated.customSecondaryHex
                } else {
                    prefs.remove(KEY_CUSTOM_SECONDARY)
                }
                if (updated.customTertiaryHex != null) {
                    prefs[KEY_CUSTOM_TERTIARY] = updated.customTertiaryHex
                } else {
                    prefs.remove(KEY_CUSTOM_TERTIARY)
                }
                prefs[KEY_CORNER_RADIUS_DP] = updated.cornerRadiusOverrideDp
                prefs[KEY_DIRECTION] = updated.direction.name
                prefs[KEY_VOICE_TRIGGER] = updated.triggerOnVoiceListening
                prefs[KEY_NOTCH_CURVE] = updated.notchCurveEnabled
                prefs[KEY_CAMERA_HALO] = updated.cameraHaloSyncEnabled
            }
        }
    }

    /**
     * All 20 Screen Vision Edge Glow animations are 100% FREE across all plans (FREE / PRO / MAX),
     * so no downgrade or locking is applied.
     */
    fun enforcePlanEntitlement(context: Context, isPaidPlan: Boolean) {
        init(context)
    }

    fun resetToDefault(context: Context) {
        update(context) {
            EdgeVisionSettings(enabled = true)
        }
    }
}
