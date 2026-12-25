package com.venomai.free.wavoice

/**
 * Pure-Kotlin safety & policy engine for Venom AI WhatsApp Mic-Hold Voice Notes.
 * Enforces all 12 locked requirements cleanly without Android framework coupling.
 */
object WhatsAppVoiceNoteEngine {
    const val MAX_HISTORY_ITEMS: Int = 20
    const val MIN_DURATION_SEC: Int = 10
    const val MAX_DURATION_SEC: Int = 30

    private val directSendKeywords = listOf(
        "turant", "direct", "seedha", "sidha", "immediately", "right now", "bina pooche"
    )

    fun evaluateSafety(
        isPaidOrAdmin: Boolean,
        isAdminToggleEnabled: Boolean,
        isAccessibilityEnabled: Boolean,
        isCallActive: Boolean,
        isHeadphonesConnected: Boolean,
        isBluetoothAudioConnected: Boolean,
        isSilentOrMuted: Boolean
    ): VoiceNoteSafetyStatus = when {
        !isAdminToggleEnabled -> VoiceNoteSafetyStatus.BLOCKED_ADMIN_OFF
        !isPaidOrAdmin -> VoiceNoteSafetyStatus.BLOCKED_PLAN_LOCKED
        !isAccessibilityEnabled -> VoiceNoteSafetyStatus.BLOCKED_ACCESSIBILITY_OFF
        isCallActive -> VoiceNoteSafetyStatus.BLOCKED_CALL_ACTIVE
        isHeadphonesConnected -> VoiceNoteSafetyStatus.BLOCKED_HEADPHONES
        isBluetoothAudioConnected -> VoiceNoteSafetyStatus.BLOCKED_BLUETOOTH
        isSilentOrMuted -> VoiceNoteSafetyStatus.BLOCKED_SILENT_MODE
        else -> VoiceNoteSafetyStatus.SAFE
    }

    fun shouldDirectSend(commandText: String, allowDirectSendKeyword: Boolean): Boolean {
        if (!allowDirectSendKeyword) return false
        val lower = commandText.lowercase()
        return directSendKeywords.any { lower.contains(it) }
    }

    fun estimateDurationSeconds(script: String, maxDurationSec: Int = MAX_DURATION_SEC): Int {
        val words = script.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        if (words == 0) return 0
        // Natural conversational speaking pace ~2.4 words/sec + 2s buffer
        val estimated = kotlin.math.ceil(words / 2.4).toInt() + 2
        return estimated.coerceIn(3, maxDurationSec.coerceIn(MIN_DURATION_SEC, MAX_DURATION_SEC))
    }

    fun appendHistory(
        existing: List<WhatsAppVoiceNoteHistoryItem>,
        entry: WhatsAppVoiceNoteHistoryItem,
        maxItems: Int = MAX_HISTORY_ITEMS
    ): List<WhatsAppVoiceNoteHistoryItem> {
        return (listOf(entry) + existing).take(maxItems.coerceAtLeast(1))
    }

    fun isRealPhoneCallMode(audioMode: Int): Boolean {
        // AudioManager.MODE_RINGTONE = 1, MODE_IN_CALL = 2.
        // Never treat MODE_IN_COMMUNICATION (3, used by Gemini Live) as an active phone call.
        return audioMode == 1 || audioMode == 2
    }

    fun computeMicLockSwipeDistancePx(screenHeightPx: Int): Float {
        return (screenHeightPx * 0.14f).coerceIn(180f, 380f)
    }

    fun isCallErrorDialogText(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("can't record voice messages during a phone call") ||
            lower.contains("can't record voice") ||
            lower.contains("cannot record voice") ||
            lower.contains("during a phone call") ||
            lower.contains("कॉल के दौरान वॉइस")
    }

    fun formatExecutionStatusMessage(
        sent: Boolean,
        contactName: String,
        detail: String
    ): String {
        val safeContact = contactName.ifBlank { "WhatsApp Chat" }
        val cleanDetail = detail.trim()
        return if (sent) {
            if (cleanDetail.isNotEmpty()) "VERIFIED_SENT: $cleanDetail"
            else "VERIFIED_SENT: AI voice note sent to $safeContact."
        } else {
            if (cleanDetail.startsWith("NOT_SENT:")) cleanDetail
            else "NOT_SENT: ${cleanDetail.ifEmpty { "Could not send AI voice note to $safeContact." }}"
        }
    }

    fun computeSafeMediaVolume(currentMax: Int, desiredPercent: Int): Int {
        if (currentMax <= 0) return 0
        val pct = desiredPercent.coerceIn(50, 100)
        return ((currentMax * pct) / 100f).toInt().coerceIn(1, currentMax)
    }
}
