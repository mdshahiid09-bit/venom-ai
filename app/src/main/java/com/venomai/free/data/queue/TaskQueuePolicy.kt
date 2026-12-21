package com.venomai.free.data.queue

import com.venomai.free.data.model.PlanTier

/**
 * Pure-JVM task queue policy & deterministic state machine (zero Android imports).
 * Single source of truth for tier step limits, risky-step blocking, and continue-on-failure rules.
 */
object TaskQueuePolicy {
    const val LIMIT_FREE = 2
    const val LIMIT_PRO = 10
    const val LIMIT_MAX = 20

    const val CONFIRM_GATE_REASON = "confirm gate not yet enabled"
    const val UNSUPPORTED_STEP_REASON = "unsupported step"
    const val LIMIT_REACHED_CODE = "LIMIT_REACHED"

    sealed class QueueAddDecision {
        data class Allowed(val limit: Int) : QueueAddDecision()
        data class Rejected(val code: String, val message: String) : QueueAddDecision()
    }

    fun limitFor(tier: PlanTier, isAdminUnlimited: Boolean = false): Int {
        if (isAdminUnlimited) return Int.MAX_VALUE
        return when (tier) {
            PlanTier.FREE -> LIMIT_FREE
            PlanTier.PRO -> LIMIT_PRO
            PlanTier.MAX -> LIMIT_MAX
        }
    }

    fun checkCanAddStep(
        currentStepCount: Int,
        tier: PlanTier,
        isAdminUnlimited: Boolean = false
    ): QueueAddDecision {
        val limit = limitFor(tier, isAdminUnlimited)
        return if (currentStepCount < limit) {
            QueueAddDecision.Allowed(limit)
        } else {
            val label = tier.label
            QueueAddDecision.Rejected(
                code = LIMIT_REACHED_CODE,
                message = "Queue limit reached for $label plan (max $limit steps)."
            )
        }
    }

    fun isRiskyStep(type: QueueStepType): Boolean = type.isRisky

    fun parseStepType(raw: String?): QueueStepType = QueueStepType.fromRaw(raw)

    fun initialStepStatus(type: QueueStepType): QueueStepStatus = when {
        type.isRisky -> QueueStepStatus.BLOCKED_PENDING_CONFIRM
        type == QueueStepType.UNKNOWN -> QueueStepStatus.FAILED
        else -> QueueStepStatus.PENDING
    }

    fun initialStepReason(type: QueueStepType): String? = when {
        type.isRisky -> CONFIRM_GATE_REASON
        type == QueueStepType.UNKNOWN -> UNSUPPORTED_STEP_REASON
        else -> null
    }

    fun createStep(
        id: String,
        rawType: String,
        label: String = rawType
    ): QueueStep {
        val parsed = parseStepType(rawType)
        val initStatus = initialStepStatus(parsed)
        val reason = initialStepReason(parsed)
        return QueueStep(
            id = id,
            type = parsed,
            label = label.ifBlank { parsed.id },
            status = initStatus,
            summary = if (initStatus == QueueStepStatus.BLOCKED_PENDING_CONFIRM) "Blocked pending confirm" else "",
            errorReason = reason,
            rawTypeInput = rawType
        )
    }

    fun nextPendingIndex(queue: TaskQueueRecord, startFrom: Int = 0): Int? {
        val safeStart = startFrom.coerceAtLeast(0)
        for (i in safeStart until queue.steps.size) {
            if (queue.steps[i].status == QueueStepStatus.PENDING) return i
        }
        return null
    }

    fun applyStepOutcome(
        queue: TaskQueueRecord,
        stepIndex: Int,
        result: QueueStepResult,
        nowMs: Long = System.currentTimeMillis()
    ): TaskQueueRecord {
        if (stepIndex !in queue.steps.indices) return queue
        val updatedSteps = queue.steps.toMutableList()
        val cur = updatedSteps[stepIndex]
        // Never overwrite risky blocked steps with DONE
        if (cur.type.isRisky && result.status == QueueStepStatus.DONE) {
            updatedSteps[stepIndex] = cur.copy(
                status = QueueStepStatus.BLOCKED_PENDING_CONFIRM,
                errorReason = CONFIRM_GATE_REASON
            )
        } else {
            updatedSteps[stepIndex] = cur.copy(
                status = result.status,
                summary = result.summary,
                errorReason = result.errorReason
            )
        }
        val intermediate = queue.copy(steps = updatedSteps, updatedAtMs = nowMs)
        val nextIdx = nextPendingIndex(intermediate, stepIndex + 1)
        return if (nextIdx != null) {
            intermediate.copy(
                currentIndex = nextIdx,
                status = if (queue.status == QueueStatus.PAUSED) QueueStatus.PAUSED else QueueStatus.RUNNING
            )
        } else {
            intermediate.copy(
                currentIndex = updatedSteps.size,
                status = QueueStatus.COMPLETED
            )
        }
    }

