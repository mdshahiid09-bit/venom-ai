package com.venomai.free.taskagent

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.charset.StandardCharsets
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Single Source of Truth Permission Policy shared identically across:
 *   - Android Composer Shield pill
 *   - Settings -> Permissions screen
 *   - SharedPreferences persistence (`venom_agy_permission_policy`)
 *   - `~/.gemini/antigravity-cli/settings.json`
 *   - `venom_agy_bridge.mjs` (`/v1/permissions/mode`, `/v1/permissions/rules`, `/v1/chat/stream`)
 *   - `.agents/hooks.json` `PreToolUse` hook gate
 */
enum class AgyPolicyMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val agyCliMode: String
) {
    ASK(
        id = "ask",
        label = "Ask Every Time",
        shortLabel = "Ask",
        subtitle = "Read-only runs freely; edits & shell commands require approval",
        agyCliMode = "accept-edits"
    ),
    AUTO_EDIT(
        id = "auto_edit",
        label = "Auto-Edit Files",
        shortLabel = "Auto-Edit",
        subtitle = "File reads/edits auto-approve; shell commands & deletes ask",
        agyCliMode = "accept-edits"
    ),
    FULL_ACCESS(
        id = "full_access",
        label = "Full Access",
        shortLabel = "Full Access",
        subtitle = "Auto-approves all tools & commands with zero prompts",
        agyCliMode = "full-access"
    );

    companion object {
        fun fromAnyWire(raw: String?): AgyPolicyMode =
            when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "full_access", "full-access", "auto", "full" -> FULL_ACCESS
                "auto_edit", "auto-edit", "accept-edits", "accept_edits", "proceed-in-sandbox", "proceed_in_sandbox" -> AUTO_EDIT
                "ask", "strict", "plan" -> ASK
                else -> ASK
            }
    }
}

enum class AgyPermissionDecision {
    ALLOW,
    ASK,
    DENY
}

