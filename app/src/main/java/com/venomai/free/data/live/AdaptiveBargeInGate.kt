package com.venomai.free.data.live

import kotlin.math.log10
import kotlin.math.max

/**
 * Ambient room classification maintained by [AdaptiveBargeInGate].
 */
enum class AmbientEnvironment(val label: String) {
    QUIET_ROOM("Quiet Room"),
    NOISY_CROWD("Noisy / Crowd Shield Active")
}

/**
 * User-selectable Dual-Gate Smart Barge-In mode (DUAL_GATE_SMART is default).
 */
enum class BargeInGateMode(val id: String, val label: String, val description: String) {
    DUAL_GATE_SMART(
        id = "dual_gate_smart",
        label = "Dual-Gate Smart",
        description = "Auto-fast in quiet rooms; tightens SNR & requires Owner Voiceprint in loud/crowded places."
    ),
    QUIET_OVERRIDE(
        id = "quiet_override",
        label = "Quiet Room Override",
        description = "Forces responsive quiet-room thresholds with 30% onset ducking."
    ),
    CROWD_SHIELD_OVERRIDE(
        id = "crowd_shield_override",
        label = "Crowd Shield Override",
        description = "Always requires elevated SNR, sustained speech, and Owner Voiceprint (when enrolled)."
    ),
    NOISY_MODE(
        id = "noisy_mode",
        label = "Noisy Mode (Stop / Tap Only)",
        description = "Disables auto voice interruption; only saying 'Stop', 'Ruko', 'Bas' or tapping stops playback."
    );

    companion object {
        fun fromId(raw: String?): BargeInGateMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: DUAL_GATE_SMART
    }
}

enum class BargeInGateAction {
    CONTINUE_LISTENING,
    DUCK_ONSET,
    VERIFY_OWNER_REQUIRED,
    TRIGGER_INTERRUPT,
    BLOCK_NOISE,
    BLOCK_NON_OWNER
}

data class BargeInGateEvaluation(
    val action: BargeInGateAction,
    val environment: AmbientEnvironment,
    val snrDb: Float,
    val ambientNoiseFloor: Float,
    val ambientNoiseDbFs: Float,
    val targetPlaybackVolume: Float,
    val ownerGateRequired: Boolean,
    val reason: String
)

data class BargeInGateSnapshot(
    val mode: BargeInGateMode = BargeInGateMode.DUAL_GATE_SMART,
    val environment: AmbientEnvironment = AmbientEnvironment.QUIET_ROOM,
    val ambientNoiseFloor: Float = 0.008f,
    val ambientNoiseDbFs: Float = -42f,
    val lastSnrDb: Float = 0f,
    val ownerGateRequired: Boolean = false,
    val ownerGateLastPassed: Boolean = true
)

/**
 * Pure-JVM Dual-Gate Smart Barge-In controller (zero Android imports).
 *
 * - Continuously tracks a rolling ambient noise floor (p60 RMS percentile) from non-speech frames.
 * - Auto-switches between Quiet Room mode (fast, smooth 30% onset ducking) and Noisy/Crowd Shield
 *   mode (tighter SNR margin, sustained voiced frames, and mandatory Owner Voiceprint check when
 *   an owner profile is enrolled) with hysteresis so transient spikes never cause mode flicker.
 */
