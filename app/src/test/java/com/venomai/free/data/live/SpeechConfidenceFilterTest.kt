package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechConfidenceFilterTest {

    @Test
    fun falseHallucinations_withoutConfirmedLocalSpeech_areIgnoredSilently() {
        val falseWords = listOf("Hello", "Aló", "¿Cómo?", "¡Hola!", "[Music]", "(sigh)", "...", "Gracias")
        for (word in falseWords) {
            val res = SpeechConfidenceFilter.evaluate(
                rawTranscript = word,
                hadRecentLocalSpeech = false,
                isMicMuted = false,
                peakSpeechConfidence = 0.25f,
                languageCode = "en-IN"
            )
            assertEquals(
                "Expected '$word' to be ignored silently, got ${res.decision} (${res.reason})",
                SpeechConfidenceFilter.TranscriptDecision.IGNORE_SILENTLY,
                res.decision
            )
        }
    }

    @Test
    fun mutedMic_ignoresEvenValidTranscripts() {
        val res = SpeechConfidenceFilter.evaluate(
            rawTranscript = "Venom open YouTube",
            hadRecentLocalSpeech = true,
            isMicMuted = true,
            peakSpeechConfidence = 0.88f
        )
        assertEquals(SpeechConfidenceFilter.TranscriptDecision.IGNORE_SILENTLY, res.decision)
    }

    @Test
    fun borderlineLowConfidenceShortSpeech_requestsClarification() {
        val res = SpeechConfidenceFilter.evaluate(
            rawTranscript = "kya",
            hadRecentLocalSpeech = true,
            isMicMuted = false,
            peakSpeechConfidence = 0.32f
        )
        assertEquals(SpeechConfidenceFilter.TranscriptDecision.REQUEST_CLARIFICATION, res.decision)
    }

    @Test
    fun clearIntentionalCommand_isAccepted() {
        val res = SpeechConfidenceFilter.evaluate(
            rawTranscript = "Play Kesariya song on YouTube",
            hadRecentLocalSpeech = true,
            isMicMuted = false,
            peakSpeechConfidence = 0.78f,
            languageCode = "en-IN"
        )
        assertEquals(SpeechConfidenceFilter.TranscriptDecision.ACCEPT, res.decision)
        assertEquals("Play Kesariya song on YouTube", res.cleanedText)
    }

    @Test
    fun toolExecutionGuard_blocksWithoutConfirmedSpeech_allowsWithConfirmedOrTextTurn() {
        assertFalse(
            SpeechConfidenceFilter.isSafeForToolExecution(
                hasRecentConfirmedTranscript = false,
                hasRecentLocalSpeech = false,
                isMicMuted = false,
                isRecentTextTurn = false
            )
        )
        assertFalse(
            SpeechConfidenceFilter.isSafeForToolExecution(
                hasRecentConfirmedTranscript = true,
                hasRecentLocalSpeech = true,
                isMicMuted = true,
                isRecentTextTurn = false
            )
        )
        assertTrue(
            SpeechConfidenceFilter.isSafeForToolExecution(
                hasRecentConfirmedTranscript = true,
                hasRecentLocalSpeech = true,
                isMicMuted = false,
                isRecentTextTurn = false
            )
        )
        assertTrue(
            SpeechConfidenceFilter.isSafeForToolExecution(
                hasRecentConfirmedTranscript = false,
                hasRecentLocalSpeech = false,
                isMicMuted = true,
                isRecentTextTurn = true
            )
        )
    }
}
