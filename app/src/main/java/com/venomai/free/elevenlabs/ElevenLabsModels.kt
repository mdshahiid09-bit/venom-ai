package com.venomai.free.elevenlabs

import kotlinx.serialization.Serializable
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

enum class VoiceRoute {
    GEMINI,
    ELEVEN
}

object ElevenLabsModelWhitelist {
    const val DEFAULT_MODEL_ID = "eleven_flash_v2_5"
    const val MULTILINGUAL_MODEL_ID = "eleven_multilingual_v2"
    const val OUTPUT_FORMAT_PCM_24K = "pcm_24000"

    val ALLOWED_MODELS: List<String> = listOf(
        DEFAULT_MODEL_ID,
        MULTILINGUAL_MODEL_ID
    )

    val MODEL_LABELS: Map<String, String> = mapOf(
        DEFAULT_MODEL_ID to "Eleven Flash v2.5 (Low Latency, Default)",
        MULTILINGUAL_MODEL_ID to "Eleven Multilingual v2 (Rich Prosody)"
    )

    fun isAllowed(modelId: String?): Boolean {
        val clean = modelId?.trim().orEmpty()
        return clean in ALLOWED_MODELS
    }

    fun validateOrDefault(modelId: String?): String {
        val clean = modelId?.trim().orEmpty()
        return if (clean in ALLOWED_MODELS) clean else DEFAULT_MODEL_ID
    }

    fun requireAllowed(modelId: String): String {
        val clean = modelId.trim()
        require(clean in ALLOWED_MODELS) {
            "Unsupported ElevenLabs model '$clean'. Allowed: ${ALLOWED_MODELS.joinToString()}"
        }
        return clean
    }

    fun labelFor(modelId: String): String = MODEL_LABELS[modelId] ?: modelId
}

@Serializable
data class ElevenLabsVoiceSettings(
    val stability: Float = 0.50f,
    val similarityBoost: Float = 0.75f,
    val speed: Float = 1.00f,
    val style: Float = 0.00f,
    val useSpeakerBoost: Boolean = true
) {
    fun sanitized(): ElevenLabsVoiceSettings = copy(
        stability = stability.coerceIn(0.0f, 1.0f),
        similarityBoost = similarityBoost.coerceIn(0.0f, 1.0f),
        speed = speed.coerceIn(0.7f, 1.2f),
        style = style.coerceIn(0.0f, 1.0f)
    )
}

@Serializable
data class ElevenLabsProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val voiceId: String,
    val voiceName: String = "",
    val modelId: String = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID,
    val settings: ElevenLabsVoiceSettings = ElevenLabsVoiceSettings(),
    val validatedModelId: String? = null,
    val validatedAtMs: Long = 0L
) {
    val isValidatedForSelectedModel: Boolean
        get() = voiceId.isNotBlank() &&
            ElevenLabsModelWhitelist.isAllowed(modelId) &&
            validatedModelId == modelId &&
            validatedAtMs > 0L

    fun sanitized(): ElevenLabsProfile = copy(
        name = name.trim().take(MAX_PROFILE_NAME_LENGTH),
        voiceId = voiceId.trim(),
        voiceName = voiceName.trim().take(80),
        modelId = ElevenLabsModelWhitelist.validateOrDefault(modelId),
        settings = settings.sanitized()
    )

    companion object {
        const val MAX_PROFILE_NAME_LENGTH = 48
    }
}

@Serializable
data class ElevenLabsAccountConfig(
    val enabled: Boolean = false,
    val allowGeminiFallback: Boolean = false,
    val activeProfileId: String? = null,
    val profiles: List<ElevenLabsProfile> = emptyList()
) {
    fun activeProfile(): ElevenLabsProfile? {
        if (profiles.isEmpty()) return null
        return activeProfileId?.let { id -> profiles.firstOrNull { it.id == id } }
    }

    fun sanitized(): ElevenLabsAccountConfig {
        val cleanProfiles = profiles.map { it.sanitized() }.filter { it.name.isNotBlank() && it.voiceId.isNotBlank() }
        val active = activeProfileId?.takeIf { id -> cleanProfiles.any { it.id == id } }
        val canStayEnabled = enabled && active != null && cleanProfiles.firstOrNull { it.id == active }?.isValidatedForSelectedModel == true
        return copy(
            enabled = canStayEnabled,
            activeProfileId = active,
            profiles = cleanProfiles
        )
    }
}

