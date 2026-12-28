package com.venomai.free.elevenlabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevenLabsTextChunkerTest {

    @Test
    fun emitsEnglishHinglishAndHindiSentencesEndingWithSingleSpace() {
        val chunker = ElevenLabsTextChunker()
        val eng = chunker.appendFragment("Hello there! How are you?")
        assertEquals(listOf("Hello there! ", "How are you? "), eng.map { it.text })

        val hinglish = chunker.appendFragment("Haan bhai, bilkul. Main abhi check karti hoon!\n")
        assertEquals(
            listOf("Haan bhai, bilkul. ", "Main abhi check karti hoon! "),
            hinglish.map { it.text }
        )

        val hindi = chunker.appendFragment("नमस्ते दोस्त। आज मौसम बहुत अच्छा है॥")
        assertEquals(
            listOf("नमस्ते दोस्त। ", "आज मौसम बहुत अच्छा है॥ "),
            hindi.map { it.text }
        )
    }

    @Test
    fun doesNotSplitOnDecimalsEvenAcrossFragmentBoundaries() {
        val chunker = ElevenLabsTextChunker()
        assertTrue(chunker.appendFragment("The value of pi is 3.").isEmpty())
        assertTrue(chunker.appendFragment("14 and version is 1.0").isEmpty())
        val out = chunker.appendFragment(".458 today.")
        assertEquals(listOf("The value of pi is 3.14 and version is 1.0.458 today. "), out.map { it.text })
    }

    @Test
    fun handlesFragmentsSplitMidWordWithoutAddingSpaces() {
        val chunker = ElevenLabsTextChunker()
        assertTrue(chunker.appendFragment("Hel").isEmpty())
        assertTrue(chunker.appendFragment("lo wo").isEmpty())
        val eng = chunker.appendFragment("rld.")
        assertEquals(listOf("Hello world. "), eng.map { it.text })

        assertTrue(chunker.appendFragment("नम").isEmpty())
        assertTrue(chunker.appendFragment("स्ते दो").isEmpty())
        val hi = chunker.appendFragment("स्त।")
        assertEquals(listOf("नमस्ते दोस्त। "), hi.map { it.text })
    }

    @Test
    fun longBufferOver120CharsSplitsAtCommaOrWhitespaceWithoutBreakingWordsOrMatras() {
        val chunker = ElevenLabsTextChunker(softMaxChars = 120)
        val hindiClause = "मैं अभी आपके फ़ोन की बैटरी और तापमान की पूरी जानकारी निकाल रही हूँ, कृपया एक सेकंड के लिए थोड़ा इंतजार कीजिए और फिर सुनिए आगे क्या होता है "
        val emitted = chunker.appendFragment(hindiClause)
        assertTrue("Expected a split past 120 chars", emitted.isNotEmpty())
        val first = emitted.first().text
        assertTrue("Chunk must end with single space", first.endsWith(" ") && !first.endsWith("  "))
        // Should prefer splitting at comma or whitespace, never leaving orphan Devanagari combining mark at start
        val trimmed = first.trimEnd()
        assertTrue("Should split cleanly at comma/space", trimmed.endsWith(","))

        val rest = chunker.onGenerationComplete()
        assertTrue(rest.isNotEmpty())
        assertTrue(rest.last().flush)
    }

    @Test
    fun stripsMarkdownEmojiAndStageTagsAcrossFragmentsAndSkipsEmptyChunks() {
        val chunker = ElevenLabsTextChunker()
        assertTrue(chunker.appendFragment("[lau").isEmpty())
        val stageOnly = chunker.appendFragment("ghs].")
        assertTrue("Stage-tag-only chunk must be skipped", stageOnly.isEmpty())

        val rich = chunker.appendFragment("**Hello** [sighs] `world` 😊! [smile] See [docs](https://example.com) now.")
        assertEquals(
            listOf("Hello world ! ", "See docs now. "),
            rich.map { it.text }
        )
    }

    @Test
    fun generationCompleteFlushesAndTurnCompleteSendsEmptyStringOnce() {
        val chunker = ElevenLabsTextChunker()
        assertTrue(chunker.appendFragment("One short trailing phrase").isEmpty())

        val genFlush = chunker.onGenerationComplete()
        assertEquals(listOf(ChunkerChunk("One short trailing phrase ", flush = true)), genFlush)

        // Late fragment after generationComplete arrives before turnComplete
        assertTrue(chunker.appendFragment("and late note").isEmpty())
        val tc1 = chunker.onTurnComplete()
        assertEquals(listOf(ChunkerChunk("and late note ", flush = true)), tc1.chunks)
        assertTrue(tc1.sendEndOfStream)

        // Second turnComplete MUST NEVER send "" twice
        val tc2 = chunker.onTurnComplete()
        assertTrue(tc2.chunks.isEmpty())
        assertFalse(tc2.sendEndOfStream)
    }
}
