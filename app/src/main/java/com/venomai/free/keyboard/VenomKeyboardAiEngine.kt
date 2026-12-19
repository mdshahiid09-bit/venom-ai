package com.venomai.free.keyboard

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class KeyboardTranslationResult(
    val translatedText: String? = null,
    val meaningPreview: String? = null,
    val errorMessage: String? = null
) {
    val isSuccess: Boolean get() = !translatedText.isNullOrBlank() && errorMessage.isNullOrBlank()
}

data class KeyboardRewriteResult(
    val correctedText: String? = null,
    val summary: String? = null,
    val errorMessage: String? = null
) {
    val isSuccess: Boolean get() = !correctedText.isNullOrBlank() && errorMessage.isNullOrBlank()
}

data class KeyboardModelsFetchResult(
    val models: List<String> = emptyList(),
    val httpCode: Int = 0,
    val errorMessage: String? = null
) {
    val isSuccess: Boolean get() = models.isNotEmpty() && errorMessage.isNullOrBlank()
}

data class KeyboardConnectionTestResult(
    val ok: Boolean,
    val httpCode: Int,
    val latencyMs: Long,
    val modelUsed: String,
    val message: String
)

/**
 * Multi-Provider BYOK AI Engine for Venom Keyboard (Gemini / Groq / OpenRouter).
 * ZERO hardcoded deprecated models — every model is fetched live from the selected provider's
 * `/models` endpoint and persisted dynamically. All API keys stay encrypted in
 * EncryptedSharedPreferences and are strictly redacted from error messages.
 */
object VenomKeyboardAiEngine {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    private data class RawAiReply(
        val text: String? = null,
        val httpCode: Int = 0,
        val errorMessage: String? = null
    )

