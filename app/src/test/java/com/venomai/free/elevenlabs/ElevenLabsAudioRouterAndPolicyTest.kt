package com.venomai.free.elevenlabs

import com.venomai.free.data.live.LiveAudioPlaybackPolicy
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeSink(
    private val gateCheck: () -> ((Long, VoiceRoute) -> Boolean)
) : RoutedAudioSink {
    val written = mutableListOf<RoutedAudioChunk>()
    var flushCount = 0
    var draining = false

    override fun enqueue(chunk: RoutedAudioChunk): Boolean {
        if (!gateCheck().invoke(chunk.epoch, chunk.source)) {
            return false
        }
        written.add(chunk)
        return true
    }

    override fun pauseAndFlushAudioTrack() {
        flushCount++
    }

    override fun hasPendingAudioToDrain(): Boolean = draining
}

private class FakeStream(
    val epoch: Long,
    val voiceId: String,
    val modelId: String,
    val callbacks: ElevenLabsTurnWebSocket.Callbacks
) : ElevenLabsStreamTransport {
    val sentChunks = mutableListOf<Pair<String, Boolean>>()
    var endOfStreamCount = 0
    var cancelled = false

    override fun sendChunk(textEndingWithSpace: String, flush: Boolean) {
        sentChunks.add(textEndingWithSpace to flush)
    }

    override fun sendEndOfStreamOnce() {
        endOfStreamCount++
    }

    override fun cancel() {
        cancelled = true
    }
}

class ElevenLabsAudioRouterAndPolicyTest {

    @Test
    fun staleEpochIsRejectedAndFlushIncrementsEpochAndCancelsStream() {
        lateinit var router: ElevenLabsAudioRouter
        val streams = mutableListOf<FakeStream>()
        val sink = FakeSink { { ep, src -> router.canWriteUnderSinkLock(ep, src) } }
        router = ElevenLabsAudioRouter(
            sink = sink,
            streamFactory = { ep, v, m, _, cb -> FakeStream(ep, v, m, cb).also { streams += it } },
            jitterBufferBytes = 4
        )
        router.updateConfig(AudioRouterConfig(enabled = true, voiceId = "voice1234", modelId = "eleven_flash_v2_5"))
        val startEpoch = router.currentEpoch()

        router.onOutputTranscriptionFragment("Hello world.")
        assertEquals(1, streams.size)
        val firstStream = streams.first()
        val flushesBefore = sink.flushCount

        // Flush cancels WS immediately and increments epoch
        router.flush("local_barge_in")
        assertTrue(firstStream.cancelled)
        assertTrue(router.currentEpoch() > startEpoch)
        assertEquals(flushesBefore + 1, sink.flushCount)
        assertFalse(router.canWriteUnderSinkLock(startEpoch, VoiceRoute.ELEVEN))

        // Late callback from old socket must be dropped
        firstStream.callbacks.onAudioChunk(startEpoch, byteArrayOf(1, 2, 3, 4, 5, 6))
        assertTrue(sink.written.isEmpty())
    }

    @Test
    fun elevenTurnNeverAcceptsGeminiPcm() {
        lateinit var router: ElevenLabsAudioRouter
        val sink = FakeSink { { ep, src -> router.canWriteUnderSinkLock(ep, src) } }
        router = ElevenLabsAudioRouter(
            sink = sink,
            streamFactory = { ep, v, m, _, cb -> FakeStream(ep, v, m, cb) },
            jitterBufferBytes = 4
        )
        router.updateConfig(AudioRouterConfig(enabled = true, voiceId = "voice1234", modelId = "eleven_flash_v2_5"))

        val accepted = router.onGeminiAudioChunk(byteArrayOf(10, 20, 30, 40))
        assertFalse("ELEVEN turn must drop Gemini PCM before sink", accepted)
        assertTrue(sink.written.isEmpty())
    }

