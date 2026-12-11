package com.venomai.free.data.wakeword

import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicrophoneCoexistencePolicyTest {

    @Test
    fun wakeWordYieldsImmediatelyWhenClientSilencedOrExternalAppRecords() {
        assertTrue(
            MicrophoneCoexistencePolicy.shouldYieldWakeWordMic(
                activeRecordingCount = 1,
                anyClientSilenced = true,
                audioMode = AudioManager.MODE_NORMAL,
                isVenomLiveActive = false
            )
        )
        assertTrue(
            MicrophoneCoexistencePolicy.shouldYieldWakeWordMic(
                activeRecordingCount = 2,
                anyClientSilenced = false,
                audioMode = AudioManager.MODE_NORMAL,
                isVenomLiveActive = false
            )
        )
        assertTrue(
            MicrophoneCoexistencePolicy.shouldYieldWakeWordMic(
                activeRecordingCount = 1,
                anyClientSilenced = false,
                audioMode = AudioManager.MODE_IN_COMMUNICATION,
                isVenomLiveActive = false
            )
        )
        // Normal single Vosk recording must stay active
        assertFalse(
            MicrophoneCoexistencePolicy.shouldYieldWakeWordMic(
                activeRecordingCount = 1,
                anyClientSilenced = false,
                audioMode = AudioManager.MODE_NORMAL,
                isVenomLiveActive = false
            )
        )
        // Never double-trigger while Venom's own Live session is active
        assertFalse(
            MicrophoneCoexistencePolicy.shouldYieldWakeWordMic(
                activeRecordingCount = 2,
                anyClientSilenced = true,
                audioMode = AudioManager.MODE_IN_COMMUNICATION,
                isVenomLiveActive = true
            )
        )
    }

    @Test
    fun wakeWordResumesOnlyAfterExternalMicIsIdleAndStable() {
        assertFalse(
            MicrophoneCoexistencePolicy.isSafeToResumeWakeWordMic(
                activeRecordingCount = 1,
                audioMode = AudioManager.MODE_NORMAL,
                idleStableElapsedMs = 3000L
            )
        )
        assertFalse(
            MicrophoneCoexistencePolicy.isSafeToResumeWakeWordMic(
                activeRecordingCount = 0,
                audioMode = AudioManager.MODE_IN_COMMUNICATION,
                idleStableElapsedMs = 3000L
            )
        )
        assertFalse(
            MicrophoneCoexistencePolicy.isSafeToResumeWakeWordMic(
                activeRecordingCount = 0,
                audioMode = AudioManager.MODE_NORMAL,
                idleStableElapsedMs = 1200L
            )
        )
        assertTrue(
            MicrophoneCoexistencePolicy.isSafeToResumeWakeWordMic(
                activeRecordingCount = 0,
                audioMode = AudioManager.MODE_NORMAL,
                idleStableElapsedMs = 2000L
            )
        )
    }

    @Test
    fun liveMicYieldsOnPermanentAudioFocusLossOrIncomingCall() {
        assertTrue(
            MicrophoneCoexistencePolicy.shouldYieldLiveMicOnFocusLoss(
                focusChange = AudioManager.AUDIOFOCUS_LOSS,
                audioMode = AudioManager.MODE_IN_COMMUNICATION
            )
        )
        assertTrue(
            MicrophoneCoexistencePolicy.shouldYieldLiveMicOnFocusLoss(
                focusChange = AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                audioMode = AudioManager.MODE_IN_CALL
            )
        )
        assertFalse(
            MicrophoneCoexistencePolicy.shouldYieldLiveMicOnFocusLoss(
                focusChange = AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
                audioMode = AudioManager.MODE_IN_COMMUNICATION
            )
        )
    }
}
