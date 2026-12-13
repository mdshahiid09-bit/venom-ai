package com.venomai.free.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class VoiceStrictnessLevel(
    val id: String,
    val label: String,
    val threshold: Float,
    val description: String
) {
    BALANCED(
        id = "balanced",
        label = "Balanced (Recommended)",
        threshold = 0.54f,
        description = "Auto-calibrated for smooth owner recognition while blocking nearby voices"
    ),
    HIGH(
        id = "high",
        label = "High",
        threshold = 0.64f,
        description = "Stronger protection against TV, media, and nearby speakers"
    ),
    ULTRA_STRICT(
        id = "ultra_strict",
        label = "Ultra Strict",
        threshold = 0.74f,
        description = "Maximum rejection for loud rooms and close speaker playback"
    );

    companion object {
        fun fromId(id: String?): VoiceStrictnessLevel {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BALANCED
        }
    }
}

@Serializable
data class OwnerVoiceProfile(
    val id: String,
    val name: String,
    val isPrimary: Boolean,
    val languageCode: String,
    val enrolledAtMs: Long,
    val qualityScorePercent: Int,
    val embedding: List<Float>,
    val originalEmbedding: List<Float> = emptyList(),
    val sentenceEmbeddings: List<List<Float>> = emptyList(),
    val embeddingVersion: Int = CURRENT_EMBEDDING_VERSION,
    val featureConfig: String = CURRENT_FEATURE_CONFIG,
    val sampleCount: Int = 10,
    val avgPitchHz: Float = 0f,
    val avgSnrDb: Float = 0f
) {
    fun needsReEnroll(): Boolean {
        return embeddingVersion != CURRENT_EMBEDDING_VERSION ||
            featureConfig != CURRENT_FEATURE_CONFIG ||
            embedding.isEmpty()
    }

    companion object {
        const val CURRENT_EMBEDDING_VERSION = 2
        const val CURRENT_FEATURE_CONFIG = "mfcc16_centered_v2"
    }
}

@Serializable
data class OwnerVoiceConfig(
    val ownerLockEnabled: Boolean = false,
    val strictness: VoiceStrictnessLevel = VoiceStrictnessLevel.BALANCED,
    val rejectCoughSneezeNoise: Boolean = true,
    val rejectFarFieldTvChatter: Boolean = true,
    val autoAdaptHighConfidence: Boolean = true,
    val temporaryPauseUntilMs: Long = 0L
) {
    fun isTemporarilyPaused(nowMs: Long = System.currentTimeMillis()): Boolean {
        return temporaryPauseUntilMs > nowMs
    }

    fun isEffectivelyLocked(
        enrolledOwnersCount: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        return ownerLockEnabled && enrolledOwnersCount > 0 && !isTemporarilyPaused(nowMs)
    }
}

data class VoiceVerificationDecision(
    val allowed: Boolean,
    val similarity: Float,
    val matchedOwnerId: String? = null,
    val matchedOwnerName: String? = null,
    val reason: String,
    val usedThreshold: Float,
    val isBluetoothCompensated: Boolean = false,
    val requiresReEnroll: Boolean = false
)

data class LiveVoiceGateTelemetry(
    val lastSimilarity: Float = 0f,
    val lastThreshold: Float = 0.54f,
    val lastMatchedOwner: String? = null,
    val lastReason: String = "Standby",
    val lastRequestId: String? = null,
    val lastDecisionAllowed: Boolean = true,
    val blockedCount: Int = 0,
    val acceptedCount: Int = 0,
    val lastEvaluatedAtMs: Long = 0L,
    val ambientNoiseFloor: Float = 0f,
    val utteranceLocked: Boolean = false
)

data class EnrollmentStepCheckResult(
    val passed: Boolean,
    val clarityScore: Int,
    val snrDb: Float,
    val voicedRatio: Float,
    val clippingRatio: Float,
    val wordMatchPercent: Int,
    val recognizedText: String,
    val rejectionReason: String? = null,
    val feedbackMessage: String = rejectionReason ?: if (passed) "Sample accepted" else "Please try again",
    val embedding: List<Float>? = null,
    val pitchHz: Float = 0f,
    val avgPitchHz: Float = pitchHz
)
