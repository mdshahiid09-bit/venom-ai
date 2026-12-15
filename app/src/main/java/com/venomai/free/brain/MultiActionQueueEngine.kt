package com.venomai.free.brain

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.atomic.AtomicBoolean

data class StepOutcome(
    val success: Boolean,
    val output: String = "",
    val errorReason: String? = null,
    val isTransientFailure: Boolean = false
)

enum class QueueLifecycleState {
    IDLE,
    AWAITING_CONFIRMATION,
    RUNNING,
    COMPLETED,
    CANCELLED
}

data class MultiActionQueueState(
    val lifecycle: QueueLifecycleState = QueueLifecycleState.IDLE,
    val planTitle: String = "",
    val currentStepIndex: Int = -1,
    val totalSteps: Int = 0,
    val stepStatuses: Map<String, StepExecutionStatus> = emptyMap(),
    val pendingSensitiveSummary: String = "",
    val lastReceipt: MultiActionExecutionReceipt? = null
)

/**
 * Foreground-safe Multi-Step Action Queue Engine:
 * - Inspects the entire plan upfront; requires ONE confirmation if any step is sensitive.
 * - Executes in smart order (DATA_LOOKUP -> SILENT_SYSTEM -> APP_UI_ACTION -> SENSITIVE_EXTERNAL).
 * - Passes verified outputs via `{{step_1.output}}` / `$step_1`.
 * - Performs 1 auto-retry on transient failure, skips only dependent steps on producer failure,
 *   and continues all remaining independent steps.
 */
