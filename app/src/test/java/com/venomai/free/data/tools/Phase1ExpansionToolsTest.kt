package com.venomai.free.data.tools

import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.model.VenomSettings
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1ExpansionToolsTest {

    @Test
    fun phase1DeclaredToolsExistWithUnique71Count() {
        val names = GeminiLiveClient.buildAllToolsJsonArray()
            .first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }

        assertEquals(103, names.size)
        assertEquals(103, names.distinct().size)
        assertTrue("get_device_info" in names)
        assertTrue("get_storage_info" in names)
        assertTrue("auto_update_app" in names)
        assertTrue("proactive_screen_companion" in names)
        assertTrue("screen_action_tool" in names)
    }

    @Test
    fun venomSettingsAutoUpdateDefaultsAreSafeFalse() {
        val defaults = VenomSettings()
        assertFalse(defaults.autoUpdateWithoutConfirmation)
        assertFalse(defaults.autoInstallViaAccessibility)
    }
}
