package com.venomai.free.triggers

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import com.venomai.free.VenomApplication
import com.venomai.free.comms.PrivacyTopicFilter
import com.venomai.free.comms.SocialMediaStore
import com.venomai.free.comms.StoryPosterGenerator
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveAudioEngine
import com.venomai.free.data.live.LiveFunctionCall
import com.venomai.free.data.storage.SecurePreferences
import com.venomai.free.media.MusicPlayerLauncher
import com.venomai.free.media.MusicYouTubeStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Dedicated 24/7 Foreground Service for Venom AI Event Triggers.
 *
 * Runs completely independent of [MainActivity] and [com.venomai.free.viewmodel.VenomViewModel]
 * so charger plug/unplug, battery low/full, Bluetooth, headphones, and Wi-Fi triggers
 * fire reliably even when the app is minimized, swiped from Recents, or screen is locked.
 *
 * Uses a monotonic [speechGenerationId] so rapid consecutive events (such as plugging in
 * a charger and unplugging it 2 seconds later) NEVER suffer from an old WebSocket's
 * `onDisconnected` callback cancelling the newer trigger's Gemini Live voice stream!
 */
class VenomEventTriggersService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: EventTriggersStore
    private lateinit var securePrefs: SecurePreferences

    private var systemEventReceiver: VenomSystemEventReceiver? = null
    private var wifiTriggerMonitor: VenomWifiTriggerMonitor? = null
    private var audioDeviceMonitor: VenomAudioDeviceTriggerMonitor? = null

    private val audioLock = Any()
    private val speechGenerationId = AtomicLong(0L)
    @Volatile private var announcerClient: GeminiLiveClient? = null
    @Volatile private var announcerTrack: AudioTrack? = null
    private var announcerTimeoutJob: Job? = null
    private var activeWakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = EventTriggersStore(applicationContext)
        securePrefs = SecurePreferences(applicationContext)
        registerMonitors()
        EventTriggerRuntimeBus.setServiceRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                EventTriggerRuntimeBus.setServiceRunning(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TEST_FIRE -> {
                ensureForegroundNotification()
                val ruleId = intent.getStringExtra(EXTRA_RULE_ID)
                if (!ruleId.isNullOrBlank()) {
                    serviceScope.launch {
                        val rule = store.loadRules().firstOrNull { it.id == ruleId }
                        if (rule != null) {
                            executeRuleAction(rule, isManualTest = true)
                        }
                    }
                }
                return START_STICKY
            }
        }

        val config = store.loadConfig()
        val rules = store.loadRules()
        val activeCount = rules.count { it.enabled }
        if (!config.masterEnabled || activeCount == 0) {
            EventTriggerRuntimeBus.setServiceRunning(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureForegroundNotification(activeCount)
        EventTriggerRuntimeBus.setServiceRunning(true)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val config = store.loadConfig()
        val anyEnabled = store.loadRules().any { it.enabled }
        if (config.masterEnabled && anyEnabled) {
            scheduleSelfRestart(applicationContext)
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        EventTriggerRuntimeBus.setServiceRunning(false)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    override fun onDestroy() {
        EventTriggerRuntimeBus.setServiceRunning(false)
        unregisterMonitors()
        stopGeminiAnnouncement(expectedGenId = null)
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureForegroundNotification(activeCountOverride: Int? = null) {
        val activeCount = activeCountOverride ?: store.loadRules().count { it.enabled }
        val notification = buildNotification(activeCount)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(activeCount: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            41090,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, VenomEventTriggersService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            41091,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitle = "24/7 Active ($activeCount triggers) • Gemini Live Voice"
        return NotificationCompat.Builder(this, VenomApplication.CHANNEL_EVENT_TRIGGERS)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle("Venom Event Triggers")
            .setContentText(subtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPi)
            .addAction(0, "Pause", stopPi)
            .build()
    }

    private fun registerMonitors() {
        if (systemEventReceiver == null) {
            val receiver = VenomSystemEventReceiver { eventType ->
                serviceScope.launch { dispatchSystemEvent(eventType) }
            }
            receiver.seedInitialState(applicationContext)
            systemEventReceiver = receiver
            runCatching {
                val filter = VenomSystemEventReceiver.createIntentFilter()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    registerReceiver(receiver, filter)
                }
            }
        }
        if (wifiTriggerMonitor == null) {
            wifiTriggerMonitor = VenomWifiTriggerMonitor(applicationContext) { eventType ->
                serviceScope.launch { dispatchSystemEvent(eventType) }
            }.also { it.start() }
        }
        if (audioDeviceMonitor == null) {
            audioDeviceMonitor = VenomAudioDeviceTriggerMonitor(applicationContext) { eventType ->
                serviceScope.launch { dispatchSystemEvent(eventType) }
            }.also { it.start() }
        }
    }

    private fun unregisterMonitors() {
        systemEventReceiver?.let { r -> runCatching { unregisterReceiver(r) } }
        systemEventReceiver = null
        wifiTriggerMonitor?.stop()
        wifiTriggerMonitor = null
        audioDeviceMonitor?.stop()
        audioDeviceMonitor = null
    }

    private fun dispatchSystemEvent(eventType: TriggerEventType) {
        val config = store.loadConfig()
        val now = System.currentTimeMillis()
        val rules = store.loadRules().toMutableList()
        var changed = false
        val matched = mutableListOf<EventTriggerRule>()

        rules.forEachIndexed { idx, rule ->
            if (EventTriggerEvaluator.shouldFire(rule, eventType, config, now)) {
                rules[idx] = rule.copy(lastFiredAtMs = now)
                changed = true
                matched.add(rule)
            }
        }

        if (changed) {
            store.saveRules(rules)
            EventTriggerRuntimeBus.notifyStoreUpdated()
        }

        matched.forEach { rule ->
            executeRuleAction(rule, isManualTest = false)
        }
    }

    private fun executeRuleAction(rule: EventTriggerRule, isManualTest: Boolean) {
        acquireShortWakeLock()
        val outcome = when (rule.actionType) {
            TriggerActionType.SPEAK_ANNOUNCEMENT -> {
                val msg = rule.payloadText.ifBlank { "${rule.title} triggered." }
                val voiceStatus = speakViaGeminiLive(msg)
                "$voiceStatus: $msg"
            }
            TriggerActionType.PLAY_FAVOURITE_SONG -> {
                val mediaCfg = MusicYouTubeStore(applicationContext).load()
                val song = mediaCfg.favouriteSong.ifBlank { "Top Hits" }
                val spoken = rule.payloadText.ifBlank { "Favourite gaana chala rahi hoon." }
                speakViaGeminiLive(spoken)
                MusicPlayerLauncher.playSong(applicationContext, song, mediaCfg.defaultMusicApp)
                    .fold(onSuccess = { it }, onFailure = { it.localizedMessage ?: "Music launch failed" })
            }
            TriggerActionType.GENERATE_DAILY_STORY -> {
                val topic = PrivacyTopicFilter.pickSafeSingleWordTopic(emptyList())
                val quote = PrivacyTopicFilter.quoteForTopic(topic)
                val socialCfg = SocialMediaStore(applicationContext).loadConfig()
                StoryPosterGenerator.generate9x16Poster(
                    applicationContext,
                    topic,
                    quote,
                    socialCfg.handleWatermark
                )
                speakViaGeminiLive("Aaj ka $topic story poster ready kar diya hai.")
                "Prepared 9:16 poster ($topic)"
            }
            TriggerActionType.ENABLE_BATTERY_SAVER -> {
                val msg = rule.payloadText.ifBlank { "Battery 20 percent se kam ho gayi hai, charger laga lo." }
                val voiceStatus = speakViaGeminiLive(msg)
                runCatching {
                    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                    if (pm?.isPowerSaveMode != true) {
                        val intent = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(intent)
                    }
                }
                "$voiceStatus & Battery Saver check"
            }
            TriggerActionType.RUN_CUSTOM_PROMPT -> {
                val prompt = rule.payloadText.ifBlank { rule.title }
                val handledByApp = EventTriggerRuntimeBus.customPromptRunner?.invoke(prompt) == true
                if (handledByApp) {
                    speakViaGeminiLive("Trigger prompt run kar rahi hoon.")
                    "Executed AI prompt in app: $prompt"
                } else {
                    val voiceStatus = speakViaGeminiLive(prompt, isRawPrompt = true)
                    "$voiceStatus (Custom Prompt)"
                }
            }
        }

        val entry = TriggerLogEntry(
            ruleTitle = if (isManualTest) "${rule.title} (Test)" else rule.title,
            eventLabel = rule.eventType.label,
            actionOutcome = outcome
        )
        store.appendLog(entry)
        EventTriggerRuntimeBus.notifyStoreUpdated()
    }

    private fun speakViaGeminiLive(text: String, isRawPrompt: Boolean = false): String {
        val clean = text.trim()
        if (clean.isEmpty()) return "Empty message"

        val prompt = if (isRawPrompt) {
            clean
        } else {
            "Announce this short alert naturally in your voice in 1 short Hinglish sentence (no extra filler): $clean"
        }

        // 1. If a Gemini Live session is already open in VenomViewModel, speak through it directly
        val handledByLiveSession = runCatching {
            EventTriggerRuntimeBus.activeLiveSpeaker?.invoke(prompt) == true
        }.getOrDefault(false)
        if (handledByLiveSession) {
            return "Gemini Live (Active Session)"
        }

        // 2. Otherwise spin up an isolated output-only Gemini Live native voice stream
        val settings = securePrefs.loadSettings()
        if (settings.apiKey.isBlank()) {
            return "Skipped (API key missing)"
        }
        if (!isInternetConnected()) {
            return "Skipped (No internet)"
        }

        // Increment generation FIRST so any stale callbacks from a previous WebSocket are ignored!
        val genId = speechGenerationId.incrementAndGet()
        stopGeminiAnnouncement(expectedGenId = null)

        val track = runCatching {
            val minBuf = AudioTrack.getMinBufferSize(
                LiveAudioEngine.OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4800)
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(LiveAudioEngine.OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .apply { play() }
        }.getOrNull() ?: return "AudioTrack unavailable"

        synchronized(audioLock) {
            announcerTrack = track
        }

        val client = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {
                if (speechGenerationId.get() != genId) return
                announcerClient?.sendTextMessage(prompt)
            }

            override fun onAudioChunkReceived(
                sessionId: Long,
                responseId: String,
                chunkIndex: Int,
                pcmBytes: ByteArray
            ) {
                if (speechGenerationId.get() != genId) return
                synchronized(audioLock) {
                    if (speechGenerationId.get() != genId) return
                    val activeTrack = announcerTrack ?: return
                    runCatching { activeTrack.write(pcmBytes, 0, pcmBytes.size) }
                }
            }

            override fun onInputTranscription(text: String) {}
            override fun onOutputTranscription(text: String) {}
            override fun onModelTextPart(text: String) {}
            override fun onToolCalls(calls: List<LiveFunctionCall>) {}
            override fun onInterrupted(sessionId: Long, responseId: String?) {}

            override fun onTurnComplete(sessionId: Long, responseId: String?) {
                if (speechGenerationId.get() != genId) return
                serviceScope.launch {
                    delay(1400L)
                    if (speechGenerationId.get() == genId) {
                        stopGeminiAnnouncement(expectedGenId = genId)
                        releaseWakeLock()
                    }
                }
            }

            override fun onDisconnected(code: Int, reason: String) {
                if (speechGenerationId.get() != genId) return
                stopGeminiAnnouncement(expectedGenId = genId)
                releaseWakeLock()
            }

            override fun onError(message: String) {
                if (speechGenerationId.get() != genId) return
                stopGeminiAnnouncement(expectedGenId = genId)
                releaseWakeLock()
            }
        })

        announcerClient = client
        announcerTimeoutJob = serviceScope.launch {
            delay(18_000L)
            if (speechGenerationId.get() == genId) {
                stopGeminiAnnouncement(expectedGenId = genId)
                releaseWakeLock()
            }
        }

        client.connect(
            settings = settings,
            memories = emptyList(),
            userProfile = securePrefs.loadUserProfile(),
            customInstructions = securePrefs.loadCustomInstructions(),
            girlfriendMode = securePrefs.loadGirlfriendMode(),
            licenseState = securePrefs.loadCustomerLicenseState(),
            includeGoogleSearch = false
        )
        return "Gemini Live Voice"
    }

    private fun stopGeminiAnnouncement(expectedGenId: Long?) {
        if (expectedGenId != null && speechGenerationId.get() != expectedGenId) {
            return
        }
        announcerTimeoutJob?.cancel()
        announcerTimeoutJob = null
        val client = announcerClient
        announcerClient = null
        runCatching { client?.disconnect() }
        synchronized(audioLock) {
            if (expectedGenId != null && speechGenerationId.get() != expectedGenId) {
                return
            }
            val track = announcerTrack
            announcerTrack = null
            runCatching {
                track?.pause()
                track?.flush()
                track?.stop()
                track?.release()
            }
        }
    }

    private fun acquireShortWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (activeWakeLock == null) {
                activeWakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "VenomAi::EventTriggerWakeLock"
                ).apply { setReferenceCounted(false) }
            }
            activeWakeLock?.acquire(20_000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (activeWakeLock?.isHeld == true) {
                activeWakeLock?.release()
            }
        }
    }

    private fun isInternetConnected(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    companion object {
        const val NOTIFICATION_ID = VenomApplication.UNIFIED_FOREGROUND_NOTIFICATION_ID
        const val ACTION_START_OR_SYNC = "com.venomai.free.triggers.ACTION_START_OR_SYNC"
        const val ACTION_STOP = "com.venomai.free.triggers.ACTION_STOP"
        const val ACTION_TEST_FIRE = "com.venomai.free.triggers.ACTION_TEST_FIRE"
        const val ACTION_RESTART = "com.venomai.free.triggers.ACTION_RESTART"
        const val EXTRA_RULE_ID = "extra_rule_id"

        fun sync(context: Context) {
            val appCtx = context.applicationContext
            val store = EventTriggersStore(appCtx)
            val cfg = store.loadConfig()
            val anyEnabled = store.loadRules().any { it.enabled }
            if (cfg.masterEnabled && anyEnabled) {
                val intent = Intent(appCtx, VenomEventTriggersService::class.java).apply {
                    action = ACTION_START_OR_SYNC
                }
                runCatching { ContextCompat.startForegroundService(appCtx, intent) }
            } else {
                stop(appCtx)
            }
        }

        fun testFire(context: Context, ruleId: String) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, VenomEventTriggersService::class.java).apply {
                action = ACTION_TEST_FIRE
                putExtra(EXTRA_RULE_ID, ruleId)
            }
            runCatching { ContextCompat.startForegroundService(appCtx, intent) }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, VenomEventTriggersService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { appCtx.startService(intent) }
        }

        fun scheduleSelfRestart(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                val alarm = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val intent = Intent(appCtx, VenomEventTriggersBootReceiver::class.java).apply {
                    action = ACTION_RESTART
                }
                val pi = PendingIntent.getBroadcast(
                    appCtx,
                    41099,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarm.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + 1500L,
                    pi
                )
            }
        }
    }
}

/**
 * Automatically restarts [VenomEventTriggersService] after phone reboot, app update,
 * or task swipe-away whenever Event Triggers Master is ON and at least 1 trigger is enabled.
 */
class VenomEventTriggersBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            VenomEventTriggersService.ACTION_RESTART -> {
                VenomEventTriggersService.sync(context.applicationContext)
            }
        }
    }
}
