package com.venomai.free.taskagent.liveactivity

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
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
import com.venomai.free.taskagent.TaskAgentRuntimeBridge

/**
 * Foreground service (dataSync) decoupled from UI keeping live Agy task execution
 * visible with current REAL step, elapsed time, Stop action, and separate Approval notification.
 * Safely catches Android 14+ background-start restrictions so it never crashes.
 */
class AgyTaskForegroundService : Service() {
    companion object {
        const val CHANNEL_PROGRESS = "venom_agy_task_progress"
        const val CHANNEL_APPROVAL = "venom_agy_task_approval"
        const val NOTIF_ID_PROGRESS = 7801
        const val NOTIF_ID_APPROVAL = 7802
        const val NOTIF_ID_DONE = 7803

        const val ACTION_UPDATE = "com.venomai.free.agy.UPDATE"
        const val ACTION_STOP_TASK = "com.venomai.free.agy.STOP"
        const val ACTION_FINISH = "com.venomai.free.agy.FINISH"
        const val ACTION_APPROVAL = "com.venomai.free.agy.APPROVAL"
        const val ACTION_DECIDE = "com.venomai.free.agy.DECIDE"

        private const val EXTRA_SESSION_ID = "session_id"
        private const val EXTRA_STEP = "step_text"
        private const val EXTRA_STARTED_MS = "started_ms"
        private const val EXTRA_STATUS = "status_text"
        private const val EXTRA_APPROVAL_ID = "approval_id"
        private const val EXTRA_COMMAND = "command_text"
        private const val EXTRA_DECISION = "decision"

        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else true
        }

        fun updateProgress(context: Context, sessionId: String, stepText: String, startedAtMs: Long) {
            val intent = Intent(context, AgyTaskForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_STEP, AgySecretMasker.mask(stepText).take(120))
                putExtra(EXTRA_STARTED_MS, startedAtMs)
            }
            safeStartForeground(context, intent)
        }

        fun showApproval(context: Context, request: AgyApprovalRequest) {
            if (!hasNotificationPermission(context)) return
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val allowPi = PendingIntent.getService(
                context,
                (request.id + "_allow").hashCode() and 0x7FFF,
                Intent(context, AgyTaskForegroundService::class.java).apply {
                    action = ACTION_DECIDE
                    putExtra(EXTRA_APPROVAL_ID, request.id)
                    putExtra(EXTRA_DECISION, "allow_once")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val denyPi = PendingIntent.getService(
                context,
                (request.id + "_deny").hashCode() and 0x7FFF,
                Intent(context, AgyTaskForegroundService::class.java).apply {
                    action = ACTION_DECIDE
                    putExtra(EXTRA_APPROVAL_ID, request.id)
                    putExtra(EXTRA_DECISION, "deny")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val openPi = PendingIntent.getActivity(
                context,
                7811,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, CHANNEL_APPROVAL)
                .setSmallIcon(R.drawable.ic_shield)
                .setContentTitle("Command approval needed")
                .setContentText(AgySecretMasker.mask(request.command).take(140))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .addAction(0, "Allow once", allowPi)
                .addAction(0, "Deny", denyPi)
                .build()
            runCatching { nm.notify(NOTIF_ID_APPROVAL, n) }
        }

        fun dismissApproval(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            runCatching { nm.cancel(NOTIF_ID_APPROVAL) }
        }

        fun finishTask(context: Context, sessionId: String, statusText: String) {
            dismissApproval(context)
            runCatching {
                context.startService(Intent(context, AgyTaskForegroundService::class.java).apply {
                    action = ACTION_FINISH
                    putExtra(EXTRA_SESSION_ID, sessionId)
                    putExtra(EXTRA_STATUS, statusText)
                })
            }
            if (hasNotificationPermission(context)) {
                ensureChannels(context)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val openPi = PendingIntent.getActivity(
                    context,
                    7812,
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val n = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                    .setSmallIcon(R.drawable.ic_check)
                    .setContentTitle("Antigravity task")
                    .setContentText(AgySecretMasker.mask(statusText).take(140))
                    .setAutoCancel(true)
                    .setContentIntent(openPi)
                    .build()
                runCatching { nm.notify(NOTIF_ID_DONE, n) }
            }
        }

        private fun safeStartForeground(context: Context, intent: Intent) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // Gracefully swallow Android 12+/14+ background-start restrictions (never crash!)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                    return
                }
                if (e is SecurityException || e is IllegalStateException) {
                    return
                }
            }
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_PROGRESS) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_PROGRESS, "Antigravity Live Tasks", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Shows active Antigravity task step and elapsed time"
                    }
                )
            }
            if (nm.getNotificationChannel(CHANNEL_APPROVAL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_APPROVAL, "Command Approvals", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "Asks before running shell commands when Ask mode is enabled"
                    }
                )
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels(this)
        when (intent?.action) {
            ACTION_STOP_TASK -> {
                val sid = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                if (sid.isNotBlank()) TaskAgentRuntimeBridge.orchestrator?.stopSession(sid)
                else TaskAgentRuntimeBridge.orchestrator?.stopActiveTask()
                stopSelfSafe()
                return START_NOT_STICKY
            }
            ACTION_DECIDE -> {
                val aid = intent.getStringExtra(EXTRA_APPROVAL_ID).orEmpty()
                val dec = intent.getStringExtra(EXTRA_DECISION).orEmpty().ifBlank { "deny" }
                if (aid.isNotBlank()) {
                    AgyLiveActivityRuntime.decideApproval(aid, dec)
                }
                dismissApproval(this)
                return START_NOT_STICKY
            }
            ACTION_FINISH -> {
                stopSelfSafe()
                return START_NOT_STICKY
            }
            else -> {
                val sid = intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                val step = intent?.getStringExtra(EXTRA_STEP).orEmpty().ifBlank { "Running task..." }
                val startedMs = intent?.getLongExtra(EXTRA_STARTED_MS, System.currentTimeMillis()) ?: System.currentTimeMillis()
                val elapsedSec = ((System.currentTimeMillis() - startedMs) / 1000L).coerceAtLeast(0L)
                val notif = buildProgressNotification(sid, step, elapsedSec)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIF_ID_PROGRESS, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    } else {
                        startForeground(NOTIF_ID_PROGRESS, notif)
                    }
                }.onFailure {
                    stopSelfSafe()
                }
                return START_NOT_STICKY
            }
        }
    }

    private fun buildProgressNotification(sessionId: String, step: String, elapsedSec: Long): Notification {
        val openPi = PendingIntent.getActivity(
            this,
            7809,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this,
            7810,
            Intent(this, AgyTaskForegroundService::class.java).apply {
                action = ACTION_STOP_TASK
                putExtra(EXTRA_SESSION_ID, sessionId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_spark_dot)
            .setContentTitle("Antigravity (${elapsedSec}s)")
            .setContentText(step)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    private fun stopSelfSafe() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        stopSelf()
    }
}