class AdaptiveBargeInGate(
    private val windowCapacity: Int = 60,
    private val enterCrowdFloor: Float = 0.028f,
    private val exitCrowdFloor: Float = 0.019f,
    private val enterCrowdStreakFrames: Int = 4,
    private val exitCrowdStreakFrames: Int = 6
) {
    private val lock = Any()
    private val ambientSamples = ArrayDeque<Float>(windowCapacity)
    private var mode: BargeInGateMode = BargeInGateMode.DUAL_GATE_SMART
    private var autoEnvironment: AmbientEnvironment = AmbientEnvironment.QUIET_ROOM
    private var enterCrowdStreak = 0
    private var exitCrowdStreak = 0
    private var onsetFrames = 0
    private var voicedFrames = 0
    private var lastAmbientFloor = 0.008f
    private var lastSnrDb = 0f
    private var lastOwnerRequired = false
    private var lastOwnerPassed = true

    fun setMode(newMode: BargeInGateMode) = synchronized(lock) {
        mode = newMode
        onsetFrames = 0
        voicedFrames = 0
    }

    fun getMode(): BargeInGateMode = synchronized(lock) { mode }

    fun reset() = synchronized(lock) {
        ambientSamples.clear()
        autoEnvironment = AmbientEnvironment.QUIET_ROOM
        enterCrowdStreak = 0
        exitCrowdStreak = 0
        onsetFrames = 0
        voicedFrames = 0
        lastAmbientFloor = 0.008f
        lastSnrDb = 0f
        lastOwnerRequired = false
        lastOwnerPassed = true
    }

    fun resetOnsetCounters() = synchronized(lock) {
        onsetFrames = 0
        voicedFrames = 0
    }

    /**
     * Feeds a non-speech / ambient frame into the rolling percentile noise floor tracker.
     */
    fun recordAmbientFrame(rms: Float) = synchronized(lock) {
        val clamped = rms.coerceIn(0.001f, 1f)
        if (ambientSamples.size >= windowCapacity) {
            ambientSamples.removeFirst()
        }
        ambientSamples.addLast(clamped)
        lastAmbientFloor = computePercentileFloorLocked()

        if (autoEnvironment == AmbientEnvironment.QUIET_ROOM) {
            if (lastAmbientFloor >= enterCrowdFloor) {
                enterCrowdStreak++
                exitCrowdStreak = 0
                if (enterCrowdStreak >= enterCrowdStreakFrames) {
                    autoEnvironment = AmbientEnvironment.NOISY_CROWD
                    enterCrowdStreak = 0
                }
            } else {
                enterCrowdStreak = 0
            }
        } else {
            if (lastAmbientFloor <= exitCrowdFloor) {
                exitCrowdStreak++
                enterCrowdStreak = 0
                if (exitCrowdStreak >= exitCrowdStreakFrames) {
                    autoEnvironment = AmbientEnvironment.QUIET_ROOM
                    exitCrowdStreak = 0
                }
            } else {
                exitCrowdStreak = 0
            }
        }
    }

    fun effectiveEnvironment(): AmbientEnvironment = synchronized(lock) {
        when (mode) {
            BargeInGateMode.QUIET_OVERRIDE -> AmbientEnvironment.QUIET_ROOM
            BargeInGateMode.CROWD_SHIELD_OVERRIDE,
            BargeInGateMode.NOISY_MODE -> AmbientEnvironment.NOISY_CROWD
            BargeInGateMode.DUAL_GATE_SMART -> autoEnvironment
        }
    }

    fun evaluatePlaybackFrame(
        rms: Float,
        isSpeechCandidate: Boolean,
        isVoicedSpeech: Boolean,
        isTransientImpulse: Boolean,
        speechConfidence: Float,
        sensitivityLevel: Int, // 0 = LOW/STRICT, 1 = BALANCED, 2 = HIGH/INSTANT
        aecActive: Boolean,
        ownerEnrolled: Boolean,
        strictOwnerLockEnabled: Boolean,
        ownerMatched: Boolean? = null
    ): BargeInGateEvaluation = synchronized(lock) {
        val env = when (mode) {
            BargeInGateMode.QUIET_OVERRIDE -> AmbientEnvironment.QUIET_ROOM
            BargeInGateMode.CROWD_SHIELD_OVERRIDE,
            BargeInGateMode.NOISY_MODE -> AmbientEnvironment.NOISY_CROWD
            BargeInGateMode.DUAL_GATE_SMART -> autoEnvironment
        }
        val floor = max(0.002f, lastAmbientFloor)
        val snrDb = computeSnrDb(rms, floor)
        val ambientDbFs = rmsToDbFs(floor)
        lastSnrDb = snrDb

        val isCrowd = env == AmbientEnvironment.NOISY_CROWD
        // Never secretly force Owner Voiceprint lock when the user turned Owner-Only Voice Lock OFF.
        val ownerRequired = strictOwnerLockEnabled
        lastOwnerRequired = ownerRequired

        if (mode == BargeInGateMode.NOISY_MODE) {
            onsetFrames = 0
            voicedFrames = 0
            return BargeInGateEvaluation(
                action = BargeInGateAction.BLOCK_NOISE,
                environment = AmbientEnvironment.NOISY_CROWD,
                snrDb = snrDb,
                ambientNoiseFloor = floor,
                ambientNoiseDbFs = ambientDbFs,
                targetPlaybackVolume = 1.0f,
                ownerGateRequired = false,
                reason = "Noisy Mode active — say 'Stop' / 'Ruko' / 'Bas' or tap to stop"
            )
        }

        val policy = SmartInterruptionPolicy.thresholdsFor(
            sensitivityLevel = sensitivityLevel,
            isCrowd = isCrowd,
            aecActive = aecActive
        )
        val requiredSnrDb = if (isCrowd) policy.baseSnrDb + 5.0f else policy.baseSnrDb
        val requiredFrames = policy.requiredFrames
        val requiredVoiced = policy.requiredVoicedFrames

        val minRms = if (isCrowd) {
            max(0.065f, floor * 2.6f)
        } else {
            if (aecActive) max(0.038f, floor * 2.0f) else max(0.055f, floor * 2.3f)
        }

        val qualifies = isSpeechCandidate &&
            !isTransientImpulse &&
            rms >= minRms &&
            snrDb >= requiredSnrDb &&
            speechConfidence >= policy.minConfidence

        if (!qualifies) {
            onsetFrames = 0
            voicedFrames = 0
            val reason = when {
                isTransientImpulse -> "Impulse / cough / click ignored"
                isCrowd && snrDb < requiredSnrDb -> "Crowd Shield blocked low-SNR noise (${snrDb.toInt()} dB < ${requiredSnrDb.toInt()} dB)"
                else -> "Below barge-in threshold"
            }
            return BargeInGateEvaluation(
                action = if (isCrowd && isSpeechCandidate) BargeInGateAction.BLOCK_NOISE else BargeInGateAction.CONTINUE_LISTENING,
                environment = env,
                snrDb = snrDb,
                ambientNoiseFloor = floor,
                ambientNoiseDbFs = ambientDbFs,
                targetPlaybackVolume = 1.0f,
                ownerGateRequired = ownerRequired,
                reason = reason
            )
        }

        onsetFrames++
        if (isVoicedSpeech || speechConfidence >= 0.52f) {
            voicedFrames++
        }

        if (onsetFrames < requiredFrames || voicedFrames < requiredVoiced) {
            return BargeInGateEvaluation(
                action = BargeInGateAction.DUCK_ONSET,
                environment = env,
                snrDb = snrDb,
                ambientNoiseFloor = floor,
                ambientNoiseDbFs = ambientDbFs,
                targetPlaybackVolume = 0.30f,
                ownerGateRequired = ownerRequired,
                reason = "Onset ducking (${onsetFrames}/$requiredFrames frames, ${snrDb.toInt()} dB SNR)"
            )
        }

        if (ownerRequired) {
            return when (ownerMatched) {
                null -> BargeInGateEvaluation(
                    action = BargeInGateAction.VERIFY_OWNER_REQUIRED,
                    environment = env,
                    snrDb = snrDb,
                    ambientNoiseFloor = floor,
                    ambientNoiseDbFs = ambientDbFs,
                    targetPlaybackVolume = 0.30f,
                    ownerGateRequired = true,
                    reason = if (isCrowd) "Crowd Shield verifying Owner Voiceprint" else "Owner Lock verifying voiceprint"
                )
                true -> {
                    lastOwnerPassed = true
                    onsetFrames = 0
                    voicedFrames = 0
                    BargeInGateEvaluation(
                        action = BargeInGateAction.TRIGGER_INTERRUPT,
                        environment = env,
                        snrDb = snrDb,
                        ambientNoiseFloor = floor,
                        ambientNoiseDbFs = ambientDbFs,
                        targetPlaybackVolume = 0.0f,
                        ownerGateRequired = true,
                        reason = if (isCrowd) "Owner verified inside loud crowd (${snrDb.toInt()} dB SNR)" else "Owner verified barge-in"
                    )
                }
                false -> {
                    lastOwnerPassed = false
                    onsetFrames = 0
                    voicedFrames = 0
                    BargeInGateEvaluation(
                        action = BargeInGateAction.BLOCK_NON_OWNER,
                        environment = env,
                        snrDb = snrDb,
                        ambientNoiseFloor = floor,
                        ambientNoiseDbFs = ambientDbFs,
                        targetPlaybackVolume = 1.0f,
                        ownerGateRequired = true,
                        reason = if (isCrowd) "Crowd Shield blocked non-owner voice" else "Owner Lock blocked non-owner voice"
                    )
                }
            }
        }

        onsetFrames = 0
        voicedFrames = 0
        return BargeInGateEvaluation(
            action = BargeInGateAction.TRIGGER_INTERRUPT,
            environment = env,
            snrDb = snrDb,
            ambientNoiseFloor = floor,
            ambientNoiseDbFs = ambientDbFs,
            targetPlaybackVolume = 0.0f,
            ownerGateRequired = false,
            reason = "Quiet Room fast barge-in (${snrDb.toInt()} dB SNR)"
        )
    }

    fun snapshot(): BargeInGateSnapshot = synchronized(lock) {
        val env = when (mode) {
            BargeInGateMode.QUIET_OVERRIDE -> AmbientEnvironment.QUIET_ROOM
            BargeInGateMode.CROWD_SHIELD_OVERRIDE,
            BargeInGateMode.NOISY_MODE -> AmbientEnvironment.NOISY_CROWD
            BargeInGateMode.DUAL_GATE_SMART -> autoEnvironment
        }
        BargeInGateSnapshot(
            mode = mode,
            environment = env,
            ambientNoiseFloor = lastAmbientFloor,
            ambientNoiseDbFs = rmsToDbFs(lastAmbientFloor),
            lastSnrDb = lastSnrDb,
            ownerGateRequired = lastOwnerRequired,
            ownerGateLastPassed = lastOwnerPassed
        )
    }

    private fun computePercentileFloorLocked(): Float {
        if (ambientSamples.isEmpty()) return 0.008f
        val sorted = ambientSamples.sorted()
        val idx = ((sorted.size - 1) * 0.60f).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx].coerceIn(0.002f, 0.50f)
    }

    companion object {
        fun computeSnrDb(signalRms: Float, noiseFloorRms: Float): Float {
            val safeSignal = max(0.0001f, signalRms)
            val safeFloor = max(0.0001f, noiseFloorRms)
            return (20.0 * log10((safeSignal / safeFloor).toDouble())).toFloat()
        }

        fun rmsToDbFs(rms: Float): Float {
            val safe = max(0.0001f, rms.coerceAtMost(1f))
            return (20.0 * log10(safe.toDouble())).toFloat()
        }
    }
}
