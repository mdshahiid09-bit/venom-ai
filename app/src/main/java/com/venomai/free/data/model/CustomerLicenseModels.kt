package com.venomai.free.data.model

import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.remote.RemoteLicenseStatusSnapshot
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import com.venomai.free.data.remote.RemotePlanCatalogItem
import com.venomai.free.data.remote.RemoteSupportLinks
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class PlanTier(val label: String) {
    FREE("Free"),
    PRO("Pro"),
    MAX("Max");

    companion object {
        fun fromString(raw: String?): PlanTier {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: FREE
        }
    }
}

enum class LicenseStatus(val label: String) {
    FREE("Free (No Key Required)"),
    ACTIVE("Active"),
    EVALUATION("Evaluation (Temporary)"),
    EXPIRED("Expired"),
    SUSPENDED("Suspended"),
    REVOKED("Revoked"),
    INVALID("Invalid")
}

enum class EvaluationType(val label: String) {
    NONE("Standard"),
    RESTRICTED_TRIAL("Restricted Trial (Temporary)"),
    FULL_EVALUATION("Full Plan Evaluation (Temporary)");

    companion object {
        fun fromString(raw: String?): EvaluationType {
            val cleaned = raw?.trim()?.uppercase().orEmpty()
            return when {
                cleaned.contains("RESTRICT") -> RESTRICTED_TRIAL
                cleaned.contains("FULL") -> FULL_EVALUATION
                else -> NONE
            }
        }
    }
}

@Serializable
data class LicenseHistoryEntry(
    val id: String,
    val keyPreview: String,
    val plan: String,
    val status: String,
    val isEvaluation: Boolean = false,
    val note: String = "",
    val timestampMs: Long = 0L
)

