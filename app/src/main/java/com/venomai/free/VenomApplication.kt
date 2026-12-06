package com.venomai.free

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class VenomApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            val liveChannel = NotificationChannel(
                CHANNEL_LIVE_VOICE,
                "Venom Live Voice Session",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active real-time Gemini 3.8 Live microphone session"
                setShowBadge(false)
            }

            val updateChannel = NotificationChannel(
                CHANNEL_APP_UPDATES,
                "Venom Ai Updates",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Real-time download progress for Venom Ai updates"
                setShowBadge(false)
            }

            manager.createNotificationChannel(liveChannel)
            manager.createNotificationChannel(updateChannel)
        }
    }

    companion object {
        const val CHANNEL_LIVE_VOICE = "venom_live_voice_channel"
        const val CHANNEL_APP_UPDATES = "venom_app_updates_channel"
    }
}
