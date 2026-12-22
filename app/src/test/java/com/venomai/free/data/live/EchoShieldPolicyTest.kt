package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EchoShieldPolicyTest {

    @Test
    fun loudspeakerAlwaysSuppressesUnconfirmedOnsetPcm() {
        assertTrue(
            EchoShieldPolicy.shouldSuppressUnconfirmedOnsetPcm(
                ownerGateActive = false,
                strictEchoGuard = false,
                isHeadsetOrBluetooth = false
            )
        )
        assertTrue(
            EchoShieldPolicy.shouldSuppressUnconfirmedOnsetPcm(
                ownerGateActive = false,
                strictEchoGuard = true,
                isHeadsetOrBluetooth = false
            )
        )
    }

    @Test
    fun headsetAllowsFastOnsetWhenOwnerAndStrictGuardsOff() {
        assertFalse(
            EchoShieldPolicy.shouldSuppressUnconfirmedOnsetPcm(
                ownerGateActive = false,
                strictEchoGuard = false,
                isHeadsetOrBluetooth = true
            )
        )
        assertTrue(
            EchoShieldPolicy.shouldSuppressUnconfirmedOnsetPcm(
                ownerGateActive = true,
                strictEchoGuard = false,
                isHeadsetOrBluetooth = true
            )
        )
        assertTrue(
            EchoShieldPolicy.shouldSuppressUnconfirmedOnsetPcm(
                ownerGateActive = false,
                strictEchoGuard = true,
                isHeadsetOrBluetooth = true
            )
        )
    }

    @Test
    fun strongSpeechRequiredOnLoudspeakerEvenInQuietRoom() {
        assertTrue(
            EchoShieldPolicy.shouldRequireStrongSpeechOnPlayback(
                strictEchoGuard = false,
                isHeadsetOrBluetooth = false
            )
        )
        assertFalse(
            EchoShieldPolicy.shouldRequireStrongSpeechOnPlayback(
                strictEchoGuard = false,
                isHeadsetOrBluetooth = true
            )
        )
    }

    @Test
    fun eventTriggerQueuedWhileModelIsSpeakingAndFlushedAfterTurnComplete() {
        val guard = LiveInterruptGuard()
        guard.onModelOutputStarted()

        assertTrue(guard.queueSpokenDirectiveIfGenerating("Battery is at 20%"))
        assertTrue(guard.isModelGenerating())

        val drained = guard.onTurnComplete()
        assertEquals(listOf("Battery is at 20%"), drained)
        assertFalse(guard.isModelGenerating())
    }
}
