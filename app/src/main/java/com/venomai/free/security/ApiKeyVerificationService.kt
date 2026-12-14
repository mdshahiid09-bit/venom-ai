package com.venomai.free.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
 * SECURITY RULES:
 * - Never logs raw API keys.
 * - Never trusts user chat claims ("I added my API key").
 * - A key is marked validated ONLY after format check AND a live 2xx response from the provider.
 * - HTTP 401/403 returns [ApiKeyVerificationResult.Invalid] so callers immediately revoke access.
 * - Supports both Google AI Studio (`AIza...`) and Vertex AI Express Mode (`AQ....`) keys
 *   with automatic HTTP 404 fallback endpoints (`countTokens` -> `models`).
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
     * For Gemini (`AIza` and Vertex Express `AQ.`), automatically tries fallback
     * endpoints if a specific route returns HTTP 404.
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

        val requests = buildValidationRequests(normalizedProvider, cleanedKey, effectiveBase)
        if (requests.isEmpty()) {
            return@withContext ApiKeyVerificationResult.Invalid(
                httpCode = 0,
                reason = "Invalid endpoint URL for $normalizedProvider.",
                isFormatError = true
            )
        }

        var lastInvalid: ApiKeyVerificationResult.Invalid? = null

        for ((idx, request) in requests.withIndex()) {
            val attempt = runCatching {
                httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    val errSnippet = if (code !in 200..299) {
                        runCatching { response.body?.string().orEmpty().take(300) }.getOrDefault("")
                    } else ""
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
                            ApiKeyVerificationResult.Invalid(
                                httpCode = code,
                                reason = "Authentication rejected by $normalizedProvider (HTTP $code). Key is invalid or revoked."
                            )
                        }
                        code == 400 && errSnippet.contains("API_KEY_INVALID", ignoreCase = true) -> {
                            ApiKeyVerificationResult.Invalid(
                                httpCode = 400,
                                reason = "Gemini API key is invalid or expired (API_KEY_INVALID)."
                            )
                        }
                        else -> {
                            ApiKeyVerificationResult.Invalid(
                                httpCode = code,
                                reason = "$normalizedProvider validation failed (HTTP $code)."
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
            lastInvalid = inv
            val hasNext = idx < requests.lastIndex
            // Retry fallback endpoint only on HTTP 404 or transient 400 route mismatch (not auth failure)
            val shouldFallback = hasNext && (inv.httpCode == 404 || (inv.httpCode == 400 && !inv.reason.contains("API_KEY_INVALID", ignoreCase = true)))
            if (!shouldFallback) {
                return@withContext inv
            }
        }

        lastInvalid ?: ApiKeyVerificationResult.Invalid(
            httpCode = 0,
            reason = "$normalizedProvider validation failed."
        )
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
        effectiveBase: String
    ): List<Request> {
        if (effectiveBase.isBlank()) return emptyList()
        val encodedKey = runCatching { URLEncoder.encode(cleanedKey, "UTF-8") }.getOrDefault(cleanedKey)
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val pingPayload = """{"contents":[{"role":"user","parts":[{"text":"hi"}]}]}"""

        return when (providerId) {
            "GEMINI" -> {
                val out = mutableListOf<Request>()
                if (cleanedKey.startsWith("AQ.")) {
                    // Vertex AI Express Mode keys do NOT support GET /publishers/google/models (returns HTTP 404).
                    // Use zero-cost countTokens POST on gemini-2.5-flash, with fallbacks.
                    runCatching {
                        out += Request.Builder()
                            .url("https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:countTokens?key=$encodedKey")
                            .post(pingPayload.toRequestBody(jsonMedia))
                            .build()
                    }
                    runCatching {
                        out += Request.Builder()
                            .url("https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.0-flash:countTokens?key=$encodedKey")
                            .post(pingPayload.toRequestBody(jsonMedia))
                            .build()
                    }
                    runCatching {
                        out += Request.Builder()
                            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1&key=$encodedKey")
                            .get()
                            .build()
                    }
                } else {
                    // Standard Google AI Studio (AIza...) key: fast GET /models + countTokens fallback
                    runCatching {
                        out += Request.Builder()
                            .url("$effectiveBase/models?pageSize=1&key=$encodedKey")
                            .get()
                            .build()
                    }
                    runCatching {
                        out += Request.Builder()
                            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:countTokens?key=$encodedKey")
                            .post(pingPayload.toRequestBody(jsonMedia))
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
