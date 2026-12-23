package com.venomai.free.alarm

import java.util.Locale

/**
 * Pure-JVM countdown formatter for the Home Screen Venom Alarm Mini Widget.
 * Zero Android imports so every formatting and auto-hide rule is 100% JVM unit-testable.
 */
data class AlarmPillDisplay(
    val formattedTime: String,
    val countdownText: String,
    val remainingMillis: Long
)

object VenomAlarmCountdownFormatter {

    /**
     * Returns formatted display data for an upcoming scheduled alarm, or null if there is
     * no active future alarm (triggering strict zero-space auto-hide on Home Screen).
     */
    fun buildDisplay(
        triggerAtMs: Long?,
        nowMs: Long,
        formattedClockTime: String
    ): AlarmPillDisplay? {
        if (triggerAtMs == null) return null
        val remainingMs = triggerAtMs - nowMs
        if (remainingMs <= 0L) return null
        val cleanTime = formattedClockTime.trim()
        if (cleanTime.isEmpty()) return null
        return AlarmPillDisplay(
            formattedTime = cleanTime,
            countdownText = formatCountdownLabel(remainingMs),
            remainingMillis = remainingMs
        )
    }

    fun formatCountdownLabel(remainingMs: Long): String {
        val totalSeconds = (remainingMs / 1000L).coerceAtLeast(1L)
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L

        return when {
            days > 0L -> String.format(
                Locale.ENGLISH,
                "Next Alarm in %dd %02dh %02dm",
                days,
                hours,
                minutes
            )
            hours > 0L -> String.format(
                Locale.ENGLISH,
                "Next Alarm in %02d:%02d:%02d",
                hours,
                minutes,
                seconds
            )
            else -> String.format(
                Locale.ENGLISH,
                "Next Alarm in %02d:%02d",
                minutes,
                seconds
            )
        }
    }
}
