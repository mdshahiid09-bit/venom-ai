package com.venomai.free.wavoice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.venomai.free.data.tools.VenomAccessibilityService
import kotlinx.coroutines.delay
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
 * Performs 3-layer mic/audio release before WhatsApp mic hold, plays real Gemini Live audio
 * on loudspeaker via activeSpeakHook (ZERO local Android TextToSpeech), verifies recording lock
 * and Send click, and ALWAYS restores audio mode/focus/volume/speakerphone/mic in finally.
 */
object WhatsAppVoiceNoteController {
    private val activeCancel = AtomicBoolean(false)

    @Volatile var activeSpeakHook: (suspend (String) -> Boolean)? = null
    @Volatile var activePrepareSpeechHook: (suspend (String, Int) -> Boolean)? = null
    @Volatile var activeClearPreparedSpeechHook: (() -> Unit)? = null
    @Volatile var activeAudioReleaseHook: (suspend () -> Any?)? = null
    @Volatile var activeAudioRestoreHook: ((Any?) -> Unit)? = null
    @Volatile var activeEntitlementChecker: (() -> Boolean)? = null

    fun isCancelRequested(): Boolean = activeCancel.get()

    fun cancelActive() {
        activeCancel.set(true)
        runCatching { activeClearPreparedSpeechHook?.invoke() }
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
        // Only real phone calls (MODE_IN_CALL / MODE_RINGTONE) block voice notes — never MODE_IN_COMMUNICATION.
        val callActive = WhatsAppVoiceNoteEngine.isRealPhoneCallMode(am.mode)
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
        openChatAction: (suspend (String) -> Boolean)? = null,
        speakAction: suspend (String) -> Boolean
    ): VoiceNoteExecutionResult {
        activeCancel.set(false)
        val store = WhatsAppVoiceNoteStore(context)
        val config = store.loadConfig()
        val safety = checkLiveSafety(context, isPaidOrAdmin, isAdminToggleEnabled)
        if (!safety.allowed) {
            return VoiceNoteExecutionResult(
                success = false,
                status = safety.name,
                message = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(false, contactName, safety.userMessage)
            )
        }
        val cleanScript = spokenScript.trim()
        if (cleanScript.isEmpty()) {
            return VoiceNoteExecutionResult(
                success = false,
                status = "EMPTY_SCRIPT",
                message = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(false, contactName, "Nothing to speak — voice note cancelled.")
            )
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val prevMode = am.mode
        val prevVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        @Suppress("DEPRECATION")
        val prevSpeaker = am.isSpeakerphoneOn
        val estSec = WhatsAppVoiceNoteEngine.estimateDurationSeconds(cleanScript, config.maxDurationSeconds)

        var finalStatus = "FAILED"
        var finalMsg = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(false, contactName, "Could not complete voice note.")
        var ok = false
        var audioReleaseSnapshot: Any? = null

        try {
            // Step 1: Pre-synthesize real Gemini Live audio BEFORE releasing mic or holding WhatsApp's button
            // so there is zero startup silence and network failures abort cleanly without touching WhatsApp.
            val prepHook = activePrepareSpeechHook
            if (prepHook != null) {
                val prepared = withTimeoutOrNull((config.maxDurationSeconds + 22) * 1000L) {
                    prepHook(cleanScript, config.maxDurationSeconds)
                } ?: false
                if (activeCancel.get()) {
                    finalStatus = "CANCELLED"
                    finalMsg = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(false, contactName, "Voice note cancelled before recording.")
                    return VoiceNoteExecutionResult(false, finalStatus, finalMsg, estSec)
                }
                if (!prepared) {
                    finalStatus = "SPEECH_SYNTH_FAILED"
                    finalMsg = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(
                        false,
                        contactName,
                        "Could not generate real Gemini Live voice audio. Check internet connection and API key."
                    )
                    return VoiceNoteExecutionResult(false, finalStatus, finalMsg, estSec)
                }
            }

            // Step 2: 3-layer mic/audio release (AudioRecord -> AudioFocusRequest -> MODE_NORMAL) + ~500ms settle.
            audioReleaseSnapshot = runCatching { activeAudioReleaseHook?.invoke() }.getOrNull()
            runCatching { am.mode = AudioManager.MODE_NORMAL }
            delay(500L)

            val targetVol = WhatsAppVoiceNoteEngine.computeSafeMediaVolume(maxVolume, config.tempVolumePercent)
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0) }
            @Suppress("DEPRECATION")
            runCatching { am.isSpeakerphoneOn = true }

            // Step 3: Auto-open recipient chat if WhatsApp isn't already inside it.
            if (openChatAction != null && !VenomAccessibilityService.isWhatsAppChatOpenFor(contactName)) {
                val opened = runCatching { openChatAction(contactName) }.getOrDefault(false)
                if (!opened) {
                    finalStatus = "CHAT_OPEN_FAILED"
                    finalMsg = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(
                        false,
                        contactName,
                        "Could not open WhatsApp chat for $contactName. Open the chat manually and try again."
                    )
                    return VoiceNoteExecutionResult(false, finalStatus, finalMsg, estSec)
                }
                delay(450L)
            }

            // Step 4: Dismiss call-error popup (up to 2x), density-aware hold-and-swipe, await gesture, verify lock.
            val lockResult = VenomAccessibilityService.performHoldAndLockWhatsAppMicVerified()
            if (lockResult != VenomAccessibilityService.WhatsAppMicLockResult.LOCKED) {
                val (code, reason) = when (lockResult) {
                    VenomAccessibilityService.WhatsAppMicLockResult.SERVICE_NOT_RUNNING ->
                        "ACCESSIBILITY_OFF" to "Accessibility Service is not running."
                    VenomAccessibilityService.WhatsAppMicLockResult.NOT_IN_WHATSAPP ->
                        "NOT_IN_WHATSAPP" to "WhatsApp chat is not open in the foreground."
                    VenomAccessibilityService.WhatsAppMicLockResult.CALL_ERROR_POPUP ->
                        "CALL_ERROR_POPUP" to "WhatsApp showed 'Can't record voice messages during a phone call.' Wait a second or close other voice apps and retry."
                    VenomAccessibilityService.WhatsAppMicLockResult.MIC_NOT_FOUND ->
                        "MIC_NOT_FOUND" to "Open a WhatsApp chat first — voice mic button was not found."
                    VenomAccessibilityService.WhatsAppMicLockResult.GESTURE_CANCELLED ->
                        "GESTURE_CANCELLED" to "Hold-and-lock mic gesture was cancelled by Android."
                    else ->
                        "NOT_LOCKED" to "WhatsApp did not enter locked recording mode — aborted cleanly."
                }
                finalStatus = code
                finalMsg = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(false, contactName, reason)
            } else {
                // Step 5: Speak confirmed script aloud via real Gemini Live loudspeaker playback.
                val spoke = withTimeoutOrNull((config.maxDurationSeconds + 10) * 1000L) {
                    if (activeCancel.get()) false else speakAction(cleanScript)
                } ?: false

                if (activeCancel.get() || !spoke) {
                    VenomAccessibilityService.tapWhatsAppVoiceTrash()
                    finalStatus = if (activeCancel.get()) "CANCELLED" else "SPEECH_FAILED"
                    val reason = if (activeCancel.get()) {
                        "Voice note cancelled & deleted."
                    } else {
                        "AI voice playback did not finish — recording deleted safely."
                    }
                    finalMsg = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(false, contactName, reason)
                } else {
                    // Step 6: Tap Send (verified retry) or trash on failure.
                    val sent = VenomAccessibilityService.tapWhatsAppVoiceSendVerified()
                    if (sent) {
                        ok = true
                        finalStatus = "SENT"
                        finalMsg = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(
                            true,
                            contactName,
                            "AI voice note sent to $contactName."
                        )
                    } else {
                        VenomAccessibilityService.tapWhatsAppVoiceTrash()
                        finalStatus = "SEND_FAILED"
                        finalMsg = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(
                            false,
                            contactName,
                            "Could not tap WhatsApp Send — recording deleted safely."
                        )
                    }
                }
            }
        } finally {
            runCatching { activeClearPreparedSpeechHook?.invoke() }
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, prevVolume, 0) }
            val restoreHook = activeAudioRestoreHook
            if (restoreHook != null && audioReleaseSnapshot != null) {
                runCatching { restoreHook(audioReleaseSnapshot) }
            } else {
                runCatching { if (am.mode != prevMode) am.mode = prevMode }
                @Suppress("DEPRECATION")
                runCatching { am.isSpeakerphoneOn = prevSpeaker }
            }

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
