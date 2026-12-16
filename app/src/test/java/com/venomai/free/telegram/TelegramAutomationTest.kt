package com.venomai.free.telegram

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramAutomationTest {

    @Test
    fun paidOnlyPlanGateBlocksFreeAndAllowsProMax() {
        val freeEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.FREE, status = LicenseStatus.FREE)
        )
        assertFalse(TelegramAutomationEngine.isPaidUnlocked(freeEnt))

        val proEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(
                planTier = PlanTier.PRO,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 86_400_000L
            )
        )
        assertTrue(TelegramAutomationEngine.isPaidUnlocked(proEnt))
    }

    @Test
    fun botTokenValidationAndMaskingNeverExposesFullSecret() {
        val sample = "123456789:AAHxyz1234567890abcdef"
        assertTrue(TelegramAutomationEngine.isPlausibleBotToken(sample))
        assertFalse(TelegramAutomationEngine.isPlausibleBotToken("not-a-valid-token"))
        val masked = TelegramAutomationEngine.maskBotToken(sample)
        assertFalse(masked.contains("AAHxyz1234567890"))
        assertTrue(masked.contains("••••"))
    }

    @Test
    fun resolvesSavedChatsByAliasTitleOrIdAndMergesDiscovered() {
        val existing = listOf(
            TelegramSavedChat(chatId = "-10012345", alias = "Dev Group", title = "Venom Devs", chatType = "supergroup")
        )
        val match = TelegramAutomationEngine.resolveSavedChat("dev group", existing)
        assertNotNull(match)
        assertEquals("-10012345", match?.chatId)

        val merged = TelegramAutomationEngine.mergeDiscoveredChats(
            existing = existing,
            discovered = listOf(
                TelegramSavedChat(chatId = "-10012345", alias = "Venom Devs", title = "Venom Devs Updated", chatType = "supergroup"),
                TelegramSavedChat(chatId = "998877", alias = "Shahid", title = "Shahid", chatType = "private")
            )
        )
        assertEquals(2, merged.size)
        // Keeps user custom alias on existing chat
        assertEquals("Dev Group", merged.first { it.chatId == "-10012345" }.alias)
        assertEquals(5, TelegramAutomationEngine.BOTFATHER_SETUP_STEPS.size)
    }
}
