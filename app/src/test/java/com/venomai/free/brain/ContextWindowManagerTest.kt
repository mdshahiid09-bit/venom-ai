package com.venomai.free.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ContextWindowManagerTest {

    @Before
    fun setUp() {
        ContextWindowManager.forgetAndStartFresh()
    }

    @Test
    fun liveWindowKeepsLastEightTurnsWithoutMutatingLiveText() {
        val turns = (1..13).map { "User: Turn $it" } + "User: OTP mera 482910 hai"
        val compacted = ContextWindowManager.compactLiveConversationTurns(turns, isTightTpm = false)
        assertEquals(9, compacted.size)
        assertTrue(compacted.first().startsWith("System: [Earlier Session Summary]"))
        assertEquals("User: OTP mera 482910 hai", compacted.last())
    }

    @Test
    fun privacyRedactionHandlesHinglishAndPreservesPinLocation() {
        assertFalse(ContextWindowManager.redactSensitiveText("password hai Abc@123").contains("Abc@123"))
        assertFalse(ContextWindowManager.redactSensitiveText("OTP mera 482910 hai").contains("482910"))
        assertEquals("pin location bhejo", ContextWindowManager.redactSensitiveText("pin location bhejo"))
        assertFalse(ContextWindowManager.redactSensitiveText("card 4111 2222 3333 4444").contains("4111"))
    }

    @Test
    fun resumptionHandleClearsOnModelChangeAndFallbacksOnlyOnce() {
        ContextWindowManager.prepareSessionResumptionContext("keyA", "gemini-live-1")
        ContextWindowManager.saveSessionResumptionHandle("h1", nowMs = 1000L)
        assertEquals("h1", ContextWindowManager.getValidSessionResumptionHandle(nowMs = 2000L))
        assertTrue(ContextWindowManager.consumeHandleRejectionFallback())
        assertNull(ContextWindowManager.getValidSessionResumptionHandle(nowMs = 3000L))
        assertFalse(ContextWindowManager.consumeHandleRejectionFallback())

        ContextWindowManager.saveSessionResumptionHandle("h2", nowMs = 4000L)
        ContextWindowManager.prepareSessionResumptionContext("keyA", "gemini-4-live")
        assertNull(ContextWindowManager.getValidSessionResumptionHandle(nowMs = 5000L))
    }

    @Test
    fun normalSetupPromptIsNeverTruncated() {
        val hugeBody = "X".repeat(25_000)
        val assembled = ContextWindowManager.assembleSetupPrompt("GF", "CORE", hugeBody, isTightTpm = false)
        assertEquals(25_006, assembled.length)
    }

    @Test
    fun toolTruncationKeepsBothHeadAndTailAndExpandsForSearch() {
        val payload = "HEAD_MARKER_" + "M".repeat(9000) + "_TAIL_ERROR_MARKER"
        val defaultTrim = ContextWindowManager.truncateToolResult(payload, "get_battery")
        assertTrue(defaultTrim.contains("HEAD_MARKER_"))
        assertTrue(defaultTrim.contains("_TAIL_ERROR_MARKER"))
        assertTrue(defaultTrim.length <= ContextWindowManager.DEFAULT_TOOL_RESULT_CHARS)

        val searchTrim = ContextWindowManager.truncateToolResult(payload, "web_search_tool")
        assertTrue(searchTrim.length > defaultTrim.length)
        assertTrue(searchTrim.contains("_TAIL_ERROR_MARKER"))
    }

    @Test
    fun usageMeterUsesActualTriggerTokensBudget() {
        ContextWindowManager.updateTriggerTokenBudget(20_000L)
        ContextWindowManager.recordServerUsageMetadata(totalTokens = 10_000)
        assertEquals(50, ContextWindowManager.stats.value.utilizationPercent)
    }

    @Test
    fun goAwayParserExtractsSeconds() {
        assertEquals(30L, ContextWindowManager.parseGoAwaySeconds("30s"))
        assertEquals(5L, ContextWindowManager.parseGoAwaySeconds("5.8s"))
        assertEquals(0L, ContextWindowManager.parseGoAwaySeconds(null))
    }
}
