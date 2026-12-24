package com.venomai.free.data.tools

import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.model.UltraBatterySaverConfig
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1UtilityToolsTest {

    @Test
    fun ultraBatterySaverThresholdIsClampedBetween5And50() {
        assertEquals(5, UltraBatterySaverConfig(autoThresholdPercent = 1).clampedThreshold())
        assertEquals(50, UltraBatterySaverConfig(autoThresholdPercent = 95).clampedThreshold())
        assertEquals(20, UltraBatterySaverConfig(autoThresholdPercent = 20).clampedThreshold())
    }

    @Test
    fun all41ToolsAreUniqueAndGoogleSearchGroundingIsDeclared() {
        val toolsArray = GeminiLiveClient.buildAllToolsJsonArray()
        assertEquals(2, toolsArray.size)
        val declarations = toolsArray[0].jsonObject["functionDeclarations"]!!.jsonArray
        val names = declarations.map { it.jsonObject["name"]!!.jsonPrimitive.content }

        assertEquals(103, names.size)
        assertEquals(103, names.distinct().size)

        Phase1UtilityToolsExecutor.SUPPORTED_TOOL_NAMES.forEach { expected ->
            assertTrue("Missing Phase 1 tool $expected", expected in names)
        }
        assertTrue("googleSearch block must be present", toolsArray[1].jsonObject.containsKey("googleSearch"))
    }
}
