package com.venomai.free.data.queue

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Atomic kotlinx.serialization JSON persistence for task queues (`filesDir/task_queues.json`).
 * Replaces Room per project dependency policy (no Room/KSP/KAPT plugins).
 * Never stores API keys, tokens, OTPs, or sensitive notification contents.
 */
object QueueJsonStore {
    private const val FILE_NAME = "task_queues.json"
    private const val TMP_SUFFIX = ".tmp"
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(context: Context): TaskQueueRecord? = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.isFile) return null
        runCatching {
            val raw = file.readText()
            if (raw.isBlank()) null else json.decodeFromString<TaskQueueRecord>(raw)
        }.getOrNull()
    }

    fun save(context: Context, record: TaskQueueRecord): Boolean = synchronized(lock) {
        val dir = context.applicationContext.filesDir
        val target = File(dir, FILE_NAME)
        val tmp = File(dir, "$FILE_NAME$TMP_SUFFIX")
        runCatching {
            val payload = json.encodeToString(record)
            tmp.writeText(payload)
            if (!tmp.renameTo(target)) {
                target.writeText(payload)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun clear(context: Context) = synchronized(lock) {
        runCatching {
            File(context.applicationContext.filesDir, FILE_NAME).delete()
            File(context.applicationContext.filesDir, "$FILE_NAME$TMP_SUFFIX").delete()
        }
    }
}