data class ElevenLabsQuotaInfo(
    val characterCount: Long = 0L,
    val characterLimit: Long = 0L,
    val tier: String = "",
    val nextResetUnix: Long? = null,
    val unavailableReason: String? = null
) {
    val isAvailable: Boolean get() = unavailableReason == null && characterLimit >= 0L
    val remainingCharacters: Long get() = (characterLimit - characterCount).coerceAtLeast(0L)
}

data class ElevenLabsVoiceItem(
    val voiceId: String,
    val name: String,
    val category: String = "",
    val previewUrl: String? = null,
    val labelsSummary: String = ""
)

enum class ElevenLabsErrorKind(val title: String) {
    INVALID_KEY("Invalid API Key"),
    MISSING_PERMISSION("Missing Key Permission"),
    QUOTA_EXHAUSTED("Quota Exhausted"),
    PAID_PLAN_REQUIRED("Paid Plan Required"),
    VOICE_NOT_FOUND("Voice Not Found"),
    RATE_LIMIT("Rate Limited"),
    NETWORK("Network Error"),
    UNKNOWN("ElevenLabs Error")
}

data class ElevenLabsError(
    val kind: ElevenLabsErrorKind,
    val httpCode: Int? = null,
    val userMessage: String,
    val technicalDetail: String = ""
) {
    override fun toString(): String =
        "ElevenLabsError(kind=$kind, httpCode=$httpCode, message=$userMessage)"
}

data class ElevenLabsRuntimeSnapshot(
    val enabled: Boolean = false,
    val activeRoute: VoiceRoute = VoiceRoute.GEMINI,
    val isFallbackGeminiActive: Boolean = false,
    val activeVoiceLabel: String = "",
    val activeModelId: String = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID,
    val bannerError: ElevenLabsError? = null,
    val keyLast4: String = "",
    val hasKey: Boolean = false,
    val accountScopeLabel: String = "signed_out",
    val keystoreWarning: String? = null,
    val statusNote: String? = null
) {
    val routeBadgeText: String
        get() = when {
            isFallbackGeminiActive -> "Fallback: Gemini"
            activeRoute == VoiceRoute.ELEVEN -> "Active: ElevenLabs - Gemini Voice Muted"
            else -> "Active: Gemini"
        }
}

data class RoutedAudioChunk(
    val epoch: Long,
    val source: VoiceRoute,
    val pcmBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RoutedAudioChunk) return false
        return epoch == other.epoch && source == other.source && pcmBytes.contentEquals(other.pcmBytes)
    }

    override fun hashCode(): Int {
        var result = epoch.hashCode()
        result = 31 * result + source.hashCode()
        result = 31 * result + pcmBytes.contentHashCode()
        return result
    }
}

data class ProfileDeleteOutcome(
    val config: ElevenLabsAccountConfig,
    val turnedOff: Boolean,
    val message: String
)

object ElevenLabsKeyMasker {
    private const val MASK_PREFIX = "••••"
    private val SK_TOKEN_REGEX = Regex("""\bsk_[A-Za-z0-9_\-]{8,}\b""")
    private val HEADER_SECRET_REGEX = Regex("""(?i)(xi[-_]api[-_]key["'\s:=]+)[^\s"',}]+""")
    private val QUERY_SECRET_REGEX = Regex("""(?i)([?&](?:xi[-_]api[-_]key|api[-_]key|key)=)[^&\s]+""")

    fun last4(rawKey: String?): String {
        val clean = rawKey?.trim().orEmpty()
        return if (clean.length >= 4) clean.takeLast(4) else ""
    }

    fun mask(rawKey: String?): String {
        val clean = rawKey?.trim().orEmpty()
        if (clean.isEmpty()) return ""
        return if (clean.length > 4) {
            "$MASK_PREFIX${clean.takeLast(4)}"
        } else {
            MASK_PREFIX
        }
    }

    fun displaySavedSummary(last4: String): String {
        return if (last4.length == 4) "$MASK_PREFIX$last4" else if (last4.isNotEmpty()) MASK_PREFIX else "Not saved"
    }

    fun redactSecrets(text: String, secretKey: String? = null): String {
        var out = text
        val cleanSecret = secretKey?.trim().orEmpty()
        if (cleanSecret.length >= 4) {
            out = out.replace(cleanSecret, "[REDACTED]")
        }
        out = SK_TOKEN_REGEX.replace(out, "[REDACTED]")
        out = HEADER_SECRET_REGEX.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = QUERY_SECRET_REGEX.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        return out
    }
}

