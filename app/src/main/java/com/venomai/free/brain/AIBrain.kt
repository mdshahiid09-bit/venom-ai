package com.venomai.free.brain

import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.storage.MemoryStore
import com.venomai.free.data.tools.DeviceToolsExecutor
import com.venomai.free.data.tools.ToolExecutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AIBrain(
    memoryStore: MemoryStore,
    toolsExecutor: DeviceToolsExecutor
) {
    val contextProvider = AIContextProvider(memoryStore)
    val reasoningEngine = AIReasoningEngine()
    val responseProcessor = AIResponseProcessor()
    val validator = AIResponseValidator()
    val promptEngine = SystemPromptEngine()
    val toolOrchestrator = AIToolOrchestrator(toolsExecutor, validator, responseProcessor)

    suspend fun processInput(request: AIRequest): AIResponse = withContext(Dispatchers.Default) {
        val intent = reasoningEngine.classifyIntent(request)
        val memories = contextProvider.getRelevantMemories(request.rawInput, intent)
        val plan = reasoningEngine.buildReasoningPlan(intent, request.rawInput)
        val reasoning = reasoningEngine.analyzeReasoning(request, intent, memories)
        val blueprint = reasoningEngine.buildResponseBlueprint(request, intent, memories)
        val hint = contextProvider.buildContextDigest(intent, memories, request.recentContext)

        AIResponse(
            intent = intent,
            relevantMemories = memories,
            reasoningPlan = plan,
            reasoningAnalysis = reasoning,
            blueprint = blueprint,
            enrichedPromptHint = hint,
            isLowConfidence = intent.isLowConfidence
        )
    }

    fun assembleSystemPrompt(
        settings: VenomSettings,
        memories: List<MemoryEntry>,
        recentContext: List<String>,
        mode: PromptMode = PromptMode.LIVE_VOICE
    ): String {
        return promptEngine.assemble(settings, memories, recentContext, mode)
    }

    fun processToolResult(toolName: String, result: ToolExecutionResult): String {
        val validated = validator.validateToolOutcome(toolName, result)
        return responseProcessor.formatToolOutcomeForModel(toolName, validated)
    }

    fun formatAndValidateAssistantText(raw: String): String? {
        val cleaned = responseProcessor.cleanDisplayText(raw)
        val check = validator.validateAssistantText(cleaned)
        return if (check.isValid) check.value else null
    }

    fun sanitizeLog(raw: String, apiKey: String): String {
        return validator.sanitizeLogMessage(raw, apiKey)
    }

    fun handleFailure(rawError: String, apiKey: String): String {
        return responseProcessor.formatIntelligentError(rawError, apiKey)
    }
}
