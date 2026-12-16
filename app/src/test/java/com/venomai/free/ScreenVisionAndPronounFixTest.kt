package com.venomai.free

import com.venomai.free.automation.ScreenVisionPrivacyGuard
import com.venomai.free.brain.PromptMode
import com.venomai.free.brain.SystemPromptEngine
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VenomGenderOption
import com.venomai.free.data.model.VenomSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenVisionAndPronounFixTest {

    @Test
    fun detectsBankingUpiAndPasswordAppsForAutoPause() {
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.google.android.apps.nbu.paisa.user"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.phonepe.app"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("net.one97.paytm"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.sbi.lotusintouch"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.snapwork.hdfc"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.x8bit.bitwarden"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.google.android.apps.authenticator2"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("Google Pay"))
    }

    @Test
    fun allowsNormalNonSensitiveAppsAndVenomItself() {
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.venomai.free"))
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.google.android.youtube"))
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.whatsapp"))
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.android.chrome"))
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp(""))
    }

    @Test
    fun systemPromptLocksPronounsAndCrispPronunciation() {
        val engine = SystemPromptEngine()
        val settings = VenomSettings(
            venomGender = VenomGenderOption.FEMALE.id,
            preferredLanguageId = "hinglish"
        )
        val prompt = engine.assemble(
            settings = settings,
            memories = emptyList(),
            recentContext = emptyList(),
            mode = PromptMode.LIVE_VOICE,
            userProfile = UserPersonalProfile(gender = "")
        )
        assertTrue(prompt.contains("[8. ADAPTIVE RESPONSE FORMAT — LIVE VOICE]"))
        assertTrue(prompt.contains("Venom A.I. Gender is FEMALE"))
        assertTrue(prompt.contains("Address the user as MALE"))
        assertTrue(prompt.contains("BAY-bee"))
        assertTrue(prompt.contains("zero slurring"))
        assertEquals(true, settings.screenVisionAutoStartOnLaunch)
        assertEquals(true, settings.screenVisionSensitiveAppAutoPause)
        assertEquals(true, settings.screenVisionNeonGlowSync)
    }

    @Test
    fun blocksScreenVisionStrictlyWhenTurnedOffOrSensitiveAppPaused() {
        try {
            ScreenVisionPrivacyGuard.userScreenVisionEnabled = false
            ScreenVisionPrivacyGuard.pausedSensitiveApp = null
            assertTrue(ScreenVisionPrivacyGuard.isScreenVisionBlocked())
            assertTrue(ScreenVisionPrivacyGuard.blockReasonMessage().contains("OFF"))

            ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
            ScreenVisionPrivacyGuard.pausedSensitiveApp = "Google Pay (UPI)"
            assertTrue(ScreenVisionPrivacyGuard.isScreenVisionBlocked())
            assertTrue(ScreenVisionPrivacyGuard.blockReasonMessage().contains("Google Pay"))

            ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
            ScreenVisionPrivacyGuard.pausedSensitiveApp = null
            assertEquals(false, ScreenVisionPrivacyGuard.isScreenVisionBlocked())
            ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
            ScreenVisionPrivacyGuard.userManualOffLock = true
            assertTrue(ScreenVisionPrivacyGuard.isScreenVisionBlocked())
            assertTrue(ScreenVisionPrivacyGuard.blockReasonMessage().contains("OFF"))
        } finally {
            ScreenVisionPrivacyGuard.userManualOffLock = false
            ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
            ScreenVisionPrivacyGuard.pausedSensitiveApp = null
        }
    }
}
