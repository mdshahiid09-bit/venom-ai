package com.venomai.free.elevenlabs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

sealed interface QuotaFetchResult {
    data class Available(val quota: ElevenLabsQuotaInfo) : QuotaFetchResult
    data class Unavailable(val reason: String) : QuotaFetchResult
    data class Failed(val error: ElevenLabsError) : QuotaFetchResult
}

/**
 * Dedicated ElevenLabs network client.
 *
 * Security invariants:
 * - Separate OkHttpClients with ZERO logging or crash-reporting interceptors.
 * - API key is sent ONLY in the `xi-api-key` HTTP header (REST and WebSocket handshake).
 * - Never placed in URLs, JSON bodies, logs, exceptions, or analytics.
 * - `previewHttpClient` is strictly unauthenticated and NEVER sends `xi-api-key`.
 */
class ElevenLabsApiClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val apiClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val wsClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val previewClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun fetchMyVoices(apiKey: String): Result<List<ElevenLabsVoiceItem>> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return@withContext Result.failure(
                ElevenLabsApiException(
                    ElevenLabsError(ElevenLabsErrorKind.INVALID_KEY, 401, "Enter your ElevenLabs API key first.")
                )
            )
        }
        val req = Request.Builder()
            .url(ElevenLabsUrlBuilder.buildRestVoicesUrl())
            .header(HEADER_API_KEY, key)
            .get()
            .build()
        try {
            apiClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        ElevenLabsApiException(
                            ElevenLabsErrorMapper.fromHttpResponse(resp.code, body, key)
                        )
                    )
                }
                val root = json.parseToJsonElement(body).jsonObject
                val items = root["voices"]?.jsonArray?.mapNotNull { el ->
                    val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                    val id = obj["voice_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
                    val category = obj["category"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val previewUrl = obj["preview_url"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?.takeIf { it.startsWith("https://") }
                    val labelsSummary = runCatching {
                        obj["labels"]?.jsonObject?.entries
                            ?.mapNotNull { (k, v) ->
                                val lv = v.jsonPrimitive.contentOrNull?.trim().orEmpty()
                                if (lv.isNotEmpty()) "$k: $lv" else null
                            }
                            ?.take(3)
                            ?.joinToString(" · ")
                            .orEmpty()
                    }.getOrDefault("")
                    ElevenLabsVoiceItem(
                        voiceId = id,
                        name = name,
                        category = category,
                        previewUrl = previewUrl,
                        labelsSummary = labelsSummary
                    )
                }.orEmpty()
                Result.success(items)
            }
        } catch (t: Throwable) {
            Result.failure(ElevenLabsApiException(ElevenLabsErrorMapper.fromThrowable(t, key)))
        }
    }

    suspend fun lookupVoiceById(apiKey: String, voiceId: String): Result<ElevenLabsVoiceItem> =
        withContext(Dispatchers.IO) {
            val key = apiKey.trim()
            val cleanVoice = voiceId.trim()
            if (key.isEmpty()) {
                return@withContext Result.failure(
                    ElevenLabsApiException(
                        ElevenLabsError(ElevenLabsErrorKind.INVALID_KEY, 401, "Enter your ElevenLabs API key first.")
                    )
                )
            }
            if (!ElevenLabsUrlBuilder.isValidVoiceIdFormat(cleanVoice)) {
                return@withContext Result.failure(
                    ElevenLabsApiException(
                        ElevenLabsError(ElevenLabsErrorKind.VOICE_NOT_FOUND, null, "Invalid voice ID format.")
                    )
                )
            }
            val req = Request.Builder()
                .url(ElevenLabsUrlBuilder.buildRestVoiceLookupUrl(cleanVoice))
                .header(HEADER_API_KEY, key)
                .get()
                .build()
            try {
                apiClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            ElevenLabsApiException(
                                ElevenLabsErrorMapper.fromHttpResponse(
                                    httpCode = resp.code,
                                    responseBody = body,
                                    secretKey = key,
                                    isVoiceLookupEndpoint = true
                                )
                            )
                        )
                    }
                    val obj = json.parseToJsonElement(body).jsonObject
                    val id = obj["voice_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { cleanVoice }
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { cleanVoice }
                    val category = obj["category"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val previewUrl = obj["preview_url"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?.takeIf { it.startsWith("https://") }
                    Result.success(
                        ElevenLabsVoiceItem(
                            voiceId = id,
                            name = name,
                            category = category,
                            previewUrl = previewUrl
                        )
                    )
                }
            } catch (t: Throwable) {
                Result.failure(ElevenLabsApiException(ElevenLabsErrorMapper.fromThrowable(t, key)))
            }
        }

    suspend fun fetchSubscriptionQuota(apiKey: String): QuotaFetchResult = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return@withContext QuotaFetchResult.Unavailable("Quota unavailable")
        }
        val req = Request.Builder()
            .url(ElevenLabsUrlBuilder.buildRestSubscriptionUrl())
            .header(HEADER_API_KEY, key)
            .get()
            .build()
        try {
            apiClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val mapped = ElevenLabsErrorMapper.fromHttpResponse(resp.code, body, key)
                    // Missing user_read permission must show "Quota unavailable" and NOT mark key invalid.
                    return@withContext if (ElevenLabsErrorMapper.isQuotaPermissionMissing(mapped)) {
                        QuotaFetchResult.Unavailable("Quota unavailable")
                    } else {
                        QuotaFetchResult.Failed(mapped)
                    }
                }
                val obj = json.parseToJsonElement(body).jsonObject
                val count = obj["character_count"]?.jsonPrimitive?.longOrNull ?: 0L
                val limit = obj["character_limit"]?.jsonPrimitive?.longOrNull ?: 0L
                val tier = obj["tier"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val nextReset = obj["next_character_count_reset_unix"]?.jsonPrimitive?.longOrNull
                QuotaFetchResult.Available(
                    ElevenLabsQuotaInfo(
                        characterCount = count,
                        characterLimit = limit,
                        tier = tier,
                        nextResetUnix = nextReset
                    )
                )
            }
        } catch (t: Throwable) {
            QuotaFetchResult.Failed(ElevenLabsErrorMapper.fromThrowable(t, key))
        }
    }

    /**
     * Synthesizes a short PCM 24kHz test clip using ONLY whitelisted models and pcm_24000.
     * Proves the user's plan can actually synthesize with the selected voice + model.
     */
    suspend fun synthesizeTestPcm24k(
        apiKey: String,
        voiceId: String,
        modelId: String,
        settings: ElevenLabsVoiceSettings,
        text: String = "Voice test complete."
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        val safeModel = runCatching { ElevenLabsModelWhitelist.requireAllowed(modelId) }
            .getOrElse { return@withContext Result.failure(it) }
        val url = runCatching { ElevenLabsUrlBuilder.buildRestTtsTestUrl(voiceId) }
            .getOrElse { return@withContext Result.failure(it) }
        val safeSettings = settings.sanitized()
        val payload = buildJsonObject {
            put("text", text.trim().ifBlank { "Voice test complete." })
            put("model_id", safeModel)
            put("voice_settings", buildJsonObject {
                put("stability", safeSettings.stability)
                put("similarity_boost", safeSettings.similarityBoost)
                put("speed", safeSettings.speed)
                put("style", safeSettings.style)
                put("use_speaker_boost", safeSettings.useSpeakerBoost)
            })
        }.toString()

        val req = Request.Builder()
            .url(url)
            .header(HEADER_API_KEY, key)
            .header("Accept", "application/octet-stream")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        try {
            apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    return@withContext Result.failure(
                        ElevenLabsApiException(
                            ElevenLabsErrorMapper.fromHttpResponse(
                                httpCode = resp.code,
                                responseBody = body,
                                secretKey = key,
                                isVoiceLookupEndpoint = true
                            )
                        )
                    )
                }
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (bytes.size < 2) {
                    return@withContext Result.failure(
                        ElevenLabsApiException(
                            ElevenLabsError(
                                kind = ElevenLabsErrorKind.UNKNOWN,
                                httpCode = resp.code,
                                userMessage = "ElevenLabs returned empty audio during test synthesis."
                            )
                        )
                    )
                }
                Result.success(bytes)
            }
        } catch (t: Throwable) {
            Result.failure(ElevenLabsApiException(ElevenLabsErrorMapper.fromThrowable(t, key)))
        }
    }

    /**
     * Downloads a voice `preview_url` strictly WITHOUT sending `xi-api-key`.
     */
    suspend fun downloadPreviewAudio(previewUrl: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        val cleanUrl = previewUrl.trim()
        if (!cleanUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("Preview URL must use HTTPS."))
        }
        val req = Request.Builder()
            .url(cleanUrl)
            .get()
            .build()
        try {
            previewClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Preview audio download failed (HTTP ${resp.code}).")
                    )
                }
                val body = resp.body ?: return@withContext Result.failure(IllegalStateException("Empty preview response."))
                val stream = body.byteStream()
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_PREVIEW_BYTES) {
                        return@withContext Result.failure(IllegalStateException("Preview audio exceeds 4 MB limit."))
                    }
                    out.write(buf, 0, read)
                }
                Result.success(out.toByteArray())
            }
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(ElevenLabsKeyMasker.redactSecrets(t.message ?: "Preview download error.")))
        }
    }

    /**
     * Opens a stream-input WebSocket with `xi-api-key` ONLY in the HTTP handshake header.
     */
    fun newStreamWebSocket(
        voiceId: String,
        modelId: String,
        apiKey: String,
        listener: WebSocketListener
    ): WebSocket {
        val url = ElevenLabsUrlBuilder.buildStreamInputUrl(voiceId, modelId)
        val req = Request.Builder()
            .url(url)
            .header(HEADER_API_KEY, apiKey.trim())
            .build()
        return wsClient.newWebSocket(req, listener)
    }

    companion object {
        const val HEADER_API_KEY = "xi-api-key"
        private const val MAX_PREVIEW_BYTES = 4 * 1024 * 1024
    }
}

class ElevenLabsApiException(val error: ElevenLabsError) : RuntimeException(error.userMessage)
