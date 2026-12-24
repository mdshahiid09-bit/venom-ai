package com.venomai.free

import com.venomai.free.brain.tools.AppToolRegistry
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanEntitlements
import com.venomai.free.data.model.PlanTier
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllToolsBaselineRegistryTest {

    @Test
    fun all82ToolsAreRegisteredWithZeroDuplicatesAndValidDescriptions() {
        val fullArr = GeminiLiveClient.buildAllToolsJsonArray(includeGoogleSearch = false)
        val decls = fullArr.first().jsonObject["functionDeclarations"]!!.jsonArray
        assertEquals("Total registered tool count must remain 103", 103, decls.size)

        val seen = HashSet<String>()
        decls.forEach { el ->
            val obj = el.jsonObject
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val desc = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
            assertTrue("Tool name must not be blank", name.isNotBlank())
            assertTrue("Duplicate tool declaration found: $name", seen.add(name))
            assertTrue("Tool '$name' must have a non-blank description", desc.isNotBlank())
        }

        // Verify all 8 AppToolRegistry tools are included in live declarations
        AppToolRegistry.approvedToolNames.forEach { appTool ->
            assertTrue("Approved app tool '$appTool' must be registered in GeminiLiveClient", appTool in seen)
        }

        // Verify all 49 compact Live tools (48 essential + dynamic_tool_gateway) exist in the full 103-tool registry
        val compactArr = GeminiLiveClient.buildCompactLiveToolsJsonArray(includeGoogleSearch = false)
        val compactDecls = compactArr.first().jsonObject["functionDeclarations"]!!.jsonArray
        assertEquals(49, compactDecls.size)
        val compactNames = compactDecls.map { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty() }.toSet()
        listOf(
            "get_device_info", "get_storage_info", "smart_thermal_cooling_guard", "get_network_info",
            "set_alarm", "set_timer", "add_note", "search_notes", "list_notes",
            "dynamic_tool_gateway"
        ).forEach { diag ->
            assertTrue("Compact Live tools must include '$diag'", diag in compactNames)
        }
        compactDecls.forEach { el ->
            val name = el.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            assertTrue("Compact tool '$name' must exist in full 103-tool registry", name in seen)
        }
    }

    @Test
    fun paidLockEnforcesFreeVsProEntitlementsCorrectly() {
        val freeEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.FREE, status = LicenseStatus.FREE)
        )
        assertFalse("Free tier must NOT unlock all paid tools by default", freeEnt.allToolsAllowed)
        assertTrue("Core paid tools must be listed in ALL_LOCKED_TOOLS", "set_torch" in PlanEntitlements.ALL_LOCKED_TOOLS)
        assertTrue("read_screen_tool must be in ALL_LOCKED_TOOLS", "read_screen_tool" in PlanEntitlements.ALL_LOCKED_TOOLS)
        assertTrue("get_exact_location must be in ALL_LOCKED_TOOLS (PAID only)", "get_exact_location" in PlanEntitlements.ALL_LOCKED_TOOLS)
        assertFalse("Screen Vision Edge Glow tools must stay 100% FREE", "set_edge_style" in PlanEntitlements.ALL_LOCKED_TOOLS)

        val now = System.currentTimeMillis()
        val proEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(
                planTier = PlanTier.PRO,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = now + 86_400_000L * 15L
            )
        )
        assertTrue("Active PRO license must unlock all tools", proEnt.allToolsAllowed)
    }
}
