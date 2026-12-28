package com.venomai.free.elevenlabs

import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure-JVM WebSocket frame payload builders for ElevenLabs stream-input.
 * Never places the API key in any JSON frame body.
 */
object ElevenLabsWsPayloadBuilder {
    fun buildInitMessage(settings: ElevenLabsVoiceSettings): String {
        val safe = settings.sanitized()
        return buildJsonObject {
            put("text", " ")
            put("voice_settings", buildJsonObject {
                put("stability", safe.stability)
                put("similarity_boost", safe.similarityBoost)
                put("style", safe.style)
                put("use_speaker_boost", safe.useSpeakerBoost)
                put("speed", safe.speed)
            })
        }.toString()
    }

    fun buildTextMessage(textEndingWithSpace: String, flush: Boolean): String =
        buildJsonObject {
            put("text", textEndingWithSpace)
            if (flush) put("flush", true)
        }.toString()

    fun buildKeepAliveMessage(): String = """{"text":" "}"""

    fun buildEndOfStreamMessage(): String = """{"text":""}"""
}

/**
 * Single-turn ElevenLabs stream-input WebSocket session.
 *
 * Guarantees:
 * - Opened lazily on the turn's first transcription chunk; text is queued until `onOpen`.
 * - First message is `{"text":" ","voice_settings":{...}}` (key strictly in handshake header).
 * - Sends `{"text":" "}` keepalive every 15 s during tool-call pauses without sending `""`.
 * - Sends `{"text":""}` at most once per turn.
 * - Closes gracefully on `isFinal=true`; uses `cancel()` immediately on flush/barge-in.
 * - At most ONE retry, ONLY when zero audio was received in this turn (no replay of spoken text).
 * - Every callback carries `epoch` so late callbacks from old sockets are dropped cleanly.
 */
