package com.venomai.free.data.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiChatLiveModelTest {

    @Test
    fun retiredModelsAreFilteredAndCleared() {
        assertTrue(TranscriptChatModelConfig.isRetiredChatModel("gemini-2.5-pro"))
        assertTrue(TranscriptChatModelConfig.isRetiredChatModel("models/gemini-2.0-flash"))
        assertFalse(TranscriptChatModelConfig.isRetiredChatModel("gemini-3.8-flash"))

        val cfg = TranscriptChatModelConfig(
            primaryModel = "gemini-2.5-pro",
            fallbackEnabled = true,
            fallbackModels = listOf("gemini-2.5-pro", "gemini-2.0-flash", "gemini-3.8-flash")
        )
        assertEquals("", cfg.effectivePrimaryModel())
        assertEquals(listOf("gemini-3.8-flash"), cfg.effectiveFallbacks())
    }

    @Test
    fun parseAndRankLiveModelsPrefersNewestFlashAndExcludesRetired() {
        val sampleJson = """
            {
              "models": [
                {"name": "models/gemini-2.5-pro", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-2.0-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-3.5-flash-lite", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-live", "supportedGenerationMethods": ["bidiGenerateContent"]}
              ]
            }
        """.trimIndent()
        val ranked = GeminiChatClient.parseAndRankLiveChatModels(sampleJson)
        assertFalse(ranked.contains("gemini-2.5-pro"))
        assertFalse(ranked.contains("gemini-2.0-flash"))
        assertFalse(ranked.contains("gemini-3.8-live"))
        assertEquals("gemini-3.8-flash", ranked.first())
    }

    @Test
    fun shouldRetryOnNoLongerAvailable404() {
        val err = "Chat API error (404): This model models/gemini-2.5-pro is no longer available to new users."
        assertTrue(GeminiChatClient.shouldRetryWithFallbackModel(err))
    }
}