    suspend fun fetchLiveModels(
        provider: KeyboardAiProvider,
        apiKey: String
    ): KeyboardModelsFetchResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext KeyboardModelsFetchResult(
                errorMessage = "API key missing for ${provider.displayName}. Paste your key first."
            )
        }
        val req = when (provider) {
            KeyboardAiProvider.GEMINI -> {
                val encoded = URLEncoder.encode(cleanKey, "UTF-8")
                Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?key=$encoded")
                    .get()
                    .build()
            }
            KeyboardAiProvider.GROQ -> {
                Request.Builder()
                    .url("https://api.groq.com/openai/v1/models")
                    .header("Authorization", "Bearer $cleanKey")
                    .get()
                    .build()
            }
            KeyboardAiProvider.OPENROUTER -> {
                Request.Builder()
                    .url("https://openrouter.ai/api/v1/models")
                    .header("Authorization", "Bearer $cleanKey")
                    .get()
                    .build()
            }
        }

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractErrorMessage(body, cleanKey)
                    return@use KeyboardModelsFetchResult(
                        httpCode = resp.code,
                        errorMessage = formatHttpError(provider, resp.code, detail)
                    )
                }
                val parsed = when (provider) {
                    KeyboardAiProvider.GEMINI -> parseGeminiModelsList(body)
                    KeyboardAiProvider.GROQ, KeyboardAiProvider.OPENROUTER -> parseOpenAiModelsList(body)
                }
                if (parsed.isEmpty()) {
                    KeyboardModelsFetchResult(
                        httpCode = resp.code,
                        errorMessage = "No compatible text models returned by ${provider.displayName}."
                    )
                } else {
                    KeyboardModelsFetchResult(models = parsed, httpCode = resp.code)
                }
            }
        }.getOrElse { err ->
            KeyboardModelsFetchResult(
                errorMessage = "Network error fetching ${provider.displayName} models: ${redact(err.localizedMessage, cleanKey)}"
            )
        }
    }

    suspend fun testConnection(
        provider: KeyboardAiProvider,
        apiKey: String,
        modelId: String
    ): KeyboardConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext KeyboardConnectionTestResult(
                ok = false,
                httpCode = 0,
                latencyMs = 0L,
                modelUsed = "",
                message = "API key missing for ${provider.displayName}."
            )
        }
        val startMs = System.currentTimeMillis()
        val effectiveModel = if (modelId.isNotBlank()) {
            modelId.trim()
        } else {
            val fetched = fetchLiveModels(provider, cleanKey)
            if (!fetched.isSuccess) {
                return@withContext KeyboardConnectionTestResult(
                    ok = false,
                    httpCode = fetched.httpCode,
                    latencyMs = System.currentTimeMillis() - startMs,
                    modelUsed = "",
                    message = fetched.errorMessage ?: "Failed to fetch live models."
                )
            }
            fetched.models.first()
        }

        val reply = generateText(
            provider = provider,
            apiKey = cleanKey,
            modelId = effectiveModel,
            systemPrompt = "Reply with the single word OK.",
            userText = "ping"
        )
        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        if (reply.errorMessage == null && !reply.text.isNullOrBlank()) {
            KeyboardConnectionTestResult(
                ok = true,
                httpCode = reply.httpCode.takeIf { it > 0 } ?: 200,
                latencyMs = latency,
                modelUsed = effectiveModel,
                message = "Connected (${latency}ms) • $effectiveModel"
            )
        } else {
            KeyboardConnectionTestResult(
                ok = false,
                httpCode = reply.httpCode,
                latencyMs = latency,
                modelUsed = effectiveModel,
                message = reply.errorMessage ?: "Connection failed."
            )
        }
    }

    suspend fun translateWithPreview(
        context: Context,
        text: String,
        targetLanguage: String
    ): KeyboardTranslationResult {
        VenomKeyboardRepository.init(context)
        val settings = VenomKeyboardRepository.settingsFlow.value
        val provider = settings.selectedProvider
        val apiKey = VenomKeyboardRepository.resolveEffectiveApiKey(context, provider)
        return translateWithPreview(
            provider = provider,
            apiKey = apiKey,
            modelId = settings.selectedModelId,
            text = text,
            targetLanguage = targetLanguage,
            context = context
        )
    }

    suspend fun translateWithPreview(
        provider: KeyboardAiProvider,
        apiKey: String,
        modelId: String,
        text: String,
        targetLanguage: String,
        context: Context? = null
    ): KeyboardTranslationResult = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext KeyboardTranslationResult(errorMessage = "Translate karne ke liye text khaali hai.")
        }
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext KeyboardTranslationResult(
                errorMessage = "${provider.displayName} API key missing — Keyboard Studio mein key save karo."
            )
        }
        val resolvedModel = resolveModelDynamically(context, provider, cleanKey, modelId)
            ?: return@withContext KeyboardTranslationResult(
                errorMessage = "No live model available for ${provider.displayName}. Keyboard Studio > Fetch Live Models tap karo."
            )

        val target = targetLanguage.trim().ifBlank { "English" }
        val systemPrompt = """
            You are Venom Keyboard's Universal Live Translator.
            Translate the user's message naturally into "$target".
            Also provide a concise Hinglish back-meaning ("meaningPreview", max 16 words) so the user verifies intent before manually tapping Send.
            Respond with STRICT JSON ONLY (no markdown fences):
            {"translatedText":"...","meaningPreview":"..."}
        """.trimIndent()

        val raw = generateText(provider, cleanKey, resolvedModel, systemPrompt, cleanText)
        if (raw.errorMessage != null) {
            return@withContext KeyboardTranslationResult(errorMessage = raw.errorMessage)
        }
        parseTranslationJson(raw.text.orEmpty(), target)
    }

    suspend fun transformDraft(
        context: Context,
        text: String,
        mode: KeyboardTransformMode
    ): KeyboardRewriteResult {
        VenomKeyboardRepository.init(context)
        val settings = VenomKeyboardRepository.settingsFlow.value
        val provider = settings.selectedProvider
        val apiKey = VenomKeyboardRepository.resolveEffectiveApiKey(context, provider)
        return rewriteWithInstruction(
            provider = provider,
            apiKey = apiKey,
            modelId = settings.selectedModelId,
            text = text,
            instruction = mode.instruction,
            context = context
        )
    }

    suspend fun rewriteWithInstruction(
        context: Context,
        text: String,
        instruction: String
    ): KeyboardRewriteResult {
        VenomKeyboardRepository.init(context)
        val settings = VenomKeyboardRepository.settingsFlow.value
        val provider = settings.selectedProvider
        val apiKey = VenomKeyboardRepository.resolveEffectiveApiKey(context, provider)
        return rewriteWithInstruction(
            provider = provider,
            apiKey = apiKey,
            modelId = settings.selectedModelId,
            text = text,
            instruction = instruction,
            context = context
        )
    }

    suspend fun rewriteWithInstruction(
        provider: KeyboardAiProvider,
        apiKey: String,
        modelId: String,
        text: String,
        instruction: String,
        context: Context? = null
    ): KeyboardRewriteResult = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext KeyboardRewriteResult(errorMessage = "Edit karne ke liye text khaali hai.")
        }
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext KeyboardRewriteResult(
                errorMessage = "${provider.displayName} API key missing — Keyboard Studio mein key save karo."
            )
        }
        val resolvedModel = resolveModelDynamically(context, provider, cleanKey, modelId)
            ?: return@withContext KeyboardRewriteResult(
                errorMessage = "No live model available for ${provider.displayName}. Keyboard Studio > Fetch Live Models tap karo."
            )

        val systemPrompt = """
            You are Venom Keyboard's inline AI editor.
            Follow this exact instruction on the user's draft text: $instruction
            Respond with STRICT JSON ONLY (no markdown fences):
            {"correctedText":"...","summary":"short Hinglish summary"}
        """.trimIndent()

        val raw = generateText(provider, cleanKey, resolvedModel, systemPrompt, cleanText)
        if (raw.errorMessage != null) {
            return@withContext KeyboardRewriteResult(errorMessage = raw.errorMessage)
        }
        parseRewriteJson(raw.text.orEmpty())
    }

    private suspend fun resolveModelDynamically(
        context: Context?,
        provider: KeyboardAiProvider,
        apiKey: String,
        requestedModel: String
    ): String? {
        val clean = requestedModel.trim()
        if (clean.isNotEmpty()) return clean
        val fetched = fetchLiveModels(provider, apiKey)
        if (!fetched.isSuccess) return null
        if (context != null) {
            VenomKeyboardRepository.saveFetchedModels(context, provider, fetched.models)
        }
        return fetched.models.firstOrNull()
    }

    private suspend fun generateText(
        provider: KeyboardAiProvider,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userText: String
    ): RawAiReply = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val cleanModel = modelId.trim().removePrefix("models/")
        if (cleanModel.isEmpty()) {
            return@withContext RawAiReply(
                errorMessage = "No model selected for ${provider.displayName}. Tap 'Fetch Live Models' in Keyboard Studio."
            )
        }

        val request = when (provider) {
            KeyboardAiProvider.GEMINI -> {
                val encodedKey = URLEncoder.encode(cleanKey, "UTF-8")
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$encodedKey"
                val payload = buildJsonObject {
                    put("systemInstruction", buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", systemPrompt) })
                        })
                    })
                    put("contents", buildJsonArray {
                        add(buildJsonObject {
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", userText) })
                            })
                        })
                    })
                    put("generationConfig", buildJsonObject {
                        put("temperature", 0.25)
                    })
                }.toString()
                Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
            }

            KeyboardAiProvider.GROQ, KeyboardAiProvider.OPENROUTER -> {
                val url = if (provider == KeyboardAiProvider.GROQ) {
                    "https://api.groq.com/openai/v1/chat/completions"
                } else {
                    "https://openrouter.ai/api/v1/chat/completions"
                }
                val payload = buildJsonObject {
                    put("model", cleanModel)
                    put("temperature", 0.25)
                    put("messages", buildJsonArray {
                        add(buildJsonObject {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", userText)
                        })
                    })
                }.toString()
                val builder = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $cleanKey")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                if (provider == KeyboardAiProvider.OPENROUTER) {
                    builder.header("X-Title", "Venom Keyboard")
                }
                builder.build()
            }
        }

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractErrorMessage(body, cleanKey)
                    return@use RawAiReply(
                        httpCode = resp.code,
                        errorMessage = formatHttpError(provider, resp.code, detail)
                    )
                }
                val text = when (provider) {
                    KeyboardAiProvider.GEMINI -> parseGeminiReplyText(body)
                    KeyboardAiProvider.GROQ, KeyboardAiProvider.OPENROUTER -> parseOpenAiReplyText(body)
                }
                if (text.isNullOrBlank()) {
                    RawAiReply(httpCode = resp.code, errorMessage = "Empty reply from ${provider.displayName}.")
                } else {
                    RawAiReply(text = text, httpCode = resp.code)
                }
            }
        }.getOrElse { err ->
            RawAiReply(errorMessage = "Network error (${provider.displayName}): ${redact(err.localizedMessage, cleanKey)}")
        }
    }

    internal fun parseGeminiModelsList(body: String): List<String> {
        return runCatching {
            val arr = json.parseToJsonElement(body).jsonObject["models"]?.jsonArray ?: return emptyList()
            arr.mapNotNull { el ->
                val obj = el.jsonObject
                val methods = obj["supportedGenerationMethods"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    .orEmpty()
                if ("generateContent" !in methods) return@mapNotNull null
                obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }.distinct()
        }.getOrDefault(emptyList())
    }

    internal fun parseOpenAiModelsList(body: String): List<String> {
        return runCatching {
            val arr = json.parseToJsonElement(body).jsonObject["data"]?.jsonArray ?: return emptyList()
            arr.mapNotNull { el ->
                el.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            }.distinct().sorted()
        }.getOrDefault(emptyList())
    }

    private fun parseGeminiReplyText(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.trim()
    }.getOrNull()

    private fun parseOpenAiReplyText(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["choices"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull?.trim()
    }.getOrNull()

    internal fun parseTranslationJson(rawText: String, targetLanguage: String): KeyboardTranslationResult {
        val cleaned = stripCodeFence(rawText)
        val parsed = runCatching { json.parseToJsonElement(cleaned).jsonObject }.getOrNull()
        if (parsed != null) {
            val translated = parsed["translatedText"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val meaning = parsed["meaningPreview"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (translated.isNotEmpty()) {
                return KeyboardTranslationResult(
                    translatedText = translated,
                    meaningPreview = meaning.ifBlank { "Translated to $targetLanguage" }
                )
            }
        }
        return KeyboardTranslationResult(
            translatedText = cleaned.trim().takeIf { it.isNotEmpty() },
            meaningPreview = "Translated to $targetLanguage — verify before Send.",
            errorMessage = if (cleaned.isBlank()) "Translator returned empty output." else null
        )
    }

    internal fun parseRewriteJson(rawText: String): KeyboardRewriteResult {
        val cleaned = stripCodeFence(rawText)
        val parsed = runCatching { json.parseToJsonElement(cleaned).jsonObject }.getOrNull()
        if (parsed != null) {
            val corrected = parsed["correctedText"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val summary = parsed["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (corrected.isNotEmpty()) {
                return KeyboardRewriteResult(
                    correctedText = corrected,
                    summary = summary.ifBlank { "Corrected" }
                )
            }
        }
        return KeyboardRewriteResult(
            correctedText = cleaned.trim().takeIf { it.isNotEmpty() },
            summary = "Corrected",
            errorMessage = if (cleaned.isBlank()) "Empty correction result." else null
        )
    }

    private fun formatHttpError(provider: KeyboardAiProvider, code: Int, detail: String): String = when (code) {
        401, 403 -> "${provider.displayName} auth error ($code). Check your API key."
        404 -> "${provider.displayName} model not found (404). Open Keyboard Studio & tap 'Fetch Live Models'."
        429 -> "${provider.displayName} quota/rate limit (429)."
        else -> if (detail.isNotBlank()) "${provider.displayName} error ($code): $detail" else "${provider.displayName} HTTP $code."
    }

    private fun extractErrorMessage(body: String, apiKey: String): String = runCatching {
        val err = json.parseToJsonElement(body).jsonObject["error"]
        when {
            err?.jsonObject != null -> err.jsonObject["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
            else -> err?.jsonPrimitive?.contentOrNull.orEmpty()
        }
    }.getOrDefault("").let { redact(it, apiKey) }.take(140)

    private fun redact(msg: String?, key: String): String {
        val safe = msg.orEmpty().trim()
        return if (key.isNotEmpty()) safe.replace(key, "[REDACTED]") else safe
    }

    private fun stripCodeFence(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        return trimmed
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }
}
