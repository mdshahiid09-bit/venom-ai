package com.venomai.free.data.wakeword

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.R
import com.venomai.free.VenomApplication
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.assistant.VenomAssistantBridge
import com.venomai.free.data.chat.GeminiChatClient
import com.venomai.free.data.storage.SecurePreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonArray
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class WakeWordServiceSnapshot(
    val isServiceRunning: Boolean = false,
    val listeningStatus: WakeWordListeningStatus = WakeWordListeningStatus.OFF,
    val lastDetectedPhrase: String = "",
    val lastWakeAtMs: Long = 0L,
    val lastError: String = ""
)

object WakeWordServiceBus {
    private val _state = MutableStateFlow(WakeWordServiceSnapshot())
    val state: StateFlow<WakeWordServiceSnapshot> = _state.asStateFlow()

    private val _stopEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val stopEvents: SharedFlow<Unit> = _stopEvents.asSharedFlow()

    fun update(transform: (WakeWordServiceSnapshot) -> WakeWordServiceSnapshot) {
        _state.update(transform)
    }

    fun notifyStopRequested() {
        _stopEvents.tryEmit(Unit)
    }
}

/**
 * Dedicated START_STICKY Microphone Foreground Service that hosts VoskWakeWordEngine
 * independently of MainActivity / VenomViewModel lifecycle.
 */
class WakeWordForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val geminiChatClient = GeminiChatClient()
    private val sessionInProgress = AtomicBoolean(false)

    private var wakeWordEngine: VoskWakeWordEngine? = null
    private var activeSessionJob: Job? = null
    private var activeSpeechRecognizer: SpeechRecognizer? = null

    @Volatile private var serviceTts: TextToSpeech? = null
    private val ttsReadyDeferred = CompletableDeferred<Boolean>()
    @Volatile private var currentUtteranceCallback: ((Boolean) -> Unit)? = null
    @Volatile private var currentUtteranceId: String? = null

    @Volatile private var cachedModelDir: File? = null
    @Volatile private var isExplicitStop = false
    @Volatile private var isStartingModel = false
    @Volatile private var isScreenPaused = false
    @Volatile private var currentNotifText = "Hey Venom sun raha hai"

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (!sessionInProgress.get()) {
                        isScreenPaused = true
                        WakeWordDebugTracker.log("SCREEN", "Screen OFF -> pausing Vosk & releasing mic")
                        wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
                        WakeWordDebugTracker.setEngineStatus("PAUSED_SCREEN_OFF")
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    if (isScreenPaused) {
                        isScreenPaused = false
                        WakeWordDebugTracker.log("SCREEN", "User unlocked -> resuming Vosk wake word")
                        val settings = try { SecurePreferences(this@WakeWordForegroundService).loadSettings() } catch (_: Throwable) { null }
                        if (!isExplicitStop && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled && !sessionInProgress.get()) {
                            ensureEngineAndStartListening()
                        }
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        WakeWordDebugTracker.updateStage("S1", DebugStageState.ACTIVE, "Service onCreate called")
        WakeWordServiceBus.update { it.copy(isServiceRunning = true) }

        // Initialize TTS once in onCreate
        initTts()

        // Register screen off / unlock receiver to release mic when screen turns off
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (err: Throwable) {
            WakeWordDebugTracker.log("S1", "Screen receiver register failed: ${err.message}", isError = true)
        }
    }

    private fun initTts() {
        mainHandler.post {
            try {
                var ref: TextToSpeech? = null
                ref = TextToSpeech(this@WakeWordForegroundService) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        val engine = ref
                        if (engine != null) {
                            val langRes = engine.setLanguage(Locale("hi", "IN"))
                            if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                                engine.language = Locale.getDefault()
                            }
                            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {}
                                override fun onDone(utteranceId: String?) {
                                    if (utteranceId == currentUtteranceId) {
                                        currentUtteranceCallback?.invoke(true)
                                        currentUtteranceCallback = null
                                    }
                                }

                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    if (utteranceId == currentUtteranceId) {
                                        currentUtteranceCallback?.invoke(false)
                                        currentUtteranceCallback = null
                                    }
                                }

                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    WakeWordDebugTracker.log("S9", "TTS utterance errorCode=$errorCode", isError = true)
                                    if (utteranceId == currentUtteranceId) {
                                        currentUtteranceCallback?.invoke(false)
                                        currentUtteranceCallback = null
                                    }
                                }
                            })
                            WakeWordDebugTracker.log("S9", "TTS initialized (hi-IN)")
                            if (!ttsReadyDeferred.isCompleted) ttsReadyDeferred.complete(true)
                        } else {
                            if (!ttsReadyDeferred.isCompleted) ttsReadyDeferred.complete(false)
                        }
                    } else {
                        WakeWordDebugTracker.updateStage("S9", DebugStageState.FAIL, "TTS init failed status=$status")
                        if (!ttsReadyDeferred.isCompleted) ttsReadyDeferred.complete(false)
                    }
                }
                serviceTts = ref
            } catch (err: Throwable) {
                WakeWordDebugTracker.updateStage("S9", DebugStageState.FAIL, "TTS init threw ${err.message}")
                if (!ttsReadyDeferred.isCompleted) ttsReadyDeferred.complete(false)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_WAKE_WORD, ACTION_NOTIF_STOP -> {
                isExplicitStop = true
                cancelRestartAlarm(this)
                cancelActiveSessionResources()
                VenomOverlayController.dismiss("service_stop")
                try {
                    val prefs = SecurePreferences(this)
                    val cur = prefs.loadSettings()
                    if (cur.wakeWordEnabled) {
                        prefs.saveSettings(cur.copy(wakeWordEnabled = false))
                    }
                } catch (err: Throwable) {
                    WakeWordDebugTracker.log("STOP", "Failed saving wakeWordEnabled=false: ${err.message}", isError = true)
                }
                wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.OFF)
                WakeWordDebugTracker.setEngineStatus("STOPPED")
                WakeWordServiceBus.update {
                    it.copy(isServiceRunning = false, listeningStatus = WakeWordListeningStatus.OFF)
                }
                if (intent.action == ACTION_NOTIF_STOP) {
                    WakeWordServiceBus.notifyStopRequested()
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PAUSE_FOR_LIVE -> {
                wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
                currentNotifText = "Paused during Gemini Live"
                WakeWordDebugTracker.setEngineStatus("PAUSED_FOR_LIVE")
                WakeWordServiceBus.update {
                    it.copy(listeningStatus = WakeWordListeningStatus.PAUSED_FOR_LIVE)
                }
                updateNotification(currentNotifText)
                return START_STICKY
            }

            ACTION_SUPPRESS_RETRIGGER -> {
                val durationMs = intent.getLongExtra(EXTRA_SUPPRESS_MS, WakeWordMatcher.POST_CLOSE_SUPPRESS_MS)
                wakeWordEngine?.suppressWakeFor(durationMs)
                return START_STICKY
            }

            ACTION_TEST_OVERLAY -> {
                if (!startForegroundSafely(buildNotification("Testing Overlay..."))) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!VenomOverlayController.canShowOverlay(this)) {
                    WakeWordDebugTracker.updateStage("S3", DebugStageState.FAIL, "canDrawOverlays() = false")
                    return START_STICKY
                }
                WakeWordDebugTracker.updateStage("S3", DebugStageState.OK, "canDrawOverlays() = true")
                VenomOverlayController.show(
                    context = this,
                    initialStatus = "Test Overlay OK — Bottom sheet working!",
                    animate = true,
                    onDismissed = { reason ->
                        WakeWordDebugTracker.log("S8", "Test overlay dismissed ($reason)")
                    }
                )
                return START_STICKY
            }

            ACTION_SIMULATE_WAKE -> {
                if (!startForegroundSafely(buildNotification("Simulating Hey Venom..."))) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                WakeWordDebugTracker.updateStage("S6", DebugStageState.OK, "Simulated wake trigger")
                handleServiceWakeDetected("hey venom (simulated)")
                return START_STICKY
            }
        }

        // Check permissions (S2, S3)
        val recordOk = hasRecordAudioPermission(this)
        val notifOk = hasPostNotificationsPermission(this)
        val overlayOk = VenomOverlayController.canShowOverlay(this)

        WakeWordDebugTracker.updateStage(
            "S2",
            if (recordOk) DebugStageState.OK else DebugStageState.FAIL,
            "RECORD_AUDIO=$recordOk, POST_NOTIFICATIONS=$notifOk"
        )
        WakeWordDebugTracker.updateStage(
            "S3",
            if (overlayOk) DebugStageState.OK else DebugStageState.FAIL,
            "canDrawOverlays=$overlayOk"
        )

        val settings = try {
            SecurePreferences(this).loadSettings()
        } catch (err: Throwable) {
            WakeWordDebugTracker.log("S1", "loadSettings failed: ${err.message}", isError = true)
            null
        }
        if (settings == null || !settings.wakeWordEnabled || !settings.wakeWordBackgroundEnabled) {
            isExplicitStop = true
            WakeWordDebugTracker.setEngineStatus("STOPPED")
            WakeWordServiceBus.update {
                it.copy(isServiceRunning = false, listeningStatus = WakeWordListeningStatus.OFF)
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!recordOk) {
            WakeWordServiceBus.update {
                it.copy(
                    isServiceRunning = false,
                    listeningStatus = WakeWordListeningStatus.ERROR,
                    lastError = "Microphone permission is required for 'Hey Venom'."
                )
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        isExplicitStop = false
        currentNotifText = if (VenomAssistantBridge.sessionActiveFlag.get() || sessionInProgress.get()) {
            "Venom sun raha hai..."
        } else {
            "Hey Venom sun raha hai"
        }

        val startedForeground = startForegroundSafely(buildNotification(currentNotifText))
        if (!startedForeground) {
            WakeWordServiceBus.update {
                it.copy(
                    isServiceRunning = false,
                    listeningStatus = WakeWordListeningStatus.ERROR,
                    lastError = "Android blocked foreground mic service start. Enable Battery Unrestricted."
                )
            }
            stopSelf()
            return START_NOT_STICKY
        }

        if (VenomAssistantBridge.sessionActiveFlag.get() || sessionInProgress.get()) {
            wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
            WakeWordServiceBus.update {
                it.copy(isServiceRunning = true, listeningStatus = WakeWordListeningStatus.PAUSED_FOR_LIVE)
            }
            return START_STICKY
        }

        ensureEngineAndStartListening()
        return START_STICKY
    }

    private fun startForegroundSafely(notification: Notification): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            WakeWordDebugTracker.updateStage("S1", DebugStageState.OK, "Foreground mic service started")
            true
        } catch (err: Throwable) {
            val msg = "startForeground failed: ${err.javaClass.simpleName}: ${err.message}"
            WakeWordDebugTracker.updateStage("S1", DebugStageState.FAIL, msg)
            WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
            false
        }
    }

    private fun ensureEngineAndStartListening() {
        val engine = wakeWordEngine ?: VoskWakeWordEngine(
            onWakeDetected = { phrase, _ -> handleServiceWakeDetected(phrase) },
            onStatusChanged = { status ->
                WakeWordServiceBus.update { it.copy(listeningStatus = status) }
                val text = when (status) {
                    WakeWordListeningStatus.LISTENING -> "Hey Venom sun raha hai"
                    WakeWordListeningStatus.LOADING_MODEL -> "Loading offline Vosk model..."
                    WakeWordListeningStatus.PAUSED_FOR_LIVE -> "Venom active"
                    WakeWordListeningStatus.ERROR -> "Wake word error"
                    else -> "Hey Venom sun raha hai"
                }
                if (text != currentNotifText) {
                    currentNotifText = text
                    updateNotification(text)
                }
            },
            onError = { err ->
                WakeWordServiceBus.update {
                    it.copy(listeningStatus = WakeWordListeningStatus.ERROR, lastError = err)
                }
            },
            rmsThresholdProvider = {
                val level = try { SecurePreferences(this).loadSettings().wakeSensitivityLevel } catch (_: Throwable) { 0.5f }
                WakeWordMatcher.sensitivityToRmsThreshold(level)
            }
        ).also { wakeWordEngine = it }

        if (engine.isListening()) return
        if (isStartingModel || isScreenPaused) return
        if (sessionInProgress.get() || VenomAssistantBridge.sessionActiveFlag.get()) return
        isStartingModel = true

        serviceScope.launch {
            try {
                WakeWordDebugTracker.updateStage("S4", DebugStageState.ACTIVE, "Checking/unpacking Vosk model...")
                val res = VoskModelManager.ensureModelReady(this@WakeWordForegroundService)
                val dir = res.modelDir
                cachedModelDir = dir
                if (dir == null) {
                    WakeWordDebugTracker.updateStage("S4", DebugStageState.FAIL, res.message)
                    WakeWordDebugTracker.setEngineStatus("ERROR: ${res.message}")
                    WakeWordServiceBus.update {
                        it.copy(listeningStatus = WakeWordListeningStatus.ERROR, lastError = res.message)
                    }
                    return@launch
                }
                if (!isExplicitStop && !isScreenPaused && !sessionInProgress.get() && !VenomAssistantBridge.sessionActiveFlag.get()) {
                    engine.startListening(dir, isTest = false)
                }
            } catch (err: Throwable) {
                val msg = "ensureModelReady threw ${err.javaClass.simpleName}: ${err.message}"
                WakeWordDebugTracker.updateStage("S4", DebugStageState.FAIL, msg)
                WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
            } finally {
                isStartingModel = false
            }
        }
    }

    private fun handleServiceWakeDetected(phrase: String) {
        if (isExplicitStop) return
        if (VenomAssistantBridge.sessionActiveFlag.get() || VenomOverlayController.isShowing()) return
        if (!sessionInProgress.compareAndSet(false, true)) return

        val settings = try {
            SecurePreferences(this).loadSettings()
        } catch (err: Throwable) {
            WakeWordDebugTracker.log("S11", "loadSettings error: ${err.message}", isError = true)
            null
        }
        if (settings == null) {
            sessionInProgress.set(false)
            return
        }

        // S7: Stop wake engine synchronously FIRST so mic is fully released
        wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
        VenomAssistantBridge.sessionActiveFlag.set(true)

        val now = System.currentTimeMillis()
        WakeWordServiceBus.update {
            it.copy(
                listeningStatus = WakeWordListeningStatus.PAUSED_FOR_LIVE,
                lastDetectedPhrase = phrase,
                lastWakeAtMs = now,
                lastError = ""
            )
        }
        currentNotifText = "Venom active..."
        updateNotification(currentNotifText)

        if (!VenomOverlayController.canShowOverlay(this)) {
            WakeWordDebugTracker.updateStage("S3", DebugStageState.FAIL, "canDrawOverlays() = false")
            WakeWordServiceBus.update {
                it.copy(lastError = "Display over other apps permission required for popup.")
            }
            finishSessionAndResumeWakeWord()
            return
        }

        // S8: Show Compose bottom sheet using Service context (never Activity)
        val shown = VenomOverlayController.show(
            context = this,
            initialStatus = "Haan, boliye?",
            animate = settings.wakePopupAnimationEnabled,
            silenceTimeoutSec = settings.wakePopupSilenceTimeoutSec,
            onDismissed = { reason ->
                WakeWordDebugTracker.log("S12", "Overlay dismissed (reason=$reason)")
                cancelActiveSessionResources()
                finishSessionAndResumeWakeWord()
            }
        )

        if (!shown) {
            finishSessionAndResumeWakeWord()
            return
        }

        activeSessionJob?.cancel()
        activeSessionJob = serviceScope.launch {
            try {
                if (settings.wakeActivationSoundEnabled) {
                    playActivationBeep()
                }

                // S9: Speak "Haan, boliye?" FIRST before opening assistant mic
                VenomOverlayController.updateStage(
                    stage = OverlayStage.SPEAKING_GREETING,
                    statusText = "Haan, boliye?",
                    transcriptText = "",
                    replyText = ""
                )
                speakAndWait("Haan, boliye?", maxWaitMs = 4500L)
                WakeWordDebugTracker.updateStage("S9", DebugStageState.OK, "Spoke 'Haan, boliye?'")

                if (!sessionInProgress.get() || !VenomOverlayController.isShowing()) return@launch

                // S10: Start SpeechRecognizer on Main Thread
                VenomOverlayController.updateStage(
                    stage = OverlayStage.LISTENING,
                    statusText = "Sun raha hu…",
                    transcriptText = ""
                )
                val listenTimeoutMs = (settings.wakePopupSilenceTimeoutSec.coerceIn(5, 20) + 4) * 1000L
                val spokenCommand = listenForUserCommand(timeoutMs = listenTimeoutMs)

                if (!sessionInProgress.get() || !VenomOverlayController.isShowing()) return@launch

                if (spokenCommand.isNullOrBlank()) {
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.ERROR,
                        statusText = "Kuch sunai nahi diya",
                        transcriptText = ""
                    )
                    delay(1500L)
                    VenomOverlayController.dismiss("no_speech")
                    return@launch
                }

                // S11: Send to real GeminiChatClient with 20s timeout
                VenomOverlayController.updateStage(
                    stage = OverlayStage.THINKING,
                    statusText = "Soch raha hu…",
                    transcriptText = spokenCommand
                )

                val apiKey = settings.apiKey.trim()
                if (apiKey.isEmpty()) {
                    val errMsg = "Gemini API key missing — Settings mein key daalein."
                    WakeWordDebugTracker.updateStage("S11", DebugStageState.FAIL, errMsg)
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.ERROR,
                        statusText = errMsg,
                        transcriptText = spokenCommand
                    )
                    speakAndWait("Gemini API key missing hai, Settings mein key daalein.", maxWaitMs = 4500L)
                    delay(1200L)
                    VenomOverlayController.dismiss("missing_api_key")
                    return@launch
                }

                WakeWordDebugTracker.updateStage("S11", DebugStageState.ACTIVE, "Sending '${spokenCommand.take(40)}' to Gemini...")
                val outcome = withTimeoutOrNull(20_000L) {
                    geminiChatClient.sendMessage(
                        apiKey = apiKey,
                        systemInstruction = settings.systemInstruction,
                        recentContext = emptyList(),
                        userText = spokenCommand,
                        attachments = emptyList(),
                        toolsArray = buildJsonArray { },
                        onExecuteTools = { emptyList() }
                    )
                }

                if (!sessionInProgress.get() || !VenomOverlayController.isShowing()) return@launch

                val reply = outcome?.replyText?.trim().orEmpty()
                if (outcome == null || reply.isEmpty()) {
                    val errDetail = outcome?.errorMessage ?: "Timeout (20s)"
                    WakeWordDebugTracker.updateStage("S11", DebugStageState.FAIL, "Gemini error: $errDetail")
                    val userErr = "Network error, dobara try karo"
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.ERROR,
                        statusText = userErr,
                        transcriptText = spokenCommand,
                        replyText = errDetail
                    )
                    speakAndWait(userErr, maxWaitMs = 4500L)
                    delay(1200L)
                    VenomOverlayController.dismiss("gemini_error")
                    return@launch
                }

                WakeWordDebugTracker.updateStage(
                    "S11",
                    DebugStageState.OK,
                    "Reply (${outcome.usedModelId ?: "gemini"}): ${reply.take(60)}"
                )

                // S12: Show & speak reply, then close sheet and resume wake word
                VenomOverlayController.updateStage(
                    stage = OverlayStage.REPLYING,
                    statusText = "Venom",
                    transcriptText = spokenCommand,
                    replyText = reply
                )
                val ttsWaitMs = minOf(30_000L, maxOf(4_000L, reply.length * 85L))
                speakAndWait(reply, maxWaitMs = ttsWaitMs)
                WakeWordDebugTracker.updateStage("S12", DebugStageState.OK, "Reply spoken, closing sheet")
                delay(500L)

                if (VenomOverlayController.isShowing()) {
                    VenomOverlayController.dismiss("session_complete")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                WakeWordDebugTracker.log("SESSION", "Unhandled session error: ${e.javaClass.simpleName}: ${e.message}", isError = true)
                if (VenomOverlayController.isShowing()) {
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.ERROR,
                        statusText = "Network error, dobara try karo"
                    )
                    delay(1400L)
                    VenomOverlayController.dismiss("error")
                }
            }
        }
    }

    private suspend fun speakAndWait(text: String, maxWaitMs: Long) {
        if (text.isBlank()) return
        val ready = withTimeoutOrNull(2500L) { ttsReadyDeferred.await() } ?: false
        if (!ready || serviceTts == null) {
            WakeWordDebugTracker.log("S9", "TTS not ready; skipping speech for '${text.take(30)}'", isError = true)
            return
        }

        val done = CompletableDeferred<Unit>()
        val utteranceId = "venom_wake_${UUID.randomUUID()}"

        withContext(Dispatchers.Main) {
            val engine = serviceTts
            if (engine == null) {
                if (!done.isCompleted) done.complete(Unit)
                return@withContext
            }
            currentUtteranceId = utteranceId
            currentUtteranceCallback = {
                if (!done.isCompleted) done.complete(Unit)
            }
            val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (res == TextToSpeech.ERROR) {
                WakeWordDebugTracker.log("S9", "engine.speak returned ERROR", isError = true)
                currentUtteranceCallback = null
                if (!done.isCompleted) done.complete(Unit)
            }
        }

        withTimeoutOrNull(maxWaitMs) {
            done.await()
        }
    }

    private suspend fun listenForUserCommand(timeoutMs: Long): String? {
        val resultDeferred = CompletableDeferred<String?>()

        withContext(Dispatchers.Main) {
            destroySpeechRecognizerOnMain()
            val available = SpeechRecognizer.isRecognitionAvailable(this@WakeWordForegroundService)
            if (!available) {
                WakeWordDebugTracker.updateStage("S10", DebugStageState.FAIL, "SpeechRecognizer.isRecognitionAvailable = false")
                if (!resultDeferred.isCompleted) resultDeferred.complete(null)
                return@withContext
            }

            val recognizer = SpeechRecognizer.createSpeechRecognizer(this@WakeWordForegroundService)
            activeSpeechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    WakeWordDebugTracker.updateStage("S10", DebugStageState.ACTIVE, "SpeechRecognizer ready & listening")
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
                    VenomOverlayController.updateAudioLevel(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    val name = speechErrorName(error)
                    WakeWordDebugTracker.updateStage("S10", DebugStageState.FAIL, "SpeechRecognizer error=$name ($error)")
                    if (!resultDeferred.isCompleted) resultDeferred.complete(null)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim()
                    WakeWordDebugTracker.updateStage(
                        "S10",
                        if (!text.isNullOrBlank()) DebugStageState.OK else DebugStageState.FAIL,
                        "Recognized: '${text.orEmpty()}'"
                    )
                    if (!resultDeferred.isCompleted) resultDeferred.complete(text)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        VenomOverlayController.updateStage(
                            stage = OverlayStage.LISTENING,
                            statusText = "Sun raha hu…",
                            transcriptText = partial
                        )
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                recognizer.startListening(intent)
            } catch (err: Throwable) {
                WakeWordDebugTracker.updateStage("S10", DebugStageState.FAIL, "startListening threw ${err.message}")
                if (!resultDeferred.isCompleted) resultDeferred.complete(null)
            }
        }

        val spoken = withTimeoutOrNull(timeoutMs) {
            resultDeferred.await()
        }

        withContext(Dispatchers.Main) {
            destroySpeechRecognizerOnMain()
        }
        return spoken
    }

    private fun speechErrorName(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
        SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
        SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
        SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
        SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT"
        else -> "ERROR_UNKNOWN($code)"
    }

    private fun destroySpeechRecognizerOnMain() {
        try {
            activeSpeechRecognizer?.cancel()
            activeSpeechRecognizer?.destroy()
        } catch (_: Throwable) {
        }
        activeSpeechRecognizer = null
    }

    private fun cancelActiveSessionResources() {
        activeSessionJob?.cancel()
        activeSessionJob = null
        mainHandler.post {
            try { serviceTts?.stop() } catch (_: Throwable) {}
            currentUtteranceCallback = null
            destroySpeechRecognizerOnMain()
        }
    }

    private fun finishSessionAndResumeWakeWord() {
        VenomAssistantBridge.sessionActiveFlag.set(false)
        sessionInProgress.set(false)
        wakeWordEngine?.suppressWakeFor(WakeWordMatcher.POST_CLOSE_SUPPRESS_MS)

        serviceScope.launch {
            delay(400L)
            val latest = try { SecurePreferences(this@WakeWordForegroundService).loadSettings() } catch (_: Throwable) { null }
            if (!isExplicitStop &&
                !isScreenPaused &&
                latest?.wakeWordEnabled == true &&
                latest.wakeWordBackgroundEnabled &&
                !VenomAssistantBridge.sessionActiveFlag.get() &&
                !sessionInProgress.get()
            ) {
                currentNotifText = "Hey Venom sun raha hai"
                updateNotification(currentNotifText)
                ensureEngineAndStartListening()
                WakeWordDebugTracker.updateStage("S12", DebugStageState.OK, "Session finished & wake engine restarted")
            }
        }
    }

    private fun playActivationBeep() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
            serviceScope.launch {
                delay(240L)
                try { tg.release() } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {
        }
    }

    private fun updateNotification(statusText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try { nm.notify(NOTIFICATION_ID, buildNotification(statusText)) } catch (_: Throwable) {}
    }

    private fun buildNotification(statusText: String): Notification {
        val stopIntent = Intent(this, WakeWordForegroundService::class.java).apply {
            action = ACTION_NOTIF_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            201,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, VenomApplication.CHANNEL_LIVE_VOICE)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle("${DeveloperIdentity.APP_NAME} • Hey Venom")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(R.drawable.ic_close, "Band karo", stopPending)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val settings = try { SecurePreferences(this).loadSettings() } catch (_: Throwable) { null }
        if (!isExplicitStop && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled) {
            scheduleRestartAlarm(this, delayMs = 650L)
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(screenReceiver) } catch (_: Throwable) {}
        val settings = try { SecurePreferences(this).loadSettings() } catch (_: Throwable) { null }
        if (!isExplicitStop && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled) {
            scheduleRestartAlarm(this, delayMs = 900L)
        }
        cancelActiveSessionResources()
        try { serviceTts?.shutdown() } catch (_: Throwable) {}
        serviceTts = null
        VenomOverlayController.dismiss("service_destroy")
        VenomAssistantBridge.sessionActiveFlag.set(false)
        sessionInProgress.set(false)
        wakeWordEngine?.shutdown()
        wakeWordEngine = null
        WakeWordDebugTracker.setEngineStatus("STOPPED")
        WakeWordServiceBus.update {
            it.copy(isServiceRunning = false, listeningStatus = WakeWordListeningStatus.OFF)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START_WAKE_WORD = "com.venomai.free.wakeword.ACTION_START"
        const val ACTION_PAUSE_FOR_LIVE = "com.venomai.free.wakeword.ACTION_PAUSE_FOR_LIVE"
        const val ACTION_RESUME_LISTENING = "com.venomai.free.wakeword.ACTION_RESUME"
        const val ACTION_STOP_WAKE_WORD = "com.venomai.free.wakeword.ACTION_STOP"
        const val ACTION_NOTIF_STOP = "com.venomai.free.wakeword.ACTION_NOTIF_STOP"
        const val ACTION_SUPPRESS_RETRIGGER = "com.venomai.free.wakeword.ACTION_SUPPRESS"
        const val ACTION_RESTART_WAKE_WORD = "com.venomai.free.wakeword.ACTION_RESTART"
        const val ACTION_TEST_OVERLAY = "com.venomai.free.wakeword.ACTION_TEST_OVERLAY"
        const val ACTION_SIMULATE_WAKE = "com.venomai.free.wakeword.ACTION_SIMULATE_WAKE"

        const val EXTRA_SUPPRESS_MS = "venom_wake_suppress_ms"

        fun hasRecordAudioPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

        fun hasPostNotificationsPermission(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }

        fun startOrResume(context: Context) {
            if (!hasRecordAudioPermission(context)) {
                WakeWordDebugTracker.updateStage("S2", DebugStageState.FAIL, "RECORD_AUDIO not granted")
                return
            }
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_RESUME_LISTENING
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (err: Throwable) {
                WakeWordDebugTracker.updateStage(
                    "S1",
                    DebugStageState.FAIL,
                    "startForegroundService blocked: ${err.javaClass.simpleName}: ${err.message}"
                )
            }
        }

        fun triggerTestOverlay(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_TEST_OVERLAY
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (err: Throwable) {
                WakeWordDebugTracker.updateStage("S8", DebugStageState.FAIL, "Test overlay start failed: ${err.message}")
            }
        }

        fun triggerSimulateWake(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_SIMULATE_WAKE
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (err: Throwable) {
                WakeWordDebugTracker.updateStage("S7", DebugStageState.FAIL, "Simulate wake start failed: ${err.message}")
            }
        }

        fun pauseForLive(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_PAUSE_FOR_LIVE
            }
            try { context.startService(intent) } catch (_: Throwable) {}
        }

        fun suppressRetrigger(context: Context, durationMs: Long = WakeWordMatcher.POST_CLOSE_SUPPRESS_MS) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_SUPPRESS_RETRIGGER
                putExtra(EXTRA_SUPPRESS_MS, durationMs)
            }
            try { context.startService(intent) } catch (_: Throwable) {}
        }

        fun stop(context: Context) {
            cancelRestartAlarm(context)
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_STOP_WAKE_WORD
            }
            try { context.stopService(intent) } catch (_: Throwable) {}
        }

        fun scheduleRestartAlarm(context: Context, delayMs: Long = 650L) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val restartIntent = Intent(context, WakeWordRestartReceiver::class.java).apply {
                action = ACTION_RESTART_WAKE_WORD
            }
            val pi = PendingIntent.getBroadcast(
                context,
                4103,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(250L)
            try {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            } catch (_: Throwable) {
                try { am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi) } catch (_: Throwable) {}
            }
        }

        fun cancelRestartAlarm(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val restartIntent = Intent(context, WakeWordRestartReceiver::class.java).apply {
                action = ACTION_RESTART_WAKE_WORD
            }
            val pi = PendingIntent.getBroadcast(
                context,
                4103,
                restartIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            try { am.cancel(pi) } catch (_: Throwable) {}
        }
    }
}

class WakeWordRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != WakeWordForegroundService.ACTION_RESTART_WAKE_WORD &&
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        // Android 14+ blocks microphone foreground service starts from background/boot
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            action != WakeWordForegroundService.ACTION_RESTART_WAKE_WORD
        ) {
            WakeWordDebugTracker.log("S1", "Skipping background FGS start on Android 14+ for $action")
            return
        }
        val settings = try { SecurePreferences(context).loadSettings() } catch (_: Throwable) { null } ?: return
        if (!settings.wakeWordEnabled || !settings.wakeWordBackgroundEnabled) return
        if (!WakeWordForegroundService.hasRecordAudioPermission(context)) return
        WakeWordForegroundService.startOrResume(context)
    }
}