object ElevenLabsUrlBuilder {
    const val REST_BASE_URL = "https://api.elevenlabs.io"
    private const val WS_BASE_URL = "wss://api.elevenlabs.io/v1/text-to-speech"
    const val INACTIVITY_TIMEOUT_SEC = 180
    private val VOICE_ID_REGEX = Regex("""^[A-Za-z0-9_\-]{4,80}$""")

    fun isValidVoiceIdFormat(voiceId: String?): Boolean {
        val clean = voiceId?.trim().orEmpty()
        return VOICE_ID_REGEX.matches(clean)
    }

    fun buildStreamInputUrl(voiceId: String, modelId: String): String {
        val cleanVoice = voiceId.trim()
        require(isValidVoiceIdFormat(cleanVoice)) { "Invalid ElevenLabs voice ID format." }
        val safeModel = ElevenLabsModelWhitelist.requireAllowed(modelId)
        val encodedVoice = URLEncoder.encode(cleanVoice, StandardCharsets.UTF_8.name())
        val encodedModel = URLEncoder.encode(safeModel, StandardCharsets.UTF_8.name())
        return "$WS_BASE_URL/$encodedVoice/stream-input" +
            "?model_id=$encodedModel" +
            "&output_format=${ElevenLabsModelWhitelist.OUTPUT_FORMAT_PCM_24K}" +
            "&auto_mode=true" +
            "&inactivity_timeout=$INACTIVITY_TIMEOUT_SEC"
    }

    fun buildRestVoicesUrl(): String = "$REST_BASE_URL/v1/voices"

    fun buildRestVoiceLookupUrl(voiceId: String): String {
        val cleanVoice = voiceId.trim()
        require(isValidVoiceIdFormat(cleanVoice)) { "Invalid ElevenLabs voice ID format." }
        val encodedVoice = URLEncoder.encode(cleanVoice, StandardCharsets.UTF_8.name())
        return "$REST_BASE_URL/v1/voices/$encodedVoice"
    }

    fun buildRestSubscriptionUrl(): String = "$REST_BASE_URL/v1/user/subscription"

    fun buildRestTtsTestUrl(voiceId: String): String {
        val cleanVoice = voiceId.trim()
        require(isValidVoiceIdFormat(cleanVoice)) { "Invalid ElevenLabs voice ID format." }
        val encodedVoice = URLEncoder.encode(cleanVoice, StandardCharsets.UTF_8.name())
        return "$REST_BASE_URL/v1/text-to-speech/$encodedVoice?output_format=${ElevenLabsModelWhitelist.OUTPUT_FORMAT_PCM_24K}"
    }
}

object ElevenLabsProfileStoreOps {
    fun addProfile(
        config: ElevenLabsAccountConfig,
        name: String,
        voiceId: String,
        voiceName: String = "",
        modelId: String = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID,
        settings: ElevenLabsVoiceSettings = ElevenLabsVoiceSettings(),
        activateImmediately: Boolean = true,
        profileId: String = UUID.randomUUID().toString()
    ): Result<ElevenLabsAccountConfig> {
        val cleanName = name.trim().take(ElevenLabsProfile.MAX_PROFILE_NAME_LENGTH)
        val cleanVoice = voiceId.trim()
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Profile name is required."))
        if (!ElevenLabsUrlBuilder.isValidVoiceIdFormat(cleanVoice)) {
            return Result.failure(IllegalArgumentException("Enter a valid ElevenLabs voice ID."))
        }
        if (!ElevenLabsModelWhitelist.isAllowed(modelId)) {
            return Result.failure(IllegalArgumentException("Only eleven_flash_v2_5 and eleven_multilingual_v2 are supported."))
        }
        val profile = ElevenLabsProfile(
            id = profileId,
            name = cleanName,
            voiceId = cleanVoice,
            voiceName = voiceName.trim(),
            modelId = modelId.trim(),
            settings = settings.sanitized(),
            validatedModelId = null,
            validatedAtMs = 0L
        )
        val nextProfiles = config.profiles + profile
        val nextActiveId = if (activateImmediately || config.activeProfileId == null) profile.id else config.activeProfileId
        // A newly activated profile is unvalidated until test synthesis succeeds, so turn OFF if switched.
        val nextEnabled = if (activateImmediately) false else config.enabled
        return Result.success(
            config.copy(
                enabled = nextEnabled,
                activeProfileId = nextActiveId,
                profiles = nextProfiles
            )
        )
    }

    fun renameProfile(
        config: ElevenLabsAccountConfig,
        profileId: String,
        newName: String
    ): Result<ElevenLabsAccountConfig> {
        val cleanName = newName.trim().take(ElevenLabsProfile.MAX_PROFILE_NAME_LENGTH)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Profile name cannot be empty."))
        if (config.profiles.none { it.id == profileId }) {
            return Result.failure(IllegalArgumentException("Profile not found."))
        }
        val updated = config.profiles.map { if (it.id == profileId) it.copy(name = cleanName) else it }
        return Result.success(config.copy(profiles = updated))
    }

