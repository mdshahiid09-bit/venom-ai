package com.venomai.free.auth

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanTier

enum class AdminPlanPreviewMode(val label: String) {
    ADMIN("ADMIN"),
    FREE("FREE"),
    PRO("PRO"),
    MAX("MAX")
}

data class PromptTokenBudgetSnapshot(
    val systemPromptChars: Int = 0,
    val estimatedTokens: Int = 0,
    val memoriesInjected: Int = 0,
    val memoriesTotal: Int = 0,
    val activeContextTurns: Int = 0,
    val pastSessionsChars: Int = 0,
    val modelId: String = "",
    val modeLabel: String = "",
    val updatedAtMs: Long = 0L
)

/**
 * Strict Verified Master Admin Authority.
 * Master Admin privileges are ONLY granted when the live FirebaseAuth signed-in Google account
 * matches [MASTER_ADMIN_EMAIL] (case-insensitive) with a non-blank Firebase UID.
 * Never spoofable via local preferences, chat prompts, custom instructions, or memories.
 */
object MasterAdminConfig {
    const val MASTER_ADMIN_EMAIL = "officialshahid156@gmail.com"
    const val MASTER_ADMIN_LICENSE_KEY_ID = "VNM-ADMIN-MASTER-VERIFIED"
    const val ADMIN_MAX_MEMORIES_IN_PROMPT = 25

    fun isVerifiedMasterAdmin(user: VenomAuthUser?): Boolean {
        if (user == null) return false
        return user.uid.isNotBlank() &&
            user.email.trim().equals(MASTER_ADMIN_EMAIL, ignoreCase = true)
    }

    fun isMasterAdminEmail(email: String?): Boolean {
        return !email.isNullOrBlank() && email.trim().equals(MASTER_ADMIN_EMAIL, ignoreCase = true)
    }

    fun buildMasterAdminLicenseState(user: VenomAuthUser): CustomerLicenseState {
        return CustomerLicenseState(
            licenseKeyId = MASTER_ADMIN_LICENSE_KEY_ID,
            planTier = PlanTier.MAX,
            status = LicenseStatus.ACTIVE,
            isEvaluation = false,
            expiresAtMs = 0L, // Lifetime — never expires
            maxDevices = 999,
            boundDeviceCount = 1,
            ownerUid = user.uid,
            ownerEmail = user.email.trim(),
            entitlements = listOf(
                "owner_master",
                "admin_lifetime",
                "unlimited_lifetime",
                "verified_google_admin"
            ),
            lastVerifiedAtMs = System.currentTimeMillis(),
            isVerifying = false,
            errorMessage = null
        )
    }

    /**
     * Builds a temporary in-memory simulated license state when Master Admin uses the
     * 1-Tap Plan Preview Switcher to test FREE / PRO / MAX user experience.
     * Automatically resets to ADMIN on app restart.
     */
    fun buildSimulatedPlanState(
        user: VenomAuthUser,
        mode: AdminPlanPreviewMode
    ): CustomerLicenseState {
        return when (mode) {
            AdminPlanPreviewMode.ADMIN -> buildMasterAdminLicenseState(user)
            AdminPlanPreviewMode.FREE -> CustomerLicenseState(
                licenseKeyId = "",
                planTier = PlanTier.FREE,
                status = LicenseStatus.FREE,
                ownerUid = user.uid,
                ownerEmail = user.email.trim()
            )
            AdminPlanPreviewMode.PRO -> CustomerLicenseState(
                licenseKeyId = "SIM-PRO-PREVIEW",
                planTier = PlanTier.PRO,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 30L * 24L * 60L * 60L * 1000L,
                maxDevices = 1,
                ownerUid = user.uid,
                ownerEmail = user.email.trim(),
                entitlements = listOf("pro_preview_sim"),
                lastVerifiedAtMs = System.currentTimeMillis()
            )
            AdminPlanPreviewMode.MAX -> CustomerLicenseState(
                licenseKeyId = "SIM-MAX-PREVIEW",
                planTier = PlanTier.MAX,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 365L * 24L * 60L * 60L * 1000L,
                maxDevices = 2,
                ownerUid = user.uid,
                ownerEmail = user.email.trim(),
                entitlements = listOf("max_preview_sim"),
                lastVerifiedAtMs = System.currentTimeMillis()
            )
        }
    }
}
