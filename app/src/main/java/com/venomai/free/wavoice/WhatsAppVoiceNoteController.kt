package com.venomai.free.wavoice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.venomai.free.data.tools.VenomAccessibilityService
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class VoiceNoteExecutionResult(
    val success: Boolean,
    val status: String,
    val message: String,
    val durationSeconds: Int = 0
)

/**
 * Isolated runtime controller for WhatsApp Mic-Hold AI Voice Messages.
 * Snapshots & always restores phone volume/speakerphone in finally.
 */
object WhatsAppVoiceNoteController {
    private val activeCancel = AtomicBoolean(false)
    @Volatile var activeSpeakHook: (suspend (String) -> Boolean)? = null

    fun cancelActive() {
        activeCancel.set(true)
        VenomAccessibilityService.tapWhatsAppVoiceTrash()
    }

    fun checkLiveSafety(
        context: Context,
        isPaidOrAdmin: Boolean,
        isAdminToggleEnabled: Boolean = true
    ): VoiceNoteSafetyStatus {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val headphones = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val bluetooth = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
        val callActive = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_RINGTONE
        val silent = am.ringerMode == AudioManager.RINGER_MODE_SILENT
        return WhatsAppVoiceNoteEngine.evaluateSafety(
            isPaidOrAdmin = isPaidOrAdmin,
            isAdminToggleEnabled = isAdminToggleEnabled,
            isAccessibilityEnabled = VenomAccessibilityService.isServiceEnabled(context),
            isCallActive = callActive,
            isHeadphonesConnected = headphones,
            isBluetoothAudioConnected = bluetooth,
            isSilentOrMuted = silent
        )
    }

    suspend fun executeHoldSpeakAndSend(
        context: Context,
        contactName: String,
        spokenScript: String,
        toneLabel: String,
        isPaidOrAdmin: Boolean,
        isAdminToggleEnabled: Boolean = true,
        speakAction: suspend (String) -> Boolean
    ): VoiceNoteExecutionResult {
        activeCancel.set(false)
        val store = WhatsAppVoiceNoteStore(context)
        val config = store.loadConfig()
        val safety = checkLiveSafety(context, isPaidOrAdmin, isAdminToggleEnabled)
        if (!safety.allowed) {
            return VoiceNoteExecutionResult(false, safety.name, safety.userMessage)
        }
        val cleanScript = spokenScript.trim()
        if (cleanScript.isEmpty()) {
            return VoiceNoteExecutionResult(false, "EMPTY_SCRIPT", "Nothing to speak — voice note cancelled.")
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val prevMode = am.mode
        val prevVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        @Suppress("DEPRECATION")
        val prevSpeaker = am.isSpeakerphoneOn
        val estSec = WhatsAppVoiceNoteEngine.estimateDurationSeconds(cleanScript, config.maxDurationSeconds)

        var finalStatus = "FAILED"
        var finalMsg = "Could not complete voice note."
        var ok = false

        try {
            val targetVol = WhatsAppVoiceNoteEngine.computeSafeMediaVolume(maxVolume, config.tempVolumePercent)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = true

            if (prevMode == AudioManager.MODE_IN_COMMUNICATION) {
                runCatching { am.mode = AudioManager.MODE_NORMAL }
                kotlinx.coroutines.delay(450L)
            }
            val locked = VenomAccessibilityService.performHoldAndLockWhatsAppMic()
            if (!locked) {
                finalStatus = "MIC_NOT_FOUND"
                finalMsg = "Open a WhatsApp chat first — voice mic button was not found."
            } else {
                val spoke = withTimeoutOrNull((config.maxDurationSeconds + 3) * 1000L) {
                    if (activeCancel.get()) false else speakAction(cleanScript)
                } ?: false

                if (activeCancel.get() || !spoke) {
                    VenomAccessibilityService.tapWhatsAppVoiceTrash()
                    finalStatus = if (activeCancel.get()) "CANCELLED" else "SPEECH_FAILED"
                    finalMsg = if (activeCancel.get()) "Voice note cancelled & deleted." else "AI speech stopped — recording deleted safely."
                } else {
                    val sent = VenomAccessibilityService.tapWhatsAppVoiceSend()
                    if (sent) {
                        ok = true
                        finalStatus = "SENT"
                        finalMsg = "AI voice note sent to $contactName."
                    } else {
                        VenomAccessibilityService.tapWhatsAppVoiceTrash()
                        finalStatus = "SEND_FAILED"
                        finalMsg = "Could not tap WhatsApp Send — recording deleted safely."
                    }
                }
            }
        } finally {
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, prevVolume, 0) }
            runCatching { if (am.mode != prevMode) am.mode = prevMode }
            @Suppress("DEPRECATION")
            runCatching { am.isSpeakerphoneOn = prevSpeaker }

            val entry = WhatsAppVoiceNoteHistoryItem(
                id = UUID.randomUUID().toString(),
                contactName = contactName.ifBlank { "WhatsApp Chat" },
                spokenScript = cleanScript,
                toneLabel = toneLabel,
                durationSeconds = estSec,
                status = finalStatus,
                timestampMs = System.currentTimeMillis()
            )
            store.saveHistory(WhatsAppVoiceNoteEngine.appendHistory(store.loadHistory(), entry))
        }

        return VoiceNoteExecutionResult(ok, finalStatus, finalMsg, estSec)
    }
}
