package com.venomai.free.buildstudio.providers

import kotlinx.coroutines.delay

data class ProviderAttemptRecord(
    val provider: BuildProviderType,
    val modelId: String,
    val attemptNumber: Int,
    val success: Boolean,
    val latencyMs: Long,
    val httpCode: Int = 0,
    val isTemporaryFailure: Boolean = false,
    val message: String
)

data class FallbackExecutionOutcome(
    val success: Boolean,
    val finalProvider: BuildProviderType?,
    val finalModelId: String?,
    val responseText: String? = null,
    val wasFallbackUsed: Boolean = false,
    val wasCancelledByUser: Boolean = false,
    val totalRetries: Int = 0,
    val attempts: List<ProviderAttemptRecord> = emptyList(),
    val errorSummary: String? = null
)

class BuildStudioFallbackExecutor(
    private val gateway: BuildStudioProviderGateway,
    private val vault: BuildStudioProviderVault,
    private val retryDelayMs: Long = 250L
) {

    /**
     * Executes coding generation for [target] using only isolated Build Studio provider keys
     * (never Gemini Live voice API key). Supports:
     * - Per-project provider overrides & separate Website/Android pipelines
     * - Same-provider retry on temporary failures (HTTP 408/429/5xx or IO timeout)
     * - Priority-ordered automatic fallback (when enabled)
     * - Optional user confirmation before switching to a fallback provider
     */
    suspend fun executeInference(
        config: BuildStudioAiConfigStorage,
        target: BuildTargetType,
        prompt: String,
        systemPrompt: String = "You are a precise software engineering coding model.",
        projectId: String? = null,
        manualOverrideProvider: BuildProviderType? = null,
        onConfirmFallbackSwitch: (suspend (PendingFallbackSwitchPrompt) -> Boolean)? = null
    ): FallbackExecutionOutcome {
        val targetSettings = config.settingsFor(target)
        val rawCandidates = targetSettings.orderedCandidates(
            projectId = projectId,
            explicitOverride = manualOverrideProvider
        )
        val initialPrimary = rawCandidates.first()

        // Filter candidates to enabled slots (always retain initialPrimary so honest config error is reported if disabled/unconfigured)
        val candidates = rawCandidates.filterIndexed { idx, provider ->
            idx == 0 || config.slotFor(target, provider).enabled
        }

        val attempts = mutableListOf<ProviderAttemptRecord>()
        var totalRetries = 0
        var lastError = "No provider configured."

        for ((idx, provider) in candidates.withIndex()) {
            val slot = config.slotFor(target, provider)
            val apiKey = vault.loadProviderApiKey(target, provider)
            val headersRaw = vault.loadCustomHeaders(target, provider)

            if (idx > 0) {
                val configCheck = gateway.validateConfig(slot, apiKey, headersRaw, requireModel = true)
                if (!configCheck.isValid) {
                    attempts.add(
                        ProviderAttemptRecord(
                            provider = provider,
                            modelId = slot.modelId,
                            attemptNumber = 1,
                            success = false,
                            latencyMs = 0L,
                            message = "Skipped (${configCheck.errorMessage ?: "not configured"})"
                        )
                    )
                    continue
                }

                if (targetSettings.confirmBeforeFallbackSwitch && onConfirmFallbackSwitch != null) {
                    val approved = onConfirmFallbackSwitch(
                        PendingFallbackSwitchPrompt(
                            target = target,
                            fromProvider = initialPrimary,
                            toProvider = provider,
                            failureReason = lastError
                        )
                    )
                    if (!approved) {
                        return FallbackExecutionOutcome(
                            success = false,
                            finalProvider = initialPrimary,
                            finalModelId = config.slotFor(target, initialPrimary).modelId,
                            wasFallbackUsed = false,
                            wasCancelledByUser = true,
                            totalRetries = totalRetries,
                            attempts = attempts,
                            errorSummary = "Fallback switch to ${provider.displayName} cancelled by user. Last error: $lastError"
                        )
                    }
                }
            } else if (!slot.enabled) {
                lastError = "${provider.displayName} is disabled for ${target.shortLabel}."
                attempts.add(
                    ProviderAttemptRecord(
                        provider = provider,
                        modelId = slot.modelId,
                        attemptNumber = 1,
                        success = false,
                        latencyMs = 0L,
                        message = lastError
                    )
                )
                if (!targetSettings.automaticFallbackEnabled) {
                    return FallbackExecutionOutcome(
                        success = false,
                        finalProvider = provider,
                        finalModelId = slot.modelId,
                        totalRetries = totalRetries,
                        attempts = attempts,
                        errorSummary = lastError
                    )
                }
                continue
            }

            val maxAttemptsForProvider = if (targetSettings.retryBeforeFallback) {
                1 + targetSettings.maxSameProviderRetries.coerceIn(0, 2)
            } else {
                1
            }

            for (attemptNo in 1..maxAttemptsForProvider) {
                if (attemptNo > 1) {
                    totalRetries++
                    if (retryDelayMs > 0L) delay(retryDelayMs * (attemptNo - 1))
                }
                val result = gateway.runInference(
                    slot = slot,
                    apiKey = apiKey,
                    customHeadersRaw = headersRaw,
                    prompt = prompt,
                    systemPrompt = systemPrompt
                )
                val record = ProviderAttemptRecord(
                    provider = provider,
                    modelId = result.modelUsed,
                    attemptNumber = attemptNo,
                    success = result.success,
                    latencyMs = result.latencyMs,
                    httpCode = result.httpCode,
                    isTemporaryFailure = result.isTemporaryFailure,
                    message = if (result.success) {
                        "Success (${result.latencyMs}ms)"
                    } else {
                        result.errorMessage ?: "Failed"
                    }
                )
                attempts.add(record)

                if (result.success && !result.text.isNullOrBlank()) {
                    return FallbackExecutionOutcome(
                        success = true,
                        finalProvider = provider,
                        finalModelId = result.modelUsed,
                        responseText = result.text,
                        wasFallbackUsed = provider != initialPrimary,
                        totalRetries = totalRetries,
                        attempts = attempts
                    )
                }

                lastError = result.errorMessage ?: "${provider.displayName} failed."
                if (!result.isTemporaryFailure) {
                    break
                }
            }
        }

        return FallbackExecutionOutcome(
            success = false,
            finalProvider = candidates.lastOrNull(),
            finalModelId = candidates.lastOrNull()?.let { config.slotFor(target, it).modelId },
            totalRetries = totalRetries,
            attempts = attempts,
            errorSummary = lastError
        )
    }
}
