package com.venomai.free

import com.venomai.free.automation.ScreenVisionPrivacyGuard
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator
import com.venomai.free.data.remote.GreetingTemplateVariables
import com.venomai.free.data.remote.RemoteApiGovernanceConfig
import com.venomai.free.data.remote.RemoteRuntimePolicyConfig
import com.venomai.free.data.remote.RemoteVoiceGreetingsConfig
import com.venomai.free.data.remote.RtdbPayloadMapper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeAdminPhaseBTest {

    @After
    fun resetPrivacyGuardState() {
        ScreenVisionPrivacyGuard.updateRemotePolicy(
            screenVisionEnabledGlobally = true,
            extraPackages = emptyList(),
            extraKeywords = emptyList()
        )
        ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
        ScreenVisionPrivacyGuard.userManualOffLock = false
        ScreenVisionPrivacyGuard.pausedSensitiveApp = null
    }

    @Test
    fun parsePublicRootMap_parsesPhaseBNodesCleanly() {
        val raw = mapOf(
            "voice_greetings" to mapOf(
                "enabled" to true,
                "updateAvailablePrompt" to "Hey {user_name}, version {new_version} aa gaya hai!",
                "noLicensePrompt" to "Aap abhi {plan_name} par hain, PRO ₹{price_inr} mein unlock karein.",
                "planExpiredPrompt" to "{user_name}, aapka plan expire ho gaya hai.",
                "festivalPrompt" to "Eid Mubarak {user_name}!",
                "globalSystemPromptAppend" to "Always stay crisp and helpful for {user_name}.",
                "updatedAtMs" to 1765920000000L
            ),
            "api_governance" to mapOf(
                "googleAiStudioUrl" to "https://aistudio.google.com/app/apikey",
                "youtubeTutorialUrl" to "https://youtu.be/venom-api-guide",
                "allowedLiveModels" to listOf("gemini-2.5-flash-native-audio-preview-12-2025", "gemini-3.8-live"),
                "blockedModels" to listOf("gemini-legacy-001"),
                "freeDailyImageQuota" to 5,
                "proDailyImageQuota" to 40,
                "maxDailyImageQuota" to 150,
                "updatedAtMs" to 1765920000001L
            ),
            "runtime_policy" to mapOf(
                "extraVisionBlockedPackages" to listOf("com.custom.vault", "com.zerodha.kite3"),
                "extraVisionBlockedKeywords" to listOf("seed phrase", "recovery key"),
                "wakeWordEnabledGlobally" to false,
                "screenVisionEnabledGlobally" to false,
                "thermalMildCelsius" to 39,
                "thermalAutoCoolCelsius" to 43,
                "orbIdleFpsCap" to 24,
                "orbActiveFpsCap" to 60,
                "updatedAtMs" to 1765920000002L
            )
        )

        val snap = RtdbPayloadMapper.parsePublicRootMap(raw, syncedAtMs = 999L)

        assertTrue(snap.voiceGreetings.enabled)
        assertEquals("Eid Mubarak {user_name}!", snap.voiceGreetings.festivalPrompt)
        assertEquals("Always stay crisp and helpful for {user_name}.", snap.voiceGreetings.globalSystemPromptAppend)

        assertEquals("https://aistudio.google.com/app/apikey", snap.apiGovernance.googleAiStudioUrl)
        assertEquals("https://youtu.be/venom-api-guide", snap.apiGovernance.youtubeTutorialUrl)
        assertEquals(2, snap.apiGovernance.allowedLiveModels.size)
        assertEquals(listOf("gemini-legacy-001"), snap.apiGovernance.blockedModels)
        assertEquals(5, snap.apiGovernance.freeDailyImageQuota)
        assertEquals(40, snap.apiGovernance.proDailyImageQuota)
        assertEquals(150, snap.apiGovernance.maxDailyImageQuota)

        assertEquals(listOf("com.custom.vault", "com.zerodha.kite3"), snap.runtimePolicy.extraVisionBlockedPackages)
        assertEquals(listOf("seed phrase", "recovery key"), snap.runtimePolicy.extraVisionBlockedKeywords)
        assertFalse(snap.runtimePolicy.wakeWordEnabledGlobally)
        assertFalse(snap.runtimePolicy.screenVisionEnabledGlobally)
        assertEquals(39, snap.runtimePolicy.thermalMildCelsius)
        assertEquals(43, snap.runtimePolicy.thermalAutoCoolCelsius)
        assertEquals(24, snap.runtimePolicy.orbIdleFpsCap)
        assertEquals(60, snap.runtimePolicy.orbActiveFpsCap)
    }

    @Test
    fun parsePublicRootMap_defaultsSafelyWhenPhaseBNodesAbsent() {
        val snap = RtdbPayloadMapper.parsePublicRootMap(emptyMap<String, Any>(), syncedAtMs = 1L)
        assertTrue(snap.voiceGreetings.enabled)
        assertEquals("", snap.voiceGreetings.globalSystemPromptAppend)
        assertEquals(AdminPhaseBPolicyEvaluator.DEFAULT_GOOGLE_AI_STUDIO_URL, snap.apiGovernance.googleAiStudioUrl)
        assertTrue(snap.runtimePolicy.wakeWordEnabledGlobally)
        assertTrue(snap.runtimePolicy.screenVisionEnabledGlobally)
    }

    @Test
    fun renderGreetingTemplate_expandsAllFiveVariables() {
        val vars = GreetingTemplateVariables(
            userName = "Shahid",
            planName = "PRO",
            daysLeft = 14,
            newVersion = "1.0.269",
            priceInr = "99"
        )
        val rendered = AdminPhaseBPolicyEvaluator.renderGreetingTemplate(
            "Hi {user_name}, {plan_name} has {days_left}d left. Update {new_version}, renew ₹{price_inr}.",
            vars
        )
        assertEquals("Hi Shahid, PRO has 14d left. Update 1.0.269, renew ₹99.", rendered)
    }

    @Test
    fun buildLiveVoiceDirectivesBlock_respectsEnabledAndFlags() {
        val cfg = RemoteVoiceGreetingsConfig(
            enabled = true,
            updateAvailablePrompt = "Update to {new_version} now.",
            noLicensePrompt = "Activate key for {user_name}.",
            festivalPrompt = "Happy Festival {user_name}!",
            globalSystemPromptAppend = "Be ultra concise."
        )
        val vars = GreetingTemplateVariables(userName = "Shahid", newVersion = "1.0.269")
        val block = AdminPhaseBPolicyEvaluator.buildLiveVoiceDirectivesBlock(
            greetings = cfg,
            vars = vars,
            hasUpdateAvailable = true,
            isFreeUnlicensed = true,
            isPlanExpired = false
        )
        assertTrue(block.contains("Be ultra concise."))
        assertTrue(block.contains("Happy Festival Shahid!"))
        assertTrue(block.contains("Update to 1.0.269 now."))
        assertTrue(block.contains("Activate key for Shahid."))

        val disabledBlock = AdminPhaseBPolicyEvaluator.buildLiveVoiceDirectivesBlock(
            greetings = cfg.copy(enabled = false),
            vars = vars,
            hasUpdateAvailable = true
        )
        assertEquals("", disabledBlock)
    }

    @Test
    fun resolveGovernedLiveModel_enforcesBlocklistAndWhitelist() {
        val gov = RemoteApiGovernanceConfig(
            allowedLiveModels = listOf("gemini-2.5-flash-native-audio-preview-12-2025", "gemini-3.8-live"),
            blockedModels = listOf("gemini-3.8-live")
        )
        val blockedDecision = AdminPhaseBPolicyEvaluator.resolveGovernedLiveModel(
            requestedModelId = "gemini-3.8-live",
            fallbackDefaultModelId = "gemini-2.5-flash-native-audio-preview-12-2025",
            governance = gov
        )
        assertTrue(blockedDecision.wasOverridden)
        assertEquals("gemini-2.5-flash-native-audio-preview-12-2025", blockedDecision.effectiveModelId)

        val unwhitelistedDecision = AdminPhaseBPolicyEvaluator.resolveGovernedLiveModel(
            requestedModelId = "gemini-experimental-99",
            fallbackDefaultModelId = "gemini-2.5-flash-native-audio-preview-12-2025",
            governance = gov
        )
        assertTrue(unwhitelistedDecision.wasOverridden)
        assertEquals("gemini-2.5-flash-native-audio-preview-12-2025", unwhitelistedDecision.effectiveModelId)

        val allowedDecision = AdminPhaseBPolicyEvaluator.resolveGovernedLiveModel(
            requestedModelId = "gemini-2.5-flash-native-audio-preview-12-2025",
            fallbackDefaultModelId = "gemini-2.5-flash-native-audio-preview-12-2025",
            governance = gov
        )
        assertFalse(allowedDecision.wasOverridden)
        assertEquals("gemini-2.5-flash-native-audio-preview-12-2025", allowedDecision.effectiveModelId)
    }

    @Test
    fun resolveDailyImageQuota_andUrls_validateSafely() {
        val gov = RemoteApiGovernanceConfig(
            googleAiStudioUrl = "javascript:alert(1)",
            youtubeTutorialUrl = "https://youtube.com/watch?v=venom",
            freeDailyImageQuota = 2,
            proDailyImageQuota = 30,
            maxDailyImageQuota = 120
        )
        assertEquals(2, AdminPhaseBPolicyEvaluator.resolveDailyImageQuota(PlanTier.FREE, gov))
        assertEquals(30, AdminPhaseBPolicyEvaluator.resolveDailyImageQuota(PlanTier.PRO, gov))
        assertEquals(120, AdminPhaseBPolicyEvaluator.resolveDailyImageQuota(PlanTier.MAX, gov))
        assertEquals(AdminPhaseBPolicyEvaluator.DEFAULT_GOOGLE_AI_STUDIO_URL, AdminPhaseBPolicyEvaluator.resolveGoogleAiStudioUrl(gov))
        assertEquals("https://youtube.com/watch?v=venom", AdminPhaseBPolicyEvaluator.resolveYoutubeTutorialUrl(gov))
    }

    @Test
    fun screenVisionPrivacyGuard_appliesRemoteExtraBlocklistAndGlobalKillSwitch() {
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.zerodha.kite3"))
        assertFalse(ScreenVisionPrivacyGuard.isScreenVisionBlocked())

        ScreenVisionPrivacyGuard.updateRemotePolicy(
            screenVisionEnabledGlobally = false,
            extraPackages = listOf("com.zerodha.kite3"),
            extraKeywords = listOf("seed phrase")
        )

        assertTrue(ScreenVisionPrivacyGuard.isScreenVisionBlocked())
        assertTrue(ScreenVisionPrivacyGuard.blockReasonMessage().contains("owner runtime policy"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.zerodha.kite3"))
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("Wallet Recovery Seed Phrase"))
        // Never block Venom AI itself
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.venomai.free"))
    }
}
