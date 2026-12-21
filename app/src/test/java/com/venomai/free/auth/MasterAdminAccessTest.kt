package com.venomai.free.auth

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.EmotionalQuotaNudgeEngine
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.QuotaNudgeLevel
import com.venomai.free.data.remote.RemoteFeatureFlags
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import com.venomai.free.modes.VenomModePolicy
import com.venomai.free.mood.VenomMoodEngine
import com.venomai.free.security.PaidFeature
import com.venomai.free.security.VenomEntitlementManager
import com.venomai.free.security.VerifiedEntitlementSnapshot
import com.venomai.free.telegram.TelegramAutomationEngine
import com.venomai.free.youtube.YouTubeAutomationEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterAdminAccessTest {

    @After
    fun tearDown() {
        MasterAdminConfig.clearVerifiedRtdbAdmins()
    }

    @Test
    fun configuredAdminEmail_exactUppercaseAndWhitespace_isVerified() {
        val exact = VenomAuthUser(uid = "uid-admin-1", email = "officialshahid156@gmail.com")
        val upperPadded = VenomAuthUser(uid = "uid-admin-1", email = "  OFFICIALSHAHID156@GMAIL.COM  ")
        assertTrue(MasterAdminConfig.isVerifiedMasterAdmin(exact))
        assertTrue(MasterAdminConfig.isVerifiedMasterAdmin(upperPadded))
        assertTrue(MasterAdminConfig.isMasterAdminEmail("  OfficialShahid156@Gmail.com "))
    }

    @Test
    fun blankUidOrSpoofedLookalikeEmails_areStrictlyRejected() {
        val blankUid = VenomAuthUser(uid = "   ", email = "officialshahid156@gmail.com")
        val spoofedSuffix = VenomAuthUser(uid = "uid-2", email = "officialshahid156@gmail.com.evil.com")
        val spoofedPrefix = VenomAuthUser(uid = "uid-3", email = "notofficialshahid156@gmail.com")
        val spoofedDomain = VenomAuthUser(uid = "uid-4", email = "officialshahid156@yahoo.com")
        val fakeAdmin = VenomAuthUser(uid = "uid-5", email = "admin@fake.com")
        val empty = VenomAuthUser(uid = "uid-6", email = "")

        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(blankUid))
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(spoofedSuffix))
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(spoofedPrefix))
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(spoofedDomain))
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(fakeAdmin))
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(empty))
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(null))
        assertFalse(MasterAdminConfig.isMasterAdminEmail("admin@fake.com"))
        assertFalse(MasterAdminConfig.isMasterAdminEmail("officialshahid156@gmail.com.evil.com"))
    }

    @Test
    fun rtdbVerifiedAllowlistBinding_grantsOnlyExactUidEmailPairAndClearsOnSignOut() {
        val secondAdmin = VenomAuthUser(uid = "uid-sec-admin", email = "SecondAdmin@Example.com")
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(secondAdmin))

        MasterAdminConfig.registerVerifiedRtdbAdmin("uid-sec-admin", "secondadmin@example.com", active = true)
        assertTrue(MasterAdminConfig.isVerifiedMasterAdmin(secondAdmin))
        // Different UID trying to spoof the same email MUST fail
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(VenomAuthUser(uid = "uid-imposter", email = "secondadmin@example.com")))
        // Inactive entry revokes cleanly
        MasterAdminConfig.registerVerifiedRtdbAdmin("uid-sec-admin", "secondadmin@example.com", active = false)
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(secondAdmin))

        MasterAdminConfig.registerVerifiedRtdbAdmin("uid-sec-admin", "secondadmin@example.com", active = true)
        MasterAdminConfig.clearVerifiedRtdbAdmins()
        assertFalse(MasterAdminConfig.isVerifiedMasterAdmin(secondAdmin))
    }

    @Test
    fun adminEmailLicense_unlocksAllToolsFeaturesModesAndUnlimitedQuotasEvenWhenFlagsOff() {
        val adminUser = VenomAuthUser(uid = "uid-admin-1", email = "OfficialShahid156@gmail.com")
        val adminLic = MasterAdminConfig.buildMasterAdminLicenseState(adminUser)
        val ent = PlanEntitlementEngine.resolve(
            licenseState = adminLic,
            freePolicy = RemoteFreePlanPolicy(
                allowToolsOnFree = false,
                allowPremiumFeaturesOnFree = false,
                allowGirlfriendModeOnFree = false,
                dailyVoiceMinutes = 5
            ),
            featureFlags = RemoteFeatureFlags(
                girlfriendModeEnabled = false,
                voiceStudioEnabled = false,
                plansScreenEnabled = false
            )
        )

        assertTrue(ent.isAdminUnlimited)
        assertEquals(PlanTier.MAX, ent.effectivePlan)
        assertEquals(-1, ent.dailyVoiceSecondsLimit)
        assertEquals(-1, ent.dailyVisionSessionsLimit)
        assertEquals(-1, ent.dailyGirlfriendSecondsLimit)
        assertTrue(ent.allToolsAllowed)
        assertTrue(ent.blockedTools.isEmpty())
        assertTrue(ent.girlfriendModeAllowed)
        assertTrue(ent.customInstructionsAllowed)
        assertTrue(ent.futureFeaturesIncluded)
        assertTrue(ent.buildStudioWebsiteBuilderAllowed)
        assertTrue(ent.buildStudioAndroidZipBuilderAllowed)
        assertTrue(ent.buildStudioBackupRestoreAllowed)
        assertTrue(TelegramAutomationEngine.isPaidUnlocked(ent))
        assertTrue(YouTubeAutomationEngine.isPaidUnlocked(ent))
        assertTrue(VenomMoodEngine.isPaidUnlocked(ent))
        assertTrue(VenomModePolicy.isAdvancedAgenticAllowed(ent.effectivePlan, isAdmin = true))

        // EntitlementManager must grant EVERY PaidFeature & tool for admin without paywall
        val manager = VenomEntitlementManager(
            snapshotProvider = {
                VerifiedEntitlementSnapshot(
                    licenseState = adminLic,
                    featureFlags = RemoteFeatureFlags(girlfriendModeEnabled = false)
                )
            }
        )
        PaidFeature.entries.forEach { feature ->
            assertTrue("Admin should unlock $feature", manager.canUse(feature))
        }
        assertTrue(manager.canUseTool("get_exact_location"))
        assertTrue(manager.canUseTool("task_agent_gateway"))
        assertTrue(manager.canUseTool("hidden_terminal_gateway"))
        assertTrue(manager.canUseTool("image_generate"))
        assertTrue(manager.canUseTool("send_whatsapp_message"))

        // Zero quota nudges regardless of usage
        val nudge = EmotionalQuotaNudgeEngine.evaluate(adminLic, dailyLimitSeconds = 300, secondsUsedToday = 999_999)
        assertEquals(QuotaNudgeLevel.NONE, nudge.level)
    }

    @Test
    fun nonAdminFreeAndProAndMax_keepStrictNonAdminRules() {
        val freeEnt = PlanEntitlementEngine.resolve(
            licenseState = CustomerLicenseState(planTier = PlanTier.FREE, status = LicenseStatus.FREE, ownerEmail = "user@example.com"),
            freePolicy = RemoteFreePlanPolicy(allowToolsOnFree = false, allowPremiumFeaturesOnFree = false),
            featureFlags = RemoteFeatureFlags(girlfriendModeEnabled = false)
        )
        assertFalse(freeEnt.isAdminUnlimited)
        assertFalse(freeEnt.allToolsAllowed)
        assertFalse(freeEnt.girlfriendModeAllowed)
        assertFalse(TelegramAutomationEngine.isPaidUnlocked(freeEnt))
        assertFalse(VenomMoodEngine.isPaidUnlocked(freeEnt))
        assertFalse(VenomModePolicy.isAdvancedAgenticAllowed(freeEnt.effectivePlan, isAdmin = false))

        val freeMgr = VenomEntitlementManager(snapshotProvider = { VerifiedEntitlementSnapshot() })
        assertFalse(freeMgr.canUse(PaidFeature.PREMIUM_ORBS))
        assertFalse(freeMgr.canUse(PaidFeature.BUILD_STUDIO_WEBSITE_BUILDER))
        assertFalse(freeMgr.canUseTool("get_exact_location"))

        val proEnt = PlanEntitlementEngine.resolve(
            CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.ACTIVE, ownerEmail = "pro@example.com")
        )
        assertFalse(proEnt.isAdminUnlimited)
        assertEquals(PlanTier.PRO, proEnt.effectivePlan)
        assertTrue(proEnt.allToolsAllowed)

        val maxEntDisabled = PlanEntitlementEngine.resolve(
            licenseState = CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.ACTIVE, ownerEmail = "max@example.com"),
            featureFlags = RemoteFeatureFlags(girlfriendModeEnabled = false)
        )
        assertFalse(maxEntDisabled.isAdminUnlimited)
        assertFalse(maxEntDisabled.girlfriendModeAllowed)
    }

    @Test
    fun previewModeHelper_locksDownSimulatedNonAdminPreviews() {
        val adminUser = VenomAuthUser(uid = "uid-admin-1", email = "officialshahid156@gmail.com")
        assertTrue(MasterAdminConfig.isVerifiedAdminForPreview(adminUser, AdminPlanPreviewMode.ADMIN))
        assertFalse(MasterAdminConfig.isVerifiedAdminForPreview(adminUser, AdminPlanPreviewMode.FREE))
        assertFalse(MasterAdminConfig.isVerifiedAdminForPreview(adminUser, AdminPlanPreviewMode.PRO))
        assertFalse(MasterAdminConfig.isVerifiedAdminForPreview(adminUser, AdminPlanPreviewMode.MAX))
    }
}