    fun selectProfile(
        config: ElevenLabsAccountConfig,
        profileId: String
    ): Result<ElevenLabsAccountConfig> {
        val target = config.profiles.firstOrNull { it.id == profileId }
            ?: return Result.failure(IllegalArgumentException("Profile not found."))
        val stayEnabled = config.enabled && target.isValidatedForSelectedModel
        return Result.success(
            config.copy(
                enabled = stayEnabled,
                activeProfileId = target.id
            )
        )
    }

    fun deleteProfile(
        config: ElevenLabsAccountConfig,
        profileId: String
    ): Result<ProfileDeleteOutcome> {
        val target = config.profiles.firstOrNull { it.id == profileId }
            ?: return Result.failure(IllegalArgumentException("Profile not found."))
        val remaining = config.profiles.filterNot { it.id == profileId }
        val wasActive = config.activeProfileId == profileId
        return if (wasActive) {
            val next = config.copy(
                enabled = false,
                activeProfileId = remaining.firstOrNull()?.id,
                profiles = remaining
            )
            Result.success(
                ProfileDeleteOutcome(
                    config = next,
                    turnedOff = true,
                    message = "Active profile '${target.name}' deleted. ElevenLabs voice turned OFF."
                )
            )
        } else {
            val next = config.copy(profiles = remaining)
            Result.success(
                ProfileDeleteOutcome(
                    config = next,
                    turnedOff = false,
                    message = "Profile '${target.name}' deleted."
                )
            )
        }
    }

    fun updateProfileModelAndSettings(
        config: ElevenLabsAccountConfig,
        profileId: String,
        modelId: String? = null,
        voiceId: String? = null,
        voiceName: String? = null,
        settings: ElevenLabsVoiceSettings? = null
    ): Result<ElevenLabsAccountConfig> {
        val current = config.profiles.firstOrNull { it.id == profileId }
            ?: return Result.failure(IllegalArgumentException("Profile not found."))
        val resolvedModel = modelId?.trim()?.let {
            if (!ElevenLabsModelWhitelist.isAllowed(it)) {
                return Result.failure(IllegalArgumentException("Unsupported model '$it'."))
            }
            it
        } ?: current.modelId
        val resolvedVoiceId = voiceId?.trim()?.let {
            if (!ElevenLabsUrlBuilder.isValidVoiceIdFormat(it)) {
                return Result.failure(IllegalArgumentException("Invalid voice ID format."))
            }
            it
        } ?: current.voiceId
        val voiceOrModelChanged = resolvedModel != current.modelId || resolvedVoiceId != current.voiceId
        val updatedProfile = current.copy(
            voiceId = resolvedVoiceId,
            voiceName = voiceName?.trim() ?: if (resolvedVoiceId != current.voiceId) "" else current.voiceName,
            modelId = resolvedModel,
            settings = (settings ?: current.settings).sanitized(),
            validatedModelId = if (voiceOrModelChanged) null else current.validatedModelId,
            validatedAtMs = if (voiceOrModelChanged) 0L else current.validatedAtMs
        )
        val updatedProfiles = config.profiles.map { if (it.id == profileId) updatedProfile else it }
        val nextEnabled = if (config.activeProfileId == profileId && voiceOrModelChanged) false else config.enabled
        return Result.success(config.copy(enabled = nextEnabled, profiles = updatedProfiles))
    }

    fun markProfileValidated(
        config: ElevenLabsAccountConfig,
        profileId: String,
        modelId: String,
        validatedAtMs: Long = System.currentTimeMillis()
    ): Result<ElevenLabsAccountConfig> {
        if (!ElevenLabsModelWhitelist.isAllowed(modelId)) {
            return Result.failure(IllegalArgumentException("Unsupported model '$modelId'."))
        }
        val current = config.profiles.firstOrNull { it.id == profileId }
            ?: return Result.failure(IllegalArgumentException("Profile not found."))
        if (current.modelId != modelId) {
            return Result.failure(IllegalStateException("Selected model changed during validation."))
        }
        val updatedProfiles = config.profiles.map {
            if (it.id == profileId) {
                it.copy(validatedModelId = modelId, validatedAtMs = validatedAtMs)
            } else {
                it
            }
        }
        return Result.success(config.copy(profiles = updatedProfiles))
    }
}
