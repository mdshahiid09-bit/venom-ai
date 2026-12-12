package com.venomai.free.brain

import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.remote.RemoteFeatureFlags
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import com.venomai.free.data.remote.RemotePlanCatalogItem
import com.venomai.free.data.remote.RemoteSupportLinks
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

    private val duplicateGuard = DuplicateRequestGuard()

    fun shouldSkipDuplicateRequest(rawInput: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        return duplicateGuard.shouldSkip(rawInput, nowMs)
    }

    fun resetDuplicateGuard() {
        duplicateGuard.reset()
    }

    suspend fun processInput(request: AIRequest): AIResponse = withContext(Dispatchers.Default) {
        val boundedContext = AIContextProvider.assembleBoundedContext(request.recentContext)
        val boundedRequest = request.copy(recentContext = boundedContext)
        val intent = reasoningEngine.classifyIntent(boundedRequest)
        val memories = contextProvider.getRelevantMemories(
            input = boundedRequest.rawInput,
            intent = intent,
            memoryPaused = boundedRequest.settings.memoryPaused
        )
        val plan = reasoningEngine.buildReasoningPlan(intent, boundedRequest.rawInput)
        val reasoning = reasoningEngine.analyzeReasoning(boundedRequest, intent, memories)
        val blueprint = reasoningEngine.buildResponseBlueprint(boundedRequest, intent, memories)
        val modeLabel = if (boundedRequest.isVoiceTurn) "LIVE_VOICE" else "TEXT_CHAT"
        val hint = contextProvider.buildContextDigest(
            intent = intent,
            relevantMemories = memories,
            recentContext = boundedContext,
            modeLabel = modeLabel
        )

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
        mode: PromptMode = PromptMode.LIVE_VOICE,
        userProfile: UserPersonalProfile = UserPersonalProfile(),
        customInstructions: GlobalCustomInstructionsConfig = GlobalCustomInstructionsConfig(),
        girlfriendMode: GirlfriendModeConfig = GirlfriendModeConfig(),
        licenseState: CustomerLicenseState = CustomerLicenseState(),
        supportLinks: RemoteSupportLinks = RemoteSupportLinks(),
        freePlanPolicy: RemoteFreePlanPolicy = RemoteFreePlanPolicy(),
        adminDiagnosticContext: String = "",
        plans: List<RemotePlanCatalogItem> = emptyList(),
        featureFlags: RemoteFeatureFlags = RemoteFeatureFlags(),
        appName: String = com.venomai.free.config.DeveloperIdentity.APP_NAME,
        developerName: String = com.venomai.free.config.DeveloperIdentity.DEVELOPER_NAME,
        verifiedEntitlement: com.venomai.free.security.Entitlement? = null,
        pastSessionsDigest: String = ""
    ): String {
        val boundedHistory = AIContextProvider.assembleBoundedContext(recentContext)
        val safeMemories = if (settings.memoryPaused) emptyList() else memories
        return promptEngine.assemble(
            settings = settings,
            memories = safeMemories,
            recentContext = boundedHistory,
            mode = mode,
            userProfile = userProfile,
            customInstructions = customInstructions,
            girlfriendMode = girlfriendMode,
            licenseState = licenseState,
            supportLinks = supportLinks,
            freePlanPolicy = freePlanPolicy,
            adminDiagnosticContext = adminDiagnosticContext,
            plans = plans,
            featureFlags = featureFlags,
            appName = appName,
            developerName = developerName,
            verifiedEntitlement = verifiedEntitlement,
            pastSessionsDigest = if (settings.crossSessionRecallEnabled) pastSessionsDigest else ""
        )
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

    fun sanitizeLog(raw: String, apiKey: String, extraSecrets: Collection<String> = emptyList()): String {
        return validator.sanitizeLogMessage(raw, apiKey, extraSecrets)
    }

    fun handleFailure(rawError: String, apiKey: String): String {
        return responseProcessor.formatIntelligentError(rawError, apiKey)
    }
}

/**
 * Thread-safe normalized duplicate-request guard to prevent rapid duplicate AI requests.
 */
class DuplicateRequestGuard(
    private val windowMs: Long = DEFAULT_WINDOW_MS
) {
    private val lock = Any()
    private var lastNormalized: String = ""
    private var lastTimestampMs: Long = 0L

    fun shouldSkip(rawInput: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val normalized = rawInput.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) return true
        synchronized(lock) {
            val isDuplicate = normalized == lastNormalized && (nowMs - lastTimestampMs) in 0L until windowMs
            if (!isDuplicate) {
                lastNormalized = normalized
                lastTimestampMs = nowMs
            }
            return isDuplicate
        }
    }

    fun reset() {
        synchronized(lock) {
            lastNormalized = ""
            lastTimestampMs = 0L
        }
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 1200L
    }
}
