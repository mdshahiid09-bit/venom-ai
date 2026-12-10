package com.venomai.free.data.chat

import com.venomai.free.data.live.GeminiLiveClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
import java.util.concurrent.TimeUnit

@Serializable
enum class ChatVisionApiFormat {
    OPENAI_COMPATIBLE,
    GEMINI_REST
}

@Serializable
enum class ChatVisionProviderType(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val presetModels: List<String>,
    val apiFormat: ChatVisionApiFormat
) {
    GROQ(
        id = "groq",
        displayName = "Groq Vision",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "meta-llama/llama-4-scout-17b-16e-instruct",
        presetModels = listOf(
            "meta-llama/llama-4-scout-17b-16e-instruct",
            "meta-llama/llama-4-maverick-17b-128e-instruct",
            "llama-3.2-11b-vision-preview",
            "llama-3.2-90b-vision-preview"
        ),
        apiFormat = ChatVisionApiFormat.OPENAI_COMPATIBLE
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter Vision",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-2.5-flash",
        presetModels = listOf(
            "google/gemini-2.5-flash",
            "openai/gpt-4o-mini",
            "qwen/qwen2.5-vl-72b-instruct",
            "anthropic/claude-3.5-sonnet"
        ),
        apiFormat = ChatVisionApiFormat.OPENAI_COMPATIBLE
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI Vision",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        presetModels = listOf(
            "gpt-4o-mini",
            "gpt-4o",
            "gpt-4.1-mini"
        ),
        apiFormat = ChatVisionApiFormat.OPENAI_COMPATIBLE
    ),
    GEMINI(
        id = "gemini",
        displayName = "Gemini Vision",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash",
        presetModels = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-3.5-flash-lite"
        ),
        apiFormat = ChatVisionApiFormat.GEMINI_REST
    ),
    CUSTOM_OPENAI(
        id = "custom_openai",
        displayName = "Custom OpenAI-Compatible",
        defaultBaseUrl = "",
        defaultModel = "",
        presetModels = emptyList(),
        apiFormat = ChatVisionApiFormat.OPENAI_COMPATIBLE
    );

    companion object {
        fun fromId(raw: String?): ChatVisionProviderType {
            val cleaned = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == cleaned } ?: GROQ
        }
    }
}

@Serializable
data class ChatVisionConfig(
    val provider: ChatVisionProviderType = ChatVisionProviderType.GROQ,
    val modelId: String = ChatVisionProviderType.GROQ.defaultModel,
    val customBaseUrl: String = "",
    val apiKey: String = ""
) {
    fun effectiveModel(): String = modelId.trim().ifBlank { provider.defaultModel }
    fun effectiveBaseUrl(): String = customBaseUrl.trim().ifBlank { provider.defaultBaseUrl }.trimEnd('/')
    fun hasApiKey(): Boolean = apiKey.isNotBlank()
    fun maskedKey(): String = if (apiKey.length >= 4) "••••${apiKey.takeLast(4)}" else if (apiKey.isNotBlank()) "••••" else "NOT SET"
}

data class ChatVisionOutcome(
    val replyText: String? = null,
    val errorMessage: String? = null,
    val providerUsed: ChatVisionProviderType? = null,
    val modelUsed: String? = null
)

/**
 * Dedicated Multimodal Image Analysis client for Chat attachments.
 * Strictly isolated from the main Gemini Live/Chat model — uses ONLY the user's
 * selected Chat Image Vision provider (Groq, OpenRouter, OpenAI, Gemini, or Custom OpenAI).
 */
