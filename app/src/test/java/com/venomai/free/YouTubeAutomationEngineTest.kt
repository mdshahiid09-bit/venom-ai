package com.venomai.free

import com.venomai.free.data.model.PlanEntitlements
import com.venomai.free.data.model.PlanTier
import com.venomai.free.youtube.TrackedYouTubeChannel
import com.venomai.free.youtube.YouTubeAutomationEngine
import com.venomai.free.youtube.YouTubeVideoSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAutomationEngineTest {

    @Test
    fun normalizeHandleOrId_handlesHandlesUrlsAndChannelIds() {
        assertEquals("@VenomAiOfficial", YouTubeAutomationEngine.normalizeHandleOrId("@VenomAiOfficial"))
        assertEquals("@VenomAiOfficial", YouTubeAutomationEngine.normalizeHandleOrId("https://www.youtube.com/@VenomAiOfficial/videos"))
        assertEquals("@ShahidTech", YouTubeAutomationEngine.normalizeHandleOrId("ShahidTech"))
        assertEquals("UC1234567890abcdefghij", YouTubeAutomationEngine.normalizeHandleOrId("UC1234567890abcdefghij"))
        assertEquals("UC1234567890abcdefghij", YouTubeAutomationEngine.normalizeHandleOrId("https://youtube.com/channel/UC1234567890abcdefghij"))
    }

    @Test
    fun detectMonitorEvents_catchesNewUploadViralSpikeAndMilestone() {
        val prev = TrackedYouTubeChannel(
            channelId = "UC_TEST_1234567890123456",
            handle = "@TestCreator",
            title = "Test Creator",
            subscriberCount = 990L,
            viewCount = 10_000L,
            lastKnownVideoId = "vid_old",
            lastKnownVideoTitle = "Old Video",
            recentVideos = listOf(
                YouTubeVideoSummary(videoId = "vid_old", title = "Old Video", viewCount = 1_000L)
            )
        )
        val fresh = prev.copy(
            subscriberCount = 1_050L,
            viewCount = 12_000L,
            lastKnownVideoId = "vid_new",
            lastKnownVideoTitle = "Brand New Launch",
            recentVideos = listOf(
                YouTubeVideoSummary(videoId = "vid_new", title = "Brand New Launch", viewCount = 300L),
                YouTubeVideoSummary(videoId = "vid_old", title = "Old Video", viewCount = 1_800L)
            )
        )

        val events = YouTubeAutomationEngine.detectMonitorEvents(prev, fresh, nowMs = 5000L)
        assertTrue(events.any { it.eventType == "NEW_UPLOAD" && it.videoId == "vid_new" })
        assertTrue(events.any { it.eventType == "VIRAL_SPIKE" && it.videoId == "vid_old" })
        assertTrue(events.any { it.eventType == "MILESTONE" && it.message.contains("1.0K") })
    }

    @Test
    fun formatCompactNumber_formatsCleanly() {
        assertEquals("950", YouTubeAutomationEngine.formatCompactNumber(950L))
        assertEquals("12.5K", YouTubeAutomationEngine.formatCompactNumber(12_500L))
        assertEquals("2.4M", YouTubeAutomationEngine.formatCompactNumber(2_400_000L))
    }

    @Test
    fun isPaidUnlocked_blocksFreeAndAllowsProMax() {
        val freeEnt = PlanEntitlements(
            effectivePlan = PlanTier.FREE,
            isEvaluation = false,
            dailyVoiceSecondsLimit = 3600,
            defaultValidityDays = 0,
            allToolsAllowed = false,
            maxContextTurns = 10,
            maxMemories = 20,
            maxToolsPerTurn = 2,
            maxCustomInstructionChars = 500,
            allowedModelIds = emptySet(),
            allowedVoiceIds = emptySet(),
            allowedOrbIds = emptySet(),
            customInstructionsAllowed = false,
            girlfriendModeAllowed = false,
            futureFeaturesIncluded = false
        )
        val proEnt = freeEnt.copy(effectivePlan = PlanTier.PRO, allToolsAllowed = true)
        assertFalse(YouTubeAutomationEngine.isPaidUnlocked(freeEnt))
        assertTrue(YouTubeAutomationEngine.isPaidUnlocked(proEnt))
    }

    @Test
    fun resolveDefaultTargetChannel_prefersExplicitThenOwnThenFallback() {
        val competitor = TrackedYouTubeChannel(channelId = "UC_COMP", handle = "@Competitor", isOwnChannel = false)
        val own = TrackedYouTubeChannel(channelId = "UC_OWN", handle = "@MyOwnChannel", isOwnChannel = true)
        assertEquals("@Other", YouTubeAutomationEngine.resolveDefaultTargetChannel(listOf(competitor, own), "@MyOwnChannel", "@Other"))
        assertEquals("@MyOwnChannel", YouTubeAutomationEngine.resolveDefaultTargetChannel(listOf(competitor, own), "", ""))
        assertEquals("@Competitor", YouTubeAutomationEngine.resolveDefaultTargetChannel(listOf(competitor), "", ""))
    }
}
