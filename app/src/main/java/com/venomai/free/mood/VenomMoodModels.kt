package com.venomai.free.mood

import kotlinx.serialization.Serializable

@Serializable
enum class MoodCategory(val label: String) {
    DEFAULT("Default"),
    POSITIVE("Positive"),
    LOW("Low"),
    TENSE("Tense"),
    ACTIVITY("Activity"),
    CUSTOM("Custom")
}

data class BuiltInMood(
    val id: String,
    val name: String,
    val emoji: String,
    val category: MoodCategory,
    val isFree: Boolean,
    val accentColorHex: Long,
    val toneInstruction: String,
    val preferredVoiceId: String? = null,
    val aliases: List<String> = emptyList()
)

@Serializable
data class CustomMood(
    val id: String,
    val name: String,
    val emoji: String = "✨",
    val stylePrompt: String,
    val accentColorHex: Long = 0xFF38BDF8L,
    val preferredVoiceId: String = "",
    val createdAtMs: Long = 0L
)

@Serializable
data class VenomMoodState(
    val featureEnabled: Boolean = true,
    val showHomeChip: Boolean = true,
    val orbSyncEnabled: Boolean = true,
    val voiceSwitchingEnabled: Boolean = true,
    val midnightResetEnabled: Boolean = true,
    val activeMoodId: String = VenomMoodCatalog.DEFAULT_MOOD_ID,
    val recentMoodIds: List<String> = emptyList(),
    val customMoods: List<CustomMood> = emptyList(),
    val lastActiveLocalDate: String = ""
)

data class ResolvedMood(
    val id: String,
    val name: String,
    val emoji: String,
    val category: MoodCategory,
    val isCustom: Boolean,
    val isFree: Boolean,
    val accentColorHex: Long,
    val toneInstruction: String,
    val preferredVoiceId: String?
)

sealed class MoodSelectionResult {
    data class Success(val updatedState: VenomMoodState, val mood: ResolvedMood) : MoodSelectionResult()
    data class LockedPaid(val mood: ResolvedMood) : MoodSelectionResult()
    data object FeatureDisabled : MoodSelectionResult()
    data class NotFound(val query: String) : MoodSelectionResult()
}

sealed class CustomMoodMutationResult {
    data class Success(val updatedState: VenomMoodState, val customMood: CustomMood) : CustomMoodMutationResult()
    data object LockedPaid : CustomMoodMutationResult()
    data object LimitReached : CustomMoodMutationResult()
    data class InvalidInput(val reason: String) : CustomMoodMutationResult()
}
