package com.venomai.free.data.queue

import com.venomai.free.data.model.PlanTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plain JUnit4 pure-JVM tests for TaskQueuePolicy and deterministic state machine.
 * Zero Android framework imports, no Robolectric, no org.json, no Log, no Context.
 */
class TaskQueuePolicyTest {

    @Test
    fun limitFor_matchesTierConstantsAndAdminUnlimited() {
        assertEquals(2, TaskQueuePolicy.limitFor(PlanTier.FREE))
        assertEquals(10, TaskQueuePolicy.limitFor(PlanTier.PRO))
        assertEquals(20, TaskQueuePolicy.limitFor(PlanTier.MAX))
        assertEquals(Int.MAX_VALUE, TaskQueuePolicy.limitFor(PlanTier.FREE, isAdminUnlimited = true))
    }

    @Test
    fun checkCanAddStep_rejectsThirdStepOnFreeWithLimitReached() {
        assertTrue(TaskQueuePolicy.checkCanAddStep(0, PlanTier.FREE) is TaskQueuePolicy.QueueAddDecision.Allowed)
        assertTrue(TaskQueuePolicy.checkCanAddStep(1, PlanTier.FREE) is TaskQueuePolicy.QueueAddDecision.Allowed)
        val third = TaskQueuePolicy.checkCanAddStep(2, PlanTier.FREE)
        assertTrue(third is TaskQueuePolicy.QueueAddDecision.Rejected)
        assertEquals(TaskQueuePolicy.LIMIT_REACHED_CODE, (third as TaskQueuePolicy.QueueAddDecision.Rejected).code)
    }

    @Test
    fun runPureQueue_continuesOnFailureAndCompletesAllSteps() {
        val q = TaskQueueRecord(
            queueId = "q1",
            status = QueueStatus.IDLE,
            steps = listOf(
                TaskQueuePolicy.createStep("s1", "get_battery"),
                TaskQueuePolicy.createStep("s2", "get_storage_info"),
                TaskQueuePolicy.createStep("s3", "get_network_info")
            )
        )
        val out = TaskQueuePolicy.runPureQueue(q) { step ->
            when (step.id) {
                "s1" -> QueueStepResult(QueueStepStatus.DONE, "Battery 80%")
                "s2" -> QueueStepResult(QueueStepStatus.FAILED, "Storage failed", errorReason = "tool error")
                else -> QueueStepResult(QueueStepStatus.DONE, "Wi-Fi OK")
            }
        }
        assertEquals(QueueStatus.COMPLETED, out.status)
        assertEquals(
            listOf(QueueStepStatus.DONE, QueueStepStatus.FAILED, QueueStepStatus.DONE),
            out.steps.map { it.status }
        )
    }

    @Test
    fun riskyStepTypes_returnBlockedPendingConfirmAndNeverDone() {
        listOf("delete", "send", "install", "move").forEach { raw ->
            val step = TaskQueuePolicy.createStep("r_$raw", raw)
            assertEquals(QueueStepStatus.BLOCKED_PENDING_CONFIRM, step.status)
            assertEquals(TaskQueuePolicy.CONFIRM_GATE_REASON, step.errorReason)
        }
        val q = TaskQueueRecord(
            queueId = "q_risky",
            steps = listOf(TaskQueuePolicy.createStep("r1", "delete"))
        )
        val after = TaskQueuePolicy.applyStepOutcome(
            q,
            0,
            QueueStepResult(QueueStepStatus.DONE, "should stay blocked")
        )
        assertEquals(QueueStepStatus.BLOCKED_PENDING_CONFIRM, after.steps[0].status)
    }

    @Test
    fun pauseThenResume_returnsToPreviousPendingStepIndex() {
        val q = TaskQueueRecord(
            queueId = "q_pause",
            status = QueueStatus.RUNNING,
            currentIndex = 1,
            steps = listOf(
                QueueStep("s1", QueueStepType.GET_BATTERY, "battery", QueueStepStatus.DONE),
                QueueStep("s2", QueueStepType.GET_DEVICE_INFO, "device", QueueStepStatus.PENDING),
                QueueStep("s3", QueueStepType.GET_NETWORK_INFO, "network", QueueStepStatus.PENDING)
            )
        )
        val paused = TaskQueuePolicy.pauseQueue(q)
        assertEquals(QueueStatus.PAUSED, paused.status)
        assertEquals(1, paused.currentIndex)

        val (resumed, targetIdx) = TaskQueuePolicy.resumeQueue(paused)
        assertEquals(QueueStatus.RUNNING, resumed.status)
        assertEquals(1, targetIdx)
        assertEquals(1, resumed.currentIndex)
    }

    @Test
    fun cancelQueue_marksPendingCancelledAndLeavesDoneUntouched() {
        val q = TaskQueueRecord(
            queueId = "q_cancel",
            status = QueueStatus.RUNNING,
            currentIndex = 1,
            steps = listOf(
                QueueStep("s1", QueueStepType.GET_BATTERY, "battery", QueueStepStatus.DONE),
                QueueStep("s2", QueueStepType.GET_STORAGE_INFO, "storage", QueueStepStatus.PENDING),
                QueueStep("s3", QueueStepType.GET_NETWORK_INFO, "network", QueueStepStatus.PENDING)
            )
        )
        val cancelled = TaskQueuePolicy.cancelQueue(q)
        assertEquals(QueueStatus.CANCELLED, cancelled.status)
        assertEquals(QueueStepStatus.DONE, cancelled.steps[0].status)
        assertEquals(QueueStepStatus.CANCELLED, cancelled.steps[1].status)
        assertEquals(QueueStepStatus.CANCELLED, cancelled.steps[2].status)
    }

    @Test
    fun skipCurrentStep_marksOnlyCurrentSkippedAndAdvances() {
        val q = TaskQueueRecord(
            queueId = "q_skip",
            status = QueueStatus.RUNNING,
            currentIndex = 0,
            steps = listOf(
                TaskQueuePolicy.createStep("s1", "get_battery"),
                TaskQueuePolicy.createStep("s2", "get_network_info")
            )
        )
        val skipped = TaskQueuePolicy.skipCurrentStep(q)
        assertEquals(QueueStepStatus.SKIPPED, skipped.steps[0].status)
        assertEquals(QueueStepStatus.PENDING, skipped.steps[1].status)
        assertEquals(1, skipped.currentIndex)
    }

    @Test
    fun unknownStepType_mapsToFailedWithUnsupportedStep() {
        val step = TaskQueuePolicy.createStep("u1", "format_hard_drive")
        assertEquals(QueueStepType.UNKNOWN, step.type)
        assertEquals(QueueStepStatus.FAILED, step.status)
        assertEquals("unsupported step", step.errorReason)
    }

    @Test
    fun emptyQueue_completesCleanlyWithZeroSteps() {
        val empty = TaskQueueRecord(queueId = "q_empty", steps = emptyList())
        val done = TaskQueuePolicy.runPureQueue(empty) {
            QueueStepResult(QueueStepStatus.DONE, "never called")
        }
        assertEquals(QueueStatus.COMPLETED, done.status)
        assertTrue(done.steps.isEmpty())
    }
}
