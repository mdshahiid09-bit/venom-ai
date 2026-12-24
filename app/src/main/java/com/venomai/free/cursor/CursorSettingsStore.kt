package com.venomai.free.cursor

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local offline SharedPreferences persistence for Live Visual AI Cursor settings.
 * Zero Firebase RTDB dependency or contract drift.
 */
object CursorSettingsStore {

    private const val PREFS_NAME = "venom_live_cursor_prefs_v1"
    private const val KEY_MASTER = "master_enabled"
    private const val KEY_IDLE_VISIBILITY = "idle_visibility"
    private const val KEY_SPEED = "speed_preset"
    private const val KEY_TRAIL = "motion_trail_enabled"
    private const val KEY_RIPPLE = "tap_ripple_enabled"
    private const val KEY_PILL = "status_pill_enabled_v3"
    private const val KEY_PURE_ARROW = "pure_arrow_only_v3"
    private const val KEY_SHOW_POPUP = "show_mission_popup_v3"
    private const val KEY_TOUCH_PAUSE = "manual_touch_auto_pause"

    private val _settingsFlow = MutableStateFlow(CursorSettings())
    val settingsFlow: StateFlow<CursorSettings> = _settingsFlow.asStateFlow()

    @Volatile
    private var prefsRef: SharedPreferences? = null

    @Synchronized
    fun init(context: Context): CursorSettings {
        val prefs = prefsRef ?: context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .also { prefsRef = it }
        val loaded = CursorSettings(
            masterEnabled = prefs.getBoolean(KEY_MASTER, false),
            idleVisibility = CursorIdleVisibility.fromId(prefs.getString(KEY_IDLE_VISIBILITY, null)),
            speedPreset = CursorSpeedPreset.fromId(prefs.getString(KEY_SPEED, null)),
            motionTrailEnabled = prefs.getBoolean(KEY_TRAIL, true),
            tapRippleEnabled = prefs.getBoolean(KEY_RIPPLE, true),
            statusPillEnabled = prefs.getBoolean(KEY_PILL, false),
            pureArrowOnly = prefs.getBoolean(KEY_PURE_ARROW, true),
            showMissionPopup = prefs.getBoolean(KEY_SHOW_POPUP, false),
            manualTouchAutoPause = prefs.getBoolean(KEY_TOUCH_PAUSE, true)
        )
        _settingsFlow.value = loaded
        return loaded
    }

    @Synchronized
    fun update(context: Context, transform: (CursorSettings) -> CursorSettings): CursorSettings {
        if (prefsRef == null) init(context)
        val next = transform(_settingsFlow.value)
        _settingsFlow.value = next
        prefsRef?.edit()
            ?.putBoolean(KEY_MASTER, next.masterEnabled)
            ?.putString(KEY_IDLE_VISIBILITY, next.idleVisibility.id)
            ?.putString(KEY_SPEED, next.speedPreset.id)
            ?.putBoolean(KEY_TRAIL, next.motionTrailEnabled)
            ?.putBoolean(KEY_RIPPLE, next.tapRippleEnabled)
            ?.putBoolean(KEY_PILL, next.statusPillEnabled)
            ?.putBoolean(KEY_PURE_ARROW, next.pureArrowOnly)
            ?.putBoolean(KEY_SHOW_POPUP, next.showMissionPopup)
            ?.putBoolean(KEY_TOUCH_PAUSE, next.manualTouchAutoPause)
            ?.apply()
        return next
    }
}