    @Test
    fun toggleOrVoiceChangeMidTurnDropsRestOfTurnForBothSources() {
        lateinit var router: ElevenLabsAudioRouter
        val streams = mutableListOf<FakeStream>()
        val sink = FakeSink { { ep, src -> router.canWriteUnderSinkLock(ep, src) } }
        router = ElevenLabsAudioRouter(
            sink = sink,
            streamFactory = { ep, v, m, _, cb -> FakeStream(ep, v, m, cb).also { streams += it } },
            jitterBufferBytes = 4
        )
        router.updateConfig(AudioRouterConfig(enabled = true, voiceId = "voiceA123", modelId = "eleven_flash_v2_5"))
        router.onOutputTranscriptionFragment("First sentence.")
        assertEquals(1, streams.size)

        // Toggle OFF mid-turn -> flush + drop rest of turn (both ELEVEN and GEMINI)
        router.updateConfig(AudioRouterConfig(enabled = false, voiceId = "voiceA123", modelId = "eleven_flash_v2_5"), "toggle_off")
        assertTrue(streams.first().cancelled)
        assertTrue(router.isDropRestOfTurn())
        assertFalse(router.onGeminiAudioChunk(byteArrayOf(1, 2, 3, 4)))
        assertFalse(router.onOutputTranscriptionFragment("More words."))
        assertTrue(sink.written.isEmpty())

        // Turn completes -> next turn uses new choice (GEMINI)
        router.onTurnComplete()
        assertTrue(router.onGeminiAudioChunk(byteArrayOf(5, 6, 7, 8)))
        assertEquals(1, sink.written.size)
        assertEquals(VoiceRoute.GEMINI, sink.written.first().source)
    }

