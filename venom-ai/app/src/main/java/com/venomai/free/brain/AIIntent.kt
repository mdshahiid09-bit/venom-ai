package com.venomai.free.brain

enum class IntentType {
    GENERAL_QUESTION,
    FOLLOW_UP_QUESTION,
    PERSONAL_QUERY,
    TECHNICAL_QUERY,
    REASONING_TASK,
    MULTI_STEP_TASK,
    MEMORY_RECALL,
    MEMORY_SAVE,
    TOOL_REQUEST,
    CONVERSATION,
    UNKNOWN
}

enum class ProcessingStrategy {
    DIRECT_LIVE_ANSWER,
    CONTEXT_FOLLOW_UP,
    MEMORY_AUGMENTED,
    STEP_BY_STEP_REASONING,
    MULTI_STEP_ORCHESTRATION,
    TOOL_EXECUTION,
    CLARIFY_BEFORE_ACTING
}

data class AIIntent(
    val type: IntentType,
    val confidence: Float,
    val entities: Map<String, String> = emptyMap(),
    val requiredContext: List<String> = emptyList(),
    val strategy: ProcessingStrategy = ProcessingStrategy.DIRECT_LIVE_ANSWER,
    val suggestedTool: String? = null,
    val needsClarification: Boolean = false
) {
    val isLowConfidence: Boolean
        get() = confidence < CONFIDENCE_THRESHOLD || needsClarification

    companion object {
        const val CONFIDENCE_THRESHOLD = 0.55f
    }
}
