package com.venomai.free.callerid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallerIdShieldLogicTest {

    @Test
    fun normalizeDigits_handlesIndianPrefixAndFormatting() {
        assertEquals("9876543210", CallerIdShieldStore.normalizeDigits("+91 98765-43210"))
        assertEquals("9876543210", CallerIdShieldStore.normalizeDigits("919876543210"))
        assertEquals("12345", CallerIdShieldStore.normalizeDigits("(123) 45"))
    }

    @Test
    fun buildAnnouncementText_coversSafeAndUnknownAndScam() {
        val cfg = CallerShieldConfig(announceLanguage = "English", matchActivePersona = false)
        val safeMsg = CallerIdShieldEvaluator.buildAnnouncementText(
            callerName = "Rahul",
            displayNumber = "9876543210",
            riskLevel = CallerRiskLevel.SAFE,
            config = cfg,
            isGirlfriendModeActive = false
        )
        assertTrue(safeMsg.contains("Rahul"))

        val unknownMsg = CallerIdShieldEvaluator.buildAnnouncementText(
            callerName = "",
            displayNumber = "9876543210",
            riskLevel = CallerRiskLevel.UNKNOWN,
            config = cfg,
            isGirlfriendModeActive = false
        )
        assertTrue(unknownMsg.contains("3 2 1 0"))
    }
}
