package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsePlaybackControllerTest {

    private fun makePcm(seed: Int, size: Int = 128): ByteArray {
        return ByteArray(size) { idx -> ((idx * 17 + seed * 31) and 0xFF).toByte() }
    }

    @Test
    fun test01_singleResponseEventPlaysExactlyOnce() {
        var playedCount = 0
        var completionCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = {},
            clearBargeInGate = {}
        )
        controller.beginSession(1L)

        val r1 = controller.enqueueAudioChunk(1L, "s1-r1", 0, makePcm(1))
        val r2 = controller.enqueueAudioChunk(1L, "s1-r1", 1, makePcm(2))
        val done = controller.markResponseCompleted(1L, "s1-r1") { completionCount++ }

        assertEquals(PlaybackDispatchResult.PLAYED, r1)
        assertEquals(PlaybackDispatchResult.PLAYED, r2)
        assertTrue(done)
        assertEquals(2, playedCount)
        assertEquals(1, completionCount)
    }

    @Test
    fun test02_duplicateCallbacksDoNotRepeatResponse() {
        var playedCount = 0
        var completionCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = {},
            clearBargeInGate = {}
        )
        controller.beginSession(1L)

        val chunk = makePcm(5)
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, chunk))
        // Duplicate callback with same chunkIndex
        assertEquals(PlaybackDispatchResult.REJECTED_DUPLICATE_CHUNK, controller.enqueueAudioChunk(1L, "s1-r1", 0, chunk))
        // Duplicate callback with identical audio frame content
        assertEquals(PlaybackDispatchResult.REJECTED_DUPLICATE_CHUNK, controller.enqueueAudioChunk(1L, "s1-r1", 1, chunk))

        assertTrue(controller.markResponseCompleted(1L, "s1-r1") { completionCount++ })
        // Duplicate completion callback must not fire twice
        assertFalse(controller.markResponseCompleted(1L, "s1-r1") { completionCount++ })

        assertEquals(1, playedCount)
        assertEquals(1, completionCount)
    }

    @Test
    fun test03_duplicatePlaybackAfterCompletionIsRejected() {
        var playedCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = {},
            clearBargeInGate = {}
        )
        controller.beginSession(1L)

        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, makePcm(1)))
        controller.markResponseCompleted(1L, "s1-r1")

        // Late or replayed chunk for already completed response must be rejected
        assertEquals(
            PlaybackDispatchResult.REJECTED_RESPONSE_ALREADY_FINALIZED,
            controller.enqueueAudioChunk(1L, "s1-r1", 1, makePcm(2))
        )
        assertEquals(1, playedCount)
    }

    @Test
    fun test04_multipleGenuineConsecutiveResponsesPlayNormally() {
        var playedCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = {},
            clearBargeInGate = {}
        )
        controller.beginSession(1L)

        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, makePcm(1)))
        controller.markResponseCompleted(1L, "s1-r1")

        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r2", 0, makePcm(2)))
        controller.markResponseCompleted(1L, "s1-r2")

        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r3", 0, makePcm(3)))
        controller.markResponseCompleted(1L, "s1-r3")

        assertEquals(3, playedCount)
    }

    @Test
    fun test05_separateGenuineResponsesWithSameContentAreNotBlocked() {
        var playedCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = {},
            clearBargeInGate = {}
        )
        controller.beginSession(1L)

        val sameGreetingPcm = makePcm(42)
        // User asks "Hello" first time -> s1-r1
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, sameGreetingPcm))
        controller.markResponseCompleted(1L, "s1-r1")

        // User genuinely asks "Hello" again -> new response ID s1-r2 must play normally
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r2", 0, sameGreetingPcm))
        controller.markResponseCompleted(1L, "s1-r2")

        assertEquals(2, playedCount)
    }

    @Test
    fun test06_oldCallbacksDoNotAffectNewResponse() {
        var playedCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = {},
            clearBargeInGate = {}
        )
        controller.beginSession(1L)

        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, makePcm(1)))
        // New response arrives before old completed -> old is finalized
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r2", 0, makePcm(2)))
        // Stale chunk from s1-r1 must be rejected and not disturb s1-r2
        assertEquals(
            PlaybackDispatchResult.REJECTED_RESPONSE_ALREADY_FINALIZED,
            controller.enqueueAudioChunk(1L, "s1-r1", 1, makePcm(3))
        )
        assertEquals("s1-r2", controller.currentResponseId())
        assertEquals(2, playedCount)
    }

    @Test
    fun test07_completedResponseDoesNotReplayAfterReconnect() {
        var playedCount = 0
        var flushCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = { flushCount++ },
            clearBargeInGate = {}
        )
        controller.beginSession(1L)
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, makePcm(1)))
        controller.markResponseCompleted(1L, "s1-r1")

        // Reconnect starts session 2
        controller.beginSession(2L)
        // Old session 1 event rejected
        assertEquals(
            PlaybackDispatchResult.REJECTED_STALE_SESSION,
            controller.enqueueAudioChunk(1L, "s1-r1", 1, makePcm(2))
        )
        // Even if same responseId is somehow re-emitted under session 2, it is finalized
        assertEquals(
            PlaybackDispatchResult.REJECTED_RESPONSE_ALREADY_FINALIZED,
            controller.enqueueAudioChunk(2L, "s1-r1", 0, makePcm(1))
        )
        assertTrue(flushCount >= 2)
        assertEquals(1, playedCount)
    }

    @Test
    fun test08_cancelledResponseAfterUserInterruptionDoesNotRestart() {
        var playedCount = 0
        var flushCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = { flushCount++ },
            clearBargeInGate = {}
        )
        controller.beginSession(1L)
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, makePcm(1)))

        assertTrue(controller.cancelActiveResponse(1L, "s1-r1", "user_barge_in"))
        assertEquals(ResponsePlaybackState.CANCELLED, controller.currentState())
        assertEquals(
            PlaybackDispatchResult.REJECTED_RESPONSE_ALREADY_FINALIZED,
            controller.enqueueAudioChunk(1L, "s1-r1", 1, makePcm(2))
        )
        assertEquals(1, playedCount)
        assertTrue(flushCount >= 1)
    }

    @Test
    fun test09_emptyOrTextOnlyEventsNeverTriggerPlayback() {
        var playedCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { playedCount++; true },
            flushAudioEngine = {},
            clearBargeInGate = {}
        )
        controller.beginSession(1L)

        // Empty audio payload rejected; text/transcript updates never call enqueueAudioChunk
        assertEquals(PlaybackDispatchResult.REJECTED_EMPTY_AUDIO, controller.enqueueAudioChunk(1L, "s1-r1", 0, ByteArray(0)))
        assertEquals(0, playedCount)
    }

    @Test
    fun test10_rapidIncomingEventsDoNotCreateOverlappingDuplicatePlayback() {
        val playedChunks = mutableListOf<Int>()
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = { bytes -> playedChunks.add(bytes[0].toInt()); true },
            flushAudioEngine = {},
            clearBargeInGate = {}
        )
        controller.beginSession(1L)

        val c0 = makePcm(10)
        val c1 = makePcm(11)
        val c2 = makePcm(12)

        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, c0))
        assertEquals(PlaybackDispatchResult.REJECTED_DUPLICATE_CHUNK, controller.enqueueAudioChunk(1L, "s1-r1", 0, c0))
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 1, c1))
        assertEquals(PlaybackDispatchResult.REJECTED_DUPLICATE_CHUNK, controller.enqueueAudioChunk(1L, "s1-r1", 1, c1))
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 2, c2))

        assertEquals(3, playedChunks.size)
    }

    @Test
    fun test11_newResponseAfterLocalBargeInAutoClearsGateAndPlaysImmediately() {
        var bargeInGateHeld = false
        var playedCount = 0
        val controller = ResponsePlaybackController(
            enqueueToAudioEngine = {
                if (bargeInGateHeld) return@ResponsePlaybackController false
                playedCount++
                true
            },
            flushAudioEngine = {},
            clearBargeInGate = { bargeInGateHeld = false }
        )
        controller.beginSession(1L)
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r1", 0, makePcm(1)))

        // Simulate local barge-in cancelling s1-r1 and activating bargeInHoldUntilMs
        bargeInGateHeld = true
        assertTrue(controller.cancelActiveResponse(1L, "s1-r1", "user_barge_in"))

        // Late chunk from cancelled s1-r1 must still be rejected
        assertEquals(
            PlaybackDispatchResult.REJECTED_RESPONSE_ALREADY_FINALIZED,
            controller.enqueueAudioChunk(1L, "s1-r1", 1, makePcm(2))
        )

        // Brand-new response s1-r2 arrives while bargeInGateHeld is still true -> must auto-clear gate and play!
        assertEquals(PlaybackDispatchResult.PLAYED, controller.enqueueAudioChunk(1L, "s1-r2", 0, makePcm(3)))
        assertFalse(bargeInGateHeld)
        assertEquals(2, playedCount)
    }
}
