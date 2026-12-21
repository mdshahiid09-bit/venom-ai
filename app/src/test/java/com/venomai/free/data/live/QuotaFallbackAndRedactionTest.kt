package com.venomai.free.data.live

import com.venomai.free.data.chat.GeminiChatClient
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.viewmodel.VenomViewModel
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

        // Primary model gemini-3.8-live -> first stable GA fallback (gemini-live-1)
        val step1 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = "gemini-3.8-live",
            googleSearchDisabled = false,
            triedFallbackModels = tried
        )
        assertEquals("gemini-live-1", step1)
        tried.add(step1!!)

        // Second fallback -> gemini-live-duplex-1
        val step2 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step1,
            googleSearchDisabled = true,
            triedFallbackModels = tried
        )
        assertEquals("gemini-live-duplex-1", step2)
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
    fun liveFallbackResolver_prioritizesDynamicProviderModelsAheadOfStaticChain() {
        val tried = mutableSetOf<String>()
        val dynamic = listOf("gemini-live-next-ga", "gemini-live-1")

        val step1 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = "gemini-3.8-live",
            googleSearchDisabled = false,
            triedFallbackModels = tried,
            dynamicLiveModels = dynamic
        )
        assertEquals("gemini-live-next-ga", step1)
        tried.add(step1!!)

        val step2 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step1,
            googleSearchDisabled = true,
            triedFallbackModels = tried,
            dynamicLiveModels = dynamic
        )
        assertEquals("gemini-live-1", step2)
        tried.add(step2!!)

        val step3 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step2,
            googleSearchDisabled = true,
            triedFallbackModels = tried,
            dynamicLiveModels = dynamic
        )
        assertEquals("gemini-live-duplex-1", step3)
        tried.add(step3!!)

        assertNull(
            VenomViewModel.resolveNextLiveFallbackModel(
                currentModelId = step3!!,
                googleSearchDisabled = true,
                triedFallbackModels = tried,
                dynamicLiveModels = dynamic
            )
        )
    }

    @Test
    fun bidiModelCatalogParser_filtersAndRanksStableLiveModelsFirst() {
        val payload = """
            {
              "models": [
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.1-flash-live-preview", "supportedGenerationMethods": ["bidiGenerateContent"]},
                {"name": "models/gemini-live-duplex-1", "supportedGenerationMethods": ["bidiGenerateContent"]},
                {"name": "models/gemini-live-1", "supportedGenerationMethods": ["bidiGenerateContent"]}
              ]
            }
        """.trimIndent()
        val ranked = GeminiLiveModelCatalog.parseAndRankBidiModels(payload)
        assertEquals(
            listOf("gemini-live-1", "gemini-live-duplex-1", "gemini-3.1-flash-live-preview"),
            ranked
        )
    }

    @Test
    fun liveFallbackResolver_startingOnDuplexRetriesWithoutSearchThenFallsBackToStableLive1() {
        val tried = mutableSetOf<String>()

        val step1 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = "gemini-live-duplex-1",
            googleSearchDisabled = false,
            triedFallbackModels = tried
        )
        assertEquals("gemini-live-duplex-1", step1)
        tried.add(step1!!)

        val step2 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step1,
            googleSearchDisabled = true,
            triedFallbackModels = tried
        )
        assertEquals("gemini-live-1", step2)
        tried.add(step2!!)

        val step3 = VenomViewModel.resolveNextLiveFallbackModel(
            currentModelId = step2,
            googleSearchDisabled = true,
            triedFallbackModels = tried
        )
        assertNull(step3)
    }

    @Test
    fun thinkingConfigPerLiveModel_matchesOfficialLowLatencyProtocol() {
        // 2.5 Native Audio must disable thinking (thinkingBudget = 0) to prevent 10-25s hidden reasoning lag
        val cfg25 = GeminiLiveClient.buildThinkingConfigForModel("gemini-2.5-flash-native-audio-preview-12-2025")
        assertEquals(0, cfg25?.get("thinkingBudget")?.jsonPrimitive?.intOrNull)

        // 3.1 Flash Live uses MINIMAL thinkingLevel
        val cfg31 = GeminiLiveClient.buildThinkingConfigForModel("gemini-3.1-flash-live-preview")
        assertEquals("MINIMAL", cfg31?.get("thinkingLevel")?.jsonPrimitive?.content)

        // 3.8 Extended Thinking requires LOW/MEDIUM/HIGH (never MINIMAL)
        val cfgExt = GeminiLiveClient.buildThinkingConfigForModel("gemini-3.8-live-extended-thinking")
        assertEquals("LOW", cfgExt?.get("thinkingLevel")?.jsonPrimitive?.content)

        // 4 Live (fast default mode) & 3.8 Live must omit thinkingConfig
        assertNull(GeminiLiveClient.buildThinkingConfigForModel("gemini-4-live"))
        assertNull(GeminiLiveClient.buildThinkingConfigForModel("gemini-3.8-live"))
    }

    @Test
    fun nativeAudioLivePresets_omitLanguageCodeToPrevent1007Rejection() {
        for (model in VenomPresets.models) {
            assertFalse(
                "Native audio Live model ${model.id} must omit speechConfig.languageCode",
                model.supportsLanguageCode
            )
        }
    }

    @Test
    fun nonBlockingToolsDecoration_addsBehaviorForExtendedThinking() {
        val tools = GeminiLiveClient.buildAllToolsJsonArray(includeGoogleSearch = true, nonBlockingTools = true)
        val fnDecls = tools.first().jsonObject["functionDeclarations"]!!.jsonArray
        assertTrue(fnDecls.isNotEmpty())
        val blockingReadTools = setOf(
            "get_time", "get_battery", "get_device_info", "get_storage_info",
            "get_network_info", "audio_routing_and_bt_info", "smart_thermal_cooling_guard", "get_calendar_agenda", "morning_daily_briefing", "get_wifi_status",
            "get_bluetooth_status", "get_brightness", "get_dnd_status"
        )
        fnDecls.forEach { decl ->
            val name = decl.jsonObject["name"]?.jsonPrimitive?.content.orEmpty()
            if (name in blockingReadTools) {
                assertEquals(null, decl.jsonObject["behavior"]?.jsonPrimitive?.content)
            } else {
                assertEquals("NON_BLOCKING", decl.jsonObject["behavior"]?.jsonPrimitive?.content)
            }
        }
    }

    @Test
    fun customLiveModelNormalization_andNextGenNativeVadDetectionWorkCleanly() {
        assertEquals("gemini-3.8-live", VenomPresets.normalizeCustomModelId("  models/gemini-3.8-live  "))
        assertTrue(VenomPresets.isValidCustomModelId("gemini-4-live-custom-preview"))
        assertFalse(VenomPresets.isValidCustomModelId("bad model id with spaces!"))
        assertTrue(VenomPresets.isCustomModelId("gemini-4-live-custom-preview"))
        assertFalse(VenomPresets.isCustomModelId("gemini-4-live"))

        val resolved = VenomPresets.modelById("models/gemini-custom-live-2026")
        assertEquals("gemini-custom-live-2026", resolved.id)
        assertFalse(resolved.supportsLanguageCode)

        // Next-gen native-VAD detection keeps gemini-live-*, gemini-3.8-live and gemini-4-live on clean native setup
        assertTrue(GeminiLiveClient.isNextGenNativeVadModel("gemini-live-1"))
        assertTrue(GeminiLiveClient.isNextGenNativeVadModel("gemini-live-duplex-1"))
        assertTrue(GeminiLiveClient.isNextGenNativeVadModel("gemini-3.8-live"))
        assertTrue(GeminiLiveClient.isNextGenNativeVadModel("gemini-4-live"))
        assertFalse(GeminiLiveClient.isNextGenNativeVadModel("gemini-2.5-flash-native-audio-preview-12-2025"))

        // Custom user-entered Live model IDs stay allowed on all plans without unlocking paid built-in presets
        val freeEnt = PlanEntitlementEngine.resolve(CustomerLicenseState())
        assertTrue(freeEnt.isModelAllowed("gemini-custom-live-2026"))
        assertEquals(
            "gemini-custom-live-2026",
            PlanEntitlementEngine.sanitizeModelForPlan("gemini-custom-live-2026", freeEnt)
        )
        assertFalse(freeEnt.isModelAllowed("gemini-4-live"))
    }
}
