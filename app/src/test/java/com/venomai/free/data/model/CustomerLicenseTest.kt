package com.venomai.free.data.model

import com.venomai.free.brain.SystemPromptEngine
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import com.venomai.free.data.remote.RemoteLicenseStatusSnapshot
import com.venomai.free.data.remote.RemotePlanCatalogItem
import com.venomai.free.data.remote.RemoteSupportLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerLicenseTest {

    @Test
    fun defaultFreePlanRequiresNoLoginOrLicenseKey() {
        val state = CustomerLicenseState()
        assertEquals(PlanTier.FREE, state.planTier)
        assertEquals(LicenseStatus.FREE, state.status)
        assertFalse(state.hasActivePaidOrEvalAccess())
        val prompt = state.toPromptContextSection()
        assertTrue(prompt.contains("FREE plan is active without login/signup or paid key"))
    }

    @Test
    fun invalidOrMissingKeyNeverGrantsFalseActivation() {
        val prev = CustomerLicenseState()
        val tooShort = LicenseEvaluator.evaluate("abc", null, "dev1", prev, 1000L)
        assertFalse(tooShort.isSuccess)
        assertEquals(PlanTier.FREE, tooShort.nextState.planTier)

        val notFound = LicenseEvaluator.evaluate("VNM-PRO-9999-8888", null, "dev1", prev, 1000L)
        assertFalse(notFound.isSuccess)
        assertEquals(PlanTier.FREE, notFound.nextState.planTier)
        assertEquals(1, notFound.nextState.history.size)
        assertEquals("INVALID", notFound.nextState.history.first().status)
    }

    @Test
    fun validActiveProKeyGrantsProEntitlementsAndSameDeviceReactivation() {
        val remote = RemoteLicenseStatusSnapshot(
            keyId = "VNM-PRO-1111-2222",
            plan = "PRO",
            status = "ACTIVE",
            isEvaluation = false,
            expiresAtMs = 5_000_000L,
            maxDevices = 1,
            entitlements = listOf("pro_voice", "priority_brain")
        )
        val first = LicenseEvaluator.evaluate("VNM-PRO-1111-2222", remote, "dev_A", CustomerLicenseState(), 1_000_000L)
        assertTrue(first.isSuccess)
        assertEquals(PlanTier.PRO, first.nextState.planTier)
        assertEquals(LicenseStatus.ACTIVE, first.nextState.status)
        assertTrue(first.nextState.hasActivePaidOrEvalAccess())
        assertEquals("dev_A", first.nextState.authorizedDeviceId)

        // Same authorized device reactivation succeeds
        val recheck = LicenseEvaluator.evaluate("VNM-PRO-1111-2222", remote, "dev_A", first.nextState, 2_000_000L)
        assertTrue(recheck.isSuccess)
        assertEquals(PlanTier.PRO, recheck.nextState.planTier)
    }

    @Test
    fun expiredKeyRevertsToFreeTierAndReportsExpiredAccurately() {
        val remote = RemoteLicenseStatusSnapshot(
            keyId = "VNM-MAX-1111-2222",
            plan = "MAX",
            status = "ACTIVE",
            expiresAtMs = 10_000L
        )
        val out = LicenseEvaluator.evaluate("VNM-MAX-1111-2222", remote, "dev_A", CustomerLicenseState(), 15_000L)
        assertFalse(out.isSuccess)
        assertEquals(LicenseStatus.EXPIRED, out.nextState.status)
        assertEquals(PlanTier.FREE, out.nextState.planTier)
        assertFalse(out.nextState.hasActivePaidOrEvalAccess())
    }

    @Test
    fun revokedAndSuspendedLicensesRevertToFreeWithoutDeletingHistory() {
        val revoked = RemoteLicenseStatusSnapshot(keyId = "VNM-PRO-REV1", plan = "PRO", status = "REVOKED")
        val rOut = LicenseEvaluator.evaluate("VNM-PRO-REV1", revoked, "dev_A", CustomerLicenseState(), 5000L)
        assertFalse(rOut.isSuccess)
        assertEquals(LicenseStatus.REVOKED, rOut.nextState.status)
        assertEquals(PlanTier.FREE, rOut.nextState.planTier)
        assertTrue(rOut.nextState.entitlements.isEmpty())
        assertEquals(1, rOut.nextState.history.size)

        val suspended = RemoteLicenseStatusSnapshot(keyId = "VNM-PRO-SUS1", plan = "PRO", status = "SUSPENDED")
        val sOut = LicenseEvaluator.evaluate("VNM-PRO-SUS1", suspended, "dev_A", rOut.nextState, 6000L)
        assertFalse(sOut.isSuccess)
        assertEquals(LicenseStatus.SUSPENDED, sOut.nextState.status)
        assertEquals(2, sOut.nextState.history.size)
    }

    @Test
    fun evaluationKeysAreClearlyLabeledTemporaryNotPaid() {
        val restricted = RemoteLicenseStatusSnapshot(
            keyId = "VNM-TRIAL-1001",
            plan = "PRO",
            status = "EVALUATION",
            isEvaluation = true,
            evaluationType = "RESTRICTED_TRIAL",
            expiresAtMs = 9_999_999L
        )
        val rOut = LicenseEvaluator.evaluate("VNM-TRIAL-1001", restricted, "dev_A", CustomerLicenseState(), 1000L)
        assertTrue(rOut.isSuccess)
        assertTrue(rOut.nextState.isEvaluation)
        assertEquals(EvaluationType.RESTRICTED_TRIAL, rOut.nextState.evaluationType)
        assertTrue(rOut.nextState.toPromptContextSection().contains("NOT a paid purchase"))

        val fullEval = restricted.copy(evaluationType = "FULL_EVALUATION")
        val fOut = LicenseEvaluator.evaluate("VNM-TRIAL-1002", fullEval, "dev_A", CustomerLicenseState(), 1000L)
        assertEquals(EvaluationType.FULL_EVALUATION, fOut.nextState.evaluationType)
    }

    @Test
    fun systemPromptIncludesVerifiedPlanAndSupportWithoutLeakingRawKey() {
        val engine = SystemPromptEngine()
        val lic = CustomerLicenseState(
            planTier = PlanTier.PRO,
            status = LicenseStatus.ACTIVE,
            licenseKeyId = "VNM-PRO-SECRETKEY99",
            entitlements = listOf("pro_voice")
        )
        val support = RemoteSupportLinks(whatsappUrl = "https://wa.me/910000000000")
        val prompt = engine.assemble(
            settings = VenomSettings(),
            memories = emptyList(),
            recentContext = emptyList(),
            licenseState = lic,
            supportLinks = support
        )
        assertTrue(prompt.contains("Current Plan: Pro (Active)"))
        assertTrue(prompt.contains("PRO Plan Rule"))
        assertTrue(prompt.contains("https://wa.me/910000000000"))
        assertFalse(prompt.contains("VNM-PRO-SECRETKEY99"))
    }

    @Test
    fun maskedKeyPreviewNeverExposesMiddleCharacters() {
        val lic = CustomerLicenseState(licenseKeyId = "VNM-PRO-SECRETKEY99")
        val masked = lic.maskedKeyPreview()
        assertFalse(masked.contains("SECRET"))
        assertTrue(masked.startsWith("VNM-"))
        assertTrue(masked.endsWith("EY99"))
    }

    @Test
    fun ownerMasterEntitlementGrantsMaintenanceBypassOnlyWhenActive() {
        val activeMaster = CustomerLicenseState(
            planTier = PlanTier.MAX,
            status = LicenseStatus.ACTIVE,
            licenseKeyId = "VNM-ADMIN-VJPN-UAFP-LWKY",
            expiresAtMs = 0L,
            maxDevices = 999,
            entitlements = listOf("owner_master", "admin_lifetime", "unlimited_lifetime", "all_tools")
        )
        assertTrue(activeMaster.isOwnerMasterBypass())
        assertTrue(activeMaster.isAdminLicense())
        assertTrue(activeMaster.isLifetimeValidity())
        assertEquals("Admin Unlimited (Lifetime)", activeMaster.formattedPlanTitle())
        assertEquals("Lifetime (Never Expires)", activeMaster.formattedExpiry())

        val revokedMaster = activeMaster.copy(status = LicenseStatus.REVOKED)
        assertFalse(revokedMaster.isOwnerMasterBypass())
        assertFalse(revokedMaster.isAdminLicense())

        val customerMaxZeroExpiry = CustomerLicenseState(
            planTier = PlanTier.MAX,
            status = LicenseStatus.ACTIVE,
            licenseKeyId = "VNM-MAX-CUST-0001",
            expiresAtMs = 0L
        )
        assertFalse(customerMaxZeroExpiry.isAdminLicense())
        assertFalse(customerMaxZeroExpiry.isLifetimeValidity())
        assertEquals("Max", customerMaxZeroExpiry.formattedPlanTitle())
        assertEquals("1-Year Plan (Standard Validity)", customerMaxZeroExpiry.formattedExpiry())
    }

    @Test
    fun freePromptReflectsAdminFreePremiumToggleAndLivePlansCatalog() {
        val prompt = SystemPromptEngine().assemble(
            settings = VenomSettings(),
            memories = emptyList(),
            recentContext = emptyList(),
            licenseState = CustomerLicenseState(),
            supportLinks = RemoteSupportLinks(instagramUrl = "https://instagram.com/venomai"),
            freePlanPolicy = RemoteFreePlanPolicy(
                dailyVoiceMinutes = 90,
                allowToolsOnFree = true,
                allowPremiumFeaturesOnFree = true,
                allowGirlfriendModeOnFree = true,
                freeGirlfriendDailyMinutes = 20
            ),
            plans = listOf(
                RemotePlanCatalogItem(
                    id = "PRO",
                    name = "Venom PRO",
                    priceUsd = 4.99,
                    discountPercent = 20,
                    usdToInrRate = 85.0,
                    billingCycle = "1 Month",
                    available = true,
                    benefits = listOf("Unlimited voice", "All 21 tools")
                )
            )
        )
        assertTrue(prompt.contains("FREE PLAN PREMIUM FEATURES UNLOCKED BY OWNER"))
        assertTrue(prompt.contains("FREE PLAN TOOLS UNLOCKED BY OWNER"))
        assertTrue(prompt.contains("FREE PLAN GIRLFRIEND MODE UNLOCKED"))
        assertTrue(prompt.contains("Venom PRO (PRO, Available)"))
        assertTrue(prompt.contains("20% OFF"))
        assertTrue(prompt.contains("https://instagram.com/venomai"))
    }

    @Test
    fun boundDeviceIdMismatchSuspendsSingleDeviceLicense() {
        val snap = RemoteLicenseStatusSnapshot(
            keyId = "VNM-PRO-BOUND1",
            plan = "PRO",
            status = "ACTIVE",
            maxDevices = 1,
            boundDeviceId = "device_owner_A"
        )
        val mismatch = LicenseEvaluator.evaluate("VNM-PRO-BOUND1", snap, "device_other_B", CustomerLicenseState(), 1000L)
        assertFalse(mismatch.isSuccess)
        assertEquals(LicenseStatus.SUSPENDED, mismatch.nextState.status)
        assertEquals(PlanTier.FREE, mismatch.nextState.planTier)

        val matched = LicenseEvaluator.evaluate("VNM-PRO-BOUND1", snap, "device_owner_A", CustomerLicenseState(), 1000L)
        assertTrue(matched.isSuccess)
        assertEquals(LicenseStatus.ACTIVE, matched.nextState.status)
        assertEquals(PlanTier.PRO, matched.nextState.planTier)
    }

    @Test
    fun deletedActiveLicenseKeyRevertsPaidPlanToFreeAndClearsKey() {
        val activeCustomer = CustomerLicenseState(
            licenseKeyId = "VNM-PRO-DEL1",
            planTier = PlanTier.PRO,
            status = LicenseStatus.ACTIVE,
            entitlements = listOf("all_tools", "build_studio"),
            authorizedDeviceId = "dev_A"
        )
        val afterDelete = LicenseEvaluator.evaluate("VNM-PRO-DEL1", null, "dev_A", activeCustomer, 5000L)
        assertFalse(afterDelete.isSuccess)
        assertEquals(PlanTier.FREE, afterDelete.nextState.planTier)
        assertEquals(LicenseStatus.INVALID, afterDelete.nextState.status)
        assertEquals("", afterDelete.nextState.licenseKeyId)
        assertTrue(afterDelete.nextState.entitlements.isEmpty())
        assertTrue(afterDelete.nextState.errorMessage!!.contains("deleted or is invalid"))

        val activeAdmin = CustomerLicenseState(
            licenseKeyId = "VNM-ADMIN-DEL1",
            planTier = PlanTier.MAX,
            status = LicenseStatus.ACTIVE,
            entitlements = listOf("owner_master", "all_tools"),
            authorizedDeviceId = "dev_A"
        )
        val afterAdminDelete = LicenseEvaluator.evaluate("VNM-ADMIN-DEL1", null, "dev_A", activeAdmin, 6000L)
        assertFalse(afterAdminDelete.isSuccess)
        assertEquals(PlanTier.FREE, afterAdminDelete.nextState.planTier)
        assertEquals("", afterAdminDelete.nextState.licenseKeyId)
    }
}
