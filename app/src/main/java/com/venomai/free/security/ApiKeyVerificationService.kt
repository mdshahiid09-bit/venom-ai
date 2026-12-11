package com.venomai.free.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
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
     * Performs a lightweight live validation call (GET /models) against the chosen provider.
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

        val request = buildLightweightValidationRequest(normalizedProvider, cleanedKey, effectiveBase)
            ?: return@withContext ApiKeyVerificationResult.Invalid(
                httpCode = 0,
                reason = "Invalid endpoint URL for $normalizedProvider.",
                isFormatError = true
            )

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val code = response.code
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

    private fun buildLightweightValidationRequest(
        providerId: String,
        cleanedKey: String,
        effectiveBase: String
    ): Request? {
        if (effectiveBase.isBlank()) return null
        return runCatching {
            when (providerId) {
                "GEMINI" -> {
                    val url = if (cleanedKey.startsWith("AQ.")) {
                        "https://aiplatform.googleapis.com/v1/publishers/google/models?key=$cleanedKey"
                    } else {
                        "$effectiveBase/models?pageSize=1&key=$cleanedKey"
                    }
                    Request.Builder().url(url).get().build()
                }
                else -> {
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
                }
            }
        }.getOrNull()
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
