package com.venomai.free.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R

/**
 * Dedicated Foreground Service keeping Cross-App Multi-Action chains alive
 * even when Venom AI opens external apps (YouTube, WhatsApp, Dialer).
 * Draws ZERO floating overlays over third-party apps; progress is shown in
 * notification + Venom AI's in-app progress card only.
 */
class MultiActionForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP, ACTION_CANCEL -> {
                onCancelRequestedCallback?.invoke()
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val progressText = intent?.getStringExtra(EXTRA_PROGRESS_TEXT)
            ?: "Running multi-action chain..."

        ensureChannel()
        val notif = buildNotification(progressText)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Venom Multi-Action Chain",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live progress for chained cross-app commands"
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MultiActionForegroundService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle("Venom AI Multi-Action")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Cancel", cancelIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "venom_multi_action_channel"
        const val NOTIFICATION_ID = 4912
        const val ACTION_UPDATE = "com.venomai.free.service.MULTI_ACTION_UPDATE"
        const val ACTION_STOP = "com.venomai.free.service.MULTI_ACTION_STOP"
        const val ACTION_CANCEL = "com.venomai.free.service.MULTI_ACTION_CANCEL"
        const val EXTRA_PROGRESS_TEXT = "extra_progress_text"

        @Volatile
        var onCancelRequestedCallback: (() -> Unit)? = null

        fun updateProgress(context: Context, stepNumber: Int, total: Int, label: String) {
            val i = Intent(context.applicationContext, MultiActionForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_PROGRESS_TEXT, "Step $stepNumber/$total: $label")
            }
            runCatching { ContextCompat.startForegroundService(context.applicationContext, i) }
        }

        fun stop(context: Context) {
            val i = Intent(context.applicationContext, MultiActionForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.applicationContext.startService(i) }
        }
    }
}
