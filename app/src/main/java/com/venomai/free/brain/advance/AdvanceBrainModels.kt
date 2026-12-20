package com.venomai.free.brain.advance

import kotlinx.serialization.Serializable

/**
 * Available for ALL plans (FREE, PRO, MAX, ADMIN) with user-controlled ON/OFF toggle
 * and configurable silence interval slider (10–15 seconds, default 15s).
 */
@Serializable
data class AdvanceBrainConfig(
    val enabled: Boolean = false,
    val silenceIntervalSeconds: Int = DEFAULT_SILENCE_INTERVAL_SECONDS,
    val reactToVisualChanges: Boolean = true,
    val reactToSettingChanges: Boolean = true,
    val maxConsecutiveAutonomousTurns: Int = 3,
    val settingReactionCooldownMs: Long = 6_000L,
    val visualReactionCooldownMs: Long = 12_000L,
    val maxThermalCelsius: Float = 40.5f
) {
    fun clampedSilenceMs(): Long =
        silenceIntervalSeconds.coerceIn(MIN_SILENCE_INTERVAL_SECONDS, MAX_SILENCE_INTERVAL_SECONDS) * 1000L

    companion object {
        const val MIN_SILENCE_INTERVAL_SECONDS = 10
        const val MAX_SILENCE_INTERVAL_SECONDS = 15
        const val DEFAULT_SILENCE_INTERVAL_SECONDS = 15
    }
}

enum class BrainPersona {
    FRIEND,
    GIRLFRIEND,
    BOSS_ADMIN
}

enum class BrainTriggerReason {
    SILENCE_AUTONOMOUS,
    VISUAL_SCENE_CHANGE,
    SETTING_CHANGED,
    ONGOING_TOPIC_RECALL
}

@Serializable
data class BrainObservationContext(
    val hourOfDay: Int = 12,
    val batteryPercent: Int = 80,
    val isCharging: Boolean = false,
    val batteryTempCelsius: Float = 32f,
    val isLiveVoiceConnected: Boolean = false,
    val isUserSpeaking: Boolean = false,
    val isModelSpeaking: Boolean = false,
    val foregroundAppLabel: String = "",
    val recentSettingSummary: String = ""
)

data class BrainPromptDirective(
    val reason: BrainTriggerReason,
    val promptText: String,
    val createdAtMs: Long,
    val signalSummary: String
)

// ── 4-Layer Self-Learning Data Models ───────────────────────────────────────

@Serializable
data class HabitEntry(
    val id: String,
    val category: String,
    val summary: String,
    val confidence: Float = 0.6f,
    val lastObservedAtMs: Long = 0L
)

@Serializable
data class OngoingTopic(
    val id: String,
    val topic: String,
    val status: String = "open",
    val updatedAtMs: Long = 0L
)

@Serializable
data class EngagementStats(
    val score: Int = 0,
    val engagedCount: Int = 0,
    val ignoredCount: Int = 0,
    val lastFeedbackAtMs: Long = 0L
)

@Serializable
data class StyleProfile(
    val preferredVibe: String = "casual_hinglish",
    val humorLevel: Int = 2,
    val warmthLevel: Int = 2,
    val prefersShortReplies: Boolean = true,
    val updatedAtMs: Long = 0L
)

@Serializable
data class BrainMemorySnapshot(
    val habits: List<HabitEntry> = emptyList(),
    val ongoingTopics: List<OngoingTopic> = emptyList(),
    val engagement: EngagementStats = EngagementStats(),
    val styleProfile: StyleProfile = StyleProfile()
)
