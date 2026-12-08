package com.venomai.free.buildstudio

import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.EvaluationType
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildStudioAccessTest {

    @Test
    fun buildStudioAccessLocksWebsiteAndAndroidZipBuildersForFreeExpiredAndRevokedPlans() {
        val states = listOf(
            CustomerLicenseState(planTier = PlanTier.FREE, status = LicenseStatus.FREE),
            CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.EXPIRED),
            CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.REVOKED),
            CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.SUSPENDED),
            CustomerLicenseState(
                planTier = PlanTier.PRO,
                status = LicenseStatus.EVALUATION,
                isEvaluation = true,
                evaluationType = EvaluationType.RESTRICTED_TRIAL
            )
        )

        states.forEach { license ->
            val ent = PlanEntitlementEngine.resolve(license)
            val access = BuildStudioAccessResolver.resolve(license, ent)
            assertFalse("Website Builder must be locked for ${license.status}", access.websiteBuilderUnlocked)
            assertFalse("Android ZIP Builder must be locked for ${license.status}", access.androidZipBuilderUnlocked)
            assertFalse(access.hasAnyBuilderAccess)
            assertNotNull(access.lockReason)
        }
    }

    @Test
    fun buildStudioAccessUnlocksWebsiteAndAndroidZipBuildersForAllEligiblePaidPlans() {
        val paidStates = listOf(
            CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.ACTIVE),
            CustomerLicenseState(planTier = PlanTier.MAX, status = LicenseStatus.ACTIVE),
            CustomerLicenseState(
                planTier = PlanTier.MAX,
                status = LicenseStatus.ACTIVE,
                licenseKeyId = "VNM-ADMIN-KEY-1",
                entitlements = listOf("owner_master")
            )
        )

        paidStates.forEach { license ->
            val ent = PlanEntitlementEngine.resolve(license)
            val access = BuildStudioAccessResolver.resolve(license, ent)
            assertTrue("Website Builder must unlock for ${license.planTier}", access.websiteBuilderUnlocked)
            assertTrue("Android ZIP Builder must unlock for ${license.planTier}", access.androidZipBuilderUnlocked)
            assertTrue(access.hasAnyBuilderAccess)
            assertNull(access.lockReason)
        }
    }

    @Test
    fun buildStudioThemeModeResolvesSystemLightDarkWithSafeFallback() {
        assertEquals(BuildStudioThemeMode.SYSTEM, BuildStudioThemeMode.fromId("system"))
        assertEquals(BuildStudioThemeMode.LIGHT, BuildStudioThemeMode.fromId("LIGHT"))
        assertEquals(BuildStudioThemeMode.DARK, BuildStudioThemeMode.fromId(" dark "))
        assertEquals(BuildStudioThemeMode.SYSTEM, BuildStudioThemeMode.fromId("unknown_theme"))
        assertEquals(BuildStudioThemeMode.SYSTEM, BuildStudioThemeMode.fromId(null))
    }
}
