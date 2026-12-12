package com.venomai.free.comms

import android.content.Context
import android.provider.Settings
import java.util.concurrent.ConcurrentHashMap

data class MessageAlertConfig(
    val alertsEnabled: Boolean = false,
    val allowedPackages: Set<String> = emptySet(),
    val minSilenceGapMs: Long = 3500L,
    val maxAlertsPerMinutePerApp: Int = 3
)

data class IncomingNotificationEvent(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val isSilent: Boolean,
    val isOngoing: Boolean,
    val isGroupSummary: Boolean,
    val isCallCategory: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

sealed class AlertFilterDecision {
    data class Speak(val spokenText: String, val isOtpRedacted: Boolean) : AlertFilterDecision()
    data class Skip(val reason: String) : AlertFilterDecision()
}

object NotificationAlertFilter {
    private val OTP_REGEX = Regex(
        pattern = "(?i)\\b(?:otp|one[ -]?time[ -]?(?:password|code|pin)|verification\\s*code|passcode|login\\s*code)\\b|\\b\\d{4,8}\\b(?=.*\\b(?:otp|code|verify|valid|bank)\\b)"
    )
    private val VOICE_MUTE_REGEX = Regex(
        pattern = "(?i)(?:venom\\s*ko\\s*mat\\s*batao|messages?\\s*mat\\s*batao|notification\\s*mat\\s*batao|stop\\s*message\\s*alerts)"
    )

    private val perAppTimestamps = ConcurrentHashMap<String, ArrayDeque<Long>>()

    fun isVoiceDisableCommand(transcript: String): Boolean = VOICE_MUTE_REGEX.containsMatchIn(transcript)

    fun isNotificationAccessGranted(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        return enabled.contains(context.packageName)
    }

    fun evaluate(
        event: IncomingNotificationEvent,
        config: MessageAlertConfig,
        ownPackageName: String,
        isUserOrAiSpeaking: Boolean,
        msSinceLastSpeech: Long
    ): AlertFilterDecision {
        if (!config.alertsEnabled) {
            return AlertFilterDecision.Skip("alerts_disabled")
        }
        if (config.allowedPackages.isEmpty() || event.packageName !in config.allowedPackages) {
            return AlertFilterDecision.Skip("app_not_selected")
        }
        if (event.packageName == ownPackageName) {
            return AlertFilterDecision.Skip("own_app_notification")
        }
        if (event.isSilent || event.isOngoing || event.isGroupSummary || event.isCallCategory) {
            return AlertFilterDecision.Skip("filtered_system_or_call_or_ongoing")
        }
        if (isUserOrAiSpeaking || msSinceLastSpeech < config.minSilenceGapMs) {
            return AlertFilterDecision.Skip("active_speech_no_interrupt")
        }

        // Rate limit: max 3 alerts per minute per app
        val queue = perAppTimestamps.getOrPut(event.packageName) { ArrayDeque() }
        synchronized(queue) {
            val cutoff = event.timestampMs - 60_000L
            while (queue.isNotEmpty() && queue.first() < cutoff) {
                queue.removeFirst()
            }
            if (queue.size >= config.maxAlertsPerMinutePerApp) {
                return AlertFilterDecision.Skip("rate_limited_3_per_min")
            }
            queue.addLast(event.timestampMs)
        }

        val combined = "${event.title} ${event.text}".trim()
        if (OTP_REGEX.containsMatchIn(combined)) {
            return AlertFilterDecision.Speak(
                spokenText = "${event.appLabel} se ek one-time verification code aaya hai.",
                isOtpRedacted = true
            )
        }

        val sender = event.title.trim().ifEmpty { event.appLabel }
        return AlertFilterDecision.Speak(
            spokenText = "${event.appLabel} par $sender ka naya message aaya hai.",
            isOtpRedacted = false
        )
    }

    fun resetRateLimitsForTest() {
        perAppTimestamps.clear()
    }
}

class MessageAlertStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): MessageAlertConfig = MessageAlertConfig(
        alertsEnabled = prefs.getBoolean(KEY_ENABLED, false),
        allowedPackages = prefs.getStringSet(KEY_PACKAGES, emptySet())?.toSet() ?: emptySet()
    )

    fun save(config: MessageAlertConfig) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, config.alertsEnabled)
            .putStringSet(KEY_PACKAGES, config.allowedPackages)
            .apply()
    }

    fun disableByVoice() {
        prefs.edit().putBoolean(KEY_ENABLED, false).apply()
    }

    companion object {
        private const val PREFS_NAME = "venom_message_alerts_prefs"
        private const val KEY_ENABLED = "alerts_enabled"
        private const val KEY_PACKAGES = "allowed_packages"
    }
}

/**
 * Lightweight singleton bus bridging VenomNotificationListenerService -> VenomViewModel
 * without touching or duplicating the existing listener service declaration.
 */
object MessageAlertRuntimeBus {
    @Volatile
    var onNotificationReceived: ((IncomingNotificationEvent) -> Unit)? = null
}
