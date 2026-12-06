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
        val reasoning = reasoningEngine.analyzeReasoning(request, intent, memories)
        val blueprint = reasoningEngine.buildResponseBlueprint(request, intent, memories)
        val hint = contextProvider.buildContextDigest(intent, memories, request.recentContext)

        return AIResponse(
            intent = intent,
            relevantMemories = memories,
            reasoningPlan = plan,
            reasoningAnalysis = reasoning,
            blueprint = blueprint,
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
            "AI Brain Intent, Reasoning & Response Engine Policy: " +
            "1) Intent Understanding: identify true intent (GENERAL_QUESTION, FOLLOW_UP_QUESTION, PERSONAL_QUERY, TECHNICAL_QUERY, REASONING_TASK, MULTI_STEP_TASK, MEMORY_RECALL, MEMORY_SAVE, TOOL_REQUEST, CONVERSATION). If confidence is low or request is ambiguous, ask one brief clarifying question instead of blindly acting. " +
            "2) Advanced Reasoning: for complex problems, internally divide into subtasks, evaluate options, catch contradictions or logical mistakes, and pick the best-supported answer. NEVER expose hidden chain-of-thought or internal reasoning scratchpads to the user — present only a clear conclusion, brief key reasoning when useful, and actionable steps. NEVER invent facts without evidence; state uncertainty honestly. " +
            "3) Intelligent Response Generation: before replying, match the user's desired length (short for quick lookups, structured detail for complex questions), respect follow-up context and relevant memories, default to natural Hinglish unless the user speaks English (then reply in English), avoid robotic phrasing, repeated phrases, or unnecessary greetings."
    }
}
