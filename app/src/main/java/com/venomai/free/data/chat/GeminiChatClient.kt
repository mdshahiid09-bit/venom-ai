package com.venomai.free.data.chat

import com.venomai.free.brain.OrchestratedToolRun
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveFunctionCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ChatAttachment(
    val displayName: String,
    val mimeType: String,
    val base64Data: String? = null,
    val extractedText: String? = null,
    val isImage: Boolean = false,
    val sizeBytes: Long = 0L,
    val localFilePath: String? = null
)

data class GeminiChatOutcome(
    val replyText: String?,
    val errorMessage: String? = null,
    val usedModelId: String? = null
)

/**
 * Standalone Gemini REST Function-Calling client for AI Text Chat (`ChatScreen`)
 * when Gemini Live WebSocket voice is idle. Never alters Live model settings.
 */
class GeminiChatClient {

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun sendMessage(
        apiKey: String,
        systemInstruction: String,
        recentContext: List<String>,
        userText: String,
        attachments: List<ChatAttachment> = emptyList(),
        chatModelId: String = DEFAULT_CHAT_MODEL,
        fallbackModels: List<String> = FALLBACK_CHAT_MODELS,
        toolsArray: JsonArray = GeminiLiveClient.buildFunctionDeclarationsOnlyJsonArray(),
        systemInstructionProvider: (() -> String)? = null,
        onExecuteTools: suspend (List<LiveFunctionCall>) -> List<OrchestratedToolRun>
    ): GeminiChatOutcome = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext GeminiChatOutcome(
                replyText = null,
                errorMessage = "Gemini API key is missing."
            )
        }

        val configuredCandidates = (listOf(chatModelId) + fallbackModels)
            .map { it.trim().removePrefix("models/") }
            .filter { it.isNotBlank() && !TranscriptChatModelConfig.isRetiredChatModel(it) }
            .distinct()

        val attempted = mutableSetOf<String>()
        var lastError: String? = null

        suspend fun tryCandidates(list: List<String>): GeminiChatOutcome? {
            for (activeModel in list) {
                if (!attempted.add(activeModel)) continue
                val outcome = sendMessageWithModel(
                    cleanKey = cleanKey,
                    chatModelId = activeModel,
                    systemInstruction = systemInstruction,
                    recentContext = recentContext,
                    userText = userText,
                    attachments = attachments,
                    toolsArray = toolsArray,
                    systemInstructionProvider = systemInstructionProvider,
                    onExecuteTools = onExecuteTools
                )
                if (outcome.replyText != null) return outcome.copy(usedModelId = activeModel)
                lastError = outcome.errorMessage
                if (!shouldRetryWithFallbackModel(lastError)) return outcome
            }
            return null
        }

        // 1. Try user-selected / configured non-retired models first (if any)
        tryCandidates(configuredCandidates)?.let { return@withContext it }

        // 2. Auto-discover live available generateContent models from Gemini API (no hardcoded deprecated models!)
        val liveModels = fetchLiveGenerateContentModels(cleanKey)
        if (liveModels.isNotEmpty()) {
            tryCandidates(liveModels)?.let { return@withContext it }
        }

        return@withContext GeminiChatOutcome(
            replyText = null,
            errorMessage = lastError ?: "No live Gemini chat models available for this API key."
        )
    }

    private suspend fun sendMessageWithModel(
        cleanKey: String,
        chatModelId: String,
        systemInstruction: String,
        recentContext: List<String>,
        userText: String,
        attachments: List<ChatAttachment>,
        toolsArray: JsonArray,
        systemInstructionProvider: (() -> String)?,
        onExecuteTools: suspend (List<LiveFunctionCall>) -> List<OrchestratedToolRun>
    ): GeminiChatOutcome = withContext(Dispatchers.IO) {
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$chatModelId:generateContent?key=$cleanKey"
        val contents = buildInitialContents(recentContext, userText, attachments).toMutableList()
        val hasImageAttachments = attachments.any { it.isImage && !it.base64Data.isNullOrBlank() }
        // For direct image inspection/Q&A, omit tool declarations so Gemini Vision focuses 100% on
        // the attached inlineData image(s) without tool-schema 400 errors or read_screen_tool hijacking.
        val effectiveToolsArray = if (hasImageAttachments) {
            JsonArray(emptyList())
        } else {
            toolsArray
        }

        try {
            repeat(MAX_TOOL_ROUNDS) {
                val activeSystemInstruction = systemInstructionProvider?.invoke() ?: systemInstruction
                val payload = buildJsonObject {
                    put("systemInstruction", buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", activeSystemInstruction) })
                        })
                    })
                    put("contents", buildJsonArray {
                        contents.forEach { add(it) }
                    })
                    if (effectiveToolsArray.isNotEmpty()) {
                        put("tools", effectiveToolsArray)
                    }
                    put("generationConfig", buildJsonObject {
                        put("temperature", 0.45)
                    })
                }.toString()

                val request = Request.Builder()
                    .url(endpoint)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()

                val rawBody = httpClient.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val apiMsg = runCatching {
                            json.parseToJsonElement(bodyStr).jsonObject["error"]
                                ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull?.trim()
                        }.getOrNull().orEmpty().replace(cleanKey, "[REDACTED]")
                        val err = when (resp.code) {
                            401, 403 -> "Authentication failed (${resp.code}). Verify your Gemini API key."
                            429 -> if (apiMsg.isNotEmpty()) "Gemini API quota/rate limit (429): $apiMsg" else "Gemini API rate limit exceeded (429)."
                            else -> if (apiMsg.isNotEmpty()) "Chat API error (${resp.code}): $apiMsg" else "Chat API error (HTTP ${resp.code})."
                        }
                        return@withContext GeminiChatOutcome(replyText = null, errorMessage = err)
                    }
                    bodyStr
                }

                if (rawBody.isBlank()) {
                    return@withContext GeminiChatOutcome(
                        replyText = null,
                        errorMessage = "Empty response from Gemini Chat API."
                    )
                }

                val root = json.parseToJsonElement(rawBody).jsonObject
                val candidateContent = root["candidates"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("content")?.jsonObject
                    ?: return@withContext GeminiChatOutcome(
                        replyText = null,
                        errorMessage = "Gemini Chat API returned no response candidate."
                    )

                val parts = candidateContent["parts"]?.jsonArray ?: JsonArray(emptyList())
                val functionCalls = parts.mapNotNull { elem ->
                    val fc = elem.jsonObject["functionCall"]?.jsonObject ?: return@mapNotNull null
                    val fnName = fc["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (fnName.isEmpty()) return@mapNotNull null
                    val fnArgs = fc["args"]?.jsonObject ?: JsonObject(emptyMap())
                    LiveFunctionCall(
                        id = UUID.randomUUID().toString(),
                        name = fnName,
                        args = fnArgs
                    )
                }

                if (functionCalls.isEmpty()) {
                    val reply = parts.mapNotNull {
                        it.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                    }.joinToString("\n").trim()

                    return@withContext if (reply.isNotEmpty()) {
                        GeminiChatOutcome(replyText = reply)
                    } else {
                        GeminiChatOutcome(
                            replyText = null,
                            errorMessage = "Gemini Chat returned an empty text response."
                        )
                    }
                }

                // Append the model's functionCall turn before sending tool responses
                contents.add(buildJsonObject {
                    put("role", "model")
                    put("parts", parts)
                })

                val toolRuns = onExecuteTools(functionCalls)
                val responseParts = buildJsonArray {
                    toolRuns.forEach { run ->
                        add(buildJsonObject {
                            put("functionResponse", buildJsonObject {
                                put("name", run.call.name)
                                put("response", buildJsonObject {
                                    put("result", run.wireResponse)
                                })
                            })
                        })
                    }
                }
                contents.add(buildJsonObject {
                    put("role", "user")
                    put("parts", responseParts)
                })
            }

            GeminiChatOutcome(
                replyText = null,
                errorMessage = "Tool-calling limit ($MAX_TOOL_ROUNDS rounds) reached without a final reply."
            )
        } catch (e: Exception) {
            val safeMsg = GeminiLiveClient.sanitizeErrorText(e.localizedMessage.orEmpty(), cleanKey)
            GeminiChatOutcome(
                replyText = null,
                errorMessage = safeMsg.ifBlank { "Network error during AI Chat request." }
            )
        }
    }

    internal fun buildInitialContents(
        recentContext: List<String>,
        userText: String,
        attachments: List<ChatAttachment> = emptyList()
    ): List<JsonObject> {
        // Normalize recentContext into strictly alternating user/model turns (Gemini REST requires alternation)
        val mergedHistory = mutableListOf<Pair<String, MutableList<String>>>()
        recentContext.takeLast(48).forEach { line ->
            val trimmed = line.trim()
            val (role, msg) = when {
                trimmed.startsWith("User:", ignoreCase = true) -> "user" to trimmed.substringAfter(":").trim()
                trimmed.startsWith("Assistant:", ignoreCase = true) -> "model" to trimmed.substringAfter(":").trim()
                trimmed.startsWith("System:", ignoreCase = true) -> "user" to "[Context Note] " + trimmed.substringAfter(":").trim()
                else -> return@forEach
            }
            if (msg.isEmpty()) return@forEach
            // Skip leading model turns since Gemini contents must start with role="user"
            if (mergedHistory.isEmpty() && role == "model") return@forEach
            if (mergedHistory.isNotEmpty() && mergedHistory.last().first == role) {
                mergedHistory.last().second.add(msg)
            } else {
                mergedHistory.add(role to mutableListOf(msg))
            }
        }

        // If history ends with an unanswered user turn, drop it into the current user turn context
        // so we NEVER send two consecutive role="user" objects to Gemini REST API.
        val trailingUnansweredUserText = if (mergedHistory.lastOrNull()?.first == "user") {
            mergedHistory.removeAt(mergedHistory.lastIndex).second.joinToString("\n").trim()
        } else {
            ""
        }

        val list = mutableListOf<JsonObject>()
        mergedHistory.forEach { (role, lines) ->
            list.add(buildTextTurn(role, lines.joinToString("\n")))
        }

        val cleanText = userText.trim()
        if (attachments.isEmpty()) {
            val combined = listOf(trailingUnansweredUserText, cleanText)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("\n")
            list.add(buildTextTurn("user", combined.ifBlank { cleanText }))
        } else {
            list.add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    attachments.forEach { att ->
                        if (!att.base64Data.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("inlineData", buildJsonObject {
                                    put("mimeType", att.mimeType.ifBlank { if (att.isImage) "image/jpeg" else "application/octet-stream" })
                                    put("data", att.base64Data)
                                })
                            })
                        }
                        if (!att.extractedText.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("text", "[Attached File: ${att.displayName} (${att.mimeType})]\n${att.extractedText}")
                            })
                        }
                    }
                    val hasImages = attachments.any { it.isImage && !it.base64Data.isNullOrBlank() }
                    val promptText = cleanText.ifBlank {
                        if (hasImages) {
                            "Please look closely at the attached image(s) and describe clearly what you see. Answer in the user's language (Hindi/Hinglish if the user speaks Hindi/Hinglish)."
                        } else {
                            "Please read and analyze the attached file(s) clearly."
                        }
                    }
                    val finalTextPart = if (hasImages) {
                        "[IMAGE ATTACHED DIRECTLY IN THIS TURN via inlineData — Inspect the actual image(s) directly and answer the user's question accurately and naturally. Do NOT say you cannot see the image.]\n$promptText"
                    } else {
                        promptText
                    }
                    add(buildJsonObject { put("text", finalTextPart) })
                })
            })
        }
        return list
    }

    private fun buildTextTurn(role: String, text: String): JsonObject = buildJsonObject {
        put("role", role)
        put("parts", buildJsonArray {
            add(buildJsonObject { put("text", text) })
        })
    }

    suspend fun fetchAvailableVisionModelId(apiKey: String): String? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) return@withContext null
            fetchLiveGenerateContentModels(cleanKey).firstOrNull()
        }

    private fun fetchLiveGenerateContentModels(cleanKey: String): List<String> {
        val now = System.currentTimeMillis()
        if (cachedLiveModels.isNotEmpty() && (now - cachedLiveModelsAtMs) < LIVE_MODEL_CACHE_TTL_MS) {
            return cachedLiveModels
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=$cleanKey"
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val ranked = parseAndRankLiveChatModels(resp.body?.string().orEmpty())
                if (ranked.isNotEmpty()) {
                    cachedLiveModels = ranked
                    cachedLiveModelsAtMs = now
                }
                ranked
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val DEFAULT_CHAT_MODEL = ""

        /**
         * Strips screen-reading tools when the user directly attaches image(s) via inlineData
         * so the model inspects the actual uploaded photo instead of scanning the chat screen.
         */
        fun filterOutScreenTools(toolsArray: JsonArray): JsonArray {
            val blockedNames = setOf("read_screen_tool", "screen_action_tool")
            return buildJsonArray {
                toolsArray.forEach { entry ->
                    val obj = runCatching { entry.jsonObject }.getOrNull() ?: return@forEach
                    val decls = obj["functionDeclarations"]?.jsonArray
                    if (decls == null) {
                        add(obj)
                    } else {
                        val kept = decls.filter { decl ->
                            val name = runCatching {
                                decl.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                            }.getOrNull().orEmpty()
                            name !in blockedNames
                        }
                        if (kept.isNotEmpty()) {
                            add(buildJsonObject {
                                obj.forEach { (k, v) ->
                                    if (k == "functionDeclarations") {
                                        put("functionDeclarations", JsonArray(kept))
                                    } else {
                                        put(k, v)
                                    }
                                }
                            })
                        }
                    }
                }
            }
        }
        val FALLBACK_CHAT_MODELS: List<String> = emptyList()

        private const val LIVE_MODEL_CACHE_TTL_MS = 10 * 60 * 1000L
        @Volatile private var cachedLiveModels: List<String> = emptyList()
        @Volatile private var cachedLiveModelsAtMs: Long = 0L

        internal fun parseAndRankLiveChatModels(jsonBody: String): List<String> {
            val parser = Json { ignoreUnknownKeys = true }
            val arr = runCatching {
                parser.parseToJsonElement(jsonBody).jsonObject["models"]?.jsonArray
            }.getOrNull() ?: return emptyList()
            val names = arr.mapNotNull { elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val rawName = obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.trim().orEmpty()
                if (rawName.isBlank()) return@mapNotNull null
                val lower = rawName.lowercase()
                if (!lower.contains("gemini")) return@mapNotNull null
                if (lower.contains("embedding") || lower.contains("imagen") || lower.contains("tts") ||
                    lower.contains("aqa") || lower.contains("robotics") || lower.contains("computer-use") ||
                    lower.contains("native-audio") || lower.contains("live") ||
                    TranscriptChatModelConfig.isRetiredChatModel(lower)
                ) return@mapNotNull null
                val methods = obj["supportedGenerationMethods"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    .orEmpty()
                if (methods.isNotEmpty() && methods.none { it == "generateContent" }) return@mapNotNull null
                rawName
            }.distinct()

            // Prefer newest flash models first for low latency & broad API key availability
            return names.sortedWith(
                compareByDescending<String> {
                    val m = Regex("gemini-(\\d+(?:\\.\\d+)?)").find(it.lowercase())
                    m?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                }.thenByDescending {
                    it.contains("flash", ignoreCase = true) && !it.contains("lite", ignoreCase = true)
                }.thenByDescending {
                    it.contains("flash-lite", ignoreCase = true)
                }.thenBy { it }
            )
        }
        const val MAX_TOOL_ROUNDS = 4

        fun shouldRetryWithFallbackModel(errorMessage: String?): Boolean {
            if (errorMessage.isNullOrBlank()) return false
            if (errorMessage.contains("401") ||
                errorMessage.contains("403") ||
                errorMessage.contains("API key", ignoreCase = true)
            ) {
                return false
            }
            return errorMessage.contains("429") ||
                errorMessage.contains("500") ||
                errorMessage.contains("503") ||
                errorMessage.contains("404") ||
                errorMessage.contains("quota", ignoreCase = true) ||
                errorMessage.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                errorMessage.contains("rate limit", ignoreCase = true) ||
                errorMessage.contains("overloaded", ignoreCase = true) ||
                errorMessage.contains("not found", ignoreCase = true) ||
                errorMessage.contains("not supported", ignoreCase = true) ||
                errorMessage.contains("no longer available", ignoreCase = true)
        }
    }
}
