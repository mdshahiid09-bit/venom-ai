package com.venomai.free.data.live

import android.util.Base64
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VenomSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class GeminiLiveClient(
    private val listener: Listener
) {
    interface Listener {
        fun onSetupComplete(handshakeLatencyMs: Long)
        fun onAudioChunkReceived(pcmBytes: ByteArray)
        fun onInputTranscription(text: String)
        fun onOutputTranscription(text: String)
        fun onModelTextPart(text: String)
        fun onInterrupted()
        fun onTurnComplete()
        fun onDisconnected(code: Int, reason: String)
        fun onError(message: String)
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private val isSetupCompleted = AtomicBoolean(false)
    private val isExplicitClose = AtomicBoolean(false)
    private var connectStartMs: Long = 0L

    fun connect(settings: VenomSettings) {
        disconnect()
        val apiKey = settings.apiKey.trim()
        if (apiKey.isEmpty()) {
            listener.onError("Gemini API key is missing. Add your key in Settings.")
            return
        }

        isExplicitClose.set(false)
        isSetupCompleted.set(false)
        connectStartMs = System.currentTimeMillis()

        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"

        val request = Request.Builder()
            .url(wsUrl)
            .build()

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(buildSetupPayload(settings))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerJson(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleServerJson(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isSetupCompleted.set(false)
                if (!isExplicitClose.get()) {
                    listener.onDisconnected(code, mapCloseReason(code, reason))
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isSetupCompleted.set(false)
                if (!isExplicitClose.get()) {
                    val httpCode = response?.code
                    val msg = when {
                        httpCode == 401 || httpCode == 403 ->
                            "Authentication failed ($httpCode). Verify your Gemini API key."
                        httpCode == 429 ->
                            "Rate limit or quota exceeded (429). Wait a moment and retry."
                        else ->
                            t.localizedMessage ?: "Unable to connect to Gemini Live API."
                    }
                    listener.onError(msg)
                }
            }
        })
    }

    private fun buildSetupPayload(settings: VenomSettings): String {
        val modelMeta = VenomPresets.modelById(settings.modelId)
        val modelPath = if (settings.modelId.startsWith("models/")) {
            settings.modelId
        } else {
            "models/${settings.modelId}"
        }

        val startSensitivity = if (settings.highSpeechSensitivity) {
            "START_SENSITIVITY_HIGH"
        } else {
            "START_SENSITIVITY_LOW"
        }

        val payload = buildJsonObject {
            put("setup", buildJsonObject {
                put("model", modelPath)
                put("generationConfig", buildJsonObject {
                    put("responseModalities", buildJsonArray {
                        add(JsonPrimitive("AUDIO"))
                    })
                    put("speechConfig", buildJsonObject {
                        put("voiceConfig", buildJsonObject {
                            put("prebuiltVoiceConfig", buildJsonObject {
                                put("voiceName", settings.voiceName)
                            })
                        })
                        if (modelMeta.supportsLanguageCode && settings.languageCode.isNotBlank()) {
                            put("languageCode", settings.languageCode)
                        }
                    })
                    if (modelMeta.supportsThinkingLevel) {
                        put("thinkingConfig", buildJsonObject {
                            put("thinkingLevel", "MINIMAL")
                        })
                    }
                })
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", settings.systemInstruction.trim().ifEmpty {
                                VenomSettings.DEFAULT_SYSTEM_INSTRUCTION
                            })
                        })
                    })
                })
                put("inputAudioTranscription", buildJsonObject {})
                put("outputAudioTranscription", buildJsonObject {})
                put("realtimeInputConfig", buildJsonObject {
                    put("automaticActivityDetection", buildJsonObject {
                        put("disabled", false)
                        put("startOfSpeechSensitivity", startSensitivity)
                        put("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH")
                        put("prefixPaddingMs", 40)
                        put("silenceDurationMs", settings.vadSilenceMs.coerceIn(150, 1200))
                    })
                    put(
                        "activityHandling",
                        if (settings.bargeInEnabled) "START_OF_ACTIVITY_INTERRUPTS" else "NO_INTERRUPTION"
                    )
                })
            })
        }
        return payload.toString()
    }

    fun sendAudioChunk(pcm16kBytes: ByteArray): Boolean {
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get()) return false

        val b64 = Base64.encodeToString(pcm16kBytes, Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("audio", buildJsonObject {
                    put("data", b64)
                    put("mimeType", "audio/pcm;rate=16000")
                })
            })
        }
        return ws.send(payload.toString())
    }

    fun sendTextMessage(text: String): Boolean {
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get()) return false

        val payload = buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("text", text)
            })
        }
        return ws.send(payload.toString())
    }

    private fun handleServerJson(raw: String) {
        try {
            val root = json.parseToJsonElement(raw).jsonObject

            if (root.containsKey("setupComplete")) {
                if (isSetupCompleted.compareAndSet(false, true)) {
                    val latency = (System.currentTimeMillis() - connectStartMs).coerceAtLeast(1L)
                    listener.onSetupComplete(latency)
                }
                return
            }

            val serverContent = root["serverContent"]?.jsonObject ?: return

            if (serverContent["interrupted"]?.jsonPrimitive?.booleanOrNull == true) {
                listener.onInterrupted()
            }

            serverContent["inputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.let { txt ->
                if (txt.isNotEmpty()) listener.onInputTranscription(txt)
            }

            serverContent["outputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.let { txt ->
                if (txt.isNotEmpty()) listener.onOutputTranscription(txt)
            }

            val modelTurn = serverContent["modelTurn"]?.jsonObject
            val parts: JsonArray? = modelTurn?.get("parts")?.jsonArray
            parts?.forEach { element ->
                val partObj: JsonObject = element.jsonObject
                partObj["inlineData"]?.jsonObject?.let { inlineData ->
                    val dataB64 = inlineData["data"]?.jsonPrimitive?.contentOrNull
                    if (!dataB64.isNullOrEmpty()) {
                        listener.onAudioChunkReceived(Base64.decode(dataB64, Base64.DEFAULT))
                    }
                }
                partObj["text"]?.jsonPrimitive?.contentOrNull?.let { txt ->
                    if (txt.isNotBlank()) listener.onModelTextPart(txt)
                }
            }

            if (serverContent["turnComplete"]?.jsonPrimitive?.booleanOrNull == true) {
                listener.onTurnComplete()
            }
        } catch (_: Exception) {
            // Ignore keepalive frames
        }
    }

    private fun mapCloseReason(code: Int, reason: String): String {
        return when {
            reason.contains("API key", ignoreCase = true) || code == 1008 ->
                "Session rejected by Gemini API. Check your API key or try another Live model ($reason)."
            reason.isNotBlank() -> reason
            code == 1000 -> "Live session ended."
            else -> "Connection closed (code $code)."
        }
    }

    fun disconnect() {
        isExplicitClose.set(true)
        isSetupCompleted.set(false)
        try {
            webSocket?.close(1000, "Client closed")
        } catch (_: Exception) {
            // Ignore
        }
        webSocket = null
    }
}
