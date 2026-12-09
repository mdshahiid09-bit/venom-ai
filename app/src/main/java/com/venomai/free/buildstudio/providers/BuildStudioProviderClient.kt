package com.venomai.free.buildstudio.providers

import com.venomai.free.brain.AIResponseValidator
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
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class ProviderValidationOutcome(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val parsedHeaders: Map<String, String> = emptyMap()
)

data class ModelFetchOutcome(
    val success: Boolean,
    val models: List<String> = emptyList(),
    val latencyMs: Long = 0L,
    val httpCode: Int = 0,
    val isTemporaryFailure: Boolean = false,
    val errorMessage: String? = null
)

data class ProviderConnectionTestOutcome(
    val success: Boolean,
    val summary: String,
    val latencyMs: Long = 0L,
    val httpCode: Int = 0,
    val isTemporaryFailure: Boolean = false
)

data class ProviderInferenceOutcome(
    val success: Boolean,
    val text: String? = null,
    val provider: BuildProviderType,
    val modelUsed: String,
    val latencyMs: Long = 0L,
    val httpCode: Int = 0,
    val isTemporaryFailure: Boolean = false,
    val errorMessage: String? = null
)

interface BuildStudioProviderGateway {
    fun validateConfig(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String,
        requireModel: Boolean
    ): ProviderValidationOutcome

    suspend fun fetchModels(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String
    ): ModelFetchOutcome

    suspend fun testConnection(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String
    ): ProviderConnectionTestOutcome

    suspend fun runInference(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String,
        prompt: String,
        systemPrompt: String = "You are a precise software engineering coding model."
    ): ProviderInferenceOutcome
}

