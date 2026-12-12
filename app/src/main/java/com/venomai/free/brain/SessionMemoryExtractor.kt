package com.venomai.free.brain

import com.venomai.free.data.model.MemoryCategories
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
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

data class ExtractedMemoryFact(
    val fact: String,
    val category: String
)

data class SessionInsightResult(
    val sessionSummary: String = "",
    val memories: List<ExtractedMemoryFact> = emptyList()
)

/**
 * Lightweight, fail-safe background Gemini REST extractor that:
 * 1) Generates a concise 1-2 sentence summary for a conversation session (for Cross-Session Recall).
 * 2) Extracts lasting, high-value personal insights about the user (nature/personality, likes/dislikes,
 *    habits, relationships, goals, preferences, promises) for Smart Auto-Memory.
 *
 * Runs strictly on Dispatchers.IO, uses compact prompts, never blocks UI/Voice, and swallows
 * network/rate-limit errors gracefully.
 */
class SessionMemoryExtractor {

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun extractInsights(
        apiKey: String,
        messages: List<TranscriptMessage>,
        existingMemories: List<MemoryEntry>,
        extractMemories: Boolean,
        extractSummary: Boolean
    ): SessionInsightResult? = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty() || (!extractMemories && !extractSummary)) return@withContext null

        val relevantTurns = messages
            .filter { (it.role == TranscriptRole.USER || it.role == TranscriptRole.VENOM) && it.text.isNotBlank() }
            .takeLast(30)
        if (relevantTurns.size < 2) return@withContext null

        val conversationText = relevantTurns.joinToString("\n") { msg ->
            val speaker = if (msg.role == TranscriptRole.USER) "User" else "Assistant"
            "$speaker: ${msg.text.trim().take(360)}"
        }.take(6000)

        val existingMemoryLines = existingMemories
            .takeLast(40)
            .joinToString("\n") { "- [${it.category}] ${it.text}" }
            .ifBlank { "(none yet)" }

        val instruction = buildString {
            appendLine("You are Venom AI's silent background memory & session-continuity analyzer.")
            appendLine("Return ONLY valid JSON with no markdown fences and no extra prose:")
            appendLine("""{"session_summary": "...", "memories": [{"fact": "...", "category": "Personal|Preferences|Work|Important|General"}]}""")
            appendLine()
            if (extractSummary) {
                appendLine("1. session_summary: Write 1-2 crisp sentences capturing the main topic(s), decisions, questions, or mood of this session so the assistant remembers it in future sessions.")
            } else {
                appendLine("1. session_summary: Return empty string \"\".")
            }
            if (extractMemories) {
                appendLine("2. memories: Extract up to 4 NEW lasting, genuinely useful facts about the user revealed in this conversation:")
                appendLine("   - User's personality/nature/vibe, communication style, likes/dislikes, habits, routines, goals, projects, important people, or promises.")
                appendLine("   - Do NOT save temporary chatter (like 'user said hello' or 'asked the time'), passwords, OTPs, or facts already in EXISTING MEMORIES below.")
                appendLine("   - Keep each fact concise (under 140 chars), written in clear third-person or factual form (e.g. 'User prefers late-night coding and direct Hinglish replies').")
                appendLine("   - If no new lasting facts were revealed, return an empty array [].")
            } else {
                appendLine("2. memories: Return an empty array [].")
            }
            appendLine()
            appendLine("EXISTING MEMORIES (do NOT duplicate):")
            appendLine(existingMemoryLines)
            appendLine()
            appendLine("CONVERSATION TRANSCRIPT:")
            appendLine(conversationText)
        }

        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", instruction) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.2)
                put("responseMimeType", "application/json")
            })
        }.toString()

        for (modelId in EXTRACTOR_MODELS) {
            val result = runCatching {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$cleanKey"
                val request = Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()

                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use null
                    parseResponse(body)
                }
            }.getOrNull()

            if (result != null) return@withContext result
        }
        null
    }

    private fun parseResponse(rawBody: String): SessionInsightResult? {
        val root = runCatching { json.parseToJsonElement(rawBody).jsonObject }.getOrNull() ?: return null
        val text = root["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
            ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
            ?.joinToString("\n")
            ?.trim()
            .orEmpty()
        if (text.isBlank()) return null

        val cleanedJson = text
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
            .let { raw ->
                val start = raw.indexOf('{')
                val end = raw.lastIndexOf('}')
                if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
            }

        val obj = runCatching { json.parseToJsonElement(cleanedJson).jsonObject }.getOrNull() ?: return null
        val summary = obj["session_summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(360)
        val memList = obj["memories"]?.jsonArray?.mapNotNull { elem ->
            val mObj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
            val fact = mObj["fact"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(180)
            if (fact.length < 6) return@mapNotNull null
            val rawCat = mObj["category"]?.jsonPrimitive?.contentOrNull?.trim()
            val normCat = MemoryCategories.normalize(rawCat)
            ExtractedMemoryFact(fact = fact, category = normCat)
        }?.take(4).orEmpty()

        return SessionInsightResult(sessionSummary = summary, memories = memList)
    }

    companion object {
        private val EXTRACTOR_MODELS = listOf(
            "gemini-2.5-flash-lite",
            "gemini-2.5-flash"
        )
    }
}
