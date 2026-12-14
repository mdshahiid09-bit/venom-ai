package com.venomai.free.data.live

import com.venomai.free.brain.AIToolOrchestrator
import com.venomai.free.security.AntiCheatDeviceLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveToolAuditTest {

    @Test
    fun declaredLiveToolsIncludeAllGatewayAndRunWebsiteDeclarations() {
        val names = GeminiLiveClient.getLiveDeclaredToolNames()
        assertEquals(67, names.size)
        assertEquals(67, GeminiLiveClient.getTotalDeclaredToolCount())
        assertTrue(names.contains("run_website"))
        assertTrue(names.contains("task_agent_gateway"))
        assertTrue(names.contains("hidden_terminal_gateway"))
        assertTrue(names.contains("image_generate"))
        assertTrue(names.contains("whatsapp_automation_gateway"))
        assertTrue(names.contains("admin_feature_lab"))
    }

    @Test
    fun runWebsiteSchemaAllowsAllLifecycleActions() {
        val actions = listOf("start", "stop", "refresh", "open_chrome", "status")
        actions.forEach { action ->
            val call = LiveFunctionCall(
                id = "id_$action",
                name = "run_website",
                args = kotlinx.serialization.json.buildJsonObject {
                    put("action", kotlinx.serialization.json.JsonPrimitive(action))
                }
            )
            assertNull("Expected $action to pass argument validation", AIToolOrchestrator.validateCallArguments(call))
        }
    }

    @Test
    fun istServerQuotaDateKeyFormatsCleanly() {
        val key = AntiCheatDeviceLock.currentIstDateKey(0L)
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}""").matches(key))
    }
}
