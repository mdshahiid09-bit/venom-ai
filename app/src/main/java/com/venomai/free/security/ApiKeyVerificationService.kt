package com.venomai.free.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed class ApiKeyVerificationResult {
    data class Valid(
        val record: ApiKeyVerificationRecord,
        val message: String
    ) : ApiKeyVerificationResult()

    data class Invalid(
        val httpCode: Int,
        val reason: String,
        val isFormatError: Boolean = false
    ) : ApiKeyVerificationResult()
}

/**
 * Performs real format checks + live lightweight HTTP validation for user API keys.
 *
 * SECURITY & DESIGN RULES:
 * - Never logs raw API keys.
 * - Never hardcodes any model IDs; uses model-agnostic `/models` discovery and the
 *   caller-supplied dynamic `modelId` only when needed.
 * - Google issues `AQ.` keys for BOTH Google AI Studio and Vertex AI Express Mode:
 *   always tests AI Studio first (`generativelanguage.googleapis.com/v1beta/models`)
 *   and falls back across Vertex AI Express (`aiplatform.googleapis.com`) even on
 *   HTTP 400/401/403/404 so a valid key on one Google host is never falsely rejected
 *   by the other host.
 */
class ApiKeyVerificationService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    fun validateFormat(
        providerId: String,
        rawKey: String,
        baseUrl: String = ""
    ): String? {
        val key = sanitizeKey(rawKey)
        if (key.isEmpty()) return "API key is empty."
        if (key.any { it.isWhitespace() }) return "API key contains whitespace."

        return when (providerId.trim().uppercase()) {
            "GEMINI" -> {
                if (key.length < 20) {
                    "Gemini API key is too short."
                } else if (!key.startsWith("AIza") && !key.startsWith("AQ.")) {
                    "Gemini API key must start with 'AIza' or 'AQ.'."
                } else null
            }
            "OPENROUTER" -> {
                if (key.length < 20 || !key.startsWith("sk-or-", ignoreCase = true)) {
                    "OpenRouter API key must start with 'sk-or-'."
                } else null
            }
            "GROQ" -> {
                if (key.length < 20 || !key.startsWith("gsk_", ignoreCase = true)) {
                    "Groq API key must start with 'gsk_'."
                } else null
            }
            "OPENAI" -> {
                if (key.length < 20 || !key.startsWith("sk-", ignoreCase = true)) {
                    "OpenAI API key must start with 'sk-'."
                } else null
            }
            "DEEPSEEK" -> {
                if (key.length < 16 || !key.startsWith("sk-", ignoreCase = true)) {
                    "DeepSeek API key must start with 'sk-'."
                } else null
            }
            "CUSTOM", "CUSTOM_OPENAI" -> {
                val url = baseUrl.trim()
                if (key.length < 8) {
                    "Custom API key is too short."
                } else if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) {
                    "Custom provider requires a valid http(s):// Base URL."
                } else null
            }
            else -> {
                if (key.length < 12) "API key format is invalid." else null
            }
        }
    }

    /**
     * Performs a lightweight live validation call against the chosen provider.
     * Tests all compatible endpoints (AI Studio + Vertex Express for Gemini) before
     * returning Invalid, and surfaces the real provider error message if all fail.
     */
    suspend fun verifyLive(
        providerId: String,
        rawKey: String,
        baseUrl: String,
        modelId: String
    ): ApiKeyVerificationResult = withContext(Dispatchers.IO) {
        val cleanedKey = sanitizeKey(rawKey)
        val normalizedProvider = providerId.trim().uppercase()
        val effectiveBase = resolveBaseUrl(normalizedProvider, baseUrl)

        val formatError = validateFormat(normalizedProvider, cleanedKey, effectiveBase)
        if (formatError != null) {
            return@withContext ApiKeyVerificationResult.Invalid(
                httpCode = 0,
                reason = formatError,
                isFormatError = true
            )
        }

        val requests = buildValidationRequests(normalizedProvider, cleanedKey, effectiveBase, modelId)
        if (requests.isEmpty()) {
            return@withContext ApiKeyVerificationResult.Invalid(
                httpCode = 0,
                reason = "Invalid endpoint URL for $normalizedProvider.",
                isFormatError = true
            )
        }

        var bestInvalid: ApiKeyVerificationResult.Invalid? = null

        for ((idx, request) in requests.withIndex()) {
            val attempt = runCatching {
                httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    val rawBody = if (code !in 200..299) {
                        runCatching { response.body?.string().orEmpty().take(600) }.getOrDefault("")
                    } else ""
                    val serverMsg = extractErrorMessage(rawBody)

                    when {
                        code in 200..299 -> {
                            val record = ApiKeyVerificationRecord(
                                providerId = normalizedProvider,
                                baseUrl = effectiveBase,
                                modelId = modelId.trim(),
                                keyFingerprint = ApiKeyFingerprinter.sha256Hex(cleanedKey),
                                validated = true,
                                validatedAt = nowProvider(),
                                lastFailureReason = ""
                            )
                            ApiKeyVerificationResult.Valid(
                                record = record,
                                message = "Live verification succeeded ($normalizedProvider)."
                            )
                        }
                        code == 401 || code == 403 -> {
                            val detail = if (serverMsg.isNotBlank()) " — $serverMsg" else ""
                            ApiKeyVerificationResult.Invalid(
                                httpCode = code,
                                reason = "Authentication rejected by $normalizedProvider (HTTP $code)$detail"
                            )
                        }
                        code == 400 && rawBody.contains("API_KEY_INVALID", ignoreCase = true) -> {
                            ApiKeyVerificationResult.Invalid(
                                httpCode = 400,
                                reason = "Gemini API key is invalid or expired (API_KEY_INVALID)."
                            )
                        }
                        else -> {
                            val detail = if (serverMsg.isNotBlank()) " — $serverMsg" else ""
                            ApiKeyVerificationResult.Invalid(
                                httpCode = code,
                                reason = "$normalizedProvider validation failed (HTTP $code)$detail"
                            )
                        }
                    }
                }
            }.getOrElse { err ->
                ApiKeyVerificationResult.Invalid(
                    httpCode = 0,
                    reason = "Network error during live key verification: ${err.message ?: "connection failed"}."
                )
            }

            if (attempt is ApiKeyVerificationResult.Valid) {
                return@withContext attempt
            }

            val inv = attempt as ApiKeyVerificationResult.Invalid
            if (bestInvalid == null || inv.httpCode == 401 || inv.httpCode == 403 || inv.httpCode == 400) {
                bestInvalid = inv
            }

            // For GEMINI, keep trying remaining candidate hosts/routes (AI Studio <-> Vertex AI Express)
            // because a valid AI Studio AQ. key gets 403 on Vertex, and a valid Vertex AQ. key gets 400/403 on AI Studio.
            val hasNext = idx < requests.lastIndex
            val shouldContinue = hasNext && (normalizedProvider == "GEMINI" && inv.httpCode != 0)
            if (!shouldContinue) {
                return@withContext inv
            }
        }

        bestInvalid ?: ApiKeyVerificationResult.Invalid(
            httpCode = 0,
            reason = "$normalizedProvider validation failed."
        )
    }

    private fun extractErrorMessage(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return runCatching {
            val root = JSONObject(rawBody)
            val errObj = root.optJSONObject("error")
            val msg = errObj?.optString("message").orEmpty().ifBlank { root.optString("message").orEmpty() }
            msg.trim().take(160)
        }.getOrDefault("")
    }

    private fun resolveBaseUrl(providerId: String, baseUrl: String): String {
        val cleaned = baseUrl.trim().trimEnd('/')
        if (cleaned.isNotEmpty()) return cleaned
        return when (providerId) {
            "GEMINI" -> "https://generativelanguage.googleapis.com/v1beta"
            "OPENROUTER" -> "https://openrouter.ai/api/v1"
            "GROQ" -> "https://api.groq.com/openai/v1"
            "OPENAI" -> "https://api.openai.com/v1"
            "DEEPSEEK" -> "https://api.deepseek.com/v1"
            else -> ""
        }
    }

    private fun buildValidationRequests(
        providerId: String,
        cleanedKey: String,
        effectiveBase: String,
        modelId: String
    ): List<Request> {
        if (effectiveBase.isBlank()) return emptyList()
        val encodedKey = runCatching { URLEncoder.encode(cleanedKey, "UTF-8") }.getOrDefault(cleanedKey)
        val cleanModel = modelId.trim().removePrefix("models/").trim()
        val encodedModel = if (cleanModel.isNotEmpty()) {
            runCatching { URLEncoder.encode(cleanModel, "UTF-8") }.getOrDefault(cleanModel)
        } else ""
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val pingPayload = """{"contents":[{"role":"user","parts":[{"text":"hi"}]}]}"""

        return when (providerId) {
            "GEMINI" -> {
                val out = mutableListOf<Request>()
                // 1. Always try Google AI Studio model-agnostic GET /models FIRST (works for AIza AND AI Studio AQ. keys)
                runCatching {
                    out += Request.Builder()
                        .url("$effectiveBase/models?pageSize=1&key=$encodedKey")
                        .get()
                        .build()
                }
                // 2. Same AI Studio endpoint using x-goog-api-key header (handles keys with special chars / header-only configs)
                runCatching {
                    out += Request.Builder()
                        .url("$effectiveBase/models?pageSize=1")
                        .header("x-goog-api-key", cleanedKey)
                        .get()
                        .build()
                }
                // 3. Dynamic user modelId on AI Studio countTokens (zero hardcoded model names)
                if (encodedModel.isNotEmpty()) {
                    runCatching {
                        out += Request.Builder()
                            .url("$effectiveBase/models/$encodedModel:countTokens?key=$encodedKey")
                            .post(pingPayload.toRequestBody(jsonMedia))
                            .build()
                    }
                }
                // 4. Vertex AI Express Mode fallbacks for AQ. keys (dynamic modelId + model-agnostic discovery)
                if (cleanedKey.startsWith("AQ.")) {
                    if (encodedModel.isNotEmpty()) {
                        runCatching {
                            out += Request.Builder()
                                .url("https://aiplatform.googleapis.com/v1/publishers/google/models/$encodedModel:countTokens?key=$encodedKey")
                                .post(pingPayload.toRequestBody(jsonMedia))
                                .build()
                        }
                        runCatching {
                            out += Request.Builder()
                                .url("https://aiplatform.googleapis.com/v1beta1/publishers/google/models/$encodedModel:countTokens?key=$encodedKey")
                                .post(pingPayload.toRequestBody(jsonMedia))
                                .build()
                        }
                    }
                    runCatching {
                        out += Request.Builder()
                            .url("https://aiplatform.googleapis.com/v1beta1/publishers/google/models?pageSize=1&key=$encodedKey")
                            .get()
                            .build()
                    }
                }
                out
            }
            else -> {
                val req = runCatching {
                    val url = if (effectiveBase.endsWith("/models")) effectiveBase else "$effectiveBase/models"
                    val builder = Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer $cleanedKey")
                        .get()
                    if (providerId == "OPENROUTER") {
                        builder.header("HTTP-Referer", "https://venomai.app")
                        builder.header("X-Title", "Venom AI")
                    }
                    builder.build()
                }.getOrNull()
                listOfNotNull(req)
            }
        }
    }

    companion object {
        fun sanitizeKey(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            var s = raw.trim()
            if (s.startsWith("Bearer ", ignoreCase = true)) {
                s = s.substring(7).trim()
            }
            s = s.trim('"', '\'', '`')
            return s.filter { ch -> ch.code in 0x21..0x7E }
        }
    }
}
