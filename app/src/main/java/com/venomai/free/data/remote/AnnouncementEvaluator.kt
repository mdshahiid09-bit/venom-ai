package com.venomai.free.data.remote

import kotlinx.serialization.Serializable
import java.net.URI
import java.time.Instant
import java.time.ZoneId

@Serializable
data class DismissedAnnouncementRecord(
    val id: String,
    val dismissPolicy: String = "once",
    val reshowVersion: Int = 1,
    val dismissedAtMs: Long = 0L,
    val dismissedDate: String = ""
)

enum class AnnouncementType(val id: String, val badgeLabel: String) {
    GENERAL("general", "Announcement"),
    IMPORTANT("important", "Important"),
    WARNING("warning", "Warning"),
    UPDATE("update", "Update");

    companion object {
        fun fromRaw(raw: String): AnnouncementType {
            return when (raw.trim().lowercase()) {
                "important" -> IMPORTANT
                "warning" -> WARNING
                "update" -> UPDATE
                else -> GENERAL
            }
        }
    }
}

object AnnouncementEvaluator {

    fun isValidHttpsUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("https://")) return false
        return try {
            val uri = URI(trimmed)
            uri.scheme == "https" && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun isValidDataImageUri(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("data:image/", ignoreCase = true)) return false
        val marker = ";base64,"
        val idx = trimmed.indexOf(marker, ignoreCase = true)
        return idx > 11 && trimmed.length > idx + marker.length + 16
    }

    fun isValidAnnouncementImageSource(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return isValidHttpsUrl(trimmed) || isValidDataImageUri(trimmed)
    }

    fun serverNowMs(serverTimeOffsetMs: Long, localNowMs: Long = System.currentTimeMillis()): Long =
        localNowMs + serverTimeOffsetMs

    fun serverDateString(serverNowMs: Long): String {
        return try {
            Instant.ofEpochMilli(serverNowMs)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .toString()
        } catch (_: Exception) {
            ""
        }
    }

    fun isAudienceEligible(audience: String, hasPaidAccess: Boolean): Boolean {
        return when (audience.trim().lowercase()) {
            "paid" -> hasPaidAccess
            "free" -> !hasPaidAccess
            else -> true
        }
    }

    fun isWithinSchedule(ann: RemoteAnnouncement, serverNowMs: Long): Boolean {
        if (ann.startAt > 0L && serverNowMs < ann.startAt) return false
        if (ann.endAt > 0L && serverNowMs > ann.endAt) return false
        return true
    }

    fun sessionKey(ann: RemoteAnnouncement): String = "${ann.id}:${ann.reshowVersion}"

    /**
     * Image popup announcements ALWAYS reshow on every app open (session-only dismiss),
     * in addition to any announcement explicitly marked `reshowOnEveryOpen = true` or
     * `dismissPolicy` in (`every_open`, `always`, `every_session`).
     */
    fun effectiveDismissPolicy(ann: RemoteAnnouncement): String {
        if (ann.reshowOnEveryOpen) return "every_open"
        if (isValidAnnouncementImageSource(ann.imageUrl)) return "every_open"
        return when (ann.dismissPolicy.trim().lowercase()) {
            "every_open", "always", "every_session" -> "every_open"
            "daily" -> "daily"
            else -> "once"
        }
    }

    fun isDismissed(
        ann: RemoteAnnouncement,
        persistedRecords: Map<String, DismissedAnnouncementRecord>,
        sessionDismissedKeys: Set<String>,
        serverTodayDate: String
    ): Boolean {
        val policy = effectiveDismissPolicy(ann)
        val record = persistedRecords[ann.id]
        if (policy == "every_open") {
            return sessionKey(ann) in sessionDismissedKeys
        }
        if (record == null) return false
        if (ann.reshowVersion > record.reshowVersion) return false
        return when (policy) {
            "daily" -> serverTodayDate.isNotBlank() && record.dismissedDate == serverTodayDate
            else -> true
        }
    }

    fun selectActiveAnnouncementQueue(
        announcements: List<RemoteAnnouncement>,
        announcementsEnabled: Boolean,
        hasPaidAccess: Boolean,
        serverTimeOffsetMs: Long,
        persistedRecords: Map<String, DismissedAnnouncementRecord>,
        sessionDismissedKeys: Set<String>,
        localNowMs: Long = System.currentTimeMillis()
    ): List<RemoteAnnouncement> {
        if (!announcementsEnabled || announcements.isEmpty()) return emptyList()
        val nowMs = serverNowMs(serverTimeOffsetMs, localNowMs)
        val todayDate = serverDateString(nowMs)
        return announcements
            .asSequence()
            .filter { ann ->
                ann.active &&
                    (ann.title.isNotBlank() || ann.message.isNotBlank() || isValidAnnouncementImageSource(ann.imageUrl)) &&
                    isAudienceEligible(ann.audience, hasPaidAccess) &&
                    isWithinSchedule(ann, nowMs) &&
                    !isDismissed(ann, persistedRecords, sessionDismissedKeys, todayDate)
            }
            .sortedWith(
                compareByDescending<RemoteAnnouncement> { it.priority }
                    .thenByDescending { it.updatedAtMs }
                    .thenBy { it.id }
            )
            .toList()
    }

    fun selectActiveAnnouncement(
        announcements: List<RemoteAnnouncement>,
        announcementsEnabled: Boolean,
        hasPaidAccess: Boolean,
        serverTimeOffsetMs: Long,
        persistedRecords: Map<String, DismissedAnnouncementRecord>,
        sessionDismissedKeys: Set<String>,
        localNowMs: Long = System.currentTimeMillis()
    ): RemoteAnnouncement? {
        return selectActiveAnnouncementQueue(
            announcements = announcements,
            announcementsEnabled = announcementsEnabled,
            hasPaidAccess = hasPaidAccess,
            serverTimeOffsetMs = serverTimeOffsetMs,
            persistedRecords = persistedRecords,
            sessionDismissedKeys = sessionDismissedKeys,
            localNowMs = localNowMs
        ).firstOrNull()
    }
}
