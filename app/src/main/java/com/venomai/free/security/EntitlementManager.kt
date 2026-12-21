package com.venomai.free.security

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanEntitlements
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.remote.RemoteFeatureFlags
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * Single authoritative source of how a user's current access was verified.
 * Never constructed from AI output or chat text.
 */
sealed class AccessSource {
    data object Free : AccessSource()
    data object PaidSubscription : AccessSource()
    data object UserOwnApiKey : AccessSource()

    fun label(): String = when (this) {
        Free -> "FREE"
        PaidSubscription -> "PAID_SUBSCRIPTION"
        UserOwnApiKey -> "USER_OWN_API_KEY"
    }
}

enum class EntitlementTier {
    FREE,
    PAID
}

enum class PaidFeature {
    PAID_VOICE_CHAT_COMMANDS,
    ALL_DEVICE_TOOLS,
    BUILD_STUDIO_WEBSITE_BUILDER,
    BUILD_STUDIO_ANDROID_ZIP_BUILDER,
    BUILD_STUDIO_BACKUP_RESTORE,
    PREMIUM_OVERLAY_STYLES,
    PREMIUM_EDGE_STYLES,
    PREMIUM_UI_THEMES,
    PREMIUM_ORBS,
    PREMIUM_VOICES,
    PREMIUM_MODELS,
    CUSTOM_INSTRUCTIONS,
    GIRLFRIEND_MODE,
    TASK_AGENT_ADVANCED,
    HIDDEN_TERMINAL,
    IMAGE_GENERATION,
    VIDEO_GENERATION,
    WHATSAPP_AUTOMATION_PRO
}

/**
 * Encrypted, non-secret verification receipt for a user-provided API key.
 * Never stores the raw API key — only its SHA-256 fingerprint bound to
 * providerId + baseUrl + modelId.
 */
@Serializable
data class ApiKeyVerificationRecord(
    val providerId: String = "",
    val baseUrl: String = "",
    val modelId: String = "",
    val keyFingerprint: String = "",
    val validated: Boolean = false,
    val validatedAt: Long = 0L,
    val lastFailureReason: String = ""
) {
    fun matches(
        providerId: String,
        baseUrl: String,
        modelId: String,
        rawKey: String
    ): Boolean {
        if (!validated || validatedAt <= 0L || keyFingerprint.isBlank()) return false
        val cleanedKey = rawKey.trim()
        if (cleanedKey.isEmpty()) return false
        val expectedFingerprint = ApiKeyFingerprinter.sha256Hex(cleanedKey)
        return this.providerId.equals(providerId.trim(), ignoreCase = true) &&
            this.baseUrl.trim().trimEnd('/').equals(baseUrl.trim().trimEnd('/'), ignoreCase = true) &&
            this.modelId.trim().equals(modelId.trim(), ignoreCase = true) &&
            this.keyFingerprint == expectedFingerprint
    }
}

