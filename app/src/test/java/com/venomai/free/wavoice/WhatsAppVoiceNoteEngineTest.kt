package com.venomai.free.wavoice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppVoiceNoteEngineTest {

    @Test
    fun evaluateSafety_allGood_returnsSafe() {
        val status = WhatsAppVoiceNoteEngine.evaluateSafety(
            isPaidOrAdmin = true,
            isAdminToggleEnabled = true,
            isAccessibilityEnabled = true,
            isCallActive = false,
            isHeadphonesConnected = false,
            isBluetoothAudioConnected = false,
            isSilentOrMuted = false
        )
        assertEquals(VoiceNoteSafetyStatus.SAFE, status)
        assertTrue(status.allowed)
    }

    @Test
    fun evaluateSafety_blocksEachConditionInPriorityOrder() {
        assertEquals(
            VoiceNoteSafetyStatus.BLOCKED_ADMIN_OFF,
            WhatsAppVoiceNoteEngine.evaluateSafety(false, false, false, true, true, true, true)
        )
        assertEquals(
            VoiceNoteSafetyStatus.BLOCKED_PLAN_LOCKED,
            WhatsAppVoiceNoteEngine.evaluateSafety(false, true, true, false, false, false, false)
        )
        assertEquals(
            VoiceNoteSafetyStatus.BLOCKED_ACCESSIBILITY_OFF,
            WhatsAppVoiceNoteEngine.evaluateSafety(true, true, false, false, false, false, false)
        )
        assertEquals(
            VoiceNoteSafetyStatus.BLOCKED_CALL_ACTIVE,
            WhatsAppVoiceNoteEngine.evaluateSafety(true, true, true, true, false, false, false)
        )
        assertEquals(
            VoiceNoteSafetyStatus.BLOCKED_HEADPHONES,
            WhatsAppVoiceNoteEngine.evaluateSafety(true, true, true, false, true, false, false)
        )
        assertEquals(
            VoiceNoteSafetyStatus.BLOCKED_BLUETOOTH,
            WhatsAppVoiceNoteEngine.evaluateSafety(true, true, true, false, false, true, false)
        )
        assertEquals(
            VoiceNoteSafetyStatus.BLOCKED_SILENT_MODE,
            WhatsAppVoiceNoteEngine.evaluateSafety(true, true, true, false, false, false, true)
        )
    }

    @Test
    fun shouldDirectSend_detectsKeywordsWhenEnabled() {
        assertTrue(WhatsAppVoiceNoteEngine.shouldDirectSend("Rahul ko turant bhej do", true))
        assertTrue(WhatsAppVoiceNoteEngine.shouldDirectSend("send it direct now", true))
        assertFalse(WhatsAppVoiceNoteEngine.shouldDirectSend("Rahul ko voice message bhejo", true))
        assertFalse(WhatsAppVoiceNoteEngine.shouldDirectSend("Rahul ko turant bhej do", false))
    }

    @Test
    fun appendHistory_capsAtTwentyItemsNewestFirst() {
        var list = emptyList<WhatsAppVoiceNoteHistoryItem>()
        for (i in 1..25) {
            list = WhatsAppVoiceNoteEngine.appendHistory(
                list,
                WhatsAppVoiceNoteHistoryItem(
                    id = "$i",
                    contactName = "User $i",
                    spokenScript = "Hello $i",
                    toneLabel = "Auto",
                    durationSeconds = 5,
                    status = "SENT",
                    timestampMs = i.toLong()
                )
            )
        }
        assertEquals(20, list.size)
        assertEquals("25", list.first().id)
        assertEquals("6", list.last().id)
    }

    @Test
    fun computeSafeMediaVolume_clampsToRange() {
        assertEquals(12, WhatsAppVoiceNoteEngine.computeSafeMediaVolume(15, 85))
        assertEquals(7, WhatsAppVoiceNoteEngine.computeSafeMediaVolume(15, 20))
        assertEquals(15, WhatsAppVoiceNoteEngine.computeSafeMediaVolume(15, 150))
    }

    @Test
    fun isRealPhoneCallMode_ignoresGeminiLiveCommunicationMode() {
        assertFalse(WhatsAppVoiceNoteEngine.isRealPhoneCallMode(0)) // MODE_NORMAL
        assertTrue(WhatsAppVoiceNoteEngine.isRealPhoneCallMode(1))  // MODE_RINGTONE
        assertTrue(WhatsAppVoiceNoteEngine.isRealPhoneCallMode(2))  // MODE_IN_CALL
        assertFalse(WhatsAppVoiceNoteEngine.isRealPhoneCallMode(3)) // MODE_IN_COMMUNICATION
    }

    @Test
    fun computeMicLockSwipeDistancePx_scalesWithHeightAndClamps() {
        assertEquals(180f, WhatsAppVoiceNoteEngine.computeMicLockSwipeDistancePx(1000), 0.01f)
        assertEquals(336f, WhatsAppVoiceNoteEngine.computeMicLockSwipeDistancePx(2400), 0.01f)
        assertEquals(380f, WhatsAppVoiceNoteEngine.computeMicLockSwipeDistancePx(3200), 0.01f)
    }

    @Test
    fun isCallErrorDialogText_detectsEnglishAndHindiPopups() {
        assertTrue(WhatsAppVoiceNoteEngine.isCallErrorDialogText("Can't record voice messages during a phone call."))
        assertTrue(WhatsAppVoiceNoteEngine.isCallErrorDialogText("Can't record voice right now"))
        assertTrue(WhatsAppVoiceNoteEngine.isCallErrorDialogText("कॉल के दौरान वॉइस मैसेज रिकॉर्ड नहीं कर सकते"))
        assertFalse(WhatsAppVoiceNoteEngine.isCallErrorDialogText("Message sent successfully"))
    }

    @Test
    fun formatExecutionStatusMessage_usesVerifiedSentAndNotSentPrefixes() {
        val ok = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(true, "Rahul", "AI voice note sent to Rahul.")
        assertTrue(ok.startsWith("VERIFIED_SENT:"))
        val fail = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(false, "Rahul", "Mic not found.")
        assertTrue(fail.startsWith("NOT_SENT:"))
        val alreadyPrefixed = WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(false, "Rahul", "NOT_SENT: Cancelled.")
        assertEquals("NOT_SENT: Cancelled.", alreadyPrefixed)
    }

    @Test
    fun sourceInvariants_zeroTtsAndNoLegacyBridgeDirectionsAndNoFalseCallMode() {
        val projectRoot = generateSequence(java.io.File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { java.io.File(it, "app/src/main/java/com/venomai/free/wavoice").exists() }
            ?: return

        val waVoiceDir = java.io.File(projectRoot, "app/src/main/java/com/venomai/free/wavoice")
        waVoiceDir.listFiles { f -> f.extension == "kt" }.orEmpty().forEach { f ->
            val src = f.readText()
            assertFalse("${f.name} must NOT import/use local Android TextToSpeech", src.contains("android.speech.tts.TextToSpeech"))
        }

        val screenSrc = java.io.File(waVoiceDir, "WhatsAppVoiceNoteScreen.kt").readText()
        assertFalse(
            "WhatsAppVoiceNoteScreen must NOT treat MODE_IN_COMMUNICATION as active phone call",
            screenSrc.contains("MODE_IN_COMMUNICATION")
        )

        val gatewaySrc = java.io.File(projectRoot, "app/src/main/java/com/venomai/free/whatsapp/WhatsAppVoiceGateway.kt").readText()
        assertFalse(
            "WhatsAppVoiceGateway must NOT direct users to Settings -> WhatsApp Automation",
            gatewaySrc.contains("Settings -> WhatsApp Automation") || gatewaySrc.contains("Settings -> Automations and Management")
        )
        assertFalse(
            "WhatsAppVoiceGateway must NOT ask users to pair with an 8-digit code",
            gatewaySrc.contains("Please pair your WhatsApp")
        )
    }
}
