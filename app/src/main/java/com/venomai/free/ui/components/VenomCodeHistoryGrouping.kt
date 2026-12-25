package com.venomai.free.ui.components

import com.venomai.free.taskagent.AgySessionRecord
import java.util.Calendar
import java.util.TimeZone

data class VenomCodeSessionGroup(
    val label: String,
    val sessions: List<AgySessionRecord>
)

/**
 * Groups persisted Venom Code sessions cleanly into:
 * Pinned (if any), Today, Yesterday, Previous 7 Days, Older.
 */
fun groupSessionsByDate(
    sessions: List<AgySessionRecord>,
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): List<VenomCodeSessionGroup> {
    if (sessions.isEmpty()) return emptyList()

    val startOfTodayMs = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val dayMs = 86_400_000L
    val startOfYesterdayMs = startOfTodayMs - dayMs
    val startOf7DaysMs = startOfTodayMs - (7L * dayMs)

    val pinned = mutableListOf<AgySessionRecord>()
    val today = mutableListOf<AgySessionRecord>()
    val yesterday = mutableListOf<AgySessionRecord>()
    val prev7 = mutableListOf<AgySessionRecord>()
    val older = mutableListOf<AgySessionRecord>()

    sessions.sortedByDescending { it.updatedAtMs }.forEach { s ->
        when {
            s.pinned -> pinned.add(s)
            s.updatedAtMs >= startOfTodayMs -> today.add(s)
            s.updatedAtMs >= startOfYesterdayMs -> yesterday.add(s)
            s.updatedAtMs >= startOf7DaysMs -> prev7.add(s)
            else -> older.add(s)
        }
    }

    return buildList {
        if (pinned.isNotEmpty()) add(VenomCodeSessionGroup("Pinned", pinned))
        if (today.isNotEmpty()) add(VenomCodeSessionGroup("Today", today))
        if (yesterday.isNotEmpty()) add(VenomCodeSessionGroup("Yesterday", yesterday))
        if (prev7.isNotEmpty()) add(VenomCodeSessionGroup("Previous 7 Days", prev7))
        if (older.isNotEmpty()) add(VenomCodeSessionGroup("Older", older))
    }
}
