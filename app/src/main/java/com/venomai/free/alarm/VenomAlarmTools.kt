package com.venomai.free.alarm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Full in-app Venom Alarm & Timer voice/tool engine.
 * Every alarm and timer command runs 100% inside Venom AI — NEVER opens external Clock apps.
 */
object VenomAlarmTools {

    fun setAlarm(
        context: Context,
        hour: Int,
        minute: Int,
        label: String = "Venom Alarm",
        repeatDaysRaw: String? = null,
        vibrate: Boolean = true,
        vibrationPatternRaw: String? = null,
        alarmTypeRaw: String? = null,
        taskNote: String = "",
        callName: String = "",
        callNumber: String = "",
        snoozeMinutes: Int = 5
    ): JSONObject {
        return runCatching {
            val h = hour.coerceIn(0, 23)
            val m = minute.coerceIn(0, 59)
            val resolvedType = when {
                !alarmTypeRaw.isNullOrBlank() -> VenomAlarmType.fromWire(alarmTypeRaw)
                callName.isNotBlank() || callNumber.isNotBlank() -> VenomAlarmType.CALL
                taskNote.isNotBlank() -> VenomAlarmType.TASK
                else -> VenomAlarmType.STANDARD
            }
            val item = VenomAlarmItem(
                id = "",
                hour = h,
                minute = m,
                label = label.ifBlank {
                    when (resolvedType) {
                        VenomAlarmType.CALL -> "Call ${callName.ifBlank { callNumber }}".trim()
                        VenomAlarmType.TASK -> taskNote.take(36).ifBlank { "Task Alarm" }
                        VenomAlarmType.STANDARD -> "Venom Alarm"
                    }
                },
                enabled = true,
                repeatDays = VenomAlarmEngineLogic.parseRepeatDaysString(repeatDaysRaw),
                vibrate = vibrate,
                vibrationPattern = VenomVibrationPattern.fromWire(vibrationPatternRaw),
                soundEnabled = true,
                snoozeMinutes = snoozeMinutes.coerceIn(1, 30),
                alarmType = resolvedType,
                taskNote = taskNote.trim(),
                callName = callName.trim(),
                callNumber = callNumber.trim()
            )
            val saved = VenomAlarmRepository.upsertAlarm(context, item)
            val triggerMs = VenomAlarmEngineLogic.computeNextTriggerMillis(saved, System.currentTimeMillis())
            val countdown = VenomAlarmCountdownFormatter.formatCountdownLabel(triggerMs - System.currentTimeMillis())
            JSONObject()
                .put("status", "success")
                .put("in_app", true)
                .put("action", "set_alarm")
                .put("alarm_id", saved.id)
                .put("time", saved.formattedTime12h())
                .put("label", saved.label)
                .put("alarm_type", saved.alarmType.wire)
                .put("vibrate", saved.vibrate)
                .put("vibration_pattern", saved.vibrationPattern.label)
                .put("repeat", VenomAlarmEngineLogic.formatRepeatSummary(saved.repeatDays))
                .put("countdown", countdown)
                .put("message", "Venom Alarm set for ${saved.formattedTime12h()} (${saved.label}) — $countdown.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not set Venom Alarm: ${e.message}")
        }
    }

    fun setTimer(
        context: Context,
        seconds: Int,
        label: String = "Venom Timer"
    ): JSONObject {
        return runCatching {
            val safeSec = seconds.coerceIn(1, 86400)
            val state = VenomTimerRepository.startTimer(
                context = context,
                durationMs = safeSec * 1000L,
                label = label.ifBlank { "Venom Timer" }
            )
            val formatted = VenomTimerLogic.formatTimerHms(state.totalDurationMs)
            JSONObject()
                .put("status", "success")
                .put("in_app", true)
                .put("action", "set_timer")
                .put("seconds", safeSec)
                .put("label", state.label)
                .put("formatted", formatted)
                .put("message", "In-app Venom Timer started for $formatted (${state.label}).")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not start Venom Timer: ${e.message}")
        }
    }

    fun controlTimer(context: Context, action: String): JSONObject {
        return runCatching {
            VenomTimerRepository.init(context)
            when (action.trim().lowercase()) {
                "pause" -> {
                    val s = VenomTimerRepository.pauseTimer(context)
                    JSONObject()
                        .put("status", "success")
                        .put("in_app", true)
                        .put("action", "pause_timer")
                        .put("remaining", VenomTimerLogic.formatTimerHms(s.remainingMs))
                        .put("message", "Venom Timer paused with ${VenomTimerLogic.formatTimerHms(s.remainingMs)} left.")
                }
                "resume", "start" -> {
                    val s = VenomTimerRepository.resumeTimer(context)
                    JSONObject()
                        .put("status", "success")
                        .put("in_app", true)
                        .put("action", "resume_timer")
                        .put("remaining", VenomTimerLogic.formatTimerHms(s.liveRemainingMs(System.currentTimeMillis())))
                        .put("message", "Venom Timer resumed.")
                }
                "cancel", "stop", "reset", "delete" -> {
                    VenomTimerRepository.resetTimer(context)
                    JSONObject()
                        .put("status", "success")
                        .put("in_app", true)
                        .put("action", "cancel_timer")
                        .put("message", "Venom Timer cancelled and reset.")
                }
                "add_minute", "+1m" -> {
                    val s = VenomTimerRepository.addOneMinute(context)
                    JSONObject()
                        .put("status", "success")
                        .put("in_app", true)
                        .put("action", "add_minute")
                        .put("remaining", VenomTimerLogic.formatTimerHms(s.liveRemainingMs(System.currentTimeMillis())))
                        .put("message", "Added 1 minute to Venom Timer.")
                }
                else -> {
                    val s = VenomTimerRepository.timerFlow.value
                    val rem = s.liveRemainingMs(System.currentTimeMillis())
                    JSONObject()
                        .put("status", "success")
                        .put("in_app", true)
                        .put("action", "timer_status")
                        .put("is_active", s.isActive)
                        .put("is_running", s.isRunning)
                        .put("remaining", VenomTimerLogic.formatTimerHms(rem))
                        .put("message", if (s.isActive) "Venom Timer (${s.label}): ${VenomTimerLogic.formatTimerHms(rem)} left." else "No active Venom Timer.")
                }
            }
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not control Venom Timer: ${e.message}")
        }
    }

