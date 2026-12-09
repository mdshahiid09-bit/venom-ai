package com.venomai.free.buildstudio.chat

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class PersistedStudioTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val prompt: String,
    val targetLabel: String,
    val status: StudioTaskStatus = StudioTaskStatus.PENDING,
    val progressNote: String = "",
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Reliable persisted Task Queue & Execution History manager.
 * Prevents duplicate execution on already-completed tasks and supports
 * Pending -> Planning -> Running -> Paused -> Completed / Failed / Cancelled.
 */
class BuildStudioTaskEngine(
    private val workspaceDir: File
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val taskFile = File(workspaceDir, "studio_tasks.json")

    init {
        if (!workspaceDir.exists()) workspaceDir.mkdirs()
    }

    @Synchronized
    fun loadTasks(): List<PersistedStudioTask> {
        if (!taskFile.exists()) return emptyList()
        return try {
            val raw = taskFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList()
            else json.decodeFromString<List<PersistedStudioTask>>(raw)
                .sortedByDescending { it.updatedAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun enqueueTask(title: String, prompt: String, targetLabel: String): PersistedStudioTask {
        val task = PersistedStudioTask(
            title = title.take(72),
            prompt = prompt,
            targetLabel = targetLabel,
            status = StudioTaskStatus.PLANNING,
            progressNote = "Understanding request..."
        )
        val updated = (listOf(task) + loadTasks()).take(60)
        save(updated)
        return task
    }

    @Synchronized
    fun updateStatus(
        taskId: String,
        status: StudioTaskStatus,
        progressNote: String? = null,
        errorMessage: String? = null
    ): List<PersistedStudioTask> {
        val updated = loadTasks().map { t ->
            if (t.id == taskId) {
                t.copy(
                    status = status,
                    progressNote = progressNote ?: t.progressNote,
                    errorMessage = errorMessage,
                    updatedAtMs = System.currentTimeMillis()
                )
            } else t
        }
        save(updated)
        return updated
    }

    @Synchronized
    fun canRetry(taskId: String): Boolean {
        val t = loadTasks().firstOrNull { it.id == taskId } ?: return false
        // Prevent duplicate execution when user retries an already completed task
        return t.status == StudioTaskStatus.FAILED ||
            t.status == StudioTaskStatus.CANCELLED ||
            t.status == StudioTaskStatus.PAUSED
    }

    @Synchronized
    fun clearFinishedTasks(): List<PersistedStudioTask> {
        val active = loadTasks().filter {
            it.status == StudioTaskStatus.PENDING ||
                it.status == StudioTaskStatus.PLANNING ||
                it.status == StudioTaskStatus.RUNNING ||
                it.status == StudioTaskStatus.PAUSED
        }
        save(active)
        return active
    }

    private fun save(tasks: List<PersistedStudioTask>) {
        taskFile.writeText(json.encodeToString(tasks), Charsets.UTF_8)
    }
}