@Serializable
data class CustomerLicenseState(
    val planTier: PlanTier = PlanTier.FREE,
    val status: LicenseStatus = LicenseStatus.FREE,
    val licenseKeyId: String = "",
    val isEvaluation: Boolean = false,
    val evaluationType: EvaluationType = EvaluationType.NONE,
    val expiresAtMs: Long = 0L,
    val maxDevices: Int = 1,
    val authorizedDeviceId: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val entitlements: List<String> = emptyList(),
    val lastVerifiedAtMs: Long = 0L,
    val isVerifying: Boolean = false,
    val errorMessage: String? = null,
    val history: List<LicenseHistoryEntry> = emptyList()
) {
    fun hasActivePaidOrEvalAccess(): Boolean {
        return (status == LicenseStatus.ACTIVE || status == LicenseStatus.EVALUATION) &&
            planTier != PlanTier.FREE
    }

    fun isAdminLicense(): Boolean {
        return hasActivePaidOrEvalAccess() && (
            licenseKeyId.trim().startsWith("VNM-ADMIN-", ignoreCase = true) ||
                entitlements.any {
                    it.equals("owner_master", ignoreCase = true) ||
                        it.equals("admin_lifetime", ignoreCase = true) ||
                        it.equals("unlimited_lifetime", ignoreCase = true)
                }
            )
    }

    fun isLifetimeValidity(): Boolean {
        return isAdminLicense() && expiresAtMs <= 0L
    }

    fun isOwnerMasterBypass(): Boolean {
        return isAdminLicense()
    }

    fun formattedPlanTitle(): String {
        return when {
            isAdminLicense() && isLifetimeValidity() -> "Admin Unlimited (Lifetime)"
            isAdminLicense() -> "Admin Unlimited"
            else -> planTier.label
        }
    }

    fun maskedKeyPreview(): String {
        val k = licenseKeyId.trim()
        if (k.length <= 6) return k
        return "${k.take(4)}••••${k.takeLast(4)}"
    }

    fun formattedExpiry(): String {
        if (expiresAtMs <= 0L) {
            return when {
                planTier == PlanTier.FREE -> "No Expiry (Free Tier)"
                isAdminLicense() -> "Lifetime (Never Expires)"
                planTier == PlanTier.MAX -> "1-Year Plan (Standard Validity)"
                planTier == PlanTier.PRO -> "1-Month Plan (Standard Validity)"
                else -> "Standard Plan Validity"
            }
        }
        return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH).format(Date(expiresAtMs))
    }

    fun toPromptContextSection(
        supportLinks: RemoteSupportLinks = RemoteSupportLinks(),
        freePolicy: RemoteFreePlanPolicy = RemoteFreePlanPolicy(),
        plans: List<RemotePlanCatalogItem> = emptyList()
    ): String {
        val sb = StringBuilder()
        sb.append("[6C. CUSTOMER PLAN, LIVE FREE POLICY & ADMIN PLANS CATALOG — VERIFIED STATE]\n")
        sb.append("Current Plan: ${formattedPlanTitle()} (${status.label}).\n")
        if (isEvaluation) {
            sb.append("Evaluation Notice: This is a temporary ${evaluationType.label}, NOT a paid purchase.\n")
        }
        if (expiresAtMs > 0L || isAdminLicense()) {
            sb.append("License Validity: ${formattedExpiry()}.\n")
        }
        if (entitlements.isNotEmpty() && hasActivePaidOrEvalAccess()) {
            sb.append("Active Entitlements: ${entitlements.joinToString(", ")}.\n")
        }
        if (status == LicenseStatus.REVOKED || status == LicenseStatus.SUSPENDED || status == LicenseStatus.EXPIRED) {
            sb.append("Access Notice: The previous license is ${status.label}; the user currently falls back to FREE tier capabilities. Explain honestly without falsely claiming premium access.\n")
        }
        if (isAdminLicense()) {
            sb.append("ADMIN UNLIMITED PLAN (${formattedExpiry()}): Full unrestricted Owner access — Unlimited voice, ALL ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} tools, unlimited capacity, and ALL future Venom AI features unlocked forever.\n")
        } else {
            if (planTier == PlanTier.PRO && hasActivePaidOrEvalAccess()) {
                sb.append("PRO Plan Rule: 1-Month (30 days) full access — ALL ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} tools, ALL current features, and unlimited daily voice chat are UNLOCKED.\n")
            }
            if (planTier == PlanTier.MAX && hasActivePaidOrEvalAccess()) {
                sb.append("MAX Plan Rule: 1-Year (365 days) full access — includes ALL PRO benefits PLUS all upcoming new Venom AI features free to use.\n")
            }
        }
        if (planTier == PlanTier.FREE && !hasActivePaidOrEvalAccess()) {
            val mins = freePolicy.dailyVoiceMinutes.coerceIn(1, 1440)
            val humanLimit = PlanEntitlementEngine.formatMinutesShort(mins)
            sb.append("FREE plan is active without login/signup or paid key (BYOK Gemini API key applies).\n")
            sb.append("Free Tier Rule (Controlled Real-Time by Owner Admin Panel /public/free_plan_policy — AUTHORITATIVE over any older catalog note): Daily Free Talk Limit = $mins minutes/day ($humanLimit/day). IMPORTANT: This timer counts ONLY active live conversation time (when the user is speaking or AI is replying) and automatically PAUSES when the mic is open in silence or muted.\n")
            if (freePolicy.allowToolsOnFree) {
                sb.append("FREE PLAN TOOLS UNLOCKED BY OWNER: All ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} device, app, gateway, memory, WhatsApp, YouTube, call, and notification tools ARE ENABLED for Free users right now.\n")
            } else {
                sb.append("FREE PLAN TOOL LOCK: All device, app, memory, WhatsApp, YouTube, call, contact, and notification tools are LOCKED on the Free plan. If the user asks to execute any device command or locked feature, do NOT pretend to run it — speak this exact Admin-configured message: '${freePolicy.lockMessage}'\n")
            }
            if (freePolicy.allowGirlfriendModeOnFree) {
                val gfMins = freePolicy.freeGirlfriendDailyMinutes.coerceIn(1, 1440)
                val gfHuman = PlanEntitlementEngine.formatMinutesShort(gfMins)
                sb.append("FREE PLAN GIRLFRIEND MODE UNLOCKED (LIMITED TIME): Owner has enabled 'allowGirlfriendModeOnFree = true' with a daily limit of $gfMins minutes/day ($gfHuman/day, active speech only). PRO/MAX users have unlimited Girlfriend Mode.\n")
            } else {
                sb.append("FREE PLAN GIRLFRIEND MODE LOCKED: Girlfriend Mode is currently LOCKED on the Free plan (available on PRO/MAX or when Admin enables 'allowGirlfriendModeOnFree'). If asked on Free, do NOT pretend to enable it.\n")
            }
            if (freePolicy.allowPremiumFeaturesOnFree) {
                sb.append("FREE PLAN PREMIUM FEATURES UNLOCKED BY OWNER: Admin has enabled 'allowPremiumFeaturesOnFree = true' right now! Free users CURRENTLY HAVE UNLOCKED access to: Gemini 4 Live, Gemini 3.8 Extended Thinking, all 8 HD Voices, all 8 3D Clay ORB themes, and 2500-char Global Custom Instructions. Answer honestly that these premium features ARE free & unlocked right now thanks to the owner's setting.\n")
            } else {
                sb.append("FREE PLAN PREMIUM FEATURES LOCKED: Standard Free voice models, default voice (Fenrir), and default ORB (Neon Pulse) are active. Gemini 4 Live, Extended Thinking, extra 8 HD Voices/8 ORBs, and Custom Instructions are currently LOCKED unless the user activates PRO/MAX or the owner enables them in Admin Panel.\n")
            }
        }
        if (plans.isNotEmpty()) {
            sb.append("LIVE ADMIN-CONFIGURED PLANS CATALOG (from RTDB /public/plans — cite exact details when asked about plans/pricing/features):\n")
            plans.forEach { p ->
                val priceText = buildString {
                    if (p.priceUsd > 0.0) {
                        val disc = p.safeDiscountPercent()
                        val effUsd = p.effectivePriceUsd()
                        val effInr = p.effectivePriceInr().roundToInt()
                        append("$${String.format(Locale.US, "%.2f", effUsd)} USD (~Rs $effInr INR)")
                        if (disc > 0) append(" [$disc% OFF from $${String.format(Locale.US, "%.2f", p.priceUsd)}]")
                    } else if (p.priceDisplay.isNotBlank()) {
                        append(p.priceDisplay)
                    } else {
                        append("Free")
                    }
                }
                val availTxt = if (p.available) "Available" else "Unavailable"
                val benefitsTxt = if (p.benefits.isNotEmpty()) p.benefits.joinToString("; ") else "Standard tier"
                sb.append("- ${p.name.ifBlank { p.id }} (${p.id}, $availTxt): Price=$priceText | Cycle=${p.billingCycle.ifBlank { "Standard" }} | Limit=${p.dailyLimitNote.ifBlank { "See plan rules" }} | Benefits: $benefitsTxt\n")
            }
        }
        val supportParts = listOfNotNull(
            supportLinks.whatsappUrl.takeIf { it.isNotBlank() }?.let { "WhatsApp: $it" },
            supportLinks.instagramUrl.takeIf { it.isNotBlank() }?.let { "Instagram: $it" },
            supportLinks.telegramUrl.takeIf { it.isNotBlank() }?.let { "Telegram: $it" },
            supportLinks.supportEmail.takeIf { it.isNotBlank() }?.let { "Email: $it" }
        )
        if (supportParts.isNotEmpty()) {
            sb.append("Owner Support Contacts (${DeveloperIdentity.DEVELOPER_NAME}): ${supportParts.joinToString(" | ")}. Payments are verified manually by the owner.")
        }
        return sb.toString().trim()
    }
}