    fun pauseQueue(queue: TaskQueueRecord, nowMs: Long = System.currentTimeMillis()): TaskQueueRecord {
        if (queue.status == QueueStatus.COMPLETED || queue.status == QueueStatus.CANCELLED) return queue
        val pendingIdx = nextPendingIndex(queue, queue.currentIndex) ?: queue.currentIndex
        return queue.copy(
            status = QueueStatus.PAUSED,
            currentIndex = pendingIdx,
            updatedAtMs = nowMs
        )
    }

    fun resumeQueue(queue: TaskQueueRecord, nowMs: Long = System.currentTimeMillis()): Pair<TaskQueueRecord, Int?> {
        val targetIdx = nextPendingIndex(queue, queue.currentIndex) ?: nextPendingIndex(queue, 0)
        return if (targetIdx != null) {
            queue.copy(status = QueueStatus.RUNNING, currentIndex = targetIdx, updatedAtMs = nowMs) to targetIdx
        } else {
            queue.copy(status = QueueStatus.COMPLETED, updatedAtMs = nowMs) to null
        }
    }

    fun skipCurrentStep(queue: TaskQueueRecord, nowMs: Long = System.currentTimeMillis()): TaskQueueRecord {
        val targetIdx = nextPendingIndex(queue, queue.currentIndex) ?: return queue
        val updatedSteps = queue.steps.toMutableList()
        updatedSteps[targetIdx] = updatedSteps[targetIdx].copy(
            status = QueueStepStatus.SKIPPED,
            summary = "Skipped by user",
            errorReason = null
        )
        val after = queue.copy(steps = updatedSteps, updatedAtMs = nowMs)
        val nextIdx = nextPendingIndex(after, targetIdx + 1)
        return if (nextIdx != null) {
            after.copy(currentIndex = nextIdx)
        } else {
            after.copy(currentIndex = updatedSteps.size, status = QueueStatus.COMPLETED)
        }
    }

    fun cancelQueue(queue: TaskQueueRecord, nowMs: Long = System.currentTimeMillis()): TaskQueueRecord {
        val updatedSteps = queue.steps.map { step ->
            if (step.status == QueueStepStatus.PENDING || step.status == QueueStepStatus.RUNNING) {
                step.copy(status = QueueStepStatus.CANCELLED, summary = "Cancelled", errorReason = null)
            } else {
                step
            }
        }
        return queue.copy(
            status = QueueStatus.CANCELLED,
            steps = updatedSteps,
            updatedAtMs = nowMs
        )
    }

    /**
     * Pure deterministic queue runner for JVM tests: continues on failure, preserves
     * BLOCKED_PENDING_CONFIRM on risky steps, and completes cleanly on empty queues.
     */
    fun runPureQueue(
        queue: TaskQueueRecord,
        executor: (QueueStep) -> QueueStepResult
    ): TaskQueueRecord {
        if (queue.steps.isEmpty()) {
            return queue.copy(status = QueueStatus.COMPLETED, currentIndex = 0)
        }
        var cur = queue.copy(status = QueueStatus.RUNNING)
        var guard = 0
        while (cur.status == QueueStatus.RUNNING && guard < queue.steps.size + 2) {
            guard++
            val idx = nextPendingIndex(cur, cur.currentIndex) ?: break
            val step = cur.steps[idx]
            val result = when {
                step.type.isRisky -> QueueStepResult(
                    status = QueueStepStatus.BLOCKED_PENDING_CONFIRM,
                    summary = "Blocked pending confirm",
                    errorReason = CONFIRM_GATE_REASON
                )
                step.type == QueueStepType.UNKNOWN -> QueueStepResult(
                    status = QueueStepStatus.FAILED,
                    summary = "Unsupported step",
                    errorReason = UNSUPPORTED_STEP_REASON
                )
                else -> executor(step)
            }
            cur = applyStepOutcome(cur, idx, result)
        }
        val stillPending = nextPendingIndex(cur, 0)
        return if (stillPending == null && cur.status == QueueStatus.RUNNING) {
            cur.copy(status = QueueStatus.COMPLETED, currentIndex = cur.steps.size)
        } else {
            cur
        }
    }
}
