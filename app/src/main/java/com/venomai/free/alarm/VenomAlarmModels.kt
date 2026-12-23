package com.venomai.free.alarm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-JVM models, next-trigger engine, timer/stopwatch formatters, math wake-up generator,
 * fuzzy voice matching, and JSON persistence for Venom Clock Studio V2.
 */
enum class VenomClockTab(val index: Int, val label: String) {
    ALARMS(0, "Alarms"),
    TIMER(1, "Timer"),
    STOPWATCH(2, "Stopwatch")
}

enum class VenomAlarmType(val wire: String, val label: String) {
    STANDARD("standard", "Alarm"),
    TASK("task", "Task"),
    CALL("call", "Call");

    companion object {
        fun fromWire(raw: String?): VenomAlarmType =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: STANDARD
    }
}

enum class VenomDismissChallenge(val wire: String, val label: String) {
    NORMAL("normal", "Tap Dismiss"),
    SLIDE("slide", "Slide to Dismiss"),
    MATH("math", "Math Challenge");

    companion object {
        fun fromWire(raw: String?): VenomDismissChallenge =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: NORMAL
    }
}

enum class VenomVibrationPattern(
    val wire: String,
    val label: String,
    val timings: LongArray,
    val amplitudes: IntArray
) {
    GENTLE_PULSE(
        wire = "gentle_pulse",
        label = "Gentle Pulse",
        timings = longArrayOf(0L, 220L, 480L, 220L, 700L),
        amplitudes = intArrayOf(0, 120, 0, 150, 0)
    ),
    STANDARD(
        wire = "standard",
        label = "Standard",
        timings = longArrayOf(0L, 450L, 420L, 450L, 700L),
        amplitudes = intArrayOf(0, 210, 0, 210, 0)
    ),
    STRONG_WAKEUP(
        wire = "strong_wakeup",
        label = "Strong Wake-Up",
        timings = longArrayOf(0L, 750L, 220L, 750L, 220L, 900L, 550L),
        amplitudes = intArrayOf(0, 255, 0, 255, 0, 255, 0)
    ),
    HEARTBEAT(
        wire = "heartbeat",
        label = "Heartbeat",
        timings = longArrayOf(0L, 180L, 130L, 300L, 720L),
        amplitudes = intArrayOf(0, 175, 0, 240, 0)
    );

    companion object {
        fun fromWire(raw: String?): VenomVibrationPattern {
            val cleaned = raw?.trim()?.lowercase(Locale.US)?.replace(" ", "_")?.replace("-", "_")
            return entries.firstOrNull {
                it.wire == cleaned || it.label.lowercase(Locale.US).replace(" ", "_").replace("-", "_") == cleaned
            } ?: STANDARD
        }
    }
}

data class VenomAlarmItem(
    val id: String,
    val hour: Int,
    val minute: Int,
    val label: String = "Venom Alarm",
    val enabled: Boolean = true,
    val repeatDays: Set<Int> = emptySet(),
    val vibrate: Boolean = true,
    val vibrationPattern: VenomVibrationPattern = VenomVibrationPattern.STANDARD,
    val soundEnabled: Boolean = true,
    val ringtoneUri: String = "",
    val ringtoneTitle: String = "Default Alarm",
    val dismissChallenge: VenomDismissChallenge = VenomDismissChallenge.NORMAL,
    val snoozeMinutes: Int = 5,
    val alarmType: VenomAlarmType = VenomAlarmType.STANDARD,
    val taskNote: String = "",
    val callName: String = "",
    val callNumber: String = "",
    val createdAtMs: Long = 0L
) {
    val requestCode: Int
        get() = (id.hashCode() and 0x0FFFFFFF).coerceAtLeast(1001)

    fun formattedTime12h(): String {
        val h24 = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val amPm = if (h24 < 12) "AM" else "PM"
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return String.format(Locale.US, "%02d:%02d %s", h12, m, amPm)
    }

    fun formattedTime24h(): String =
        String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
}

data class VenomAlarmSettings(
    val showHomePill: Boolean = true,
    val gradualVolume: Boolean = true
)

data class VenomTimerState(
    val label: String = "Venom Timer",
    val totalDurationMs: Long = 0L,
    val remainingMs: Long = 0L,
    val endAtMs: Long = 0L,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val vibrate: Boolean = true,
    val vibrationPattern: VenomVibrationPattern = VenomVibrationPattern.STANDARD
) {
    val isActive: Boolean get() = isRunning || isPaused
    fun liveRemainingMs(nowMs: Long): Long = when {
        isRunning && endAtMs > 0L -> (endAtMs - nowMs).coerceAtLeast(0L)
        isPaused -> remainingMs.coerceAtLeast(0L)
        else -> 0L
    }
}

