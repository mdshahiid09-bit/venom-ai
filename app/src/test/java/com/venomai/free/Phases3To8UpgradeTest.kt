package com.venomai.free

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.data.tools.VenomToolRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phases3To8UpgradeTest {

    @Test
    fun uiDesignCatalogHasDefaultPlusTwelvePaidThemes() {
        assertEquals(12, UiDesignTheme.paidThemes.size)
        assertEquals(13, UiDesignTheme.entries.size)
        assertFalse(UiDesignTheme.DEFAULT_CLAY.isPremium)
        assertTrue(UiDesignTheme.paidThemes.all { it.isPremium })
    }

    @Test
    fun uiDesignResolveByQueryHandlesNaturalNames() {
        assertEquals(UiDesignTheme.CYBERPUNK_HUD, UiDesignTheme.resolveByQuery("Cyberpunk HUD"))
        assertEquals(UiDesignTheme.LIQUID_GLASS, UiDesignTheme.resolveByQuery("liquid glass"))
        assertEquals(UiDesignTheme.ROYAL_GOLD, UiDesignTheme.resolveByQuery("royal gold luxury"))
        assertEquals(UiDesignTheme.HOLO_MATRIX, UiDesignTheme.resolveByQuery("matrix"))
        assertEquals(UiDesignTheme.DEFAULT_CLAY, UiDesignTheme.resolveByQuery("default"))
        assertNotNull(UiDesignTheme.resolveByQuery("arctic frost"))
    }

    @Test
    fun planEntitlementGatesUiDesignsAndVisionQuota() {
        val freeEnt = PlanEntitlementEngine.resolve(CustomerLicenseState(planTier = PlanTier.FREE))
        assertTrue(freeEnt.isUiDesignAllowed(UiDesignTheme.DEFAULT.id))
        assertFalse(freeEnt.isUiDesignAllowed(UiDesignTheme.CYBERPUNK_HUD.id))
        assertEquals(UiDesignTheme.DEFAULT.id, PlanEntitlementEngine.sanitizeUiDesignForPlan(UiDesignTheme.ROYAL_GOLD.id, freeEnt))
        assertEquals(5, freeEnt.dailyVisionSessionsLimit)
        assertFalse(freeEnt.isDailyVisionExceeded(4))
        assertTrue(freeEnt.isDailyVisionExceeded(5))

        val proEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(
                planTier = PlanTier.PRO,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 86_400_000L * 30
            )
        )
        assertTrue(proEnt.isUiDesignAllowed(UiDesignTheme.CYBERPUNK_HUD.id))
        assertTrue(proEnt.isUiDesignAllowed(UiDesignTheme.SOLARIZED_PAPER.id))
        assertEquals(-1, proEnt.dailyVisionSessionsLimit)
        assertFalse(proEnt.isDailyVisionExceeded(100))
    }

    @Test
    fun smartCategoryGatewayContainsAllPhase4To8Tools() {
        val expected = setOf(
            "read_screen_tool",
            "screen_action_tool",
            "hardware_control_gateway",
            "communication_sos_gateway",
            "productivity_media_gateway",
            "weather_travel_gateway",
            "task_agent_gateway",
            "hidden_terminal_gateway",
            "image_generate",
            "whatsapp_automation_gateway",
            "set_alarm",
            "set_timer",
            "add_note",
            "search_notes",
            "list_notes"
        )
        assertEquals(expected, VenomToolRegistry.GATEWAY_TOOL_NAMES)
    }
}
