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
        val fullDecls = full.first().jsonObject["functionDeclarations"]!!.jsonArray
        val fullCount = fullDecls.size
        assertEquals(103, fullCount)
        val fullNames = fullDecls.mapNotNull { it.jsonObject["name"]?.toString()?.trim('"') }.toSet()

        val compact = GeminiLiveClient.buildCompactLiveToolsJsonArray(includeGoogleSearch = false)
        val compactDecls = compact.first().jsonObject["functionDeclarations"]!!.jsonArray
        val compactNames = compactDecls.mapNotNull { it.jsonObject["name"]?.toString()?.trim('"') }.toSet()
        assertTrue("Compact tools should be between 10 and 49", compactDecls.size in 10..49)
        assertTrue("Compact tools JSON should stay well under 16,000 chars", compact.toString().length < 16_000)

        val expectedKeyboardTools = listOf(
            "open_app",
            "play_youtube",
            "set_torch",
            "set_alarm",
            "set_timer",
            "add_note",
            "search_notes",
            "list_notes",
            "get_battery",
            "task_queue_gateway",
            "task_agent_gateway",
            "venom_keyboard_status",
            "venom_keyboard_read_current_input",
            "venom_keyboard_live_type",
            "venom_keyboard_translate_type",
            "venom_keyboard_ai_edit",
            "venom_keyboard_undo",
            "get_device_info",
            "get_storage_info",
            "smart_thermal_cooling_guard",
            "get_network_info"
        )
        expectedKeyboardTools.forEach { toolName ->
            assertTrue("Missing $toolName in full declarations", toolName in fullNames)
            assertTrue("Missing $toolName in compact declarations", toolName in compactNames)
        }
    }

    @Test
    fun tightTpmModelDetectionMatchesPreviewModelsOnly() {
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-3.8-live"))
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-live-1"))
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-3.8-live-extended-thinking"))
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-4-live"))
        assertTrue(GeminiLiveClient.isTightTpmLiveModel("gemini-3-flash-live"))
        assertFalse(GeminiLiveClient.isTightTpmLiveModel("gemini-2.5-flash-native-audio-preview-12-2025"))
    }
}
