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
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import com.venomai.free.VenomApplication
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.assistant.VenomAssistantBridge
import com.venomai.free.data.storage.SecurePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
 * - Survives app close & swipe-kill (via START_STICKY + onTaskRemoved AlarmManager restart).
 * - Stops ONLY when the user explicitly turns Wake Word OFF or taps Stop in notification.
 * - Immediately releases AudioRecord (<20ms) on "Hey Venom", plays chime, shows Gemini-style
 *   floating Wake Popup over any app, and launches Gemini Live / Assistant handoff.
 */
class WakeWordForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeWordEngine: VoskWakeWordEngine? = null

    @Volatile private var cachedModelDir: File? = null
    @Volatile private var isExplicitStop = false
    @Volatile private var isStartingModel = false
    @Volatile private var currentNotifText = "Listening offline for 'Hey Venom'"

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
        currentNotifText = if (VenomAssistantBridge.sessionActiveFlag.get()) {
            "Paused during Gemini Live"
        } else {
            "Listening offline for 'Hey Venom'"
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

        if (VenomAssistantBridge.sessionActiveFlag.get()) {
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
                    WakeWordListeningStatus.LISTENING -> "Listening offline for 'Hey Venom'"
                    WakeWordListeningStatus.LOADING_MODEL -> "Loading offline Vosk model..."
                    WakeWordListeningStatus.PAUSED_FOR_LIVE -> "Paused during Gemini Live"
                    WakeWordListeningStatus.ERROR -> "Wake word error — tap to open"
                    else -> "Wake word standby"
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
                val sens = runCatching { SecurePreferences(this).loadSettings().wakeSensitivity }.getOrNull()
                WakeSensitivity.fromId(sens).rmsThreshold
            }
        ).also { wakeWordEngine = it }

        if (engine.isListening()) return
        if (isStartingModel) return
        isStartingModel = true

        serviceScope.launch {
            try {
                val dir = cachedModelDir ?: VoskModelManager.ensureModelReady(this@WakeWordForegroundService).modelDir
                cachedModelDir = dir
                if (dir == null) {
                    WakeWordServiceBus.update {
                        it.copy(
                            listeningStatus = WakeWordListeningStatus.ERROR,
                            lastError = "Vosk offline model not found. Open Settings → Voice to download."
                        )
                    }
                    return@launch
                }
                if (!isExplicitStop && !VenomAssistantBridge.sessionActiveFlag.get()) {
                    engine.startListening(dir, isTest = false)
                }
            } finally {
                isStartingModel = false
            }
        }
    }

    private fun handleServiceWakeDetected(phrase: String) {
        if (VenomAssistantBridge.sessionActiveFlag.get()) return
        val settings = runCatching { SecurePreferences(this).loadSettings() }.getOrNull() ?: return
        val now = System.currentTimeMillis()

        if (settings.wakeActivationSoundEnabled) {
            playActivationBeep()
        }

        WakeWordServiceBus.update {
            it.copy(
                listeningStatus = WakeWordListeningStatus.PAUSED_FOR_LIVE,
                lastDetectedPhrase = phrase,
                lastWakeAtMs = now,
                lastError = ""
            )
        }
        currentNotifText = "Waking Venom Ai..."
        updateNotification(currentNotifText)

        // Show Gemini-style floating Wake Popup over any app if Overlay permission is granted
        val overlayShown = if (VenomOverlayController.canShowOverlay(this)) {
            VenomOverlayController.show(
                context = applicationContext,
                initialStatus = "I'm listening...",
                animate = settings.wakePopupAnimationEnabled,
                silenceTimeoutSec = settings.wakePopupSilenceTimeoutSec,
                onDismissed = { reason ->
                    wakeWordEngine?.suppressWakeFor(WakeWordMatcher.POST_CLOSE_SUPPRESS_MS)
                    if (reason == "manual_close" || reason == "silence_timeout") {
                        VenomAssistantBridge.onStopAssistantSession?.invoke(reason)
                    }
                    val latest = runCatching { SecurePreferences(this).loadSettings() }.getOrNull()
                    if (!isExplicitStop && latest?.wakeWordEnabled == true && latest.wakeWordBackgroundEnabled &&
                        !VenomAssistantBridge.sessionActiveFlag.get()
                    ) {
                        ensureEngineAndStartListening()
                    }
                }
            )
        } else {
            false
        }

        // Handoff to active ViewModel if alive, otherwise bring MainActivity up to run Live Voice / command
        val activeStarter = VenomAssistantBridge.onStartAssistantSession
        if (activeStarter != null) {
            activeStarter.invoke(!overlayShown, "wake_word_service")
        } else {
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
                putExtra(EXTRA_WAKE_WORD_TRIGGERED, true)
                putExtra(EXTRA_WAKE_PHRASE, phrase)
            }
            runCatching { startActivity(launchIntent) }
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
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            200,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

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
            .setContentTitle("${DeveloperIdentity.APP_NAME} • Hey Venom Active")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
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
        wakeWordEngine?.shutdown()
        wakeWordEngine = null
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

        const val EXTRA_WAKE_WORD_TRIGGERED = "venom_wake_word_triggered"
        const val EXTRA_WAKE_PHRASE = "venom_wake_phrase"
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
