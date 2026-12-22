package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseTranscriptFilterTest {

    @Test
    fun defaultLanguage_isAlwaysHinglish() {
        assertEquals("Hinglish", NoiseTranscriptFilter.resolveEffectiveLanguage("", ""))
        assertEquals("Hinglish", NoiseTranscriptFilter.resolveEffectiveLanguage(null, null))
        assertEquals("Hinglish", NoiseTranscriptFilter.resolveEffectiveLanguage(null, "hi-IN"))
        assertEquals("Hinglish", NoiseTranscriptFilter.resolveEffectiveLanguage("hinglish", "en-IN"))
        assertEquals("Hindi", NoiseTranscriptFilter.resolveEffectiveLanguage("hindi", "hi-IN"))
        assertEquals("English", NoiseTranscriptFilter.resolveEffectiveLanguage("english", "en-IN"))
    }

    @Test
    fun foreignNoiseHallucinations_areSilentlySkipped() {
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("qué"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("¿Qué?"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("que"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("Aló"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("¿Cómo?"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("gracias"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("merci"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("bonjour"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("Thanks for watching"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("[music]"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("字幕"))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("..."))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("   "))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("a"))
    }

    @Test
    fun realHinglishAndEnglishCommands_areNeverBlocked() {
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("ruko"))
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("stop"))
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("haan"))
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("nahi"))
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("torch on karo"))
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("YouTube par gaana chalao"))
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("mera naam kya hai"))
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("battery kitni hai"))
        assertFalse(NoiseTranscriptFilter.isNoiseOrGhostTranscript("रुको"))
    }

    @Test
    fun quotedNoiseAndSpanishHallucinationReply_areBlocked() {
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("\"qué\""))
        assertTrue(NoiseTranscriptFilter.isNoiseOrGhostTranscript("'qué'"))
        assertTrue(NoiseTranscriptFilter.isForeignNoiseReply("¿En qué puedo ayudarte?", "Hinglish"))
        assertTrue(NoiseTranscriptFilter.isForeignNoiseReply("¿Cómo puedo ayudarte?", "English"))
        assertFalse(NoiseTranscriptFilter.isForeignNoiseReply("Abhi 1 bajkar 25 minute ho rahe hain.", "Hinglish"))
        assertFalse(NoiseTranscriptFilter.isForeignNoiseReply("¿En qué puedo ayudarte?", "Spanish"))
    }
}
