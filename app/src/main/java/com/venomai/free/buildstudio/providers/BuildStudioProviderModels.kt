package com.venomai.free.buildstudio.providers

import kotlinx.serialization.Serializable

enum class BuildTargetType(val id: String, val label: String, val shortLabel: String) {
    WEBSITE("website", "Website Builder", "Website"),
    ANDROID("android", "Android App Builder", "Android");

    companion object {
        fun fromId(raw: String?): BuildTargetType {
            val cleaned = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == cleaned } ?: WEBSITE
        }
    }
}

enum class BuildProviderType(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModelId: String,
    val supportsModelFetch: Boolean,
    val requiresApiKeyByDefault: Boolean
) {
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModelId = "gemini-2.5-flash",
        supportsModelFetch = true,
        requiresApiKeyByDefault = true
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModelId = "openai/gpt-4o-mini",
        supportsModelFetch = true,
        requiresApiKeyByDefault = true
    ),
    GROQ(
        id = "groq",
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModelId = "llama-3.3-70b-versatile",
        supportsModelFetch = true,
        requiresApiKeyByDefault = true
    ),
    NVIDIA(
        id = "nvidia",
        displayName = "NVIDIA NIM",
        defaultBaseUrl = "https://integrate.api.nvidia.com/v1",
        defaultModelId = "qwen/qwen2.5-coder-32b-instruct",
        supportsModelFetch = true,
        requiresApiKeyByDefault = true
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom Provider",
        defaultBaseUrl = "",
        defaultModelId = "",
        supportsModelFetch = true,
        requiresApiKeyByDefault = false
    );

    companion object {
        fun fromId(raw: String?): BuildProviderType {
            val cleaned = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == cleaned } ?: GEMINI
        }
    }
}

enum class CustomAuthType(val id: String, val label: String) {
    BEARER_TOKEN("bearer", "Bearer Token (Authorization)"),
    X_API_KEY("x_api_key", "x-api-key Header"),
    CUSTOM_HEADER("custom_header", "Custom Auth Header"),
    NONE("none", "No Auth / Local Endpoint");

    companion object {
        fun fromId(raw: String?): CustomAuthType {
            val cleaned = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == cleaned } ?: BEARER_TOKEN
        }
    }
}

enum class ProviderHealthStatus(val label: String) {
    UNCONFIGURED("Not Configured"),
    READY("Configured"),
    TESTING("Testing..."),
    VERIFIED("Verified"),
    DEGRADED("Temporary Failure"),
    ERROR("Failed")
}

/**
 * Non-secret provider configuration per (target, provider) slot.
 * API keys and custom headers are stored separately inside EncryptedSharedPreferences.
 */
@Serializable
data class ProviderSlotConfig(
    val target: BuildTargetType,
    val provider: BuildProviderType,
    val baseUrl: String = provider.defaultBaseUrl,
    val modelId: String = provider.defaultModelId,
    val customModelName: String = "",
    val fetchedModels: List<String> = emptyList(),
    val enabled: Boolean = true,
    val customAuthType: CustomAuthType = CustomAuthType.BEARER_TOKEN,
    val customAuthHeaderName: String = "Authorization",
    val customInferenceEndpoint: String = "",
    val status: ProviderHealthStatus = ProviderHealthStatus.UNCONFIGURED,
    val statusMessage: String = "Not tested yet",
    val lastLatencyMs: Long = 0L,
    val lastVerifiedAtMs: Long = 0L
) {
    fun effectiveModelLabel(): String {
        val alias = customModelName.trim()
        val id = modelId.trim()
        return when {
            alias.isNotEmpty() && id.isNotEmpty() -> "$alias ($id)"
            id.isNotEmpty() -> id
            else -> "No model selected"
        }
    }

    fun sanitizedForStorage(): ProviderSlotConfig {
        return copy(
            baseUrl = baseUrl.trim().trimEnd('/'),
            modelId = modelId.trim(),
            customModelName = customModelName.trim(),
            fetchedModels = fetchedModels.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(120),
            customAuthHeaderName = customAuthHeaderName.trim().ifBlank { "Authorization" },
            customInferenceEndpoint = customInferenceEndpoint.trim()
        )
    }

    companion object {
        fun defaultFor(target: BuildTargetType, provider: BuildProviderType): ProviderSlotConfig {
            return ProviderSlotConfig(
                target = target,
                provider = provider,
                baseUrl = provider.defaultBaseUrl,
                modelId = provider.defaultModelId,
                enabled = provider != BuildProviderType.CUSTOM
            )
        }
    }
}

