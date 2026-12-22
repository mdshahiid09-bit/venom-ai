package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveModelCapabilitiesTest {

    @Test
    fun defaultProductionModelIsGeminiLive1() {
        assertEquals("gemini-live-1", LiveModelCapabilities.DEFAULT_PRODUCTION_MODEL_ID)
        val caps = LiveModelCapabilities.resolve(null)
        assertEquals("gemini-live-1", caps.modelId)
        assertTrue(caps.isDefaultProduction)
        assertTrue(caps.supportsNativeTelephonyVad)
        assertFalse(caps.supportsClientContentModelRole)
        assertFalse(caps.supportsInitialHistoryInClientContent)
        assertFalse(caps.allowAffectiveDialog)
        assertFalse(LiveModelCapabilities.shouldIncludeAffectiveDialog("gemini-live-1"))
        assertNull(LiveModelCapabilities.resolveThinkingConfigMap("gemini-live-1"))
        assertEquals(ToolBehaviorMode.BLOCKING_ALLOWED, LiveModelCapabilities.toolBehaviorMode("gemini-live-1"))
        assertEquals("user", LiveModelCapabilities.sanitizeClientContentRole("gemini-live-1", "model"))
        assertEquals("user", LiveModelCapabilities.sanitizeClientContentRole("gemini-live-1", "user"))
    }

    @Test
    fun gemini4LiveFastDefaultVsDeeperThinkingRules() {
        val caps = LiveModelCapabilities.resolve("gemini-4-live")
        assertTrue(caps.supportsProactiveVideo)
        assertTrue(caps.supportsContextUpdate)
        assertTrue(caps.tracksInteractionStatus)
        assertFalse(caps.supportsThinkingBudget)
        assertFalse(LiveModelCapabilities.shouldIncludeAffectiveDialog("gemini-4-live"))

        // Fast default mode omits thinkingLevel and allows blocking tools
        assertNull(LiveModelCapabilities.resolveThinkingConfigMap("gemini-4-live", null))
        assertEquals(ToolBehaviorMode.BLOCKING_ALLOWED, LiveModelCapabilities.toolBehaviorMode("gemini-4-live", null))

        // MINIMAL stays blocking-allowed and emits MINIMAL
        assertEquals(
            mapOf("thinkingLevel" to "MINIMAL"),
            LiveModelCapabilities.resolveThinkingConfigMap("gemini-4-live", LiveThinkingLevel.MINIMAL)
        )
        assertFalse(LiveModelCapabilities.requiresNonBlockingTools("gemini-4-live", LiveThinkingLevel.MINIMAL))

        // Deeper thinking modes (LOW / MEDIUM / HIGH) enforce NON_BLOCKING and never send thinkingBudget or XHIGH
        listOf(LiveThinkingLevel.LOW, LiveThinkingLevel.MEDIUM, LiveThinkingLevel.HIGH).forEach { lvl ->
            val cfg = LiveModelCapabilities.resolveThinkingConfigMap("gemini-4-live", lvl)
            assertEquals(mapOf("thinkingLevel" to lvl.wireValue), cfg)
            assertFalse(cfg!!.containsKey("thinkingBudget"))
            assertTrue(LiveModelCapabilities.requiresNonBlockingTools("gemini-4-live", lvl))
        }

        // XHIGH is rejected safely
        assertNull(LiveThinkingLevel.fromWireOrNull("XHIGH"))
        assertNull(LiveModelCapabilities.resolveThinkingConfigMap("gemini-4-live", LiveThinkingLevel.fromWireOrNull("XHIGH")))

        // Proactive video + contextUpdate enabled strictly for Gemini 4 Live
        assertTrue(LiveModelCapabilities.shouldIncludeProactiveVideo("gemini-4-live", cameraOrScreenFeedActive = true))
        assertFalse(LiveModelCapabilities.shouldIncludeProactiveVideo("gemini-4-live", cameraOrScreenFeedActive = false))
        assertTrue(LiveModelCapabilities.shouldSendContextUpdate("gemini-4-live"))
        assertFalse(LiveModelCapabilities.shouldSendContextUpdate("gemini-live-1"))
    }

    @Test
    fun geminiLiveDuplex1MarksEnglishOptimizationAndVision() {
        val caps = LiveModelCapabilities.resolve("gemini-live-duplex-1")
        assertTrue(caps.supportsFullDuplexVision1Fps)
        assertTrue(caps.optimizedForEnglishOnly)
        assertFalse(caps.allowAffectiveDialog)
        assertNull(LiveModelCapabilities.resolveThinkingConfigMap("gemini-live-duplex-1"))
        assertEquals(ToolBehaviorMode.BLOCKING_ALLOWED, LiveModelCapabilities.toolBehaviorMode("gemini-live-duplex-1"))
        assertTrue(caps.supportedLanguagesSummary.contains("English"))
        assertTrue(caps.supportedLanguagesSummary.contains("70+"))
    }

    @Test
    fun gemini38LiveOmitsThinkingConfigCompletely() {
        val caps = LiveModelCapabilities.resolve("gemini-3.8-live")
        assertFalse(caps.allowAffectiveDialog)
        assertTrue(caps.supportsNativeTelephonyVad)
        assertTrue(caps.allowedThinkingLevels.isEmpty())
        assertNull(LiveModelCapabilities.resolveThinkingConfigMap("gemini-3.8-live", LiveThinkingLevel.HIGH))
        assertFalse(LiveModelCapabilities.requiresNonBlockingTools("gemini-3.8-live"))
        assertFalse(LiveModelCapabilities.shouldIncludeProactiveVideo("gemini-3.8-live", true))
    }

    @Test
    fun gemini38ExtendedThinkingRejectsMinimalAndForcesNonBlocking() {
        val caps = LiveModelCapabilities.resolve("gemini-3.8-live-extended-thinking")
        assertFalse(caps.allowAffectiveDialog)
        assertFalse(LiveThinkingLevel.MINIMAL in caps.allowedThinkingLevels)
        assertTrue(caps.requiresNonBlockingToolsAlways)
        assertTrue(caps.tracksInteractionStatus)

        // Requesting MINIMAL must fall back safely to LOW
        assertEquals(
            mapOf("thinkingLevel" to "LOW"),
            LiveModelCapabilities.resolveThinkingConfigMap("gemini-3.8-live-extended-thinking", LiveThinkingLevel.MINIMAL)
        )
        assertEquals(
            mapOf("thinkingLevel" to "HIGH"),
            LiveModelCapabilities.resolveThinkingConfigMap("gemini-3.8-live-extended-thinking", LiveThinkingLevel.HIGH)
        )
        assertTrue(LiveModelCapabilities.requiresNonBlockingTools("gemini-3.8-live-extended-thinking", null))
    }

    @Test
    fun nativeVadOverrideGuardAndAllFiveOmitAffectiveDialog() {
        LiveModelCapabilities.ALL_FIVE_MODELS.forEach { caps ->
            assertFalse("Affective dialog must be omitted for ${caps.modelId}", LiveModelCapabilities.shouldIncludeAffectiveDialog(caps.modelId))
            assertFalse("Client VAD overrides must be omitted by default for ${caps.modelId}", LiveModelCapabilities.shouldSendClientVadOverrides(caps.modelId, explicitUserAdvancedOverride = false))
            assertTrue("Explicit advanced VAD override allowed for ${caps.modelId}", LiveModelCapabilities.shouldSendClientVadOverrides(caps.modelId, explicitUserAdvancedOverride = true))
            assertFalse("Compat mode must always omit VAD overrides for ${caps.modelId}", LiveModelCapabilities.shouldSendClientVadOverrides(caps.modelId, explicitUserAdvancedOverride = true, compatSetupMode = true))
            assertEquals("user", LiveModelCapabilities.sanitizeClientContentRole(caps.modelId, "model"))
        }
        assertTrue(LiveModelCapabilities.isInteractionInProgress("IN_PROGRESS"))
        assertTrue(LiveModelCapabilities.isInteractionInProgress("TOOL_CALL_IN_PROGRESS"))
        assertTrue(LiveModelCapabilities.isInteractionDone("COMPLETED"))
        assertTrue(LiveModelCapabilities.isInteractionDone(null))
        assertEquals(10, LiveModelCapabilities.computeHybridEndHangFrames(frameDurationMs = 40, userVadSilenceMs = 400))
    }
}