class ElevenLabsTurnWebSocket(
    private val apiClient: ElevenLabsApiClient,
    private val epoch: Long,
    private val apiKey: String,
    private val voiceId: String,
    private val modelId: String,
    private val voiceSettings: ElevenLabsVoiceSettings,
    private val callbacks: Callbacks,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val keepAliveIntervalMs: Long = KEEP_ALIVE_INTERVAL_MS
) {
    interface Callbacks {
        fun onAudioChunk(epoch: Long, pcmBytes: ByteArray)
        fun onFinal(epoch: Long)
        fun onError(epoch: Long, error: ElevenLabsError, receivedAnyAudio: Boolean)
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val cancelled = AtomicBoolean(false)
    private val closedOrFinal = AtomicBoolean(false)
    private val endOfStreamSent = AtomicBoolean(false)
    private val receivedAnyAudio = AtomicBoolean(false)
    private val retriedOnce = AtomicBoolean(false)

    private var activeSocket: WebSocket? = null
    private var isOpen = false
    private var keepAliveJob: Job? = null
    private val pendingOutbound = ArrayDeque<String>()
    // Tracks queued-but-not-yet-spoken text for single retry ONLY if zero audio received.
    private val sentBeforeAudioMessages = mutableListOf<String>()

    fun sendChunk(textEndingWithSpace: String, flush: Boolean = false) {
        if (cancelled.get() || closedOrFinal.get() || endOfStreamSent.get()) return
        if (textEndingWithSpace.isEmpty()) return
        val frame = ElevenLabsWsPayloadBuilder.buildTextMessage(textEndingWithSpace, flush)
        enqueueOrSend(frame, trackForPreAudioRetry = true)
    }

    fun sendEndOfStreamOnce() {
        if (cancelled.get() || closedOrFinal.get()) return
        if (!endOfStreamSent.compareAndSet(false, true)) return
        stopKeepAlive()
        enqueueOrSend(ElevenLabsWsPayloadBuilder.buildEndOfStreamMessage(), trackForPreAudioRetry = true)
    }

    fun hasReceivedAnyAudio(): Boolean = receivedAnyAudio.get()

    fun isFinished(): Boolean = cancelled.get() || closedOrFinal.get()

    /**
     * Immediate abort on barge-in / flush / stop / logout (`cancel()`, NOT graceful `close()`).
     */
    fun cancel() {
        if (!cancelled.compareAndSet(false, true)) return
        closedOrFinal.set(true)
        stopKeepAlive()
        val socketToCancel: WebSocket?
        synchronized(lock) {
            pendingOutbound.clear()
            sentBeforeAudioMessages.clear()
            isOpen = false
            socketToCancel = activeSocket
            activeSocket = null
        }
        runCatching { socketToCancel?.cancel() }
    }

    private fun enqueueOrSend(frame: String, trackForPreAudioRetry: Boolean) {
        var shouldOpen = false
        val socketToUse: WebSocket?
        synchronized(lock) {
            if (cancelled.get() || closedOrFinal.get()) return
            if (trackForPreAudioRetry && !receivedAnyAudio.get()) {
                sentBeforeAudioMessages.add(frame)
            }
            if (activeSocket == null) {
                pendingOutbound.addLast(frame)
                shouldOpen = true
                socketToUse = null
            } else if (!isOpen) {
                pendingOutbound.addLast(frame)
                socketToUse = null
            } else {
                socketToUse = activeSocket
            }
        }
        if (shouldOpen) {
            openSocket()
        } else {
            socketToUse?.send(frame)
        }
    }

    private fun openSocket() {
        if (cancelled.get() || closedOrFinal.get()) return
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (cancelled.get() || !isCurrentSocket(webSocket)) {
                    runCatching { webSocket.cancel() }
                    return
                }
                val toFlush: List<String>
                synchronized(lock) {
                    if (cancelled.get() || activeSocket !== webSocket) {
                        runCatching { webSocket.cancel() }
                        return
                    }
                    isOpen = true
                    toFlush = buildList {
                        add(ElevenLabsWsPayloadBuilder.buildInitMessage(voiceSettings))
                        while (pendingOutbound.isNotEmpty()) {
                            add(pendingOutbound.removeFirst())
                        }
                    }
                }
                toFlush.forEach { msg ->
                    if (!cancelled.get()) {
                        webSocket.send(msg)
                    }
                }
                if (!endOfStreamSent.get()) {
                    startKeepAlive(webSocket)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (cancelled.get() || closedOrFinal.get() || !isCurrentSocket(webSocket)) return
                handleServerTextFrame(webSocket, text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                // ElevenLabs stream-input returns JSON text frames with base64 audio.
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                if (!isCurrentSocket(webSocket)) return
                runCatching { webSocket.close(1000, null) }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (cancelled.get() || closedOrFinal.get() || !isCurrentSocket(webSocket)) return
                stopKeepAlive()
                if (code == 1000 && endOfStreamSent.get()) {
                    if (closedOrFinal.compareAndSet(false, true)) {
                        callbacks.onFinal(epoch)
                    }
                } else {
                    val safeReason = ElevenLabsKeyMasker.redactSecrets(reason, apiKey)
                    val err = ElevenLabsError(
                        kind = ElevenLabsErrorKind.NETWORK,
                        httpCode = code,
                        userMessage = if (safeReason.isNotBlank()) "ElevenLabs stream closed ($code): $safeReason"
                        else "ElevenLabs stream closed unexpectedly (code $code).",
                        technicalDetail = "ws_closed=$code $safeReason"
                    )
                    handleFailureOrRetry(err, retryable = code != 1008)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (cancelled.get() || closedOrFinal.get() || !isCurrentSocket(webSocket)) return
                stopKeepAlive()
                val err = if (response != null && response.code >= 400) {
                    val body = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                    ElevenLabsErrorMapper.fromHttpResponse(
                        httpCode = response.code,
                        responseBody = body,
                        secretKey = apiKey,
                        isVoiceLookupEndpoint = true
                    )
                } else {
                    ElevenLabsErrorMapper.fromThrowable(t, apiKey)
                }
                val retryable = err.kind == ElevenLabsErrorKind.NETWORK || err.kind == ElevenLabsErrorKind.RATE_LIMIT
                handleFailureOrRetry(err, retryable = retryable)
            }
        }

        val socket = runCatching {
            apiClient.newStreamWebSocket(
                voiceId = voiceId,
                modelId = modelId,
                apiKey = apiKey,
                listener = listener
            )
        }.getOrElse { t ->
            handleFailureOrRetry(ElevenLabsErrorMapper.fromThrowable(t, apiKey), retryable = false)
            return
        }

        synchronized(lock) {
            if (cancelled.get() || closedOrFinal.get()) {
                runCatching { socket.cancel() }
                return
            }
            activeSocket = socket
        }
    }

    private fun handleServerTextFrame(webSocket: WebSocket, raw: String) {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return

        val errStr = obj["error"]?.jsonPrimitive?.contentOrNull
        if (!errStr.isNullOrBlank()) {
            val codeStr = obj["code"]?.jsonPrimitive?.contentOrNull
            val msgStr = obj["message"]?.jsonPrimitive?.contentOrNull ?: errStr
            val mapped = ElevenLabsErrorMapper.fromWebSocketErrorFrame(codeStr, msgStr, apiKey)
            stopKeepAlive()
            runCatching { webSocket.close(1000, "error") }
            val retryable = mapped.kind == ElevenLabsErrorKind.RATE_LIMIT || mapped.kind == ElevenLabsErrorKind.NETWORK
            handleFailureOrRetry(mapped, retryable = retryable)
            return
        }

        val audioB64 = obj["audio"]?.jsonPrimitive?.contentOrNull
        if (!audioB64.isNullOrEmpty()) {
            val pcm = runCatching { Base64.decode(audioB64, Base64.DEFAULT) }.getOrNull()
            if (pcm != null && pcm.isNotEmpty()) {
                if (receivedAnyAudio.compareAndSet(false, true)) {
                    synchronized(lock) { sentBeforeAudioMessages.clear() }
                }
                callbacks.onAudioChunk(epoch, pcm)
            }
        }

        if (obj["isFinal"]?.jsonPrimitive?.booleanOrNull == true) {
            stopKeepAlive()
            if (closedOrFinal.compareAndSet(false, true)) {
                synchronized(lock) {
                    activeSocket = null
                    isOpen = false
                }
                runCatching { webSocket.close(1000, "isFinal") }
                callbacks.onFinal(epoch)
            }
        }
    }

    private fun handleFailureOrRetry(error: ElevenLabsError, retryable: Boolean) {
        if (cancelled.get() || closedOrFinal.get()) return
        // At most one retry, and ONLY if no audio was received in this turn.
        if (retryable && !receivedAnyAudio.get() && retriedOnce.compareAndSet(false, true)) {
            val oldSocket: WebSocket?
            synchronized(lock) {
                if (cancelled.get() || closedOrFinal.get()) return
                oldSocket = activeSocket
                activeSocket = null
                isOpen = false
                pendingOutbound.clear()
                sentBeforeAudioMessages.forEach { pendingOutbound.addLast(it) }
            }
            runCatching { oldSocket?.cancel() }
            scope.launch {
                delay(250L)
                if (!cancelled.get() && !closedOrFinal.get()) {
                    openSocket()
                }
            }
            return
        }
        if (closedOrFinal.compareAndSet(false, true)) {
            stopKeepAlive()
            val oldSocket: WebSocket?
            synchronized(lock) {
                oldSocket = activeSocket
                activeSocket = null
                isOpen = false
                pendingOutbound.clear()
                sentBeforeAudioMessages.clear()
            }
            runCatching { oldSocket?.cancel() }
            callbacks.onError(epoch, error, receivedAnyAudio.get())
        }
    }

    private fun isCurrentSocket(webSocket: WebSocket): Boolean = synchronized(lock) {
        activeSocket === webSocket
    }

    private fun startKeepAlive(socket: WebSocket) {
        stopKeepAlive()
        keepAliveJob = scope.launch {
            while (isActive && !cancelled.get() && !closedOrFinal.get() && !endOfStreamSent.get()) {
                delay(keepAliveIntervalMs)
                if (cancelled.get() || closedOrFinal.get() || endOfStreamSent.get()) break
                if (!isCurrentSocket(socket)) break
                socket.send(ElevenLabsWsPayloadBuilder.buildKeepAliveMessage())
            }
        }
    }

    private fun stopKeepAlive() {
        keepAliveJob?.cancel()
        keepAliveJob = null
    }

    companion object {
        const val KEEP_ALIVE_INTERVAL_MS = 15_000L
    }
}
