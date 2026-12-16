package com.venomai.free.data.tools

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

data class RecentNotificationItem(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postedAtMs: Long,
    val isMessagingApp: Boolean,
    val isSensitiveRedacted: Boolean
)

class VenomNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == applicationContext.packageName) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        val category = notification.category
        if (category == Notification.CATEGORY_PROGRESS ||
            category == Notification.CATEGORY_SERVICE ||
            category == Notification.CATEGORY_TRANSPORT
        ) {
            return
        }

        val extras = notification.extras
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()

        if (rawTitle.isEmpty() && rawText.isEmpty()) return

        if (pkg in com.venomai.free.telegram.TelegramHybridNotificationBridge.TELEGRAM_PACKAGES) {
            com.venomai.free.telegram.TelegramHybridNotificationBridge.recordIncoming(
                key = sbn.key ?: "${pkg}_${sbn.postTime}",
                sender = rawTitle.ifBlank { "Telegram" },
                text = rawText,
                postedAtMs = sbn.postTime,
                actions = notification.actions
            )
        }

        val appName = resolveAppLabel(pkg)
        val isSilentNotif = (notification.flags and Notification.FLAG_LOCAL_ONLY) != 0 && notification.priority <= Notification.PRIORITY_MIN
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isCallCat = category == Notification.CATEGORY_CALL
        com.venomai.free.comms.MessageAlertRuntimeBus.onNotificationReceived?.invoke(
            com.venomai.free.comms.IncomingNotificationEvent(
                packageName = pkg,
                appLabel = appName,
                title = rawTitle,
                text = rawText,
                isSilent = isSilentNotif,
                isOngoing = sbn.isOngoing,
                isGroupSummary = isGroupSummary,
                isCallCategory = isCallCat
            )
        )
        val isMessaging = pkg in MESSAGING_PACKAGES
        val isSensitive = notification.visibility == Notification.VISIBILITY_SECRET ||
            containsSensitivePattern("$rawTitle $rawText")

        val safeText = if (isSensitive) {
            "[Sensitive content hidden]"
        } else {
            rawText.take(220)
        }

        val item = RecentNotificationItem(
            key = sbn.key,
            packageName = pkg,
            appName = appName,
            title = rawTitle.take(100),
            text = safeText,
            postedAtMs = sbn.postTime,
            isMessagingApp = isMessaging,
            isSensitiveRedacted = isSensitive
        )

        synchronized(lock) {
            recentList.removeAll { it.key == item.key }
            recentList.add(0, item)
            while (recentList.size > MAX_RECENT) {
                recentList.removeAt(recentList.lastIndex)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        synchronized(lock) {
            recentList.removeAll { it.key == key }
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString().trim().ifEmpty { pkg }
        } catch (_: Exception) {
            pkg
        }
    }

    private fun containsSensitivePattern(combined: String): Boolean {
        val lower = combined.lowercase()
        return lower.contains("otp") ||
            lower.contains("one-time password") ||
            lower.contains("verification code") ||
            lower.contains("security code") ||
            lower.contains("cvv") ||
            lower.contains("mpin") ||
            lower.contains("upi pin") ||
            lower.contains("password")
    }

    companion object {
        private const val MAX_RECENT = 10
        private val lock = Any()
        private val recentList = ArrayList<RecentNotificationItem>(MAX_RECENT)
        @Volatile
        private var instance: VenomNotificationListenerService? = null

        private val MESSAGING_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
            "com.instagram.android",
            "com.facebook.orca",
            "com.snapchat.android"
        )

        fun getRecentNotifications(): List<RecentNotificationItem> = synchronized(lock) {
            recentList.toList()
        }

        fun dismissNotification(key: String): Boolean {
            val svc = instance ?: return false
            return runCatching {
                svc.cancelNotification(key)
                synchronized(lock) { recentList.removeAll { it.key == key } }
                true
            }.getOrDefault(false)
        }

        fun dismissAllNotifications(): Boolean {
            val svc = instance ?: return false
            return runCatching {
                svc.cancelAllNotifications()
                synchronized(lock) { recentList.clear() }
                true
            }.getOrDefault(false)
        }

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val expected = ComponentName(context, VenomNotificationListenerService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            return enabled.split(':').any {
                it.equals(expected, ignoreCase = true) ||
                    it.endsWith("/.data.tools.VenomNotificationListenerService", ignoreCase = true)
            }
        }
    }
}
