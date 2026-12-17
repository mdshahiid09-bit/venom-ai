package com.venomai.free

import com.venomai.free.data.remote.AnnouncementEvaluator
import com.venomai.free.data.remote.DismissedAnnouncementRecord
import com.venomai.free.data.remote.RemoteAnnouncement
import com.venomai.free.data.remote.RtdbPayloadMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementImagePopupTest {

    @Test
    fun parsePublicRootMap_preservesImageOnlyAnnouncementsAndAliases() {
        val sampleDataUri = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
        val raw = mapOf(
            "announcements" to mapOf(
                "img_https" to mapOf(
                    "active" to true,
                    "imageUrl" to "https://venom-ai-pro.web.app/posters/promo.jpg"
                ),
                "img_data_alias" to mapOf(
                    "active" to true,
                    "posterUrl" to sampleDataUri
                )
            )
        )

        val snap = RtdbPayloadMapper.parsePublicRootMap(raw, syncedAtMs = 1000L)
        assertEquals(2, snap.announcements.size)
        assertTrue(snap.announcements.any { it.id == "img_https" && it.imageUrl.startsWith("https://") })
        assertTrue(snap.announcements.any { it.id == "img_data_alias" && it.imageUrl == sampleDataUri })
    }

    @Test
    fun imagePopupAnnouncement_alwaysShowsOnEveryAppOpen() {
        val ann = RemoteAnnouncement(
            id = "poster_1",
            active = true,
            imageUrl = "https://venom-ai-pro.web.app/posters/eid.png",
            dismissPolicy = "once",
            reshowOnEveryOpen = false
        )
        assertEquals("every_open", AnnouncementEvaluator.effectiveDismissPolicy(ann))

        // Even if previously persisted as dismissed, a fresh app open (empty sessionDismissedKeys) MUST show it
        val persisted = mapOf(
            "poster_1" to DismissedAnnouncementRecord(
                id = "poster_1",
                dismissPolicy = "once",
                reshowVersion = 1,
                dismissedAtMs = 1000L,
                dismissedDate = "2026-12-17"
            )
        )
        val queueOnFreshOpen = AnnouncementEvaluator.selectActiveAnnouncementQueue(
            announcements = listOf(ann),
            announcementsEnabled = true,
            hasPaidAccess = false,
            serverTimeOffsetMs = 0L,
            persistedRecords = persisted,
            sessionDismissedKeys = emptySet(),
            localNowMs = 2000L
        )
        assertEquals(1, queueOnFreshOpen.size)

        // After dismissing during this session, it stays closed until next app open
        val queueAfterSessionDismiss = AnnouncementEvaluator.selectActiveAnnouncementQueue(
            announcements = listOf(ann),
            announcementsEnabled = true,
            hasPaidAccess = false,
            serverTimeOffsetMs = 0L,
            persistedRecords = persisted,
            sessionDismissedKeys = setOf(AnnouncementEvaluator.sessionKey(ann)),
            localNowMs = 2000L
        )
        assertTrue(queueAfterSessionDismiss.isEmpty())
    }

    @Test
    fun isValidAnnouncementImageSource_acceptsHttpsAndBase64DataUri() {
        val dataUri = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsL"
        assertTrue(AnnouncementEvaluator.isValidAnnouncementImageSource("https://cdn.example.com/a.webp"))
        assertTrue(AnnouncementEvaluator.isValidAnnouncementImageSource(dataUri))
        assertFalse(AnnouncementEvaluator.isValidAnnouncementImageSource("javascript:alert(1)"))
        assertFalse(AnnouncementEvaluator.isValidAnnouncementImageSource("data:text/html;base64,PGgxPkhlbGxvPC9oMT4="))
    }
}