object ApiKeyFingerprinter {
    fun sha256Hex(rawKey: String): String {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(cleaned.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

data class Entitlement(
    val tier: EntitlementTier = EntitlementTier.FREE,
    val source: AccessSource = AccessSource.Free,
    val verifiedAt: Long = 0L,
    val planTier: PlanTier = PlanTier.FREE,
    val apiKeyVerified: Boolean = false,
    val verifiedProviderId: String? = null,
    val resolvedPlanEntitlements: PlanEntitlements = PlanEntitlementEngine.resolve(CustomerLicenseState())
) {
    val isPaidSubscription: Boolean
        get() = source is AccessSource.PaidSubscription

    val isUserOwnApiKeyVerified: Boolean
        get() = apiKeyVerified && !verifiedProviderId.isNullOrBlank()
}

/**
 * Single source of truth for feature entitlements.
 *
 * SECURITY INVARIANTS:
 * - No public setter like setPremium(true).
 * - No method callable by AI chat/LLM response parsing.
 * - Derived exclusively from verified subscription records and live-validated encrypted API keys.
 */
interface EntitlementManager {
    val entitlement: StateFlow<Entitlement>
    fun canUse(feature: PaidFeature): Boolean
    fun canUseTool(toolName: String): Boolean
    suspend fun refresh()
    fun onAuthFailure(providerId: String, httpCode: Int, reason: String = "")
}

/**
 * Snapshot of current app-verified inputs passed into [VenomEntitlementManager].
 * Provided only by verified Kotlin code (storage / license repo / config store), NEVER by LLM text.
 */
data class VerifiedEntitlementSnapshot(
    val licenseState: CustomerLicenseState = CustomerLicenseState(),
    val freePlanPolicy: RemoteFreePlanPolicy = RemoteFreePlanPolicy(),
    val featureFlags: RemoteFeatureFlags = RemoteFeatureFlags(),
    val activeProviderId: String = "",
    val activeBaseUrl: String = "",
    val activeModelId: String = "",
    val activeRawApiKey: String = "",
    val storedKeyRecord: ApiKeyVerificationRecord? = null,
    val secondaryProviderId: String = "",
    val secondaryBaseUrl: String = "",
    val secondaryModelId: String = "",
    val secondaryRawApiKey: String = "",
    val secondaryKeyRecord: ApiKeyVerificationRecord? = null
)

/**
 * Production implementation of [EntitlementManager].
 * Computes entitlements deterministically from verified subscription + live-verified key records.
 */
class VenomEntitlementManager(
    private val snapshotProvider: () -> VerifiedEntitlementSnapshot,
    private val onInvalidateStoredKeyRecord: (providerId: String, reason: String) -> Unit = { _, _ -> },
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) : EntitlementManager {

    private val _entitlement = MutableStateFlow(computeEntitlement(snapshotProvider()))
    override val entitlement: StateFlow<Entitlement> = _entitlement.asStateFlow()

    override suspend fun refresh() {
        _entitlement.value = computeEntitlement(snapshotProvider())
    }

    /**
     * Synchronous refresh helper for non-suspending verified code paths
     * (e.g., immediately after license state or encrypted key vault changes).
     */
    fun refreshNow() {
        _entitlement.value = computeEntitlement(snapshotProvider())
    }

    /**
     * Immediately revokes a key's verified status when a provider returns HTTP 401/403
     * and downgrades access right away.
     */
    override fun onAuthFailure(providerId: String, httpCode: Int, reason: String) {
        if (httpCode != 401 && httpCode != 403) return
        val msg = reason.ifBlank { "Authentication failed (HTTP $httpCode). API key invalidated." }
        onInvalidateStoredKeyRecord(providerId, msg)
        _entitlement.value = computeEntitlement(snapshotProvider())
    }

    override fun canUse(feature: PaidFeature): Boolean {
        val current = _entitlement.value
        val planEnt = current.resolvedPlanEntitlements
        if (planEnt.isAdminUnlimited) return true

        return when (feature) {
            // Subscription-only studio & cosmetic unlocks (never unlocked by fake chat claims)
            PaidFeature.BUILD_STUDIO_WEBSITE_BUILDER -> planEnt.buildStudioWebsiteBuilderAllowed
            PaidFeature.BUILD_STUDIO_ANDROID_ZIP_BUILDER -> planEnt.buildStudioAndroidZipBuilderAllowed
            PaidFeature.BUILD_STUDIO_BACKUP_RESTORE -> planEnt.buildStudioBackupRestoreAllowed
            PaidFeature.PREMIUM_OVERLAY_STYLES -> current.isPaidSubscription
            PaidFeature.PREMIUM_EDGE_STYLES -> true // Screen Vision Edge Glow Studio is 100% FREE on all plans
            PaidFeature.PREMIUM_UI_THEMES -> current.isPaidSubscription || planEnt.isUiDesignAllowed("cyberpunk_neon")
            PaidFeature.PREMIUM_ORBS -> current.isPaidSubscription || planEnt.isOrbAllowed("quantum_singularity")
            PaidFeature.PREMIUM_VOICES -> current.isPaidSubscription || planEnt.isVoiceAllowed("Kore")
            PaidFeature.PREMIUM_MODELS -> current.isPaidSubscription || planEnt.isModelAllowed("gemini-4-live")
            PaidFeature.CUSTOM_INSTRUCTIONS -> planEnt.customInstructionsAllowed
            PaidFeature.GIRLFRIEND_MODE -> planEnt.girlfriendModeAllowed
            PaidFeature.WHATSAPP_AUTOMATION_PRO -> current.isPaidSubscription

            // BYOK-capable features: require EITHER verified PaidSubscription OR live-verified UserOwnApiKey
            PaidFeature.TASK_AGENT_ADVANCED,
            PaidFeature.HIDDEN_TERMINAL,
            PaidFeature.IMAGE_GENERATION,
            PaidFeature.VIDEO_GENERATION -> current.tier == EntitlementTier.PAID

            // Paid voice/chat commands & device tools: unlocked by active PaidSubscription,
            // Admin-enabled Free policy, or live-verified UserOwnApiKey
            PaidFeature.PAID_VOICE_CHAT_COMMANDS,
            PaidFeature.ALL_DEVICE_TOOLS -> planEnt.allToolsAllowed || current.isUserOwnApiKeyVerified
        }
    }

    override fun canUseTool(toolName: String): Boolean {
        val normalized = toolName.trim()
        if (normalized.isEmpty()) return false
        val current = _entitlement.value
        val planEnt = current.resolvedPlanEntitlements
        if (planEnt.isAdminUnlimited) return true

        // Read-only list/inspection overlay tools remain allowed so the user can browse free styles
        if (normalized in FREE_ALWAYS_ALLOWED_TOOLS) return true

        // Build Studio website run tool requires subscription Build Studio permission
        if (normalized == "run_website") {
            return canUse(PaidFeature.BUILD_STUDIO_WEBSITE_BUILDER) || planEnt.allToolsAllowed
        }

        // Task Agent / Terminal / Image generation tools require verified PAID entitlement (Subscription or live-verified BYOK)
        if (normalized in BYOK_OR_SUBSCRIPTION_TOOLS) {
            return current.tier == EntitlementTier.PAID
        }

        // All other tools obey PlanEntitlements + live-verified UserOwnApiKey
        if (normalized in planEnt.blockedTools) {
            return canUse(PaidFeature.ALL_DEVICE_TOOLS)
        }
        return planEnt.allToolsAllowed || current.isUserOwnApiKeyVerified
    }

    private fun computeEntitlement(snapshot: VerifiedEntitlementSnapshot): Entitlement {
        val now = nowProvider()
        val planEnt = PlanEntitlementEngine.resolve(
            licenseState = snapshot.licenseState,
            freePolicy = snapshot.freePlanPolicy,
            featureFlags = snapshot.featureFlags
        )

        val primaryKeyValid = snapshot.storedKeyRecord?.matches(
            providerId = snapshot.activeProviderId,
            baseUrl = snapshot.activeBaseUrl,
            modelId = snapshot.activeModelId,
            rawKey = snapshot.activeRawApiKey
        ) == true

        val secondaryKeyValid = snapshot.secondaryKeyRecord?.matches(
            providerId = snapshot.secondaryProviderId,
            baseUrl = snapshot.secondaryBaseUrl,
            modelId = snapshot.secondaryModelId,
            rawKey = snapshot.secondaryRawApiKey
        ) == true

        val apiKeyVerified = primaryKeyValid || secondaryKeyValid
        val verifiedProvider = when {
            primaryKeyValid -> snapshot.activeProviderId.ifBlank { snapshot.storedKeyRecord?.providerId }
            secondaryKeyValid -> snapshot.secondaryProviderId.ifBlank { snapshot.secondaryKeyRecord?.providerId }
            else -> null
        }

        val hasPaidSubscription = planEnt.effectivePlan != PlanTier.FREE &&
            (snapshot.licenseState.hasActivePaidOrEvalAccess() || planEnt.isAdminUnlimited)

        return when {
            hasPaidSubscription -> Entitlement(
                tier = EntitlementTier.PAID,
                source = AccessSource.PaidSubscription,
                verifiedAt = now,
                planTier = planEnt.effectivePlan,
                apiKeyVerified = apiKeyVerified,
                verifiedProviderId = verifiedProvider,
                resolvedPlanEntitlements = planEnt
            )
            apiKeyVerified -> Entitlement(
                tier = EntitlementTier.PAID,
                source = AccessSource.UserOwnApiKey,
                verifiedAt = now,
                planTier = PlanTier.FREE,
                apiKeyVerified = true,
                verifiedProviderId = verifiedProvider,
                resolvedPlanEntitlements = planEnt
            )
            else -> Entitlement(
                tier = EntitlementTier.FREE,
                source = AccessSource.Free,
                verifiedAt = now,
                planTier = PlanTier.FREE,
                apiKeyVerified = false,
                verifiedProviderId = null,
                resolvedPlanEntitlements = planEnt
            )
        }
    }

    companion object {
        private val FREE_ALWAYS_ALLOWED_TOOLS = setOf(
            "list_overlay_styles",
            "list_edge_styles",
            "set_edge_style",
            "update_edge_setting",
            "preview_edge_style",
            "reset_overlay_style",
            "manage_app_update",
            "auto_update_app"
        )

        private val BYOK_OR_SUBSCRIPTION_TOOLS = setOf(
            "task_agent_gateway",
            "hidden_terminal_gateway",
            "image_generate"
        )
    }
}
