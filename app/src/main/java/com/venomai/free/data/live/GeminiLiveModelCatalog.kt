package com.venomai.free.data.live

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Dynamic Gemini Live (bidiGenerateContent) model catalog with stable GA fallbacks.
 * Provider-fetched models always take priority over the static stable fallback chain,
 * and custom user overrides continue to work untouched.
 */
object GeminiLiveModelCatalog {

    const val DEFAULT_STABLE_FALLBACK_MODEL = "gemini-live-1"
    val STATIC_STABLE_FALLBACK_CHAIN = listOf(
        "gemini-live-1",
        "gemini-live-duplex-1"
    )

    private const val CACHE_TTL_MS = 10 * 60 * 1000L
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedDynamicModels: List<String> = emptyList()

    @Volatile
    private var cachedAtMs: Long = 0L

    fun cachedModels(): List<String> = cachedDynamicModels

    fun effectiveFallbackChain(dynamicLiveModels: List<String> = cachedDynamicModels): List<String> {
        val dynamicClean = dynamicLiveModels
            .map { it.removePrefix("models/").trim() }
            .filter { it.isNotBlank() }
        return (dynamicClean + STATIC_STABLE_FALLBACK_CHAIN).distinct()
    }

    fun preferredFallback(
        currentModelId: String,
        dynamicLiveModels: List<String> = cachedDynamicModels
    ): String {
        val cleanCurrent = currentModelId.removePrefix("models/").trim()
        val chain = effectiveFallbackChain(dynamicLiveModels)
        return chain.firstOrNull { !it.equals(cleanCurrent, ignoreCase = true) }
            ?: DEFAULT_STABLE_FALLBACK_MODEL
    }

    suspend fun fetchAvailableLiveModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext emptyList()
        val now = System.currentTimeMillis()
        if (cachedDynamicModels.isNotEmpty() && (now - cachedAtMs) < CACHE_TTL_MS) {
            return@withContext cachedDynamicModels
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=$cleanKey"
        runCatching {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val ranked = parseAndRankBidiModels(resp.body?.string().orEmpty())
                if (ranked.isNotEmpty()) {
                    cachedDynamicModels = ranked
                    cachedAtMs = now
                }
                ranked
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseAndRankBidiModels(jsonBody: String): List<String> {
        val models = runCatching {
            json.parseToJsonElement(jsonBody).jsonObject["models"]?.jsonArray
        }.getOrNull() ?: return emptyList()

        val bidiModels = models.mapNotNull { elem ->
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
            val rawName = obj["name"]?.jsonPrimitive?.content?.removePrefix("models/")?.trim().orEmpty()
            if (rawName.isBlank()) return@mapNotNull null
            val methods = obj["supportedGenerationMethods"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonPrimitive.content.trim().lowercase() }.getOrNull() }
                .orEmpty()
            if (methods.any { it.contains("bidigeneratecontent") }) rawName else null
        }.distinct()

        return bidiModels.sortedBy { id ->
            val lower = id.lowercase()
            when {
                lower == "gemini-live-1" -> 0
                lower == "gemini-live-duplex-1" -> 1
                lower.startsWith("gemini-live-") -> 2
                lower == "gemini-4-live" -> 3
                lower == "gemini-3.8-live" -> 4
                !lower.contains("preview") && !lower.contains("exp") -> 5
                else -> 10
            }
        }
    }
}
