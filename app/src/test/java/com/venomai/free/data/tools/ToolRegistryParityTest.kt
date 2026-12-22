package com.venomai.free.data.tools

import com.venomai.free.data.live.GeminiLiveClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Permanent CI zero-mismatch contract test.
 * Fails automatically if:
 *  1) Any tool has a duplicate canonical name or conflicting alias.
 *  2) Any tool lacks a non-blank description, valid JSON schema, or handler binding.
 *  3) Any tool in GeminiLiveClient declarations or docs/TOOLS.md is missing from DynamicToolCatalog.
 *  4) dynamic_tool_gateway bypasses ToolPolicyManager policy checks or allows recursive invocation.
 */
class ToolRegistryParityTest {

    @Test
    fun catalogHasNoDuplicateNamesOrConflictingAliasesAndValidSchemas() {
        val seenNames = HashSet<String>()
        val seenAliases = HashSet<String>()

        DynamicToolCatalog.entries.forEach { entry ->
            val normName = entry.name.trim().lowercase()
            assertTrue("Tool name must not be blank", normName.isNotBlank())
            assertTrue("Duplicate canonical tool name: ${entry.name}", seenNames.add(normName))
            assertTrue("Tool '${entry.name}' must have non-blank description", entry.description.isNotBlank())
            assertTrue("Tool '${entry.name}' must have non-blank requiresPermission", entry.requiresPermission.isNotBlank())
            assertTrue("Tool '${entry.name}' must have non-blank rtdbPolicyKey", entry.rtdbPolicyKey.isNotBlank())
            assertNotNull("Tool '${entry.name}' must have a handler binding", entry.handlerBinding)
            assertTrue(
                "Tool '${entry.name}' has invalid JSON schema: ${entry.paramsSchemaJson}",
                DynamicToolCatalog.isValidSchemaJson(entry.paramsSchemaJson)
            )
            entry.aliases.forEach { rawAlias ->
                val alias = rawAlias.trim().lowercase()
                assertTrue("Blank alias on '${entry.name}'", alias.isNotBlank())
                assertTrue("Conflicting duplicate alias '$alias' on '${entry.name}'", seenAliases.add(alias))
            }
        }

        // No alias may collide with any canonical tool name
        seenAliases.forEach { alias ->
            assertFalse("Alias '$alias' collides with a canonical tool name!", alias in seenNames)
        }
    }

