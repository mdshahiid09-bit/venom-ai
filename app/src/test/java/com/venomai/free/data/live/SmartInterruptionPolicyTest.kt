package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartInterruptionPolicyTest {

    @Test
    fun sustainedSpeechWindowsMatch240To400MsTargets() {
        val high = SmartInterruptionPolicy.thresholdsFor(sensitivityLevel = 2, isCrowd = false, aecActive = true)
        val med = SmartInterruptionPolicy.thresholdsFor(sensitivityLevel = 1, isCrowd = false, aecActive = true)
        val low = SmartInterruptionPolicy.thresholdsFor(sensitivityLevel = 0, isCrowd = false, aecActive = true)

        assertEquals(240, high.requiredFrames * SmartInterruptionPolicy.FRAME_DURATION_MS)
        assertEquals(280, med.requiredFrames * SmartInterruptionPolicy.FRAME_DURATION_MS)
        assertEquals(360, low.requiredFrames * SmartInterruptionPolicy.FRAME_DURATION_MS)
        assertEquals(520, SmartInterruptionPolicy.PRE_ROLL_FRAMES * SmartInterruptionPolicy.FRAME_DURATION_MS)
    }

    @Test
    fun stopCommandMatchesEnglishHinglishAndDevanagari() {
        assertTrue(SmartInterruptionPolicy.isStopCommandText("stop"))
        assertTrue(SmartInterruptionPolicy.isStopCommandText("Ruko zara"))
        assertTrue(SmartInterruptionPolicy.isStopCommandText("bas"))
        assertTrue(SmartInterruptionPolicy.isStopCommandText("बस करो"))
        assertTrue(SmartInterruptionPolicy.isStopCommandText("रुको"))
        assertFalse(SmartInterruptionPolicy.isStopCommandText("hello venom how are you"))
    }

    @Test
    fun stopCommandRejectsVenomSelfSpeechAndSpeakerBleed() {
        assertFalse(
            SmartInterruptionPolicy.shouldAcceptStopCommand(
                recognizedText = "stop",
                recentAssistantOutputText = "You can say stop anytime",
                msSinceAssistantOutput = 1200L,
                micRms = 0.12f,
                speakerOutputRms = 0.20f,
                aecActive = true
            )
        )

        assertFalse(
            SmartInterruptionPolicy.shouldAcceptStopCommand(
                recognizedText = "ruko",
                recentAssistantOutputText = "Here is the weather forecast for today",
                msSinceAssistantOutput = 500L,
                micRms = 0.14f,
                speakerOutputRms = 0.40f,
                aecActive = false
            )
        )

        assertTrue(
            SmartInterruptionPolicy.shouldAcceptStopCommand(
                recognizedText = "bas",
                recentAssistantOutputText = "Aaj Patna mein mausam saaf rahega",
                msSinceAssistantOutput = 400L,
                micRms = 0.15f,
                speakerOutputRms = 0.18f,
                aecActive = true
            )
        )
    }

    @Test
    fun serverVadTuningUsesLowStartSensitivityAndNoInterruptionInNoisyMode() {
        val normal = SmartInterruptionPolicy.resolveServerVadConfig(
            bargeInEnabled = true,
            isNoisyMode = false,
            sensitivityLevel = 1,
            vadSilenceMs = 400
        )
        assertEquals("START_OF_ACTIVITY_INTERRUPTS", normal.activityHandling)
        assertEquals("START_SENSITIVITY_LOW", normal.startOfSpeechSensitivity)
        assertEquals(300, normal.prefixPaddingMs)

        val noisy = SmartInterruptionPolicy.resolveServerVadConfig(
            bargeInEnabled = true,
            isNoisyMode = true,
            sensitivityLevel = 1,
            vadSilenceMs = 400
        )
        assertEquals("NO_INTERRUPTION", noisy.activityHandling)
        assertEquals("START_SENSITIVITY_LOW", noisy.startOfSpeechSensitivity)
    }
}
