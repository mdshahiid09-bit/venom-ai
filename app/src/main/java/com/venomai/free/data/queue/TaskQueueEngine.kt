package com.venomai.free.data.queue

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.auth.FirebaseAuth
import com.venomai.free.auth.MasterAdminConfig
import com.venomai.free.auth.VenomAuthUser
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.storage.SecurePreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Central Task Queue Engine backed by atomic JSON storage (filesDir/task_queues.json)
 * and WorkManager OneTimeWorkRequest execution.
 * Reuses canonical PlanEntitlementEngine + MasterAdminConfig Admin bypass.
 */
object TaskQueueEngine {
    const val WORK_NAME = "venom_task_queue_runner"

    private val lock = Any()
    private val _queueFlow = MutableStateFlow<TaskQueueRecord?>(null)
    val queueFlow: StateFlow<TaskQueueRecord?> = _queueFlow.asStateFlow()

    @Volatile
    private var hydrated = false

    fun ensureHydrated(context: Context) {
        if (hydrated) return
        synchronized(lock) {
            if (hydrated) return
            _queueFlow.value = QueueJsonStore.load(context)
            hydrated = true
        }
    }

    private fun resolveTierAndAdmin(context: Context): Pair<PlanTier, Boolean> {
        val adminUser = runCatching {
            val fb = FirebaseAuth.getInstance().currentUser ?: return@runCatching null
            val mapped = VenomAuthUser(
                uid = fb.uid,
                email = fb.email.orEmpty(),
                displayName = fb.displayName.orEmpty(),
                photoUrl = fb.photoUrl?.toString().orEmpty()
            )
            if (MasterAdminConfig.isVerifiedMasterAdmin(mapped)) mapped else null
        }.getOrNull()
        val isVerifiedAdmin = adminUser != null
        val lic = if (adminUser != null) {
            MasterAdminConfig.buildMasterAdminLicenseState(adminUser)
        } else {
            runCatching { SecurePreferences(context).loadCustomerLicenseState() }
                .getOrDefault(com.venomai.free.data.model.CustomerLicenseState())
        }
        val ent = PlanEntitlementEngine.resolve(lic, isVerifiedAdmin = isVerifiedAdmin)
        return ent.effectivePlan to ent.isAdminUnlimited
    }

    private fun persistAndEmit(context: Context, record: TaskQueueRecord): TaskQueueRecord {
        _queueFlow.value = record
        QueueJsonStore.save(context, record)
        return record
    }

    private fun scheduleWorker(context: Context) {
        runCatching {
            val req = OneTimeWorkRequestBuilder<TaskQueueWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, req)
        }
    }

    fun queueAdd(context: Context, rawSteps: List<String>, startImmediately: Boolean = true): Pair<Boolean, String> {
        ensureHydrated(context)
        val cleanSteps = rawSteps.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanSteps.isEmpty()) return false to "Provide at least one step to queue."

        val (tier, isAdmin) = resolveTierAndAdmin(context)
        val cur = _queueFlow.value
        val base = if (cur == null || cur.status == QueueStatus.COMPLETED || cur.status == QueueStatus.CANCELLED) {
            TaskQueueRecord(
                queueId = "q_${UUID.randomUUID().toString().take(8)}",
                status = QueueStatus.IDLE,
                currentIndex = 0,
                steps = emptyList(),
                updatedAtMs = System.currentTimeMillis()
            )
        } else cur

        val newSteps = base.steps.toMutableList()
        var added = 0
        for (raw in cleanSteps) {
            when (val decision = TaskQueuePolicy.checkCanAddStep(newSteps.size, tier, isAdmin)) {
                is TaskQueuePolicy.QueueAddDecision.Rejected -> {
                    if (added > 0) {
                        persistAndEmit(context, base.copy(steps = newSteps, updatedAtMs = System.currentTimeMillis()))
                    }
                    return false to decision.message
                }
                is TaskQueuePolicy.QueueAddDecision.Allowed -> {
                    val step = TaskQueuePolicy.createStep(
                        id = "st_${newSteps.size + 1}_${UUID.randomUUID().toString().take(4)}",
                        rawType = raw,
                        label = raw
                    )
                    newSteps += step
                    added++
                }
            }
        }

        val nextIdx = TaskQueuePolicy.nextPendingIndex(base.copy(steps = newSteps), 0) ?: newSteps.size
        val nextStatus = when {
            nextIdx >= newSteps.size -> QueueStatus.COMPLETED
            base.status == QueueStatus.PAUSED -> QueueStatus.PAUSED
            startImmediately -> QueueStatus.RUNNING
            else -> QueueStatus.IDLE
        }
        val saved = persistAndEmit(
            context,
            base.copy(
                steps = newSteps,
                currentIndex = nextIdx,
                status = nextStatus,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        if (startImmediately && saved.status == QueueStatus.RUNNING) {
            scheduleWorker(context)
        }
        val blockedCount = saved.steps.count { it.status == QueueStepStatus.BLOCKED_PENDING_CONFIRM }
        val extra = if (blockedCount > 0) " ($blockedCount blocked pending confirmation.)" else ""
        return true to "Queued $added step(s). Total steps: ${saved.steps.size}. Status: ${saved.status}.$extra"
    }

    fun queueStatus(context: Context): String {
        ensureHydrated(context)
        val q = _queueFlow.value ?: return "No active task queue."
        if (q.steps.isEmpty()) return "Task queue is empty (${q.status})."
        val lines = q.steps.mapIndexed { idx, s ->
            val reason = s.errorReason?.let { " [$it]" }.orEmpty()
            "${idx + 1}. ${s.type.id}: ${s.status}$reason"
        }.joinToString("; ")
        return "Queue ${q.status} (${q.steps.size} steps): $lines"
    }

    fun queuePause(context: Context): String {
        ensureHydrated(context)
        val q = _queueFlow.value ?: return "No active task queue to pause."
        val updated = persistAndEmit(context, TaskQueuePolicy.pauseQueue(q))
        return "Queue status: ${updated.status} at step ${updated.currentIndex + 1}."
    }

    fun queueResume(context: Context): String {
        ensureHydrated(context)
        val q = _queueFlow.value ?: return "No task queue to resume."
        val (updated, targetIdx) = TaskQueuePolicy.resumeQueue(q)
        persistAndEmit(context, updated)
        return if (targetIdx != null) {
            scheduleWorker(context)
            "Queue resumed at step ${targetIdx + 1}."
        } else {
            "No pending steps remain; queue is ${updated.status}."
        }
    }

    fun queueSkip(context: Context): String {
        ensureHydrated(context)
        val q = _queueFlow.value ?: return "No active task queue."
        val updated = persistAndEmit(context, TaskQueuePolicy.skipCurrentStep(q))
        if (updated.status == QueueStatus.RUNNING) {
            scheduleWorker(context)
        }
        return "Skipped current step. Queue status: ${updated.status}."
    }

    fun queueCancel(context: Context): String {
        ensureHydrated(context)
        val q = _queueFlow.value ?: return "No active task queue."
        val updated = persistAndEmit(context, TaskQueuePolicy.cancelQueue(q))
        runCatching { WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME) }
        return "Queue cancelled (${updated.steps.count { it.status == QueueStepStatus.CANCELLED }} pending step(s) cancelled)."
    }

    internal fun updateFromWorker(context: Context, record: TaskQueueRecord) {
        persistAndEmit(context, record)
    }
}
