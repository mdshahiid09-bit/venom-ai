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
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import com.venomai.free.VenomApplication
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.tools.VenomToolRegistry
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayActionCallbacks
import com.venomai.free.overlay.data.OverlayAiToolHandler
import com.venomai.free.overlay.data.OverlaySettingsRepository
import com.venomai.free.overlay.edge.EdgeVisionRepository
import com.venomai.free.data.assistant.VenomAssistantBridge
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveAudioEngine
import com.venomai.free.data.live.LiveFunctionCall
import com.venomai.free.data.model.SearchSourceLink
import com.venomai.free.data.storage.MemoryStore
import com.venomai.free.data.storage.SecurePreferences
import com.venomai.free.data.tools.DeviceToolsExecutor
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
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class WakeWordServiceSnapshot(
    val isServiceRunning: Boolean = false,
    val listeningStatus: WakeWordListeningStatus = WakeWordListeningStatus.OFF,
    val lastDetectedPhrase: String = "",
    val lastWakeAtMs: Long = 0L,
    val lastError: String = "",
    val isManualMicPaused: Boolean = false,
    val isWakeLockHeld: Boolean = false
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
 *
 * On "Hey Venom":
 * 1. Stops VoskWakeWordEngine synchronously (mic released).
 * 2. Shows upgraded dynamic Compose bottom sheet overlay over any app (no Activity launch).
 * 3. Connects real GeminiLiveClient + LiveAudioEngine (real Gemini AI voice + tools + memory,
 *    NOT Android local TTS) so Venom greets first, then unmutes user mic and replies in real time.
 */
class WakeWordForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionInProgress = AtomicBoolean(false)
    private val liveSetupReady = AtomicBoolean(false)
    private val liveAiSpeaking = AtomicBoolean(false)
    private val liveTurnCount = AtomicInteger(0)

    private var wakeWordEngine: VoskWakeWordEngine? = null
    private var liveClient: GeminiLiveClient? = null
    private var liveAudioEngine: LiveAudioEngine? = null
    private var silenceCloseJob: Job? = null
    private var smartGreetingJob: Job? = null
    private var sleepTimeoutJob: Job? = null
    private var sleepPromptFallbackJob: Job? = null
    private var deepScanNarrationJob: Job? = null
    private val deepScanNarrationCoalescer = com.venomai.free.guardian.DeepScanNarrationCoalescer()
    private var liveWakeLock: android.os.PowerManager.WakeLock? = null
    private var persistentWakeLock: android.os.PowerManager.WakeLock? = null
    private val isPersistentWakeLockHeld = AtomicBoolean(false)
    private val isSleepingTransition = AtomicBoolean(false)
    private val sleepGoodbyeAudioStarted = AtomicBoolean(false)
    private val sleepModelReplyStarted = AtomicBoolean(false)
    private val isPausedInOverlay = AtomicBoolean(false)
    @Volatile private var isScreenLockedForVision = false
    @Volatile private var activeOverlaySettings: com.venomai.free.data.model.VenomSettings? = null
    @Volatile private var activeWakeSessionId: String = ""
    @Volatile private var wakeLastRecordedUserTurn: String = ""
    private var connectTimeoutJob: Job? = null
    private var wakeScreenVisionJob: Job? = null
    private val wakeVisionActive = AtomicBoolean(false)
    private val preReadyAudioBuffer = com.venomai.free.data.tools.PreReadyAudioBuffer()
    private val promptedPermissionKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    @Volatile private var cachedModelDir: File? = null
    @Volatile private var isExplicitStop = false
    @Volatile private var isStartingModel = false
    @Volatile private var isScreenPaused = false
    @Volatile private var isManuallyMicPaused = false
    @Volatile private var isOtherAppMicPaused = false
    private var micCoexistenceResumeJob: Job? = null
    private var audioRecordingCallback: AudioManager.AudioRecordingCallback? = null
    @Volatile private var currentNotifText = "Listening for Hey Venom"

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenLockedForVision = true
                    // Auto-pause Screen Vision & hide 4-side neon border + Watching Screen pill immediately on lock
                    wakeVisionActive.set(false)
                    wakeScreenVisionJob?.cancel()
                    wakeScreenVisionJob = null
                    com.venomai.free.data.tools.ScreenVisionSessionBridge.autoPauseForPrivacyOrLock(liveClient)
                    if (!sessionInProgress.get()) {
                        isScreenPaused = true
                        WakeWordDebugTracker.log("SCREEN", "Screen OFF -> pausing Vosk & releasing mic")
                        wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
                        WakeWordDebugTracker.setEngineStatus("PAUSED_SCREEN_OFF")
                    } else {
                        WakeWordDebugTracker.log("SCREEN", "Screen OFF during awake session -> Screen Vision & border paused, voice-only alive")
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    isScreenLockedForVision = false
                    if (isScreenPaused) {
                        isScreenPaused = false
                        WakeWordDebugTracker.log("SCREEN", "User unlocked -> resuming Vosk wake word")
                        val settings = try { SecurePreferences(this@WakeWordForegroundService).loadSettings() } catch (_: Throwable) { null }
                        if (!isExplicitStop && !isManuallyMicPaused && !isOtherAppMicPaused && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled && !sessionInProgress.get()) {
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
        OverlaySettingsRepository.init(this)
        EdgeVisionRepository.init(this)
        val isPaid = isPaidUserPlan()
        OverlaySettingsRepository.enforcePlanEntitlement(this, isPaid)
        EdgeVisionRepository.enforcePlanEntitlement(this, isPaid)
        WakeWordDebugTracker.updateStage("S1", DebugStageState.ACTIVE, "Service onCreate called")
        WakeWordServiceBus.update { it.copy(isServiceRunning = true) }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (err: Throwable) {
            WakeWordDebugTracker.log("S1", "Screen receiver register failed: ${err.message}", isError = true)
        }
        registerMicCoexistenceGuard()
    }

    private fun registerMicCoexistenceGuard() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val cb = object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                    handleExternalMicConfigChanged(configs.orEmpty(), am.mode)
                }
            }
            audioRecordingCallback = cb
            am.registerAudioRecordingCallback(cb, mainHandler)
            WakeWordDebugTracker.log("MIC_GUARD", "Microphone Coexistence Guard registered")
        } catch (err: Throwable) {
            WakeWordDebugTracker.log("MIC_GUARD", "Mic guard register skipped: ${err.message}", isError = true)
        }
    }

    private fun unregisterMicCoexistenceGuard() {
        micCoexistenceResumeJob?.cancel()
        micCoexistenceResumeJob = null
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            audioRecordingCallback?.let { am.unregisterAudioRecordingCallback(it) }
        } catch (_: Throwable) {}
        audioRecordingCallback = null
    }

    private fun handleExternalMicConfigChanged(configs: List<AudioRecordingConfiguration>, audioMode: Int) {
        val isVenomLive = sessionInProgress.get() || VenomAssistantBridge.sessionActiveFlag.get()
        val anySilenced = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            configs.any { it.isClientSilenced }
        } else {
            false
        }
        val shouldYield = MicrophoneCoexistencePolicy.shouldYieldWakeWordMic(
            activeRecordingCount = configs.size,
            anyClientSilenced = anySilenced,
            audioMode = audioMode,
            isVenomLiveActive = isVenomLive
        )
        if (shouldYield && !isOtherAppMicPaused) {
            isOtherAppMicPaused = true
            WakeWordDebugTracker.log("MIC_GUARD", "Another app requested mic (configs=${configs.size}, silenced=$anySilenced, mode=$audioMode) -> releasing Vosk AudioRecord")
            wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
            WakeWordDebugTracker.setEngineStatus("PAUSED_OTHER_APP_MIC")
            currentNotifText = "Mic shared — another app using mic"
            updateNotification(currentNotifText)
            WakeWordServiceBus.update {
                it.copy(listeningStatus = WakeWordListeningStatus.PAUSED_FOR_LIVE)
            }
            scheduleMicCoexistenceResumeWatcher()
        }
    }

    private fun scheduleMicCoexistenceResumeWatcher() {
        micCoexistenceResumeJob?.cancel()
        micCoexistenceResumeJob = serviceScope.launch {
            var idleStableMs = 0L
            val pollStepMs = 1000L
            while (isOtherAppMicPaused && !isExplicitStop) {
                delay(pollStepMs)
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val activeCount = try { am?.activeRecordingConfigurations?.size ?: 0 } catch (_: Throwable) { 0 }
                val mode = try { am?.mode ?: AudioManager.MODE_NORMAL } catch (_: Throwable) { AudioManager.MODE_NORMAL }
                if (activeCount == 0 && mode == AudioManager.MODE_NORMAL) {
                    idleStableMs += pollStepMs
                } else {
                    idleStableMs = 0L
                }
                if (MicrophoneCoexistencePolicy.isSafeToResumeWakeWordMic(activeCount, mode, idleStableMs)) {
                    isOtherAppMicPaused = false
                    WakeWordDebugTracker.log("MIC_GUARD", "External app released mic -> resuming Hey Venom wake word")
                    val settings = try { SecurePreferences(this@WakeWordForegroundService).loadSettings() } catch (_: Throwable) { null }
                    if (!isExplicitStop && !isScreenPaused && !isManuallyMicPaused && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled && !sessionInProgress.get() && !VenomAssistantBridge.sessionActiveFlag.get()) {
                        currentNotifText = "Listening for Hey Venom"
                        updateNotification(currentNotifText)
                        ensureEngineAndStartListening()
                    }
                    break
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_WAKE_WORD, ACTION_NOTIF_STOP -> {
                isExplicitStop = true
                isManuallyMicPaused = false
                isOtherAppMicPaused = false
                micCoexistenceResumeJob?.cancel()
                cancelRestartAlarm(this)
                setPersistentWakeLock(false, refreshNotif = false)
                teardownLiveSession()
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
                    it.copy(isServiceRunning = false, listeningStatus = WakeWordListeningStatus.OFF, isManualMicPaused = false)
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

            ACTION_UNLOCK_HUD_TOUCH -> {
                com.venomai.free.jarvishud.JarvisHudOverlayController.setGhostPassThrough(this, false)
                WakeWordDebugTracker.log("HUD", "Unlocked HUD touch via notification action")
                updateNotification(currentNotifText)
                return START_STICKY
            }

            ACTION_TOGGLE_WAKELOCK -> {
                setPersistentWakeLock(!isPersistentWakeLockHeld.get())
                return START_STICKY
            }

            ACTION_ACQUIRE_WAKELOCK -> {
                setPersistentWakeLock(true)
                return START_STICKY
            }

            ACTION_RELEASE_WAKELOCK -> {
                setPersistentWakeLock(false)
                return START_STICKY
            }

            ACTION_TOGGLE_MANUAL_MIC_PAUSE -> {
                if (!isManuallyMicPaused) {
                    isManuallyMicPaused = true
                    wakeWordEngine?.stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
                    currentNotifText = "Mic released (Paused)"
                    WakeWordDebugTracker.log("MIC", "User paused Wake Word mic via 1-tap toggle (mic released)")
                    WakeWordDebugTracker.setEngineStatus("MANUAL_MIC_PAUSED")
                    WakeWordServiceBus.update {
                        it.copy(
                            isServiceRunning = true,
                            listeningStatus = WakeWordListeningStatus.PAUSED_FOR_LIVE,
                            isManualMicPaused = true
                        )
                    }
                    updateNotification(currentNotifText)
                } else {
                    isManuallyMicPaused = false
                    currentNotifText = "Listening for Hey Venom"
                    WakeWordDebugTracker.log("MIC", "User resumed Wake Word mic via 1-tap toggle")
                    WakeWordServiceBus.update {
                        it.copy(isServiceRunning = true, isManualMicPaused = false)
                    }
                    updateNotification(currentNotifText)
                    if (!sessionInProgress.get() && !VenomAssistantBridge.sessionActiveFlag.get()) {
                        ensureEngineAndStartListening()
                    }
                }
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
        isManuallyMicPaused = false
        WakeWordServiceBus.update { it.copy(isManualMicPaused = false) }
        currentNotifText = if (VenomAssistantBridge.sessionActiveFlag.get() || sessionInProgress.get()) {
            "Venom AI active..."
        } else {
            "Listening for Hey Venom"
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


    /**
     * Detects whether external media/video/music (YouTube, Reels, Spotify, etc.) is currently
     * playing and distinguishes phone loudspeaker output from wired/Bluetooth headsets.
     */
    private fun detectMediaPlaybackGuardState(): MediaPlaybackGuardState {
        return try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return MediaPlaybackGuardState.IDLE

            // Use isMusicActive ONLY — activePlaybackConfigurations stays non-empty even when YouTube is paused
            if (!am.isMusicActive) return MediaPlaybackGuardState.IDLE

            val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val usingHeadset = outputs.any { dev ->
                when (dev.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_USB_HEADSET -> true
                    else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                }
            }
            if (usingHeadset) {
                MediaPlaybackGuardState.HEADSET_MEDIA_ACTIVE
            } else {
                MediaPlaybackGuardState.LOUDSPEAKER_MEDIA_ACTIVE
            }
        } catch (_: Throwable) {
            MediaPlaybackGuardState.IDLE
        }
    }

    private fun ensureEngineAndStartListening() {
        val engine = wakeWordEngine ?: VoskWakeWordEngine(
            onWakeDetected = { phrase, _ -> handleServiceWakeDetected(phrase) },
            onStatusChanged = { status ->
                WakeWordServiceBus.update { it.copy(listeningStatus = status) }
                val text = when (status) {
                    WakeWordListeningStatus.LISTENING -> "Listening for Hey Venom"
                    WakeWordListeningStatus.LOADING_MODEL -> "Loading offline Vosk model..."
                    WakeWordListeningStatus.PAUSED_FOR_MEDIA -> "Media playing — Wake word paused"
                    WakeWordListeningStatus.PAUSED_FOR_LIVE -> "Venom AI active"
                    WakeWordListeningStatus.ERROR -> "Wake word error"
                    else -> "Listening for Hey Venom"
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
            },
            mediaPlaybackStateProvider = { detectMediaPlaybackGuardState() }
        ).also { wakeWordEngine = it }

        if (engine.isListening()) return
        if (isStartingModel || isScreenPaused || isOtherAppMicPaused || isManuallyMicPaused) return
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
                if (!isExplicitStop && !isScreenPaused && !isOtherAppMicPaused && !isManuallyMicPaused && !sessionInProgress.get() && !VenomAssistantBridge.sessionActiveFlag.get()) {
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
        currentNotifText = "Venom AI active..."
        updateNotification(currentNotifText)

        if (!VenomOverlayController.canShowOverlay(this)) {
            WakeWordDebugTracker.updateStage("S3", DebugStageState.FAIL, "canDrawOverlays() = false")
            WakeWordServiceBus.update {
                it.copy(lastError = "Display over other apps permission required for popup.")
            }
            finishSessionAndResumeWakeWord()
            return
        }

        activeOverlaySettings = settings
        isSleepingTransition.set(false)
        isPausedInOverlay.set(false)

        val overlayCallbacks = OverlayActionCallbacks(
            onDismiss = { reason -> VenomOverlayController.dismiss(reason) },
            onStopSession = {
                // Bug fix: Stopping session pauses Live WITHOUT dismissing the bottom overlay!
                pauseActiveLiveSessionInOverlay()
            },
            onResumeSession = {
                val latestSettings = try { SecurePreferences(this).loadSettings() } catch (_: Throwable) { activeOverlaySettings }
                if (latestSettings != null && !latestSettings.apiKey.isBlank()) {
                    isPausedInOverlay.set(false)
                    isSleepingTransition.set(false)
                    VenomOverlayController.setSessionPaused(false)
                    VenomOverlayController.updateStage(OverlayStage.LISTENING, "Reconnecting...")
                    startRealGeminiLiveOverlaySession(latestSettings)
                }
            },
            onMinimize = {
                VenomOverlayController.setMinimized(true)
            },
            onToggleKeyboard = { enabled ->
                VenomOverlayController.setKeyboardMode(enabled)
            },
            onSubmitText = { typedText ->
                val trimmed = typedText.trim()
                if (trimmed.isNotEmpty()) {
                    silenceCloseJob?.cancel()
                    VenomOverlayController.setOverlayState(
                        OverlayState.Processing(transcript = trimmed, statusText = "Thinking...")
                    )
                    liveClient?.sendTextMessage(trimmed)
                }
            },
            onOpenSettings = {
                VenomOverlayController.dismiss("open_settings")
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_OPEN_SCREEN, "VoiceOverlaySection")
                }
                runCatching { startActivity(intent) }
            },
            onToggleVoiceMode = {
                OverlaySettingsRepository.update(this) {
                    it.copy(continuousVoiceMode = !it.continuousVoiceMode)
                }
            },
            onRetry = {
                if (!settings.apiKey.isBlank()) {
                    VenomOverlayController.updateStage(OverlayStage.LISTENING, "Reconnecting...")
                    startRealGeminiLiveOverlaySession(settings)
                }
            }
        )

        // S8: Show upgraded dynamic Compose bottom sheet using Service context (never Activity)
        val shown = VenomOverlayController.show(
            context = this,
            initialStatus = "Connecting to Venom AI...",
            animate = settings.wakePopupAnimationEnabled,
            silenceTimeoutSec = settings.wakePopupSilenceTimeoutSec,
            callbacks = overlayCallbacks,
            onDismissed = { reason ->
                WakeWordDebugTracker.log("S12", "Overlay dismissed (reason=$reason)")
                teardownLiveSession()
                finishSessionAndResumeWakeWord()
            }
        )

        if (!shown) {
            finishSessionAndResumeWakeWord()
            return
        }

        if (settings.wakeActivationSoundEnabled) {
            playActivationBeep()
        }

        if (settings.apiKey.isBlank()) {
            val errMsg = "Gemini API key missing — please add your API key in Settings."
            WakeWordDebugTracker.updateStage("S11", DebugStageState.FAIL, errMsg)
            VenomOverlayController.updateStage(OverlayStage.ERROR, errMsg)
            serviceScope.launch {
                delay(2400L)
                VenomOverlayController.dismiss("missing_api_key")
            }
            return
        }

        startRealGeminiLiveOverlaySession(settings)
    }

    private fun startRealGeminiLiveOverlaySession(
        settings: com.venomai.free.data.model.VenomSettings,
        isFallbackRetry: Boolean = false
    ) {
        teardownLiveSession()
        liveSetupReady.set(false)
        liveAiSpeaking.set(false)
        liveTurnCount.set(0)
        val wakeSessionId = "wake_${java.util.UUID.randomUUID().toString().take(12)}"
        activeWakeSessionId = wakeSessionId
        val wakeAccountKey = resolveWakeSessionAccountKey()
        val wakeMemoryStore = com.venomai.free.data.memory.SessionMemoryStore.getInstance(this)
        var triedFallback = isFallbackRetry

        val memoryStore = MemoryStore(this)
        val memories = try { memoryStore.all() } catch (_: Throwable) { emptyList() }
        val toolsExecutor = DeviceToolsExecutor(
            context = this,
            memoryStore = memoryStore,
            isMemoryPaused = { settings.memoryPaused },
            onMemoriesChanged = {},
            adminToolHandler = { name, args ->
                executeWakeWordAdminTool(name, args, settings, memories)
            }
        )
        val wakePrefs = SecurePreferences(this)
        toolsExecutor.phase1Executor = com.venomai.free.data.tools.Phase1UtilityToolsExecutor(
            context = this,
            isAppDarkMode = { wakePrefs.loadAppDarkMode() },
            onSetAppDarkMode = { enabled -> wakePrefs.saveAppDarkMode(enabled) },
            isReadingModeEnabled = { wakePrefs.loadReadingModeEnabled() },
            onSetReadingMode = { enabled -> wakePrefs.saveReadingModeEnabled(enabled) },
            isUltraBatterySaverEnabled = { wakePrefs.loadUltraBatterySaverConfig().enabled },
            onSetUltraBatterySaver = { enabled, threshold ->
                val cur = wakePrefs.loadUltraBatterySaverConfig()
                val next = cur.copy(
                    enabled = enabled,
                    autoThresholdPercent = (threshold ?: cur.autoThresholdPercent).coerceIn(5, 50)
                )
                wakePrefs.saveUltraBatterySaverConfig(next)
                next.autoThresholdPercent
            },
            loadSavedMediaVolume = { wakePrefs.loadSavedMediaVolumeForMute() },
            saveMediaVolume = { vol -> wakePrefs.saveMediaVolumeForMute(vol) },
            onRecordWebSearch = { _, _ -> }
        )
        val toolRegistry = VenomToolRegistry(this)
        com.venomai.free.automation.TimedActionSchedulerEngine.registerCallbacks(
            onLiveAnnounce = { directive ->
                val client = liveClient
                if (client != null && client.isConnected() && liveSetupReady.get() && !isSleepingTransition.get()) {
                    client.sendTextMessage(directive)
                    true
                } else {
                    false
                }
            },
            onExecuteStepTool = { toolName, toolArgs ->
                when {
                    toolRegistry.handles(toolName) -> toolRegistry.execute(
                        toolName = toolName,
                        args = toolArgs,
                        liveFrameSender = { jpeg ->
                            liveClient?.sendVideoFrame(jpeg, bypassCameraGate = true) ?: false
                        }
                    )
                    else -> toolsExecutor.execute(toolName, toolArgs)
                }
            }
        )

        val userTranscript = StringBuilder()
        val modelReply = StringBuilder()

        fun scheduleSilenceAutoClose(@Suppress("UNUSED_PARAMETER") delayMs: Long) {
            // Locked Full-Awake rule: Strictly NO auto-sleep!
            // Stay awake continuously until explicit sleep command ("so jao") or Close (X).
            silenceCloseJob?.cancel()
        }

        val audioEngine = LiveAudioEngine(
            context = this,
            onPcmCaptured = { pcm ->
                if (liveSetupReady.get()) {
                    liveClient?.sendAudioChunk(pcm)
                } else {
                    // Buffer up to ~2.5s of commands spoken right after "Hey Venom" while WebSocket connects
                    preReadyAudioBuffer.enqueue(pcm)
                }
            },
            onInputAmplitude = { amp ->
                if (!liveAiSpeaking.get()) {
                    VenomOverlayController.updateAudioLevel(amp)
                }
            },
            onOutputAmplitude = { amp ->
                if (liveAiSpeaking.get()) {
                    VenomOverlayController.updateAudioLevel(amp)
                }
            },
            onAudioEffectsStatus = { _, _, _, _ -> },
            onUserBargeIn = {
                liveAudioEngine?.flushPlayback()
            },
            onAudioError = { err ->
                WakeWordDebugTracker.updateStage("S10", DebugStageState.FAIL, "LiveAudioEngine error: $err")
            }
        )
        liveAudioEngine = audioEngine

        val client = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {
                connectTimeoutJob?.cancel()
                liveSetupReady.set(true)
                liveAiSpeaking.set(false)
                // Open mic immediately so direct commands ("Hey Venom, WhatsApp kholo") execute with zero delay!
                liveAudioEngine?.setMuted(false)
                // Flush pre-ready PCM frames captured during handshake in exact FIFO order
                val bufferedChunks = preReadyAudioBuffer.drainAll()
                var flushedCount = 0
                for (chunk in bufferedChunks) {
                    if (liveClient?.sendAudioChunk(chunk) == true) flushedCount++
                }
                if (flushedCount > 0) {
                    WakeWordDebugTracker.log("AUDIO", "Flushed $flushedCount pre-ready PCM chunks on setupComplete")
                }
                VenomOverlayController.setSessionPaused(false)
                VenomOverlayController.updateStage(
                    stage = OverlayStage.LISTENING,
                    statusText = "Listening..."
                )
                val visionNote = if (!isScreenLockedForVision) "screen_awareness=ON" else "voice_only_locked=ON"
                WakeWordDebugTracker.updateStage(
                    "S9",
                    DebugStageState.OK,
                    "Gemini Live connected (${handshakeLatencyMs}ms); full-awake ($visionNote)"
                )
                // Smart greeting: only greet if user stays silent for 750ms after wake word
                smartGreetingJob?.cancel()
                smartGreetingJob = serviceScope.launch {
                    delay(750L)
                    val userSpoke = synchronized(userTranscript) { userTranscript.isNotEmpty() }
                    if (!userSpoke && !isSleepingTransition.get() && !isPausedInOverlay.get() && liveSetupReady.get() && VenomOverlayController.isShowing()) {
                        liveAiSpeaking.set(true)
                        com.venomai.free.jarvishud.JarvisHudOverlayController.notifySpeechState(true)
                        VenomOverlayController.updateStage(
                            stage = OverlayStage.SPEAKING_GREETING,
                            statusText = "Haan bolo..."
                        )
                        val visionHint = com.venomai.free.data.tools.ScreenCaptureErrorHelper.buildGreetingVisionHint(
                            isScreenLocked = isScreenLockedForVision,
                            accessibilityRunning = com.venomai.free.data.tools.VenomAccessibilityService.isRunning(),
                            isScreenVisionBlocked = com.venomai.free.automation.ScreenVisionPrivacyGuard.isScreenVisionBlocked(),
                            blockSummary = com.venomai.free.automation.ScreenVisionPrivacyGuard.blockReasonMessage()
                        )
                        liveClient?.sendTextMessage(
                            com.venomai.free.brain.NaturalGreetingPolicy.buildWakeWordGreetingPrompt(visionHint)
                        )
                    }
                }
            }

            override fun onAudioChunkReceived(
                sessionId: Long,
                responseId: String,
                chunkIndex: Int,
                pcmBytes: ByteArray
            ) {
                liveAiSpeaking.set(true)
                if (isSleepingTransition.get()) {
                    sleepModelReplyStarted.set(true)
                    sleepGoodbyeAudioStarted.set(true)
                    sleepPromptFallbackJob?.cancel()
                    sleepPromptFallbackJob = null
                }
                liveAudioEngine?.enqueueOutputPcm(pcmBytes)
                scheduleSilenceAutoClose(20_000L)
            }

            override fun onInputTranscription(text: String) {
                val cleaned = text.trim()
                if (cleaned.isEmpty()) return
                synchronized(userTranscript) {
                    if (userTranscript.isNotEmpty() && !userTranscript.endsWith(" ")) {
                        userTranscript.append(" ")
                    }
                    userTranscript.append(cleaned)
                }
                val fullUser = synchronized(userTranscript) { userTranscript.toString().trim() }
                wakeLastRecordedUserTurn = fullUser
                WakeWordDebugTracker.updateStage("S10", DebugStageState.OK, "User: '${fullUser.take(60)}'")
                VenomOverlayController.updateStage(
                    stage = OverlayStage.LISTENING,
                    statusText = "Listening...",
                    transcriptText = fullUser
                )
                scheduleSilenceAutoClose((settings.wakePopupSilenceTimeoutSec.coerceIn(5, 20) + 5) * 1000L)

                smartGreetingJob?.cancel()
                if (com.venomai.free.jarvishud.JarvisHudFloatingLayoutHelper.isGhostUnlockVoiceCommand(fullUser) &&
                    com.venomai.free.jarvishud.JarvisHudOverlayController.isGhostPassThroughEnabled()
                ) {
                    com.venomai.free.jarvishud.JarvisHudOverlayController.setGhostPassThrough(this@WakeWordForegroundService, false)
                    WakeWordDebugTracker.log("HUD", "Unlocked HUD touch via voice command")
                }
                if (WakeWordMatcher.isVoiceCloseCommand(fullUser) && isSleepingTransition.compareAndSet(false, true)) {
                    initiateGracefulSleep(settings)
                }
                if (com.venomai.free.cursor.CursorPathPlanner.isEmergencyStopCommand(fullUser)) {
                    com.venomai.free.cursor.LiveCursorOverlayController.pauseFromEmergencyStop("Paused")
                }
            }

            override fun onOutputTranscription(text: String) {
                val cleaned = text.trim()
                if (cleaned.isEmpty()) return
                if (isSleepingTransition.get()) {
                    sleepModelReplyStarted.set(true)
                    sleepPromptFallbackJob?.cancel()
                    sleepPromptFallbackJob = null
                }
                synchronized(modelReply) {
                    if (modelReply.isNotEmpty() && !modelReply.endsWith(" ")) {
                        modelReply.append(" ")
                    }
                    modelReply.append(cleaned)
                }
                val fullReply = synchronized(modelReply) { modelReply.toString().trim() }
                WakeWordDebugTracker.updateStage("S11", DebugStageState.OK, "Gemini AI: '${fullReply.take(60)}'")
                VenomOverlayController.updateStage(
                    stage = OverlayStage.REPLYING,
                    statusText = "Venom AI",
                    replyText = fullReply
                )
                scheduleSilenceAutoClose(12_000L)
            }

            override fun onModelTextPart(text: String) {
                // Handled via onOutputTranscription for audio responses; fallback if text-only arrives
                if (text.isNotBlank() && modelReply.isEmpty()) {
                    onOutputTranscription(text)
                }
            }

            override fun onToolCalls(calls: List<LiveFunctionCall>) {
                if (calls.isEmpty()) return
                serviceScope.launch {
                    val isAdmin = isVerifiedSignedInAdmin()
                    val isPaid = isAdmin || isPaidUserPlan()
                    val firstCall = calls.first()
                    val firstRoute = com.venomai.free.guardian.routeToolToOverlayVisual(firstCall.name)
                    if (firstRoute == com.venomai.free.guardian.WakeWordToolVisualRoute.DEEP_SCAN_CARD) {
                        VenomOverlayController.setDeepScanCardVisible(true)
                    } else {
                        VenomOverlayController.setOverlayState(
                            OverlayState.Executing(
                                actionLabel = "Running ${firstCall.name}...",
                                statusText = "Executing..."
                            )
                        )
                    }
                    val responses = calls.mapIndexed { callIndex, call ->
                        val route = com.venomai.free.guardian.routeToolToOverlayVisual(call.name)
                        if (route == com.venomai.free.guardian.WakeWordToolVisualRoute.DEEP_SCAN_CARD) {
                            VenomOverlayController.setDeepScanCardVisible(true)
                            com.venomai.free.jarvishud.JarvisHudOverlayController.showDeepScanStarted(
                                context = this@WakeWordForegroundService,
                                isAppInForeground = false
                            )
                        }
                        val policyDecision = com.venomai.free.data.tools.ToolPolicyManager.checkToolAccessFromCache(
                            toolName = call.name,
                            overrideTier = if (isAdmin) PlanTier.MAX else null,
                            overrideOwnerBypass = if (isAdmin) true else null
                        )
                        val waitedMs = if (policyDecision.allowed) {
                            com.venomai.free.automation.TimedActionSchedulerEngine.pendingDelayGuard.awaitIfPending(
                                toolName = call.name,
                                rawUtterance = wakeLastRecordedUserTurn
                            )
                        } else 0L
                        if (waitedMs > 0L) {
                            WakeWordDebugTracker.log("DELAY", "Enforced ${waitedMs}ms monotonic wait before ${call.name}")
                        }
                        val res = if (!policyDecision.allowed) {
                            com.venomai.free.data.tools.ToolExecutionResult(
                                responseText = policyDecision.reason,
                                chatNotice = policyDecision.reason,
                                isError = true
                            )
                        } else try {
                            when {
                                call.name == "proactive_screen_companion" -> {
                                    val rawAction = call.args["action"]?.toString()?.trim('"')
                                    val resolvedAction = com.venomai.free.data.tools.ScreenVisionPolicyHelper.resolveAction(
                                        rawAction,
                                        wakeLastRecordedUserTurn
                                    )
                                    val companionRes = com.venomai.free.data.tools.ScreenVisionSessionBridge.handleWakeWordCompanionAction(
                                        context = this@WakeWordForegroundService,
                                        rawAction = rawAction,
                                        liveClient = liveClient,
                                        alreadyPrompted = promptedPermissionKeys,
                                        onStartCapture = {
                                            wakeVisionActive.set(true)
                                            wakeScreenVisionJob?.cancel()
                                            wakeScreenVisionJob = com.venomai.free.data.tools.ScreenVisionSessionBridge.startWakeWordCaptureLoop(
                                                context = this@WakeWordForegroundService,
                                                scope = serviceScope,
                                                getLiveClient = { liveClient },
                                                isVisionWanted = { wakeVisionActive.get() && sessionInProgress.get() },
                                                onLog = { msg -> WakeWordDebugTracker.log("VISION", msg) }
                                            )
                                        },
                                        onStopCapture = {
                                            wakeVisionActive.set(false)
                                            wakeScreenVisionJob?.cancel()
                                            wakeScreenVisionJob = null
                                        },
                                        onSleepRequested = {
                                            if (isSleepingTransition.compareAndSet(false, true)) {
                                                initiateGracefulSleep(settings)
                                            }
                                        },
                                        lastUserUtterance = wakeLastRecordedUserTurn
                                    )
                                    if (resolvedAction == com.venomai.free.data.tools.ScreenVisionVoiceAction.STOP_WATCHING) {
                                        liveAudioEngine?.setMuted(false)
                                        VenomOverlayController.updateStage(
                                            stage = OverlayStage.LISTENING,
                                            statusText = "Listening..."
                                        )
                                    }
                                    companionRes
                                }
                                call.name == "read_screen_tool" && !com.venomai.free.data.tools.VenomAccessibilityService.isRunning() -> {
                                    val opened = com.venomai.free.data.tools.ScreenVisionSessionBridge.launchAccessibilitySettingsOnce(
                                        this@WakeWordForegroundService,
                                        promptedPermissionKeys
                                    )
                                    val msg = if (opened) {
                                        "PERMISSION_REQUIRED: Screen reading needs Accessibility Service permission. I opened the settings screen once — politely ask the user to enable Venom Accessibility Service and try again. Do NOT say there is a system error."
                                    } else {
                                        "PERMISSION_REQUIRED: Screen reading needs Accessibility Service permission. Politely ask the user to enable Venom Accessibility Service in Android Settings first. Do NOT say there is a system error."
                                    }
                                    com.venomai.free.data.tools.ToolExecutionResult(msg, "Accessibility required", isError = false)
                                }
                                call.name == com.venomai.free.data.tools.DynamicToolGateway.TOOL_NAME -> {
                                    com.venomai.free.data.tools.DynamicToolGateway.execute(
                                        args = call.args,
                                        policyGate = { policyKey ->
                                            val dec = com.venomai.free.data.tools.ToolPolicyManager.checkToolAccessFromCache(
                                                toolName = policyKey,
                                                overrideTier = if (isAdmin) PlanTier.MAX else null,
                                                overrideOwnerBypass = if (isAdmin) true else null
                                            )
                                            if (dec.allowed) null else dec.reason
                                        },
                                        toolRunner = { canonicalName, parsedArgs ->
                                            when {
                                                OverlayAiToolHandler.handles(canonicalName) -> OverlayAiToolHandler.execute(
                                                    context = this@WakeWordForegroundService,
                                                    toolName = canonicalName,
                                                    args = parsedArgs,
                                                    isPaidPlan = isPaid
                                                )
                                                toolRegistry.handles(canonicalName) -> toolRegistry.execute(
                                                    toolName = canonicalName,
                                                    args = parsedArgs,
                                                    liveFrameSender = { jpeg ->
                                                        liveClient?.sendVideoFrame(jpeg, bypassCameraGate = true) ?: false
                                                    }
                                                )
                                                com.venomai.free.brain.tools.AppToolRegistry.isApprovedAppTool(canonicalName) ||
                                                    canonicalName == "set_ui_design_tool" || canonicalName == "auto_update_app" ||
                                                    canonicalName == "run_website" || canonicalName == "telegram_automation_gateway" ->
                                                    com.venomai.free.data.tools.ToolExecutionResult(
                                                        responseText = "$canonicalName requires the main Venom AI app screen to be open.",
                                                        chatNotice = "Open main app",
                                                        isError = true
                                                    )
                                                else -> toolsExecutor.execute(canonicalName, parsedArgs)
                                            }
                                        }
                                    )
                                }
                                OverlayAiToolHandler.handles(call.name) -> {
                                    OverlayAiToolHandler.execute(
                                        context = this@WakeWordForegroundService,
                                        toolName = call.name,
                                        args = call.args,
                                        isPaidPlan = isPaid
                                    )
                                }
                                toolRegistry.handles(call.name) -> {
                                    toolRegistry.execute(
                                        toolName = call.name,
                                        args = call.args,
                                        liveFrameSender = { jpeg ->
                                            liveClient?.sendVideoFrame(jpeg, bypassCameraGate = true) ?: false
                                        },
                                        visionFallbackAnalyzer = { jpeg ->
                                            val prefs = runCatching { SecurePreferences(this@WakeWordForegroundService) }.getOrNull()
                                            val configuredVision = runCatching { prefs?.loadChatVisionConfig() }.getOrNull()
                                            val fallbackConfig = when {
                                                configuredVision != null &&
                                                    configuredVision.hasApiKey() &&
                                                    configuredVision.effectiveModel().isNotBlank() -> configuredVision
                                                settings.apiKey.isNotBlank() -> {
                                                    val dynamicModel = com.venomai.free.data.chat.GeminiChatClient()
                                                        .fetchAvailableVisionModelId(settings.apiKey)
                                                    if (!dynamicModel.isNullOrBlank()) {
                                                        com.venomai.free.data.chat.ChatVisionConfig(
                                                            provider = com.venomai.free.data.chat.ChatVisionProviderType.GEMINI,
                                                            modelId = dynamicModel,
                                                            apiKey = settings.apiKey.trim()
                                                        )
                                                    } else null
                                                }
                                                else -> null
                                            }
                                            if (fallbackConfig == null) {
                                                android.util.Log.w("WakeWordService", "No configured or dynamically available vision model for fallback")
                                                null
                                            } else {
                                                val b64 = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP)
                                                val outcome = com.venomai.free.data.chat.ChatVisionClient().analyzeImages(
                                                    config = fallbackConfig,
                                                    userText = "Briefly describe what is currently shown on this Android phone screen (app, visible headings, and key items). Keep it concise and factual.",
                                                    attachments = listOf(
                                                        com.venomai.free.data.chat.ChatAttachment(
                                                            displayName = "screen.jpg",
                                                            mimeType = "image/jpeg",
                                                            base64Data = b64,
                                                            isImage = true,
                                                            sizeBytes = jpeg.size.toLong()
                                                        )
                                                    )
                                                )
                                                if (!outcome.replyText.isNullOrBlank()) {
                                                    Pair(outcome.replyText, outcome.modelUsed ?: fallbackConfig.effectiveModel())
                                                } else {
                                                    android.util.Log.w("WakeWordService", "Vision fallback returned error: ${outcome.errorMessage}")
                                                    null
                                                }
                                            }
                                        }
                                    )
                                }
                                else -> toolsExecutor.execute(call.name, call.args)
                            }
                        } catch (err: Throwable) {
                            android.util.Log.e("WakeWordService", "Tool exception in ${call.name}(${call.args})", err)
                            WakeWordDebugTracker.log("TOOL", "Exception in ${call.name}(${call.args}): ${err.javaClass.simpleName}: ${err.message}", isError = true)
                            com.venomai.free.data.tools.ToolExecutionResult(
                                responseText = "Tool '${call.name}' failed: ${err.javaClass.simpleName}: ${err.message ?: "unexpected error"}",
                                chatNotice = "${call.name} failed",
                                isError = true
                            )
                        }
                        WakeWordDebugTracker.log(
                            "TOOL",
                            "${call.name}(${call.args.toString().take(120)}) -> ${if (res.isError) "ERR" else "OK"}: ${res.responseText.take(140)}",
                            isError = res.isError
                        )
                        if (callIndex == 0 && !res.isError) {
                            val armedMs = com.venomai.free.automation.TimedActionSchedulerEngine.pendingDelayGuard.armAfterFirstStep(
                                rawUtterance = wakeLastRecordedUserTurn,
                                firstToolName = call.name
                            )
                            if (armedMs > 0L) {
                                WakeWordDebugTracker.log("DELAY", "Armed ${armedMs}ms follow-up wait after ${call.name}")
                            }
                        }
                        // Route rich visual results to floating HUD / Wake Word parity cards
                        val argMap = call.args.mapValues { (_, v) -> v.toString().trim('"') }
                        when (route) {
                            com.venomai.free.guardian.WakeWordToolVisualRoute.GAME_COACH_HUD -> {
                                val act = argMap["action"]?.lowercase().orEmpty()
                                com.venomai.free.jarvishud.JarvisHudOverlayController.setGhostPassThrough(
                                    this@WakeWordForegroundService,
                                    enabled = act != "stop"
                                )
                            }
                            com.venomai.free.guardian.WakeWordToolVisualRoute.DEEP_SCAN_CARD,
                            com.venomai.free.guardian.WakeWordToolVisualRoute.WEB_INTEL_HUD,
                            com.venomai.free.guardian.WakeWordToolVisualRoute.LOCATION_HUD,
                            com.venomai.free.guardian.WakeWordToolVisualRoute.FILE_VAULT_CARD -> {
                                com.venomai.free.jarvishud.JarvisHudOverlayController.showFromToolResult(
                                    context = this@WakeWordForegroundService,
                                    toolName = call.name,
                                    args = argMap,
                                    responseText = res.responseText,
                                    chatNotice = res.chatNotice,
                                    isError = res.isError,
                                    isAppInForeground = false
                                )
                            }
                            else -> Unit
                        }
                        Triple(call.id, call.name, res.responseText)
                    }
                    val sentOk = liveClient?.sendToolResponses(responses) ?: false
                    if (!sentOk) {
                        android.util.Log.w("WakeWordService", "sendToolResponses failed for ${responses.joinToString { it.second }}")
                        WakeWordDebugTracker.log("TOOL", "sendToolResponses returned false for ${responses.size} call(s)", isError = true)
                    }
                }
            }

            override fun onGroundingMetadata(searchQueries: List<String>, sources: List<SearchSourceLink>) {
                val summary = synchronized(modelReply) { modelReply.toString().trim() }
                com.venomai.free.jarvishud.JarvisHudOverlayController.showFromWebGrounding(
                    context = this@WakeWordForegroundService,
                    searchQueries = searchQueries,
                    sources = sources,
                    summaryText = summary,
                    isAppInForeground = false
                )
            }

            override fun onInterrupted(sessionId: Long, responseId: String?) {
                liveAiSpeaking.set(false)
                com.venomai.free.jarvishud.JarvisHudOverlayController.notifySpeechState(false)
                liveAudioEngine?.flushPlayback()
            }

            override fun onTurnComplete(sessionId: Long, responseId: String?) {
                val turn = liveTurnCount.incrementAndGet()
                liveAiSpeaking.set(false)
                com.venomai.free.jarvishud.JarvisHudOverlayController.notifySpeechState(false)

                // If user asked Venom to sleep, ignore any stale onTurnComplete arriving BEFORE goodbye reply starts!
                if (isSleepingTransition.get()) {
                    if (!sleepModelReplyStarted.get() && !sleepGoodbyeAudioStarted.get()) {
                        WakeWordDebugTracker.log("SLEEP", "Ignoring stale onTurnComplete before goodbye reply started")
                        return
                    }
                    sleepPromptFallbackJob?.cancel()
                    sleepPromptFallbackJob = null
                    sleepTimeoutJob?.cancel()
                    sleepTimeoutJob = null
                    serviceScope.launch {
                        // Allow PCM speaker buffer to drain so full goodbye line is heard clearly
                        delay(650L)
                        if (settings.wakeActivationSoundEnabled) {
                            playActivationBeep()
                        }
                        com.venomai.free.guardian.GameCoachVisionEngine.stopWatching("Stopped on sleep command")
                        VenomOverlayController.dismiss("voice_sleep_command")
                    }
                    return
                }

                synchronized(userTranscript) { userTranscript.clear() }
                val completedUserText = wakeLastRecordedUserTurn
                if (completedUserText.isNotBlank()) {
                    recordWakeTurn(wakeSessionId, wakeAccountKey, "USER", completedUserText, settings.apiKey)
                    wakeLastRecordedUserTurn = ""
                }
                val completedModelText = synchronized(modelReply) {
                    val t = modelReply.toString().trim()
                    modelReply.clear()
                    t
                }
                if (completedModelText.isNotBlank()) {
                    recordWakeTurn(wakeSessionId, wakeAccountKey, "VENOM", completedModelText, settings.apiKey)
                }
                if (!isPausedInOverlay.get()) {
                    liveAudioEngine?.setMuted(false)
                    WakeWordDebugTracker.updateStage("S10", DebugStageState.ACTIVE, "Awake & listening (turn $turn)")
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.LISTENING,
                        statusText = "Listening..."
                    )
                    // Drain latest coalesced Deep Scan milestone narration if idle & unmuted
                    val pendingStage = deepScanNarrationCoalescer.drainPendingIfIdle(
                        isSpeaking = false,
                        isMuted = com.venomai.free.guardian.DeepPhoneScannerEngine.progressFlow.value.narrationMuted
                    )
                    if (pendingStage != null && liveSetupReady.get()) {
                        liveAiSpeaking.set(true)
                        liveClient?.sendTextMessage(
                            com.venomai.free.guardian.DeepScanNarrationCoalescer.buildDynamicNarrationPrompt(pendingStage)
                        )
                    }
                }
            }

            override fun onDisconnected(code: Int, reason: String) {
                connectTimeoutJob?.cancel()
                WakeWordDebugTracker.log("LIVE", "GeminiLive disconnected ($code: $reason)")
                if (!VenomOverlayController.isShowing() || !sessionInProgress.get()) return
                if (!liveSetupReady.get() && !triedFallback) {
                    triedFallback = true
                    WakeWordDebugTracker.log("LIVE", "Retrying overlay Gemini Live with fallback model...")
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.LISTENING,
                        statusText = "Reconnecting..."
                    )
                    serviceScope.launch {
                        delay(300L)
                        if (VenomOverlayController.isShowing() && sessionInProgress.get()) {
                            val fallbackModel = com.venomai.free.data.live.GeminiLiveModelCatalog.preferredFallback(settings.modelId)
                            val fallbackSettings = settings.copy(modelId = fallbackModel)
                            startRealGeminiLiveOverlaySession(fallbackSettings, isFallbackRetry = true)
                        }
                    }
                    return
                }
                // Keep overlay open with Retry button instead of abruptly closing!
                silenceCloseJob?.cancel()
                VenomOverlayController.updateStage(
                    stage = OverlayStage.ERROR,
                    statusText = "Connection lost — tap Retry",
                    replyText = reason.ifBlank { "Gemini Live disconnected ($code)" }
                )
            }

            override fun onError(message: String) {
                connectTimeoutJob?.cancel()
                WakeWordDebugTracker.updateStage("S11", DebugStageState.FAIL, "GeminiLive error: $message")
                if (!liveSetupReady.get() && !triedFallback && VenomOverlayController.isShowing() && sessionInProgress.get()) {
                    triedFallback = true
                    VenomOverlayController.updateStage(
                        stage = OverlayStage.LISTENING,
                        statusText = "Reconnecting..."
                    )
                    serviceScope.launch {
                        delay(300L)
                        if (VenomOverlayController.isShowing() && sessionInProgress.get()) {
                            val fallbackModel = com.venomai.free.data.live.GeminiLiveModelCatalog.preferredFallback(settings.modelId)
                            val fallbackSettings = settings.copy(modelId = fallbackModel)
                            startRealGeminiLiveOverlaySession(fallbackSettings, isFallbackRetry = true)
                        }
                    }
                    return
                }
                // Keep overlay open with Retry button instead of auto-closing!
                silenceCloseJob?.cancel()
                VenomOverlayController.updateStage(
                    stage = OverlayStage.ERROR,
                    statusText = "Network error — tap Retry",
                    replyText = message
                )
            }
        })
        liveClient = client
        // Auto-activate Screen Vision + 4-side neon edge glow on every Hey Venom wake word (respects privacy guard)
        if (!com.venomai.free.automation.ScreenVisionPrivacyGuard.isScreenVisionBlocked()) {
            wakeVisionActive.set(true)
            wakeScreenVisionJob?.cancel()
            wakeScreenVisionJob = com.venomai.free.data.tools.ScreenVisionSessionBridge.startWakeWordCaptureLoop(
                context = this@WakeWordForegroundService,
                scope = serviceScope,
                getLiveClient = { liveClient },
                isVisionWanted = { wakeVisionActive.get() && sessionInProgress.get() },
                onLog = { msg -> WakeWordDebugTracker.log("VISION", msg) }
            )
        }

        // Start mic immediately for full-awake low-latency command capture
        audioEngine.start(
            loudspeakerEnabled = settings.loudspeakerEnabled,
            micGainBoostEnabled = settings.micGainBoostEnabled,
            bargeInEnabled = settings.bargeInEnabled
        )
        audioEngine.setMuted(false)

        // Safety timeout if WebSocket setup hangs (show Retry instead of closing sheet)
        connectTimeoutJob = serviceScope.launch {
            delay(12_000L)
            if (!liveSetupReady.get() && VenomOverlayController.isShowing()) {
                WakeWordDebugTracker.updateStage("S9", DebugStageState.FAIL, "Gemini Live setup timeout (12s)")
                VenomOverlayController.updateStage(
                    stage = OverlayStage.ERROR,
                    statusText = "Connection timed out — tap Retry"
                )
            }
        }

        val prefs = try { SecurePreferences(this) } catch (_: Throwable) { null }
        acquireBoundedLiveWakeLock()
        startDeepScanNarrationCollector()
        val compactRecall = if (settings.crossSessionRecallEnabled) {
            wakeMemoryStore.buildCompactRecallContext(
                accountKey = wakeAccountKey,
                activeSessionId = wakeSessionId
            )
        } else ""
        client.connect(
            settings = settings,
            memories = memories,
            userProfile = prefs?.loadUserProfile() ?: com.venomai.free.data.model.UserPersonalProfile(),
            customInstructions = prefs?.loadCustomInstructions() ?: com.venomai.free.data.model.GlobalCustomInstructionsConfig(),
            girlfriendMode = prefs?.loadGirlfriendMode() ?: com.venomai.free.data.model.GirlfriendModeConfig(),
            licenseState = resolveEffectiveLicenseState(prefs),
            includeGoogleSearch = com.venomai.free.data.tools.ScreenVisionPolicyHelper.shouldEnableGoogleSearch(isFallbackRetry),
            pastSessionsDigest = compactRecall
        )
    }

    private fun currentVerifiedAdminUser(): com.venomai.free.auth.VenomAuthUser? {
        return try {
            val fbUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser ?: return null
            val mapped = com.venomai.free.auth.VenomAuthUser(
                uid = fbUser.uid,
                email = fbUser.email.orEmpty(),
                displayName = fbUser.displayName.orEmpty(),
                photoUrl = fbUser.photoUrl?.toString().orEmpty()
            )
            if (com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(mapped)) mapped else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun isVerifiedSignedInAdmin(): Boolean = currentVerifiedAdminUser() != null

    private suspend fun executeWakeWordAdminTool(
        name: String,
        args: kotlinx.serialization.json.JsonObject,
        settings: com.venomai.free.data.model.VenomSettings,
        memories: List<com.venomai.free.data.model.MemoryEntry>
    ): com.venomai.free.data.tools.ToolExecutionResult {
        val adminUser = currentVerifiedAdminUser()
            ?: return com.venomai.free.data.tools.ToolExecutionResult(
                responseText = "Access denied: This exclusive Admin tool is only unlocked for the verified Master Admin account.",
                chatNotice = "Admin access required",
                isError = true
            )
        val licenseState = com.venomai.free.auth.MasterAdminConfig.buildMasterAdminLicenseState(adminUser)
        val labStore = com.venomai.free.auth.AdminLabStore(this)
        val labConfig = labStore.loadConfig()
        val previewMode = com.venomai.free.auth.AdminPlanPreviewMode.ADMIN
        val state = com.venomai.free.data.model.VenomUiState(
            settings = settings,
            licenseState = licenseState,
            memories = memories
        )
        val tokenBudget = com.venomai.free.auth.PromptTokenBudgetSnapshot()
        return when (name) {
            "admin_system_audit" -> {
                val report = com.venomai.free.brain.AdminSystemAdvisor.buildFullSystemAuditReport(
                    context = this,
                    state = state,
                    chatSessionsCount = 0,
                    labConfig = labConfig,
                    previewMode = previewMode,
                    tokenBudget = tokenBudget
                )
                com.venomai.free.data.tools.ToolExecutionResult(report, "Completed Admin System Audit")
            }
            "admin_inspect_logs" -> {
                val filter = args["filter"]?.toString()?.trim('"').orEmpty()
                val limit = args["limit"]?.toString()?.trim('"')?.toIntOrNull() ?: 15
                val report = com.venomai.free.brain.AdminSystemAdvisor.buildFilteredLogsReport(state, filter, limit)
                com.venomai.free.data.tools.ToolExecutionResult(report, "Inspected Admin logs (${filter.ifBlank { "all" }})")
            }
            "admin_user_plan_inspector" -> {
                val rtdbRepo = com.venomai.free.data.remote.FirebaseRtdbRepository(applicationContext)
                val liveStats = runCatching { rtdbRepo.fetchLiveAdminStats() }.getOrNull()
                val report = com.venomai.free.brain.AdminSystemAdvisor.buildPlanInspectorReport(
                    state = state,
                    previewMode = previewMode,
                    liveStats = liveStats
                )
                com.venomai.free.data.tools.ToolExecutionResult(report, "Inspected live RTDB stats & plans")
            }
            "admin_export_diagnostics" -> {
                val json = com.venomai.free.brain.AdminSystemAdvisor.buildExportDiagnosticsJson(
                    context = this,
                    state = state,
                    chatSessionsCount = 0,
                    labConfig = labConfig,
                    previewMode = previewMode,
                    tokenBudget = tokenBudget
                )
                com.venomai.free.data.tools.ToolExecutionResult(json, "Exported redacted diagnostics JSON")
            }
            "admin_feature_lab" -> {
                val action = args["action"]?.toString()?.trim('"')?.trim()?.lowercase().orEmpty()
                val value = args["value"]?.toString()?.trim('"')?.trim().orEmpty()
                when (action) {
                    "set_verbose_logging" -> {
                        val enabled = value.equals("true", ignoreCase = true) || value.equals("on", ignoreCase = true)
                        labStore.saveConfig(labConfig.copy(verboseDebugLogging = enabled))
                        com.venomai.free.data.tools.ToolExecutionResult("Verbose debug logging set to $enabled.", "Verbose logging: $enabled")
                    }
                    "add_roadmap_idea", "add_roadmap" -> {
                        if (value.isBlank()) {
                            com.venomai.free.data.tools.ToolExecutionResult("Please provide a title in 'value' for the roadmap idea.", "Missing roadmap title", isError = true)
                        } else {
                            labStore.addRoadmapItem(value)
                            com.venomai.free.data.tools.ToolExecutionResult("Saved '$value' to local Admin App Improvement Roadmap.", "Saved to Admin Roadmap")
                        }
                    }
                    "open_admin_center", "open", "open_command_center" -> {
                        com.venomai.free.data.tools.ToolExecutionResult(
                            "Admin Command Center is available in the main Venom AI app.",
                            "Open main app for Admin UI"
                        )
                    }
                    else -> {
                        val status = "Admin Lab Status: PlanPreview=${previewMode.label} | VerboseLog=${labConfig.verboseDebugLogging} | LiveModelOverride='${labConfig.customLiveModelOverride.ifBlank { "none" }}' | ChatModelOverride='${labConfig.customChatModelOverride.ifBlank { "none" }}' | PendingRoadmapItems=${labStore.loadRoadmap().count { !it.done }}"
                        com.venomai.free.data.tools.ToolExecutionResult(status, "Checked Admin Lab status")
                    }
                }
            }
            else -> com.venomai.free.data.tools.ToolExecutionResult("Unknown admin tool: $name", "Unknown admin tool", isError = true)
        }
    }

    private fun resolveEffectiveLicenseState(prefs: SecurePreferences?): com.venomai.free.data.model.CustomerLicenseState {
        val adminUser = currentVerifiedAdminUser()
        if (adminUser != null) {
            return com.venomai.free.auth.MasterAdminConfig.buildMasterAdminLicenseState(adminUser)
        }
        return prefs?.loadCustomerLicenseState() ?: com.venomai.free.data.model.CustomerLicenseState()
    }

    private fun isPaidUserPlan(): Boolean {
        return try {
            val lic = resolveEffectiveLicenseState(SecurePreferences(this))
            PlanEntitlementEngine.resolve(lic, isVerifiedAdmin = isVerifiedSignedInAdmin()).effectivePlan != PlanTier.FREE
        } catch (_: Throwable) {
            isVerifiedSignedInAdmin()
        }
    }

    private fun setPersistentWakeLock(acquire: Boolean, refreshNotif: Boolean = true) {
        try {
            if (acquire) {
                val pm = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager ?: return
                val wl = persistentWakeLock ?: pm.newWakeLock(
                    android.os.PowerManager.PARTIAL_WAKE_LOCK,
                    "VenomAI:TermuxStyleWakeLock"
                ).apply {
                    setReferenceCounted(false)
                    persistentWakeLock = this
                }
                if (!wl.isHeld) {
                    wl.acquire() // Explicit user-controlled persistent lock (like Termux)
                }
                isPersistentWakeLockHeld.set(true)
                currentNotifText = "WakeLock held • Listening for Hey Venom"
                WakeWordDebugTracker.log("WAKELOCK", "Persistent WakeLock acquired (Termux mode)")
            } else {
                persistentWakeLock?.let { if (it.isHeld) it.release() }
                persistentWakeLock = null
                isPersistentWakeLockHeld.set(false)
                currentNotifText = "Listening for Hey Venom"
                WakeWordDebugTracker.log("WAKELOCK", "Persistent WakeLock released")
            }
            WakeWordServiceBus.update { it.copy(isWakeLockHeld = isPersistentWakeLockHeld.get()) }
            if (refreshNotif) updateNotification(currentNotifText)
        } catch (err: Throwable) {
            WakeWordDebugTracker.log("WAKELOCK", "WakeLock toggle error: ${err.message}", isError = true)
        }
    }

    private fun acquireBoundedLiveWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager ?: return
            val wl = liveWakeLock ?: pm.newWakeLock(
                android.os.PowerManager.PARTIAL_WAKE_LOCK,
                "VenomAI:LiveVoiceWakeLock"
            ).apply {
                setReferenceCounted(false)
                liveWakeLock = this
            }
            if (!wl.isHeld) {
                wl.acquire(10 * 60 * 1000L) // Safe bounded 10-minute max hold
            }
        } catch (_: Throwable) {
            // Best-effort wake lock; never crash service
        }
    }

    private fun releaseLiveWakeLock() {
        try {
            liveWakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
        } finally {
            liveWakeLock = null
        }
    }

    private fun pauseActiveLiveSessionInOverlay() {
        isPausedInOverlay.set(true)
        isSleepingTransition.set(false)
        sleepGoodbyeAudioStarted.set(false)
        sleepModelReplyStarted.set(false)
        smartGreetingJob?.cancel()
        smartGreetingJob = null
        sleepPromptFallbackJob?.cancel()
        sleepPromptFallbackJob = null
        sleepTimeoutJob?.cancel()
        sleepTimeoutJob = null
        teardownLiveSession()
        VenomOverlayController.setSessionPaused(true)
        VenomOverlayController.setOverlayState(OverlayState.Idle)
        WakeWordDebugTracker.log("OVERLAY", "Session paused in overlay (kept visible in Standby)")
    }

    private fun initiateGracefulSleep(settings: com.venomai.free.data.model.VenomSettings) {
        smartGreetingJob?.cancel()
        smartGreetingJob = null
        sleepPromptFallbackJob?.cancel()
        sleepPromptFallbackJob = null
        sleepGoodbyeAudioStarted.set(false)
        sleepModelReplyStarted.set(false)
        liveAudioEngine?.setMuted(true)
        liveAiSpeaking.set(true)

        VenomOverlayController.updateStage(
            stage = OverlayStage.REPLYING,
            statusText = "Going to sleep..."
        )
        val wakeSid = activeWakeSessionId
        val sleepUserTurn = wakeLastRecordedUserTurn
        if (wakeSid.isNotBlank() && sleepUserTurn.isNotBlank()) {
            recordWakeTurn(wakeSid, resolveWakeSessionAccountKey(), "USER", sleepUserTurn, settings.apiKey)
            wakeLastRecordedUserTurn = ""
        }
        WakeWordDebugTracker.log("SLEEP", "Graceful sleep requested (mic muted, letting Gemini Live finish naturally)")

        val client = liveClient
        if (client != null && liveSetupReady.get()) {
            // ONLY if NO model audio/output chunk arrives within 1,000ms, send ONE natural non-hardcoded prompt
            sleepPromptFallbackJob = serviceScope.launch {
                delay(1_000L)
                if (isSleepingTransition.get() && !sleepModelReplyStarted.get() && !sleepGoodbyeAudioStarted.get()) {
                    WakeWordDebugTracker.log("SLEEP", "No Live reply in 1s -> sending single natural sleep prompt")
                    client.sendTextMessage(
                        "The user asked you to go to sleep. Say a brief, warm, natural goodbye in one short line matching your active mood, voice, and memory about the user — vary your wording naturally."
                    )
                }
            }
            // Safety fallback so sleep never hangs if onTurnComplete doesn't arrive
            sleepTimeoutJob?.cancel()
            sleepTimeoutJob = serviceScope.launch {
                delay(7_500L)
                if (isSleepingTransition.get()) {
                    if (settings.wakeActivationSoundEnabled) {
                        playActivationBeep()
                    }
                    com.venomai.free.guardian.GameCoachVisionEngine.stopWatching("Stopped on sleep timeout")
                    VenomOverlayController.dismiss("voice_sleep_timeout")
                }
            }
        } else {
            com.venomai.free.guardian.GameCoachVisionEngine.stopWatching("Stopped on sleep command")
            VenomOverlayController.dismiss("voice_sleep_command")
        }
    }

    private fun startDeepScanNarrationCollector() {
        deepScanNarrationJob?.cancel()
        deepScanNarrationCoalescer.clear()
        deepScanNarrationJob = serviceScope.launch {
            com.venomai.free.guardian.DeepPhoneScannerEngine.stageEvents.collect { event ->
                // Always push real-time progress to the floating JARVIS HUD card
                com.venomai.free.jarvishud.JarvisHudOverlayController.updateDeepScanProgress(
                    context = this@WakeWordForegroundService,
                    event = event,
                    isAppInForeground = false
                )
                val isMuted = com.venomai.free.guardian.DeepPhoneScannerEngine.progressFlow.value.narrationMuted
                if (!liveSetupReady.get() || isSleepingTransition.get() || isPausedInOverlay.get()) return@collect
                val toSpeak = deepScanNarrationCoalescer.submit(
                    event = event,
                    isSpeaking = liveAiSpeaking.get(),
                    isMuted = isMuted
                ) ?: return@collect
                liveAiSpeaking.set(true)
                com.venomai.free.jarvishud.JarvisHudOverlayController.notifySpeechState(true)
                liveClient?.sendTextMessage(
                    com.venomai.free.guardian.DeepScanNarrationCoalescer.buildDynamicNarrationPrompt(toSpeak)
                )
            }
        }
    }

    private fun resolveWakeSessionAccountKey(): String {
        val uid = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        return com.venomai.free.data.memory.SessionMemoryStore.resolveAccountKey(uid)
    }

    private fun recordWakeTurn(sessionId: String, accountKey: String, role: String, text: String, @Suppress("UNUSED_PARAMETER") apiKey: String) {
        if (sessionId.isBlank() || text.isBlank()) return
        val store = com.venomai.free.data.memory.SessionMemoryStore.getInstance(this)
        val isAdmin = isVerifiedSignedInAdmin()
        val tier = try {
            PlanEntitlementEngine.resolve(resolveEffectiveLicenseState(SecurePreferences(this)), isVerifiedAdmin = isAdmin).effectivePlan
        } catch (_: Throwable) { PlanTier.FREE }
        serviceScope.launch(Dispatchers.IO) {
            val updated = store.recordTurn(
                sessionId = sessionId,
                accountKey = accountKey,
                mode = com.venomai.free.data.memory.SessionMode.WAKE_WORD,
                role = role,
                rawText = text
            ) ?: return@launch
            if (store.shouldTriggerRollingSummary(sessionId, accountKey)) {
                val (summary, facts) = com.venomai.free.data.memory.SessionSummaryEngine.summarizeWithFallback(
                    turns = updated.turns,
                    previousSummary = updated.rollingSummary,
                    existingFacts = updated.keyFacts
                )
                store.updateSummaryAndFacts(
                    sessionId = sessionId,
                    accountKey = accountKey,
                    summary = summary,
                    keyFacts = facts,
                    tier = tier,
                    isAdminUnlimited = isAdmin
                )
            }
        }
    }

    private fun finalizeWakeSession(sessionId: String, accountKey: String) {
        val store = com.venomai.free.data.memory.SessionMemoryStore.getInstance(this)
        if (!store.claimFinalization(sessionId, accountKey)) return
        val isAdmin = isVerifiedSignedInAdmin()
        val tier = try {
            PlanEntitlementEngine.resolve(resolveEffectiveLicenseState(SecurePreferences(this)), isVerifiedAdmin = isAdmin).effectivePlan
        } catch (_: Throwable) { PlanTier.FREE }
        serviceScope.launch(Dispatchers.IO) {
            val existing = store.getSession(sessionId, accountKey) ?: return@launch
            if (existing.turns.isEmpty()) return@launch
            val (summary, facts) = com.venomai.free.data.memory.SessionSummaryEngine.summarizeWithFallback(
                turns = existing.turns,
                previousSummary = existing.rollingSummary,
                existingFacts = existing.keyFacts
            )
            store.updateSummaryAndFacts(
                sessionId = sessionId,
                accountKey = accountKey,
                summary = summary,
                keyFacts = facts,
                endedAtMs = System.currentTimeMillis(),
                tier = tier,
                isAdminUnlimited = isAdmin
            )
        }
    }

    private fun teardownLiveSession() {
        val finishingWakeId = activeWakeSessionId
        activeWakeSessionId = ""
        if (finishingWakeId.isNotBlank()) {
            finalizeWakeSession(finishingWakeId, resolveWakeSessionAccountKey())
        }
        deepScanNarrationJob?.cancel()
        deepScanNarrationJob = null
        deepScanNarrationCoalescer.clear()
        releaseLiveWakeLock()
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        silenceCloseJob?.cancel()
        silenceCloseJob = null
        smartGreetingJob?.cancel()
        smartGreetingJob = null
        sleepPromptFallbackJob?.cancel()
        sleepPromptFallbackJob = null
        sleepTimeoutJob?.cancel()
        sleepTimeoutJob = null
        wakeVisionActive.set(false)
        wakeScreenVisionJob?.cancel()
        wakeScreenVisionJob = null
        com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
        preReadyAudioBuffer.clear()
        promptedPermissionKeys.clear()
        liveSetupReady.set(false)
        liveAiSpeaking.set(false)
        try { liveClient?.disconnect() } catch (_: Throwable) {}
        liveClient = null
        try { liveAudioEngine?.stop() } catch (_: Throwable) {}
        liveAudioEngine = null
    }

    private fun finishSessionAndResumeWakeWord() {
        VenomAssistantBridge.sessionActiveFlag.set(false)
        sessionInProgress.set(false)
        wakeWordEngine?.suppressWakeFor(maxOf(WakeWordMatcher.POST_CLOSE_SUPPRESS_MS, 3500L))

        serviceScope.launch {
            delay(450L)
            val latest = try { SecurePreferences(this@WakeWordForegroundService).loadSettings() } catch (_: Throwable) { null }
            if (!isExplicitStop &&
                !isScreenPaused &&
                !isOtherAppMicPaused &&
                !isManuallyMicPaused &&
                latest?.wakeWordEnabled == true &&
                latest.wakeWordBackgroundEnabled &&
                !VenomAssistantBridge.sessionActiveFlag.get() &&
                !sessionInProgress.get()
            ) {
                currentNotifText = "Listening for Hey Venom"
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

        val toggleMicIntent = Intent(this, WakeWordForegroundService::class.java).apply {
            action = ACTION_TOGGLE_MANUAL_MIC_PAUSE
        }
        val toggleMicPending = PendingIntent.getService(
            this,
            202,
            toggleMicIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleIcon = if (isManuallyMicPaused) R.drawable.ic_mic else R.drawable.ic_mic_off
        val toggleLabel = if (isManuallyMicPaused) "Resume Mic" else "Pause Mic"

        val isGhostLocked = com.venomai.free.jarvishud.JarvisHudOverlayController.isGhostPassThroughEnabled()
        val middleActionIntent = Intent(this, WakeWordForegroundService::class.java).apply {
            action = if (isGhostLocked) ACTION_UNLOCK_HUD_TOUCH else ACTION_TOGGLE_WAKELOCK
        }
        val middlePending = PendingIntent.getService(
            this,
            203,
            middleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val middleIcon = when {
            isGhostLocked -> R.drawable.ic_eye
            isPersistentWakeLockHeld.get() -> R.drawable.ic_shield
            else -> R.drawable.ic_bolt
        }
        val middleLabel = when {
            isGhostLocked -> "Unlock HUD"
            isPersistentWakeLockHeld.get() -> "Release Lock"
            else -> "Wake Lock"
        }
        return NotificationCompat.Builder(this, VenomApplication.CHANNEL_LIVE_VOICE)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle("${DeveloperIdentity.APP_NAME} • Hey Venom")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(toggleIcon, toggleLabel, toggleMicPending)
            .addAction(middleIcon, middleLabel, middlePending)
            .addAction(R.drawable.ic_close, "Stop", stopPending)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        wakeVisionActive.set(false)
        wakeScreenVisionJob?.cancel()
        wakeScreenVisionJob = null
        try {
            com.venomai.free.data.tools.ScreenVisionSessionBridge.autoPauseForPrivacyOrLock(liveClient)
        } catch (_: Throwable) {}
        try {
            com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
            com.venomai.free.cursor.LiveCursorMissionPopupController.release()
            com.venomai.free.cursor.LiveCursorOverlayController.release()
        } catch (_: Throwable) {}
        super.onTaskRemoved(rootIntent)
        val settings = try { SecurePreferences(this).loadSettings() } catch (_: Throwable) { null }
        if (!isExplicitStop && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled) {
            scheduleRestartAlarm(this, delayMs = 650L)
        }
    }

    override fun onDestroy() {
        unregisterMicCoexistenceGuard()
        try { unregisterReceiver(screenReceiver) } catch (_: Throwable) {}
        val settings = try { SecurePreferences(this).loadSettings() } catch (_: Throwable) { null }
        if (!isExplicitStop && settings?.wakeWordEnabled == true && settings.wakeWordBackgroundEnabled) {
            scheduleRestartAlarm(this, delayMs = 900L)
        }
        setPersistentWakeLock(false, refreshNotif = false)
        teardownLiveSession()
        com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
        com.venomai.free.cursor.LiveCursorMissionPopupController.release()
        com.venomai.free.cursor.LiveCursorOverlayController.release()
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
        private const val NOTIFICATION_ID = com.venomai.free.VenomApplication.UNIFIED_FOREGROUND_NOTIFICATION_ID
        const val ACTION_START_WAKE_WORD = "com.venomai.free.wakeword.ACTION_START"
        const val ACTION_PAUSE_FOR_LIVE = "com.venomai.free.wakeword.ACTION_PAUSE_FOR_LIVE"
        const val ACTION_TOGGLE_MANUAL_MIC_PAUSE = "com.venomai.free.wakeword.ACTION_TOGGLE_MANUAL_MIC_PAUSE"
        const val ACTION_UNLOCK_HUD_TOUCH = "com.venomai.free.wakeword.ACTION_UNLOCK_HUD_TOUCH"
        const val ACTION_TOGGLE_WAKELOCK = "com.venomai.free.wakeword.ACTION_TOGGLE_WAKELOCK"
        const val ACTION_ACQUIRE_WAKELOCK = "com.venomai.free.wakeword.ACTION_ACQUIRE_WAKELOCK"
        const val ACTION_RELEASE_WAKELOCK = "com.venomai.free.wakeword.ACTION_RELEASE_WAKELOCK"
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

        fun toggleManualMicPause(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_TOGGLE_MANUAL_MIC_PAUSE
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
