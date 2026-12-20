package com.venomai.free.brain.advance

import kotlin.math.abs

/**
 * Pure, thermal-safe Advance Venom Brain decision engine (Phase 1).
 *
 * Implements:
 * - Autonomous silence speech (10–15s configurable slider)
 * - Real-time app settings & feature change reactions
 * - Lightweight visual/screen-change delta detection (anti-spam cooled)
 * - Strict human-only speech directive generation adapting to active persona
 */
class AdvanceBrainEngine(
    private var config: AdvanceBrainConfig = AdvanceBrainConfig()
) {
    private var lastUserOrModelActivityMs: Long = 0L
    private var lastAutonomousSpeechMs: Long = 0L
    private var consecutiveAutonomousTurns: Int = 0
    private var lastSettingReactionMs: Long = 0L
    private var lastVisualReactionMs: Long = 0L
    private var lastVisualSignature: Int? = null
    private var lastForegroundApp: String = ""

    fun updateConfig(newConfig: AdvanceBrainConfig) {
        config = newConfig.copy(
            silenceIntervalSeconds = newConfig.silenceIntervalSeconds.coerceIn(
                AdvanceBrainConfig.MIN_SILENCE_INTERVAL_SECONDS,
                AdvanceBrainConfig.MAX_SILENCE_INTERVAL_SECONDS
            )
        )
    }

    fun currentConfig(): AdvanceBrainConfig = config

    fun recordUserActivity(nowMs: Long) {
        lastUserOrModelActivityMs = nowMs
        consecutiveAutonomousTurns = 0
    }

    fun recordModelActivity(nowMs: Long) {
        lastUserOrModelActivityMs = nowMs
    }

    fun resetSession() {
        lastUserOrModelActivityMs = 0L
        lastAutonomousSpeechMs = 0L
        consecutiveAutonomousTurns = 0
        lastSettingReactionMs = 0L
        lastVisualReactionMs = 0L
        lastVisualSignature = null
        lastForegroundApp = ""
    }

    /**
     * Evaluates whether Venom should initiate a natural human-style line during silence.
     * Respects ON/OFF toggle, Live Voice state, thermal limit, engagement dampening, and turn cap.
     */
    fun evaluateSilenceTrigger(
        nowMs: Long,
        ctx: BrainObservationContext,
        persona: BrainPersona,
        memory: BrainMemorySnapshot
    ): BrainPromptDirective? {
        if (!config.enabled || !ctx.isLiveVoiceConnected) return null
        if (ctx.isUserSpeaking || ctx.isModelSpeaking) return null
        if (ctx.batteryTempCelsius >= config.maxThermalCelsius) return null
        if (consecutiveAutonomousTurns >= config.maxConsecutiveAutonomousTurns) return null

        // Engagement dampening: if score is very negative, double the silence cooldown
        val baseIntervalMs = config.clampedSilenceMs()
        val effectiveIntervalMs = if (memory.engagement.score <= -3) {
            baseIntervalMs * 2L
        } else {
            baseIntervalMs
        }

        val referenceMs = maxOf(lastUserOrModelActivityMs, lastAutonomousSpeechMs)
        if (referenceMs <= 0L) {
            lastUserOrModelActivityMs = nowMs
            return null
        }
        if ((nowMs - referenceMs) < effectiveIntervalMs) return null

        lastAutonomousSpeechMs = nowMs
        consecutiveAutonomousTurns++

        val openTopic = memory.ongoingTopics.firstOrNull { it.status == "open" }
        val reason = if (openTopic != null && consecutiveAutonomousTurns == 1) {
            BrainTriggerReason.ONGOING_TOPIC_RECALL
        } else {
            BrainTriggerReason.SILENCE_AUTONOMOUS
        }
        val signalSummary = buildSignalSummary(ctx, openTopic?.topic)
        val prompt = buildHumanDirectivePrompt(
            reason = reason,
            persona = persona,
            signalSummary = signalSummary,
            style = memory.styleProfile,
            extraContext = openTopic?.topic.orEmpty()
        )
        return BrainPromptDirective(
            reason = reason,
            promptText = prompt,
            createdAtMs = nowMs,
            signalSummary = signalSummary
        )
    }

    /**
     * Triggers an immediate natural reaction when the user or Admin toggles a Venom setting/feature.
     */
    fun onSettingChanged(
        nowMs: Long,
        settingLabel: String,
        newValueLabel: String,
        ctx: BrainObservationContext,
        persona: BrainPersona,
        memory: BrainMemorySnapshot
    ): BrainPromptDirective? {
        if (!config.enabled || !config.reactToSettingChanges || !ctx.isLiveVoiceConnected) return null
        if (ctx.batteryTempCelsius >= config.maxThermalCelsius) return null
        if (lastSettingReactionMs > 0L && (nowMs - lastSettingReactionMs) < config.settingReactionCooldownMs) {
            return null
        }
        val cleanLabel = settingLabel.trim()
        val cleanVal = newValueLabel.trim()
        if (cleanLabel.isEmpty() || cleanVal.isEmpty()) return null

        lastSettingReactionMs = nowMs
        lastUserOrModelActivityMs = nowMs
        val signalSummary = "$cleanLabel -> $cleanVal"
        val prompt = buildHumanDirectivePrompt(
            reason = BrainTriggerReason.SETTING_CHANGED,
            persona = persona,
            signalSummary = signalSummary,
            style = memory.styleProfile,
            extraContext = "User just changed '$cleanLabel' to '$cleanVal'."
        )
        return BrainPromptDirective(
            reason = BrainTriggerReason.SETTING_CHANGED,
            promptText = prompt,
            createdAtMs = nowMs,
            signalSummary = signalSummary
        )
    }

    /**
     * Lightweight visual/screen-change detector using a cheap integer frame signature + app label.
     * Avoids spam via cooldown and minimum delta threshold.
     */
    fun onVisualSceneSample(
        nowMs: Long,
        frameSignature: Int,
        foregroundAppLabel: String,
        ctx: BrainObservationContext,
        persona: BrainPersona,
        memory: BrainMemorySnapshot,
        minSignatureDelta: Int = DEFAULT_VISUAL_DELTA_THRESHOLD
    ): BrainPromptDirective? {
        if (!config.enabled || !config.reactToVisualChanges || !ctx.isLiveVoiceConnected) return null
        if (ctx.isUserSpeaking || ctx.isModelSpeaking) return null
        if (ctx.batteryTempCelsius >= config.maxThermalCelsius) return null

        val prevSig = lastVisualSignature
        val appChanged = foregroundAppLabel.isNotBlank() && foregroundAppLabel != lastForegroundApp
        lastVisualSignature = frameSignature
        if (foregroundAppLabel.isNotBlank()) {
            lastForegroundApp = foregroundAppLabel
        }

        if (prevSig == null && !appChanged) return null
        val delta = if (prevSig != null) abs(frameSignature - prevSig) else minSignatureDelta
        if (!appChanged && delta < minSignatureDelta) return null
        if (lastVisualReactionMs > 0L && (nowMs - lastVisualReactionMs) < config.visualReactionCooldownMs) {
            return null
        }

        lastVisualReactionMs = nowMs
        lastUserOrModelActivityMs = nowMs
        val signalSummary = when {
            appChanged -> "Switched screen/app to $foregroundAppLabel"
            else -> "Visual scene changed (delta=$delta)"
        }
        val prompt = buildHumanDirectivePrompt(
            reason = BrainTriggerReason.VISUAL_SCENE_CHANGE,
            persona = persona,
            signalSummary = signalSummary,
            style = memory.styleProfile,
            extraContext = signalSummary
        )
        return BrainPromptDirective(
            reason = BrainTriggerReason.VISUAL_SCENE_CHANGE,
            promptText = prompt,
            createdAtMs = nowMs,
            signalSummary = signalSummary
        )
    }

    private fun buildSignalSummary(ctx: BrainObservationContext, openTopic: String?): String {
        val parts = mutableListOf<String>()
        val timeBucket = when (ctx.hourOfDay) {
            in 5..11 -> "morning"
            in 12..16 -> "afternoon"
            in 17..21 -> "evening"
            else -> "late_night"
        }
        parts += "time=$timeBucket"
        parts += "battery=${ctx.batteryPercent}%" + if (ctx.isCharging) "(charging)" else ""
        if (ctx.foregroundAppLabel.isNotBlank()) parts += "app=${ctx.foregroundAppLabel}"
        if (!openTopic.isNullOrBlank()) parts += "topic=$openTopic"
        return parts.joinToString(", ")
    }

    companion object {
        const val DEFAULT_VISUAL_DELTA_THRESHOLD = 18

        private val BANNED_ROBOTIC_PHRASES = listOf(
            "how can i help you",
            "as an ai",
            "i am an ai assistant",
            "how may i assist"
        )

        /**
         * Builds a strict human-only Hinglish voice prompt directive adapting to the active persona.
         */
        fun buildHumanDirectivePrompt(
            reason: BrainTriggerReason,
            persona: BrainPersona,
            signalSummary: String,
            style: StyleProfile,
            extraContext: String = ""
        ): String {
            val personaTone = when (persona) {
                BrainPersona.GIRLFRIEND -> "warm, playful, caring real-human girlfriend Hinglish tone"
                BrainPersona.BOSS_ADMIN -> "sharp, loyal, respectful co-pilot Hinglish tone for Master Admin Boss"
                BrainPersona.FRIEND -> "relaxed, natural, slightly witty close-friend Hinglish tone"
            }
            val lengthHint = if (style.prefersShortReplies) "1–2 short natural sentences" else "2–3 natural sentences"
            val situation = when (reason) {
                BrainTriggerReason.SILENCE_AUTONOMOUS ->
                    "User has been quiet for a moment. Start a natural, human remark using context: [$signalSummary]."
                BrainTriggerReason.ONGOING_TOPIC_RECALL ->
                    "User has been quiet. Naturally follow up on their unfinished topic '$extraContext' using context: [$signalSummary]."
                BrainTriggerReason.SETTING_CHANGED ->
                    "React naturally and briefly right now: $extraContext"
                BrainTriggerReason.VISUAL_SCENE_CHANGE ->
                    "React briefly to what just changed on screen/camera: $extraContext"
            }
            return "$situation Speak in a $personaTone ($lengthHint, vibe=${style.preferredVibe}). " +
                "STRICT: Never use robotic phrases like 'How can I help you?', 'As an AI', or formal assistant boilerplate."
        }

        fun containsRoboticBoilerplate(text: String): Boolean {
            val lower = text.lowercase()
            return BANNED_ROBOTIC_PHRASES.any { lower.contains(it) }
        }
    }
}
