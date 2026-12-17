package com.venomai.free.youtube

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.venomai.free.R
import java.util.concurrent.TimeUnit

class YouTubeMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = YouTubeAutomationStore(applicationContext)
        val cfg = store.loadConfig()
        val apiKey = store.loadApiKey()
        if (!cfg.autoMonitorEnabled || apiKey.isBlank()) return Result.success()

        val existing = store.loadTrackedChannels()
        if (existing.isEmpty()) return Result.success()

        val client = YouTubeDataApiClient()
        val updatedList = mutableListOf<TrackedYouTubeChannel>()
        val allNewEvents = mutableListOf<YouTubeMonitorEvent>()
        var quotaUsed = 0

        for (ch in existing) {
            val res = client.fetchChannelWithRecentVideos(
                apiKey = apiKey,
                handleOrId = ch.channelId.ifBlank { ch.handle },
                isOwnChannel = ch.isOwnChannel,
                previous = ch
            )
            quotaUsed += 3
            val fresh = res.getOrNull()
            if (fresh != null) {
                updatedList.add(fresh)
                allNewEvents.addAll(YouTubeAutomationEngine.detectMonitorEvents(ch, fresh))
            } else {
                updatedList.add(ch)
            }
        }

        store.saveTrackedChannels(updatedList)
        store.recordQuotaUnits(quotaUsed)
        store.saveConfig(store.loadConfig().copy(lastMonitorCheckMs = System.currentTimeMillis()))

        if (allNewEvents.isNotEmpty()) {
            store.appendMonitorEvents(allNewEvents)
            allNewEvents.take(3).forEach { evt ->
                postMonitorNotification(evt)
            }
        }
        return Result.success()
    }

    private fun postMonitorNotification(event: YouTubeMonitorEvent) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Venom YouTube Monitor",
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }
        val videoUrl = if (event.videoId.isNotBlank()) "https://www.youtube.com/watch?v=${event.videoId}" else "https://www.youtube.com"
        val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(videoUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            applicationContext,
            event.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle("YouTube Alert: ${event.channelTitle}")
            .setContentText(event.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(event.message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching { nm.notify(event.id.hashCode(), notif) }
    }

    companion object {
        private const val WORK_NAME = "venom_youtube_channel_monitor"
        private const val CHANNEL_ID = "venom_youtube_monitor_alerts"

        fun syncSchedule(context: Context, enabled: Boolean, intervalMinutes: Int) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val safeInterval = intervalMinutes.coerceIn(15, 360).toLong()
            val req = PeriodicWorkRequestBuilder<YouTubeMonitorWorker>(safeInterval, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
