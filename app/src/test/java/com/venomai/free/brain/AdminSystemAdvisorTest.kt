package com.venomai.free.brain

import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.AppLogEntry
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.remote.RemoteFeatureFlags
import com.venomai.free.data.remote.RemoteMaintenanceState
import com.venomai.free.data.remote.RemotePlanCatalogItem
import com.venomai.free.data.remote.RemoteSupportLinks
import com.venomai.free.data.remote.RtdbConnectionState
import com.venomai.free.data.remote.RtdbPublicSnapshot
import com.venomai.free.data.remote.RtdbUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminSystemAdvisorTest {

    @Test
    fun returnsEmptyForRegularFreeProAndMaxUsers() {
        val freeState = VenomUiState()
        assertEquals("", AdminSystemAdvisor.buildDiagnostics(freeState, "1.0.74", 75))

        val proState = VenomUiState(
            licenseState = CustomerLicenseState(
                planTier = PlanTier.PRO,
                status = LicenseStatus.ACTIVE,
                licenseKeyId = "VNM-PRO-1111-2222",
                expiresAtMs = 9_999_999_999_999L
            )
        )
        assertEquals("", AdminSystemAdvisor.buildDiagnostics(proState, "1.0.74", 75))

        val maxState = VenomUiState(
            licenseState = CustomerLicenseState(
                planTier = PlanTier.MAX,
                status = LicenseStatus.ACTIVE,
                licenseKeyId = "VNM-MAX-1111-2222",
                expiresAtMs = 9_999_999_999_999L
            )
        )
        assertEquals("", AdminSystemAdvisor.buildDiagnostics(maxState, "1.0.74", 75))
    }

    @Test
    fun injectsRespectfulAdminDiagnosticsWithRealFindingsAndRedactsSecrets() {
        val adminState = VenomUiState(
            settings = VenomSettings(apiKey = "AIzaSecretApiKeyValue123456789"),
            licenseState = CustomerLicenseState(
                planTier = PlanTier.MAX,
                status = LicenseStatus.ACTIVE,
                licenseKeyId = "VNM-ADMIN-SECRET-KEY-99",
                expiresAtMs = 0L,
                maxDevices = 999,
                entitlements = listOf("owner_master", "admin_lifetime", "unlimited_lifetime")
            ),
            rtdbState = RtdbUiState(
                connectionState = RtdbConnectionState.ONLINE_SYNCED,
                snapshot = RtdbPublicSnapshot(
                    plans = listOf(
                        RemotePlanCatalogItem(id = "PRO", name = "PRO", priceUsd = 4.99, usdToInrRate = 85.0),
                        RemotePlanCatalogItem(id = "MAX", name = "MAX", priceUsd = 39.99, usdToInrRate = 85.0)
                    ),
                    maintenance = RemoteMaintenanceState(enabled = true),
                    featureFlags = RemoteFeatureFlags(girlfriendModeEnabled = false),
                    supportLinks = RemoteSupportLinks(whatsappUrl = "https://wa.me/910000000000")
                )
            ),
            logs = listOf(
                AppLogEntry(
                    timestampMs = 1_700_000_000_000L,
                    tag = "LIVE",
                    message = "Socket failed for AIzaSecretApiKeyValue123456789",
                    isError = true
                )
            )
        )

        val diag = AdminSystemAdvisor.buildDiagnostics(adminState, "1.0.74", 75)
        assertTrue(diag.contains(DeveloperIdentity.DEVELOPER_NAME))
        assertTrue(diag.contains("Lifetime Admin Unlimited"))
        assertTrue(diag.contains("Maintenance=true"))
        assertTrue(diag.contains("admin_system_audit"))
        assertTrue(diag.contains("admin_inspect_logs"))
        assertTrue(diag.contains("admin_user_plan_inspector"))
        assertFalse(diag.contains("AIzaSecretApiKeyValue123456789"))
        assertFalse(diag.contains("VNM-ADMIN-SECRET-KEY-99"))

        val logsReport = AdminSystemAdvisor.buildFilteredLogsReport(adminState, "error", 10)
        assertFalse(logsReport.contains("AIzaSecretApiKeyValue123456789"))

        val prompt = SystemPromptEngine().assemble(
            settings = adminState.settings,
            memories = emptyList(),
            recentContext = emptyList(),
            licenseState = adminState.licenseState,
            supportLinks = adminState.rtdbState.snapshot.supportLinks,
            freePlanPolicy = adminState.rtdbState.snapshot.freePlanPolicy,
            adminDiagnosticContext = diag
        )
        assertTrue(prompt.contains("[6D. VERIFIED MASTER ADMIN & CO-FOUNDER ARCHITECT MODE]"))
        assertFalse(prompt.contains("AIzaSecretApiKeyValue123456789"))
        assertFalse(prompt.contains("VNM-ADMIN-SECRET-KEY-99"))
    }
}
