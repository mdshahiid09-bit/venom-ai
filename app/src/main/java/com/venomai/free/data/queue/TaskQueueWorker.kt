package com.venomai.free.data.queue

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.venomai.free.data.storage.MemoryStore
import com.venomai.free.data.tools.DeviceToolsExecutor

/**
 * WorkManager worker executing queued read-only steps sequentially.
 * Continues on step failure, honors PAUSED/CANCELLED states, and persists every step to JSON.
 */
class TaskQueueWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        TaskQueueEngine.ensureHydrated(applicationContext)
        val initial = TaskQueueEngine.queueFlow.value ?: return Result.success()
        if (initial.steps.isEmpty()) {
            TaskQueueEngine.updateFromWorker(
                applicationContext,
                initial.copy(status = QueueStatus.COMPLETED, currentIndex = 0, updatedAtMs = System.currentTimeMillis())
            )
            return Result.success()
        }

        val executor = DeviceToolsExecutor(
            context = applicationContext,
            memoryStore = MemoryStore(applicationContext),
            isMemoryPaused = { true },
            onMemoriesChanged = {}
        )

        var cur = initial
        var guard = 0
        while (!isStopped && guard < cur.steps.size + 4) {
            guard++
            val latest = TaskQueueEngine.queueFlow.value ?: break
            if (latest.status == QueueStatus.PAUSED || latest.status == QueueStatus.CANCELLED) {
                return Result.success()
            }
            cur = latest
            val idx = TaskQueuePolicy.nextPendingIndex(cur, cur.currentIndex)
            if (idx == null) {
                TaskQueueEngine.updateFromWorker(
                    applicationContext,
                    cur.copy(status = QueueStatus.COMPLETED, currentIndex = cur.steps.size, updatedAtMs = System.currentTimeMillis())
                )
                return Result.success()
            }
            val step = cur.steps[idx]
            val runningSteps = cur.steps.toMutableList()
            runningSteps[idx] = step.copy(status = QueueStepStatus.RUNNING)
            cur = cur.copy(status = QueueStatus.RUNNING, currentIndex = idx, steps = runningSteps, updatedAtMs = System.currentTimeMillis())
            TaskQueueEngine.updateFromWorker(applicationContext, cur)

            val outcome = QueueStepRouter.executeStep(step, executor)
            // Re-read in case user paused or cancelled while step executed
            val postExec = TaskQueueEngine.queueFlow.value ?: cur
            val nextRecord = TaskQueuePolicy.applyStepOutcome(postExec, idx, outcome)
            val finalRecord = if (postExec.status == QueueStatus.CANCELLED) postExec else nextRecord
            TaskQueueEngine.updateFromWorker(applicationContext, finalRecord)
            if (finalRecord.status == QueueStatus.PAUSED || finalRecord.status == QueueStatus.CANCELLED || finalRecord.status == QueueStatus.COMPLETED) {
                return Result.success()
            }
        }
        return Result.success()
    }
}
