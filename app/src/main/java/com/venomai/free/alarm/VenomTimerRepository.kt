package com.venomai.free.alarm

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for the real in-app Venom Countdown Timer.
 * Persists across app kills and schedules exact background AlarmManager triggers.
 */
object VenomTimerRepository {

    private const val PREFS_NAME = "venom_timer_studio_v1"
    private const val KEY_LABEL = "label"
    private const val KEY_TOTAL_MS = "total_ms"
    private const val KEY_REMAINING_MS = "remaining_ms"
    private const val KEY_END_AT_MS = "end_at_ms"
    private const val KEY_RUNNING = "is_running"
    private const val KEY_PAUSED = "is_paused"
    private const val KEY_VIBRATE = "vibrate"
    private const val KEY_PATTERN = "pattern"

    @Volatile
    private var initialized = false
    private val lock = Any()

    private val _timerFlow = MutableStateFlow(VenomTimerState())
    val timerFlow: StateFlow<VenomTimerState> = _timerFlow.asStateFlow()

    private val _requestedTabFlow = MutableStateFlow<VenomClockTab?>(null)
    val requestedTabFlow: StateFlow<VenomClockTab?> = _requestedTabFlow.asStateFlow()

    fun requestTab(tab: VenomClockTab) {
        _requestedTabFlow.value = tab
    }

    fun consumeRequestedTab(): VenomClockTab? {
        val current = _requestedTabFlow.value
        _requestedTabFlow.value = null
        return current
    }

    fun init(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val running = prefs.getBoolean(KEY_RUNNING, false)
            val paused = prefs.getBoolean(KEY_PAUSED, false)
            val endAt = prefs.getLong(KEY_END_AT_MS, 0L)
            val now = System.currentTimeMillis()
            val stillValidRunning = running && endAt > now
            val loaded = if (stillValidRunning || paused) {
                VenomTimerState(
                    label = prefs.getString(KEY_LABEL, "Venom Timer").orEmpty().ifBlank { "Venom Timer" },
                    totalDurationMs = prefs.getLong(KEY_TOTAL_MS, 0L),
                    remainingMs = if (stillValidRunning) (endAt - now).coerceAtLeast(0L) else prefs.getLong(KEY_REMAINING_MS, 0L),
                    endAtMs = if (stillValidRunning) endAt else 0L,
                    isRunning = stillValidRunning,
                    isPaused = paused && !stillValidRunning,
                    vibrate = prefs.getBoolean(KEY_VIBRATE, true),
                    vibrationPattern = VenomVibrationPattern.fromWire(prefs.getString(KEY_PATTERN, null))
                )
            } else {
                VenomTimerState()
            }
            _timerFlow.value = loaded
            initialized = true
        }
    }

    fun startTimer(
        context: Context,
        durationMs: Long,
        label: String = "Venom Timer",
        vibrate: Boolean = true,
        pattern: VenomVibrationPattern = VenomVibrationPattern.STANDARD
    ): VenomTimerState {
        init(context)
        val appCtx = context.applicationContext
        val safeDur = durationMs.coerceIn(1_000L, 24 * 3600 * 1000L)
        val endAt = System.currentTimeMillis() + safeDur
        val state = VenomTimerState(
            label = label.trim().ifBlank { "Venom Timer" },
            totalDurationMs = safeDur,
            remainingMs = safeDur,
            endAtMs = endAt,
            isRunning = true,
            isPaused = false,
            vibrate = vibrate,
            vibrationPattern = pattern
        )
        persist(appCtx, state)
        VenomAlarmScheduler.scheduleTimer(appCtx, endAt, state.label)
        return state
    }

    fun pauseTimer(context: Context): VenomTimerState {
        init(context)
        val appCtx = context.applicationContext
        val cur = _timerFlow.value
        if (!cur.isRunning) return cur
        val rem = cur.liveRemainingMs(System.currentTimeMillis())
        VenomAlarmScheduler.cancelTimer(appCtx)
        val next = cur.copy(
            remainingMs = rem,
            endAtMs = 0L,
            isRunning = false,
            isPaused = rem > 0L
        )
        persist(appCtx, next)
        return next
    }

    fun resumeTimer(context: Context): VenomTimerState {
        init(context)
        val appCtx = context.applicationContext
        val cur = _timerFlow.value
        if (!cur.isPaused || cur.remainingMs <= 0L) return cur
        val endAt = System.currentTimeMillis() + cur.remainingMs
        val next = cur.copy(
            endAtMs = endAt,
            isRunning = true,
            isPaused = false
        )
        persist(appCtx, next)
        VenomAlarmScheduler.scheduleTimer(appCtx, endAt, next.label)
        return next
    }

    fun addOneMinute(context: Context): VenomTimerState {
        init(context)
        val appCtx = context.applicationContext
        val cur = _timerFlow.value
        val extra = 60_000L
        return when {
            cur.isRunning -> {
                val now = System.currentTimeMillis()
                val newEnd = maxOf(cur.endAtMs, now) + extra
                val next = cur.copy(
                    totalDurationMs = cur.totalDurationMs + extra,
                    remainingMs = (newEnd - now).coerceAtLeast(extra),
                    endAtMs = newEnd
                )
                persist(appCtx, next)
                VenomAlarmScheduler.scheduleTimer(appCtx, newEnd, next.label)
                next
            }
            cur.isPaused -> {
                val next = cur.copy(
                    totalDurationMs = cur.totalDurationMs + extra,
                    remainingMs = cur.remainingMs + extra
                )
                persist(appCtx, next)
                next
            }
            else -> startTimer(appCtx, extra, cur.label)
        }
    }

    fun resetTimer(context: Context) {
        init(context)
        val appCtx = context.applicationContext
        VenomAlarmScheduler.cancelTimer(appCtx)
        persist(appCtx, VenomTimerState())
    }

    fun rescheduleIfRunning(context: Context) {
        init(context)
        val cur = _timerFlow.value
        if (cur.isRunning && cur.endAtMs > System.currentTimeMillis()) {
            VenomAlarmScheduler.scheduleTimer(context.applicationContext, cur.endAtMs, cur.label)
        }
    }

    private fun persist(appCtx: Context, state: VenomTimerState) {
        _timerFlow.value = state
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LABEL, state.label)
            .putLong(KEY_TOTAL_MS, state.totalDurationMs)
            .putLong(KEY_REMAINING_MS, state.remainingMs)
            .putLong(KEY_END_AT_MS, state.endAtMs)
            .putBoolean(KEY_RUNNING, state.isRunning)
            .putBoolean(KEY_PAUSED, state.isPaused)
            .putBoolean(KEY_VIBRATE, state.vibrate)
            .putString(KEY_PATTERN, state.vibrationPattern.wire)
            .apply()
    }
}