data class StopwatchLap(
    val lapNumber: Int,
    val splitMs: Long,
    val totalMs: Long
)

object VenomTimerLogic {

    fun formatTimerHms(ms: Long): String {
        val totalSec = ((ms + 999L) / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun formatStopwatchMs(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val minutes = (safe / 60_000L)
        val seconds = (safe % 60_000L) / 1000L
        val centis = (safe % 1000L) / 10L
        return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
    }

    fun generateMathProblem(seed: Long): Triple<Int, Int, Int> {
        val s = kotlin.math.abs(seed)
        val a = 12 + (s % 29).toInt()
        val b = 11 + ((s / 7L) % 27).toInt()
        return Triple(a, b, a + b)
    }
}

object VenomAlarmEngineLogic {

    private val json = Json { ignoreUnknownKeys = true }

    val ALL_DAYS_ORDER: List<Pair<Int, String>> = listOf(
        Calendar.SUNDAY to "Sun",
        Calendar.MONDAY to "Mon",
        Calendar.TUESDAY to "Tue",
        Calendar.WEDNESDAY to "Wed",
        Calendar.THURSDAY to "Thu",
        Calendar.FRIDAY to "Fri",
        Calendar.SATURDAY to "Sat"
    )

    fun computeNextTriggerMillis(
        alarm: VenomAlarmItem,
        nowMs: Long,
        tz: TimeZone = TimeZone.getDefault()
    ): Long {
        val h = alarm.hour.coerceIn(0, 23)
        val m = alarm.minute.coerceIn(0, 59)
        val candidate = Calendar.getInstance(tz).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, h)
            set(Calendar.MINUTE, m)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val validDays = alarm.repeatDays.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
        if (validDays.isEmpty()) {
            if (candidate.timeInMillis <= nowMs) {
                candidate.add(Calendar.DAY_OF_YEAR, 1)
            }
            return candidate.timeInMillis
        }

        for (offset in 0..7) {
            val check = (candidate.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val dow = check.get(Calendar.DAY_OF_WEEK)
            if (dow in validDays && check.timeInMillis > nowMs) {
                return check.timeInMillis
            }
        }
        candidate.add(Calendar.DAY_OF_YEAR, 1)
        return candidate.timeInMillis
    }

    fun findNextEnabledAlarm(
        alarms: List<VenomAlarmItem>,
        nowMs: Long,
        tz: TimeZone = TimeZone.getDefault()
    ): Pair<VenomAlarmItem, Long>? {
        return alarms
            .asSequence()
            .filter { it.enabled }
            .map { it to computeNextTriggerMillis(it, nowMs, tz) }
            .minByOrNull { it.second }
    }

    fun formatRepeatSummary(days: Set<Int>): String {
        val valid = days.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
        if (valid.isEmpty()) return "Once"
        if (valid.size == 7) return "Every day"
        val weekdays = setOf(
            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
            Calendar.THURSDAY, Calendar.FRIDAY
        )
        val weekends = setOf(Calendar.SATURDAY, Calendar.SUNDAY)
        if (valid == weekdays) return "Weekdays"
        if (valid == weekends) return "Weekends"
        return ALL_DAYS_ORDER
            .filter { it.first in valid }
            .joinToString(", ") { it.second }
    }

    fun parseRepeatDaysString(raw: String?): Set<Int> {
        if (raw.isNullOrBlank()) return emptySet()
        val lower = raw.trim().lowercase(Locale.US)
        if (lower.contains("daily") || lower.contains("every day") || lower.contains("everyday") || lower.contains("roz")) {
            return (Calendar.SUNDAY..Calendar.SATURDAY).toSet()
        }
        if (lower.contains("weekday")) {
            return setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)
        }
        if (lower.contains("weekend")) {
            return setOf(Calendar.SATURDAY, Calendar.SUNDAY)
        }
        val result = mutableSetOf<Int>()
        if (lower.contains("sun")) result.add(Calendar.SUNDAY)
        if (lower.contains("mon")) result.add(Calendar.MONDAY)
        if (lower.contains("tue")) result.add(Calendar.TUESDAY)
        if (lower.contains("wed")) result.add(Calendar.WEDNESDAY)
        if (lower.contains("thu")) result.add(Calendar.THURSDAY)
        if (lower.contains("fri")) result.add(Calendar.FRIDAY)
        if (lower.contains("sat")) result.add(Calendar.SATURDAY)
        return result
    }

    fun findMatchingAlarm(
        alarms: List<VenomAlarmItem>,
        id: String? = null,
        query: String? = null,
        hour: Int? = null,
        minute: Int? = null
    ): VenomAlarmItem? {
        if (!id.isNullOrBlank()) {
            alarms.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }?.let { return it }
        }
        if (hour != null) {
            val targetH = hour.coerceIn(0, 23)
            val targetM = (minute ?: 0).coerceIn(0, 59)
            alarms.firstOrNull { it.hour == targetH && it.minute == targetM }?.let { return it }
            if (minute == null) {
                alarms.firstOrNull { it.hour == targetH }?.let { return it }
            }
        }
        if (!query.isNullOrBlank()) {
            val q = query.trim().lowercase(Locale.US)
            alarms.firstOrNull { it.label.lowercase(Locale.US) == q }?.let { return it }
            alarms.firstOrNull {
                it.label.lowercase(Locale.US).contains(q) ||
                    it.taskNote.lowercase(Locale.US).contains(q) ||
                    it.callName.lowercase(Locale.US).contains(q) ||
                    it.formattedTime12h().lowercase(Locale.US).contains(q) ||
                    it.formattedTime24h().contains(q)
            }?.let { return it }
        }
        return null
    }

