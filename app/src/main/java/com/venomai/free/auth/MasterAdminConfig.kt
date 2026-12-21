package com.venomai.free.auth

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanTier
import java.util.Locale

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
 * Single authoritative Verified Master Admin matcher.
 *
 * Security invariants:
 * - Requires a non-null FirebaseAuth signed-in user with a non-blank UID.
 * - Matches exact normalized email (`trim().lowercase(Locale.ROOT)`) — NEVER substring matching.
 * - Secondary admin emails are ONLY trusted after live read-only RTDB verification against
 *   `/admin_allowlist/{uid}` confirming `active == true` AND matching `uid` + `email`.
 * - Never spoofable via local prefs, chat prompts, custom instructions, or memories.
 */
object MasterAdminConfig {
    const val MASTER_ADMIN_EMAIL = "officialshahid156@gmail.com"
    const val MASTER_ADMIN_LICENSE_KEY_ID = "VNM-ADMIN-MASTER-VERIFIED"
    const val ADMIN_MAX_MEMORIES_IN_PROMPT = 25

    val CONFIGURED_ADMIN_EMAILS: Set<String> = setOf(
        normalizeEmail(MASTER_ADMIN_EMAIL)
    )

    @Volatile
    private var verifiedRtdbAllowlistBindings: Map<String, String> = emptyMap() // uid -> normalizedEmail

    fun normalizeEmail(email: String?): String =
        email?.trim()?.lowercase(Locale.ROOT).orEmpty()

    /**
     * Registers or removes a live RTDB-verified admin allowlist binding for a signed-in UID + email pair.
     * Must ONLY be called by verified auth/RTDB sync code after confirming `/admin_allowlist/{uid}.active == true`.
     */
    fun registerVerifiedRtdbAdmin(uid: String, email: String, active: Boolean) {
        val cleanUid = uid.trim()
        val cleanEmail = normalizeEmail(email)
        if (cleanUid.isEmpty() || cleanEmail.isEmpty()) return
        verifiedRtdbAllowlistBindings = if (active) {
            verifiedRtdbAllowlistBindings + (cleanUid to cleanEmail)
        } else {
            verifiedRtdbAllowlistBindings - cleanUid
        }
    }

    fun clearVerifiedRtdbAdmins() {
        verifiedRtdbAllowlistBindings = emptyMap()
    }

    fun isVerifiedMasterAdmin(user: VenomAuthUser?): Boolean {
        if (user == null) return false
        val cleanUid = user.uid.trim()
        val cleanEmail = normalizeEmail(user.email)
        if (cleanUid.isEmpty() || cleanEmail.isEmpty()) return false
        if (cleanEmail in CONFIGURED_ADMIN_EMAILS) return true
        val boundEmail = verifiedRtdbAllowlistBindings[cleanUid]
        return !boundEmail.isNullOrEmpty() && boundEmail == cleanEmail
    }

    /**
     * Exact normalized email check against built-in configured admin emails only.
     * Rejects lookalike, substring, and blank emails strictly.
     */
    fun isMasterAdminEmail(email: String?): Boolean {
        val clean = normalizeEmail(email)
        return clean.isNotEmpty() && clean in CONFIGURED_ADMIN_EMAILS
    }

    fun isAuthorizedAdminForUid(uid: String?, email: String?): Boolean {
        val cleanUid = uid?.trim().orEmpty()
        val cleanEmail = normalizeEmail(email)
        if (cleanUid.isEmpty() || cleanEmail.isEmpty()) return false
        if (cleanEmail in CONFIGURED_ADMIN_EMAILS) return true
        return verifiedRtdbAllowlistBindings[cleanUid] == cleanEmail
    }

    fun isVerifiedAdminForPreview(
        user: VenomAuthUser?,
        previewMode: AdminPlanPreviewMode
    ): Boolean = isVerifiedMasterAdmin(user) && previewMode == AdminPlanPreviewMode.ADMIN

    fun buildMasterAdminLicenseState(user: VenomAuthUser): CustomerLicenseState {
        return CustomerLicenseState(
            licenseKeyId = MASTER_ADMIN_LICENSE_KEY_ID,
            planTier = PlanTier.MAX,
            status = LicenseStatus.ACTIVE,
            isEvaluation = false,
            expiresAtMs = 0L, // Lifetime — never expires
            maxDevices = 999,
            ownerUid = user.uid.trim(),
            ownerEmail = normalizeEmail(user.email),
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
                ownerUid = user.uid.trim(),
                ownerEmail = normalizeEmail(user.email)
            )
            AdminPlanPreviewMode.PRO -> CustomerLicenseState(
                licenseKeyId = "SIM-PRO-PREVIEW",
                planTier = PlanTier.PRO,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 30L * 24L * 60L * 60L * 1000L,
                maxDevices = 1,
                ownerUid = user.uid.trim(),
                ownerEmail = normalizeEmail(user.email),
                entitlements = listOf("pro_preview_sim"),
                lastVerifiedAtMs = System.currentTimeMillis()
            )
            AdminPlanPreviewMode.MAX -> CustomerLicenseState(
                licenseKeyId = "SIM-MAX-PREVIEW",
                planTier = PlanTier.MAX,
                status = LicenseStatus.ACTIVE,
                expiresAtMs = System.currentTimeMillis() + 365L * 24L * 60L * 60L * 1000L,
                maxDevices = 2,
                ownerUid = user.uid.trim(),
                ownerEmail = normalizeEmail(user.email),
                entitlements = listOf("max_preview_sim"),
                lastVerifiedAtMs = System.currentTimeMillis()
            )
        }
    }
}
