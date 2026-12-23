package com.venomai.free.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class VenomAlarmEngineLogicTest {

    @Test
    fun computeNextTrigger_oneShotFutureToday_staysToday() {
        val tz = TimeZone.getTimeZone("UTC")
        val now = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 23, 6, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val alarm = VenomAlarmItem(id = "a1", hour = 7, minute = 0)
        val trigger = VenomAlarmEngineLogic.computeNextTriggerMillis(alarm, now, tz)
        assertEquals(30 * 60 * 1000L, trigger - now)
    }

    @Test
    fun computeNextTrigger_oneShotPastToday_rollsToTomorrow() {
        val tz = TimeZone.getTimeZone("UTC")
        val now = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 23, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val alarm = VenomAlarmItem(id = "a2", hour = 7, minute = 0)
        val trigger = VenomAlarmEngineLogic.computeNextTriggerMillis(alarm, now, tz)
        assertEquals(23 * 3600 * 1000L, trigger - now)
    }

    @Test
    fun computeNextTrigger_repeatDays_picksNextMatchingDay() {
        val tz = TimeZone.getTimeZone("UTC")
        // 2026-12-23 is Wednesday
        val now = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 23, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val alarm = VenomAlarmItem(
            id = "a3",
            hour = 7,
            minute = 0,
            repeatDays = setOf(Calendar.FRIDAY)
        )
        val trigger = VenomAlarmEngineLogic.computeNextTriggerMillis(alarm, now, tz)
        val cal = Calendar.getInstance(tz).apply { timeInMillis = trigger }
        assertEquals(Calendar.FRIDAY, cal.get(Calendar.DAY_OF_WEEK))
        assertEquals(7, cal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun serializationRoundTrip_preservesAllFields() {
        val original = listOf(
            VenomAlarmItem(
                id = "va_01",
                hour = 6,
                minute = 45,
                label = "Morning Gym",
                enabled = true,
                repeatDays = setOf(Calendar.MONDAY, Calendar.WEDNESDAY, Calendar.FRIDAY),
                vibrate = true,
                vibrationPattern = VenomVibrationPattern.STRONG_WAKEUP,
                soundEnabled = true,
                snoozeMinutes = 10,
                alarmType = VenomAlarmType.TASK,
                taskNote = "Drink water & stretch",
                createdAtMs = 1000L
            ),
            VenomAlarmItem(
                id = "va_02",
                hour = 14,
                minute = 15,
                label = "Call Client",
                enabled = false,
                alarmType = VenomAlarmType.CALL,
                callName = "Rahul",
                callNumber = "+919876543210",
                createdAtMs = 2000L
            )
        )
        val json = VenomAlarmEngineLogic.serializeAlarms(original)
        val restored = VenomAlarmEngineLogic.deserializeAlarms(json)
        assertEquals(2, restored.size)
        assertEquals(original[0], restored[0])
        assertEquals(original[1], restored[1])
    }

    @Test
    fun findMatchingAlarm_matchesByTimeAndLabel() {
        val list = listOf(
            VenomAlarmItem(id = "va_1", hour = 7, minute = 0, label = "Wake Up"),
            VenomAlarmItem(id = "va_2", hour = 21, minute = 30, label = "Medicine")
        )
        assertEquals("va_1", VenomAlarmEngineLogic.findMatchingAlarm(list, hour = 7, minute = 0)?.id)
        assertEquals("va_2", VenomAlarmEngineLogic.findMatchingAlarm(list, query = "medicine")?.id)
        assertNull(VenomAlarmEngineLogic.findMatchingAlarm(list, query = "nonexistent"))
    }

    @Test
    fun formatRepeatSummary_returnsReadableLabels() {
        assertEquals("Once", VenomAlarmEngineLogic.formatRepeatSummary(emptySet()))
        assertEquals("Every day", VenomAlarmEngineLogic.formatRepeatSummary((1..7).toSet()))
        assertEquals(
            "Weekdays",
            VenomAlarmEngineLogic.formatRepeatSummary(
                setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)
            )
        )
        assertNotNull(VenomAlarmEngineLogic.findNextEnabledAlarm(
            listOf(VenomAlarmItem(id = "a", hour = 7, minute = 0, enabled = true)),
            nowMs = 1_700_000_000_000L
        ))
        assertTrue(VenomVibrationPattern.entries.all { it.timings.size == it.amplitudes.size })
    }
}