/**
 * Pipeline & fallback settings scoped strictly to one BuildTargetType (Website OR Android).
 */
@Serializable
data class TargetAiPipelineSettings(
    val target: BuildTargetType,
    val primaryProvider: BuildProviderType = BuildProviderType.GEMINI,
    val automaticFallbackEnabled: Boolean = true,
    val retryBeforeFallback: Boolean = true,
    val maxSameProviderRetries: Int = 1,
    val confirmBeforeFallbackSwitch: Boolean = false,
    val priorityOrder: List<BuildProviderType> = BuildProviderType.entries.toList(),
    val projectProviderOverrides: Map<String, BuildProviderType> = emptyMap()
) {
    fun normalized(): TargetAiPipelineSettings {
        val validOrder = (priorityOrder + BuildProviderType.entries).distinct()
        return copy(
            maxSameProviderRetries = maxSameProviderRetries.coerceIn(0, 2),
            priorityOrder = validOrder,
            projectProviderOverrides = projectProviderOverrides
                .filterKeys { it.isNotBlank() }
        )
    }

    fun effectivePrimaryForProject(projectId: String?): BuildProviderType {
        val pid = projectId?.trim().orEmpty()
        return if (pid.isNotEmpty()) {
            projectProviderOverrides[pid] ?: primaryProvider
        } else {
            primaryProvider
        }
    }

    fun orderedCandidates(projectId: String? = null, explicitOverride: BuildProviderType? = null): List<BuildProviderType> {
        val first = explicitOverride ?: effectivePrimaryForProject(projectId)
        if (!automaticFallbackEnabled) {
            return listOf(first)
        }
        val remaining = normalized().priorityOrder.filter { it != first }
        return listOf(first) + remaining
    }
}

/**
 * Secret-free metadata container persisted in private SharedPreferences.
 * API keys and custom headers live strictly in EncryptedSharedPreferences.
 */
