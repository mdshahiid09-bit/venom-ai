package com.venomai.free.data.live
import com.venomai.free.config.DeveloperIdentity

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import com.venomai.free.VenomApplication
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicBoolean

enum class LiveNotificationAction {
    TOGGLE_MUTE,
    STOP_SESSION,
    STOP_WAKE_WORD
}

object LiveSessionControlBus {
    private val _actions = MutableSharedFlow<LiveNotificationAction>(extraBufferCapacity = 8)
    val actions: SharedFlow<LiveNotificationAction> = _actions.asSharedFlow()

    fun emit(action: LiveNotificationAction) {
        _actions.tryEmit(action)
    }
}

class LiveSessionService : Service() {

    private var currentMuted = false
    private var currentStatus = "Live voice session active"
    private var isWakeWordStandby = false
    private var isBackgroundGuardMode = false
    private var foregroundStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceRunning.set(true)
        ensureNotificationChannel()
        // Android 12-16 strict FGS contract: promote immediately in onCreate() so even if
        // stopService() or an early-return action arrives right after startForegroundService(),
        // AMS never throws ForegroundServiceDidNotStartInTimeException.
        promoteToForegroundSafely(preferMicrophone = false)
    }

    override fun onDestroy() {
        isServiceRunning.set(false)
        foregroundStarted = false
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        when (intent?.action) {
            ACTION_STOP -> {
                if (!foregroundStarted) {
                    promoteToForegroundSafely(preferMicrophone = false)
                }
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                foregroundStarted = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NOTIF_STOP -> {
                if (!foregroundStarted) {
                    promoteToForegroundSafely(preferMicrophone = false)
                }
                LiveSessionControlBus.emit(LiveNotificationAction.STOP_SESSION)
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                foregroundStarted = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NOTIF_STOP_WAKE_WORD -> {
                if (!foregroundStarted) {
                    promoteToForegroundSafely(preferMicrophone = false)
                }
                LiveSessionControlBus.emit(LiveNotificationAction.STOP_WAKE_WORD)
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                foregroundStarted = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NOTIF_TOGGLE_MUTE -> {
                if (!foregroundStarted) {
                    promoteToForegroundSafely(preferMicrophone = false)
                }
                LiveSessionControlBus.emit(LiveNotificationAction.TOGGLE_MUTE)
                return START_STICKY
            }
            ACTION_START_WAKE_WORD -> {
                isWakeWordStandby = true
                isBackgroundGuardMode = false
                currentMuted = false
                currentStatus = intent.getStringExtra(EXTRA_STATUS) ?: "Listening offline for 'Hey Venom'"
            }
            ACTION_START_BACKGROUND_GUARD -> {
                isWakeWordStandby = false
                isBackgroundGuardMode = true
                currentMuted = true
                currentStatus = intent.getStringExtra(EXTRA_STATUS)
                    ?: "Event Triggers & Gemini Live Alerts active in background"
            }
            ACTION_UPDATE -> {
                isWakeWordStandby = false
                isBackgroundGuardMode = false
                currentMuted = intent.getBooleanExtra(EXTRA_MUTED, currentMuted)
                currentStatus = intent.getStringExtra(EXTRA_STATUS) ?: currentStatus
                if (!foregroundStarted) {
                    promoteToForegroundSafely(preferMicrophone = !currentMuted)
                } else {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    runCatching { nm?.notify(NOTIFICATION_ID, buildNotification(currentMuted, currentStatus)) }
                }
                return START_STICKY
            }
            else -> {
                isWakeWordStandby = false
                isBackgroundGuardMode = false
                currentMuted = intent?.getBooleanExtra(EXTRA_MUTED, false) ?: false
                currentStatus = intent?.getStringExtra(EXTRA_STATUS) ?: "Live voice session active"
            }
        }

        promoteToForegroundSafely(preferMicrophone = !isBackgroundGuardMode)
        return START_STICKY
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(VenomApplication.CHANNEL_LIVE_VOICE) == null) {
                val channel = NotificationChannel(
                    VenomApplication.CHANNEL_LIVE_VOICE,
                    "${DeveloperIdentity.APP_NAME} Live Voice",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setShowBadge(false)
                    setSound(null, null)
                }
                runCatching { nm.createNotificationChannel(channel) }
            }
        }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun promoteToForegroundSafely(preferMicrophone: Boolean) {
        val notification = buildNotification(currentMuted, currentStatus)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val wantsMic = preferMicrophone && !isBackgroundGuardMode && hasRecordAudioPermission()
            val primaryType = when {
                wantsMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                else -> 0
            }

            val promoted = tryStartForegroundWithType(notification, primaryType)
            if (!promoted && primaryType != ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            ) {
                // Fallback if OS blocks microphone FGS type (e.g. background launch on Android 14/15/16)
                if (tryStartForegroundWithType(notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)) {
                    foregroundStarted = true
                    return
                }
            }
            if (promoted) {
                foregroundStarted = true
                return
            }
            runCatching {
                startForeground(NOTIFICATION_ID, notification)
                foregroundStarted = true
            }
        } else {
            runCatching {
                startForeground(NOTIFICATION_ID, notification)
                foregroundStarted = true
            }
        }
    }

    private fun tryStartForegroundWithType(notification: Notification, fgsType: Int): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && fgsType != 0) {
                startForeground(NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        foregroundStarted = false
        stopSelf(startId)
    }

    private fun buildNotification(isMuted: Boolean, statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleMuteIntent = Intent(this, LiveSessionService::class.java).apply {
            action = ACTION_NOTIF_TOGGLE_MUTE
        }
        val toggleMutePending = PendingIntent.getService(
            this,
            101,
            toggleMuteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, LiveSessionService::class.java).apply {
            action = ACTION_NOTIF_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (isBackgroundGuardMode) {
            return NotificationCompat.Builder(this, VenomApplication.CHANNEL_LIVE_VOICE)
                .setSmallIcon(R.drawable.ic_venom_notif)
                .setContentTitle("${DeveloperIdentity.APP_NAME} • Background Guardian Active")
                .setContentText(statusText)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(openPending)
                .build()
        }

        if (isWakeWordStandby) {
            val stopWakeIntent = Intent(this, LiveSessionService::class.java).apply {
                action = ACTION_NOTIF_STOP_WAKE_WORD
            }
            val stopWakePending = PendingIntent.getService(
                this,
                103,
                stopWakeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(this, VenomApplication.CHANNEL_LIVE_VOICE)
                .setSmallIcon(R.drawable.ic_venom_notif)
                .setContentTitle("${DeveloperIdentity.APP_NAME} • Wake Word Active")
                .setContentText(statusText)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(openPending)
                .addAction(R.drawable.ic_close, "Stop Wake Word", stopWakePending)
                .build()
        }

        val toggleLabel = if (isMuted) "Resume Mic" else "Mute Mic"
        val toggleIcon = if (isMuted) R.drawable.ic_mic else R.drawable.ic_mic_off

        return NotificationCompat.Builder(this, VenomApplication.CHANNEL_LIVE_VOICE)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle(if (isMuted) "${DeveloperIdentity.APP_NAME} Live (Muted)" else "${DeveloperIdentity.APP_NAME} Live Active")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(openPending)
            .addAction(toggleIcon, toggleLabel, toggleMutePending)
            .addAction(R.drawable.ic_close, "Stop", stopPending)
            .build()
    }

    companion object {
        private val isServiceRunning = AtomicBoolean(false)
        private const val NOTIFICATION_ID = VenomApplication.UNIFIED_FOREGROUND_NOTIFICATION_ID
        private const val ACTION_START = "com.venomai.free.ACTION_START_LIVE"
        private const val ACTION_UPDATE = "com.venomai.free.ACTION_UPDATE_LIVE"
        private const val ACTION_STOP = "com.venomai.free.ACTION_STOP_LIVE"
        private const val ACTION_NOTIF_TOGGLE_MUTE = "com.venomai.free.ACTION_NOTIF_TOGGLE_MUTE"
        private const val ACTION_START_WAKE_WORD = "com.venomai.free.ACTION_START_WAKE_WORD"
        private const val ACTION_START_BACKGROUND_GUARD = "com.venomai.free.ACTION_START_BACKGROUND_GUARD"
        private const val ACTION_NOTIF_STOP_WAKE_WORD = "com.venomai.free.ACTION_NOTIF_STOP_WAKE_WORD"
        private const val ACTION_NOTIF_STOP = "com.venomai.free.ACTION_NOTIF_STOP"
        private const val EXTRA_MUTED = "extra_muted"
        private const val EXTRA_STATUS = "extra_status"

        fun startBackgroundGuard(
            context: Context,
            status: String = "Event Triggers & Gemini Live Alerts active in background"
        ) {
            val intent = Intent(context.applicationContext, LiveSessionService::class.java).apply {
                action = ACTION_START_BACKGROUND_GUARD
                putExtra(EXTRA_STATUS, status)
            }
            try {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: Exception) {
                android.util.Log.w("LiveSessionService", "startBackgroundGuard blocked by OS", e)
            }
        }

        fun startWakeWordStandby(
            context: Context,
            status: String = "Listening offline for 'Hey Venom'"
        ) {
            val intent = Intent(context.applicationContext, LiveSessionService::class.java).apply {
                action = ACTION_START_WAKE_WORD
                putExtra(EXTRA_STATUS, status)
            }
            try {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: Exception) {
                android.util.Log.w("LiveSessionService", "startWakeWordStandby blocked by OS", e)
            }
        }

        fun start(context: Context, isMuted: Boolean = false, status: String = "Listening on Gemini Live") {
            val intent = Intent(context.applicationContext, LiveSessionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MUTED, isMuted)
                putExtra(EXTRA_STATUS, status)
            }
            try {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: Exception) {
                android.util.Log.w("LiveSessionService", "start LiveSessionService blocked by OS", e)
            }
        }

        fun updateState(context: Context, isMuted: Boolean, status: String) {
            if (!isServiceRunning.get()) return
            val intent = Intent(context.applicationContext, LiveSessionService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_MUTED, isMuted)
                putExtra(EXTRA_STATUS, status)
            }
            try {
                context.applicationContext.startService(intent)
            } catch (e: Exception) {
                android.util.Log.w("LiveSessionService", "updateState failed", e)
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            if (isServiceRunning.get()) {
                val stopIntent = Intent(appCtx, LiveSessionService::class.java).apply {
                    action = ACTION_STOP
                }
                val sent = runCatching { appCtx.startService(stopIntent); true }.getOrDefault(false)
                if (sent) return
            }
            runCatching {
                appCtx.stopService(Intent(appCtx, LiveSessionService::class.java))
            }
        }
    }
}