class ChatVisionClient {

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun analyzeImages(
        config: ChatVisionConfig,
        userText: String,
        attachments: List<ChatAttachment>,
        recentContext: List<String> = emptyList(),
        systemInstruction: String = ""
    ): ChatVisionOutcome = withContext(Dispatchers.IO) {
        val cleanKey = sanitizeApiKey(config.apiKey)
        if (cleanKey.isEmpty()) {
            return@withContext ChatVisionOutcome(
                errorMessage = "${config.provider.displayName} API key is not configured. Open Settings → Chat Image Vision AI to add your dedicated Vision API key."
            )
        }
        val model = config.effectiveModel()
        if (model.isEmpty()) {
            return@withContext ChatVisionOutcome(
                errorMessage = "Vision Model ID is blank for ${config.provider.displayName}. Set a model in Settings → Chat Image Vision AI."
            )
        }
        val baseUrl = config.effectiveBaseUrl()
        if (baseUrl.isEmpty()) {
            return@withContext ChatVisionOutcome(
                errorMessage = "Base URL is required for ${config.provider.displayName}."
            )
        }
        val imageAttachments = attachments.filter { it.isImage && !it.base64Data.isNullOrBlank() }
        if (imageAttachments.isEmpty()) {
            return@withContext ChatVisionOutcome(
                errorMessage = "No valid image data found to analyze."
            )
        }

        return@withContext when (config.provider.apiFormat) {
            ChatVisionApiFormat.OPENAI_COMPATIBLE -> callOpenAiCompatibleVision(
                provider = config.provider,
                baseUrl = baseUrl,
                apiKey = cleanKey,
                model = model,
                userText = userText,
                attachments = imageAttachments,
                recentContext = recentContext,
                systemInstruction = systemInstruction
            )
            ChatVisionApiFormat.GEMINI_REST -> callGeminiRestVision(
                provider = config.provider,
                baseUrl = baseUrl,
                apiKey = cleanKey,
                model = model,
                userText = userText,
                attachments = imageAttachments,
                recentContext = recentContext,
                systemInstruction = systemInstruction
            )
        }
    }

    suspend fun testConnection(config: ChatVisionConfig): ChatVisionOutcome {
        // 1x1 transparent PNG in base64 for genuine multimodal endpoint verification
        val tinyPngBase64 =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
        return analyzeImages(
            config = config,
            userText = "Reply with only: Vision OK",
            attachments = listOf(
                ChatAttachment(
                    displayName = "test.png",
                    mimeType = "image/png",
                    base64Data = tinyPngBase64,
                    isImage = true,
                    sizeBytes = 68L
                )
            )
        )
    }

