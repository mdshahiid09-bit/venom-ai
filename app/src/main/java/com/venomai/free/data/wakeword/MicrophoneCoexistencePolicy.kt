package com.venomai.free.data.wakeword

import android.media.AudioManager

/**
 * Pure decision policy for cooperative Android microphone sharing between Venom AI
 * (background Vosk wake-word + Live Audio) and external apps (Google Gemini, WhatsApp,
 * Phone Calls, Voice Recorder, Camera).
 */
object MicrophoneCoexistencePolicy {

    const val DEFAULT_RESUME_STABLE_MS: Long = 2000L

    /**
     * Returns true when background wake-word listening must immediately stop and release
     * its AudioRecord so an external foreground app or phone call can use the microphone.
     */
    fun shouldYieldWakeWordMic(
        activeRecordingCount: Int,
        anyClientSilenced: Boolean,
        audioMode: Int,
        isVenomLiveActive: Boolean
    ): Boolean {
        if (isVenomLiveActive) return false
        if (anyClientSilenced) return true
        if (activeRecordingCount > 1) return true
        if (audioMode == AudioManager.MODE_IN_CALL ||
            audioMode == AudioManager.MODE_RINGTONE ||
            audioMode == AudioManager.MODE_IN_COMMUNICATION
        ) {
            return true
        }
        return false
    }

    /**
     * Returns true only after external apps have completely released the microphone and
     * audio mode has stayed MODE_NORMAL for at least [requiredStableMs] milliseconds.
     */
    fun isSafeToResumeWakeWordMic(
        activeRecordingCount: Int,
        audioMode: Int,
        idleStableElapsedMs: Long,
        requiredStableMs: Long = DEFAULT_RESUME_STABLE_MS
    ): Boolean {
        if (activeRecordingCount > 0) return false
        if (audioMode != AudioManager.MODE_NORMAL) return false
        return idleStableElapsedMs >= requiredStableMs
    }

    /**
     * Returns true when an active Venom Live Voice session should release its microphone
     * because another app or incoming phone call took exclusive audio focus.
     */
    fun shouldYieldLiveMicOnFocusLoss(
        focusChange: Int,
        audioMode: Int
    ): Boolean {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) return true
        if (audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_RINGTONE) {
            return true
        }
        return false
    }
}
