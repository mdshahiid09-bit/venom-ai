package com.venomai.free

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.venomai.free.security.VenomCrashGuard

class VenomApplication : Application() {

    override fun onCreate() {
        VenomCrashGuard.install(this)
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

            val triggersChannel = NotificationChannel(
                CHANNEL_EVENT_TRIGGERS,
                "Venom Event Triggers (24/7)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps charger, battery, Bluetooth, headset & Wi-Fi triggers active even when app is closed"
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

            val buildStudioChannel = NotificationChannel(
                CHANNEL_BUILD_STUDIO,
                "Venom Build Studio",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background website & Android ZIP generation status"
                setShowBadge(false)
            }

            manager.createNotificationChannel(liveChannel)
            manager.createNotificationChannel(triggersChannel)
            manager.createNotificationChannel(updateChannel)
            manager.createNotificationChannel(buildStudioChannel)
        }
    }

    companion object {
        const val CHANNEL_LIVE_VOICE = "venom_live_voice_channel"
        const val CHANNEL_EVENT_TRIGGERS = "venom_event_triggers_channel"
        const val CHANNEL_APP_UPDATES = "venom_app_updates_channel"
        const val CHANNEL_BUILD_STUDIO = "venom_build_studio_channel"
    }
}
