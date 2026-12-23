package com.venomai.free.alarm

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Single source of truth for all in-app Venom Alarms.
 * Drives VenomAlarmStudioScreen, VenomHomeAlarmPill, VenomAlarmTools (voice),
 * and VenomAlarmReceiver/RingingService.
 */
object VenomAlarmRepository {

    private const val PREFS_NAME = "venom_alarm_studio_v1"
    private const val KEY_ALARMS_JSON = "alarms_json"
    private const val KEY_SHOW_HOME_PILL = "show_home_pill"
    private const val KEY_GRADUAL_VOLUME = "gradual_volume"

    @Volatile
    private var initialized = false

    private val lock = Any()

    private val _alarmsFlow = MutableStateFlow<List<VenomAlarmItem>>(emptyList())
    val alarmsFlow: StateFlow<List<VenomAlarmItem>> = _alarmsFlow.asStateFlow()

    private val _settingsFlow = MutableStateFlow(VenomAlarmSettings())
    val settingsFlow: StateFlow<VenomAlarmSettings> = _settingsFlow.asStateFlow()

    private val _ringingAlarmFlow = MutableStateFlow<VenomAlarmItem?>(null)
    val ringingAlarmFlow: StateFlow<VenomAlarmItem?> = _ringingAlarmFlow.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val loaded = VenomAlarmEngineLogic.deserializeAlarms(prefs.getString(KEY_ALARMS_JSON, null))
            _alarmsFlow.value = loaded
            _settingsFlow.value = VenomAlarmSettings(
                showHomePill = prefs.getBoolean(KEY_SHOW_HOME_PILL, true),
                gradualVolume = prefs.getBoolean(KEY_GRADUAL_VOLUME, true)
            )
            initialized = true
        }
    }

    fun getAlarms(context: Context): List<VenomAlarmItem> {
        init(context)
        return _alarmsFlow.value
    }

    fun findById(context: Context, id: String?): VenomAlarmItem? {
        if (id.isNullOrBlank()) return null
        init(context)
        return _alarmsFlow.value.firstOrNull { it.id == id }
    }

    fun upsertAlarm(context: Context, item: VenomAlarmItem): VenomAlarmItem {
        init(context)
        val appCtx = context.applicationContext
        val normalized = item.copy(
            id = item.id.ifBlank { "va_${UUID.randomUUID().toString().take(8)}" },
            hour = item.hour.coerceIn(0, 23),
            minute = item.minute.coerceIn(0, 59),
            label = item.label.trim().ifBlank { "Venom Alarm" },
            snoozeMinutes = item.snoozeMinutes.coerceIn(1, 30),
            createdAtMs = if (item.createdAtMs > 0L) item.createdAtMs else System.currentTimeMillis()
        )
        synchronized(lock) {
            val updated = (_alarmsFlow.value.filterNot { it.id == normalized.id } + normalized)
                .sortedWith(compareBy<VenomAlarmItem> { it.hour }.thenBy { it.minute }.thenBy { it.createdAtMs })
            persistAlarms(appCtx, updated)
        }
        if (normalized.enabled) {
            VenomAlarmScheduler.schedule(appCtx, normalized)
        } else {
            VenomAlarmScheduler.cancel(appCtx, normalized)
        }
        return normalized
    }

    fun toggleAlarm(context: Context, id: String, enabled: Boolean): VenomAlarmItem? {
        init(context)
        val existing = _alarmsFlow.value.firstOrNull { it.id == id } ?: return null
        return upsertAlarm(context, existing.copy(enabled = enabled))
    }

    fun renameAlarm(context: Context, id: String, newLabel: String): VenomAlarmItem? {
        init(context)
        val existing = _alarmsFlow.value.firstOrNull { it.id == id } ?: return null
        return upsertAlarm(context, existing.copy(label = newLabel.trim().ifBlank { existing.label }))
    }

    fun deleteAlarm(context: Context, id: String): VenomAlarmItem? {
        init(context)
        val appCtx = context.applicationContext
        val removed = synchronized(lock) {
            val target = _alarmsFlow.value.firstOrNull { it.id == id } ?: return null
            val updated = _alarmsFlow.value.filterNot { it.id == id }
            persistAlarms(appCtx, updated)
            target
        }
        VenomAlarmScheduler.cancel(appCtx, removed)
        return removed
    }

    fun setShowHomePill(context: Context, show: Boolean) {
        init(context)
        val appCtx = context.applicationContext
        val next = _settingsFlow.value.copy(showHomePill = show)
        _settingsFlow.value = next
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_HOME_PILL, show)
            .apply()
    }

    fun setGradualVolume(context: Context, enabled: Boolean) {
        init(context)
        val appCtx = context.applicationContext
        val next = _settingsFlow.value.copy(gradualVolume = enabled)
        _settingsFlow.value = next
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_GRADUAL_VOLUME, enabled)
            .apply()
    }

    fun setRingingAlarm(item: VenomAlarmItem?) {
        _ringingAlarmFlow.value = item
    }

    fun onAlarmDismissed(context: Context, alarmId: String?) {
        _ringingAlarmFlow.value = null
        if (alarmId.isNullOrBlank()) return
        init(context)
        val appCtx = context.applicationContext
        val alarm = _alarmsFlow.value.firstOrNull { it.id == alarmId } ?: return
        if (alarm.repeatDays.isEmpty()) {
            toggleAlarm(appCtx, alarm.id, enabled = false)
        } else if (alarm.enabled) {
            VenomAlarmScheduler.schedule(appCtx, alarm)
        }
    }

    fun onAlarmSnoozed(context: Context, alarmId: String?): Long {
        _ringingAlarmFlow.value = null
        if (alarmId.isNullOrBlank()) return 0L
        init(context)
        val appCtx = context.applicationContext
        val alarm = _alarmsFlow.value.firstOrNull { it.id == alarmId } ?: return 0L
        val snoozeTrigger = System.currentTimeMillis() + alarm.snoozeMinutes.coerceIn(1, 30) * 60_000L
        VenomAlarmScheduler.schedule(appCtx, alarm, overrideTriggerMs = snoozeTrigger)
        return snoozeTrigger
    }

    fun rescheduleAllEnabled(context: Context) {
        init(context)
        val appCtx = context.applicationContext
        _alarmsFlow.value.filter { it.enabled }.forEach { alarm ->
            VenomAlarmScheduler.schedule(appCtx, alarm)
        }
    }

    private fun persistAlarms(appCtx: Context, alarms: List<VenomAlarmItem>) {
        _alarmsFlow.value = alarms
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ALARMS_JSON, VenomAlarmEngineLogic.serializeAlarms(alarms))
            .apply()
    }
}
