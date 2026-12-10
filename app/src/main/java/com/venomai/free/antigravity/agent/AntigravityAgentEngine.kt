package com.venomai.free.antigravity.agent

import com.venomai.free.antigravity.AgentToolExecution
import com.venomai.free.antigravity.AntigravityAccountState
import com.venomai.free.antigravity.AntigravityAuthMode
import com.venomai.free.antigravity.AntigravityMessage
import com.venomai.free.antigravity.AntigravityPermissionsConfig
import com.venomai.free.antigravity.AntigravityProject
import com.venomai.free.antigravity.AntigravityUsageState
import com.venomai.free.antigravity.TokenUsageSnapshot
import com.venomai.free.antigravity.auth.AntigravityAuthManager
import com.venomai.free.antigravity.runtime.AntigravityShellRuntime
import com.venomai.free.antigravity.storage.AntigravityWorkspaceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class AgentRunResult(
    val assistantText: String,
    val toolExecutions: List<AgentToolExecution>,
    val tokenUsage: TokenUsageSnapshot,
    val updatedAccount: AntigravityAccountState,
    val updatedUsage: AntigravityUsageState,
    val filesChanged: Boolean = false,
    val previewRequested: Boolean = false
)

class AntigravityAgentEngine(
    private val repository: AntigravityWorkspaceRepository,
    private val shellRuntime: AntigravityShellRuntime,
    private val authManager: AntigravityAuthManager,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun runAutonomousTurn(
        userPrompt: String,
        history: List<AntigravityMessage>,
        project: AntigravityProject?,
        openFilePath: String,
        openFileContent: String,
        lastTerminalError: String,
        attachedImageBase64: String?,
        attachedFiles: List<String>,
        modelId: String,
        accountState: AntigravityAccountState,
        permissions: AntigravityPermissionsConfig,
        onLiveStatus: (String) -> Unit,
        onStartPreviewCallback: () -> String
    ): AgentRunResult = withContext(Dispatchers.IO) {
        var currentAccount = authManager.refreshAccessTokenIfNeeded(accountState)
        if (!currentAccount.hasValidCredential()) {
            return@withContext AgentRunResult(
                assistantText = "Authentication required: Open 'Account, Quota & Usage' from the side drawer to Sign in with Chrome (Google OAuth) or add a Free Gemini API Key.",
                toolExecutions = emptyList(),
                tokenUsage = TokenUsageSnapshot(modelId = modelId),
                updatedAccount = currentAccount,
                updatedUsage = repository.loadUsage()
            )
        }

        val toolExecutions = mutableListOf<AgentToolExecution>()
        var filesChanged = false
        var previewRequested = false
        var totalPromptTokens = 0
        var totalOutputTokens = 0
        var totalAllTokens = 0
        var latestUsage = repository.loadUsage()

        val systemInstruction = buildSystemInstruction(
            project = project,
            openFilePath = openFilePath,
            openFileContent = openFileContent,
            lastTerminalError = lastTerminalError,
            permissions = permissions
        )

        val contents = buildConversationContents(
            history = history,
            userPrompt = userPrompt,
            project = project,
            attachedFiles = attachedFiles,
            attachedImageBase64 = attachedImageBase64
        ).toMutableList()

        val toolsDeclaration = buildToolsDeclaration()
        var finalAssistantText = ""

        for (step in 1..8) {
            onLiveStatus("Step $step/8 • Calling $modelId...")
            val reqBody = buildJsonObject {
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") {
                        add(buildJsonObject { put("text", systemInstruction) })
                    }
                }
                put("contents", JsonArray(contents))
                put("tools", toolsDeclaration)
                putJsonObject("generationConfig") {
                    put("temperature", 0.35)
                }
            }

            val startMs = System.currentTimeMillis()
            val apiResp = callGeminiEndpoint(modelId, reqBody.toString(), currentAccount)
            val latencyMs = System.currentTimeMillis() - startMs

            val rateRemaining = apiResp.rateLimitRemaining
            latestUsage = repository.recordApiUsage(
                modelId = modelId,
                promptTokens = apiResp.promptTokens,
                outputTokens = apiResp.outputTokens,
                totalTokens = apiResp.totalTokens,
                latencyMs = latencyMs,
                httpStatus = apiResp.httpCode,
                rateLimitRemaining = rateRemaining,
                errorMessage = apiResp.errorMessage.orEmpty()
            )
            totalPromptTokens += apiResp.promptTokens
            totalOutputTokens += apiResp.outputTokens
            totalAllTokens += apiResp.totalTokens

            if (apiResp.errorMessage != null) {
                finalAssistantText = if (toolExecutions.isNotEmpty()) {
                    "Completed ${toolExecutions.size} tool step(s), then hit API error: ${apiResp.errorMessage}"
                } else {
                    "API Error (${apiResp.httpCode}): ${apiResp.errorMessage}"
                }
                break
            }

            val modelContent = apiResp.candidateContent
            if (modelContent == null) {
                finalAssistantText = "Empty response from $modelId."
                break
            }
            contents.add(modelContent)

            val parts = modelContent["parts"]?.jsonArray ?: JsonArray(emptyList())
            val functionCalls = parts.mapNotNull { it.jsonObject["functionCall"]?.jsonObject }
            val textParts = parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }

            if (functionCalls.isEmpty()) {
                finalAssistantText = textParts.joinToString("\n").trim()
                if (finalAssistantText.isBlank()) {
                    finalAssistantText = "Done. Completed ${toolExecutions.size} workspace operation(s)."
                }
                break
            }

            // Execute all requested tool calls and feed responses back to model
            val responseParts = mutableListOf<JsonElement>()
            for (fc in functionCalls) {
                val fnName = fc["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val fnArgs = fc["args"]?.jsonObject ?: JsonObject(emptyMap())
                onLiveStatus("Running $fnName...")

                val t0 = System.currentTimeMillis()
                val execOutcome = executeAgentTool(
                    fnName = fnName,
                    args = fnArgs,
                    project = project,
                    permissions = permissions,
                    onStartPreviewCallback = onStartPreviewCallback
                )
                val dt = System.currentTimeMillis() - t0
                if (execOutcome.filesChanged) filesChanged = true
                if (execOutcome.previewStarted) previewRequested = true

                toolExecutions.add(
                    AgentToolExecution(
                        id = UUID.randomUUID().toString().take(8),
                        toolName = fnName,
                        argsSummary = execOutcome.argsSummary,
                        output = execOutcome.resultText.take(2500),
                        isError = execOutcome.isError,
                        durationMs = dt
                    )
                )

                responseParts.add(
                    buildJsonObject {
                        putJsonObject("functionResponse") {
                            put("name", fnName)
                            putJsonObject("response") {
                                put("ok", !execOutcome.isError)
                                put("output", execOutcome.resultText.take(10000))
                            }
                        }
                    }
                )
            }

            contents.add(
                buildJsonObject {
                    put("role", "user")
                    put("parts", JsonArray(responseParts))
                }
            )
        }

        if (finalAssistantText.isBlank()) {
            finalAssistantText = "Autonomous loop finished (${toolExecutions.size} tool steps executed)."
        }

        AgentRunResult(
            assistantText = finalAssistantText,
            toolExecutions = toolExecutions,
            tokenUsage = TokenUsageSnapshot(
                promptTokens = totalPromptTokens,
                outputTokens = totalOutputTokens,
                totalTokens = totalAllTokens,
                modelId = modelId
            ),
            updatedAccount = currentAccount,
            updatedUsage = latestUsage,
            filesChanged = filesChanged,
            previewRequested = previewRequested
        )
    }

    private data class ToolOutcome(
        val argsSummary: String,
        val resultText: String,
        val isError: Boolean = false,
        val filesChanged: Boolean = false,
        val previewStarted: Boolean = false
    )

    private suspend fun executeAgentTool(
        fnName: String,
        args: JsonObject,
        project: AntigravityProject?,
        permissions: AntigravityPermissionsConfig,
        onStartPreviewCallback: () -> String
    ): ToolOutcome {
        if (project == null) {
            return ToolOutcome(fnName, "No active project selected. Create or select a project first.", isError = true)
        }
        val projectRoot = File(project.rootPath)

        return when (fnName) {
            "list_files" -> {
                val files = repository.listProjectFiles(project)
                val out = if (files.isEmpty()) "(empty workspace)" else files.joinToString("\n") {
                    if (it.isDirectory) "${it.relativePath}/" else "${it.relativePath} (${it.sizeBytes} B)"
                }
                ToolOutcome("()", out)
            }

            "read_file" -> {
                val path = args["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val content = repository.readFile(project, path)
                if (content == null) {
                    ToolOutcome(path, "File not found: $path", isError = true)
                } else {
                    ToolOutcome(path, content.take(16000))
                }
            }

            "write_file" -> {
                val path = args["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val content = args["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!permissions.autoWriteFiles) {
                    ToolOutcome(path, "Blocked by Permissions: 'Auto-Write Files' is OFF.", isError = true)
                } else if (path.isBlank()) {
                    ToolOutcome("", "Missing file path.", isError = true)
                } else {
                    val ok = repository.writeFile(project, path, content)
                    ToolOutcome(
                        argsSummary = "$path (${content.length} chars)",
                        resultText = if (ok) "Wrote $path successfully." else "Failed to write $path.",
                        isError = !ok,
                        filesChanged = ok
                    )
                }
            }

            "delete_file" -> {
                val path = args["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!permissions.autoWriteFiles) {
                    ToolOutcome(path, "Blocked by Permissions: 'Auto-Write Files' is OFF.", isError = true)
                } else {
                    val ok = repository.deleteFile(project, path)
                    ToolOutcome(path, if (ok) "Deleted $path." else "Could not delete $path.", isError = !ok, filesChanged = ok)
                }
            }

            "search_code" -> {
                val query = args["query"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val matches = repository.searchCode(project, query)
                ToolOutcome(query, if (matches.isEmpty()) "No matches for '$query'." else matches.joinToString("\n"))
            }

            "run_shell" -> {
                val command = args["command"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!permissions.autoRunShell) {
                    ToolOutcome(command, "Blocked by Permissions: 'Auto-Run Shell' is OFF.", isError = true)
                } else {
                    val res = shellRuntime.execute(
                        rawCommand = command,
                        projectRoot = projectRoot,
                        currentDir = projectRoot,
                        allowNetworkDownloads = permissions.allowNetworkDownloads,
                        allowArchiveUnpack = permissions.allowArchiveUnpack
                    )
                    ToolOutcome(
                        argsSummary = command,
                        resultText = res.output.ifBlank { "(exit ${res.exitCode})" },
                        isError = res.isError,
                        filesChanged = res.filesChanged
                    )
                }
            }

            "install_npm_package" -> {
                val pkg = args["packageName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!permissions.allowNetworkDownloads || !permissions.allowArchiveUnpack) {
                    ToolOutcome(pkg, "Blocked by Permissions: Network or Unpack is OFF.", isError = true)
                } else {
                    val res = shellRuntime.execute(
                        rawCommand = "npm install $pkg",
                        projectRoot = projectRoot,
                        currentDir = projectRoot,
                        allowNetworkDownloads = true,
                        allowArchiveUnpack = true
                    )
                    ToolOutcome(pkg, res.output, isError = res.isError, filesChanged = res.filesChanged)
                }
            }

            "start_preview" -> {
                val url = onStartPreviewCallback()
                ToolOutcome("()", "Live Preview server active at $url", previewStarted = true)
            }

            else -> ToolOutcome(fnName, "Unknown tool: $fnName", isError = true)
        }
    }

    private data class GeminiHttpResult(
        val httpCode: Int,
        val candidateContent: JsonObject?,
        val promptTokens: Int,
        val outputTokens: Int,
        val totalTokens: Int,
        val rateLimitRemaining: String,
        val errorMessage: String?
    )

    private fun callGeminiEndpoint(
        modelId: String,
        bodyJson: String,
        account: AntigravityAccountState
    ): GeminiHttpResult {
        val useBearer = account.authMode == AntigravityAuthMode.CHROME_OAUTH && account.accessToken.isNotBlank()
        val url = if (useBearer) {
            "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
        } else {
            val key = account.freeApiKey.trim()
            "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$key"
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Content-Type", "application/json")
        if (useBearer) {
            reqBuilder.header("Authorization", "Bearer ${account.accessToken.trim()}")
        }

        return runCatching {
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val rateRem = resp.header("x-ratelimit-remaining-requests")
                    ?: resp.header("x-ratelimit-remaining-tokens")
                    ?: ""

                if (!resp.isSuccessful) {
                    val errMsg = runCatching {
                        json.parseToJsonElement(raw).jsonObject["error"]
                            ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                    }.getOrNull() ?: "HTTP ${resp.code} ${resp.message}"
                    return@runCatching GeminiHttpResult(
                        httpCode = resp.code,
                        candidateContent = null,
                        promptTokens = 0,
                        outputTokens = 0,
                        totalTokens = 0,
                        rateLimitRemaining = rateRem,
                        errorMessage = errMsg
                    )
                }

                val rootObj = json.parseToJsonElement(raw).jsonObject
                val usageObj = rootObj["usageMetadata"]?.jsonObject
                val promptTok = usageObj?.get("promptTokenCount")?.jsonPrimitive?.intOrNull ?: 0
                val outTok = usageObj?.get("candidatesTokenCount")?.jsonPrimitive?.intOrNull ?: 0
                val totTok = usageObj?.get("totalTokenCount")?.jsonPrimitive?.intOrNull ?: (promptTok + outTok)
                val candContent = rootObj["candidates"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("content")?.jsonObject

                GeminiHttpResult(
                    httpCode = resp.code,
                    candidateContent = candContent,
                    promptTokens = promptTok,
                    outputTokens = outTok,
                    totalTokens = totTok,
                    rateLimitRemaining = rateRem,
                    errorMessage = null
                )
            }
        }.getOrElse { err ->
            GeminiHttpResult(
                httpCode = 0,
                candidateContent = null,
                promptTokens = 0,
                outputTokens = 0,
                totalTokens = 0,
                rateLimitRemaining = "",
                errorMessage = err.message ?: "Network error"
            )
        }
    }

    private fun buildSystemInstruction(
        project: AntigravityProject?,
        openFilePath: String,
        openFileContent: String,
        lastTerminalError: String,
        permissions: AntigravityPermissionsConfig
    ): String {
        val treeSummary = if (project != null) {
            repository.listProjectFiles(project).take(40).joinToString(", ") { it.relativePath }
        } else "none"
        return buildString {
            appendLine("You are Antigravity CLI Coding Agent running inside Venom Ai on Android.")
            appendLine("You operate autonomously in a real file workspace with in-app Termux-style shell & live React/HTML preview.")
            appendLine("Rules:")
            appendLine("- Always inspect files before editing if unsure, write complete real working code (never placeholders/TODO stubs), and verify with shell/preview.")
            appendLine("- For React 18 web apps, edit index.html and src/App.jsx (Tailwind CDN + React 18 Babel bridge are auto-loaded by start_preview).")
            appendLine("- Keep responses crisp, developer-console style: summarize what you changed and command outputs clearly.")
            if (permissions.customSystemPrompt.isNotBlank()) {
                appendLine("User Custom Instructions: ${permissions.customSystemPrompt}")
            }
            if (project != null) {
                appendLine("\nActive Project: ${project.name} (template=${project.templateId})")
                appendLine("Workspace Files: $treeSummary")
            }
            if (openFilePath.isNotBlank()) {
                appendLine("Currently Open File ($openFilePath):\n```\n${openFileContent.take(3500)}\n```")
            }
            if (lastTerminalError.isNotBlank()) {
                appendLine("Last Terminal Error:\n${lastTerminalError.take(1200)}")
            }
        }
    }

    private fun buildConversationContents(
        history: List<AntigravityMessage>,
        userPrompt: String,
        project: AntigravityProject?,
        attachedFiles: List<String>,
        attachedImageBase64: String?
    ): List<JsonObject> {
        val list = mutableListOf<JsonObject>()
        var lastRole = ""
        for (msg in history.takeLast(12)) {
            val role = if (msg.role == "assistant") "model" else "user"
            if (msg.text.isBlank()) continue
            if (role == lastRole && list.isNotEmpty()) {
                // Keep strict user/model alternation
                val prev = list.removeAt(list.lastIndex)
                val prevTxt = prev["parts"]?.jsonArray?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
                list.add(buildJsonObject {
                    put("role", role)
                    putJsonArray("parts") { add(buildJsonObject { put("text", "$prevTxt\n\n${msg.text}") }) }
                })
            } else {
                list.add(buildJsonObject {
                    put("role", role)
                    putJsonArray("parts") { add(buildJsonObject { put("text", msg.text) }) }
                })
                lastRole = role
            }
        }
        if (lastRole == "user" && list.isNotEmpty()) {
            list.removeAt(list.lastIndex)
        }

        val attachedContext = buildString {
            if (project != null && attachedFiles.isNotEmpty()) {
                for (path in attachedFiles) {
                    val content = repository.readFile(project, path)
                    if (content != null) {
                        appendLine("\n[Attached File: $path]\n```\n${content.take(4000)}\n```")
                    }
                }
            }
        }

        val finalPromptText = if (attachedContext.isNotBlank()) "$userPrompt\n$attachedContext" else userPrompt
        list.add(
            buildJsonObject {
                put("role", "user")
                putJsonArray("parts") {
                    add(buildJsonObject { put("text", finalPromptText) })
                    if (!attachedImageBase64.isNullOrBlank()) {
                        add(
                            buildJsonObject {
                                putJsonObject("inlineData") {
                                    put("mimeType", "image/jpeg")
                                    put("data", attachedImageBase64)
                                }
                            }
                        )
                    }
                }
            }
        )
        return list
    }

    private fun buildToolsDeclaration(): JsonArray = buildJsonArray {
        add(
            buildJsonObject {
                putJsonArray("functionDeclarations") {
                    add(fnDecl("list_files", "List all files and folders in the active project workspace.", emptyMap()))
                    add(fnDecl("read_file", "Read a file's text content from the project workspace.", mapOf("path" to "Relative file path")))
                    add(
                        fnDecl(
                            "write_file",
                            "Create or overwrite a file in the project workspace with complete code.",
                            mapOf("path" to "Relative file path", "content" to "Complete file content")
                        )
                    )
                    add(fnDecl("delete_file", "Delete a file or directory in the project workspace.", mapOf("path" to "Relative path")))
                    add(fnDecl("search_code", "Search for text across all files in the project workspace.", mapOf("query" to "Search string")))
                    add(
                        fnDecl(
                            "run_shell",
                            "Run a shell command in the workspace (ls, mkdir, cat, curl, unzip, tar -xzf, npm install, git clone, sh scripts).",
                            mapOf("command" to "Shell command to execute")
                        )
                    )
                    add(fnDecl("install_npm_package", "Download and unpack an npm package into node_modules/.", mapOf("packageName" to "npm package name")))
                    add(fnDecl("start_preview", "Start or refresh the local HTTP live preview server for the active project.", emptyMap()))
                }
            }
        )
    }

    private fun fnDecl(name: String, description: String, params: Map<String, String>): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        if (params.isNotEmpty()) {
            putJsonObject("parameters") {
                put("type", "OBJECT")
                putJsonObject("properties") {
                    params.forEach { (k, desc) ->
                        putJsonObject(k) {
                            put("type", "STRING")
                            put("description", desc)
                        }
                    }
                }
                putJsonArray("required") {
                    params.keys.forEach { add(JsonPrimitive(it)) }
                }
            }
        }
    }
}
