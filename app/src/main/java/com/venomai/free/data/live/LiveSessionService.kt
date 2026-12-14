package com.venomai.free.data.live
import com.venomai.free.config.DeveloperIdentity

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import com.venomai.free.VenomApplication
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NOTIF_STOP -> {
                LiveSessionControlBus.emit(LiveNotificationAction.STOP_SESSION)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NOTIF_STOP_WAKE_WORD -> {
                LiveSessionControlBus.emit(LiveNotificationAction.STOP_WAKE_WORD)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NOTIF_TOGGLE_MUTE -> {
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
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, buildNotification(currentMuted, currentStatus))
                return START_STICKY
            }
            else -> {
                isWakeWordStandby = false
                isBackgroundGuardMode = false
                currentMuted = intent?.getBooleanExtra(EXTRA_MUTED, false) ?: false
                currentStatus = intent?.getStringExtra(EXTRA_STATUS) ?: "Live voice session active"
            }
        }

        if (!isBackgroundGuardMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val hasMic = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                Log.w("LiveSessionService", "Refusing microphone FGS start without RECORD_AUDIO permission")
                runCatching { stopSelf() }
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification(currentMuted, currentStatus)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsType = if (isBackgroundGuardMode) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
                if (fgsType != 0) {
                    startForeground(NOTIFICATION_ID, notification, fgsType)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (err: Throwable) {
            Log.e("LiveSessionService", "startForeground failed cleanly: ${err.message}", err)
            runCatching { stopSelf() }
            return START_NOT_STICKY
        }
        return START_STICKY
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
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(openPending)
            .addAction(toggleIcon, toggleLabel, toggleMutePending)
            .addAction(R.drawable.ic_close, "Stop", stopPending)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 4101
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
            val intent = Intent(context, LiveSessionService::class.java).apply {
                action = ACTION_START_BACKGROUND_GUARD
                putExtra(EXTRA_STATUS, status)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Safe fallback if OS restricts background FGS start
            }
        }

        fun startWakeWordStandby(
            context: Context,
            status: String = "Listening offline for 'Hey Venom'"
        ) {
            val intent = Intent(context, LiveSessionService::class.java).apply {
                action = ACTION_START_WAKE_WORD
                putExtra(EXTRA_STATUS, status)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Safe fallback if background start restricted
            }
        }

        fun start(context: Context, isMuted: Boolean = false, status: String = "Listening on Gemini Live") {
            val intent = Intent(context, LiveSessionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MUTED, isMuted)
                putExtra(EXTRA_STATUS, status)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Safe fallback if background start restricted
            }
        }

        fun updateState(context: Context, isMuted: Boolean, status: String) {
            val intent = Intent(context, LiveSessionService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_MUTED, isMuted)
                putExtra(EXTRA_STATUS, status)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                // Ignore if service not running
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LiveSessionService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.stopService(intent)
            } catch (_: Exception) {
                // Ignore
            }
        }
    }
}
