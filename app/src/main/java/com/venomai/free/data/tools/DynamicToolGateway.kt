package com.venomai.free.data.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class DynamicGatewayStatus(val wireValue: String) {
    VERIFIED("verified"),
    PERMISSION_NEEDED("permission_needed"),
    NOT_CONFIGURED("not_configured"),
    NOT_SUPPORTED("not_supported"),
    FAILED("failed")
}

/**
 * Pure-JVM compact router for `dynamic_tool_gateway(action='search'|'run', ...)`.
 * Unlocks all 97 real Venom AI tools inside the compact Live set without blowing
 * the 65K-TPM prompt budget, while strictly enforcing ToolPolicyManager checks,
 * required-arg validation, and honest typed result classification (zero fake success).
 */
object DynamicToolGateway {

    const val TOOL_NAME = DynamicToolCatalog.DYNAMIC_GATEWAY_TOOL_NAME
    private val json = Json { ignoreUnknownKeys = true }

    fun classifyToolResult(toolName: String, result: ToolExecutionResult): DynamicGatewayStatus {
        val text = "${result.responseText} ${result.chatNotice}".lowercase()
        val needsPermission = listOf(
            "permission",
            "accessibility service",
            "accessibility required",
            "write settings",
            "modify system settings",
            "dnd access",
            "dnd policy access",
            "notification access",
            "notification listener",
            "overlay permission",
            "display over other apps",
            "nearby devices",
            "bluetooth_connect",
            "admin access required",
            "access denied",
            "enable venom"
        ).any { text.contains(it) }

        val notConfigured = listOf(
            "not configured",
            "not linked",
            "not connected",
            "disabled by admin",
            "locked on ",
            "api key",
            "license key required",
            "not ready yet",
            "paused by the user"
        ).any { text.contains(it) }

        val notSupported = listOf(
            "not supported",
            "unknown tool",
            "unsupported",
            "android restricts",
            "cannot bypass",
            "requires android",
            "no flashlight hardware",
            "not available on this device"
        ).any { text.contains(it) }

        return when {
            needsPermission && result.isError -> DynamicGatewayStatus.PERMISSION_NEEDED
            notSupported -> DynamicGatewayStatus.NOT_SUPPORTED
            notConfigured && result.isError -> DynamicGatewayStatus.NOT_CONFIGURED
            result.isError -> DynamicGatewayStatus.FAILED
            needsPermission -> DynamicGatewayStatus.PERMISSION_NEEDED
            else -> DynamicGatewayStatus.VERIFIED
        }
    }

    fun formatTypedResult(
        status: DynamicGatewayStatus,
        toolName: String,
        detail: String
    ): String = buildJsonObject {
        put("status", status.wireValue)
        put("tool", toolName)
        put("detail", detail)
    }.toString()

