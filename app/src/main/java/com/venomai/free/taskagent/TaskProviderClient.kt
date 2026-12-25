package com.venomai.free.taskagent

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import java.io.IOException
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

data class TaskCompletionResult(
    val success: Boolean,
    val text: String,
    val usedProviderLabel: String,
    val errorMessage: String? = null,
    val httpCode: Int = 0
)

data class TestConnectionOutcome(
    val success: Boolean,
    val message: String,
    val healedModelId: String? = null,
    val refreshedModels: List<String>? = null
)

data class MediaGenerationResult(
    val success: Boolean,
    val artifact: TaskMediaArtifact? = null,
    val caption: String = "",
    val errorMessage: String? = null,
    val healedModelId: String? = null
)

data class MultimodalPart(
    val text: String? = null,
    val imageBase64: String? = null,
    val mimeType: String = "image/jpeg"
)

data class AgentConversationTurn(
    val role: String, // "user" | "assistant"
    val parts: List<MultimodalPart>
)

/**
 * Production multi-provider HTTP client for:
 * - OpenRouter, Groq, OpenAI, DeepSeek, Custom OpenAI-Compatible, & Google Gemini
 * - Bulletproof API key sanitization & Authorization header handling (zero HTTP 401 header drops)
 * - Live model list fetching, connection test, image generation, and Google Flow / Veo video generation
 */
