package com.venomai.free.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementEvaluatorTest {

    @Test
    fun oldRtdbRecordWithoutOptionalFieldsParsesWithSafeDefaults() {
        val raw = mapOf(
            "announcements" to mapOf(
                "ann_legacy" to mapOf(
                    "id" to "ann_legacy",
                    "title" to "Legacy Title",
                    "message" to "Legacy Body",
                    "active" to true,
                    "actionUrl" to "https://venomai.example.com",
                    "updatedAtMs" to 1_700_000_000_000L
                )
            )
        )
        val snap = RtdbPayloadMapper.parsePublicRootMap(raw, syncedAtMs = 1_700_000_000_000L)
        assertEquals(1, snap.announcements.size)
        val ann = snap.announcements.first()
        assertEquals("ann_legacy", ann.id)
        assertEquals("general", ann.type)
        assertEquals(0, ann.priority)
        assertEquals("all", ann.audience)
        assertEquals("once", ann.dismissPolicy)
        assertEquals(1, ann.reshowVersion)
        assertEquals("", ann.imageUrl)
        assertEquals("", ann.actionLabel)
        assertEquals(0L, ann.startAt)
        assertEquals(0L, ann.endAt)
    }

    @Test
    fun httpsUrlValidationRejectsUnsafeAndInvalidUrls() {
        assertTrue(AnnouncementEvaluator.isValidHttpsUrl("https://example.com/path?a=1"))
        assertTrue(AnnouncementEvaluator.isValidHttpsUrl("  https://cdn.example.org/banner.png  "))
        assertFalse(AnnouncementEvaluator.isValidHttpsUrl("http://example.com"))
        assertFalse(AnnouncementEvaluator.isValidHttpsUrl("javascript:alert(1)"))
        assertFalse(AnnouncementEvaluator.isValidHttpsUrl("file:///sdcard/test.png"))
        assertFalse(AnnouncementEvaluator.isValidHttpsUrl(""))
        assertFalse(AnnouncementEvaluator.isValidHttpsUrl("not a url"))
    }

    @Test
    fun priorityOrderingAndSinglePopupQueue() {
        val low = RemoteAnnouncement(id = "a1", title = "Low", active = true, priority = 1, updatedAtMs = 500L)
        val high = RemoteAnnouncement(id = "a2", title = "High", active = true, priority = 10, updatedAtMs = 100L)
        val mid = RemoteAnnouncement(id = "a3", title = "Mid", active = true, priority = 5, updatedAtMs = 900L)

        val first = AnnouncementEvaluator.selectActiveAnnouncement(
            announcements = listOf(low, high, mid),
            announcementsEnabled = true,
            hasPaidAccess = false,
            serverTimeOffsetMs = 0L,
            persistedRecords = emptyMap(),
            sessionDismissedKeys = emptySet(),
            localNowMs = 1_000L
        )
        assertEquals("a2", first?.id)

        val afterFirstDismissed = AnnouncementEvaluator.selectActiveAnnouncement(
            announcements = listOf(low, high, mid),
            announcementsEnabled = true,
            hasPaidAccess = false,
            serverTimeOffsetMs = 0L,
            persistedRecords = mapOf("a2" to DismissedAnnouncementRecord(id = "a2", reshowVersion = 1)),
            sessionDismissedKeys = emptySet(),
            localNowMs = 1_000L
        )
        assertEquals("a3", afterFirstDismissed?.id)
    }

    @Test
    fun posterOnlyAnnouncementWithBlankTextIsEligibleAndQueuedInPriorityOrder() {
        val poster1 = RemoteAnnouncement(
            id = "poster_1",
            title = "",
            message = "",
            imageUrl = "https://cdn.example.com/venom-poster-1.png",
            active = true,
            priority = 20,
            dismissPolicy = "every_open"
        )
        val poster2 = RemoteAnnouncement(
            id = "poster_2",
            title = "",
            message = "",
            imageUrl = "https://cdn.example.com/venom-poster-2.png",
            active = true,
            priority = 10,
            dismissPolicy = "every_open"
        )
        val queue = AnnouncementEvaluator.selectActiveAnnouncementQueue(
            announcements = listOf(poster2, poster1),
            announcementsEnabled = true,
            hasPaidAccess = false,
            serverTimeOffsetMs = 0L,
            persistedRecords = emptyMap(),
            sessionDismissedKeys = emptySet()
        )
        assertEquals(listOf("poster_1", "poster_2"), queue.map { it.id })
    }

    @Test
    fun audienceFilteringRespectsFreeAndPaidPlans() {
        val paidOnly = RemoteAnnouncement(id = "p1", title = "Pro", active = true, audience = "paid")
        val freeOnly = RemoteAnnouncement(id = "f1", title = "Upgrade", active = true, audience = "free")

        val forFreeUser = AnnouncementEvaluator.selectActiveAnnouncement(
            announcements = listOf(paidOnly, freeOnly),
            announcementsEnabled = true,
            hasPaidAccess = false,
            serverTimeOffsetMs = 0L,
            persistedRecords = emptyMap(),
            sessionDismissedKeys = emptySet()
        )
        assertEquals("f1", forFreeUser?.id)

        val forPaidUser = AnnouncementEvaluator.selectActiveAnnouncement(
            announcements = listOf(paidOnly, freeOnly),
            announcementsEnabled = true,
            hasPaidAccess = true,
            serverTimeOffsetMs = 0L,
            persistedRecords = emptyMap(),
            sessionDismissedKeys = emptySet()
        )
        assertEquals("p1", forPaidUser?.id)
    }

    @Test
    fun scheduleUsesServerTimeOffsetNotRawDeviceClock() {
        val scheduled = RemoteAnnouncement(
            id = "sched",
            title = "Scheduled",
            active = true,
            startAt = 2_000_000L,
            endAt = 3_000_000L
        )
        // Phone clock is 2_500_000L (inside window), but server offset is -1_000_000L => serverNow = 1_500_000L (too early)
        val beforeWindow = AnnouncementEvaluator.selectActiveAnnouncement(
            announcements = listOf(scheduled),
            announcementsEnabled = true,
            hasPaidAccess = false,
            serverTimeOffsetMs = -1_000_000L,
            persistedRecords = emptyMap(),
            sessionDismissedKeys = emptySet(),
            localNowMs = 2_500_000L
        )
        assertNull(beforeWindow)

        // Phone clock is 1_500_000L (too early), but server offset is +1_000_000L => serverNow = 2_500_000L (valid!)
        val insideWindow = AnnouncementEvaluator.selectActiveAnnouncement(
            announcements = listOf(scheduled),
            announcementsEnabled = true,
            hasPaidAccess = false,
            serverTimeOffsetMs = +1_000_000L,
            persistedRecords = emptyMap(),
            sessionDismissedKeys = emptySet(),
            localNowMs = 1_500_000L
        )
        assertNotNull(insideWindow)
    }

    @Test
    fun dismissPoliciesAndReshowVersionWorkAccurately() {
        val onceAnn = RemoteAnnouncement(id = "once1", title = "Once", active = true, dismissPolicy = "once", reshowVersion = 1)
        val recordOnce = mapOf("once1" to DismissedAnnouncementRecord(id = "once1", dismissPolicy = "once", reshowVersion = 1))

        assertNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(onceAnn),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = recordOnce,
                sessionDismissedKeys = emptySet()
            )
        )
        // Bumping reshowVersion brings it back
        assertNotNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(onceAnn.copy(reshowVersion = 2)),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = recordOnce,
                sessionDismissedKeys = emptySet()
            )
        )

        // every_open uses session keys only
        val everyOpenAnn = RemoteAnnouncement(id = "eo1", title = "Every Open", active = true, dismissPolicy = "every_open", reshowVersion = 1)
        assertNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(everyOpenAnn),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = emptyMap(),
                sessionDismissedKeys = setOf(AnnouncementEvaluator.sessionKey(everyOpenAnn))
            )
        )
        // On app reopen (sessionDismissedKeys empty), every_open shows again even if anything was stored
        assertNotNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(everyOpenAnn),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = emptyMap(),
                sessionDismissedKeys = emptySet()
            )
        )

        // daily dismisses for same server date and re-shows next day
        val day1Ms = 1_750_000_000_000L
        val day1Date = AnnouncementEvaluator.serverDateString(day1Ms)
        val day2Ms = day1Ms + 86_400_000L
        val dailyAnn = RemoteAnnouncement(id = "d1", title = "Daily", active = true, dismissPolicy = "daily", reshowVersion = 1)
        val dailyRecord = mapOf("d1" to DismissedAnnouncementRecord(id = "d1", dismissPolicy = "daily", reshowVersion = 1, dismissedAtMs = day1Ms, dismissedDate = day1Date))

        assertNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(dailyAnn),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = dailyRecord,
                sessionDismissedKeys = emptySet(),
                localNowMs = day1Ms
            )
        )
        assertNotNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(dailyAnn),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = dailyRecord,
                sessionDismissedKeys = emptySet(),
                localNowMs = day2Ms
            )
        )
    }

    @Test
    fun disabledFlagOrBlankContentHidesAnnouncement() {
        val valid = RemoteAnnouncement(id = "v1", title = "Hello", active = true)
        val blank = RemoteAnnouncement(id = "b1", title = "   ", message = "", active = true)

        assertNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(valid),
                announcementsEnabled = false,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = emptyMap(),
                sessionDismissedKeys = emptySet()
            )
        )
        assertNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(blank),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = emptyMap(),
                sessionDismissedKeys = emptySet()
            )
        )
    }

    @Test
    fun reshowOnEveryOpenToggleOverridesDismissPolicyAndIgnoresOldOnceRecord() {
        val ann = RemoteAnnouncement(
            id = "toggle1",
            title = "Every Reopen",
            active = true,
            dismissPolicy = "once",
            reshowOnEveryOpen = true,
            reshowVersion = 1
        )
        val oldOnceRecord = mapOf(
            "toggle1" to DismissedAnnouncementRecord(id = "toggle1", dismissPolicy = "once", reshowVersion = 1)
        )
        // Even if previously dismissed as 'once', turning on reshowOnEveryOpen shows it on open/reopen
        assertNotNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(ann),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = oldOnceRecord,
                sessionDismissedKeys = emptySet()
            )
        )
        // Dismissed in current foreground session -> hidden until app reopens
        assertNull(
            AnnouncementEvaluator.selectActiveAnnouncement(
                announcements = listOf(ann),
                announcementsEnabled = true,
                hasPaidAccess = false,
                serverTimeOffsetMs = 0L,
                persistedRecords = oldOnceRecord,
                sessionDismissedKeys = setOf(AnnouncementEvaluator.sessionKey(ann))
            )
        )
    }

    @Test
    fun analyticsDeduplicationRecordsEachStageAtMostOncePerAnnouncement() {
        assertFalse(
            AnnouncementAnalyticsTracker.shouldRecordOnce(
                "   ",
                AnnouncementAnalyticsEvent.DELIVERED,
                emptySet()
            )
        )
        val deliveredKey = AnnouncementAnalyticsTracker.dedupKey("ann_1", AnnouncementAnalyticsEvent.DELIVERED)
        val viewedKey = AnnouncementAnalyticsTracker.dedupKey("ann_1", AnnouncementAnalyticsEvent.VIEWED)
        val dismissedKey = AnnouncementAnalyticsTracker.dedupKey("ann_1", AnnouncementAnalyticsEvent.DISMISSED)

        assertTrue(AnnouncementAnalyticsTracker.shouldRecordOnce("ann_1", AnnouncementAnalyticsEvent.DELIVERED, emptySet()))
        assertFalse(AnnouncementAnalyticsTracker.shouldRecordOnce("ann_1", AnnouncementAnalyticsEvent.DELIVERED, setOf(deliveredKey)))
        assertTrue(AnnouncementAnalyticsTracker.shouldRecordOnce("ann_1", AnnouncementAnalyticsEvent.VIEWED, setOf(deliveredKey)))
        assertTrue(AnnouncementAnalyticsTracker.shouldRecordOnce("ann_1", AnnouncementAnalyticsEvent.DISMISSED, setOf(deliveredKey, viewedKey)))
        assertFalse(AnnouncementAnalyticsTracker.shouldRecordOnce("ann_1", AnnouncementAnalyticsEvent.DISMISSED, setOf(deliveredKey, viewedKey, dismissedKey)))
    }
}
