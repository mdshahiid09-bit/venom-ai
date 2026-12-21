package com.venomai.free.data.queue

import com.venomai.free.data.tools.DeviceToolsExecutor
import kotlinx.serialization.json.buildJsonObject

/**
 * Internal step router (NOT exposed directly to Gemini Live).
 * Maps each step strictly to real existing read-only tools in DeviceToolsExecutor.
 * Never surfaces raw exception messages to users.
 */
object QueueStepRouter {
    suspend fun executeStep(
        step: QueueStep,
        executor: DeviceToolsExecutor
    ): QueueStepResult {
        if (TaskQueuePolicy.isRiskyStep(step.type)) {
            return QueueStepResult(
                status = QueueStepStatus.BLOCKED_PENDING_CONFIRM,
                summary = "Blocked pending confirmation",
                errorReason = TaskQueuePolicy.CONFIRM_GATE_REASON
            )
        }
        val toolName = step.type.realToolName
            ?: return QueueStepResult(
                status = QueueStepStatus.FAILED,
                summary = "Unsupported step",
                errorReason = TaskQueuePolicy.UNSUPPORTED_STEP_REASON
            )
        return try {
            val res = executor.execute(toolName, buildJsonObject { })
            if (res.isError) {
                QueueStepResult(
                    status = QueueStepStatus.FAILED,
                    summary = "${step.label} failed",
                    errorReason = "tool returned error"
                )
            } else {
                QueueStepResult(
                    status = QueueStepStatus.DONE,
                    summary = res.chatNotice.ifBlank { res.responseText.take(120) },
                    data = mapOf("tool" to toolName)
                )
            }
        } catch (_: Throwable) {
            QueueStepResult(
                status = QueueStepStatus.FAILED,
                summary = "${step.label} could not complete",
                errorReason = "step execution error"
            )
        }
    }
}