    @Test
    fun oddLengthChunksCarryTrailingByteAndJitterBufferHoldsUntilThreshold() {
        val carry = PcmEvenFrameCarry()
        assertArrayEquals(byteArrayOf(1, 2), carry.align(byteArrayOf(1, 2, 3)))
        assertTrue(carry.hasCarriedByte())
        assertArrayEquals(byteArrayOf(3, 4), carry.align(byteArrayOf(4, 5)))
        assertArrayEquals(byteArrayOf(5, 6), carry.align(byteArrayOf(6)))
        assertFalse(carry.hasCarriedByte())

        lateinit var router: ElevenLabsAudioRouter
        val streams = mutableListOf<FakeStream>()
        val sink = FakeSink { { ep, src -> router.canWriteUnderSinkLock(ep, src) } }
        router = ElevenLabsAudioRouter(
            sink = sink,
            streamFactory = { ep, v, m, _, cb -> FakeStream(ep, v, m, cb).also { streams += it } },
            jitterBufferBytes = 6
        )
        router.updateConfig(AudioRouterConfig(enabled = true, voiceId = "voice1234", modelId = "eleven_flash_v2_5"))
        router.onOutputTranscriptionFragment("Hi.")
        val s = streams.first()

        s.callbacks.onAudioChunk(s.epoch, byteArrayOf(1, 2, 3)) // aligned [1,2], carry 3 -> buffered 2 < 6
        assertTrue(sink.written.isEmpty())
        s.callbacks.onAudioChunk(s.epoch, byteArrayOf(4, 5, 6, 7)) // aligned [3,4,5,6], carry 7 -> buffered 6 >= 6
        assertEquals(1, sink.written.size)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), sink.written.first().pcmBytes)
    }

    @Test
    fun fallbackOffKeepsTurnSilentWithBanner() {
        var lastError: ElevenLabsError? = null
        var fallbackBadge = false
        lateinit var router: ElevenLabsAudioRouter
        val streams = mutableListOf<FakeStream>()
        val sink = FakeSink { { ep, src -> router.canWriteUnderSinkLock(ep, src) } }
        router = ElevenLabsAudioRouter(
            sink = sink,
            streamFactory = { ep, v, m, _, cb -> FakeStream(ep, v, m, cb).also { streams += it } },
            onErrorChanged = { lastError = it },
            onFallbackBadgeChanged = { fallbackBadge = it },
            jitterBufferBytes = 4
        )
        router.updateConfig(
            AudioRouterConfig(enabled = true, voiceId = "voice1234", modelId = "eleven_flash_v2_5", allowGeminiFallback = false)
        )
        router.onGeminiAudioChunk(byteArrayOf(9, 9, 9, 9))
        router.onOutputTranscriptionFragment("Hello.")
        val s = streams.first()
        s.callbacks.onError(
            s.epoch,
            ElevenLabsError(ElevenLabsErrorKind.PAID_PLAN_REQUIRED, 402, "Paid plan required"),
            receivedAnyAudio = false
        )
        assertNotNull(lastError)
        assertEquals(ElevenLabsErrorKind.PAID_PLAN_REQUIRED, lastError?.kind)
        assertFalse(fallbackBadge)
        assertTrue(sink.written.isEmpty())
        // Subsequent Gemini PCM in same failed turn also stays dropped
        assertFalse(router.onGeminiAudioChunk(byteArrayOf(8, 8, 8, 8)))
    }

    @Test
    fun fallbackOnPreAudioReplaysBufferedGeminiPcmAndMidSpeechSwitchesNextTurn() {
        var fallbackBadge = false
        lateinit var router: ElevenLabsAudioRouter
        val streams = mutableListOf<FakeStream>()
        val sink = FakeSink { { ep, src -> router.canWriteUnderSinkLock(ep, src) } }
        router = ElevenLabsAudioRouter(
            sink = sink,
            streamFactory = { ep, v, m, _, cb -> FakeStream(ep, v, m, cb).also { streams += it } },
            onFallbackBadgeChanged = { fallbackBadge = it },
            jitterBufferBytes = 4
        )

        // Case 1: Pre-audio failure replays bounded buffered Gemini PCM
        router.updateConfig(
            AudioRouterConfig(enabled = true, voiceId = "voice1234", modelId = "eleven_flash_v2_5", allowGeminiFallback = true)
        )
        router.onGeminiAudioChunk(byteArrayOf(11, 12, 13, 14))
        router.onOutputTranscriptionFragment("Hello.")
        val s1 = streams.first()
        s1.callbacks.onError(
            s1.epoch,
            ElevenLabsError(ElevenLabsErrorKind.NETWORK, null, "Offline"),
            receivedAnyAudio = false
        )
        assertTrue(fallbackBadge)
        assertEquals(1, sink.written.size)
        assertEquals(VoiceRoute.GEMINI, sink.written.first().source)
        assertArrayEquals(byteArrayOf(11, 12, 13, 14), sink.written.first().pcmBytes)
        router.onTurnComplete()

        // Case 2: Mid-speech failure does NOT replay Gemini; switches NEXT turn to Gemini
        sink.written.clear()
        fallbackBadge = false
        router.onGeminiAudioChunk(byteArrayOf(21, 22, 23, 24))
        router.onOutputTranscriptionFragment("Second turn.")
        val s2 = streams.last()
        s2.callbacks.onAudioChunk(s2.epoch, byteArrayOf(31, 32, 33, 34))
        assertEquals(1, sink.written.size)
        assertEquals(VoiceRoute.ELEVEN, sink.written.first().source)

        s2.callbacks.onError(
            s2.epoch,
            ElevenLabsError(ElevenLabsErrorKind.NETWORK, null, "Dropped mid-speech"),
            receivedAnyAudio = true
        )
        assertTrue(fallbackBadge)
        // Must NOT replay Gemini PCM [21,22,23,24]
        assertEquals(1, sink.written.size)
        assertFalse(router.onGeminiAudioChunk(byteArrayOf(25, 26, 27, 28)))
        router.onTurnComplete()

        // Next turn automatically latches GEMINI
        assertTrue(router.onGeminiAudioChunk(byteArrayOf(41, 42, 43, 44)))
        assertEquals(VoiceRoute.GEMINI, sink.written.last().source)
        assertArrayEquals(byteArrayOf(41, 42, 43, 44), sink.written.last().pcmBytes)
    }

    @Test
    fun boundedFallbackBufferCapsMemoryUsage() {
        val buf = BoundedPcmFallbackBuffer(maxBytes = 10)
        buf.append(byteArrayOf(1, 2, 3, 4, 5, 6))
        buf.append(byteArrayOf(7, 8, 9, 10, 11, 12))
        assertEquals(10, buf.sizeBytes())
        val drained = buf.drainAll()
        assertEquals(2, drained.size)
        assertArrayEquals(byteArrayOf(7, 8, 9, 10), drained[1])
        assertEquals(0, buf.sizeBytes())
    }

    @Test
    fun toggleOffPlaybackPolicyMatchesOriginalBehaviorAndElevenWaitsForDrain() {
        // Toggle OFF: ignores elevenDrainOrBuffering completely
        assertFalse(
            LiveAudioPlaybackPolicy.isActivelyPlaying(
                elevenModeActive = false,
                queueNotEmpty = false,
                elapsedSincePlaybackMs = 500L,
                activeWindowMs = 320L,
                elevenDrainOrBuffering = true
            )
        )
        assertTrue(
            LiveAudioPlaybackPolicy.isActivelyPlaying(
                elevenModeActive = false,
                queueNotEmpty = false,
                elapsedSincePlaybackMs = 200L,
                activeWindowMs = 320L,
                elevenDrainOrBuffering = false
            )
        )
        assertTrue(
            LiveAudioPlaybackPolicy.shouldEmitIdleAmplitudeZero(
                elevenModeActive = false,
                queueIsEmpty = true,
                elevenStillDrainingOrBuffering = true
            )
        )

        // Route ELEVEN: stays speaking & keeps amplitude alive until AudioTrack drains
        assertTrue(
            LiveAudioPlaybackPolicy.isActivelyPlaying(
                elevenModeActive = true,
                queueNotEmpty = false,
                elapsedSincePlaybackMs = 1500L,
                activeWindowMs = 320L,
                elevenDrainOrBuffering = true
            )
        )
        assertFalse(
            LiveAudioPlaybackPolicy.shouldEmitIdleAmplitudeZero(
                elevenModeActive = true,
                queueIsEmpty = true,
                elevenStillDrainingOrBuffering = true
            )
        )
        assertTrue(LiveAudioPlaybackPolicy.hasUnplayedFrames(writtenFrames = 2400L, playbackHeadFrames = 1200L))
        assertFalse(LiveAudioPlaybackPolicy.hasUnplayedFrames(writtenFrames = 2400L, playbackHeadFrames = 2400L))
    }

    @Test
    fun turnCompleteWaitsUntilSinkDrainCompletes() {
        lateinit var router: ElevenLabsAudioRouter
        val streams = mutableListOf<FakeStream>()
        val sink = FakeSink { { ep, src -> router.canWriteUnderSinkLock(ep, src) } }
        router = ElevenLabsAudioRouter(
            sink = sink,
            streamFactory = { ep, v, m, _, cb -> FakeStream(ep, v, m, cb).also { streams += it } },
            jitterBufferBytes = 4
        )
        router.updateConfig(AudioRouterConfig(enabled = true, voiceId = "voice1234", modelId = "eleven_flash_v2_5"))
        router.onOutputTranscriptionFragment("Testing drain.")
        val s = streams.first()
        s.callbacks.onAudioChunk(s.epoch, byteArrayOf(1, 2, 3, 4))
        sink.draining = true

        // turnComplete sends "" once and waits for isFinal + sink drain
        assertTrue(router.onTurnComplete())
        assertEquals(1, s.endOfStreamCount)
        assertFalse(router.completeTurnIfDrained(s.epoch))

        // Stream becomes final while sink is still draining -> must STILL wait!
        s.callbacks.onFinal(s.epoch)
        assertFalse(router.completeTurnIfDrained(s.epoch))

        // Sink finished draining -> turn completes cleanly
        sink.draining = false
        assertTrue(router.completeTurnIfDrained(s.epoch))
        assertNull(router.isTurnActive().takeIf { it })
    }
}