    fun serializeAlarms(alarms: List<VenomAlarmItem>): String {
        val arr = buildJsonArray {
            alarms.forEach { a ->
                add(
                    buildJsonObject {
                        put("id", JsonPrimitive(a.id))
                        put("hour", JsonPrimitive(a.hour))
                        put("minute", JsonPrimitive(a.minute))
                        put("label", JsonPrimitive(a.label))
                        put("enabled", JsonPrimitive(a.enabled))
                        put("repeatDays", buildJsonArray {
                            a.repeatDays.sorted().forEach { add(JsonPrimitive(it)) }
                        })
                        put("vibrate", JsonPrimitive(a.vibrate))
                        put("vibrationPattern", JsonPrimitive(a.vibrationPattern.wire))
                        put("soundEnabled", JsonPrimitive(a.soundEnabled))
                        put("ringtoneUri", JsonPrimitive(a.ringtoneUri))
                        put("ringtoneTitle", JsonPrimitive(a.ringtoneTitle))
                        put("dismissChallenge", JsonPrimitive(a.dismissChallenge.wire))
                        put("snoozeMinutes", JsonPrimitive(a.snoozeMinutes))
                        put("alarmType", JsonPrimitive(a.alarmType.wire))
                        put("taskNote", JsonPrimitive(a.taskNote))
                        put("callName", JsonPrimitive(a.callName))
                        put("callNumber", JsonPrimitive(a.callNumber))
                        put("createdAtMs", JsonPrimitive(a.createdAtMs))
                    }
                )
            }
        }
        return arr.toString()
    }

    fun deserializeAlarms(raw: String?): List<VenomAlarmItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr: JsonArray = json.parseToJsonElement(raw).jsonArray
            arr.mapNotNull { el ->
                val obj: JsonObject = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val hour = (obj["hour"]?.jsonPrimitive?.intOrNull ?: 7).coerceIn(0, 23)
                val minute = (obj["minute"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(0, 59)
                val days = obj["repeatDays"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.intOrNull }
                    ?.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
                    ?.toSet()
                    ?: emptySet()
                VenomAlarmItem(
                    id = id,
                    hour = hour,
                    minute = minute,
                    label = obj["label"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Venom Alarm" } ?: "Venom Alarm",
                    enabled = obj["enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
                    repeatDays = days,
                    vibrate = obj["vibrate"]?.jsonPrimitive?.booleanOrNull ?: true,
                    vibrationPattern = VenomVibrationPattern.fromWire(obj["vibrationPattern"]?.jsonPrimitive?.contentOrNull),
                    soundEnabled = obj["soundEnabled"]?.jsonPrimitive?.booleanOrNull ?: true,
                    ringtoneUri = obj["ringtoneUri"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    ringtoneTitle = obj["ringtoneTitle"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Default Alarm" } ?: "Default Alarm",
                    dismissChallenge = VenomDismissChallenge.fromWire(obj["dismissChallenge"]?.jsonPrimitive?.contentOrNull),
                    snoozeMinutes = (obj["snoozeMinutes"]?.jsonPrimitive?.intOrNull ?: 5).coerceIn(1, 30),
                    alarmType = VenomAlarmType.fromWire(obj["alarmType"]?.jsonPrimitive?.contentOrNull),
                    taskNote = obj["taskNote"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    callName = obj["callName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    callNumber = obj["callNumber"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    createdAtMs = obj["createdAtMs"]?.jsonPrimitive?.longOrNull ?: 0L
                )
            }.sortedWith(compareBy<VenomAlarmItem> { it.hour }.thenBy { it.minute }.thenBy { it.createdAtMs })
        }.getOrElse { emptyList() }
    }
}
