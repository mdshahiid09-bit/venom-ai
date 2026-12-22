package com.venomai.free.data.live

import com.venomai.free.automation.PomodoroOverlayMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveInterruptGuardTest {

    @Test
    fun normalTurnFlowsGenerationCompleteThenTurnComplete() {
        val guard = LiveInterruptGuard()
        assertEquals(0L, guard.currentTurnGeneration())

        guard.onModelOutputStarted()
        assertTrue(guard.isModelGenerating())

        guard.onGenerationComplete()
        assertFalse(guard.isModelGenerating())

        val flushed = guard.onTurnComplete()
        assertTrue(flushed.isEmpty())
        assertEquals(1L, guard.currentTurnGeneration())
        assertFalse(guard.isAwaitingPostInterruptReply())
    }

    @Test
    fun interruptedTurnCancelsPendingToolsAndArmsOneShotWatchdog() {
        val guard = LiveInterruptGuard(postInterruptWatchdogTimeoutMs = 4_000L)
        guard.onModelOutputStarted()
        guard.onToolCallsReceived(listOf("call_1", "call_2"))

        val canceled = guard.onInterrupted(nowMs = 10_000L)
        assertEquals(listOf("call_1", "call_2"), canceled)
        assertTrue(guard.isToolCallCanceled("call_1"))
        assertTrue(guard.isToolCallCanceled("call_2"))
        assertFalse(guard.isModelGenerating())
        assertTrue(guard.isAwaitingPostInterruptReply())
        assertEquals(1L, guard.currentTurnGeneration())

        // Too early
        assertFalse(guard.checkPostInterruptWatchdog(nowMs = 13_999L))
        // Fires ONCE at 4,000ms
        assertTrue(guard.checkPostInterruptWatchdog(nowMs = 14_000L))
        assertFalse(guard.checkPostInterruptWatchdog(nowMs = 15_000L))

        // New output clears watchdog state
        guard.onModelOutputStarted()
        assertFalse(guard.isAwaitingPostInterruptReply())
    }

    @Test
    fun toolCallCancellationFiltersStaleIdsWithoutAffectingOthers() {
        val guard = LiveInterruptGuard()
        guard.onToolCallsReceived(listOf("t1", "t2", "t3"))
        val cleaned = guard.onToolCallCancellation(listOf(" t2 ", "t2", ""))
        assertEquals(listOf("t2"), cleaned)
        assertFalse(guard.isToolCallCanceled("t1"))
        assertTrue(guard.isToolCallCanceled("t2"))
        assertFalse(guard.isToolCallCanceled("t3"))
    }

    @Test
    fun midTurnSpokenDirectiveQueuesAndFlushesOnlyAfterTurnComplete() {
        val guard = LiveInterruptGuard()
        assertFalse(guard.queueSpokenDirectiveIfGenerating("Immediate when idle"))

        guard.onModelOutputStarted()
        assertTrue(guard.queueSpokenDirectiveIfGenerating("Wait until done"))
        assertTrue(guard.queueSpokenDirectiveIfGenerating("Second directive"))

        val drained = guard.onTurnComplete()
        assertEquals(listOf("Wait until done", "Second directive"), drained)
        assertTrue(guard.onTurnComplete().isEmpty())
    }

    @Test
    fun standaloneStopDetectionHandlesEnglishHinglishAndDevanagariOnly() {
        assertTrue(LiveInterruptGuard.isStandaloneStopUtterance("ruko"))
        assertTrue(LiveInterruptGuard.isStandaloneStopUtterance("Stop!"))
        assertTrue(LiveInterruptGuard.isStandaloneStopUtterance("arey abhi ruk jao"))
        assertTrue(LiveInterruptGuard.isStandaloneStopUtterance("अभी रुक जाओ"))
        assertTrue(LiveInterruptGuard.isStandaloneStopUtterance("ruko ek second"))
        assertFalse(LiveInterruptGuard.isStandaloneStopUtterance("ruko time batao"))
        assertFalse(LiveInterruptGuard.isStandaloneStopUtterance("stop play youtube song"))
        assertFalse(LiveInterruptGuard.isStandaloneStopUtterance("ek kahani sunao"))
    }

    @Test
    fun stopAckCooldownPreventsDuplicateDirectivesForSameUtterance() {
        val guard = LiveInterruptGuard()
        assertTrue(guard.claimStopAckTurn(nowMs = 5_000L))
        assertFalse(guard.claimStopAckTurn(nowMs = 5_600L))
        assertTrue(guard.claimStopAckTurn(nowMs = 7_000L))
    }

    @Test
    fun interruptWindowSurvivesTurnCompleteAndCombinesSplitTranscriptChunks() {
        val guard = LiveInterruptGuard()
        guard.onModelOutputStarted()
        guard.onInterrupted(nowMs = 1_000L)
        // Server emits turnComplete right after interrupted BEFORE final transcript arrives
        guard.onTurnComplete()
        assertTrue(guard.isWithinRecentInterruptWindow(nowMs = 2_500L))
        assertFalse(guard.isWithinRecentInterruptWindow(nowMs = 6_500L))

        assertEquals("Ru", guard.appendInputTranscriptChunk("Ru", nowMs = 2_000L))
        val combined = guard.appendInputTranscriptChunk("ko", nowMs = 2_200L)
        assertEquals("Ruko", combined)
        assertTrue(LiveInterruptGuard.isStandaloneStopUtterance(combined))
        assertTrue(guard.claimStopAckTurn(nowMs = 2_200L))
        assertFalse(guard.isWithinRecentInterruptWindow(nowMs = 2_300L))
    }

    @Test
    fun pomodoroCompletionGreetingIsHinglishAndEmojiFree() {
        val msg = PomodoroOverlayMath.COMPLETION_MESSAGE
        assertTrue(msg.contains("ho gaya"))
        assertTrue(msg.contains("break le lo"))
        assertTrue(PomodoroOverlayMath.hasNoEmojiOrPictograph(msg))
    }
}
