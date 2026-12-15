package com.venomai.free

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class VenomApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        com.venomai.free.security.VenomCrashGuard.install(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            // Remove legacy spam/duplicate notification channels so Android Settings stays clean
            listOf(
                "venom_live_voice_channel",
                "venom_event_triggers_channel",
                "venom_build_studio_channel",
                "venom_coding_engine_channel",
                "venom_multi_action_channel"
            ).forEach { legacyId ->
                runCatching { manager.deleteNotificationChannel(legacyId) }
            }

            val unifiedChannel = NotificationChannel(
                CHANNEL_UNIFIED_STATUS,
                "Venom AI Active Status",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Single silent minimized notification for active Venom AI services"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }

            val updateChannel = NotificationChannel(
                CHANNEL_APP_UPDATES,
                "Venom Ai Updates",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown only when a new Venom AI update is available or downloading"
                setShowBadge(false)
            }

            manager.createNotificationChannel(unifiedChannel)
            manager.createNotificationChannel(updateChannel)
        }
    }

    companion object {
        const val CHANNEL_UNIFIED_STATUS = "venom_unified_status_v2"
        const val CHANNEL_LIVE_VOICE = CHANNEL_UNIFIED_STATUS
        const val CHANNEL_EVENT_TRIGGERS = CHANNEL_UNIFIED_STATUS
        const val CHANNEL_BUILD_STUDIO = CHANNEL_UNIFIED_STATUS
        const val CHANNEL_APP_UPDATES = "venom_app_updates_channel"
        const val UNIFIED_FOREGROUND_NOTIFICATION_ID = 4101
    }
}
