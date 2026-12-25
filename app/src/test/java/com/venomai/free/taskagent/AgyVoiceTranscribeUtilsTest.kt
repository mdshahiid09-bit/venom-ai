package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Test

class AgyVoiceTranscribeUtilsTest {

    @Test
    fun normalizeRmsToBar_clampsCleanlyAndHandlesInvalidValues() {
        assertEquals(0f, AgyVoiceTranscribeUtils.normalizeRmsToBar(-5f), 0.001f)
        assertEquals(0f, AgyVoiceTranscribeUtils.normalizeRmsToBar(Float.NaN), 0.001f)
        assertEquals(1f, AgyVoiceTranscribeUtils.normalizeRmsToBar(20f), 0.001f)
        assertEquals(0.5f, AgyVoiceTranscribeUtils.normalizeRmsToBar(5f), 0.001f)
    }

    @Test
    fun appendToComposer_neverWipesExistingTypedText() {
        assertEquals("Create a login page", AgyVoiceTranscribeUtils.appendToComposer("", "Create a login page"))
        assertEquals(
            "Build app and add dark mode",
            AgyVoiceTranscribeUtils.appendToComposer("Build app", "and add dark mode")
        )
        assertEquals("Keep this", AgyVoiceTranscribeUtils.appendToComposer("Keep this", "   "))
    }

    @Test
    fun cleanPolishedTranscript_stripsQuotesLabelsAndFences() {
        assertEquals(
            "Fix the authentication timeout bug.",
            AgyVoiceTranscribeUtils.cleanPolishedTranscript("Cleaned prompt: \"Fix the authentication timeout bug.\"")
        )
        assertEquals(
            "Create a sleek sports car image.",
            AgyVoiceTranscribeUtils.cleanPolishedTranscript("```\nCreate a sleek sports car image.\n```")
        )
    }

    @Test
    fun formatTimer_formatsMinutesAndSeconds() {
        assertEquals("0:00", AgyVoiceTranscribeUtils.formatTimer(0))
        assertEquals("0:04", AgyVoiceTranscribeUtils.formatTimer(4))
        assertEquals("1:12", AgyVoiceTranscribeUtils.formatTimer(72))
    }
}
