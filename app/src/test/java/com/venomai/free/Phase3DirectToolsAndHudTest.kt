package com.venomai.free

import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveFunctionCall
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.tools.Phase7ProductivityMediaTools
import com.venomai.free.data.tools.VenomToolRegistry
import com.venomai.free.guardian.DeviceHealthSnapshot
import com.venomai.free.jarvishud.JarvisHudLiveDataEngine
import com.venomai.free.notes.VenomNoteCategory
import com.venomai.free.notes.VenomNoteItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3DirectToolsAndHudTest {

    private val directPhase3Tools = listOf(
        "set_alarm", "set_timer", "add_note", "search_notes", "list_notes"
    )

    private fun newDummyLiveClient(): GeminiLiveClient = GeminiLiveClient(
        object : GeminiLiveClient.Listener {
            override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {}
            override fun onAudioChunkReceived(sessionId: Long, responseId: String, chunkIndex: Int, pcmBytes: ByteArray) {}
            override fun onInputTranscription(text: String) {}
            override fun onOutputTranscription(text: String) {}
            override fun onModelTextPart(text: String) {}
            override fun onToolCalls(calls: List<LiveFunctionCall>) {}
            override fun onInterrupted(sessionId: Long, responseId: String?) {}
            override fun onTurnComplete(sessionId: Long, responseId: String?) {}
            override fun onDisconnected(code: Int, reason: String) {}
            override fun onError(message: String) {}
        }
    )

    @Test
    fun venomToolRegistryRoutesAllFiveDirectPhase3Tools() {
        directPhase3Tools.forEach { tool ->
            assertTrue(
                "VenomToolRegistry.GATEWAY_TOOL_NAMES must include '$tool' so direct & gateway execution never return 'Unknown tool'",
                tool in VenomToolRegistry.GATEWAY_TOOL_NAMES
            )
        }
    }

    @Test
    fun liveSetupPayloadExposesAllFiveDirectToolsInNormalGirlfriendAndFullBudgetModes() {
        val client = newDummyLiveClient()
        val scenarios = listOf(
            Triple("normal-compact-3.8", VenomSettings(modelId = "gemini-3.8-live"), GirlfriendModeConfig(enabled = false)),
            Triple("girlfriend-compact-3.8", VenomSettings(modelId = "gemini-3.8-live"), GirlfriendModeConfig(enabled = true, addressUserAs = "Baby")),
            Triple("girlfriend-compact-4", VenomSettings(modelId = "gemini-4-live"), GirlfriendModeConfig(enabled = true, addressUserAs = "Baby")),
            Triple("girlfriend-full-2.5", VenomSettings(modelId = "gemini-2.5-flash-native-audio-preview-12-2025"), GirlfriendModeConfig(enabled = true, addressUserAs = "Baby"))
        )

        scenarios.forEach { (label, settings, gfCfg) ->
            val raw = client.buildSetupPayload(
                settings = settings,
                memories = emptyList(),
                recentContext = emptyList(),
                userProfile = com.venomai.free.data.model.UserPersonalProfile(),
                customInstructions = com.venomai.free.data.model.GlobalCustomInstructionsConfig(),
                girlfriendMode = gfCfg,
                licenseState = com.venomai.free.data.model.CustomerLicenseState(),
                supportLinks = com.venomai.free.data.remote.RemoteSupportLinks(),
                freePlanPolicy = com.venomai.free.data.remote.RemoteFreePlanPolicy(),
                adminDiagnosticContext = "",
                plans = emptyList(),
                featureFlags = com.venomai.free.data.remote.RemoteFeatureFlags()
            )
            val setup = Json.parseToJsonElement(raw).jsonObject["setup"]!!.jsonObject
            val declNames = setup["tools"]!!.jsonArray.first().jsonObject["functionDeclarations"]!!.jsonArray
                .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
                .toSet()
            val sysText = setup["systemInstruction"]!!.jsonObject["parts"]!!.jsonArray
                .joinToString("\n") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }

            directPhase3Tools.forEach { tool ->
                assertTrue("[$label] setup.tools must declare '$tool'", tool in declNames)
                assertTrue("[$label] systemInstruction must anchor '$tool' even after tight-TPM truncation", sysText.contains(tool))
            }
        }
    }

    @Test
    fun compactLiveToolsIncludeDirectAlarmTimerAndNotesTools() {
        val compactArr = GeminiLiveClient.buildCompactLiveToolsJsonArray(includeGoogleSearch = false)
        val names = compactArr.first().jsonObject["functionDeclarations"]!!.jsonArray
            .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
            .toSet()

        directPhase3Tools.forEach { tool ->
            assertTrue("Compact Live mode must expose '$tool' directly", tool in names)
        }
    }

    @Test
    fun filterNotesForVoiceQueryMatchesActiveNotesAndProtectsPrivateOnes() {
        val notes = listOf(
            VenomNoteItem(
                id = "1",
                title = "Grocery List",
                content = "Kal grocery leni hai: doodh, chai, bread",
                category = VenomNoteCategory.NOTE,
                tags = listOf("shopping", "home"),
                updatedAtMs = 3000L
            ),
            VenomNoteItem(
                id = "2",
                title = "Bank PIN",
                content = "Secret grocery backup code 1234",
                isLocked = true,
                updatedAtMs = 4000L
            ),
            VenomNoteItem(
                id = "3",
                title = "Old Grocery",
                content = "Deleted note",
                trashedAtMs = 1000L,
                updatedAtMs = 5000L
            ),
            VenomNoteItem(
                id = "4",
                title = "Archived Grocery",
                content = "Archived note",
                archived = true,
                updatedAtMs = 6000L
            ),
            VenomNoteItem(
                id = "5",
                title = "Meeting Notes",
                content = "Discuss launch timeline",
                tags = listOf("work"),
                updatedAtMs = 2000L
            )
        )

        val allActive = Phase7ProductivityMediaTools.filterNotesForVoiceQuery(notes, "")
        assertEquals(listOf("1", "5"), allActive.map { it.id })

        val groceryMatches = Phase7ProductivityMediaTools.filterNotesForVoiceQuery(notes, "grocery")
        assertEquals(listOf("1"), groceryMatches.map { it.id })

        val tagMatches = Phase7ProductivityMediaTools.filterNotesForVoiceQuery(notes, "work")
        assertEquals(listOf("5"), tagMatches.map { it.id })

        assertFalse(allActive.any { it.isLocked || it.isInTrash || it.archived })
    }

    @Test
    fun fromDeviceHealthMapsAllHudGaugesAndPingHistoryWithoutMissingValues() {
        val health = DeviceHealthSnapshot(
            model = "Samsung SM-S928B",
            androidVersion = "14",
            sdkInt = 34,
            batteryPct = 65,
            batteryTempC = 35.2f,
            batteryVoltageMv = 3980,
            batteryHealth = "Good",
            isCharging = false,
            ramUsedMb = 6144L,
            ramTotalMb = 8192L,
            ramUsedPct = 75,
            storageUsedBytes = 50L * 1024L * 1024L * 1024L,
            storageTotalBytes = 128L * 1024L * 1024L * 1024L,
            storageFreeBytes = 78L * 1024L * 1024L * 1024L,
            storageFreePct = 60.9f,
            networkType = "Mobile Data",
            tcpPingMs = 42L,
            userAppsCount = 50,
            systemAppsCount = 120
        )

        val snap = JarvisHudLiveDataEngine.fromDeviceHealth(health, previousHistory = listOf(38, 40))

        assertEquals(65, snap.batteryPct)
        assertEquals(35.2f, snap.tempC)
        assertEquals(75, snap.ramUsedPct)
        assertNotNull(snap.ramUsedGb)
        assertNotNull(snap.ramTotalGb)
        assertEquals(39, snap.storageUsedPct)
        assertNotNull(snap.storageFreeGb)
        assertNotNull(snap.storageTotalGb)
        assertEquals("Mobile Data", snap.networkLabel)
        assertEquals(42, snap.pingMs)
        assertEquals(listOf(38, 40, 42), snap.pingHistory)
        assertEquals("Android 14", snap.androidVersion)
        assertEquals("Samsung SM-S928B", snap.deviceModel)
    }
}
