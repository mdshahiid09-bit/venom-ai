package com.venomai.free.brain

import com.venomai.free.data.model.MemoryEntry

data class AIResponse(
    val intent: AIIntent,
    val relevantMemories: List<MemoryEntry>,
    val reasoningPlan: List<String>,
    val enrichedPromptHint: String,
    val isLowConfidence: Boolean,
    val userFriendlyError: String? = null
)
