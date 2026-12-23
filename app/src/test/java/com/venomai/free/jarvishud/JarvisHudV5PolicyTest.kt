package com.venomai.free.jarvishud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisHudV5PolicyTest {

    @Test
    fun strictTriggerPolicy_allowsOnlyExactThreeTools() {
        assertEquals(JarvisHudV5Trigger.DEEP_PHONE_SCAN, JarvisHudV5Policy.resolveStrictTriggerForTool("deep_phone_scan"))
        assertEquals(JarvisHudV5Trigger.WEB_SEARCH, JarvisHudV5Policy.resolveStrictTriggerForTool("web_search_tool"))
        assertEquals(JarvisHudV5Trigger.EXACT_LOCATION, JarvisHudV5Policy.resolveStrictTriggerForTool("get_exact_location"))

        // Everything else MUST return null
        assertNull(JarvisHudV5Policy.resolveStrictTriggerForTool("set_torch"))
        assertNull(JarvisHudV5Policy.resolveStrictTriggerForTool("open_app"))
        assertNull(JarvisHudV5Policy.resolveStrictTriggerForTool("play_youtube"))
        assertNull(JarvisHudV5Policy.resolveStrictTriggerForTool("find_manage_file"))
        assertNull(JarvisHudV5Policy.resolveStrictTriggerForTool("game_mode_vision"))
        assertFalse(JarvisHudV5Policy.isStrictV5Tool("set_volume"))
        assertTrue(JarvisHudV5Policy.isStrictV5Tool("get_exact_location"))
    }

    @Test
    fun voiceTriggerMatcher_detectsOnlyThreeTriggers() {
        assertEquals(JarvisHudV5Trigger.DEEP_PHONE_SCAN, JarvisHudV5Policy.resolveStrictTriggerForVoice("Phone deeply scan karke report do"))
        assertEquals(JarvisHudV5Trigger.WEB_SEARCH, JarvisHudV5Policy.resolveStrictTriggerForVoice("India ka prime minister kaun hai"))
        assertEquals(JarvisHudV5Trigger.EXACT_LOCATION, JarvisHudV5Policy.resolveStrictTriggerForVoice("Main abhi kahan hoon"))
        assertNull(JarvisHudV5Policy.resolveStrictTriggerForVoice("Torch on karo"))
    }

    @Test
    fun normalizeHudGalleryUrls_keepsUniqueSafeHttpsCappedAtFive() {
        val raw = listOf(
            "http://insecure.example.com/1.jpg",
            "https://upload.wikimedia.org/commons-logo.png",
            "https://cdn.example.com/a.jpg?size=small",
            "https://cdn.example.com/a.jpg?size=large",
            "https://cdn.example.com/b.jpg",
            "https://cdn.example.com/c.jpg",
            "https://cdn.example.com/d.jpg",
            "https://cdn.example.com/e.jpg",
            "https://cdn.example.com/f.jpg"
        )
        val cleaned = JarvisHudV5Policy.normalizeHudGalleryUrls(raw)
        assertEquals(5, cleaned.size)
        assertEquals("https://cdn.example.com/a.jpg?size=small", cleaned.first())
        assertTrue(cleaned.all { it.startsWith("https://") })
    }

    @Test
    fun cleanWebSummaryForHud_stripsBoilerplateAndKeepsBullets() {
        val raw = """
            Web search logged for India PM
            ## Narendra Modi is the Prime Minister of India.
            - Serving since May 2014
            - Represents Varanasi constituency
            Status: OK
        """.trimIndent()
        val parsed = JarvisHudV5Policy.cleanWebSummaryForHud(raw)
        assertEquals("Narendra Modi is the Prime Minister of India.", parsed.headline)
        assertEquals(2, parsed.bullets.size)
        assertFalse(parsed.headline.contains("logged", ignoreCase = true))
    }

    @Test
    fun deepScanChecklist_computesDerivedHealthScore() {
        val allDoneNoWarnings = JarvisHudV5Policy.DEFAULT_SCAN_STAGES.map { it.copy(completed = true, hasWarning = false) }
        assertEquals(100, JarvisHudV5Policy.computeHealthScore(allDoneNoWarnings))

        val twoWarnings = JarvisHudV5Policy.DEFAULT_SCAN_STAGES.mapIndexed { idx, s ->
            s.copy(completed = true, hasWarning = idx < 2)
        }
        assertEquals(84, JarvisHudV5Policy.computeHealthScore(twoWarnings))
        assertEquals(0, JarvisHudV5Policy.computeHealthScore(JarvisHudV5Policy.DEFAULT_SCAN_STAGES))
    }

    @Test
    fun `smart dismiss holds while speaking or work active and releases once both finish`() {
        assertTrue(JarvisHudV5Policy.shouldHoldHudVisible(isAiSpeaking = true, isWorkActive = false, holdElapsedMs = 2_000L))
        assertTrue(JarvisHudV5Policy.shouldHoldHudVisible(isAiSpeaking = false, isWorkActive = true, holdElapsedMs = 5_000L))
        assertTrue(JarvisHudV5Policy.shouldHoldHudVisible(isAiSpeaking = true, isWorkActive = true, holdElapsedMs = 10_000L))
        assertFalse(JarvisHudV5Policy.shouldHoldHudVisible(isAiSpeaking = false, isWorkActive = false, holdElapsedMs = 2_000L))
        assertFalse(JarvisHudV5Policy.shouldHoldHudVisible(isAiSpeaking = true, isWorkActive = true, holdElapsedMs = 60_000L))
    }
}
