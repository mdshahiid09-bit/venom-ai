package com.venomai.free.data.live

/**
 * Pure-JVM loudspeaker self-interrupt prevention rules (zero Android imports).
 * Prevents speaker echo from leaking to Gemini Live server VAD during unconfirmed DUCK_ONSET
 * while preserving instant fast barge-in on earphones/Bluetooth headsets.
 */
object EchoShieldPolicy {

    /**
     * Returns true when raw mic PCM must be held in bargePreBuffer and replaced with silence
     * during unconfirmed DUCK_ONSET frames (prevents Gemini START_OF_ACTIVITY_INTERRUPTS from
     * aborting its own sentence on loudspeaker echo).
     */
    fun shouldSuppressUnconfirmedOnsetPcm(
        ownerGateActive: Boolean,
        strictEchoGuard: Boolean,
        isHeadsetOrBluetooth: Boolean
    ): Boolean {
        if (ownerGateActive) return true
        // On phone loudspeaker (not headset/BT), ALWAYS hold unconfirmed onset PCM.
        if (!isHeadsetOrBluetooth) return true
        // On headset/BT, suppress only when user explicitly keeps strictEchoGuard enabled.
        return strictEchoGuard
    }

    /**
     * Returns true when strong speech confirmation is required even in a quiet room
     * (blocks quiet-room bypass on phone loudspeaker).
     */
    fun shouldRequireStrongSpeechOnPlayback(
        strictEchoGuard: Boolean,
        isHeadsetOrBluetooth: Boolean
    ): Boolean {
        if (!isHeadsetOrBluetooth) return true
        return strictEchoGuard
    }
}
