package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskProviderModelFilterTest {

    @Test
    fun noProviderDefinesHardcodedDefaultModels() {
        TaskAiProvider.entries.forEach { provider ->
            assertEquals("", provider.defaultFastModel)
            assertEquals("", provider.defaultHeavyModel)
            assertTrue(provider.suggestedModels.isEmpty())
        }
        val cfg = TaskAgentConfig()
        assertEquals("", cfg.primaryModel)
        assertEquals("", cfg.fallbackModel)
    }

    @Test
    fun groqModelsFilterExcludesNonChatAndInactiveModels() {
        val raw = """
            {
              "data": [
                {"id": "whisper-large-v3", "active": true, "context_window": 448},
                {"id": "distil-whisper-large-v3-en", "active": true, "context_window": 448},
                {"id": "meta-llama/llama-prompt-guard-2-86m", "active": true, "context_window": 512},
                {"id": "playai-tts", "active": true, "context_window": 8192},
                {"id": "canopylabs/orpheus-v1-english", "active": true, "context_window": 4000},
                {"id": "llama-3.3-70b-versatile", "active": false, "context_window": 131072},
                {"id": "llama-3.1-8b-instant", "active": true, "context_window": 131072},
                {"id": "qwen/qwen3-32b", "active": true, "context_window": 131072},
                {"id": "meta-llama/llama-4-scout-17b-16e-instruct", "active": true, "context_window": 131072}
              ]
            }
        """.trimIndent()

        val filtered = TaskProviderClient.parseAndFilterLiveModels(TaskAiProvider.GROQ, raw)
        assertEquals(3, filtered.size)
        assertFalse(filtered.any { it.contains("whisper") || it.contains("guard") || it.contains("tts") || it.contains("orpheus") })
        assertFalse(filtered.contains("llama-3.3-70b-versatile")) // inactive skipped
        // Instruct/larger model prioritized ahead of smaller instant model
        assertEquals("meta-llama/llama-4-scout-17b-16e-instruct", filtered.first())
    }

    @Test
    fun httpErrorCodesMapToClearUserMessages() {
        assertEquals("Invalid API key", TaskProviderClient.mapHttpError(401, "Unauthorized"))
        assertEquals("Model blocked for your account/org", TaskProviderClient.mapHttpError(403, "Forbidden"))
        assertEquals("Model not found", TaskProviderClient.mapHttpError(404, "Not found"))
        assertEquals("Rate limited, try again", TaskProviderClient.mapHttpError(429, "Too many requests"))
    }
}