@Serializable
data class AgyAlwaysAllowRule(
    val id: String = UUID.randomUUID().toString(),
    val toolName: String,
    val pattern: String, // Normalized command prefix or path/wildcard ("*" = all invocations of toolName)
    val cwd: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

object AgyPermissionPolicy {

    private val READ_ONLY_TOOLS = setOf(
        "read_file", "view_file", "list_dir", "find_by_name", "grep_search",
        "search_files", "glob", "ls", "stat", "search_web", "web_search",
        "get_status", "sandbox_info"
    )

    private val FILE_EDIT_TOOLS = setOf(
        "write_file", "edit_file", "replace_file_content", "multi_replace_file_content",
        "create_file", "patch_file", "apply_diff", "mkdir", "create_folder"
    )

    private val DESTRUCTIVE_DELETE_TOOLS = setOf(
        "delete_file", "remove_file", "delete_path", "rm", "unlink", "rmdir"
    )

    private val COMMAND_TOOLS = setOf(
        "run_command", "bash", "sh", "shell", "exec", "terminal", "execute_command"
    )

    fun normalizeToolName(raw: String?): String =
        raw.orEmpty().trim().lowercase(Locale.ROOT)

    fun isReadOnlyTool(toolName: String): Boolean =
        normalizeToolName(toolName) in READ_ONLY_TOOLS

    fun isFileEditTool(toolName: String): Boolean =
        normalizeToolName(toolName) in FILE_EDIT_TOOLS

    fun isDestructiveDeleteTool(toolName: String): Boolean =
        normalizeToolName(toolName) in DESTRUCTIVE_DELETE_TOOLS

    fun isCommandTool(toolName: String): Boolean =
        normalizeToolName(toolName) in COMMAND_TOOLS

    /**
     * Produces a stable normalized pattern for persistent `Always allow` rules.
     * - For shell commands: collapses whitespace and keeps the exact trimmed command (capped 180 chars).
     * - For file tools: normalizes slashes / whitespace.
     */
    fun normalizeRulePattern(toolName: String, rawCommandOrPath: String?): String {
        val clean = rawCommandOrPath.orEmpty().trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return "*"
        val normTool = normalizeToolName(toolName)
        return if (normTool in COMMAND_TOOLS) {
            clean.take(180)
        } else {
            clean.replace('\\', '/').take(240)
        }
    }

    fun ruleMatches(
        rule: AgyAlwaysAllowRule,
        toolName: String,
        commandOrPath: String?,
        cwd: String = ""
    ): Boolean {
        val rTool = normalizeToolName(rule.toolName)
        val tName = normalizeToolName(toolName)
        if (rTool != "*" && rTool != tName) return false
        if (rule.cwd.isNotBlank() && cwd.isNotBlank() && rule.cwd.trimEnd('/') != cwd.trimEnd('/')) {
            return false
        }
        val rPat = rule.pattern.trim()
        if (rPat.isEmpty() || rPat == "*") return true
        val actual = normalizeRulePattern(tName, commandOrPath)
        if (actual == rPat) return true
        if (tName in COMMAND_TOOLS) {
            val firstTok = actual.substringBefore(' ')
            if (rPat == firstTok) return true
            if (actual.startsWith("$rPat ")) return true
        } else {
            if (actual.startsWith(rPat) || actual.endsWith("/$rPat")) return true
        }
        return false
    }

    /**
     * Pure canonical evaluator mirroring `scripts/venom_agy_bridge.mjs` verbatim.
     */
    fun evaluate(
        mode: AgyPolicyMode,
        toolName: String,
        commandOrPath: String? = null,
        cwd: String = "",
        rules: List<AgyAlwaysAllowRule> = emptyList()
    ): AgyPermissionDecision {
        // 1. Full Access ALWAYS allows immediately with zero prompts
        if (mode == AgyPolicyMode.FULL_ACCESS) return AgyPermissionDecision.ALLOW

        // 2. Read-only tools always run cleanly without nagging
        if (isReadOnlyTool(toolName)) return AgyPermissionDecision.ALLOW

        // 3. Persistent Always-Allow rule match
        if (rules.any { ruleMatches(it, toolName, commandOrPath, cwd) }) {
            return AgyPermissionDecision.ALLOW
        }

        // 4. Auto-Edit mode allows non-destructive file create/edit tools automatically
        if (mode == AgyPolicyMode.AUTO_EDIT && isFileEditTool(toolName) && !isDestructiveDeleteTool(toolName)) {
            return AgyPermissionDecision.ALLOW
        }

        // 5. Everything else pauses for live user approval
        return AgyPermissionDecision.ASK
    }
}

object AgyPermissionStore {
    private const val PREFS_NAME = "venom_agy_permission_policy"
    private const val KEY_MODE = "canonical_mode"
    private const val KEY_RULES_JSON = "always_allow_rules_json"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    private val _modeFlow = MutableStateFlow(AgyPolicyMode.ASK)
    val modeFlow: StateFlow<AgyPolicyMode> = _modeFlow.asStateFlow()

    private val _rulesFlow = MutableStateFlow<List<AgyAlwaysAllowRule>>(emptyList())
    val rulesFlow: StateFlow<List<AgyAlwaysAllowRule>> = _rulesFlow.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var bridgeBaseUrl: String = "http://127.0.0.1:8787"

    fun setBridgeUrl(url: String) {
        if (url.isNotBlank()) bridgeBaseUrl = url.trim().trimEnd('/')
    }

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedModeRaw = prefs.getString(KEY_MODE, null)
            val mode = if (savedModeRaw != null) {
                AgyPolicyMode.fromAnyWire(savedModeRaw)
            } else {
                // Migrate cleanly from legacy AgyReferencePreferences once
                val legacyRaw = context.applicationContext
                    .getSharedPreferences("venom_agy_reference_prefs", Context.MODE_PRIVATE)
                    .getString("tool_permission", null)
                AgyPolicyMode.fromAnyWire(legacyRaw)
            }
            _modeFlow.value = mode
            val rawRules = prefs.getString(KEY_RULES_JSON, null)
            val parsedRules = if (!rawRules.isNullOrBlank()) {
                runCatching { json.decodeFromString<List<AgyAlwaysAllowRule>>(rawRules) }.getOrDefault(emptyList())
            } else emptyList()
            _rulesFlow.value = parsedRules
            initialized = true
        }
    }

    fun setMode(
        context: Context,
        mode: AgyPolicyMode,
        syncToBridge: Boolean = true,
        onBridgeSynced: ((Boolean) -> Unit)? = null
    ) {
        init(context)
        _modeFlow.value = mode
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.id)
            .apply()
        syncLocalSettingsJson(context, mode, _rulesFlow.value.size)
        if (syncToBridge) {
            pushStateToBridge(mode, _rulesFlow.value, onBridgeSynced)
        }
    }

    fun addAlwaysAllowRule(
        context: Context,
        toolName: String,
        commandOrPath: String,
        cwd: String = "",
        syncToBridge: Boolean = true
    ): AgyAlwaysAllowRule {
        init(context)
        val normTool = AgyPermissionPolicy.normalizeToolName(toolName).ifBlank { "run_command" }
        val normPat = AgyPermissionPolicy.normalizeRulePattern(normTool, commandOrPath)
        val rule = AgyAlwaysAllowRule(
            toolName = normTool,
            pattern = normPat,
            cwd = cwd.trim()
        )
        val existing = _rulesFlow.value
        val next = (existing.filterNot {
            it.toolName.equals(normTool, true) && it.pattern == normPat && it.cwd == rule.cwd
        } + rule).takeLast(120)
        _rulesFlow.value = next
        persistRules(context, next)
        if (syncToBridge) {
            pushStateToBridge(_modeFlow.value, next)
        }
        return rule
    }

    fun removeAlwaysAllowRule(context: Context, ruleId: String, syncToBridge: Boolean = true) {
        init(context)
        val next = _rulesFlow.value.filterNot { it.id == ruleId }
        _rulesFlow.value = next
        persistRules(context, next)
        if (syncToBridge) {
            pushStateToBridge(_modeFlow.value, next)
        }
    }

    fun clearAllRules(context: Context, syncToBridge: Boolean = true) {
        init(context)
        _rulesFlow.value = emptyList()
        persistRules(context, emptyList())
        if (syncToBridge) {
            pushStateToBridge(_modeFlow.value, emptyList())
        }
    }

    private fun persistRules(context: Context, rules: List<AgyAlwaysAllowRule>) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RULES_JSON, json.encodeToString(rules))
            .apply()
        syncLocalSettingsJson(context, _modeFlow.value, rules.size)
    }

    private fun syncLocalSettingsJson(context: Context, mode: AgyPolicyMode, rulesCount: Int) {
        scope.launch {
            runCatching {
                val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
                    ?: context.applicationContext.filesDir.absolutePath
                val settingsFile = File(home, ".gemini/antigravity-cli/settings.json")
                settingsFile.parentFile?.mkdirs()
                val existingText = if (settingsFile.exists()) settingsFile.readText(StandardCharsets.UTF_8) else "{}"
                val baseObj: JsonObject = runCatching {
                    val t = existingText.trim()
                    if (t.startsWith("{")) json.parseToJsonElement(t).jsonObject else buildJsonObject {}
                }.getOrDefault(buildJsonObject {})
                val legacyToolPerm = when (mode) {
                    AgyPolicyMode.ASK -> "strict"
                    AgyPolicyMode.AUTO_EDIT -> "proceed-in-sandbox"
                    AgyPolicyMode.FULL_ACCESS -> "full-access"
                }
                val merged = buildJsonObject {
                    baseObj.forEach { (k, v) ->
                        if (k != "venomPermissionMode" && k != "toolPermission" && k != "venomAlwaysAllowRulesCount") {
                            put(k, v)
                        }
                    }
                    put("venomPermissionMode", JsonPrimitive(mode.id))
                    put("toolPermission", JsonPrimitive(legacyToolPerm))
                    put("venomAlwaysAllowRulesCount", JsonPrimitive(rulesCount))
                }
                val prettyJson = Json { prettyPrint = true }
                settingsFile.writeText(prettyJson.encodeToString(JsonObject.serializer(), merged), StandardCharsets.UTF_8)
            }
        }
    }

    fun pushStateToBridge(
        mode: AgyPolicyMode = _modeFlow.value,
        rules: List<AgyAlwaysAllowRule> = _rulesFlow.value,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        val url = "${bridgeBaseUrl.trimEnd('/')}/v1/permissions/mode"
        scope.launch {
            val ok = runCatching {
                val payload = buildJsonObject {
                    put("mode", mode.id)
                    put("rules", buildJsonArray {
                        rules.forEach { r ->
                            add(buildJsonObject {
                                put("id", r.id)
                                put("toolName", r.toolName)
                                put("pattern", r.pattern)
                                put("cwd", r.cwd)
                            })
                        }
                    })
                }
                val token = com.venomai.free.terminal.VenomBridgeService.authToken()
                val req = Request.Builder()
                    .url(url)
                    .apply { if (token.isNotBlank()) addHeader("Authorization", "Bearer $token") }
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            onDone?.invoke(ok)
        }
    }
}
