package com.venomai.free.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VenomAlarmCountdownFormatterTest {

    @Test
    fun hidesCompletelyWhenNoUpcomingAlarmOrPastTimestamp() {
        assertNull(VenomAlarmCountdownFormatter.buildDisplay(null, 10_000L, "07:00 AM"))
        assertNull(VenomAlarmCountdownFormatter.buildDisplay(10_000L, 10_000L, "07:00 AM"))
        assertNull(VenomAlarmCountdownFormatter.buildDisplay(9_000L, 10_000L, "07:00 AM"))
        assertNull(VenomAlarmCountdownFormatter.buildDisplay(50_000L, 10_000L, "   "))
    }

    @Test
    fun formatsUnderOneHourAsMmSs() {
        val now = 1_000_000L
        val trigger = now + (39L * 60L + 45L) * 1000L
        val display = VenomAlarmCountdownFormatter.buildDisplay(trigger, now, "07:00 AM")
        assertNotNull(display)
        assertEquals("07:00 AM", display!!.formattedTime)
        assertEquals("Next Alarm in 39:45", display.countdownText)
    }

    @Test
    fun formatsHoursAndMinutesAccurately() {
        val now = 1_000_000L
        val trigger = now + (6L * 3600L + 15L * 60L + 9L) * 1000L
        val display = VenomAlarmCountdownFormatter.buildDisplay(trigger, now, "07:00 AM")
        assertNotNull(display)
        assertEquals("Next Alarm in 06:15:09", display!!.countdownText)
    }

    @Test
    fun formatsMultiDayAlarmCleanly() {
        val now = 1_000_000L
        val trigger = now + (28L * 3600L + 20L * 60L) * 1000L
        val display = VenomAlarmCountdownFormatter.buildDisplay(trigger, now, "07:00 AM")
        assertNotNull(display)
        assertEquals("Next Alarm in 1d 04h 20m", display!!.countdownText)
    }
}
