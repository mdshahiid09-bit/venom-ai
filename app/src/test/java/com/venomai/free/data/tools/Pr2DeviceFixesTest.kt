package com.venomai.free.data.tools

import com.venomai.free.automation.PomodoroOverlayMath
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.overlay.data.OverlayAiToolHandler
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Pr2DeviceFixesTest {

    @Test
    fun setVolumeCompactSchemaAndAliasesSupportRingAlarmNotificationCall() {
        val compact = GeminiLiveClient.buildCompactLiveToolsJsonArray(includeGoogleSearch = false)
        val decls = compact.first().jsonObject["functionDeclarations"]!!.jsonArray
        val setVolumeDecl = decls.firstOrNull {
            it.jsonObject["name"]?.jsonPrimitive?.content == "set_volume"
        }?.jsonObject
        assertNotNull("set_volume must be in compact Live tool set", setVolumeDecl)
        val props = setVolumeDecl!!["parameters"]!!.jsonObject["properties"]!!.jsonObject
        assertTrue("set_volume must advertise 'stream' parameter", "stream" in props)
        val desc = setVolumeDecl["description"]?.jsonPrimitive?.content.orEmpty().lowercase()
        assertTrue("set_volume description must mention ring", desc.contains("ring"))
        assertTrue("set_volume description must mention alarm", desc.contains("alarm"))
        assertTrue("set_volume description must mention notification", desc.contains("notification"))

        // Catalog alias discovery
        listOf("ring volume", "ringer volume", "alarm volume", "notification volume", "call volume").forEach { query ->
            val resolved = DynamicToolCatalog.resolveCanonical(query)
            assertNotNull("Expected alias '$query' to resolve", resolved)
            assertEquals("set_volume", resolved!!.name)
        }
        assertTrue(DynamicToolCatalog.search("ring volume").any { it.name == "set_volume" || it.name == "set_stream_volume" })
    }

    @Test
    fun darkModeOutcomeNeverClaimsVerifiedWhenSystemModeUnchanged() {
        val noPerm = Phase1UtilityToolsExecutor.evaluateDarkModeOutcome(
            requestedDark = true,
            beforeSystemDark = false,
            afterSystemDark = false,
            hasWriteSecureSettings = false
        )
        assertFalse("Must NEVER claim verified without WRITE_SECURE_SETTINGS change", noPerm.verified)
        assertTrue(noPerm.isError)
        assertTrue(noPerm.shouldOpenDisplaySettings)
        assertTrue(noPerm.message.startsWith("permission_needed:"))

        val writeFailed = Phase1UtilityToolsExecutor.evaluateDarkModeOutcome(
            requestedDark = true,
            beforeSystemDark = false,
            afterSystemDark = false,
            hasWriteSecureSettings = true
        )
        assertFalse("Must NEVER claim verified when system mode stayed unchanged", writeFailed.verified)
        assertTrue(writeFailed.isError)
        assertTrue(writeFailed.shouldOpenDisplaySettings)
        assertTrue(writeFailed.message.startsWith("not_supported:"))

        val alreadyOn = Phase1UtilityToolsExecutor.evaluateDarkModeOutcome(
            requestedDark = true,
            beforeSystemDark = true,
            afterSystemDark = true,
            hasWriteSecureSettings = false
        )
        assertTrue(alreadyOn.verified)
        assertFalse(alreadyOn.isError)
        assertFalse(alreadyOn.shouldOpenDisplaySettings)

        val changed = Phase1UtilityToolsExecutor.evaluateDarkModeOutcome(
            requestedDark = true,
            beforeSystemDark = false,
            afterSystemDark = true,
            hasWriteSecureSettings = true
        )
        assertTrue(changed.verified)
        assertFalse(changed.isError)
        assertFalse(changed.shouldOpenDisplaySettings)
    }

    @Test
    fun presetCyclingHandlesNoArgAndWrapsCleanly() {
        assertTrue(OverlayAiToolHandler.shouldCyclePreset(""))
        assertTrue(OverlayAiToolHandler.shouldCyclePreset("next"))
        assertTrue(OverlayAiToolHandler.shouldCyclePreset("change"))
        assertTrue(OverlayAiToolHandler.shouldCyclePreset("badlo"))
        assertFalse(OverlayAiToolHandler.shouldCyclePreset("aurora"))

        val presets = listOf("neon_pulse", "aurora", "plasma")
        assertEquals("aurora", OverlayAiToolHandler.pickNextPreset("neon_pulse", presets) { it })
        assertEquals("neon_pulse", OverlayAiToolHandler.pickNextPreset("plasma", presets) { it })
        assertEquals("neon_pulse", OverlayAiToolHandler.pickNextPreset("missing", presets) { it })
        assertEquals(null, OverlayAiToolHandler.pickNextPreset("neon_pulse", emptyList<String>()) { it })

        // DynamicToolCatalog must allow no-arg calls for set_edge_style, set_overlay_style, change_orb
        listOf("set_edge_style", "set_overlay_style", "change_orb").forEach { name ->
            val entry = DynamicToolCatalog.resolveCanonical(name)
            assertNotNull(entry)
            assertTrue("Expected empty requiredArgs for $name", entry!!.requiredArgs.isEmpty())
        }
    }

    @Test
    fun pomodoroOverlayMathFormatsClampsAndTogglesCleanly() {
        assertEquals("25:00", PomodoroOverlayMath.formatMmSs(1500))
        assertEquals("04:05", PomodoroOverlayMath.formatMmSs(245))
        assertEquals("00:00", PomodoroOverlayMath.formatMmSs(-10))
        assertEquals("▶", PomodoroOverlayMath.nextToggleLabel(isPaused = true))
        assertEquals("⏸", PomodoroOverlayMath.nextToggleLabel(isPaused = false))

        assertEquals(8 to 8, PomodoroOverlayMath.clampPosition(-50, -30, 170, 50, 1080, 2400, marginPx = 8))
        assertEquals(902 to 2342, PomodoroOverlayMath.clampPosition(2000, 3000, 170, 50, 1080, 2400, marginPx = 8))
        assertEquals(400 to 600, PomodoroOverlayMath.clampPosition(400, 600, 170, 50, 1080, 2400, marginPx = 8))
    }
}
