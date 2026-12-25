package com.venomai.free.taskagent

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import com.venomai.free.VenomApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Isolated per-session runtime state for true parallel multi-session execution
 * (max 3 simultaneous Antigravity CLI processes — RAM & battery safe).
 * Kept strictly outside VenomViewModel.kt.
 */
data class TaskSessionRuntime(
    val sessionId: String,
    val liveSteps: List<LiveWorkStep> = emptyList(),
    val activeStepLabel: String? = null,
    val streamingPreview: String = "",
    val startedAtMs: Long = 0L,
    val isRunning: Boolean = false
)

data class BackgroundTaskCompletionAlert(
    val sessionId: String,
    val sessionTitle: String,
    val isError: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

class TaskMultiSessionController {
    companion object {
        const val MAX_PARALLEL_TASKS = 3
        const val EXTRA_OPEN_TASK_SESSION_ID = "com.venomai.free.extra.OPEN_TASK_SESSION_ID"
        private const val NOTIF_BASE_ID = 7400
    }

    private val runtimes = ConcurrentHashMap<String, TaskSessionRuntime>()

    private val _completionAlert = MutableStateFlow<BackgroundTaskCompletionAlert?>(null)
    val completionAlertFlow: StateFlow<BackgroundTaskCompletionAlert?> = _completionAlert.asStateFlow()

    private val _maxLimitDialogVisible = MutableStateFlow(false)
    val maxLimitDialogVisibleFlow: StateFlow<Boolean> = _maxLimitDialogVisible.asStateFlow()

    fun canStartTask(runningSessionIds: Set<String>, targetSessionId: String): Boolean {
        return targetSessionId in runningSessionIds || runningSessionIds.size < MAX_PARALLEL_TASKS
    }

    fun markStarted(sessionId: String, initialLabel: String, startedAtMs: Long = System.currentTimeMillis()): TaskSessionRuntime {
        val rt = TaskSessionRuntime(
            sessionId = sessionId,
            liveSteps = emptyList(),
            activeStepLabel = initialLabel,
            streamingPreview = "",
            startedAtMs = startedAtMs,
            isRunning = true
        )
        runtimes[sessionId] = rt
        return rt
    }

    fun recordLiveStep(sessionId: String, step: LiveWorkStep): List<LiveWorkStep> {
        val cur = runtimes[sessionId] ?: TaskSessionRuntime(sessionId = sessionId, isRunning = true, startedAtMs = System.currentTimeMillis())
        val updated = (cur.liveSteps + step).takeLast(60)
        runtimes[sessionId] = cur.copy(
            liveSteps = updated,
            activeStepLabel = step.title,
            isRunning = true
        )
        return updated
    }

    fun updateStreamingPreview(sessionId: String, preview: String) {
        val cur = runtimes[sessionId] ?: TaskSessionRuntime(sessionId = sessionId, isRunning = true, startedAtMs = System.currentTimeMillis())
        runtimes[sessionId] = cur.copy(streamingPreview = preview)
    }

    fun runtimeFor(sessionId: String): TaskSessionRuntime? = runtimes[sessionId]

    fun finishAndRemove(sessionId: String): TaskSessionRuntime? = runtimes.remove(sessionId)

    fun notifyMaxTasksLimitReached() {
        _maxLimitDialogVisible.value = true
    }

    fun dismissMaxTasksLimitDialog() {
        _maxLimitDialogVisible.value = false
    }

    fun emitBackgroundCompletionIfNeeded(
        finishedSessionId: String,
        activeSessionId: String,
        sessionTitle: String,
        isError: Boolean
    ): BackgroundTaskCompletionAlert? {
        if (finishedSessionId == activeSessionId) return null
        val alert = BackgroundTaskCompletionAlert(
            sessionId = finishedSessionId,
            sessionTitle = sessionTitle.trim().ifBlank { "Background task" },
            isError = isError
        )
        _completionAlert.value = alert
        return alert
    }

    fun dismissCompletionAlert() {
        _completionAlert.value = null
    }

    fun postBackgroundCompletionNotification(context: Context, alert: BackgroundTaskCompletionAlert) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        runCatching {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_TASK_SESSION_ID, alert.sessionId)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = PendingIntent.getActivity(
                context,
                (alert.sessionId.hashCode() and 0x7FFF),
                openIntent,
                flags
            )
            val title = if (alert.isError) "${alert.sessionTitle} failed" else "${alert.sessionTitle} finished"
            val body = if (alert.isError) "Tap to inspect the error details." else "Tap to view the result."
            val notif = NotificationCompat.Builder(context, VenomApplication.CHANNEL_APP_UPDATES)
                .setSmallIcon(R.drawable.ic_spark_dot)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .build()
            NotificationManagerCompat.from(context).notify(
                NOTIF_BASE_ID + (alert.sessionId.hashCode() and 0x3FF),
                notif
            )
        }
    }
}