class MultiActionQueueEngine(
    private val stepExecutor: suspend (step: ActionStep, resolvedArgs: JsonObject) -> StepOutcome,
    private val retryBackoffMs: Long = 350L,
    private val uiSettleDelayMs: Long = 450L,
    private val onProgressUpdate: (stepNumber: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
) {
    private val _state = MutableStateFlow(MultiActionQueueState())
    val state: StateFlow<MultiActionQueueState> = _state.asStateFlow()

    private val cancelRequested = AtomicBoolean(false)
    private var pendingPlan: MultiActionPlan? = null

    fun submitPlan(plan: MultiActionPlan): QueueLifecycleState {
        val scheduled = plan.copy(steps = MultiActionPlanner.scheduleSmartOrder(plan.steps))
        pendingPlan = scheduled
        cancelRequested.set(false)
        val initialStatuses = scheduled.steps.associate { it.stepId to StepExecutionStatus.PENDING }
        return if (scheduled.hasSensitiveSteps()) {
            val sensitiveLabels = scheduled.sensitiveSteps().joinToString(", ") { it.displayLabel }
            _state.value = MultiActionQueueState(
                lifecycle = QueueLifecycleState.AWAITING_CONFIRMATION,
                planTitle = scheduled.title,
                totalSteps = scheduled.steps.size,
                stepStatuses = initialStatuses,
                pendingSensitiveSummary = sensitiveLabels
            )
            QueueLifecycleState.AWAITING_CONFIRMATION
        } else {
            _state.value = MultiActionQueueState(
                lifecycle = QueueLifecycleState.RUNNING,
                planTitle = scheduled.title,
                totalSteps = scheduled.steps.size,
                stepStatuses = initialStatuses
            )
            QueueLifecycleState.RUNNING
        }
    }

    fun cancel() {
        cancelRequested.set(true)
        pendingPlan = null
        _state.update { it.copy(lifecycle = QueueLifecycleState.CANCELLED) }
    }

    suspend fun confirmAndExecutePending(): MultiActionExecutionReceipt {
        val plan = pendingPlan ?: return MultiActionExecutionReceipt("none", "Empty", emptyList())
        return executePlanInternal(plan)
    }

    suspend fun executeIfSafeOrAwait(plan: MultiActionPlan): MultiActionExecutionReceipt? {
        val st = submitPlan(plan)
        if (st == QueueLifecycleState.AWAITING_CONFIRMATION) return null
        val scheduled = pendingPlan ?: plan
        return executePlanInternal(scheduled)
    }

    private suspend fun executePlanInternal(plan: MultiActionPlan): MultiActionExecutionReceipt {
        val steps = plan.steps
        val outputs = mutableMapOf<String, String>()
        val statusMap = steps.associate { it.stepId to StepExecutionStatus.PENDING }.toMutableMap()
        val receipts = mutableListOf<StepExecutionReceipt>()

        _state.value = MultiActionQueueState(
            lifecycle = QueueLifecycleState.RUNNING,
            planTitle = plan.title,
            currentStepIndex = 0,
            totalSteps = steps.size,
            stepStatuses = statusMap.toMap()
        )

        for ((index, step) in steps.withIndex()) {
            if (cancelRequested.get()) {
                statusMap[step.stepId] = StepExecutionStatus.SKIPPED
                receipts += StepExecutionReceipt(
                    stepId = step.stepId,
                    toolName = step.toolName,
                    status = StepExecutionStatus.SKIPPED,
                    errorReason = "CANCELLED_BY_USER"
                )
                continue
            }

            // Skip dependent consumer step if its producer step failed or was skipped
            val depId = step.dependsOnStepId
            if (!depId.isNullOrBlank()) {
                val depStatus = statusMap[depId]
                if (depStatus != StepExecutionStatus.PASS) {
                    statusMap[step.stepId] = StepExecutionStatus.SKIPPED
                    receipts += StepExecutionReceipt(
                        stepId = step.stepId,
                        toolName = step.toolName,
                        status = StepExecutionStatus.SKIPPED,
                        errorReason = "SKIPPED_DEPENDENCY_FAILED ($depId)"
                    )
                    _state.update { it.copy(currentStepIndex = index, stepStatuses = statusMap.toMap()) }
                    continue
                }
            }

            statusMap[step.stepId] = StepExecutionStatus.RUNNING
            _state.update { it.copy(currentStepIndex = index, stepStatuses = statusMap.toMap()) }
            onProgressUpdate(index + 1, steps.size, step.displayLabel)

            val resolvedArgs = MultiActionPlanner.resolveArgs(step.args, outputs)
            var outcome = runCatching { stepExecutor(step, resolvedArgs) }.getOrElse { err ->
                StepOutcome(false, errorReason = err.message ?: "Exception", isTransientFailure = true)
            }
            var retried = false

            if (!outcome.success && outcome.isTransientFailure && !cancelRequested.get()) {
                retried = true
                statusMap[step.stepId] = StepExecutionStatus.RETRYING
                _state.update { it.copy(stepStatuses = statusMap.toMap()) }
                if (retryBackoffMs > 0L) delay(retryBackoffMs)
                outcome = runCatching { stepExecutor(step, resolvedArgs) }.getOrElse { err ->
                    StepOutcome(false, errorReason = err.message ?: "Retry failed", isTransientFailure = false)
                }
            }

            if (outcome.success) {
                statusMap[step.stepId] = StepExecutionStatus.PASS
                outputs[step.stepId] = outcome.output
                if (!step.outputKey.isNullOrBlank()) {
                    outputs[step.outputKey] = outcome.output
                }
                receipts += StepExecutionReceipt(
                    stepId = step.stepId,
                    toolName = step.toolName,
                    status = StepExecutionStatus.PASS,
                    retried = retried,
                    realOutput = outcome.output
                )
                if ((step.category == ActionCategory.APP_UI_ACTION || step.category == ActionCategory.SENSITIVE_EXTERNAL) && uiSettleDelayMs > 0L) {
                    delay(uiSettleDelayMs)
                }
            } else {
                statusMap[step.stepId] = StepExecutionStatus.FAIL
                receipts += StepExecutionReceipt(
                    stepId = step.stepId,
                    toolName = step.toolName,
                    status = StepExecutionStatus.FAIL,
                    retried = retried,
                    errorReason = outcome.errorReason ?: "Step failed"
                )
            }
            _state.update { it.copy(stepStatuses = statusMap.toMap()) }
        }

        val finalReceipt = MultiActionExecutionReceipt(
            planId = plan.planId,
            title = plan.title,
            receipts = receipts
        )
        pendingPlan = null
        _state.value = MultiActionQueueState(
            lifecycle = if (cancelRequested.get()) QueueLifecycleState.CANCELLED else QueueLifecycleState.COMPLETED,
            planTitle = plan.title,
            currentStepIndex = steps.lastIndex,
            totalSteps = steps.size,
            stepStatuses = statusMap.toMap(),
            lastReceipt = finalReceipt
        )
        return finalReceipt
    }
}