    @Test
    fun catalogMatchesGeminiLiveDeclarationsAndCompactSetExactly() {
        val fullArr = GeminiLiveClient.buildAllToolsJsonArray(includeGoogleSearch = false)
        val fullNames = fullArr.first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
            .toSet()

        val catalogNames = DynamicToolCatalog.entries.map { it.name }.toSet()
        val missingInCatalog = fullNames - catalogNames
        val missingInLive = catalogNames - fullNames
        assertTrue("Declared tools missing from DynamicToolCatalog: $missingInCatalog", missingInCatalog.isEmpty())
        assertTrue("DynamicToolCatalog entries missing from GeminiLiveClient declarations: $missingInLive", missingInLive.isEmpty())

        val compactArr = GeminiLiveClient.buildCompactLiveToolsJsonArray(includeGoogleSearch = false)
        val compactNames = compactArr.first().jsonObject["functionDeclarations"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
            .toSet()
        assertTrue("Compact Live set must include dynamic_tool_gateway", DynamicToolGateway.TOOL_NAME in compactNames)
        assertEquals(
            "DynamicToolCatalog compact flag mismatch vs GeminiLiveClient.buildCompactLiveToolsJsonArray()",
            compactNames,
            DynamicToolCatalog.compactLiveToolNames()
        )
    }

    @Test
    fun catalogMatchesDocsToolsMdExactly() {
        val docsFile = listOf(File("../docs/TOOLS.md"), File("docs/TOOLS.md")).firstOrNull { it.exists() }
        assertNotNull("docs/TOOLS.md must exist for parity check", docsFile)
        val text = docsFile!!.readText()
        val tableRowRegex = Regex("""^\|\s*\d+\s*\|\s*`([a-z0-9_]+)`\s*\|""", RegexOption.MULTILINE)
        val docToolNames = tableRowRegex.findAll(text).map { it.groupValues[1] }.toSet()

        val catalogNames = DynamicToolCatalog.entries.map { it.name }.toSet()
        val missingInCatalog = docToolNames - catalogNames
        val missingInDocs = catalogNames - docToolNames
        assertTrue("Tools listed in docs/TOOLS.md missing from DynamicToolCatalog: $missingInCatalog", missingInCatalog.isEmpty())
        assertTrue("DynamicToolCatalog tools missing from docs/TOOLS.md: $missingInDocs", missingInDocs.isEmpty())
    }

    @Test
    fun dynamicToolGatewayEnforcesPolicyBlocksRecursionAndClassifiesHonestly() = runBlocking {
        // 1. Search finds hidden tool (dark_mode_tool)
        val searchRes = DynamicToolGateway.execute(
            args = buildJsonObject {
                put("action", "search")
                put("query", "dark mode")
            },
            policyGate = { null },
            toolRunner = { _, _ -> ToolExecutionResult("should not execute", "") }
        )
        assertFalse(searchRes.isError)
        assertTrue(searchRes.responseText.contains("dark_mode_tool"))

        // 2. Policy gate MUST run before toolRunner and block execution when denied
        var runnerCalled = false
        val policyCheckedKeys = mutableListOf<String>()
        val blockedRes = DynamicToolGateway.execute(
            args = buildJsonObject {
                put("action", "run")
                put("tool_name", "forget")
                put("args_json", """{"about":"chai"}""")
            },
            policyGate = { key ->
                policyCheckedKeys += key
                "Disabled by admin RTDB policy"
            },
            toolRunner = { _, _ ->
                runnerCalled = true
                ToolExecutionResult("ok", "ok")
            }
        )
        assertTrue(blockedRes.isError)
        assertFalse("toolRunner must NOT be invoked when policy blocks tool", runnerCalled)
        assertEquals(listOf("forget"), policyCheckedKeys)
        val blockedJson = Json.parseToJsonElement(blockedRes.responseText).jsonObject
        assertEquals("not_configured", blockedJson["status"]?.jsonPrimitive?.contentOrNull)

        // 3. Required arg validation rejects missing required arg before execution
        val missingArgRes = DynamicToolGateway.execute(
            args = buildJsonObject {
                put("action", "run")
                put("tool_name", "forget")
                put("args_json", "{}")
            },
            policyGate = { null },
            toolRunner = { _, _ ->
                runnerCalled = true
                ToolExecutionResult("ok", "ok")
            }
        )
        assertTrue(missingArgRes.isError)
        assertFalse(runnerCalled)

        // 4. Recursive self-call blocked
        val recursiveRes = DynamicToolGateway.execute(
            args = buildJsonObject {
                put("action", "run")
                put("tool_name", "dynamic_tool_gateway")
                put("args_json", """{"action":"search","query":"x"}""")
            },
            policyGate = { null },
            toolRunner = { _, _ -> ToolExecutionResult("should never run", "") }
        )
        assertTrue(recursiveRes.isError)
        assertTrue(recursiveRes.responseText.contains("Recursive"))

        // 5. Honest status classification (zero fake success)
        assertEquals(
            DynamicGatewayStatus.PERMISSION_NEEDED,
            DynamicToolGateway.classifyToolResult(
                "get_recent_notifications",
                ToolExecutionResult("Notification Access is disabled.", "enable Notification Access", isError = true)
            )
        )
        assertEquals(
            DynamicGatewayStatus.NOT_SUPPORTED,
            DynamicToolGateway.classifyToolResult(
                "battery_saver_mode_tool",
                ToolExecutionResult("Android restricts apps from toggling system Battery Saver directly.", "battery saver: OFF")
            )
        )
        assertEquals(
            DynamicGatewayStatus.FAILED,
            DynamicToolGateway.classifyToolResult(
                "open_app",
                ToolExecutionResult("app not found: nonexistent", "not found", isError = true)
            )
        )
        assertEquals(
            DynamicGatewayStatus.VERIFIED,
            DynamicToolGateway.classifyToolResult(
                "dark_mode_tool",
                ToolExecutionResult("App Dark Mode ON applied immediately.", "dark mode on")
            )
        )
    }
}
