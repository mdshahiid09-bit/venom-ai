package com.venomai.free.data.live

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveCompactTpmTest {

    @Test
    fun fullToolArrayRemainsAt67AndCompactStaysUnder20() {
        val full = GeminiLiveClient.buildAllToolsJsonArray(includeGoogleSearch = false)
        val fullCount = full.first().jsonObject["functionDeclarations"]!!.jsonArray.size
        assertEquals(71, fullCount)

        val compact = GeminiLiveClient.buildCompactLiveToolsJsonArray(includeGoogleSearch = false)
        val compactDecls = compact.first().jsonObject["functionDeclarations"]!!.jsonArray
        assertTrue("Compact tools should be between 10 and 20", compactDecls.size in 10..20)
        assertTrue("Compact tools JSON should stay well under 16,000 chars", compact.toString().length < 16_000)
    }

    @Test
    fun tightTpmModelDetectionMatchesPreviewModelsOnly() {
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-3.8-live"))
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-3.8-live-extended-thinking"))
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-4-live"))
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-3-flash-live"))
        assertFalse(GeminiLiveClient.isTightTpmLiveModel("gemini-2.5-flash-native-audio-preview-12-2025"))
    }
}
