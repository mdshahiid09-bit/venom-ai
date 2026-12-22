package com.venomai.free.data.live

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.log10
import kotlin.math.max

/**
 * Pure-JVM enrollment state machine, acoustic coaching, WAV builder, and Gemini JSON verifier
 * for Owner Voice ID enrollment. Zero Android imports.
 */
enum class EnrollmentStepState {
    IDLE,
    NOISE_CHECK,
    RECORDING,
    REVIEW_SAMPLE,
    VERIFYING,
    CONFIRMED,
    REJECTED
}

enum class RoomNoiseLevel(val label: String) {
    QUIET("Quiet — Ready"),
    MODERATE("Moderate Noise"),
    TOO_LOUD("Too Loud — Move to a quieter spot")
}

data class RoomNoiseAssessment(
    val rms: Float,
    val dbFs: Float,
    val level: RoomNoiseLevel,
    val qualityProgress: Float,
    val coachingText: String
)

data class GeminiVoiceCheckResult(
    val available: Boolean,
    val spokenTranscript: String,
    val matchesPrompt: Boolean,
    val backgroundNoiseLevel: String,
    val singleSpeakerOnly: Boolean,
    val qualityReason: String,
    val usedModel: String = ""
) {
    companion object {
        fun unavailable(reason: String = "Gemini word check unavailable"): GeminiVoiceCheckResult =
            GeminiVoiceCheckResult(
                available = false,
                spokenTranscript = "",
                matchesPrompt = false,
                backgroundNoiseLevel = "UNKNOWN",
                singleSpeakerOnly = true,
                qualityReason = reason
            )
    }
}

/**
 * Enforces an explicit user-review enrollment flow:
 * IDLE -> NOISE_CHECK -> RECORDING -> REVIEW_SAMPLE -> VERIFYING -> CONFIRMED / REJECTED
 * Recordings can NEVER skip REVIEW_SAMPLE to be silently auto-accepted.
 */
class EnrollmentStateMachine(
    initialState: EnrollmentStepState = EnrollmentStepState.IDLE
) {
    var state: EnrollmentStepState = initialState
        private set

    fun startNoiseCheck(): Boolean {
        if (state !in setOf(EnrollmentStepState.IDLE, EnrollmentStepState.REJECTED, EnrollmentStepState.CONFIRMED)) {
            return false
        }
        state = EnrollmentStepState.NOISE_CHECK
        return true
    }

    fun finishNoiseCheck(): Boolean {
        if (state != EnrollmentStepState.NOISE_CHECK) return false
        state = EnrollmentStepState.IDLE
        return true
    }

    fun startRecording(): Boolean {
        if (state !in setOf(
                EnrollmentStepState.IDLE,
                EnrollmentStepState.REVIEW_SAMPLE,
                EnrollmentStepState.REJECTED,
                EnrollmentStepState.CONFIRMED
            )
        ) {
            return false
        }
        state = EnrollmentStepState.RECORDING
        return true
    }

    fun stopRecordingForReview(): Boolean {
        if (state != EnrollmentStepState.RECORDING) return false
        state = EnrollmentStepState.REVIEW_SAMPLE
        return true
    }

    fun beginVerification(): Boolean {
        // Cannot verify or commit unless user explicitly reviewed the recorded clip first.
        if (state != EnrollmentStepState.REVIEW_SAMPLE) return false
        state = EnrollmentStepState.VERIFYING
        return true
    }

    fun markConfirmed(): Boolean {
        if (state != EnrollmentStepState.VERIFYING) return false
        state = EnrollmentStepState.CONFIRMED
        return true
    }

    fun markRejected(): Boolean {
        if (state !in setOf(EnrollmentStepState.VERIFYING, EnrollmentStepState.RECORDING)) return false
        state = EnrollmentStepState.REJECTED
        return true
    }

    fun discardAndReRecord(): Boolean {
        if (state !in setOf(EnrollmentStepState.REVIEW_SAMPLE, EnrollmentStepState.REJECTED, EnrollmentStepState.CONFIRMED)) {
            return false
        }
        state = EnrollmentStepState.IDLE
        return true
    }

    fun reset(): Unit {
        state = EnrollmentStepState.IDLE
    }

    fun canConfirmSample(): Boolean = state == EnrollmentStepState.REVIEW_SAMPLE
    fun canPlaySample(): Boolean = state == EnrollmentStepState.REVIEW_SAMPLE || state == EnrollmentStepState.REJECTED
    fun canStartRecording(): Boolean = state in setOf(
        EnrollmentStepState.IDLE,
        EnrollmentStepState.REVIEW_SAMPLE,
        EnrollmentStepState.REJECTED,
        EnrollmentStepState.CONFIRMED
    )
}

object OwnerVoiceEnrollmentLogic {
    private val json = Json { ignoreUnknownKeys = true }

    const val PLACEMENT_COACHING_TEXT =
        "Hold phone 15–25 cm (6–10 inches) from your mouth, speak at normal volume, and avoid fan or wind directly on the microphone."

    fun rmsToDbFs(rms: Float): Float {
        val safe = max(0.0001f, rms.coerceAtMost(1f))
        return (20.0 * log10(safe.toDouble())).toFloat()
    }