data class LicenseEvaluationOutcome(
    val nextState: CustomerLicenseState,
    val isSuccess: Boolean,
    val userMessage: String
)

object LicenseEvaluator {

    fun sanitizeKey(raw: String?): String {
        return raw?.trim()?.replace(Regex("[^A-Za-z0-9_-]"), "").orEmpty()
    }

    /**
     * Evaluates a customer license status snapshot against current time and device ID.
     * Enforces honest status reporting (never claims payment success or tamper-proof enforcement).
     */
    fun evaluate(
        rawKey: String,
        remote: RemoteLicenseStatusSnapshot?,
        deviceId: String,
        previousState: CustomerLicenseState,
        nowMs: Long = System.currentTimeMillis(),
        currentUid: String = "",
        currentEmail: String = ""
    ): LicenseEvaluationOutcome {
        val rawTrimmed = rawKey.trim()
        if (rawTrimmed.startsWith("AIza", ignoreCase = false)) {
            return LicenseEvaluationOutcome(
                nextState = previousState.copy(
                    isVerifying = false,
                    errorMessage = "Yeh Gemini API Key hai, Venom License Key nahi! Gemini API Key ko Settings -> API Key mein daalein."
                ),
                isSuccess = false,
                userMessage = "Gemini API Key detected in License box — use Settings -> API Key instead."
            )
        }
        val cleanKey = sanitizeKey(rawKey)
        if (cleanKey.length < 6) {
            return LicenseEvaluationOutcome(
                nextState = previousState.copy(
                    isVerifying = false,
                    errorMessage = "Enter a valid license key (minimum 6 characters)."
                ),
                isSuccess = false,
                userMessage = "Invalid license key format."
            )
        }

        if (remote == null) {
            val wasPreviouslyBound = previousState.licenseKeyId.equals(cleanKey, ignoreCase = true)
            val reasonText = if (wasPreviouslyBound) {
                "Key deleted or invalidated by Admin"
            } else {
                "Key not found in RTDB"
            }
            val hist = appendHistory(
                previousState.history,
                cleanKey,
                "FREE",
                LicenseStatus.INVALID.name,
                false,
                reasonText,
                nowMs
            )
            val errMsg = if (wasPreviouslyBound) {
                "License key '$cleanKey' was deleted or is invalid. Paid plan deactivated — reverted to Free tier."
            } else {
                "License key not found or not published yet. Check with support."
            }
            return LicenseEvaluationOutcome(
                nextState = if (wasPreviouslyBound) {
                    CustomerLicenseState(
                        licenseKeyId = "",
                        planTier = PlanTier.FREE,
                        status = LicenseStatus.INVALID,
                        isEvaluation = false,
                        evaluationType = EvaluationType.NONE,
                        expiresAtMs = 0L,
                        maxDevices = 1,
                        authorizedDeviceId = deviceId,
                        entitlements = emptyList(),
                        lastVerifiedAtMs = nowMs,
                        isVerifying = false,
                        errorMessage = errMsg,
                        history = hist
                    )
                } else {
                    previousState.copy(
                        isVerifying = false,
                        errorMessage = errMsg,
                        history = hist
                    )
                },
                isSuccess = false,
                userMessage = if (wasPreviouslyBound) {
                    "License key invalid or deleted by Admin. Reverted to Free tier."
                } else {
                    "License key not found."
                }
            )
        }

        val resolvedPlan = PlanTier.fromString(remote.plan)
        val isExpiredByTime = remote.expiresAtMs > 0L && nowMs >= remote.expiresAtMs
        val rawStatus = remote.status.trim().uppercase()
        val isDeviceMismatch = remote.boundDeviceId.isNotBlank() &&
            remote.maxDevices <= 1 &&
            deviceId.isNotBlank() &&
            remote.boundDeviceId != deviceId
        val isUidMismatch = remote.boundUid.isNotBlank() &&
            currentUid.isNotBlank() &&
            remote.boundUid != currentUid
        val isEmailMismatch = remote.boundEmail.isNotBlank() &&
            currentEmail.isNotBlank() &&
            !remote.boundEmail.equals(currentEmail, ignoreCase = true)

        val effectiveStatus = when {
            rawStatus == "REVOKED" -> LicenseStatus.REVOKED
            rawStatus == "SUSPENDED" || isDeviceMismatch || isUidMismatch || isEmailMismatch -> LicenseStatus.SUSPENDED
            rawStatus == "EXPIRED" || isExpiredByTime -> LicenseStatus.EXPIRED
            remote.isEvaluation || rawStatus == "EVALUATION" -> LicenseStatus.EVALUATION
            rawStatus == "ACTIVE" -> LicenseStatus.ACTIVE
            else -> LicenseStatus.INVALID
        }

        val evalType = if (effectiveStatus == LicenseStatus.EVALUATION) {
            val parsed = EvaluationType.fromString(remote.evaluationType)
            if (parsed == EvaluationType.NONE) EvaluationType.RESTRICTED_TRIAL else parsed
        } else {
            EvaluationType.NONE
        }

        val effectivePlan = when (effectiveStatus) {
            LicenseStatus.ACTIVE, LicenseStatus.EVALUATION -> resolvedPlan
            else -> PlanTier.FREE
        }

        val activeEntitlements = when (effectiveStatus) {
            LicenseStatus.ACTIVE, LicenseStatus.EVALUATION -> remote.entitlements
            else -> emptyList()
        }

        val isAdminKey = cleanKey.startsWith("VNM-ADMIN-", ignoreCase = true) ||
            activeEntitlements.any {
                it.equals("owner_master", ignoreCase = true) ||
                    it.equals("admin_lifetime", ignoreCase = true) ||
                    it.equals("unlimited_lifetime", ignoreCase = true)
            }

        val statusMessage = when {
            isUidMismatch || isEmailMismatch -> "Yeh License Key kisi aur Google account (${remote.boundEmail.ifBlank { "another user" }}) se locked hai. Account mismatch blocked — Owner se transfer karwayein."
            isDeviceMismatch -> "License is bound to another device. Ask the owner to approve Device Transfer in Admin Panel."
            effectiveStatus == LicenseStatus.ACTIVE && isAdminKey -> {
                if (remote.expiresAtMs <= 0L) {
                    "Admin Unlimited (Lifetime) license verified & active."
                } else {
                    "Admin Unlimited license verified & active."
                }
            }
            effectiveStatus == LicenseStatus.ACTIVE -> "${effectivePlan.label} license verified & active."
            effectiveStatus == LicenseStatus.EVALUATION -> "${effectivePlan.label} ${evalType.label} active."
            effectiveStatus == LicenseStatus.EXPIRED -> "This license has expired. Reverted to Free tier."
            effectiveStatus == LicenseStatus.SUSPENDED -> "This license is suspended by the owner. Reverted to Free tier."
            effectiveStatus == LicenseStatus.REVOKED -> "This license has been revoked. Reverted to Free tier."
            else -> "License status is invalid."
        }

        val isOk = effectiveStatus == LicenseStatus.ACTIVE || effectiveStatus == LicenseStatus.EVALUATION
        val hist = appendHistory(
            previousState.history,
            cleanKey,
            resolvedPlan.name,
            effectiveStatus.name,
            effectiveStatus == LicenseStatus.EVALUATION,
            statusMessage,
            nowMs
        )

        return LicenseEvaluationOutcome(
            nextState = CustomerLicenseState(
                planTier = effectivePlan,
                status = effectiveStatus,
                licenseKeyId = cleanKey,
                isEvaluation = effectiveStatus == LicenseStatus.EVALUATION,
                evaluationType = evalType,
                expiresAtMs = remote.expiresAtMs,
                maxDevices = remote.maxDevices.coerceAtLeast(1),
                authorizedDeviceId = deviceId,
                ownerUid = currentUid.ifBlank { remote.boundUid },
                ownerEmail = currentEmail.ifBlank { remote.boundEmail },
                entitlements = activeEntitlements,
                lastVerifiedAtMs = nowMs,
                isVerifying = false,
                errorMessage = if (isOk) null else statusMessage,
                history = hist
            ),
            isSuccess = isOk,
            userMessage = statusMessage
        )
    }

    private fun appendHistory(
        existing: List<LicenseHistoryEntry>,
        keyId: String,
        plan: String,
        status: String,
        isEvaluation: Boolean,
        note: String,
        nowMs: Long
    ): List<LicenseHistoryEntry> {
        val masked = if (keyId.length <= 6) keyId else "${keyId.take(4)}••••${keyId.takeLast(4)}"
        val entry = LicenseHistoryEntry(
            id = "${nowMs}_${keyId.takeLast(4)}",
            keyPreview = masked,
            plan = plan,
            status = status,
            isEvaluation = isEvaluation,
            note = note,
            timestampMs = nowMs
        )
        return (listOf(entry) + existing).take(MAX_HISTORY)
    }

    private const val MAX_HISTORY = 15
}
