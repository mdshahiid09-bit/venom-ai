package com.venomai.free.automation

import org.junit.Assert.assertEquals
import org.junit.Test

class HybridTaskSchedulerTest {

    @Test
    fun selectRoute_shortDelayUsesForegroundCountdown() {
        assertEquals(
            ExecutionRoute.FOREGROUND_COUNTDOWN,
            HybridScheduleRouter.selectRoute(delayMs = 5_000L, canScheduleExactAlarms = true)
        )
        assertEquals(
            ExecutionRoute.FOREGROUND_COUNTDOWN,
            HybridScheduleRouter.selectRoute(delayMs = 10_000L, canScheduleExactAlarms = false)
        )
    }

    @Test
    fun selectRoute_longDelayUsesExactAlarmWhenPermitted() {
        assertEquals(
            ExecutionRoute.EXACT_ALARM,
            HybridScheduleRouter.selectRoute(delayMs = 300_000L, canScheduleExactAlarms = true)
        )
    }

    @Test
    fun selectRoute_longDelayFallsBackHonestlyWithoutExactPermission() {
        assertEquals(
            ExecutionRoute.INEXACT_ALARM_FALLBACK,
            HybridScheduleRouter.selectRoute(delayMs = 300_000L, canScheduleExactAlarms = false)
        )
    }
}
