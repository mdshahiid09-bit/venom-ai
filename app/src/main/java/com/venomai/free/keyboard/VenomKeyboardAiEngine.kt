package com.venomai.free.keyboard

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

/**
 * Gemini-powered Universal Live Translator & grammar rewrite helper for Venom Keyboard.
 * Uses the user's saved Gemini API key from SecurePreferences (zero hardcoded keys).
 * Always redacts API keys from error messages and never crashes when offline.
 */
object VenomKeyboardAiEngine {
    private const val MODEL_ID = "gemini-2.5-flash"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun translate(
        text: String,
        targetLanguage: String,
        apiKey: String
    ): KeyboardTranslationResult = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext KeyboardTranslationResult(errorMessage = "Translate karne ke liye text khaali hai.")
        }
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext KeyboardTranslationResult(
                errorMessage = "Gemini API key missing — Settings > API Key mein apni key add karo."
            )
        }
        val target = targetLanguage.trim().ifBlank { "English" }

        val prompt = """
            You are Venom Keyboard's Universal Live Translator.
            Translate the user's message naturally into "$target".
            Also provide a VERY concise Hinglish back-meaning ("meaningPreview", max 16 words) so the user can double-check intent before manually tapping Send.
            Respond with STRICT JSON ONLY (no markdown fences):
            {"translatedText":"...","meaningPreview":"..."}

            User message:
            $cleanText
        """.trimIndent()

        val raw = callGemini(cleanKey, prompt)
            ?: return@withContext KeyboardTranslationResult(
                errorMessage = "Network/API error while translating. Internet aur API key check karo."
            )
        if (raw.errorMessage != null) {
            return@withContext KeyboardTranslationResult(errorMessage = raw.errorMessage)
        }
        parseTranslationJson(raw.text.orEmpty(), target)
    }

    suspend fun rewriteForCorrection(
        text: String,
        apiKey: String
    ): KeyboardRewriteResult = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext KeyboardRewriteResult(errorMessage = "Correct karne ke liye text khaali hai.")
        }
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext KeyboardRewriteResult(
                errorMessage = "Gemini API key missing — Settings > API Key mein apni key add karo."
            )
        }

        val prompt = """
            Fix spelling, grammar, and clarity while keeping the user's exact language (Hinglish/Hindi/English) and natural tone.
            Respond with STRICT JSON ONLY (no markdown fences):
            {"correctedText":"...","summary":"short Hinglish summary"}

            Text:
            $cleanText
        """.trimIndent()

        val raw = callGemini(cleanKey, prompt)
            ?: return@withContext KeyboardRewriteResult(
                errorMessage = "Network/API error while correcting text."
            )
        if (raw.errorMessage != null) {
            return@withContext KeyboardRewriteResult(errorMessage = raw.errorMessage)
        }
        parseRewriteJson(raw.text.orEmpty())
    }

    private data class RawGeminiReply(val text: String? = null, val errorMessage: String? = null)

    private fun callGemini(cleanKey: String, prompt: String): RawGeminiReply? {
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_ID:generateContent?key=$cleanKey"
        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.25)
            })
        }.toString()

        return runCatching {
            val req = Request.Builder()
                .url(endpoint)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val apiMsg = runCatching {
                        json.parseToJsonElement(bodyStr).jsonObject["error"]
                            ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull?.trim()
                    }.getOrNull().orEmpty().replace(cleanKey, "[REDACTED]")
                    val err = when (resp.code) {
                        401, 403 -> "Invalid Gemini API key (${resp.code})."
                        429 -> "Gemini API quota limit reached (429)."
                        else -> if (apiMsg.isNotEmpty()) "Translator error (${resp.code}): $apiMsg" else "Translator HTTP ${resp.code}."
                    }
                    return@use RawGeminiReply(errorMessage = err)
                }
                val root = json.parseToJsonElement(bodyStr).jsonObject
                val replyText = root["candidates"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
                    ?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.trim()
                if (replyText.isNullOrBlank()) {
                    RawGeminiReply(errorMessage = "Empty response from Gemini Translator.")
                } else {
                    RawGeminiReply(text = replyText)
                }
            }
        }.getOrElse { err ->
            val safeMsg = (err.localizedMessage ?: "Connection failed").replace(cleanKey, "[REDACTED]")
            RawGeminiReply(errorMessage = "Offline/network error: $safeMsg")
        }
    }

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
            meaningPreview = "Translated to $targetLanguage — bhejne se pehle check kar lo.",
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
