package com.venomai.free.data.live

/**
 * Pure-JVM policy for ChatGPT-grade smart voice interruption (zero Android imports).
 *
 * Frame duration in LiveAudioEngine is 40 ms (16 kHz, 16-bit mono, 1280 bytes/frame):
 * - PRE_ROLL_FRAMES = 13 -> 520 ms pre-roll so user opening syllables are never clipped.
 * - Sustained speech confirmation:
 *   - LOW (Strict):    9 frames (360 ms) quiet / 10 frames (400 ms) crowd
 *   - BALANCED (Med):  7 frames (280 ms) quiet /  8 frames (320 ms) crowd
 *   - HIGH (Fast):     6 frames (240 ms) quiet /  7 frames (280 ms) crowd
 * - Stop commands ("stop", "ruko", "bas", "chup", "band karo") trigger immediately
 *   even in Noisy Mode, while anti-self-trigger blocks echoes of Venom's own speech.
 */
object SmartInterruptionPolicy {

    const val FRAME_DURATION_MS: Int = 40
    const val PRE_ROLL_FRAMES: Int = 13 // 520 ms pre-roll buffer
    const val OUTPUT_ECHO_WINDOW_MS: Long = 900L

    private val STOP_COMMAND_REGEX = Regex(
        """(?i)(?:\b(?:stop|ruko|ruk\s+ja|ruk\s+jao|bas|bas\s+kar|bas\s+karo|chup|band\s+karo|cancel)\b|(?:स्टॉप|रुको|रुक\s+जा|बस|चुप|बंद\s+करो))"""
    )

    data class SustainedThresholds(
        val requiredFrames: Int,
        val requiredVoicedFrames: Int,
        val baseSnrDb: Float,
        val minConfidence: Float
    )

    data class ServerVadTuning(
        val activityHandling: String,
        val startOfSpeechSensitivity: String,
        val endOfSpeechSensitivity: String,
        val prefixPaddingMs: Int,
        val silenceDurationMs: Int
    )

    fun thresholdsFor(
        sensitivityLevel: Int, // 0 = LOW/STRICT, 1 = MEDIUM/BALANCED, 2 = HIGH/FAST
        isCrowd: Boolean,
        aecActive: Boolean
    ): SustainedThresholds {
        val baseSnrDb = when (sensitivityLevel) {
            2 -> if (aecActive) 7.5f else 10.0f
            0 -> if (aecActive) 12.0f else 14.5f
            else -> if (aecActive) 9.5f else 12.0f
        }
        val requiredFrames = when (sensitivityLevel) {
            2 -> if (isCrowd) 6 else 5   // 200 ms quiet / 240 ms crowd
            0 -> if (isCrowd) 9 else 8   // 320 ms quiet / 360 ms crowd
            else -> if (isCrowd) 7 else 6 // 240 ms quiet / 280 ms crowd
        }
        val requiredVoiced = when (sensitivityLevel) {
            2 -> if (isCrowd) 4 else 3
            0 -> if (isCrowd) 7 else 6
            else -> if (isCrowd) 5 else 4
        }
        val minConfidence = when (sensitivityLevel) {
            2 -> if (isCrowd) 0.56f else 0.48f
            0 -> if (isCrowd) 0.68f else 0.58f
            else -> if (isCrowd) 0.62f else 0.52f
        }
        return SustainedThresholds(
            requiredFrames = requiredFrames,
            requiredVoicedFrames = requiredVoiced,
            baseSnrDb = baseSnrDb,
            minConfidence = minConfidence
        )
    }

    fun isStopCommandText(text: String?): Boolean {
        val cleaned = text?.trim().orEmpty()
        if (cleaned.isEmpty()) return false
        return STOP_COMMAND_REGEX.containsMatchIn(cleaned)
    }

    /**
     * Prevents Venom's own spoken output from triggering a stop command:
     * 1. Rejects if text is not a recognized stop command.
     * 2. Rejects if Venom itself recently spoke a stop-word within [OUTPUT_ECHO_WINDOW_MS].
     * 3. When hardware AEC is OFF and speaker output is loud, rejects low-RMS speaker bleed.
     */
    fun shouldAcceptStopCommand(
        recognizedText: String?,
        recentAssistantOutputText: String?,
        msSinceAssistantOutput: Long,
        micRms: Float,
        speakerOutputRms: Float,
        aecActive: Boolean
    ): Boolean {
        if (!isStopCommandText(recognizedText)) return false

        val isStrongDirectUserVoice = if (aecActive) micRms >= 0.14f else micRms >= maxOf(0.18f, speakerOutputRms * 0.85f)
        if (!isStrongDirectUserVoice &&
            msSinceAssistantOutput in 0L..OUTPUT_ECHO_WINDOW_MS &&
            isStopCommandText(recentAssistantOutputText)
        ) {
            return false
        }

        if (!aecActive && speakerOutputRms > 0.04f && micRms < speakerOutputRms * 0.55f) {
            return false
        }
        return micRms >= 0.025f
    }

    fun resolveServerVadConfig(
        bargeInEnabled: Boolean,
        isNoisyMode: Boolean,
        sensitivityLevel: Int,
        vadSilenceMs: Int
    ): ServerVadTuning {
        val allowAutoServerInterrupt = bargeInEnabled && !isNoisyMode
        val activityHandling = if (allowAutoServerInterrupt) {
            "START_OF_ACTIVITY_INTERRUPTS"
        } else {
            "NO_INTERRUPTION"
        }
        val prefixPaddingMs = when (sensitivityLevel) {
            0 -> 350
            2 -> 240
            else -> 300
        }
        return ServerVadTuning(
            activityHandling = activityHandling,
            startOfSpeechSensitivity = "START_SENSITIVITY_LOW",
            endOfSpeechSensitivity = "END_SENSITIVITY_HIGH",
            prefixPaddingMs = prefixPaddingMs,
            silenceDurationMs = vadSilenceMs.coerceIn(380, 720)
        )
    }
}
