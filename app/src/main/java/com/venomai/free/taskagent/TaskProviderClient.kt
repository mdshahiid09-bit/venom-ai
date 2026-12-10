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
    val errorMessage: String? = null
)

data class MediaGenerationResult(
    val success: Boolean,
    val artifact: TaskMediaArtifact? = null,
    val caption: String = "",
    val errorMessage: String? = null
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
        val cleanModel = modelId.trim().ifBlank { provider.defaultFastModel }
        if (cleanKey.isBlank()) {
            return@withContext TaskCompletionResult(
                success = false,
                text = "",
                usedProviderLabel = "${provider.displayName} • $cleanModel",
                errorMessage = "${provider.displayName} API key saved nahi hai. Key paste karke Save dabao."
            )
        }
        val detectedOwner = if (provider != TaskAiProvider.CUSTOM) {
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
        val cleanModel = modelId.removePrefix("models/").ifBlank { "gemini-2.5-flash" }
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
                put("maxOutputTokens", maxTokens.coerceIn(128, 8192))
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
                        val extraHint = if (resp.code == 404) {
                            " — Model '$cleanModel' available nahi hai, gemini-2.5-flash ya gemini-2.5-pro select karo."
                        } else ""
                        return resp.code to TaskCompletionResult(
                            success = false,
                            text = "",
                            usedProviderLabel = "$surfaceLabel • $cleanModel",
                            errorMessage = "$surfaceLabel HTTP ${resp.code}: $errDetail$extraHint"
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
                0 to TaskCompletionResult(false, "", "$surfaceLabel • $cleanModel", "Network error: ${err.message}")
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

        val body = buildJsonObject {
            put("model", modelId.ifBlank { provider.defaultFastModel })
            put("messages", messagesArray)
            put("temperature", temperature.coerceIn(0.0, 1.5))
            put("max_tokens", maxTokens.coerceIn(64, 8192))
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
                    val hint = if (resp.code == 401) {
                        " (Key: ${TaskAgentConfigStore.maskKey(apiKey)} — verify valid ${provider.displayName} API key)"
                    } else ""
                    return TaskCompletionResult(
                        success = false,
                        text = "",
                        usedProviderLabel = "${provider.displayName} • $modelId",
                        errorMessage = "${provider.displayName} HTTP ${resp.code}: $detail$hint"
                    )
                }
                val root = json.parseToJsonElement(raw).jsonObject
                val contentEl = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject?.get("content")
                val text = when (contentEl) {
                    is JsonArray -> contentEl.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("\n")
                    else -> contentEl?.jsonPrimitive?.contentOrNull.orEmpty()
                }.trim()
                TaskCompletionResult(
                    success = text.isNotBlank(),
                    text = text,
                    usedProviderLabel = "${provider.displayName} • $modelId",
                    errorMessage = if (text.isBlank()) "Empty response from ${provider.displayName}." else null
                )
            }
        }.getOrElse { err ->
            TaskCompletionResult(false, "", "${provider.displayName} • $modelId", "Network error: ${err.message}")
        }
    }

    suspend fun fetchLiveModels(
        provider: TaskAiProvider,
        apiKey: String,
        customBaseUrl: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank() && provider != TaskAiProvider.OPENROUTER) {
            return@withContext Result.failure(IllegalArgumentException("${provider.displayName} API key blank hai."))
        }
        runCatching {
            val url = if (provider == TaskAiProvider.GEMINI) {
                "https://generativelanguage.googleapis.com/v1beta/models"
            } else {
                val base = if (provider == TaskAiProvider.CUSTOM && customBaseUrl.isNotBlank()) {
                    customBaseUrl.trim().trimEnd('/')
                } else {
                    provider.defaultBaseUrl
                }
                "$base/models"
            }
            val reqBuilder = Request.Builder().url(url).get().addHeader("Accept", "application/json")
            if (provider == TaskAiProvider.GEMINI) {
                reqBuilder.addHeader("x-goog-api-key", cleanKey)
            } else if (cleanKey.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $cleanKey")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (provider == TaskAiProvider.GEMINI && TaskAgentConfigStore.isVertexExpressKey(cleanKey) && resp.code in listOf(400, 401, 403)) {
                        return@runCatching listOf(
                            "gemini-2.5-flash",
                            "gemini-2.5-pro",
                            "gemini-2.5-flash-lite",
                            "gemini-3.5-flash-lite"
                        )
                    }
                    error("HTTP ${resp.code}: ${extractApiError(raw)}")
                }
                val root = json.parseToJsonElement(raw).jsonObject
                val list = if (provider == TaskAiProvider.GEMINI) {
                    root["models"]?.jsonArray?.mapNotNull {
                        it.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")
                    }.orEmpty().filter { !it.contains("embedding", true) && !it.contains("2.0-flash", true) }
                } else {
                    root["data"]?.jsonArray?.mapNotNull {
                        it.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                    }.orEmpty()
                }
                val sorted = if (provider == TaskAiProvider.OPENROUTER) {
                    val free = list.filter { it.endsWith(":free") }
                    val paid = list.filterNot { it.endsWith(":free") }
                    (free + paid).distinct().take(200)
                } else {
                    list.distinct().take(120)
                }
                sorted
            }
        }
    }

    suspend fun testConnection(
        provider: TaskAiProvider,
        apiKey: String,
        modelId: String,
        baseUrl: String
    ): String {
        val cleanKey = TaskAgentConfigStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank()) {
            return "Failed: ${provider.displayName} API key saved nahi hai. Key paste karke Save dabao."
        }
        val start = System.currentTimeMillis()
        val res = completeChat(
            provider = provider,
            apiKey = cleanKey,
            modelId = modelId,
            baseUrl = baseUrl,
            systemPrompt = "Reply with only: OK",
            turns = listOf(AgentConversationTurn("user", listOf(MultimodalPart(text = "ping")))),
            temperature = 0.0,
            maxTokens = 32
        )
        val ms = System.currentTimeMillis() - start
        return if (res.success) {
            "Connected (${ms}ms) • ${res.usedProviderLabel}"
        } else {
            "Failed: ${res.errorMessage ?: "Unknown error"}"
        }
    }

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

    private fun generateGeminiOrImagenImage(
        apiKey: String,
        model: String,
        aspectRatio: String,
        prompt: String,
        outFile: File
    ): MediaGenerationResult {
        val cleanModel = model.removePrefix("models/").ifBlank { "imagen-3.0-generate-002" }
        val isImagen = cleanModel.startsWith("imagen")
        return runCatching {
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
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Imagen HTTP ${resp.code}: ${extractApiError(raw)}")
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
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Gemini Image HTTP ${resp.code}: ${extractApiError(raw)}")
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
                return MediaGenerationResult(false, errorMessage = "Model ne koi image return nahi ki.")
            }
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
                caption = "Image ready ($cleanModel • $aspectRatio)"
            )
        }.getOrElse { err ->
            MediaGenerationResult(false, errorMessage = "Image generation failed: ${err.message}")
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
        val body = buildJsonObject {
            put("model", config.imageModel.ifBlank { config.imageProvider.defaultModel })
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
        val cleanModel = model.removePrefix("models/").ifBlank { "veo-2.0-generate-001" }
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
}