    fun listAlarms(context: Context): JSONObject {
        return runCatching {
            val alarms = VenomAlarmRepository.getAlarms(context)
            val arr = JSONArray()
            alarms.forEach { a ->
                arr.put(
                    JSONObject()
                        .put("id", a.id)
                        .put("time", a.formattedTime12h())
                        .put("hour", a.hour)
                        .put("minute", a.minute)
                        .put("label", a.label)
                        .put("enabled", a.enabled)
                        .put("alarm_type", a.alarmType.wire)
                        .put("repeat", VenomAlarmEngineLogic.formatRepeatSummary(a.repeatDays))
                        .put("vibrate", a.vibrate)
                        .put("vibration_pattern", a.vibrationPattern.label)
                        .put("dismiss_challenge", a.dismissChallenge.label)
                        .put("task_note", a.taskNote)
                        .put("call_name", a.callName)
                        .put("call_number", a.callNumber)
                )
            }
            JSONObject()
                .put("status", "success")
                .put("in_app", true)
                .put("action", "list_alarms")
                .put("count", alarms.size)
                .put("alarms", arr)
                .put("message", if (alarms.isEmpty()) "No Venom Alarms set right now." else "Found ${alarms.size} Venom Alarm(s).")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not list alarms: ${e.message}")
        }
    }

    fun toggleAlarm(
        context: Context,
        id: String? = null,
        query: String? = null,
        hour: Int? = null,
        minute: Int? = null,
        enabled: Boolean
    ): JSONObject {
        return runCatching {
            val alarms = VenomAlarmRepository.getAlarms(context)
            val target = VenomAlarmEngineLogic.findMatchingAlarm(alarms, id, query, hour, minute)
                ?: return JSONObject()
                    .put("status", "error")
                    .put("message", "No matching Venom Alarm found to ${if (enabled) "enable" else "disable"}.")
            val updated = VenomAlarmRepository.toggleAlarm(context, target.id, enabled) ?: target
            JSONObject()
                .put("status", "success")
                .put("in_app", true)
                .put("action", "toggle_alarm")
                .put("alarm_id", updated.id)
                .put("time", updated.formattedTime12h())
                .put("label", updated.label)
                .put("enabled", updated.enabled)
                .put("message", "Venom Alarm '${updated.label}' (${updated.formattedTime12h()}) is now ${if (updated.enabled) "ON" else "OFF"}.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not toggle alarm: ${e.message}")
        }
    }

    fun renameAlarm(
        context: Context,
        id: String? = null,
        query: String? = null,
        hour: Int? = null,
        minute: Int? = null,
        newLabel: String
    ): JSONObject {
        return runCatching {
            val cleaned = newLabel.trim()
            if (cleaned.isEmpty()) {
                return JSONObject().put("status", "error").put("message", "New alarm label cannot be empty.")
            }
            val alarms = VenomAlarmRepository.getAlarms(context)
            val target = VenomAlarmEngineLogic.findMatchingAlarm(alarms, id, query, hour, minute)
                ?: return JSONObject().put("status", "error").put("message", "No matching Venom Alarm found to rename.")
            val updated = VenomAlarmRepository.renameAlarm(context, target.id, cleaned) ?: target
            JSONObject()
                .put("status", "success")
                .put("in_app", true)
                .put("action", "rename_alarm")
                .put("alarm_id", updated.id)
                .put("old_label", target.label)
                .put("new_label", updated.label)
                .put("time", updated.formattedTime12h())
                .put("message", "Renamed Venom Alarm (${updated.formattedTime12h()}) from '${target.label}' to '${updated.label}'.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not rename alarm: ${e.message}")
        }
    }

    fun deleteAlarm(
        context: Context,
        id: String? = null,
        query: String? = null,
        hour: Int? = null,
        minute: Int? = null,
        confirmed: Boolean = false
    ): JSONObject {
        return runCatching {
            val alarms = VenomAlarmRepository.getAlarms(context)
            val target = VenomAlarmEngineLogic.findMatchingAlarm(alarms, id, query, hour, minute)
                ?: return JSONObject().put("status", "error").put("message", "No matching Venom Alarm found to delete.")
            if (!confirmed) {
                return JSONObject()
                    .put("status", "confirmation_required")
                    .put("in_app", true)
                    .put("action", "delete_alarm")
                    .put("alarm_id", target.id)
                    .put("time", target.formattedTime12h())
                    .put("label", target.label)
                    .put(
                        "message",
                        "Confirmation required: Ask the user to confirm deleting Venom Alarm '${target.label}' at ${target.formattedTime12h()}, then call delete_alarm again with confirmed=true (or action='confirm_delete')."
                    )
            }
            VenomAlarmRepository.deleteAlarm(context, target.id)
            JSONObject()
                .put("status", "success")
                .put("in_app", true)
                .put("action", "delete_alarm")
                .put("alarm_id", target.id)
                .put("time", target.formattedTime12h())
                .put("label", target.label)
                .put("message", "Deleted Venom Alarm '${target.label}' (${target.formattedTime12h()}).")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not delete alarm: ${e.message}")
        }
    }
}
