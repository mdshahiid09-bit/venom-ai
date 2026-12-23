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
    fun serializationRoundTrip_preservesV2Fields() {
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
                ringtoneUri = "content://media/internal/audio/media/42",
                ringtoneTitle = "Morning Breeze",
                dismissChallenge = VenomDismissChallenge.MATH,
                snoozeMinutes = 10,
                alarmType = VenomAlarmType.TASK,
                taskNote = "Drink water & stretch",
                createdAtMs = 1000L
            )
        )
        val json = VenomAlarmEngineLogic.serializeAlarms(original)
        val restored = VenomAlarmEngineLogic.deserializeAlarms(json)
        assertEquals(1, restored.size)
        assertEquals(original[0], restored[0])
    }

    @Test
    fun timerAndStopwatchFormatters_andMathProblem_areAccurate() {
        assertEquals("05:00", VenomTimerLogic.formatTimerHms(300_000L))
        assertEquals("01:02:03", VenomTimerLogic.formatTimerHms(3_723_000L))
        assertEquals("00:12.34", VenomTimerLogic.formatStopwatchMs(12_340L))
        val (a, b, sum) = VenomTimerLogic.generateMathProblem(123456789L)
        assertEquals(a + b, sum)
        assertTrue(a >= 12 && b >= 11)
    }

    @Test
    fun findMatchingAlarm_andVibrationPatterns_valid() {
        val list = listOf(
            VenomAlarmItem(id = "va_1", hour = 7, minute = 0, label = "Wake Up"),
            VenomAlarmItem(id = "va_2", hour = 21, minute = 30, label = "Medicine")
        )
        assertEquals("va_1", VenomAlarmEngineLogic.findMatchingAlarm(list, hour = 7, minute = 0)?.id)
        assertEquals("va_2", VenomAlarmEngineLogic.findMatchingAlarm(list, query = "medicine")?.id)
        assertNull(VenomAlarmEngineLogic.findMatchingAlarm(list, query = "missing"))
        assertNotNull(VenomAlarmEngineLogic.findNextEnabledAlarm(list, 1_700_000_000_000L))
        assertTrue(VenomVibrationPattern.entries.all { it.timings.size == it.amplitudes.size })
    }
}
