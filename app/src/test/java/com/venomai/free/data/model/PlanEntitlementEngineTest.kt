package com.venomai.free.data.model

import com.venomai.free.data.remote.RemoteFeatureFlags
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanEntitlementEngineTest {

    @Test
    fun allPlansRequireUserOwnGeminiApiKey() {
        val free = PlanEntitlementEngine.resolve(CustomerLicenseState(planTier = PlanTier.FREE, status = LicenseStatus.FREE))
        val pro = PlanEntitlementEngine.resolve(CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.ACTIVE))
        val max = PlanEntitlementEngine.resolve(CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.ACTIVE))
        assertTrue(free.requiresUserOwnApiKey)
        assertTrue(pro.requiresUserOwnApiKey)
        assertTrue(max.requiresUserOwnApiKey)
    }

    @Test
    fun freePlanAllowsOneHourVoiceChatOnlyAndLocksAll21ToolsAndPremiumFeatures() {
        val free = PlanEntitlementEngine.resolve(CustomerLicenseState())
        assertEquals(PlanTier.FREE, free.effectivePlan)
        assertEquals(3600, free.dailyVoiceSecondsLimit)
        assertEquals(0, free.defaultValidityDays)
        assertFalse(free.allToolsAllowed)
        assertEquals(48, free.blockedTools.size)
        assertFalse("set_edge_style" in free.blockedTools)
        assertFalse("update_edge_setting" in free.blockedTools)
        assertTrue("task_agent_gateway" in free.blockedTools)
        assertTrue("hidden_terminal_gateway" in free.blockedTools)
        assertTrue("whatsapp_automation_gateway" in free.blockedTools)
        assertTrue("set_torch" in free.blockedTools)
        assertTrue("get_time" in free.blockedTools)
        assertTrue("send_whatsapp_message" in free.blockedTools)
        assertFalse(free.customInstructionsAllowed)
        assertFalse(free.girlfriendModeAllowed)
        assertFalse(free.futureFeaturesIncluded)
        assertTrue(free.isModelAllowed("gemini-3.8-live"))
        assertFalse(free.isModelAllowed("gemini-4-live"))
        assertTrue(free.isVoiceAllowed("Fenrir"))
        assertFalse(free.isVoiceAllowed("Kore"))
        assertTrue(free.isOrbAllowed(OrbStyle.NEON_PULSE.id))
        assertFalse(free.isOrbAllowed(OrbStyle.QUANTUM_SINGULARITY.id))
    }

    @Test
    fun freePlanRespectsAdminRtdbCustomizationPolicy() {
        val customPolicy = RemoteFreePlanPolicy(
            dailyVoiceMinutes = 30,
            allowToolsOnFree = true,
            allowPremiumFeaturesOnFree = true,
            allowGirlfriendModeOnFree = true,
            freeGirlfriendDailyMinutes = 10,
            lockMessage = "Custom admin lock message"
        )
        val free = PlanEntitlementEngine.resolve(CustomerLicenseState(), customPolicy)
        assertEquals(1800, free.dailyVoiceSecondsLimit)
        assertTrue(free.allToolsAllowed)
        assertTrue(free.blockedTools.isEmpty())
        assertTrue(free.customInstructionsAllowed)
        assertEquals(2500, free.maxCustomInstructionChars)
        assertEquals(25, free.maxContextTurns)
        assertTrue(free.girlfriendModeAllowed)
        assertEquals(600, free.dailyGirlfriendSecondsLimit)
        assertFalse(free.isDailyGirlfriendTimeExceeded(599))
        assertTrue(free.isDailyGirlfriendTimeExceeded(600))
        assertTrue(free.isModelAllowed("gemini-4-live"))
        assertTrue(free.isModelAllowed("gemini-3.8-live-extended-thinking"))
        assertTrue(free.isVoiceAllowed("Kore"))
        assertTrue(free.isOrbAllowed(OrbStyle.QUANTUM_SINGULARITY.id))
        assertEquals("Custom admin lock message", free.freeLockMessage)

        val gfOffOnly = PlanEntitlementEngine.resolve(
            CustomerLicenseState(),
            customPolicy.copy(allowGirlfriendModeOnFree = false)
        )
        assertFalse(gfOffOnly.girlfriendModeAllowed)
        assertEquals(0, gfOffOnly.dailyGirlfriendSecondsLimit)
        // Turning Free GF OFF must leave PRO/MAX completely unaffected
        val proStillOn = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.ACTIVE),
            customPolicy.copy(allowGirlfriendModeOnFree = false)
        )
        assertTrue(proStillOn.girlfriendModeAllowed)
        assertEquals(-1, proStillOn.dailyGirlfriendSecondsLimit)

        val turnedOff = PlanEntitlementEngine.resolve(
            CustomerLicenseState(),
            customPolicy.copy(
                allowToolsOnFree = false,
                allowPremiumFeaturesOnFree = false,
                allowGirlfriendModeOnFree = false
            )
        )
        assertFalse(turnedOff.allToolsAllowed)
        assertFalse(turnedOff.customInstructionsAllowed)
        assertFalse(turnedOff.girlfriendModeAllowed)
        assertFalse(turnedOff.isModelAllowed("gemini-4-live"))
        assertFalse(turnedOff.isVoiceAllowed("Kore"))
        assertFalse(turnedOff.isOrbAllowed(OrbStyle.QUANTUM_SINGULARITY.id))
    }

    @Test
    fun proPlanUnlocksAll21ToolsAllCurrentFeaturesAndUnlimitedVoiceForOneMonth() {
        val pro = PlanEntitlementEngine.resolve(CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.ACTIVE))
        assertEquals(PlanTier.PRO, pro.effectivePlan)
        assertEquals(30, pro.defaultValidityDays)
        assertEquals(-1, pro.dailyVoiceSecondsLimit)
        assertNull(pro.remainingDailyVoiceSeconds(5000))
        assertFalse(pro.isDailyVoiceTimeExceeded(5000))
        assertTrue(pro.allToolsAllowed)
        assertTrue(pro.blockedTools.isEmpty())
        assertEquals(20, pro.maxToolsPerTurn)
        assertEquals(2500, pro.maxCustomInstructionChars)
        assertTrue(pro.customInstructionsAllowed)
        assertTrue(pro.girlfriendModeAllowed)
        assertTrue(pro.isModelAllowed("gemini-4-live"))
        assertTrue(pro.isModelAllowed("gemini-3.8-live-extended-thinking"))
        assertTrue(pro.futureFeaturesIncluded)
    }

    @Test
    fun maxPlanIncludesAllProBenefitsPlusFutureFeaturesForOneYear() {
        val max = PlanEntitlementEngine.resolve(CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.ACTIVE))
        assertEquals(PlanTier.MAX, max.effectivePlan)
        assertEquals(365, max.defaultValidityDays)
        assertEquals(-1, max.dailyVoiceSecondsLimit)
        assertTrue(max.allToolsAllowed)
        assertTrue(max.blockedTools.isEmpty())
        assertEquals(40, max.maxContextTurns)
        assertEquals(150, max.maxMemories)
        assertEquals(20, max.maxToolsPerTurn)
        assertEquals(2500, max.maxCustomInstructionChars)
        assertTrue(max.girlfriendModeAllowed)
        assertTrue(max.futureFeaturesIncluded)
        assertTrue(max.isModelAllowed("gemini-3.8-live-extended-thinking"))
    }

    @Test
    fun expiredOrRevokedLicenseRevertsSafelyToFreeOneHourVoiceAndLockedTools() {
        val revoked = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.REVOKED)
        )
        assertEquals(PlanTier.FREE, revoked.effectivePlan)
        assertEquals(3600, revoked.dailyVoiceSecondsLimit)
        assertFalse(revoked.allToolsAllowed)
        assertFalse(revoked.girlfriendModeAllowed)
        assertFalse(revoked.futureFeaturesIncluded)
    }

    @Test
    fun sanitizersFallBackSafelyWhenDowngradedToFree() {
        val free = PlanEntitlementEngine.resolve(CustomerLicenseState())
        assertEquals("gemini-3.8-live", PlanEntitlementEngine.sanitizeModelForPlan("gemini-4-live", free))
        assertEquals(VoiceCatalog.DEFAULT_VOICE_ID, PlanEntitlementEngine.sanitizeVoiceForPlan("Kore", free))
        assertEquals(OrbStyle.DEFAULT.id, PlanEntitlementEngine.sanitizeOrbForPlan(OrbStyle.QUANTUM_SINGULARITY.id, free))
    }

    @Test
    fun dailyVoiceTimeLimitAccuratelyEnforcesOneHourCap() {
        val free = PlanEntitlementEngine.resolve(CustomerLicenseState())
        assertFalse(free.isDailyVoiceTimeExceeded(3599))
        assertEquals(1, free.remainingDailyVoiceSeconds(3599))
        assertTrue(free.isDailyVoiceTimeExceeded(3600))
        assertEquals(0, free.remainingDailyVoiceSeconds(3600))
    }

    @Test
    fun ownerVoiceIdIsEnabledAcrossAllPlans() {
        val freeEnt = PlanEntitlementEngine.resolve(CustomerLicenseState(planTier = PlanTier.FREE, status = LicenseStatus.FREE))
        assertTrue(freeEnt.ownerVoiceIdAllowed)

        val proEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(
                planTier = PlanTier.PRO,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 86_400_000L
            )
        )
        assertTrue(proEnt.ownerVoiceIdAllowed)

        val maxEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(
                planTier = PlanTier.MAX,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 86_400_000L
            )
        )
        assertTrue(maxEnt.ownerVoiceIdAllowed)
    }

    @Test
    fun featureFlagsCanDisableGirlfriendModeEvenOnMaxPlan() {
        val maxEntDisabled = PlanEntitlementEngine.resolve(
            licenseState = CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.ACTIVE),
            freePolicy = RemoteFreePlanPolicy(),
            featureFlags = RemoteFeatureFlags(girlfriendModeEnabled = false)
        )
        assertFalse(maxEntDisabled.girlfriendModeAllowed)
    }

    @Test
    fun adminMasterKeyGrantsUnlimitedLifetimeCapacity() {
        val adminEnt = PlanEntitlementEngine.resolve(
            licenseState = CustomerLicenseState(
                planTier = PlanTier.MAX,
                status = LicenseStatus.ACTIVE,
                licenseKeyId = "VNM-ADMIN-TEST-0001",
                expiresAtMs = 0L,
                maxDevices = 999,
                entitlements = listOf("owner_master", "admin_lifetime", "unlimited_lifetime")
            )
        )
        assertTrue(adminEnt.isAdminUnlimited)
        assertEquals(-1, adminEnt.dailyVoiceSecondsLimit)
        assertEquals(-1, adminEnt.defaultValidityDays)
        assertTrue(adminEnt.allToolsAllowed)
        assertTrue(adminEnt.futureFeaturesIncluded)
    }

    @Test
    fun formatMinutesAndSecondsSupportCustomLimitsCleanly() {
        assertEquals("10m", PlanEntitlementEngine.formatMinutesShort(10))
        assertEquals("1h", PlanEntitlementEngine.formatMinutesShort(60))
        assertEquals("1h 30m", PlanEntitlementEngine.formatMinutesShort(90))
        assertEquals("2h", PlanEntitlementEngine.formatMinutesShort(120))
        assertEquals("02:15", PlanEntitlementEngine.formatSecondsShort(135))
        assertEquals("1h 05m 10s", PlanEntitlementEngine.formatSecondsShort(3910))

        val twoHoursFree = PlanEntitlementEngine.resolve(
            licenseState = CustomerLicenseState(),
            freePolicy = RemoteFreePlanPolicy(dailyVoiceMinutes = 120)
        )
        assertEquals(7200, twoHoursFree.dailyVoiceSecondsLimit)
        assertFalse(twoHoursFree.isDailyVoiceTimeExceeded(7199))
        assertTrue(twoHoursFree.isDailyVoiceTimeExceeded(7200))
    }

    @Test
    fun buildStudioBuildersLockedForFreeAndTrialButUnlockedForAllPaidPlans() {
        val freeDefault = PlanEntitlementEngine.resolve(CustomerLicenseState())
        assertFalse(freeDefault.buildStudioWebsiteBuilderAllowed)
        assertFalse(freeDefault.buildStudioAndroidZipBuilderAllowed)
        assertFalse(freeDefault.buildStudioBuildersUnlocked)

        // Even if admin toggles allowPremiumFeaturesOnFree, Website & Android ZIP Builders stay locked on Free plan
        val freeWithPolicy = PlanEntitlementEngine.resolve(
            CustomerLicenseState(),
            RemoteFreePlanPolicy(allowToolsOnFree = true, allowPremiumFeaturesOnFree = true)
        )
        assertFalse(freeWithPolicy.buildStudioWebsiteBuilderAllowed)
        assertFalse(freeWithPolicy.buildStudioAndroidZipBuilderAllowed)

        val restrictedTrial = PlanEntitlementEngine.resolve(
            CustomerLicenseState(
                planTier = PlanTier.PRO,
                status = LicenseStatus.EVALUATION,
                isEvaluation = true,
                evaluationType = EvaluationType.RESTRICTED_TRIAL
            )
        )
        assertFalse(restrictedTrial.buildStudioWebsiteBuilderAllowed)
        assertFalse(restrictedTrial.buildStudioAndroidZipBuilderAllowed)

        val expiredPro = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.EXPIRED)
        )
        assertFalse(expiredPro.buildStudioWebsiteBuilderAllowed)
        assertFalse(expiredPro.buildStudioAndroidZipBuilderAllowed)

        val proPaid = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.ACTIVE)
        )
        assertTrue(proPaid.buildStudioWebsiteBuilderAllowed)
        assertTrue(proPaid.buildStudioAndroidZipBuilderAllowed)
        assertTrue(proPaid.buildStudioBuildersUnlocked)

        val maxPaid = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.ACTIVE)
        )
        assertTrue(maxPaid.buildStudioWebsiteBuilderAllowed)
        assertTrue(maxPaid.buildStudioAndroidZipBuilderAllowed)
        assertTrue(maxPaid.buildStudioBuildersUnlocked)
    }
}