@Serializable
data class BuildStudioAiConfigStorage(
    val websiteSettings: TargetAiPipelineSettings = TargetAiPipelineSettings(BuildTargetType.WEBSITE),
    val androidSettings: TargetAiPipelineSettings = TargetAiPipelineSettings(BuildTargetType.ANDROID),
    val websiteSlots: Map<BuildProviderType, ProviderSlotConfig> = defaultSlots(BuildTargetType.WEBSITE),
    val androidSlots: Map<BuildProviderType, ProviderSlotConfig> = defaultSlots(BuildTargetType.ANDROID)
) {
    fun settingsFor(target: BuildTargetType): TargetAiPipelineSettings =
        when (target) {
            BuildTargetType.WEBSITE -> websiteSettings
            BuildTargetType.ANDROID -> androidSettings
        }.normalized()

    fun slotsFor(target: BuildTargetType): Map<BuildProviderType, ProviderSlotConfig> =
        when (target) {
            BuildTargetType.WEBSITE -> websiteSlots
            BuildTargetType.ANDROID -> androidSlots
        }

    fun slotFor(target: BuildTargetType, provider: BuildProviderType): ProviderSlotConfig =
        slotsFor(target)[provider] ?: ProviderSlotConfig.defaultFor(target, provider)

    fun withUpdatedSettings(target: BuildTargetType, updated: TargetAiPipelineSettings): BuildStudioAiConfigStorage {
        val norm = updated.copy(target = target).normalized()
        return when (target) {
            BuildTargetType.WEBSITE -> copy(websiteSettings = norm)
            BuildTargetType.ANDROID -> copy(androidSettings = norm)
        }
    }

    fun withUpdatedSlot(slot: ProviderSlotConfig): BuildStudioAiConfigStorage {
        val clean = slot.sanitizedForStorage()
        return when (clean.target) {
            BuildTargetType.WEBSITE -> copy(websiteSlots = websiteSlots + (clean.provider to clean))
            BuildTargetType.ANDROID -> copy(androidSlots = androidSlots + (clean.provider to clean))
        }
    }

    fun normalized(): BuildStudioAiConfigStorage {
        val wSlots = BuildProviderType.entries.associateWith { p ->
            (websiteSlots[p] ?: ProviderSlotConfig.defaultFor(BuildTargetType.WEBSITE, p))
                .copy(target = BuildTargetType.WEBSITE, provider = p)
                .sanitizedForStorage()
        }
        val aSlots = BuildProviderType.entries.associateWith { p ->
            (androidSlots[p] ?: ProviderSlotConfig.defaultFor(BuildTargetType.ANDROID, p))
                .copy(target = BuildTargetType.ANDROID, provider = p)
                .sanitizedForStorage()
        }
        return copy(
            websiteSettings = websiteSettings.copy(target = BuildTargetType.WEBSITE).normalized(),
            androidSettings = androidSettings.copy(target = BuildTargetType.ANDROID).normalized(),
            websiteSlots = wSlots,
            androidSlots = aSlots
        )
    }

    companion object {
        fun defaultSlots(target: BuildTargetType): Map<BuildProviderType, ProviderSlotConfig> =
            BuildProviderType.entries.associateWith { ProviderSlotConfig.defaultFor(target, it) }
    }
}

/**
 * UI-safe view of a provider slot secret status (holds only length + last 4 preview, never exposed in logs).
 */
data class ProviderSecretPreview(
    val hasApiKey: Boolean = false,
    val maskedPreview: String = "",
    val hasCustomHeaders: Boolean = false
) {
    companion object {
        fun fromRaw(apiKey: String, customHeaders: String): ProviderSecretPreview {
            val cleanKey = apiKey.trim()
            val preview = when {
                cleanKey.isEmpty() -> ""
                cleanKey.length <= 4 -> "••••"
                else -> "••••${cleanKey.takeLast(4)}"
            }
            return ProviderSecretPreview(
                hasApiKey = cleanKey.isNotEmpty(),
                maskedPreview = preview,
                hasCustomHeaders = customHeaders.trim().isNotEmpty()
            )
        }
    }
}

data class PendingFallbackSwitchPrompt(
    val target: BuildTargetType,
    val fromProvider: BuildProviderType,
    val toProvider: BuildProviderType,
    val failureReason: String
)

/**
 * Isolated encrypted secret vault contract for Build Studio coding providers.
 * Strictly separate from VenomSettings.apiKey (Gemini Live voice key).
 */
interface BuildStudioProviderVault {
    fun loadProviderApiKey(target: BuildTargetType, provider: BuildProviderType): String
    fun saveProviderApiKey(target: BuildTargetType, provider: BuildProviderType, apiKey: String)
    fun loadCustomHeaders(target: BuildTargetType, provider: BuildProviderType): String
    fun saveCustomHeaders(target: BuildTargetType, provider: BuildProviderType, headersRaw: String)
    fun allStoredSecrets(): List<String>
    fun secretPreview(target: BuildTargetType, provider: BuildProviderType): ProviderSecretPreview {
        return ProviderSecretPreview.fromRaw(
            loadProviderApiKey(target, provider),
            loadCustomHeaders(target, provider)
        )
    }
}
