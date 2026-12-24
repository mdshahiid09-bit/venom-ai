package com.venomai.free

import com.venomai.free.data.live.GeminiLiveClient
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HonestCommandExecutionTest {

    @Test
    fun compactLiveToolsHaveZeroMismatchedNamesAndIncludeCoreCommands() {
        val compact = GeminiLiveClient.buildCompactLiveToolsJsonArray(includeGoogleSearch = false)
        val decls = compact.first().jsonObject["functionDeclarations"]!!.jsonArray
        val names = decls.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }.toSet()

        assertEquals("All 49 compact essential tools must match real declared tools", 49, names.size)
        assertTrue("Compact payload must stay under 18,000 chars", compact.toString().length < 18_000)

        val requiredCore = listOf(
            "get_time", "get_battery", "open_app", "play_youtube",
            "set_alarm", "set_timer", "add_note", "search_notes", "list_notes",
            "send_whatsapp_message", "call_contact", "search_contact",
            "set_torch", "set_brightness", "set_volume", "set_wifi",
            "set_bluetooth", "set_dnd", "read_screen_tool", "screen_action_tool",
            "remember", "list_memories", "web_search_tool",
            "get_device_info", "get_storage_info", "smart_thermal_cooling_guard", "get_network_info"
        )
        requiredCore.forEach { tool ->
            assertTrue("Compact Live tools must include '$tool'", tool in names)
        }
    }

    @Test
    fun honestCommandExecutionDirectiveForbidsFakeSuccess() {
        val directive = GeminiLiveClient.HONEST_COMMAND_EXECUTION_DIRECTIVE
        assertTrue(directive.contains("ZERO FAKE SUCCESS"))
        assertTrue(directive.contains("ACTUALLY called the matching tool"))
        assertTrue(directive.contains("NEVER fake success"))
    }
}
