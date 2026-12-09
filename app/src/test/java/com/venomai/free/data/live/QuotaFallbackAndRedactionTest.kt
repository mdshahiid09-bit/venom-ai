package com.venomai.free.data.live

import com.venomai.free.data.chat.GeminiChatClient
import com.venomai.free.viewmodel.VenomViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaFallbackAndRedactionTest {

    @Test
    fun sanitizeErrorText_redactsRawApiKeyAndQueryParam() {
        val fakeKey = "AIzaSyTestSecretKey1234567890"
        val raw = "Failed to connect to wss://generativelanguage.googleapis.com/ws?key=$fakeKey&alt=json ($fakeKey)"
        val cleaned = GeminiLiveClient.sanitizeErrorText(raw, fakeKey)
        assertFalse("Raw API key must never appear in error text", cleaned.contains(fakeKey))
        assertTrue("Expected [REDACTED] marker", cleaned.contains("[REDACTED]"))
    }

    @Test
    fun chatFallbackPolicy_retriesOnQuotaAndUnavailable_stopsOnAuthErrors() {
        assertTrue(GeminiChatClient.shouldRetryWithFallbackModel("Gemini API quota/rate limit (429): RESOURCE_EXHAUSTED"))
        assertTrue(GeminiChatClient.shouldRetryWithFallbackModel("Chat API error (503): Model is overloaded"))
        assertTrue(GeminiChatClient.shouldRetryWithFallbackModel("Chat API error (404): Model not found"))
        assertFalse(GeminiChatClient.shouldRetryWithFallbackModel("Authentication failed (401). Verify your Gemini API key."))
        assertFalse(GeminiChatClient.shouldRetryWithFallbackModel("Authentication failed (403). Verify your Gemini API key."))
        assertFalse(GeminiChatClient.shouldRetryWithFallbackModel("Network timeout"))
    }

    @Test
    fun liveFallbackResolver_advancesCleanlyWithoutInfiniteLoops() {
        val tried = mutableSetOf<String>()

        // Primary model gemini-3.8-live -> first fallback (2.5-flash-native-audio)
        val step1 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = "gemini-3.8-live",
            googleSearchDisabled = false,
            triedFallbackModels = tried
        )
        assertEquals("gemini-2.5-flash-native-audio-preview-12-2025", step1)
        tried.add(step1!!)

        // Second fallback -> 3.1-flash-live-preview
        val step2 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step1,
            googleSearchDisabled = true,
            triedFallbackModels = tried
        )
        assertEquals("gemini-3.1-flash-live-preview", step2)
        tried.add(step2!!)

        // Exhausted -> null (stops auto-retry loop cleanly)
        val step3 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step2,
            googleSearchDisabled = true,
            triedFallbackModels = tried
        )
        assertNull(step3)
    }

    @Test
    fun liveFallbackResolver_startingOn31FlashRetriesWithoutSearchThenFallsBackTo25Flash() {
        val tried = mutableSetOf<String>()

        val step1 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = "gemini-3.1-flash-live-preview",
            googleSearchDisabled = false,
            triedFallbackModels = tried
        )
        assertEquals("gemini-3.1-flash-live-preview", step1)
        tried.add(step1!!)

        val step2 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step1,
            googleSearchDisabled = true,
            triedFallbackModels = tried
        )
        assertEquals("gemini-2.5-flash-native-audio-preview-12-2025", step2)
        tried.add(step2!!)

        val step3 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step2,
            googleSearchDisabled = true,
            triedFallbackModels = tried
        )
        assertNull(step3)
    }
}
