package com.venomai.free.brain

import com.venomai.free.brain.tools.AppToolRegistry
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.live.LiveFunctionCall
import com.venomai.free.data.tools.DeviceToolsExecutor
import com.venomai.free.data.tools.ToolExecutionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

data class OrchestratedToolRun(
    val call: LiveFunctionCall,
    val result: ToolExecutionResult,
    val wireResponse: String
)

class AIToolOrchestrator(
    private val executor: DeviceToolsExecutor,
    private val validator: AIResponseValidator,
    private val responseProcessor: AIResponseProcessor
) {
    private val launchTools = setOf("open_app", "play_youtube", "send_whatsapp_message", "call_contact")
    private val liveStatusTools = setOf("get_time", "get_battery", "get_brightness", "get_wifi_status", "get_bluetooth_status", "get_dnd_status", "get_recent_notifications")
    private var lastToolSignature: String = ""
    private var consecutiveSameSignatureCount: Int = 0

    fun resetSessionGuards() {
        lastToolSignature = ""
        consecutiveSameSignatureCount = 0
    }

    /**
     * Orders calls (device controls before foreground app launches), enforces max tools per turn,
     * anti-loop limits, argument validation, per-tool timeout, and cancellation-safe off-Main execution.
     */
    suspend fun executeBatch(
        calls: List<LiveFunctionCall>,
        onToolStarted: (LiveFunctionCall) -> String,
        onToolFinished: (chipId: String, LiveFunctionCall, ToolExecutionResult) -> Unit,
        maxToolsOverride: Int = MAX_TOOLS_PER_TURN,
        blockedTools: Set<String> = emptySet(),
        planLabel: String = "FREE",
        lockMessageOverride: String = "",
        customAppToolExecutor: (suspend (LiveFunctionCall) -> ToolExecutionResult?)? = null
    ): List<OrchestratedToolRun> {
        val ordered = calls.sortedBy { if (it.name in launchTools) 1 else 0 }
        val outputs = mutableListOf<OrchestratedToolRun>()
        val seenInTurn = mutableSetOf<String>()

        ordered.forEachIndexed { index, call ->
            val chipId = onToolStarted(call)
            val signature = "${call.name}:${call.args}"

            // 0. Plan entitlement guard (blocks tools cleanly on Free until License Key activated)
            if (call.name in blockedTools) {
                val msg = lockMessageOverride.ifBlank {
                    "${call.name} locked on $planLabel plan. Pehle license key activate karo."
                }
                val res = ToolExecutionResult(
                    responseText = msg,
                    chatNotice = "License key required",
                    isError = true
                )
                onToolFinished(chipId, call, res)
                val exactWire = "LOCKED: Speak this exact Admin-configured message to the user without substituting hardcoded text: \"$msg\""
                outputs.add(OrchestratedToolRun(call, res, exactWire))
                return@forEachIndexed
            }

            // 1. Max tools per turn guard (plan-aware)
            val effectiveMaxTools = maxToolsOverride.coerceIn(1, MAX_TOOLS_PER_TURN)
            if (index >= effectiveMaxTools) {
                val res = ToolExecutionResult(
                    responseText = "Plan tool limit ($effectiveMaxTools per command on $planLabel) reached. Skipped ${call.name}.",
                    chatNotice = "plan limit reached",
                    isError = true
                )
                onToolFinished(chipId, call, res)
                val exactWire = "LOCKED: Speak this exact Admin-configured message to the user without substituting hardcoded text: \"$msg\""
                outputs.add(OrchestratedToolRun(call, res, exactWire))
                return@forEachIndexed
            }

            // 2. Infinite loop / duplicate call prevention (live read-only sensors/clock are always allowed across turns)
            val isDuplicateInTurn = !seenInTurn.add(signature)
            val isLiveStatusTool = call.name in liveStatusTools
            if (!isLiveStatusTool) {
                if (signature == lastToolSignature) {
                    consecutiveSameSignatureCount++
                } else {
                    lastToolSignature = signature
                    consecutiveSameSignatureCount = 1
                }
            }
            if (isDuplicateInTurn || (!isLiveStatusTool && consecutiveSameSignatureCount > MAX_CONSECUTIVE_SAME_TOOL)) {
                val res = ToolExecutionResult(
                    responseText = "Loop guard prevented repeating ${call.name} with identical arguments.",
                    chatNotice = "duplicate call skipped",
                    isError = true
                )
                onToolFinished(chipId, call, res)
                val exactWire = "LOCKED: Speak this exact Admin-configured message to the user without substituting hardcoded text: \"$msg\""
                outputs.add(OrchestratedToolRun(call, res, exactWire))
                return@forEachIndexed
            }

            // 3. Pre-execution argument validation
            val argError = validateToolArgs(call.name, call.args)
            if (argError != null) {
                val res = ToolExecutionResult(
                    responseText = "Invalid arguments for ${call.name}: $argError",
                    chatNotice = "invalid arguments",
                    isError = true
                )
                onToolFinished(chipId, call, res)
                val exactWire = "LOCKED: Speak this exact Admin-configured message to the user without substituting hardcoded text: \"$msg\""
                outputs.add(OrchestratedToolRun(call, res, exactWire))
                return@forEachIndexed
            }

            // 4. Execute tool off Main thread with bounded timeout and strict CancellationException propagation
            if (call.name in launchTools && index > 0) {
                delay(150L)
            }
            val timeoutMs = if (call.name == "play_youtube") YOUTUBE_TIMEOUT_MS else TOOL_TIMEOUT_MS
            val rawResult = withContext(Dispatchers.IO) {
                try {
                    withTimeout(timeoutMs) {
                        if ((AppToolRegistry.isApprovedAppTool(call.name) || call.name == "run_website") && customAppToolExecutor != null) {
                            customAppToolExecutor(call) ?: ToolExecutionResult(
                                responseText = "${call.name} failed: no handler registered",
                                chatNotice = "handler missing",
                                isError = true
                            )
                        } else {
                            executor.execute(call.name, call.args)
                        }
                    }
                } catch (e: TimeoutCancellationException) {
                    ToolExecutionResult(
                        responseText = "${call.name} timed out after ${timeoutMs / 1000L} seconds.",
                        chatNotice = "timed out",
                        isError = true
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ToolExecutionResult(
                        responseText = "${call.name} failed: ${e.localizedMessage ?: "unexpected error"}",
                        chatNotice = "execution failed",
                        isError = true
                    )
                }
            }

            // 5. Post-execution validation (prevents contradictory/empty success claims)
            val validated = validator.validateToolOutcome(call.name, rawResult)
            onToolFinished(chipId, call, validated)
            outputs.add(
                OrchestratedToolRun(
                    call = call,
                    result = validated,
                    wireResponse = responseProcessor.formatToolOutcomeForModel(call.name, validated)
                )
            )
        }

        return outputs
    }

    companion object {
        const val MAX_TOOLS_PER_TURN = 6
        const val MAX_CONSECUTIVE_SAME_TOOL = 2
        const val TOOL_TIMEOUT_MS = 12_000L
        const val YOUTUBE_TIMEOUT_MS = 28_000L

        fun validateToolArgs(name: String, args: JsonObject): String? {
            fun str(key: String) = args[key]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            fun hasNumber(key: String): Boolean {
                val p = args[key]?.jsonPrimitive ?: return false
                return p.doubleOrNull != null || p.intOrNull != null ||
                    p.contentOrNull?.trim()?.removeSuffix("%")?.toDoubleOrNull() != null
            }

            if (AppToolRegistry.isApprovedAppTool(name)) {
                return AppToolRegistry.validateArgs(name, args)
            }
            return when (name) {
                "open_app" -> if (str("name").isEmpty()) "app 'name' is required" else null
                "play_youtube" -> {
                    val action = str("action").lowercase().ifBlank { "play" }
                    when (action) {
                        "pause", "resume", "next", "previous", "stop" -> null
                        "play" -> if (str("query").isEmpty()) "song or video 'query' is required to play on YouTube" else null
                        else -> "unsupported play_youtube action '$action'"
                    }
                }
                "set_volume" -> if (!hasNumber("percent")) "numeric 'percent' (0-100) is required" else null
                "set_brightness" -> if (!hasNumber("percent")) "numeric 'percent' (0-100) is required" else null
                "send_whatsapp_message" -> when {
                    str("recipient").isEmpty() -> "'recipient' is required"
                    else -> null
                }
                "manage_favorite_contacts" -> {
                    val act = str("action").lowercase()
                    when {
                        act.isEmpty() -> "'action' is required (list, search, add, update, delete)"
                        act !in setOf("list", "search", "add", "update", "delete") -> "unsupported action '$act'"
                        act == "add" && str("name").isEmpty() -> "contact 'name' is required for add"
                        act == "add" && str("phone").isEmpty() && str("phoneNumber").isEmpty() -> "phone number is required for add"
                        else -> null
                    }
                }
                "run_website" -> {
                    val act = str("action").lowercase()
                    when {
                        act.isEmpty() -> "'action' is required (start, stop, refresh, open_chrome, status)"
                        act !in setOf("start", "stop", "refresh", "open_chrome", "status") -> "unsupported run_website action '$act'"
                        else -> null
                    }
                }
                "search_contact" -> if (str("name").isEmpty()) "contact 'name' is required" else null
                "call_contact" -> if (str("name").isEmpty()) "contact 'name' is required" else null
                "remember" -> when {
                    str("fact").isEmpty() -> "'fact' is required"
                    DeveloperIdentity.isProtectedIdentityOverrideAttempt(str("fact")) ->
                        "Official app, assistant, and developer identity is permanently locked and cannot be overwritten in memory."
                    else -> null
                }
                "forget" -> when {
                    str("about").isEmpty() -> "'about' topic is required"
                    DeveloperIdentity.isProtectedIdentityOverrideAttempt(str("about")) ->
                        "Official app, assistant, and developer identity is permanently locked and cannot be deleted."
                    else -> null
                }
                "set_dnd" -> {
                    val mode = str("mode").lowercase()
                    val allowed = setOf("", "priority", "total_silence", "alarms_only", "none", "silent", "alarms")
                    if (mode !in allowed) "invalid DND mode '$mode'" else null
                }
                else -> null
            }
        }
    }
}