    internal fun buildOpenAiVisionPayload(
        model: String,
        userText: String,
        attachments: List<ChatAttachment>,
        recentContext: List<String>,
        systemInstruction: String
    ): String {
        val prompt = userText.trim().ifBlank {
            "Inspect the attached image(s) carefully and describe everything you see clearly. Answer in the user's language (Hindi/Hinglish if they use Hindi/Hinglish)."
        }
        val effectiveSystem = systemInstruction.trim().ifBlank {
            "You are Venom AI's dedicated Image Vision analyzer. Examine the user's attached image(s) directly and answer accurately, clearly, and concisely."
        }
        val messages = buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", effectiveSystem)
            })
            recentContext.takeLast(6).forEach { line ->
                val trimmed = line.trim()
                when {
                    trimmed.startsWith("User:", ignoreCase = true) -> {
                        val msg = trimmed.substringAfter(":").trim()
                        if (msg.isNotEmpty()) {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", msg)
                            })
                        }
                    }
                    trimmed.startsWith("Assistant:", ignoreCase = true) -> {
                        val msg = trimmed.substringAfter(":").trim()
                        if (msg.isNotEmpty()) {
                            add(buildJsonObject {
                                put("role", "assistant")
                                put("content", msg)
                            })
                        }
                    }
                }
            }
            add(buildJsonObject {
                put("role", "user")
                put("content", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", prompt)
                    })
                    attachments.forEach { att ->
                        val b64 = att.base64Data ?: return@forEach
                        val mime = att.mimeType.ifBlank { "image/jpeg" }
                        add(buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject {
                                put("url", "data:$mime;base64,$b64")
                            })
                        })
                    }
                })
            })
        }
        return buildJsonObject {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.35)
            put("max_tokens", 1024)
        }.toString()
    }

    private fun callOpenAiCompatibleVision(
        provider: ChatVisionProviderType,
        baseUrl: String,
        apiKey: String,
        model: String,
        userText: String,
        attachments: List<ChatAttachment>,
        recentContext: List<String>,
        systemInstruction: String
    ): ChatVisionOutcome {
        val endpoint = if (baseUrl.endsWith("/chat/completions")) {
            baseUrl
        } else {
            "$baseUrl/chat/completions"
        }
        val payload = buildOpenAiVisionPayload(
            model = model,
            userText = userText,
            attachments = attachments,
            recentContext = recentContext,
            systemInstruction = systemInstruction
        )
        return try {
            val normalizedKey = sanitizeApiKey(apiKey)
            val req = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer $normalizedKey")
                .header("Accept", "application/json")
                .apply {
                    if (provider == ChatVisionProviderType.OPENROUTER) {
                        header("HTTP-Referer", "https://venomai.free")
                        header("X-Title", "Venom AI")
                    }
                }
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching {
                        json.parseToJsonElement(body).jsonObject["error"]
                            ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull?.trim()
                    }.getOrNull().orEmpty().replace(apiKey, "[REDACTED]")
                    return ChatVisionOutcome(
                        errorMessage = "${provider.displayName} error (${resp.code}): ${errMsg.ifBlank { "Request failed" }}",
                        providerUsed = provider,
                        modelUsed = model
                    )
                }
                val root = json.parseToJsonElement(body).jsonObject
                val content = root["choices"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                    ?.trim()
                if (content.isNullOrBlank()) {
                    ChatVisionOutcome(
                        errorMessage = "${provider.displayName} returned an empty response.",
                        providerUsed = provider,
                        modelUsed = model
                    )
                } else {
                    ChatVisionOutcome(
                        replyText = content,
                        providerUsed = provider,
                        modelUsed = model
                    )
                }
            }
        } catch (e: Exception) {
            ChatVisionOutcome(
                errorMessage = GeminiLiveClient.sanitizeErrorText(
                    e.localizedMessage ?: "Network error calling ${provider.displayName}.",
                    apiKey
                ),
                providerUsed = provider,
                modelUsed = model
            )
        }
    }

    private fun callGeminiRestVision(
        provider: ChatVisionProviderType,
        baseUrl: String,
        apiKey: String,
        model: String,
        userText: String,
        attachments: List<ChatAttachment>,
        recentContext: List<String>,
        systemInstruction: String
    ): ChatVisionOutcome {
        val cleanModel = model.removePrefix("models/")
        val endpoint = "$baseUrl/models/$cleanModel:generateContent?key=$apiKey"
        val prompt = userText.trim().ifBlank {
            "Inspect the attached image(s) carefully and describe everything you see clearly."
        }
        val effectiveSystem = systemInstruction.trim().ifBlank {
            "You are Venom AI's dedicated Image Vision analyzer. Examine the attached image(s) directly and answer clearly."
        }
        val payload = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", effectiveSystem) })
                })
            })
            put("contents", buildJsonArray {
                // Only include alternating prior turns if any, ending with user image turn
                val historyClient = GeminiChatClient()
                val turns = historyClient.buildInitialContents(recentContext, prompt, attachments)
                turns.forEach { add(it) }
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.35)
            })
        }.toString()

        return try {
            val req = Request.Builder()
                .url(endpoint)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching {
                        json.parseToJsonElement(body).jsonObject["error"]
                            ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull?.trim()
                    }.getOrNull().orEmpty().replace(apiKey, "[REDACTED]")
                    return ChatVisionOutcome(
                        errorMessage = "${provider.displayName} error (${resp.code}): ${errMsg.ifBlank { "Request failed" }}",
                        providerUsed = provider,
                        modelUsed = model
                    )
                }
                val root = json.parseToJsonElement(body).jsonObject
                val reply = root["candidates"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
                    ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                    ?.joinToString("\n")?.trim()
                if (reply.isNullOrBlank()) {
                    ChatVisionOutcome(
                        errorMessage = "${provider.displayName} returned an empty response.",
                        providerUsed = provider,
                        modelUsed = model
                    )
                } else {
                    ChatVisionOutcome(
                        replyText = reply,
                        providerUsed = provider,
                        modelUsed = model
                    )
                }
            }
        } catch (e: Exception) {
            ChatVisionOutcome(
                errorMessage = GeminiLiveClient.sanitizeErrorText(
                    e.localizedMessage ?: "Network error calling ${provider.displayName}.",
                    apiKey
                ),
                providerUsed = provider,
                modelUsed = model
            )
        }
    }

    companion object {
        /**
         * Cleans copy-pasted API keys so headers are never malformed:
         * strips "Authorization:", "Bearer ", surrounding quotes, whitespace, newlines,
         * and zero-width invisible Unicode characters.
         */
        fun sanitizeApiKey(raw: String): String {
            var cleaned = raw
                .replace(Regex("[\u200B-\u200D\uFEFF\r\n\t]"), "")
                .trim()
                .trim('"', '\'', '`')
                .trim()
            if (cleaned.startsWith("Authorization:", ignoreCase = true)) {
                cleaned = cleaned.substringAfter(":").trim()
            }
            while (cleaned.startsWith("Bearer ", ignoreCase = true)) {
                cleaned = cleaned.substring(7).trim()
            }
            return cleaned.replace(" ", "")
        }
    }
}
