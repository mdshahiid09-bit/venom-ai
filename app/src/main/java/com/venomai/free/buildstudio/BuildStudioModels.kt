package com.venomai.free.buildstudio

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.PlanEntitlements
import com.venomai.free.data.model.PlanTier

/**
 * Authoritative Build Studio access summary computed strictly from
 * [CustomerLicenseState] and [PlanEntitlements].
 */
data class BuildStudioAccessSummary(
    val planTitle: String,
    val effectivePlan: PlanTier,
    val statusLabel: String,
    val websiteBuilderUnlocked: Boolean,
    val androidZipBuilderUnlocked: Boolean,
    val lockReason: String?
) {
    val hasAnyBuilderAccess: Boolean
        get() = websiteBuilderUnlocked || androidZipBuilderUnlocked
}

object BuildStudioAccessResolver {
    fun resolve(
        licenseState: CustomerLicenseState,
        entitlements: PlanEntitlements
    ): BuildStudioAccessSummary {
        val webUnlocked = entitlements.buildStudioWebsiteBuilderAllowed
        val androidUnlocked = entitlements.buildStudioAndroidZipBuilderAllowed
        val isLocked = !webUnlocked || !androidUnlocked
        val lockReason = if (isLocked) {
            if (licenseState.isEvaluation) {
                "Website Builder & Android ZIP Builder require an eligible paid PRO or MAX plan (locked during restricted trial)."
            } else {
                "Website Builder & Android ZIP Builder are locked on the Free plan. Activate a PRO or MAX license key to unlock."
            }
        } else {
            null
        }
        return BuildStudioAccessSummary(
            planTitle = licenseState.formattedPlanTitle(),
            effectivePlan = entitlements.effectivePlan,
            statusLabel = licenseState.status.label,
            websiteBuilderUnlocked = webUnlocked,
            androidZipBuilderUnlocked = androidUnlocked,
            lockReason = lockReason
        )
    }
}

