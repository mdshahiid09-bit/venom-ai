package com.venomai.free.automation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ScheduledTaskStatus {
    PENDING,
    COMPLETED,
    CANCELLED,
    FAILED
}

data class ScheduledTaskRecord(
    val id: String,
    val targetKey: String,
    val toolName: String,
    val argsJson: String,
    val label: String,
    val triggerAtEpochMs: Long,
    val status: ScheduledTaskStatus = ScheduledTaskStatus.PENDING,
    val retryCount: Int = 0
)

data class UpsertTaskResult(
    val record: ScheduledTaskRecord,
    val wasRescheduled: Boolean
)

/**
 * Pure-JVM, zero-dependency local task registry supporting:
 * - Smart dedup & in-place reschedule by targetKey (no duplicate tasks)
 * - Simultaneous multi-task tracking across distinct targetKeys
 * - Clean cancel by id or targetKey
 * - Reboot recovery filtering (keeps future PENDING tasks only)
 */
class InMemoryTaskRegistryEngine(initial: List<ScheduledTaskRecord> = emptyList()) {
    private val records = LinkedHashMap<String, ScheduledTaskRecord>()

    init {
        initial.forEach { records[it.id] = it }
    }

    @Synchronized
    fun upsertTask(
        targetKey: String,
        toolName: String,
        argsJson: String,
        label: String,
        triggerAtEpochMs: Long
    ): UpsertTaskResult {
        val normKey = targetKey.trim().lowercase().ifBlank { toolName.trim().lowercase() }
        val existing = records.values.firstOrNull {
            it.status == ScheduledTaskStatus.PENDING && it.targetKey == normKey
        }
        return if (existing != null) {
            val updated = existing.copy(
                toolName = toolName.trim(),
                argsJson = argsJson,
                label = label.trim().ifBlank { existing.label },
                triggerAtEpochMs = triggerAtEpochMs,
                retryCount = 0
            )
            records[updated.id] = updated
            UpsertTaskResult(updated, wasRescheduled = true)
        } else {
            val created = ScheduledTaskRecord(
                id = "task_${UUID.randomUUID().toString().take(8)}",
                targetKey = normKey,
                toolName = toolName.trim(),
                argsJson = argsJson,
                label = label.trim().ifBlank { toolName.trim() },
                triggerAtEpochMs = triggerAtEpochMs,
                status = ScheduledTaskStatus.PENDING,
                retryCount = 0
            )
            records[created.id] = created
            UpsertTaskResult(created, wasRescheduled = false)
        }
    }

    @Synchronized
    fun cancelByIdOrTarget(idOrTarget: String): ScheduledTaskRecord? {
        val query = idOrTarget.trim().lowercase()
        if (query.isBlank()) return null
        val target = records.values.firstOrNull {
            it.status == ScheduledTaskStatus.PENDING &&
                (it.id.lowercase() == query || it.targetKey == query || it.toolName.lowercase() == query)
        } ?: return null
        val cancelled = target.copy(status = ScheduledTaskStatus.CANCELLED)
        records[cancelled.id] = cancelled
        return cancelled
    }

    @Synchronized
    fun markStatus(id: String, status: ScheduledTaskStatus): ScheduledTaskRecord? {
        val existing = records[id] ?: return null
        val updated = existing.copy(status = status)
        records[updated.id] = updated
        return updated
    }

    @Synchronized
    fun listPending(): List<ScheduledTaskRecord> {
        return records.values
            .filter { it.status == ScheduledTaskStatus.PENDING }
            .sortedBy { it.triggerAtEpochMs }
    }

    @Synchronized
    fun recoverableAfterReboot(nowEpochMs: Long): List<ScheduledTaskRecord> {
        return records.values
            .filter { it.status == ScheduledTaskStatus.PENDING && it.triggerAtEpochMs > nowEpochMs }
            .sortedBy { it.triggerAtEpochMs }
    }

    @Synchronized
    fun snapshot(): List<ScheduledTaskRecord> = records.values.toList()
}

/**
 * Lightweight local SharedPreferences JSON persistence (zero Firebase dependency).
 */
object ScheduledTaskPersistence {
    private const val PREFS = "venom_scheduled_tasks_v1"
    private const val KEY_RECORDS = "records_json"

    fun load(context: Context): InMemoryTaskRegistryEngine {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECORDS, null).orEmpty()
        if (raw.isBlank()) return InMemoryTaskRegistryEngine()
        val parsed = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ScheduledTaskRecord(
                            id = o.getString("id"),
                            targetKey = o.getString("targetKey"),
                            toolName = o.getString("toolName"),
                            argsJson = o.optString("argsJson", "{}"),
                            label = o.optString("label", o.getString("toolName")),
                            triggerAtEpochMs = o.getLong("triggerAtEpochMs"),
                            status = runCatching {
                                ScheduledTaskStatus.valueOf(o.getString("status"))
                            }.getOrDefault(ScheduledTaskStatus.PENDING),
                            retryCount = o.optInt("retryCount", 0)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        return InMemoryTaskRegistryEngine(parsed)
    }

    fun save(context: Context, engine: InMemoryTaskRegistryEngine) {
        val arr = JSONArray()
        engine.snapshot().takeLast(100).forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("targetKey", r.targetKey)
                    put("toolName", r.toolName)
                    put("argsJson", r.argsJson)
                    put("label", r.label)
                    put("triggerAtEpochMs", r.triggerAtEpochMs)
                    put("status", r.status.name)
                    put("retryCount", r.retryCount)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECORDS, arr.toString())
            .apply()
    }
}
