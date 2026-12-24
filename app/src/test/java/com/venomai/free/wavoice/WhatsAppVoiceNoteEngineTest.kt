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
}