class TaskProviderClient(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun completeChat(
        provider: TaskAiProvider,
        apiKey: String,
        modelId: String,
        baseUrl: String,
        systemPrompt: String,
        turns: List<AgentConversationTurn>,
        temperature: Double = 0.35,
        maxTokens: Int = 2048
    ): TaskCompletionResult = withContext(Dispatchers.IO) {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        val cleanModel = modelId.trim()
        if (provider == TaskAiProvider.ANTIGRAVITY_CLI) {
            return@withContext callAgyBridgeChat(
                bridgeBaseUrl = baseUrl.ifBlank { provider.defaultBaseUrl },
                modelId = cleanModel,
                systemPrompt = systemPrompt,
                turns = turns
            )
        }
        if (cleanKey.isBlank()) {
            return@withContext TaskCompletionResult(
                success = false,
                text = "",
                usedProviderLabel = provider.displayName,
                errorMessage = "Invalid API key"
            )
        }
        if (cleanModel.isBlank()) {
            return@withContext TaskCompletionResult(
                success = false,
                text = "",
                usedProviderLabel = provider.displayName,
                errorMessage = "Model not found — Fetch live models and pick one."
            )
        }
        val detectedOwner = if (provider != TaskAiProvider.CUSTOM && provider != TaskAiProvider.ANTIGRAVITY_CLI) {
            TaskAgentConfigStore.detectProviderFromKey(cleanKey)
        } else null
        if (detectedOwner != null && detectedOwner != provider) {
            return@withContext TaskCompletionResult(
                success = false,
                text = "",
                usedProviderLabel = "${provider.displayName} • $cleanModel",
                errorMessage = "Key mismatch: Ye ${detectedOwner.displayName} ki key (${TaskAgentConfigStore.maskKey(cleanKey)}) hai, ${provider.displayName} ki nahi. ${detectedOwner.displayName} select karo ya sahi ${provider.displayName} key paste karo."
            )
        }
        return@withContext if (provider == TaskAiProvider.GEMINI) {
            callGeminiGenerateContent(cleanKey, cleanModel, systemPrompt, turns, temperature, maxTokens)
        } else {
            callOpenAiCompatibleChat(provider, cleanKey, cleanModel, baseUrl, systemPrompt, turns, temperature, maxTokens)
        }
    }

    private fun callGeminiGenerateContent(
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        turns: List<AgentConversationTurn>,
        temperature: Double,
        maxTokens: Int
    ): TaskCompletionResult {
        val cleanModel = modelId.trim().removePrefix("models/")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
        val body = buildJsonObject {
            if (systemPrompt.isNotBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", systemPrompt) })
                    })
                })
            }
            put("generationConfig", buildJsonObject {
                put("temperature", temperature.coerceIn(0.0, 1.5))
                put("maxOutputTokens", maxTokens.coerceIn(1, 8192))
            })
            put("contents", buildJsonArray {
                turns.forEach { turn ->
                    add(buildJsonObject {
                        put("role", if (turn.role == "assistant") "model" else "user")
                        put("parts", buildJsonArray {
                            turn.parts.forEach { p ->
                                if (!p.text.isNullOrBlank()) {
                                    add(buildJsonObject { put("text", p.text) })
                                }
                                if (!p.imageBase64.isNullOrBlank()) {
                                    add(buildJsonObject {
                                        put("inlineData", buildJsonObject {
                                            put("mimeType", p.mimeType)
                                            put("data", p.imageBase64)
                                        })
                                    })
                                }
                            }
                        })
                    })
                }
            })
        }

        val bodyJson = body.toString()

        fun executeGeminiEndpoint(targetUrl: String, useHeaderKey: Boolean, surfaceLabel: String): Pair<Int, TaskCompletionResult> {
            val rb = Request.Builder()
                .url(targetUrl)
                .addHeader("Accept", "application/json")
                .post(bodyJson.toRequestBody(jsonMedia))
            if (useHeaderKey) {
                rb.addHeader("x-goog-api-key", apiKey)
            }
            return runCatching {
                httpClient.newCall(rb.build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val errDetail = extractApiError(raw)
                        return resp.code to TaskCompletionResult(
                            success = false,
                            text = "",
                            usedProviderLabel = "$surfaceLabel • $cleanModel",
                            errorMessage = mapHttpError(resp.code, errDetail),
                            httpCode = resp.code
                        )
                    }
                    val root = json.parseToJsonElement(raw).jsonObject
                    val text = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("content")?.jsonObject?.get("parts")?.jsonArray
                        ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                        ?.joinToString("\n")?.trim().orEmpty()
                    resp.code to TaskCompletionResult(
                        success = text.isNotBlank(),
                        text = text,
                        usedProviderLabel = "$surfaceLabel • $cleanModel",
                        errorMessage = if (text.isBlank()) "Empty response from $surfaceLabel." else null
                    )
                }
            }.getOrElse { err ->
                0 to TaskCompletionResult(false, "", "$surfaceLabel • $cleanModel", if (err is IOException) "No internet / host unreachable" else "Network error: ${err.message}", httpCode = 0)
            }
        }

        val (studioCode, studioResult) = executeGeminiEndpoint(url, useHeaderKey = true, surfaceLabel = "Gemini")
        if (studioResult.success) return studioResult

        // Google issues AQ.-prefixed keys for BOTH AI Studio and Vertex AI Express Mode.
        // If AI Studio rejects an AQ. key with 400/401/403, automatically retry on Vertex AI Express Mode.
        if (TaskAgentConfigStore.isVertexExpressKey(apiKey) && studioCode in listOf(400, 401, 403)) {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val vertexV1Url = "https://aiplatform.googleapis.com/v1/publishers/google/models/$cleanModel:generateContent?key=$encodedKey"
            val (v1Code, v1Result) = executeGeminiEndpoint(vertexV1Url, useHeaderKey = false, surfaceLabel = "Gemini Vertex")
            if (v1Result.success) return v1Result
            if (v1Code == 404) {
                val vertexBetaUrl = "https://aiplatform.googleapis.com/v1beta1/publishers/google/models/$cleanModel:generateContent?key=$encodedKey"
                val (_, betaResult) = executeGeminiEndpoint(vertexBetaUrl, useHeaderKey = false, surfaceLabel = "Gemini Vertex")
                return betaResult
            }
            return v1Result
        }

        return studioResult
    }

    private fun callOpenAiCompatibleChat(
        provider: TaskAiProvider,
        apiKey: String,
        modelId: String,
        baseUrl: String,
        systemPrompt: String,
        turns: List<AgentConversationTurn>,
        temperature: Double,
        maxTokens: Int
    ): TaskCompletionResult {
        val cleanUrl = baseUrl.trim().trimEnd('/').ifBlank { provider.defaultBaseUrl }
        if (cleanUrl.isBlank()) {
            return TaskCompletionResult(false, "", provider.displayName, "Base URL empty hai.", httpCode = 0)
        }
        val endpoint = if (cleanUrl.endsWith("/chat/completions")) cleanUrl else "$cleanUrl/chat/completions"

        val messagesArray = buildJsonArray {
            if (systemPrompt.isNotBlank()) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            turns.forEach { turn ->
                val hasImages = turn.parts.any { !it.imageBase64.isNullOrBlank() }
                add(buildJsonObject {
                    put("role", turn.role)
                    if (!hasImages) {
                        val combined = turn.parts.mapNotNull { it.text }.joinToString("\n")
                        put("content", combined)
                    } else {
                        put("content", buildJsonArray {
                            turn.parts.forEach { p ->
                                if (!p.text.isNullOrBlank()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", p.text)
                                    })
                                }
                                if (!p.imageBase64.isNullOrBlank()) {
                                    add(buildJsonObject {
                                        put("type", "image_url")
                                        put("image_url", buildJsonObject {
                                            put("url", "data:${p.mimeType};base64,${p.imageBase64}")
                                        })
                                    })
                                }
                            }
                        })
                    }
                })
            }
        }

        val trimmedModel = modelId.trim()
        val lowerModel = trimmedModel.lowercase()
        val isReasoningModel = lowerModel.contains("gpt-oss") || lowerModel.contains("qwen3") ||
            lowerModel.contains("deepseek-r1") || lowerModel.contains("qwq")
        val effectiveMaxTokens = if (isReasoningModel) maxOf(maxTokens, 4096).coerceIn(1, 8192) else maxTokens.coerceIn(1, 8192)
        val body = buildJsonObject {
            put("model", trimmedModel)
            put("messages", messagesArray)
            put("temperature", temperature.coerceIn(0.0, 1.5))
            put("max_tokens", effectiveMaxTokens)
            if (provider == TaskAiProvider.GROQ && lowerModel.contains("gpt-oss")) {
                put("reasoning_effort", "low")
            }
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Accept", "application/json")
            .post(body.toString().toRequestBody(jsonMedia))

        if (provider == TaskAiProvider.OPENROUTER) {
            reqBuilder.addHeader("HTTP-Referer", "https://venomai.app")
            reqBuilder.addHeader("X-Title", "Venom AI")
        }

        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractApiError(raw)
                    return TaskCompletionResult(
                        success = false,
                        text = "",
                        usedProviderLabel = "${provider.displayName} • $trimmedModel",
                        errorMessage = mapHttpError(resp.code, detail),
                        httpCode = resp.code
                    )
                }
                val root = json.parseToJsonElement(raw).jsonObject
                val msgObj = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject
                val contentEl = msgObj?.get("content")
                var text = when (contentEl) {
                    is JsonArray -> contentEl.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("\n")
                    else -> contentEl?.jsonPrimitive?.contentOrNull.orEmpty()
                }.trim()
                if (text.isBlank()) {
                    val reasoning = msgObj?.get("reasoning")?.jsonPrimitive?.contentOrNull
                        ?: msgObj?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
                        ?: ""
                    val jsonStart = reasoning.indexOf("{\"action\"")
                    if (jsonStart >= 0) {
                        text = reasoning.substring(jsonStart).trim()
                    }
                }
                TaskCompletionResult(
                    success = text.isNotBlank(),
                    text = text,
                    usedProviderLabel = "${provider.displayName} • $modelId",
                    errorMessage = if (text.isBlank()) "Empty response from ${provider.displayName}." else null
                )
            }
        }.getOrElse { err ->
            TaskCompletionResult(false, "", "${provider.displayName} • $trimmedModel", if (err is IOException) "No internet / host unreachable" else "Network error: ${err.message}", httpCode = 0)
        }
    }

    suspend fun fetchLiveModels(
        provider: TaskAiProvider,
        apiKey: String,
        customBaseUrl: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        if (provider == TaskAiProvider.ANTIGRAVITY_CLI) {
            val st = fetchAgyBridgeStatus(customBaseUrl.ifBlank { provider.defaultBaseUrl })
            return@withContext when {
                !st.bridgeOnline -> Result.failure(IllegalStateException(st.errorMessage ?: "Antigravity CLI bridge offline"))
                !st.authenticated -> Result.failure(IllegalStateException("Antigravity CLI not authenticated. Please sign in."))
                else -> Result.success(st.models)
            }
        }
        if (cleanKey.isBlank() && provider != TaskAiProvider.OPENROUTER) {
            return@withContext Result.failure(IllegalArgumentException("Invalid API key"))
        }
        runCatching {
            val url = if (provider == TaskAiProvider.GEMINI) {
                "https://generativelanguage.googleapis.com/v1beta/models"
            } else {
                val base = if (provider == TaskAiProvider.CUSTOM) {
                    customBaseUrl.trim().trimEnd('/')
                } else {
                    provider.defaultBaseUrl
                }
                if (base.isBlank()) error("Base URL empty hai.")
                "$base/models"
            }
            val reqBuilder = Request.Builder().url(url).get().addHeader("Accept", "application/json")
            if (provider == TaskAiProvider.GEMINI) {
                reqBuilder.addHeader("x-goog-api-key", cleanKey)
            } else if (cleanKey.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $cleanKey")
            }
            try {
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error(mapHttpError(resp.code, extractApiError(raw)))
                    }
                    parseAndFilterLiveModels(provider, raw, json)
                }
            } catch (ioe: IOException) {
                error("No internet / host unreachable")
            }
        }
    }

    suspend fun testConnectionWithAutoHeal(
        provider: TaskAiProvider,
        apiKey: String,
        modelId: String,
        baseUrl: String
    ): TestConnectionOutcome {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank()) {
            return TestConnectionOutcome(false, "Failed: Invalid API key")
        }
        val cleanModel = modelId.trim()
        val start = System.currentTimeMillis()

        // If model ID is currently empty, auto-fetch live models and test the best valid chat model once
        if (cleanModel.isBlank()) {
            val live = fetchLiveModels(provider, cleanKey, baseUrl).getOrElse { err ->
                return TestConnectionOutcome(false, "Failed: ${err.message ?: "No internet / host unreachable"}")
            }
            val best = pickBestChatModel(live)
                ?: return TestConnectionOutcome(false, "Failed: No chat models available on this key.", refreshedModels = live)
            val retry = completeChat(
                provider = provider,
                apiKey = cleanKey,
                modelId = best,
                baseUrl = baseUrl,
                systemPrompt = "",
                turns = listOf(AgentConversationTurn("user", listOf(MultimodalPart(text = "ping")))),
                temperature = 0.0,
                maxTokens = 5
            )
            return if (retry.success) {
                TestConnectionOutcome(
                    success = true,
                    message = "Connected — switched to $best",
                    healedModelId = best,
                    refreshedModels = live
                )
            } else {
                TestConnectionOutcome(
                    success = false,
                    message = "Failed: ${retry.errorMessage ?: "Unknown error"}",
                    refreshedModels = live
                )
            }
        }

        val first = completeChat(
            provider = provider,
            apiKey = cleanKey,
            modelId = cleanModel,
            baseUrl = baseUrl,
            systemPrompt = "",
            turns = listOf(AgentConversationTurn("user", listOf(MultimodalPart(text = "ping")))),
            temperature = 0.0,
            maxTokens = 5
        )
        val ms = System.currentTimeMillis() - start
        if (first.success) {
            return TestConnectionOutcome(true, "Connected (${ms}ms) • ${first.usedProviderLabel}")
        }

        val isModelNotFound = first.httpCode == 404 ||
            (first.errorMessage?.contains("model_not_found", ignoreCase = true) == true) ||
            (first.errorMessage?.contains("Model not found", ignoreCase = true) == true)

        if (isModelNotFound) {
            val liveResult = fetchLiveModels(provider, cleanKey, baseUrl)
            val live = liveResult.getOrNull().orEmpty()
            val best = pickBestChatModel(live.filterNot { it.equals(cleanModel, ignoreCase = true) })
            if (best != null) {
                val retry = completeChat(
                    provider = provider,
                    apiKey = cleanKey,
                    modelId = best,
                    baseUrl = baseUrl,
                    systemPrompt = "",
                    turns = listOf(AgentConversationTurn("user", listOf(MultimodalPart(text = "ping")))),
                    temperature = 0.0,
                    maxTokens = 5
                )
                if (retry.success) {
                    return TestConnectionOutcome(
                        success = true,
                        message = "Connected — switched to $best",
                        healedModelId = best,
                        refreshedModels = live
                    )
                }
                return TestConnectionOutcome(
                    success = false,
                    message = "Failed: ${retry.errorMessage ?: "Model not found"}",
                    refreshedModels = live
                )
            }
        }

        return TestConnectionOutcome(false, "Failed: ${first.errorMessage ?: "Unknown error"}")
    }

    suspend fun testConnection(
        provider: TaskAiProvider,
        apiKey: String,
        modelId: String,
        baseUrl: String
    ): String = testConnectionWithAutoHeal(provider, apiKey, modelId, baseUrl).message

    // ─── IMAGE GENERATION (Gemini/Imagen, OpenRouter/Flux, OpenAI, Custom) ───────

    suspend fun generateImage(
        config: TaskAgentConfig,
        apiKey: String,
        prompt: String
    ): MediaGenerationResult = withContext(Dispatchers.IO) {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank()) {
            return@withContext MediaGenerationResult(
                success = false,
                errorMessage = "Image Generation API key missing hai. Task Settings -> Image & Video Generation mein key add karein."
            )
        }
        val outDir = File(appContext.filesDir, "task_media/images").apply { mkdirs() }
        val fileName = "venom_img_${System.currentTimeMillis()}.png"
        val outFile = File(outDir, fileName)

        return@withContext when (config.imageProvider) {
            ImageGenProvider.GEMINI_IMAGEN -> generateGeminiOrImagenImage(cleanKey, config.imageModel, config.imageAspectRatio, prompt, outFile)
            ImageGenProvider.OPENAI_DALLE,
            ImageGenProvider.OPENROUTER_IMAGE,
            ImageGenProvider.CUSTOM_IMAGE -> generateOpenAiCompatibleImage(config, cleanKey, prompt, outFile)
        }
    }

    suspend fun fetchLiveImageModels(
        provider: ImageGenProvider,
        apiKey: String,
        customBaseUrl: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank() && provider != ImageGenProvider.OPENROUTER_IMAGE) {
            return@withContext Result.failure(IllegalArgumentException("Image API key missing hai."))
        }
        runCatching {
            val url = when (provider) {
                ImageGenProvider.GEMINI_IMAGEN -> "https://generativelanguage.googleapis.com/v1beta/models"
                ImageGenProvider.OPENROUTER_IMAGE -> "https://openrouter.ai/api/v1/models"
                ImageGenProvider.OPENAI_DALLE -> "https://api.openai.com/v1/models"
                ImageGenProvider.CUSTOM_IMAGE -> {
                    val base = customBaseUrl.trim().trimEnd('/')
                    if (base.isBlank()) error("Custom Image Base URL empty hai.")
                    "$base/models"
                }
            }
            val rb = Request.Builder().url(url).get().addHeader("Accept", "application/json")
            if (provider == ImageGenProvider.GEMINI_IMAGEN) {
                rb.addHeader("x-goog-api-key", cleanKey)
            } else if (cleanKey.isNotBlank()) {
                rb.addHeader("Authorization", "Bearer $cleanKey")
            }
            httpClient.newCall(rb.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(mapHttpError(resp.code, extractApiError(raw)))
                val root = json.parseToJsonElement(raw).jsonObject
                when (provider) {
                    ImageGenProvider.GEMINI_IMAGEN -> {
                        root["models"]?.jsonArray?.mapNotNull { elem ->
                            val obj = elem.jsonObject
                            val id = obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.trim().orEmpty()
                            val methods = obj["supportedGenerationMethods"]?.jsonArray
                                ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                            val lower = id.lowercase()
                            val isImg = (lower.contains("imagen") && methods.any { it.equals("predict", true) }) ||
                                (lower.contains("image") && (methods.isEmpty() || methods.any { it.equals("generateContent", true) }))
                            if (isImg) id else null
                        }.orEmpty().distinct().sortedWith(
                            compareByDescending<String> { if (it.contains("gemini", true)) 2 else 1 }
                                .thenByDescending { it }
                        )
                    }
                    ImageGenProvider.OPENROUTER_IMAGE -> {
                        root["data"]?.jsonArray?.mapNotNull { elem ->
                            val obj = elem.jsonObject
                            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                            val outMods = obj["architecture"]?.jsonObject?.get("output_modalities")?.jsonArray
                                ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                            val lower = id.lowercase()
                            val isImg = outMods.any { it.equals("image", true) } ||
                                lower.contains("flux") || lower.contains("image") || lower.contains("dall-e") || lower.contains("recraft")
                            if (isImg && id.isNotBlank()) id else null
                        }.orEmpty().distinct().take(100)
                    }
                    ImageGenProvider.OPENAI_DALLE -> {
                        root["data"]?.jsonArray?.mapNotNull { elem ->
                            val id = elem.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                            val lower = id.lowercase()
                            if (lower.contains("image") || lower.contains("dall-e")) id else null
                        }.orEmpty().distinct()
                    }
                    ImageGenProvider.CUSTOM_IMAGE -> {
                        root["data"]?.jsonArray?.mapNotNull { elem ->
                            elem.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                        }.orEmpty().distinct().take(100)
                    }
                }
            }
        }
    }

    suspend fun fetchLiveVideoModels(
        provider: VideoGenProvider,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        if (provider == VideoGenProvider.CUSTOM_VIDEO_API) {
            return@withContext Result.failure(IllegalArgumentException("Custom Video API ka model ID manually enter karein."))
        }
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Video API key missing hai."))
        }
        runCatching {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models")
                .get()
                .addHeader("x-goog-api-key", cleanKey)
                .addHeader("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(mapHttpError(resp.code, extractApiError(raw)))
                val root = json.parseToJsonElement(raw).jsonObject
                root["models"]?.jsonArray?.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.trim().orEmpty()
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    if (id.contains("veo", true) || methods.any { it.equals("predictLongRunning", true) }) id else null
                }.orEmpty().distinct().sortedDescending()
            }
        }
    }

    private suspend fun generateGeminiOrImagenImage(
        apiKey: String,
        model: String,
        aspectRatio: String,
        prompt: String,
        outFile: File
    ): MediaGenerationResult {
        fun tryModel(targetModel: String): Pair<Int, MediaGenerationResult> {
            val cleanModel = targetModel.trim().removePrefix("models/")
            val isImagen = cleanModel.startsWith("imagen", ignoreCase = true)
            return runCatching {
                var statusCode = 200
                val bytes: ByteArray? = if (isImagen) {
                    val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:predict"
                    val body = buildJsonObject {
                        put("instances", buildJsonArray {
                            add(buildJsonObject { put("prompt", prompt) })
                        })
                        put("parameters", buildJsonObject {
                            put("sampleCount", 1)
                            put("aspectRatio", aspectRatio)
                        })
                    }
                    val req = Request.Builder().url(url).addHeader("x-goog-api-key", apiKey).post(body.toString().toRequestBody(jsonMedia)).build()
                    httpClient.newCall(req).execute().use { resp ->
                        statusCode = resp.code
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            return statusCode to MediaGenerationResult(false, errorMessage = "Imagen HTTP ${resp.code}: ${extractApiError(raw)}")
                        }
                        val root = json.parseToJsonElement(raw).jsonObject
                        val b64 = root["predictions"]?.jsonArray?.firstOrNull()?.jsonObject
                            ?.get("bytesBase64Encoded")?.jsonPrimitive?.contentOrNull
                        b64?.let { Base64.decode(it, Base64.DEFAULT) }
                    }
                } else {
                    val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
                    val body = buildJsonObject {
                        put("contents", buildJsonArray {
                            add(buildJsonObject {
                                put("parts", buildJsonArray {
                                    add(buildJsonObject { put("text", prompt) })
                                })
                            })
                        })
                        put("generationConfig", buildJsonObject {
                            put("responseModalities", buildJsonArray { add("TEXT"); add("IMAGE") })
                        })
                    }
                    val req = Request.Builder().url(url).addHeader("x-goog-api-key", apiKey).post(body.toString().toRequestBody(jsonMedia)).build()
                    httpClient.newCall(req).execute().use { resp ->
                        statusCode = resp.code
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            return statusCode to MediaGenerationResult(false, errorMessage = "Gemini Image HTTP ${resp.code}: ${extractApiError(raw)}")
                        }
                        val root = json.parseToJsonElement(raw).jsonObject
                        val parts = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                            ?.get("content")?.jsonObject?.get("parts")?.jsonArray
                        val b64 = parts?.firstNotNullOfOrNull {
                            it.jsonObject["inlineData"]?.jsonObject?.get("data")?.jsonPrimitive?.contentOrNull
                        }
                        b64?.let { Base64.decode(it, Base64.DEFAULT) }
                    }
                }

                if (bytes == null || bytes.isEmpty()) {
                    return statusCode to MediaGenerationResult(false, errorMessage = "Model '$cleanModel' ne koi image return nahi ki.")
                }
                outFile.writeBytes(bytes)
                statusCode to MediaGenerationResult(
                    success = true,
                    artifact = TaskMediaArtifact(
                        id = UUID.randomUUID().toString(),
                        displayName = outFile.name,
                        localPath = outFile.absolutePath,
                        mimeType = "image/png",
                        mediaType = TaskMediaType.IMAGE,
                        sizeBytes = outFile.length(),
                        promptUsed = prompt
                    ),
                    caption = "Image ready ($cleanModel • $aspectRatio)"
                )
            }.getOrElse { err ->
                0 to MediaGenerationResult(false, errorMessage = "Image generation failed: ${err.message}")
            }
        }

        val requested = model.trim().removePrefix("models/")
        if (requested.isNotBlank()) {
            val (code, firstRes) = tryModel(requested)
            if (firstRes.success || code != 404) {
                return firstRes
            }
        }

        // Auto-heal on blank or HTTP 404: fetch live available image models for this key and retry once
        val liveModels = fetchLiveImageModels(ImageGenProvider.GEMINI_IMAGEN, apiKey, "").getOrElse { err ->
            return MediaGenerationResult(
                false,
                errorMessage = "Image model fetch failed: ${err.message}. Task Settings -> 2. Image & Video Generation mein Fetch Live Models dabao."
            )
        }
        val candidate = liveModels.firstOrNull { !it.equals(requested, ignoreCase = true) }
            ?: liveModels.firstOrNull()
            ?: return MediaGenerationResult(
                false,
                errorMessage = "Aapki Gemini API key par koi live image generation model available nahi mila. OpenRouter / Flux ya OpenAI Image provider try karein."
            )

        val (_, retryRes) = tryModel(candidate)
        return if (retryRes.success) {
            retryRes.copy(
                caption = "${retryRes.caption} (auto-switched to $candidate)",
                healedModelId = candidate
            )
        } else {
            retryRes
        }
    }

    private fun generateOpenAiCompatibleImage(
        config: TaskAgentConfig,
        apiKey: String,
        prompt: String,
        outFile: File
    ): MediaGenerationResult {
        val base = when (config.imageProvider) {
            ImageGenProvider.OPENAI_DALLE -> "https://api.openai.com/v1"
            ImageGenProvider.OPENROUTER_IMAGE -> "https://openrouter.ai/api/v1"
            else -> config.customImageBaseUrl.trim().trimEnd('/').ifBlank { "https://api.openai.com/v1" }
        }
        val endpoint = if (base.endsWith("/images/generations")) base else "$base/images/generations"
        val sizeStr = when (config.imageAspectRatio) {
            "16:9" -> "1792x1024"
            "9:16" -> "1024x1792"
            else -> "1024x1024"
        }
        val cleanModel = config.imageModel.trim()
        if (cleanModel.isBlank()) {
            return MediaGenerationResult(false, errorMessage = "Image Model ID empty hai — Task Settings -> 2. Image & Video Generation mein Fetch Live Models dabakar select karein.")
        }
        if (config.imageProvider == ImageGenProvider.OPENROUTER_IMAGE) {
            return generateOpenRouterImage(apiKey, cleanModel, prompt, outFile)
        }
        val body = buildJsonObject {
            put("model", cleanModel)
            put("prompt", prompt)
            put("n", 1)
            put("size", sizeStr)
            put("response_format", "b64_json")
        }
        val req = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${extractApiError(raw)}")
                val root = json.parseToJsonElement(raw).jsonObject
                val first = root["data"]?.jsonArray?.firstOrNull()?.jsonObject
                val b64 = first?.get("b64_json")?.jsonPrimitive?.contentOrNull
                val imgUrl = first?.get("url")?.jsonPrimitive?.contentOrNull
                val bytes = when {
                    !b64.isNullOrBlank() -> Base64.decode(b64, Base64.DEFAULT)
                    !imgUrl.isNullOrBlank() -> downloadUrlBytes(imgUrl)
                    else -> null
                } ?: error("Image response mein data nahi mila.")

                outFile.writeBytes(bytes)
                MediaGenerationResult(
                    success = true,
                    artifact = TaskMediaArtifact(
                        id = UUID.randomUUID().toString(),
                        displayName = outFile.name,
                        localPath = outFile.absolutePath,
                        mimeType = "image/png",
                        mediaType = TaskMediaType.IMAGE,
                        sizeBytes = outFile.length(),
                        promptUsed = prompt
                    ),
                    caption = "Image generated (${config.imageModel})"
                )
            }
        }.getOrElse { err ->
            MediaGenerationResult(false, errorMessage = "Image generation failed: ${err.message}")
        }
    }

    private fun generateOpenRouterImage(
        apiKey: String,
        modelId: String,
        prompt: String,
        outFile: File
    ): MediaGenerationResult {
        val body = buildJsonObject {
            put("model", modelId)
            put("modalities", buildJsonArray { add("image"); add("text") })
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })
        }
        val req = Request.Builder()
            .url("https://openrouter.ai/api/v1/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("HTTP-Referer", "https://venomai.app")
            .addHeader("X-Title", "Venom AI")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("OpenRouter Image HTTP ${resp.code}: ${extractApiError(raw)}")
                val root = json.parseToJsonElement(raw).jsonObject
                val msg = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
                val imgUrl = msg?.get("images")?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("image_url")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                    ?: error("OpenRouter response mein image data nahi mila.")
                val bytes = if (imgUrl.startsWith("data:", ignoreCase = true) && imgUrl.contains(",")) {
                    Base64.decode(imgUrl.substringAfter(","), Base64.DEFAULT)
                } else {
                    downloadUrlBytes(imgUrl)
                } ?: error("Image decode/download failed.")
                outFile.writeBytes(bytes)
                MediaGenerationResult(
                    success = true,
                    artifact = TaskMediaArtifact(
                        id = UUID.randomUUID().toString(),
                        displayName = outFile.name,
                        localPath = outFile.absolutePath,
                        mimeType = "image/png",
                        mediaType = TaskMediaType.IMAGE,
                        sizeBytes = outFile.length(),
                        promptUsed = prompt
                    ),
                    caption = "Image generated ($modelId)"
                )
            }
        }.getOrElse { err ->
            MediaGenerationResult(false, errorMessage = "Image generation failed: ${err.message}")
        }
    }

    // ─── VIDEO GENERATION (Google Flow / Veo + Custom Video API) ─────────────────

    suspend fun generateVideo(
        config: TaskAgentConfig,
        apiKey: String,
        prompt: String,
        onProgress: (String) -> Unit = {}
    ): MediaGenerationResult = withContext(Dispatchers.IO) {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank()) {
            return@withContext MediaGenerationResult(
                success = false,
                errorMessage = "Video Generation API key missing hai. Task Settings -> Image & Video Generation mein key add karein."
            )
        }
        val outDir = File(appContext.filesDir, "task_media/videos").apply { mkdirs() }
        val outFile = File(outDir, "venom_video_${System.currentTimeMillis()}.mp4")

        return@withContext when (config.videoProvider) {
            VideoGenProvider.GOOGLE_VEO_FLOW -> generateGoogleVeoVideo(cleanKey, config.videoModel, config.videoAspectRatio, prompt, outFile, onProgress)
            VideoGenProvider.CUSTOM_VIDEO_API -> generateCustomEndpointVideo(config, cleanKey, prompt, outFile, onProgress)
        }
    }

    private suspend fun generateGoogleVeoVideo(
        apiKey: String,
        model: String,
        aspectRatio: String,
        prompt: String,
        outFile: File,
        onProgress: (String) -> Unit
    ): MediaGenerationResult {
        val cleanModel = model.trim().removePrefix("models/").ifBlank { return MediaGenerationResult(false, errorMessage = "Video Model ID empty hai — Task Settings -> 2. Image & Video Generation mein Fetch Live Models dabakar select karein.") }
        return runCatching {
            onProgress("Submitting prompt to Google Flow / $cleanModel...")
            val submitUrl = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:predictLongRunning"
            val body = buildJsonObject {
                put("instances", buildJsonArray {
                    add(buildJsonObject { put("prompt", prompt) })
                })
                put("parameters", buildJsonObject {
                    put("aspectRatio", aspectRatio)
                })
            }
            val submitReq = Request.Builder().url(submitUrl).addHeader("x-goog-api-key", apiKey).post(body.toString().toRequestBody(jsonMedia)).build()
            val operationName = httpClient.newCall(submitReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Veo HTTP ${resp.code}: ${extractApiError(raw)}")
                val root = json.parseToJsonElement(raw).jsonObject
                root["name"]?.jsonPrimitive?.contentOrNull
                    ?: error("Veo operation ID nahi mila.")
            }

            var videoUri: String? = null
            for (attempt in 1..28) {
                delay(5000L)
                onProgress("Rendering video on Google Veo... (${attempt * 5}s)")
                val pollUrl = "https://generativelanguage.googleapis.com/v1beta/$operationName"
                val pollReq = Request.Builder().url(pollUrl).addHeader("x-goog-api-key", apiKey).get().build()
                val done = httpClient.newCall(pollReq).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Veo poll HTTP ${resp.code}: ${extractApiError(raw)}")
                    val root = json.parseToJsonElement(raw).jsonObject
                    val isDone = root["done"]?.jsonPrimitive?.contentOrNull == "true"
                    if (isDone) {
                        val errMsg = root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                        if (!errMsg.isNullOrBlank()) error("Veo error: $errMsg")
                        val responseObj = root["response"]?.jsonObject
                        val samples = responseObj?.get("generateVideoResponse")?.jsonObject
                            ?.get("generatedSamples")?.jsonArray
                            ?: responseObj?.get("predictions")?.jsonArray
                        videoUri = samples?.firstOrNull()?.jsonObject
                            ?.get("video")?.jsonObject?.get("uri")?.jsonPrimitive?.contentOrNull
                    }
                    isDone
                }
                if (done) break
            }

            val uri = videoUri ?: error("Video render timeout ya video URI nahi mila.")
            onProgress("Downloading generated video...")
            val downloadUrl = if (uri.contains("key=")) uri else if (uri.contains("?")) "$uri&key=$apiKey" else "$uri?key=$apiKey"
            val bytes = downloadUrlBytes(downloadUrl) ?: error("Video download failed.")
            outFile.writeBytes(bytes)
            MediaGenerationResult(
                success = true,
                artifact = TaskMediaArtifact(
                    id = UUID.randomUUID().toString(),
                    displayName = outFile.name,
                    localPath = outFile.absolutePath,
                    mimeType = "video/mp4",
                    mediaType = TaskMediaType.VIDEO,
                    sizeBytes = outFile.length(),
                    promptUsed = prompt
                ),
                caption = "Google Flow / Veo video ready ($cleanModel • $aspectRatio)"
            )
        }.getOrElse { err ->
            MediaGenerationResult(false, errorMessage = "Video generation failed: ${err.message}")
        }
    }

    private suspend fun generateCustomEndpointVideo(
        config: TaskAgentConfig,
        apiKey: String,
        prompt: String,
        outFile: File,
        onProgress: (String) -> Unit
    ): MediaGenerationResult {
        val endpoint = config.customVideoEndpointUrl.trim()
        if (endpoint.isBlank()) {
            return MediaGenerationResult(false, errorMessage = "Custom Video API endpoint URL set nahi hai.")
        }
        return runCatching {
            onProgress("Calling custom video endpoint...")
            val body = buildJsonObject {
                put("model", config.videoModel)
                put("prompt", prompt)
                put("aspect_ratio", config.videoAspectRatio)
            }
            val req = Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer $apiKey")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            val videoUrl = httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Custom Video HTTP ${resp.code}: ${extractApiError(raw)}")
                val root = json.parseToJsonElement(raw).jsonObject
                root["video_url"]?.jsonPrimitive?.contentOrNull
                    ?: root["url"]?.jsonPrimitive?.contentOrNull
                    ?: root["output"]?.jsonPrimitive?.contentOrNull
                    ?: error("Response mein video_url / url nahi mila.")
            }
            onProgress("Downloading video...")
            val bytes = downloadUrlBytes(videoUrl) ?: error("Video download failed.")
            outFile.writeBytes(bytes)
            MediaGenerationResult(
                success = true,
                artifact = TaskMediaArtifact(
                    id = UUID.randomUUID().toString(),
                    displayName = outFile.name,
                    localPath = outFile.absolutePath,
                    mimeType = "video/mp4",
                    mediaType = TaskMediaType.VIDEO,
                    sizeBytes = outFile.length(),
                    promptUsed = prompt
                ),
                caption = "Video generated (${config.videoModel})"
            )
        }.getOrElse { err ->
            MediaGenerationResult(false, errorMessage = "Custom video generation failed: ${err.message}")
        }
    }

    private fun downloadUrlBytes(url: String): ByteArray? {
        val req = Request.Builder().url(url).get().build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.bytes()
        }
    }

    private fun extractApiError(raw: String): String {
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                ?: obj["message"]?.jsonPrimitive?.contentOrNull
                ?: raw.take(200)
        }.getOrDefault(raw.take(200))
    }


    data class AgyStreamResult(
        val success: Boolean,
        val text: String,
        val touchedFiles: List<String> = emptyList(),
        val previewUrl: String = "",
        val usedProviderLabel: String = "Antigravity CLI",
        val errorMessage: String? = null,
        val httpCode: Int = 200,
        val cancelled: Boolean = false
    )

    private fun parseAgyBridgeStatusJson(root: JsonObject): AgyBridgeStatus {
        val models = root["models"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val modelEntries = root["modelEntries"]?.jsonArray?.mapNotNull { el ->
            runCatching {
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                if (id.isBlank()) null
                else AgyModelInfo(
                    id = id,
                    displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { id },
                    tier = obj["tier"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "Standard" }
                )
            }.getOrNull()
        }.orEmpty().ifEmpty {
            models.map { AgyModelInfo(id = it, displayName = it, tier = "Standard") }
        }
        val quotaMetrics = (root["quotaMetrics"] as? JsonArray)?.mapNotNull { el ->
            runCatching {
                val obj = el.jsonObject
                val label = obj["label"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                val valueText = obj["valueText"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                val pct = obj["percent"]?.jsonPrimitive?.intOrNull
                val isRem = obj["isRemaining"]?.jsonPrimitive?.booleanOrNull
                val resetAt = obj["resetAt"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                val group = obj["group"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                if (label.isBlank() && valueText.isBlank()) null
                else AgyQuotaMetric(
                    label = label.ifBlank { "Quota" },
                    valueText = valueText,
                    percent = pct,
                    isRemaining = isRem,
                    resetAt = resetAt,
                    group = group
                )
            }.getOrNull()
        }.orEmpty()

        fun strList(key: String): List<String> =
            (root[key] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.filter { it.isNotBlank() }.orEmpty()

        return AgyBridgeStatus(
            bridgeOnline = root["bridgeOnline"]?.jsonPrimitive?.booleanOrNull ?: true,
            agyInstalled = root["agyInstalled"]?.jsonPrimitive?.booleanOrNull ?: true,
            authenticated = root["authenticated"]?.jsonPrimitive?.booleanOrNull ?: false,
            accountEmail = root["accountEmail"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            accountName = root["accountName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            accountPictureUrl = root["accountPictureUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            accountPlan = root["accountPlan"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            cliVersion = root["cliVersion"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            quotaText = root["quotaText"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            quotaMetrics = quotaMetrics,
            models = models,
            modelEntries = modelEntries,
            agents = strList("agents"),
            mcpServers = strList("mcpServers"),
            plugins = strList("plugins"),
            conversations = strList("conversations"),
            uptimeSec = root["uptimeSec"]?.jsonPrimitive?.intOrNull ?: 0,
            lastCheckedMs = System.currentTimeMillis(),
            errorMessage = null
        )
    }

    @Volatile var preferNativeTermuxBridge: Boolean = false
    @Volatile private var cachedTermuxAlive: Boolean = false
    @Volatile private var cachedTermuxCheckedAtMs: Long = 0L

    private fun isNativeTermuxBridgeAliveCached(): Boolean {
        val now = System.currentTimeMillis()
        if (now - cachedTermuxCheckedAtMs < 8000L) return cachedTermuxAlive
        cachedTermuxCheckedAtMs = now
        cachedTermuxAlive = runCatching {
            val fastClient = httpClient.newBuilder()
                .connectTimeout(350, TimeUnit.MILLISECONDS)
                .readTimeout(450, TimeUnit.MILLISECONDS)
                .build()
            val req = Request.Builder().url("http://127.0.0.1:8799/v1/ping").get().build()
            fastClient.newCall(req).execute().use { resp ->
                resp.isSuccessful && resp.body?.string().orEmpty().contains("venom-agy-bridge")
            }
        }.getOrDefault(false)
        return cachedTermuxAlive
    }

    private fun normalizeBridgeBaseUrl(rawUrl: String): String {
        if (preferNativeTermuxBridge && isNativeTermuxBridgeAliveCached()) {
            return "http://127.0.0.1:8799"
        }
        val svcState = com.venomai.free.terminal.VenomBridgeService.state.value
        val cleaned = rawUrl.trim().trimEnd('/').removeSuffix("/v1")
        if (svcState.bridgeReachable && (cleaned.isBlank() || cleaned.startsWith("http://127.0.0.1:") || cleaned.startsWith("http://localhost:"))) {
            return com.venomai.free.terminal.VenomBridgeService.activeBaseUrl()
        }
        return cleaned.ifBlank { com.venomai.free.terminal.VenomBridgeService.activeBaseUrl() }
    }

    data class FileCodeDiffResult(
        val path: String,
        val content: String,
        val diff: String = "",
        val lineCount: Int = 0,
        val sizeBytes: Long = 0L,
        val truncated: Boolean = false
    )

    suspend fun readWorkspaceFileWithDiff(bridgeBaseUrl: String, filePath: String): Result<FileCodeDiffResult> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val payload = buildJsonObject { put("path", filePath) }
            val req = Request.Builder()
                .url("$base/v1/file/read")
                .post(payload.toString().toRequestBody(jsonMedia))
                .addHeader("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val root = json.parseToJsonElement(raw).jsonObject
                FileCodeDiffResult(
                    path = root["path"]?.jsonPrimitive?.contentOrNull ?: filePath,
                    content = root["content"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    diff = root["diff"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    lineCount = root["lineCount"]?.jsonPrimitive?.intOrNull ?: 0,
                    sizeBytes = root["sizeBytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    truncated = root["truncated"]?.jsonPrimitive?.booleanOrNull ?: false
                )
            }
        }.recoverCatching {
            val f = File(filePath)
            if (!f.exists() || !f.isFile) error("File not found: $filePath")
            val bytes = f.readBytes()
            val max = 120 * 1024
            val text = String(bytes, 0, bytes.size.coerceAtMost(max), Charsets.UTF_8)
            FileCodeDiffResult(
                path = f.absolutePath,
                content = text,
                diff = "",
                lineCount = text.lines().size,
                sizeBytes = f.length(),
                truncated = bytes.size > max
            )
        }
    }

    suspend fun fetchAgyBridgeStatus(bridgeBaseUrl: String): AgyBridgeStatus = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$base/v1/status")
                .get()
                .addHeader("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@runCatching AgyBridgeStatus(
                        bridgeOnline = false,
                        lastCheckedMs = System.currentTimeMillis(),
                        errorMessage = "Bridge HTTP ${resp.code}"
                    )
                }
                val root = json.parseToJsonElement(raw).jsonObject
                parseAgyBridgeStatusJson(root)
            }
        }.getOrElse {
            val pingOk = pingAgyBridge(base)
            if (pingOk) {
                AgyBridgeStatus(
                    bridgeOnline = true,
                    agyInstalled = true,
                    authenticated = false,
                    lastCheckedMs = System.currentTimeMillis(),
                    errorMessage = "Built-In Linux Engine online — Sign-In ready."
                )
            } else {
                AgyBridgeStatus(
                    bridgeOnline = false,
                    authenticated = false,
                    lastCheckedMs = System.currentTimeMillis(),
                    errorMessage = "Built-In Linux Engine offline. Tasks Settings -> Built-In Linux Engine se start karein."
                )
            }
        }
    }

    suspend fun pingAgyBridge(bridgeBaseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val pingClient = httpClient.newBuilder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url("$base/v1/ping")
                .get()
                .build()
            pingClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun triggerAgyBridgeLogin(bridgeBaseUrl: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$base/v1/auth/login")
                .post("{}".toRequestBody(jsonMedia))
                .addHeader("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Bridge HTTP ${resp.code} ($base/v1/auth/login): $raw")
                val root = json.parseToJsonElement(raw).jsonObject
                val authUrl = root["authUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val msg = root["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                authUrl to msg
            }
        }
    }

    suspend fun submitAgyAuthCode(bridgeBaseUrl: String, code: String): Result<Pair<AgyBridgeStatus, String>> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        val cleanCode = code.trim()
        if (cleanCode.isBlank()) return@withContext Result.failure(IllegalArgumentException("Auth code / token empty hai."))
        runCatching {
            val payload = buildJsonObject { put("code", cleanCode) }
            val req = Request.Builder()
                .url("$base/v1/auth/submit-code")
                .post(payload.toString().toRequestBody(jsonMedia))
                .addHeader("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Bridge HTTP ${resp.code} ($base/v1/auth/submit-code): $raw")
                val root = json.parseToJsonElement(raw).jsonObject
                val st = parseAgyBridgeStatusJson(root)
                val msg = root["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                st to msg
            }
        }
    }

    data class AgyExtensionsResult(
        val agents: List<String> = emptyList(),
        val mcpServers: List<String> = emptyList(),
        val plugins: List<String> = emptyList(),
        val conversations: List<String> = emptyList()
    )

    suspend fun fetchAgyExtensions(bridgeBaseUrl: String): Result<AgyExtensionsResult> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$base/v1/extensions")
                .get()
                .addHeader("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Bridge HTTP ${resp.code}: $raw")
                val root = json.parseToJsonElement(raw).jsonObject
                fun listOfKey(k: String) =
                    (root[k] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.filter { it.isNotBlank() }.orEmpty()
                AgyExtensionsResult(
                    agents = listOfKey("agents"),
                    mcpServers = listOfKey("mcpServers"),
                    plugins = listOfKey("plugins"),
                    conversations = listOfKey("conversations")
                )
            }
        }
    }

    suspend fun stopAgyStream(bridgeBaseUrl: String, sessionId: String? = null): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val stopPayload = buildJsonObject {
                if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
            }
            val req = Request.Builder()
                .url("$base/v1/chat/stop")
                .post(stopPayload.toString().toRequestBody(jsonMedia))
                .addHeader("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "Stopped active Agy task."
            }
        }
    }

    suspend fun logoutAgyBridge(bridgeBaseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$base/v1/auth/logout")
                .post("{}".toRequestBody(jsonMedia))
                .addHeader("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "Logged out from Antigravity CLI."
            }
        }
    }

    suspend fun updateAgyCli(bridgeBaseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val req = Request.Builder().url("$base/v1/cli/update").post("{}".toRequestBody(jsonMedia)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "Antigravity CLI update complete."
            }
        }
    }

    suspend fun cleanAgyConversations(bridgeBaseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val req = Request.Builder().url("$base/v1/conversations/clean").post("{}".toRequestBody(jsonMedia)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "Saved conversations cleaned."
            }
        }
    }

    suspend fun addAgyMcpServer(bridgeBaseUrl: String, name: String, target: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val payload = buildJsonObject {
                put("name", name.trim())
                put("target", target.trim())
            }.toString()
            val req = Request.Builder().url("$base/v1/mcp/add").post(payload.toRequestBody(jsonMedia)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "MCP server added."
            }
        }
    }

    suspend fun removeAgyMcpServer(bridgeBaseUrl: String, name: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val payload = buildJsonObject { put("name", name.trim()) }.toString()
            val req = Request.Builder().url("$base/v1/mcp/remove").post(payload.toRequestBody(jsonMedia)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "MCP server removed."
            }
        }
    }

    suspend fun installAgyPlugin(bridgeBaseUrl: String, name: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val payload = buildJsonObject { put("name", name.trim()) }.toString()
            val req = Request.Builder().url("$base/v1/plugin/install").post(payload.toRequestBody(jsonMedia)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "Plugin installed."
            }
        }
    }

    suspend fun removeAgyPlugin(bridgeBaseUrl: String, name: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val payload = buildJsonObject { put("name", name.trim()) }.toString()
            val req = Request.Builder().url("$base/v1/plugin/remove").post(payload.toRequestBody(jsonMedia)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "Plugin removed."
            }
        }
    }

    suspend fun stopAgyPreviewServer(bridgeBaseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val req = Request.Builder().url("$base/v1/preview/stop").post("{}".toRequestBody(jsonMedia)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("message")?.jsonPrimitive?.contentOrNull ?: "Localhost preview server stopped."
            }
        }
    }

    suspend fun runAgyCliCommand(bridgeBaseUrl: String, command: String): Result<String> = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        runCatching {
            val payload = buildJsonObject { put("command", command.trim()) }.toString()
            val req = Request.Builder().url("$base/v1/cli/exec").post(payload.toRequestBody(jsonMedia)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                root?.get("output")?.jsonPrimitive?.contentOrNull ?: raw.ifBlank { "(no output)" }
            }
        }
    }

    /**
     * Real-time NDJSON streaming execution against Antigravity CLI (`POST /v1/chat/stream`).
     * Emits live step events (creating file, editing code, running shell commands, reasoning)
     * and text deltas while `agy` is actively working, then returns final text + touched workspace files.
     */
    suspend fun streamAgyBridgeChat(
        bridgeBaseUrl: String,
        modelId: String,
        effort: String,
        mode: String,
        agentName: String = "",
        sandboxMode: Boolean,
        continueSession: Boolean,
        workspaceDir: String,
        systemPrompt: String,
        turns: List<AgentConversationTurn>,
        sessionId: String = "default",
        approvalMode: String = "ask",
        onLiveStep: (LiveWorkStep) -> Unit,
        onTextDelta: (String) -> Unit,
        onActivityLine: (String) -> Unit = {},
        onApprovalRequest: (com.venomai.free.taskagent.liveactivity.AgyApprovalRequest) -> Unit = {}
    ): AgyStreamResult = withContext(Dispatchers.IO) {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        val label = "Antigravity CLI • ${modelId.ifBlank { "default" }}"
        val messagesArray = buildJsonArray {
            if (systemPrompt.isNotBlank()) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            turns.forEach { turn ->
                val combined = turn.parts.mapNotNull { it.text }.joinToString("\n")
                if (combined.isNotBlank()) {
                    add(buildJsonObject {
                        put("role", turn.role)
                        put("content", combined)
                    })
                }
            }
        }
        val body = buildJsonObject {
            put("sessionId", sessionId)
            put("approval_mode", approvalMode)
            put("model", modelId)
            if (!Regex("(?:^|[-_])(none|low|medium|high|xhigh)$", RegexOption.IGNORE_CASE).containsMatchIn(modelId)) {
                val cleanEff = AgySelectionAndDedupeHelpers.normalizeEffort(effort)
                put("effort", cleanEff)
            }
            put("mode", mode)
            if (agentName.isNotBlank()) put("agent", agentName)
            put("sandbox_mode", sandboxMode)
            put("continue_session", continueSession)
            put("workspace_dir", workspaceDir)
            put("messages", messagesArray)
        }
        val agyClient = httpClient.newBuilder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(250, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        runCatching {
            val req = Request.Builder()
                .url("$base/v1/chat/stream")
                .post(body.toString().toRequestBody(jsonMedia))
                .addHeader("Accept", "application/x-ndjson")
                .build()

            agyClient.newCall(req).execute().use { resp ->
                if (resp.code == 404) {
                    // Graceful automatic fallback for older running bridge process without /v1/chat/stream
                    onLiveStep(LiveWorkStep(icon = "think", title = "Running Antigravity CLI (${modelId.ifBlank { "default" }})...", detail = "mode=$mode"))
                    val fallbackReq = Request.Builder()
                        .url("$base/v1/chat/completions")
                        .post(body.toString().toRequestBody(jsonMedia))
                        .addHeader("Accept", "application/json")
                        .build()
                    agyClient.newCall(fallbackReq).execute().use { fResp ->
                        val fRaw = fResp.body?.string().orEmpty()
                        if (!fResp.isSuccessful) {
                            val detail = extractApiError(fRaw)
                            return@withContext AgyStreamResult(
                                success = false,
                                text = "",
                                usedProviderLabel = label,
                                errorMessage = if (fResp.code == 401) "Antigravity CLI not authenticated. Official sign-in karein." else detail,
                                httpCode = fResp.code
                            )
                        }
                        val root = json.parseToJsonElement(fRaw).jsonObject
                        val text = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                            ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                        val touched = root["touchedFiles"]?.jsonArray
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                            ?.filter { it.isNotBlank() }
                            .orEmpty()
                        val fbPreviewUrl = root["previewUrl"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                        return@withContext AgyStreamResult(
                            success = text.isNotBlank(),
                            text = text,
                            touchedFiles = touched,
                            previewUrl = fbPreviewUrl,
                            usedProviderLabel = label,
                            errorMessage = if (text.isBlank()) "Empty response from Antigravity CLI." else null
                        )
                    }
                }
                if (!resp.isSuccessful) {
                    val errRaw = resp.body?.string().orEmpty()
                    val detail = extractApiError(errRaw)
                    return@withContext AgyStreamResult(
                        success = false,
                        text = "",
                        usedProviderLabel = label,
                        errorMessage = if (resp.code == 401) "Antigravity CLI not authenticated. Official sign-in karein." else detail,
                        httpCode = resp.code
                    )
                }

                val reader = resp.body?.charStream()?.buffered()
                    ?: return@withContext AgyStreamResult(
                        success = false,
                        text = "",
                        usedProviderLabel = label,
                        errorMessage = "Empty stream from Antigravity CLI bridge."
                    )

                val deltaAccum = StringBuilder()
                var finalText = ""
                var touchedFiles = emptyList<String>()
                var previewUrl = ""
                var streamErr: String? = null
                var streamErrCode = 200
                var streamCancelled = false

                reader.use { br ->
                    while (true) {
                        val line = br.readLine() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty()) continue
                        val obj = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: continue
                        when (obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()) {
                            "activity" -> {
                                onActivityLine(trimmed)
                            }
                            "approval_request" -> {
                                val aid = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val sid = obj["sessionId"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { sessionId }
                                val tName = obj["toolName"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "run_command" }
                                val cmd = obj["command"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val cwd = obj["cwd"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                if (aid.isNotBlank()) {
                                    onApprovalRequest(
                                        com.venomai.free.taskagent.liveactivity.AgyApprovalRequest(
                                            id = aid,
                                            sessionId = sid,
                                            toolName = tName,
                                            command = com.venomai.free.taskagent.liveactivity.AgySecretMasker.mask(cmd),
                                            cwd = cwd
                                        )
                                    )
                                }
                            }
                            "cancelled" -> {
                                streamCancelled = true
                                finalText = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                                touchedFiles = obj["touchedFiles"]?.jsonArray
                                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                                    ?.filter { it.isNotBlank() }
                                    .orEmpty()
                            }
                            "step" -> {
                                val icon = obj["icon"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "tool" }
                                val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                                val detail = obj["detail"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                                if (title.isNotBlank()) {
                                    onLiveStep(LiveWorkStep(icon = icon, title = title, detail = detail))
                                }
                            }
                            "delta" -> {
                                val chunk = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                if (chunk.isNotEmpty()) {
                                    deltaAccum.append(chunk)
                                    onTextDelta(deltaAccum.toString())
                                }
                            }
                            "final" -> {
                                finalText = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                                touchedFiles = obj["touchedFiles"]?.jsonArray
                                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                                    ?.filter { it.isNotBlank() }
                                    .orEmpty()
                                previewUrl = obj["previewUrl"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                            }
                            "error" -> {
                                streamErr = obj["message"]?.jsonPrimitive?.contentOrNull ?: "Antigravity CLI error."
                                streamErrCode = obj["code"]?.jsonPrimitive?.intOrNull ?: 500
                            }
                        }
                    }
                }

                if (streamCancelled) {
                    return@withContext AgyStreamResult(
                        success = false,
                        text = finalText.ifBlank { deltaAccum.toString().trim() },
                        touchedFiles = touchedFiles,
                        usedProviderLabel = label,
                        errorMessage = "Cancelled",
                        cancelled = true
                    )
                }

                if (streamErr != null) {
                    return@withContext AgyStreamResult(
                        success = false,
                        text = "",
                        usedProviderLabel = label,
                        errorMessage = streamErr,
                        httpCode = streamErrCode
                    )
                }

                val resolvedText = finalText.ifBlank { deltaAccum.toString().trim() }
                AgyStreamResult(
                    success = resolvedText.isNotBlank(),
                    text = resolvedText,
                    touchedFiles = touchedFiles,
                    previewUrl = previewUrl,
                    usedProviderLabel = label,
                    errorMessage = if (resolvedText.isBlank()) "Empty response from Antigravity CLI." else null
                )
            }
        }.getOrElse {
            AgyStreamResult(
                success = false,
                text = "",
                usedProviderLabel = "Antigravity CLI",
                errorMessage = "Built-In Linux Engine offline hai. Tasks Settings -> Built-In Linux Engine mein Start / Restart Engine tap karein.",
                httpCode = 0
            )
        }
    }

    private fun callAgyBridgeChat(
        bridgeBaseUrl: String,
        modelId: String,
        systemPrompt: String,
        turns: List<AgentConversationTurn>
    ): TaskCompletionResult {
        val base = normalizeBridgeBaseUrl(bridgeBaseUrl)
        val messagesArray = buildJsonArray {
            if (systemPrompt.isNotBlank()) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            turns.forEach { turn ->
                val combined = turn.parts.mapNotNull { it.text }.joinToString("\n")
                if (combined.isNotBlank()) {
                    add(buildJsonObject {
                        put("role", turn.role)
                        put("content", combined)
                    })
                }
            }
        }
        val body = buildJsonObject {
            put("model", modelId)
            put("messages", messagesArray)
        }
        val agyClient = httpClient.newBuilder()
            .readTimeout(180, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        return runCatching {
            val req = Request.Builder()
                .url("$base/v1/chat/completions")
                .post(body.toString().toRequestBody(jsonMedia))
                .addHeader("Accept", "application/json")
                .build()
            agyClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractApiError(raw)
                    return TaskCompletionResult(
                        success = false,
                        text = "",
                        usedProviderLabel = "Antigravity CLI • ${modelId.ifBlank { "default" }}",
                        errorMessage = if (resp.code == 401) "Antigravity CLI not authenticated. Official sign-in karein." else detail,
                        httpCode = resp.code
                    )
                }
                val root = json.parseToJsonElement(raw).jsonObject
                val text = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                TaskCompletionResult(
                    success = text.isNotBlank(),
                    text = text,
                    usedProviderLabel = "Antigravity CLI • ${modelId.ifBlank { "default" }}",
                    errorMessage = if (text.isBlank()) "Empty response from Antigravity CLI." else null
                )
            }
        }.getOrElse {
            TaskCompletionResult(
                success = false,
                text = "",
                usedProviderLabel = "Antigravity CLI",
                errorMessage = "Built-In Linux Engine offline hai. Tasks Settings -> Built-In Linux Engine mein Start / Restart Engine tap karein.",
                httpCode = 0
            )
        }
    }

    companion object {
        // Single easy-to-edit filter list for excluding non-chat models from the chat picker
        val NON_CHAT_MODEL_KEYWORDS = listOf(
            "whisper",
            "tts",
            "guard",
            "prompt-guard",
            "embed",
            "distil-whisper",
            "playai",
            "orpheus",
            "allam"
        )

        fun isChatModel(modelId: String): Boolean {
            val id = modelId.trim()
            if (id.isBlank()) return false
            val lower = id.lowercase()
            return NON_CHAT_MODEL_KEYWORDS.none { kw -> lower.contains(kw) }
        }

        fun mapHttpError(code: Int, detail: String): String {
            return when (code) {
                401 -> "Invalid API key"
                403 -> "Model blocked for your account/org"
                404 -> "Model not found"
                429 -> "Rate limited, try again"
                else -> if (detail.isNotBlank()) "HTTP $code: $detail" else "HTTP $code"
            }
        }

        fun parseAndFilterLiveModels(
            provider: TaskAiProvider,
            rawJson: String,
            parser: Json = Json { ignoreUnknownKeys = true }
        ): List<String> {
            val root = parser.parseToJsonElement(rawJson).jsonObject

            val entries = if (provider == TaskAiProvider.GEMINI) {
                root["models"]?.jsonArray?.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.trim().orEmpty()
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    val supportsChat = methods == null || methods.any { it.equals("generateContent", ignoreCase = true) }
                    val ctx = obj["inputTokenLimit"]?.jsonPrimitive?.intOrNull ?: 0
                    if (supportsChat && isChatModel(id)) (id to ctx) else null
                }.orEmpty()
            } else {
                root["data"]?.jsonArray?.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val isActive = obj["active"]?.jsonPrimitive?.booleanOrNull ?: true
                    val ctx = obj["context_window"]?.jsonPrimitive?.intOrNull
                        ?: obj["context_length"]?.jsonPrimitive?.intOrNull
                        ?: 0
                    if (isActive && isChatModel(id)) (id to ctx) else null
                }.orEmpty()
            }

            val deduped = entries.distinctBy { it.first }
            val sorted = sortChatModelEntries(provider, deduped)
            val limit = if (provider == TaskAiProvider.OPENROUTER) 200 else 120
            return sorted.take(limit)
        }

        fun sortChatModels(provider: TaskAiProvider, modelIds: List<String>): List<String> {
            return sortChatModelEntries(provider, modelIds.distinct().map { it to 0 })
        }

        private fun sortChatModelEntries(
            provider: TaskAiProvider,
            entries: List<Pair<String, Int>>
        ): List<String> {
            return entries.sortedWith(
                compareByDescending<Pair<String, Int>> { (id, _) ->
                    if (provider == TaskAiProvider.OPENROUTER && id.endsWith(":free", ignoreCase = true)) 1 else 0
                }.thenByDescending { (id, _) ->
                    chatModelPriorityScore(id)
                }.thenByDescending { (_, ctx) ->
                    ctx
                }.thenBy { (id, _) ->
                    id.lowercase()
                }
            ).map { it.first }
        }

        private fun chatModelPriorityScore(modelId: String): Int {
            val lower = modelId.lowercase()
            var score = 0
            if (lower.contains("versatile") || lower.contains("instruct") || lower.contains("chat")) score += 30
            if (lower.contains("pro") || lower.contains("flash") || lower.contains("sonnet")) score += 20
            val sizeMatch = Regex("""(\d+)b""").find(lower)
            val billions = sizeMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            score += when {
                billions >= 70 -> 40
                billions >= 30 -> 30
                billions >= 12 -> 20
                billions >= 7 -> 10
                else -> 0
            }
            if (lower.contains("compound") || lower.contains("preview") || lower.contains("mini")) score += 5
            return score
        }

        fun pickBestChatModel(models: List<String>): String? = models.firstOrNull { isChatModel(it) }
    }
}
