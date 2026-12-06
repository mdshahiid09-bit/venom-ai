package com.venomai.free.brain

import com.venomai.free.data.storage.MemoryStore
import com.venomai.free.data.tools.ToolExecutionResult

class AIBrain(
    memoryStore: MemoryStore
) {
    val contextProvider = AIContextProvider(memoryStore)
    val reasoningEngine = AIReasoningEngine()
    val responseProcessor = AIResponseProcessor()

    suspend fun processInput(request: AIRequest): AIResponse {
        val intent = reasoningEngine.classifyIntent(request)
        val memories = contextProvider.getRelevantMemories(request.rawInput, intent)
        val plan = reasoningEngine.buildReasoningPlan(intent, request.rawInput)
        val hint = contextProvider.buildContextDigest(intent, memories, request.recentContext)

        return AIResponse(
            intent = intent,
            relevantMemories = memories,
            reasoningPlan = plan,
            enrichedPromptHint = hint,
            isLowConfidence = intent.isLowConfidence
        )
    }

    fun processToolResult(toolName: String, result: ToolExecutionResult): String {
        return responseProcessor.formatToolOutcomeForModel(toolName, result)
    }

    fun formatAssistantTranscript(raw: String): String {
        return responseProcessor.cleanDisplayText(raw)
    }

    fun handleFailure(rawError: String, apiKey: String): String {
        return responseProcessor.formatIntelligentError(rawError, apiKey)
    }

    companion object {
        const val BRAIN_INTENT_DIRECTIVES =
            "AI Brain Intent & Reasoning Policy: " +
            "Before answering or calling a tool, identify the user's true intent " +
            "(GENERAL_QUESTION, FOLLOW_UP_QUESTION, PERSONAL_QUERY, TECHNICAL_QUERY, REASONING_TASK, MULTI_STEP_TASK, MEMORY_RECALL, MEMORY_SAVE, TOOL_REQUEST, CONVERSATION). " +
            "If the user's request is ambiguous or your confidence is low, NEVER execute a risky tool blindly — ask one brief clarifying question first. " +
            "For multi-step or reasoning tasks, think logically step-by-step and give a clear, natural spoken answer."
    }
}