class BuildStudioProviderClient(
    private val validator: AIResponseValidator = AIResponseValidator(),
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) : BuildStudioProviderGateway {

    private val json = Json { ignoreUnknownKeys = true }

    override fun validateConfig(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String,
        requireModel: Boolean
    ): ProviderValidationOutcome {
        val base = slot.baseUrl.trim()
        if (base.isEmpty()) {
            return ProviderValidationOutcome(false, "${slot.provider.displayName}: Base URL is required.")
        }
        val uri = try {
            URI(base)
        } catch (_: Exception) {
            null
        }
        val scheme = uri?.scheme?.lowercase().orEmpty()
        if (uri == null || (scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) {
            return ProviderValidationOutcome(
                false,
                "${slot.provider.displayName}: Base URL must be a valid http:// or https:// URL."
            )
        }

        val cleanKey = apiKey.trim()
        val needsKey = when (slot.provider) {
            BuildProviderType.CUSTOM -> slot.customAuthType != CustomAuthType.NONE
            else -> slot.provider.requiresApiKeyByDefault
        }
        if (needsKey && cleanKey.isEmpty()) {
            val extraNote = if (slot.provider == BuildProviderType.GEMINI) {
                " (Gemini Live voice key is strictly isolated and never used here)"
            } else {
                ""
            }
            return ProviderValidationOutcome(
                false,
                "${slot.provider.displayName}: Dedicated coding API key is required$extraNote."
            )
        }

        if (slot.provider == BuildProviderType.CUSTOM &&
            slot.customAuthType == CustomAuthType.CUSTOM_HEADER &&
            slot.customAuthHeaderName.trim().isEmpty()
        ) {
            return ProviderValidationOutcome(
                false,
                "Custom Provider: Custom Auth Header name is required."
            )
        }

        if (requireModel && slot.modelId.trim().isEmpty()) {
            return ProviderValidationOutcome(
                false,
                "${slot.provider.displayName}: Model ID is required."
            )
        }

        val parsedHeaders = mutableMapOf<String, String>()
        val lines = customHeadersRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (line in lines) {
            if (line.contains("\r") || line.contains("\n")) {
                return ProviderValidationOutcome(false, "Invalid newline characters in custom headers.")
            }
            val colon = line.indexOf(':')
            if (colon <= 0) {
                return ProviderValidationOutcome(
                    false,
                    "Custom header must use 'Header-Name: value' format (invalid line: '${line.take(24)}')."
                )
            }
            val headerName = line.substring(0, colon).trim()
            val headerValue = line.substring(colon + 1).trim()
            if (headerName.isEmpty() || headerName.any { it.isWhitespace() }) {
                return ProviderValidationOutcome(
                    false,
                    "Invalid custom header name '$headerName'."
                )
            }
            parsedHeaders[headerName] = headerValue
        }

        return ProviderValidationOutcome(
            isValid = true,
            parsedHeaders = parsedHeaders
        )
    }

    override suspend fun fetchModels(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String
    ): ModelFetchOutcome = withContext(Dispatchers.IO) {
        val check = validateConfig(slot, apiKey, customHeadersRaw, requireModel = false)
        if (!check.isValid) {
            return@withContext ModelFetchOutcome(
                success = false,
                errorMessage = check.errorMessage
            )
        }
        val cleanKey = apiKey.trim()
        val url = resolveModelsEndpoint(slot)
        val reqBuilder = Request.Builder().url(url).get()
        applyAuthAndHeaders(reqBuilder, slot, cleanKey, check.parsedHeaders)

        val startMs = System.currentTimeMillis()
        try {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val temp = isTemporaryHttpCode(resp.code)
                    val msg = sanitizeError(
                        "${slot.provider.displayName} model fetch failed (HTTP ${resp.code}): ${extractApiError(body)}",
                        cleanKey
                    )
                    return@withContext ModelFetchOutcome(
                        success = false,
                        latencyMs = latency,
                        httpCode = resp.code,
                        isTemporaryFailure = temp,
                        errorMessage = msg
                    )
                }
                val models = parseModelsResponse(slot.provider, body)
                if (models.isEmpty()) {
                    return@withContext ModelFetchOutcome(
                        success = false,
                        latencyMs = latency,
                        httpCode = resp.code,
                        errorMessage = "Endpoint returned HTTP ${resp.code} but no parseable models list."
                    )
                }
                ModelFetchOutcome(
                    success = true,
                    models = models,
                    latencyMs = latency,
                    httpCode = resp.code
                )
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            ModelFetchOutcome(
                success = false,
                latencyMs = latency,
                isTemporaryFailure = isTemporaryNetworkException(e),
                errorMessage = sanitizeError(
                    "${slot.provider.displayName} fetch failed: ${e.localizedMessage ?: "Network error"}",
                    cleanKey
                )
            )
        }
    }

    override suspend fun testConnection(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String
    ): ProviderConnectionTestOutcome {
        val fetchOutcome = fetchModels(slot, apiKey, customHeadersRaw)
        if (fetchOutcome.success) {
            return ProviderConnectionTestOutcome(
                success = true,
                summary = "Connected (${fetchOutcome.models.size} models, ${fetchOutcome.latencyMs}ms)",
                latencyMs = fetchOutcome.latencyMs,
                httpCode = fetchOutcome.httpCode
            )
        }
        // For Custom Providers whose endpoint only serves completion (not /models) and a model ID is present, test via tiny completion ping
        if (slot.provider == BuildProviderType.CUSTOM &&
            slot.modelId.isNotBlank() &&
            fetchOutcome.httpCode in setOf(404, 405, 501)
        ) {
            val ping = runInference(
                slot = slot,
                apiKey = apiKey,
                customHeadersRaw = customHeadersRaw,
                prompt = "Reply with OK"
            )
            return ProviderConnectionTestOutcome(
                success = ping.success,
                summary = if (ping.success) {
                    "Connected via completion endpoint (${ping.latencyMs}ms)"
                } else {
                    ping.errorMessage ?: "Connection test failed"
                },
                latencyMs = ping.latencyMs,
                httpCode = ping.httpCode,
                isTemporaryFailure = ping.isTemporaryFailure
            )
        }
        return ProviderConnectionTestOutcome(
            success = false,
            summary = fetchOutcome.errorMessage ?: "Connection failed",
            latencyMs = fetchOutcome.latencyMs,
            httpCode = fetchOutcome.httpCode,
            isTemporaryFailure = fetchOutcome.isTemporaryFailure
        )
    }

    override suspend fun runInference(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String,
        prompt: String,
        systemPrompt: String
    ): ProviderInferenceOutcome = withContext(Dispatchers.IO) {
        val model = slot.modelId.trim()
        val check = validateConfig(slot, apiKey, customHeadersRaw, requireModel = true)
        if (!check.isValid) {
            return@withContext ProviderInferenceOutcome(
                success = false,
                provider = slot.provider,
                modelUsed = model,
                errorMessage = check.errorMessage
            )
        }

        val cleanKey = apiKey.trim()
        val endpoint = resolveInferenceEndpoint(slot)
        val payload = buildInferencePayload(slot.provider, model, prompt, systemPrompt)

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
        applyAuthAndHeaders(reqBuilder, slot, cleanKey, check.parsedHeaders)

        val startMs = System.currentTimeMillis()
        try {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ProviderInferenceOutcome(
                        success = false,
                        provider = slot.provider,
                        modelUsed = model,
                        latencyMs = latency,
                        httpCode = resp.code,
                        isTemporaryFailure = isTemporaryHttpCode(resp.code),
                        errorMessage = sanitizeError(
                            "${slot.provider.displayName} error (HTTP ${resp.code}): ${extractApiError(body)}",
                            cleanKey
                        )
                    )
                }
                val text = extractInferenceText(slot.provider, body)?.trim().orEmpty()
                if (text.isEmpty()) {
                    return@withContext ProviderInferenceOutcome(
                        success = false,
                        provider = slot.provider,
                        modelUsed = model,
                        latencyMs = latency,
                        httpCode = resp.code,
                        isTemporaryFailure = true,
                        errorMessage = "${slot.provider.displayName} returned empty inference response."
                    )
                }
                ProviderInferenceOutcome(
                    success = true,
                    text = text,
                    provider = slot.provider,
                    modelUsed = model,
                    latencyMs = latency,
                    httpCode = resp.code
                )
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            ProviderInferenceOutcome(
                success = false,
                provider = slot.provider,
                modelUsed = model,
                latencyMs = latency,
                isTemporaryFailure = isTemporaryNetworkException(e),
                errorMessage = sanitizeError(
                    "${slot.provider.displayName} request failed: ${e.localizedMessage ?: "Network error"}",
                    cleanKey
                )
            )
        }
    }

    private fun resolveModelsEndpoint(slot: ProviderSlotConfig): String {
        val base = slot.baseUrl.trim().trimEnd('/')
        return if (base.endsWith("/models")) base else "$base/models"
    }

    private fun resolveInferenceEndpoint(slot: ProviderSlotConfig): String {
        val customPath = slot.customInferenceEndpoint.trim()
        val base = slot.baseUrl.trim().trimEnd('/')
        if (slot.provider == BuildProviderType.GEMINI) {
            val cleanModel = slot.modelId.trim().removePrefix("models/")
            return "$base/models/$cleanModel:generateContent"
        }
        if (slot.provider == BuildProviderType.CUSTOM && customPath.isNotBlank()) {
            return if (customPath.startsWith("http://") || customPath.startsWith("https://")) {
                customPath
            } else {
                "$base/${customPath.trimStart('/')}"
            }
        }
        return if (base.endsWith("/chat/completions") || base.endsWith("/completions")) {
            base
        } else {
            "$base/chat/completions"
        }
    }

    private fun applyAuthAndHeaders(
        builder: Request.Builder,
        slot: ProviderSlotConfig,
        apiKey: String,
        parsedHeaders: Map<String, String>
    ) {
        when (slot.provider) {
            BuildProviderType.GEMINI -> {
                if (apiKey.isNotEmpty()) {
                    builder.header("x-goog-api-key", apiKey)
                }
            }
            BuildProviderType.OPENROUTER -> {
                if (apiKey.isNotEmpty()) {
                    builder.header("Authorization", "Bearer $apiKey")
                }
                builder.header("HTTP-Referer", "https://venomai.free")
                builder.header("X-Title", "Venom AI Build Studio")
            }
            BuildProviderType.GROQ, BuildProviderType.NVIDIA -> {
                if (apiKey.isNotEmpty()) {
                    builder.header("Authorization", "Bearer $apiKey")
                }
            }
            BuildProviderType.CUSTOM -> {
                if (apiKey.isNotEmpty()) {
                    when (slot.customAuthType) {
                        CustomAuthType.BEARER_TOKEN -> builder.header("Authorization", "Bearer $apiKey")
                        CustomAuthType.X_API_KEY -> builder.header("x-api-key", apiKey)
                        CustomAuthType.CUSTOM_HEADER -> {
                            val name = slot.customAuthHeaderName.trim().ifBlank { "Authorization" }
                            builder.header(name, apiKey)
                        }
                        CustomAuthType.NONE -> Unit
                    }
                }
            }
        }
        parsedHeaders.forEach { (k, v) ->
            builder.header(k, v)
        }
    }

    private fun buildInferencePayload(
        provider: BuildProviderType,
        model: String,
        prompt: String,
        systemPrompt: String
    ): String {
        return if (provider == BuildProviderType.GEMINI) {
            buildJsonObject {
                if (systemPrompt.isNotBlank()) {
                    put("system_instruction", buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", systemPrompt) })
                        })
                    })
                }
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", prompt) })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.2)
                })
            }.toString()
        } else {
            buildJsonObject {
                put("model", model)
                put("temperature", 0.2)
                put("messages", buildJsonArray {
                    if (systemPrompt.isNotBlank()) {
                        add(buildJsonObject {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                    }
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", prompt)
                    })
                })
            }.toString()
        }
    }

    private fun parseModelsResponse(provider: BuildProviderType, body: String): List<String> {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            if (provider == BuildProviderType.GEMINI || root.containsKey("models")) {
                val arr = root["models"]?.jsonArray ?: JsonArray(emptyList())
                arr.mapNotNull { item ->
                    val obj = item.jsonObject
                    val rawName = (obj["name"]?.jsonPrimitive?.contentOrNull
                        ?: obj["id"]?.jsonPrimitive?.contentOrNull).orEmpty().trim()
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        .orEmpty()
                    if (rawName.isEmpty()) {
                        null
                    } else if (provider == BuildProviderType.GEMINI && methods.isNotEmpty() && "generateContent" !in methods) {
                        null
                    } else {
                        rawName.removePrefix("models/")
                    }
                }.distinct().sorted()
            } else {
                val arr = root["data"]?.jsonArray ?: JsonArray(emptyList())
                arr.mapNotNull { item ->
                    item.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                }.distinct().sorted()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractInferenceText(provider: BuildProviderType, body: String): String? {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            if (provider == BuildProviderType.GEMINI && root.containsKey("candidates")) {
                val candidates = root["candidates"]?.jsonArray ?: return null
                val parts = candidates.firstOrNull()?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("parts")?.jsonArray
                    ?: return null
                parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                    .joinToString("\n")
            } else if (root.containsKey("choices")) {
                val choices = root["choices"]?.jsonArray ?: return null
                val first = choices.firstOrNull()?.jsonObject ?: return null
                first["message"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                    ?: first["text"]?.jsonPrimitive?.contentOrNull
            } else {
                // Fallback for custom providers returning { "text": "..." } or { "output": "..." }
                root["text"]?.jsonPrimitive?.contentOrNull
                    ?: root["output"]?.jsonPrimitive?.contentOrNull
                    ?: root["response"]?.jsonPrimitive?.contentOrNull
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractApiError(body: String): String {
        if (body.isBlank()) return "Empty error body"
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val errEl = root["error"]
            when (errEl) {
                is JsonObject -> errEl["message"]?.jsonPrimitive?.contentOrNull
                    ?: errEl["status"]?.jsonPrimitive?.contentOrNull
                    ?: body.take(140)
                else -> errEl?.jsonPrimitive?.contentOrNull
                    ?: root["message"]?.jsonPrimitive?.contentOrNull
                    ?: body.take(140)
            }
        } catch (_: Exception) {
            body.take(140)
        }
    }

    private fun isTemporaryHttpCode(code: Int): Boolean =
        code == 408 || code == 429 || code in 500..599

    private fun isTemporaryNetworkException(e: Exception): Boolean =
        e is SocketTimeoutException || e is ConnectException || e is UnknownHostException || e is IOException

    private fun sanitizeError(message: String, apiKey: String): String =
        validator.sanitizeLogMessage(message, apiKey)
}
