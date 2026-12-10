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
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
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
 * Dedicated 24/7 START_STICKY Microphone Foreground Service that hosts VoskWakeWordEngine
 * independently of MainActivity / VenomViewModel lifecycle.
 *
 * On "Hey Venom":
 * 1. Never launches MainActivity.
 * 2. Stops VoskWakeWordEngine first to release AudioRecord.
 * 3. Shows Compose bottom-sheet overlay over any app.
 * 4. Speaks "Haan, boliye?" via TextToSpeech (hi-IN) BEFORE turning on SpeechRecognizer.
 * 5. Listens to user command with live partial text + RMS pulsing orb, destroys SpeechRecognizer,
 *    queries GeminiChatClient, displays & speaks reply, then closes & resumes wake word after 3s cooldown.
 */
class WakeWordForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val geminiChatClient = GeminiChatClient()
    private val sessionInProgress = AtomicBoolean(false)

    private var wakeWordEngine: VoskWakeWordEngine? = null
    private var activeSessionJob: Job? = null
    private var activeSpeechRecognizer: SpeechRecognizer? = null
    private var activeTts: TextToSpeech? = null

    @Volatile private var cachedModelDir: File? = null
    @Volatile private var isExplicitStop = false
    @Volatile private var isStartingModel = false
    @Volatile private var currentNotifText = "Hey Venom on hai"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        WakeWordServiceBus.update { it.copy(isServiceRunning = true) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_WAKE_WORD, ACTION_NOTIF_STOP -> {
                isExplicitStop = true
                cancelRestartAlarm(this)
                cancelActiveSessionResources()
                VenomOverlayController.dismiss("service_stop")
                runCatching {
                    val prefs = SecurePreferences(this)
                    val cur = prefs.loadSettings()
                    if (cur.wakeWordEnabled) {
                        prefs.saveSettings(cur.copy(wakeWordEnabled = false))
                    }
                }
                wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.OFF)
                WakeWordServiceBus.update {
                    it.copy(
                        isServiceRunning = false,
                        listeningStatus = WakeWordListeningStatus.OFF
                    )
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
        }

        val settings = runCatching { SecurePreferences(this).loadSettings() }.getOrNull()
        if (settings == null || !settings.wakeWordEnabled || !settings.wakeWordBackgroundEnabled) {
            isExplicitStop = true
            WakeWordServiceBus.update {
                it.copy(isServiceRunning = false, listeningStatus = WakeWordListeningStatus.OFF)
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!hasRecordAudioPermission(this)) {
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
            "Hey Venom on hai"
        }

        val startedForeground = startForegroundSafely(buildNotification(currentNotifText))
        if (!startedForeground) {
            WakeWordServiceBus.update {
                it.copy(
                    isServiceRunning = false,
                    listeningStatus = WakeWordListeningStatus.ERROR,
                    lastError = "Android blocked background microphone service start. Enable Battery Unrestricted."
                )
            }
            stopSelf()
            return START_NOT_STICKY
        }

        if (VenomAssistantBridge.sessionActiveFlag.get() || sessionInProgress.get()) {
            wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
            WakeWordServiceBus.update {
                it.copy(
                    isServiceRunning = true,
                    listeningStatus = WakeWordListeningStatus.PAUSED_FOR_LIVE
                )
            }
            return START_STICKY
        }

        ensureEngineAndStartListening()
        return START_STICKY
    }

    private fun startForegroundSafely(notification: Notification): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrElse { false }
    }

    private fun ensureEngineAndStartListening() {
        val engine = wakeWordEngine ?: VoskWakeWordEngine(
            onWakeDetected = { phrase, _ -> handleServiceWakeDetected(phrase) },
            onStatusChanged = { status ->
                WakeWordServiceBus.update { it.copy(listeningStatus = status) }
                val text = when (status) {
                    WakeWordListeningStatus.LISTENING -> "Hey Venom on hai"
                    WakeWordListeningStatus.LOADING_MODEL -> "Loading offline Vosk model..."
                    WakeWordListeningStatus.PAUSED_FOR_LIVE -> "Venom active"
                    WakeWordListeningStatus.ERROR -> "Wake word error"
                    else -> "Hey Venom on hai"
                }
                if (text != currentNotifText) {
                    currentNotifText = text
                    updateNotification(text)
                }
            },
            onError = { err ->
                WakeWordServiceBus.update {
                    it.copy(
                        listeningStatus = WakeWordListeningStatus.ERROR,
                        lastError = err
                    )
                }
            },
            rmsThresholdProvider = {
                val level = runCatching { SecurePreferences(this).loadSettings().wakeSensitivityLevel }
                    .getOrDefault(0.5f)
                WakeWordMatcher.sensitivityToRmsThreshold(level)
            }
        ).also { wakeWordEngine = it }

        if (engine.isListening()) return
        if (isStartingModel) return
        if (sessionInProgress.get() || VenomAssistantBridge.sessionActiveFlag.get()) return
        isStartingModel = true

        serviceScope.launch {
            try {
                val dir = cachedModelDir ?: VoskModelManager.ensureModelReady(this@WakeWordForegroundService).modelDir
                cachedModelDir = dir
                if (dir == null) {
                    WakeWordServiceBus.update {
                        it.copy(
                            listeningStatus = WakeWordListeningStatus.ERROR,
                            lastError = "Vosk offline model not found. Open Settings -> Voice to download."
                        )
                    }
                    return@launch
                }
                if (!isExplicitStop && !sessionInProgress.get() && !VenomAssistantBridge.sessionActiveFlag.get()) {
                    engine.startListening(dir, isTest = false)
                }
            } finally {
                isStartingModel = false
            }
        }
    }

    private fun handleServiceWakeDetected(phrase: String) {
        if (isExplicitStop) return
        if (VenomAssistantBridge.sessionActiveFlag.get() || VenomOverlayController.isShowing()) return
        if (!sessionInProgress.compareAndSet(false, true)) return

        val settings = runCatching { SecurePreferences(this).loadSettings() }.getOrNull()
        if (settings == null) {
            sessionInProgress.set(false)
            return
        }

        // 1. Stop wake word engine synchronously FIRST so AudioRecord is released cleanly.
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
        currentNotifText = "Venom sun raha hai..."
        updateNotification(currentNotifText)

        if (!VenomOverlayController.canShowOverlay(this)) {
            Log.w(TAG, "Overlay permission missing; cannot show wake bottom sheet.")
            WakeWordServiceBus.update {
                it.copy(lastError = "Display over other apps permission required for popup.")
            }
            finishSessionAndResumeWakeWord()
            return
        }

        val shown = VenomOverlayController.show(
            context = applicationContext,
            initialStatus = "Haan, boliye?",
            animate = settings.wakePopupAnimationEnabled,
            silenceTimeoutSec = settings.wakePopupSilenceTimeoutSec,
            onDismissed = { reason ->
                Log.d(TAG, "Overlay dismissed: reason=$reason")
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

                // 2. Speak greeting aloud FIRST ("Haan, boliye?") before opening assistant mic
                VenomOverlayController.updateStage(
                    stage = OverlayStage.SPEAKING_GREETING,
                    statusText = "Haan, boliye?",
                    transcriptText = "",
                    replyText = ""
                )
                speakAndWait("Haan, boliye?", maxWaitMs = 4500L)

                if (!sessionInProgress.get() || !VenomOverlayController.isShowing()) return@launch

                // 3. Only AFTER greeting finishes, turn ON assistant mic (SpeechRecognizer, hi-IN)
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

                // 4. Assistant mic is now OFF; query existing GeminiChatClient
                VenomOverlayController.updateStage(
                    stage = OverlayStage.THINKING,
                    statusText = "Soch raha hu…",
                    transcriptText = spokenCommand
                )

                val outcome = geminiChatClient.sendMessage(
                    apiKey = settings.apiKey,
                    systemInstruction = settings.systemInstruction,
                    recentContext = emptyList(),
                    userText = spokenCommand,
                    attachments = emptyList(),
                    toolsArray = buildJsonArray { },
                    onExecuteTools = { emptyList() }
                )

                if (!sessionInProgress.get() || !VenomOverlayController.isShowing()) return@launch

                val reply = outcome.replyText?.trim().orEmpty()
                if (reply.isEmpty()) {
                    val errText = outcome.errorMessage?.takeIf { it.isNotBlank() } ?: "Kuch sunai nahi diya"
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.ERROR,
                        statusText = errText,
                        transcriptText = spokenCommand
                    )
                    delay(1800L)
                    VenomOverlayController.dismiss("gemini_error")
                    return@launch
                }

                // 5. Show Gemini reply in sheet and speak aloud
                VenomOverlayController.updateStage(
                    stage = OverlayStage.REPLYING,
                    statusText = "Venom",
                    transcriptText = spokenCommand,
                    replyText = reply
                )
                val ttsWaitMs = minOf(30_000L, maxOf(4_000L, reply.length * 85L))
                speakAndWait(reply, maxWaitMs = ttsWaitMs)
                delay(600L)

                if (VenomOverlayController.isShowing()) {
                    VenomOverlayController.dismiss("session_complete")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Wake session failed: ${e.message}", e)
                if (VenomOverlayController.isShowing()) {
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.ERROR,
                        statusText = "Kuch sunai nahi diya"
                    )
                    delay(1400L)
                    VenomOverlayController.dismiss("error")
                }
            }
        }
    }

    private suspend fun speakAndWait(text: String, maxWaitMs: Long) {
        if (text.isBlank()) return
        val done = CompletableDeferred<Unit>()
        val utteranceId = "venom_wake_${UUID.randomUUID()}"

        withContext(Dispatchers.Main) {
            stopTtsOnMain()
            var ttsRef: TextToSpeech? = null
            ttsRef = TextToSpeech(applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    if (!done.isCompleted) done.complete(Unit)
                    return@TextToSpeech
                }
                val engine = ttsRef ?: run {
                    if (!done.isCompleted) done.complete(Unit)
                    return@TextToSpeech
                }
                val langRes = engine.setLanguage(Locale("hi", "IN"))
                if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.language = Locale.getDefault()
                }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (!done.isCompleted) done.complete(Unit)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (!done.isCompleted) done.complete(Unit)
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (!done.isCompleted) done.complete(Unit)
                    }
                })
                val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                if (res == TextToSpeech.ERROR && !done.isCompleted) {
                    done.complete(Unit)
                }
            }
            activeTts = ttsRef
        }

        withTimeoutOrNull(maxWaitMs) {
            done.await()
        }

        withContext(Dispatchers.Main) {
            stopTtsOnMain()
        }
    }

    private suspend fun listenForUserCommand(timeoutMs: Long): String? {
        val resultDeferred = CompletableDeferred<String?>()

        withContext(Dispatchers.Main) {
            destroySpeechRecognizerOnMain()
            if (!SpeechRecognizer.isRecognitionAvailable(applicationContext)) {
                if (!resultDeferred.isCompleted) resultDeferred.complete(null)
                return@withContext
            }

            val recognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext)
            activeSpeechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
                    VenomOverlayController.updateAudioLevel(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    Log.w(TAG, "SpeechRecognizer error=$error")
                    if (!resultDeferred.isCompleted) resultDeferred.complete(null)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim()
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
            runCatching {
                recognizer.startListening(intent)
            }.onFailure {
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

    private fun stopTtsOnMain() {
        runCatching {
            activeTts?.stop()
            activeTts?.shutdown()
        }
        activeTts = null
    }

    private fun destroySpeechRecognizerOnMain() {
        runCatching {
            activeSpeechRecognizer?.cancel()
            activeSpeechRecognizer?.destroy()
        }
        activeSpeechRecognizer = null
    }

    private fun cancelActiveSessionResources() {
        activeSessionJob?.cancel()
        activeSessionJob = null
        mainHandler.post {
            stopTtsOnMain()
            destroySpeechRecognizerOnMain()
        }
    }

    private fun finishSessionAndResumeWakeWord() {
        VenomAssistantBridge.sessionActiveFlag.set(false)
        sessionInProgress.set(false)
        wakeWordEngine?.suppressWakeFor(WakeWordMatcher.POST_CLOSE_SUPPRESS_MS)

        serviceScope.launch {
            delay(400L)
            val latest = runCatching { SecurePreferences(this@WakeWordForegroundService).loadSettings() }.getOrNull()
            if (!isExplicitStop &&
                latest?.wakeWordEnabled == true &&
                latest.wakeWordBackgroundEnabled &&
                !VenomAssistantBridge.sessionActiveFlag.get() &&
                !sessionInProgress.get()
            ) {
                currentNotifText = "Hey Venom on hai"
                updateNotification(currentNotifText)
                ensureEngineAndStartListening()
            }
        }
    }

    private fun playActivationBeep() {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
            serviceScope.launch {
                delay(240L)
                runCatching { tg.release() }
            }
        }
    }

    private fun updateNotification(statusText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(statusText)) }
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
            .addAction(R.drawable.ic_close, "Stop", stopPending)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val settings = runCatching { SecurePreferences(this).loadSettings() }.getOrNull()
        if (!isExplicitStop && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled) {
            scheduleRestartAlarm(this, delayMs = 650L)
        }
    }

    override fun onDestroy() {
        val settings = runCatching { SecurePreferences(this).loadSettings() }.getOrNull()
        if (!isExplicitStop && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled) {
            scheduleRestartAlarm(this, delayMs = 900L)
        }
        cancelActiveSessionResources()
        VenomOverlayController.dismiss("service_destroy")
        VenomAssistantBridge.sessionActiveFlag.set(false)
        sessionInProgress.set(false)
        wakeWordEngine?.shutdown()
        wakeWordEngine = null
        WakeWordServiceBus.update {
            it.copy(isServiceRunning = false, listeningStatus = WakeWordListeningStatus.OFF)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VenomWakeWord"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START_WAKE_WORD = "com.venomai.free.wakeword.ACTION_START"
        const val ACTION_PAUSE_FOR_LIVE = "com.venomai.free.wakeword.ACTION_PAUSE_FOR_LIVE"
        const val ACTION_RESUME_LISTENING = "com.venomai.free.wakeword.ACTION_RESUME"
        const val ACTION_STOP_WAKE_WORD = "com.venomai.free.wakeword.ACTION_STOP"
        const val ACTION_NOTIF_STOP = "com.venomai.free.wakeword.ACTION_NOTIF_STOP"
        const val ACTION_SUPPRESS_RETRIGGER = "com.venomai.free.wakeword.ACTION_SUPPRESS"
        const val ACTION_RESTART_WAKE_WORD = "com.venomai.free.wakeword.ACTION_RESTART"

        const val EXTRA_SUPPRESS_MS = "venom_wake_suppress_ms"

        fun hasRecordAudioPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

        fun startOrResume(context: Context) {
            if (!hasRecordAudioPermission(context)) return
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_RESUME_LISTENING
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun pauseForLive(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_PAUSE_FOR_LIVE
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun suppressRetrigger(context: Context, durationMs: Long = WakeWordMatcher.POST_CLOSE_SUPPRESS_MS) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_SUPPRESS_RETRIGGER
                putExtra(EXTRA_SUPPRESS_MS, durationMs)
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            cancelRestartAlarm(context)
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_STOP_WAKE_WORD
            }
            runCatching {
                context.stopService(intent)
            }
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
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }.onFailure {
                runCatching { am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi) }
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
            runCatching { am.cancel(pi) }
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
        val settings = runCatching { SecurePreferences(context).loadSettings() }.getOrNull() ?: return
        if (!settings.wakeWordEnabled || !settings.wakeWordBackgroundEnabled) return
        if (!WakeWordForegroundService.hasRecordAudioPermission(context)) return
        WakeWordForegroundService.startOrResume(context)
    }
}