    suspend fun execute(
        args: JsonObject,
        policyGate: (policyKey: String) -> String?,
        toolRunner: suspend (canonicalName: String, parsedArgs: JsonObject) -> ToolExecutionResult
    ): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        return when (action) {
            "", "search", "find", "list" -> {
                val query = args["query"]?.jsonPrimitive?.contentOrNull
                    ?: args["tool_name"]?.jsonPrimitive?.contentOrNull
                    ?: ""
                val matches = DynamicToolCatalog.search(query, limit = 8)
                ToolExecutionResult(
                    responseText = DynamicToolCatalog.formatSearchResponseJson(query, matches),
                    chatNotice = if (matches.isNotEmpty()) "Found ${matches.size} tool(s)" else "No matching tool"
                )
            }

            "run", "exec", "execute", "call" -> {
                val requestedName = args["tool_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (requestedName.isEmpty()) {
                    return ToolExecutionResult(
                        responseText = formatTypedResult(
                            DynamicGatewayStatus.FAILED,
                            TOOL_NAME,
                            "Missing 'tool_name' for action='run'. Use action='search' first to find the exact canonical tool name."
                        ),
                        chatNotice = "missing tool_name",
                        isError = true
                    )
                }

                val entry = DynamicToolCatalog.resolveCanonical(requestedName)
                if (entry == null) {
                    val suggestions = DynamicToolCatalog.search(requestedName, limit = 3).joinToString(", ") { it.name }
                    val hint = if (suggestions.isNotBlank()) " Closest tools: $suggestions." else ""
                    return ToolExecutionResult(
                        responseText = formatTypedResult(
                            DynamicGatewayStatus.NOT_SUPPORTED,
                            requestedName,
                            "No registered tool matches '$requestedName'.$hint"
                        ),
                        chatNotice = "tool not found",
                        isError = true
                    )
                }

                if (entry.isInternalOrMeta || entry.name == TOOL_NAME) {
                    return ToolExecutionResult(
                        responseText = formatTypedResult(
                            DynamicGatewayStatus.NOT_SUPPORTED,
                            entry.name,
                            "Recursive dynamic_tool_gateway calls are blocked."
                        ),
                        chatNotice = "recursive call blocked",
                        isError = true
                    )
                }

                // Mandatory ToolPolicyManager enforcement before execution
                val policyBlockReason = policyGate(entry.rtdbPolicyKey)
                if (!policyBlockReason.isNullOrBlank()) {
                    return ToolExecutionResult(
                        responseText = formatTypedResult(
                            DynamicGatewayStatus.NOT_CONFIGURED,
                            entry.name,
                            policyBlockReason
                        ),
                        chatNotice = "blocked by policy",
                        isError = true
                    )
                }

                val rawArgsJson = args["args_json"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val parsedArgs: JsonObject = if (rawArgsJson.isEmpty()) {
                    buildJsonObject {}
                } else {
                    runCatching { json.parseToJsonElement(rawArgsJson).jsonObject }.getOrElse { err ->
                        return ToolExecutionResult(
                            responseText = formatTypedResult(
                                DynamicGatewayStatus.FAILED,
                                entry.name,
                                "Invalid args_json: ${err.message ?: "must be a JSON object"}."
                            ),
                            chatNotice = "invalid args_json",
                            isError = true
                        )
                    }
                }

                val missingRequired = entry.requiredArgs.filter { key ->
                    val el = parsedArgs[key]
                    el == null || el.toString().trim().trim('"').isEmpty()
                }
                if (missingRequired.isNotEmpty()) {
                    return ToolExecutionResult(
                        responseText = formatTypedResult(
                            DynamicGatewayStatus.FAILED,
                            entry.name,
                            "Missing required argument(s) for '${entry.name}': ${missingRequired.joinToString(", ")}. Required schema: ${entry.paramsSchemaJson}"
                        ),
                        chatNotice = "missing args",
                        isError = true
                    )
                }

                val rawOutcome = runCatching {
                    toolRunner(entry.name, parsedArgs)
                }.getOrElse { err ->
                    ToolExecutionResult(
                        responseText = "${entry.name} failed: ${err.javaClass.simpleName}: ${err.message ?: "unexpected error"}",
                        chatNotice = "${entry.name} failed",
                        isError = true
                    )
                }

                val status = classifyToolResult(entry.name, rawOutcome)
                ToolExecutionResult(
                    responseText = formatTypedResult(status, entry.name, rawOutcome.responseText),
                    chatNotice = rawOutcome.chatNotice.ifBlank { "${entry.name}: ${status.wireValue}" },
                    isError = rawOutcome.isError || status == DynamicGatewayStatus.FAILED || status == DynamicGatewayStatus.PERMISSION_NEEDED
                )
            }

            else -> ToolExecutionResult(
                responseText = formatTypedResult(
                    DynamicGatewayStatus.FAILED,
                    TOOL_NAME,
                    "Invalid action '$action'. Use action='search' or action='run'."
                ),
                chatNotice = "invalid action",
                isError = true
            )
        }
    }
}
