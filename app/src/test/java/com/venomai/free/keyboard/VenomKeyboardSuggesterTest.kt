package com.venomai.free.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomKeyboardSuggesterTest {

    @Test
    fun emptyInputReturnsZeroFakeWords() {
        val res = VenomKeyboardSuggester.suggest("")
        assertTrue(res.suggestions.isEmpty())
    }

    @Test
    fun typoCorrectionWorksForCommonMistakes() {
        assertEquals("the", VenomKeyboardSuggester.suggest("teh").bestCorrection)
        assertEquals("World", VenomKeyboardSuggester.suggest("Wrold").bestCorrection)
    }

    @Test
    fun prefixCompletionAndCaseMatchingWork() {
        val res = VenomKeyboardSuggester.suggest("Hel")
        assertEquals("Hel", res.activeWord)
        assertTrue(res.suggestions.any { it.equals("Hello", ignoreCase = true) })
        assertTrue(res.suggestions.first().first().isUpperCase())
    }

    @Test
    fun nextWordPredictionWorksAfterSpace() {
        val res = VenomKeyboardSuggester.suggest("Good ")
        assertEquals("", res.activeWord)
        assertEquals("Good", res.previousWord)
        assertTrue(res.suggestions.contains("morning"))
    }

    @Test
    fun humanNaturalPresetResolvesProperly() {
        assertEquals(KeyboardSpeedPreset.HUMAN_NATURAL, KeyboardSpeedPreset.fromRaw("HUMAN"))
        assertEquals(KeyboardSpeedPreset.HUMAN_NATURAL, KeyboardSpeedPreset.fromRaw("REAL_HUMAN"))
        assertFalse(KeyboardSpeedPreset.HUMAN_NATURAL.charDelayMs == 0L)
    }
}
