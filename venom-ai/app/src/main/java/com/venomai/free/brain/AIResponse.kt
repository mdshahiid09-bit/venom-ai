package com.venomai.free.brain

import com.venomai.free.data.model.MemoryEntry

enum class ResponseDepth {
    SHORT,
    BALANCED,
    DETAILED
}

enum class PreferredLanguage {
    HINGLISH,
    ENGLISH
}

data class ReasoningAnalysis(
    val subtasks: List<String> = emptyList(),
    val contradictionsDetected: List<String> = emptyList(),
    val needsEvidenceCheck: Boolean = false
)

data class ResponseBlueprint(
    val depth: ResponseDepth = ResponseDepth.BALANCED,
    val preferredLanguage: PreferredLanguage = PreferredLanguage.HINGLISH,
    val isFollowUp: Boolean = false,
    val hasRelevantMemory: Boolean = false,
    val requiresTool: Boolean = false
)

data class AIResponse(
    val intent: AIIntent,
    val relevantMemories: List<MemoryEntry>,
    val reasoningPlan: List<String>,
    val reasoningAnalysis: ReasoningAnalysis = ReasoningAnalysis(),
    val blueprint: ResponseBlueprint = ResponseBlueprint(),
    val enrichedPromptHint: String,
    val isLowConfidence: Boolean,
    val userFriendlyError: String? = null
)
