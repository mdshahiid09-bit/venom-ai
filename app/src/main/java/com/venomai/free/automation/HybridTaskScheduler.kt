package com.venomai.free.automation

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

enum class ExecutionRoute {
    FOREGROUND_COUNTDOWN,
    EXACT_ALARM,
    INEXACT_ALARM_FALLBACK
}

/**
 * Pure-JVM routing decision:
 * - < 15s exact delays -> wake-locked foreground countdown (1s live ticks)
 * - >= 15s exact delays -> AlarmManager.setExactAndAllowWhileIdle (survives Doze & process death)
 * - >= 15s without Exact Alarm permission -> honest inexact fallback (surfaces permission gap)
 */
object HybridScheduleRouter {
    const val EXACT_ALARM_THRESHOLD_MS = 15_000L

    fun selectRoute(delayMs: Long, canScheduleExactAlarms: Boolean): ExecutionRoute {
        if (delayMs < EXACT_ALARM_THRESHOLD_MS) return ExecutionRoute.FOREGROUND_COUNTDOWN
        return if (canScheduleExactAlarms) {
            ExecutionRoute.EXACT_ALARM
        } else {
            ExecutionRoute.INEXACT_ALARM_FALLBACK
        }
    }
}

object HybridTaskScheduler {
    const val ACTION_EXECUTE_SCHEDULED_TASK = "com.venomai.free.action.EXECUTE_SCHEDULED_TASK"
    const val EXTRA_TASK_ID = "extra_task_id"

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return am.canScheduleExactAlarms()
    }

    fun scheduleOrReschedule(
        context: Context,
        targetKey: String,
        toolName: String,
        argsJson: String,
        label: String,
        triggerAtEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Pair<UpsertTaskResult, ExecutionRoute> {
        val appCtx = context.applicationContext
        val engine = ScheduledTaskPersistence.load(appCtx)
        val result = engine.upsertTask(
            targetKey = targetKey,
            toolName = toolName,
            argsJson = argsJson,
            label = label,
            triggerAtEpochMs = triggerAtEpochMs
        )
        ScheduledTaskPersistence.save(appCtx, engine)

        val delayMs = (triggerAtEpochMs - nowEpochMs).coerceAtLeast(0L)
        val route = HybridScheduleRouter.selectRoute(delayMs, canScheduleExact(appCtx))

        if (route != ExecutionRoute.FOREGROUND_COUNTDOWN) {
            // Cancel any stale alarm for this task id before registering the updated time
            cancelAlarmOnly(appCtx, result.record.id)
            registerAlarm(appCtx, result.record.id, triggerAtEpochMs, route == ExecutionRoute.EXACT_ALARM)
        }
        return result to route
    }

    fun cancel(context: Context, idOrTarget: String): ScheduledTaskRecord? {
        val appCtx = context.applicationContext
        val engine = ScheduledTaskPersistence.load(appCtx)
        val cancelled = engine.cancelByIdOrTarget(idOrTarget) ?: return null
        cancelAlarmOnly(appCtx, cancelled.id)
        ScheduledTaskPersistence.save(appCtx, engine)
        return cancelled
    }

    fun rehydrateAfterReboot(context: Context, nowEpochMs: Long = System.currentTimeMillis()): Int {
        val appCtx = context.applicationContext
        val engine = ScheduledTaskPersistence.load(appCtx)
        val pending = engine.recoverableAfterReboot(nowEpochMs)
        val exact = canScheduleExact(appCtx)
        pending.forEach { rec ->
            registerAlarm(appCtx, rec.id, rec.triggerAtEpochMs, exact)
        }
        return pending.size
    }

    private fun buildPendingIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, ScheduledTaskAlarmReceiver::class.java).apply {
            action = ACTION_EXECUTE_SCHEDULED_TASK
            putExtra(EXTRA_TASK_ID, taskId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, taskId.hashCode(), intent, flags)
    }

    private fun registerAlarm(context: Context, taskId: String, triggerAtEpochMs: Long, exact: Boolean) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(context, taskId)
        if (exact) {
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, pi) }
                .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, pi) }
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, pi)
        }
    }

    private fun cancelAlarmOnly(context: Context, taskId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(buildPendingIntent(context, taskId))
    }
}

class ScheduledTaskAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val restored = HybridTaskScheduler.rehydrateAfterReboot(context)
                runCatching {
                    android.util.Log.i("VenomScheduler", "Rehydrated $restored pending tasks after $action")
                }
            }
            HybridTaskScheduler.ACTION_EXECUTE_SCHEDULED_TASK -> {
                val taskId = intent.getStringExtra(HybridTaskScheduler.EXTRA_TASK_ID) ?: return
                val engine = ScheduledTaskPersistence.load(context)
                val record = engine.listPending().firstOrNull { it.id == taskId } ?: return
                // Mark as pending execution dispatch (Phase O3 wires direct ToolRegistry executor)
                runCatching {
                    android.util.Log.i("VenomScheduler", "Alarm fired for taskId=$taskId tool=${record.toolName} label=${record.label}")
                }
                if (record.toolName.equals("set_torch", ignoreCase = true)) {
                    val turnOn = record.argsJson.contains("\"on\":true", ignoreCase = true) ||
                        record.argsJson.contains("\"on\": true", ignoreCase = true)
                    runCatching {
                        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? android.hardware.camera2.CameraManager
                        val camId = cm?.cameraIdList?.firstOrNull { id ->
                            cm.getCameraCharacteristics(id)
                                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                        }
                        if (camId != null) {
                            cm.setTorchMode(camId, turnOn)
                            engine.markStatus(taskId, ScheduledTaskStatus.COMPLETED)
                        } else {
                            engine.markStatus(taskId, ScheduledTaskStatus.FAILED)
                        }
                        ScheduledTaskPersistence.save(context, engine)
                    }
                }
            }
        }
    }
}