    fun assessRoomNoise(rms: Float): RoomNoiseAssessment {
        val clampedRms = rms.coerceIn(0.0001f, 1f)
        val dbFs = rmsToDbFs(clampedRms)
        val level = when {
            dbFs <= -38f -> RoomNoiseLevel.QUIET
            dbFs <= -28f -> RoomNoiseLevel.MODERATE
            else -> RoomNoiseLevel.TOO_LOUD
        }
        // Normalize -60 dBFS (silent = 0.05) to -15 dBFS (very loud = 1.0)
        val progress = ((dbFs + 60f) / 45f).coerceIn(0.05f, 1f)
        val coaching = when (level) {
            RoomNoiseLevel.QUIET -> "Environment looks quiet (${dbFs.toInt()} dBFS). You are ready to record clearly."
            RoomNoiseLevel.MODERATE -> "Moderate room noise (${dbFs.toInt()} dBFS). Speak close at 15–25 cm for best accuracy."
            RoomNoiseLevel.TOO_LOUD -> "Loud environment (${dbFs.toInt()} dBFS). Move away from fans, TV, or traffic before enrolling."
        }
        return RoomNoiseAssessment(
            rms = clampedRms,
            dbFs = dbFs,
            level = level,
            qualityProgress = progress,
            coachingText = coaching
        )
    }

    /**
     * Wraps raw 16kHz mono 16-bit PCM bytes into a valid standard RIFF/WAVE payload for Gemini audio verification.
     */
    fun buildWavBytesFromPcm16(pcm16Le: ByteArray, sampleRateHz: Int = 16000): ByteArray {
        val alignedLen = pcm16Le.size and 1.inv()
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRateHz * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val dataSize = alignedLen
        val totalSize = 36 + dataSize

        val out = ByteArray(44 + dataSize)
        fun writeAscii(offset: Int, value: String) {
            for (i in value.indices) out[offset + i] = value[i].code.toByte()
        }
        fun writeIntLe(offset: Int, value: Int) {
            out[offset] = (value and 0xFF).toByte()
            out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
            out[offset + 2] = ((value ushr 16) and 0xFF).toByte()
            out[offset + 3] = ((value ushr 24) and 0xFF).toByte()
        }
        fun writeShortLe(offset: Int, value: Int) {
            out[offset] = (value and 0xFF).toByte()
            out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        }

        writeAscii(0, "RIFF")
        writeIntLe(4, totalSize)
        writeAscii(8, "WAVE")
        writeAscii(12, "fmt ")
        writeIntLe(16, 16) // PCM chunk size
        writeShortLe(20, 1) // PCM format = 1
        writeShortLe(22, channels)
        writeIntLe(24, sampleRateHz)
        writeIntLe(28, byteRate)
        writeShortLe(32, blockAlign)
        writeShortLe(34, bitsPerSample)
        writeAscii(36, "data")
        writeIntLe(40, dataSize)
        System.arraycopy(pcm16Le, 0, out, 44, dataSize)
        return out
    }

    /**
     * Parses Gemini's JSON response for audio quality and spoken-word verification.
     * Strips optional markdown code fences and returns null safely on malformed JSON.
     */
    fun parseGeminiVoiceCheckJson(rawText: String, usedModel: String = ""): GeminiVoiceCheckResult? {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val startIdx = cleaned.indexOf('{')
        val endIdx = cleaned.lastIndexOf('}')
        if (startIdx < 0 || endIdx <= startIdx) return null
        val jsonSlice = cleaned.substring(startIdx, endIdx + 1)

        return runCatching {
            val obj = json.parseToJsonElement(jsonSlice).jsonObject
            val transcript = obj["spokenTranscript"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val matchesPrompt = obj["matchesPrompt"]?.jsonPrimitive?.booleanOrNull ?: return null
            val noiseLevel = obj["backgroundNoiseLevel"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase() ?: "UNKNOWN"
            val singleSpeaker = obj["singleSpeakerOnly"]?.jsonPrimitive?.booleanOrNull ?: true
            val reason = obj["qualityReason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            GeminiVoiceCheckResult(
                available = true,
                spokenTranscript = transcript,
                matchesPrompt = matchesPrompt,
                backgroundNoiseLevel = noiseLevel,
                singleSpeakerOnly = singleSpeaker,
                qualityReason = reason,
                usedModel = usedModel
            )
        }.getOrNull()
    }

    /**
     * Combines on-device DSP quality verification with optional Gemini audio verification.
     * Always reports an honest fallback when Gemini is offline or unavailable (never fakes 100%).
     */
    fun evaluateCombinedSampleDecision(
        dspPassed: Boolean,
        dspRejectionReason: String?,
        gemini: GeminiVoiceCheckResult?
    ): Pair<Boolean, String> {
        if (!dspPassed) {
            return false to (dspRejectionReason ?: "Voice quality check failed. Please re-record clearly.")
        }
        if (gemini == null || !gemini.available) {
            return true to "Offline DSP check passed — Gemini word check unavailable"
        }
        if (!gemini.singleSpeakerOnly) {
            return false to "Multiple overlapping voices detected. Please record alone in a quiet spot."
        }
        if (gemini.backgroundNoiseLevel.equals("HIGH", ignoreCase = true)) {
            return false to "High background noise detected. Move to a quieter spot and re-record."
        }
        if (!gemini.matchesPrompt) {
            return false to gemini.qualityReason.ifBlank {
                "Spoken words did not match the prompt clearly. Please re-record."
            }
        }
        val modelTag = gemini.usedModel.ifBlank { "Gemini" }
        return true to "Verified by DSP + $modelTag"
    }
}
