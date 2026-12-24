package com.venomai.free.data.tools

import com.venomai.free.data.live.GeminiLiveClient
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2ExpansionToolsTest {

    @Test
    fun phase2DeclaredToolsExistWithUnique76Count() {
        val names = GeminiLiveClient.buildAllToolsJsonArray()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }

        assertEquals(103, names.size)
        assertEquals(103, names.distinct().size)
        assertTrue("get_network_info" in names)
        assertTrue("set_screen_timeout" in names)
        assertTrue("set_stream_volume" in names)
        assertTrue("open_system_settings_panel" in names)
        assertTrue("audio_routing_and_bt_info" in names)
    }
}
