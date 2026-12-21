package com.venomai.free.modes

import com.venomai.free.data.model.PlanTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomModePolicyTest {

    @Test
    fun advancedAgenticRequiresProMaxOrAdmin() {
        assertFalse(VenomModePolicy.isAdvancedAgenticAllowed(PlanTier.FREE, isAdmin = false))
        assertTrue(VenomModePolicy.isAdvancedAgenticAllowed(PlanTier.PRO, isAdmin = false))
        assertTrue(VenomModePolicy.isAdvancedAgenticAllowed(PlanTier.MAX, isAdmin = false))
        assertTrue(VenomModePolicy.isAdvancedAgenticAllowed(PlanTier.FREE, isAdmin = true))
    }

    @Test
    fun resolveEffectiveModeFallsBackToNormalOnFreeOrExpiry() {
        assertEquals(
            VenomExecutionMode.NORMAL,
            VenomModePolicy.resolveEffectiveMode(VenomExecutionMode.ADVANCED_AGENTIC, PlanTier.FREE, isAdmin = false)
        )
        assertEquals(
            VenomExecutionMode.ADVANCED_AGENTIC,
            VenomModePolicy.resolveEffectiveMode(VenomExecutionMode.ADVANCED_AGENTIC, PlanTier.PRO, isAdmin = false)
        )
        assertEquals(
            VenomExecutionMode.NORMAL,
            VenomModePolicy.resolveEffectiveMode(VenomExecutionMode.NORMAL, PlanTier.FREE, isAdmin = false)
        )
    }

    @Test
    fun sensitiveAgenticActionDetectionCoversHighRiskTools() {
        assertTrue(VenomModePolicy.isSensitiveAgenticAction("whatsapp_send_message"))
        assertTrue(VenomModePolicy.isSensitiveAgenticAction("send_email"))
        assertTrue(VenomModePolicy.isSensitiveAgenticAction("place_call"))
        assertTrue(VenomModePolicy.isSensitiveAgenticAction("delete_note"))
        assertFalse(VenomModePolicy.isSensitiveAgenticAction("get_weather"))
        assertFalse(VenomModePolicy.isSensitiveAgenticAction("open_app"))
    }
}
