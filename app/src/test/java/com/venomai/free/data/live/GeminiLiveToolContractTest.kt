package com.venomai.free.data.live

import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.remote.RtdbPublicSnapshot
import com.venomai.free.data.tools.ToolPolicyManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveToolContractTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parseFunctionCallsAndBuildMatchingToolResponsesPayload() {
        val rawServerFrame = """
            {
              "toolCall": {
                "functionCalls": [
                  {"id": "call_1", "name": "open_app", "args": {"name": "YouTube"}},
                  {"id": "call_2", "name": "get_battery", "args": {}}
                ]
              }
            }
        """.trimIndent()

        val calls = GeminiLiveClient.parseFunctionCallsFromJson(rawServerFrame)
        assertEquals(2, calls.size)
        assertEquals("call_1", calls[0].id)
        assertEquals("open_app", calls[0].name)
        assertEquals("YouTube", calls[0].args["name"]?.jsonPrimitive?.content)
        assertEquals("call_2", calls[1].id)
        assertEquals("get_battery", calls[1].name)

        val responseJson = GeminiLiveClient.buildToolResponsesPayloadJson(
            listOf(
                Triple("call_1", "open_app", "Opened YouTube"),
                Triple("call_2", "get_battery", "Battery 82%")
            )
        )
        val parsedResp = json.parseToJsonElement(responseJson).jsonObject
        val fnResps = parsedResp["toolResponse"]!!.jsonObject["functionResponses"]!!.jsonArray
        assertEquals(2, fnResps.size)
        assertEquals("call_1", fnResps[0].jsonObject["id"]!!.jsonPrimitive.content)
        assertEquals("open_app", fnResps[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("Opened YouTube", fnResps[0].jsonObject["response"]!!.jsonObject["result"]!!.jsonPrimitive.content)
        assertEquals("call_2", fnResps[1].jsonObject["id"]!!.jsonPrimitive.content)
        assertEquals("get_battery", fnResps[1].jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun defaultStableLiveModelUsesCompactSafeBlockingContract() {
        assertEquals("gemini-3.8-live", GeminiLiveClient.DEFAULT_STABLE_LIVE_MODEL)
        listOf("gemini-3.8-live", "gemini-live-1").forEach { modelId ->
            assertTrue("$modelId must use compact tool payload", GeminiLiveClient.isTightTpmLiveModel(modelId))
            assertNull("$modelId must omit thinkingConfig", LiveModelCapabilities.resolveThinkingConfigMap(modelId))
            assertFalse("$modelId must omit affective dialog", LiveModelCapabilities.shouldIncludeAffectiveDialog(modelId))
            assertFalse("$modelId must keep standard blocking tool calling", LiveModelCapabilities.requiresNonBlockingTools(modelId))
        }
        val compactDecls = GeminiLiveClient.buildCompactLiveToolsJsonArray(
            includeGoogleSearch = false,
            nonBlockingTools = false,
            forceNonBlockingAllTools = false
        ).first().jsonObject["functionDeclarations"]!!.jsonArray
        compactDecls.forEach { el ->
            assertFalse("Default compact tools must not force NON_BLOCKING", el.jsonObject.containsKey("behavior"))
        }
    }

    @Test
    fun coreCommandToolsAreAllowedByDefaultPolicySnapshot() {
        val defaultSnapshot = RtdbPublicSnapshot()
        listOf("open_app", "set_torch", "get_battery", "play_youtube", "task_queue_gateway").forEach { tool ->
            val decision = ToolPolicyManager.checkToolAccess(
                toolName = tool,
                effectiveTier = PlanTier.FREE,
                snapshot = defaultSnapshot,
                isOwnerBypass = false
            )
            assertTrue("Expected $tool allowed by default policy, got: ${decision.reason}", decision.allowed)
        }
    }
}
