package com.venomai.free.wavoice

enum class WhatsAppVoiceNoteToneMode(val id: String, val label: String, val description: String) {
    AUTO_ACTIVE_MOOD("auto", "Auto Active", "Matches Venom's active language & mood"),
    CONTACT_AWARE("contact", "Contact-Aware", "Casual for friends, respectful for family/boss"),
    EXPLICIT_COMMAND("command", "Command Tone", "Uses exact tone requested in your voice command");

    companion object {
        fun fromId(id: String): WhatsAppVoiceNoteToneMode =
            entries.firstOrNull { it.id == id } ?: AUTO_ACTIVE_MOOD
    }
}

enum class WhatsAppVoiceNoteState {
    IDLE,
    CHECKING_SAFETY,
    OPENING_CHAT,
    LOCKING_MIC,
    SPEAKING,
    SENDING,
    SENT,
    CANCELLED,
    FAILED
}

enum class VoiceNoteSafetyStatus(val allowed: Boolean, val userMessage: String) {
    SAFE(true, "Ready to record AI voice message"),
    BLOCKED_PLAN_LOCKED(false, "PRO / MAX or Admin license required for AI Voice Notes"),
    BLOCKED_ADMIN_OFF(false, "Disabled by owner config"),
    BLOCKED_ACCESSIBILITY_OFF(false, "Enable Accessibility Service to hold WhatsApp mic button"),
    BLOCKED_CALL_ACTIVE(false, "Phone call is active — voice note cancelled for safety"),
    BLOCKED_HEADPHONES(false, "Wired headphones connected — unplug so WhatsApp mic can hear Venom"),
    BLOCKED_BLUETOOTH(false, "Bluetooth audio connected — disconnect so loudspeaker plays clearly"),
    BLOCKED_SILENT_MODE(false, "Phone is in Silent/Mute mode — switch to Normal volume first")
}

data class WhatsAppVoiceNoteConfig(
    val enabled: Boolean = true,
    val maxDurationSeconds: Int = 30,
    val tempVolumePercent: Int = 85,
    val defaultToneMode: WhatsAppVoiceNoteToneMode = WhatsAppVoiceNoteToneMode.AUTO_ACTIVE_MOOD,
    val allowDirectSendKeyword: Boolean = true,
    val saveAudioCopyLocally: Boolean = false
) {
    fun clamped(): WhatsAppVoiceNoteConfig = copy(
        maxDurationSeconds = maxDurationSeconds.coerceIn(10, 30),
        tempVolumePercent = tempVolumePercent.coerceIn(50, 100)
    )
}

data class WhatsAppVoiceNoteHistoryItem(
    val id: String,
    val contactName: String,
    val spokenScript: String,
    val toneLabel: String,
    val durationSeconds: Int,
    val status: String,
    val timestampMs: Long
)
