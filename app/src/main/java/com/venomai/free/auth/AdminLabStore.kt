package com.venomai.free.auth

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class AdminLabConfig(
    val customLiveModelOverride: String = "",
    val customChatModelOverride: String = "",
    val verboseDebugLogging: Boolean = false
)

@Serializable
data class AdminRoadmapItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val note: String = "",
    val done: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * 100% local on-device store for Admin Experimental Lab settings and App Improvement Roadmap checklist.
 */
class AdminLabStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun loadConfig(): AdminLabConfig {
        val raw = prefs.getString(KEY_CONFIG, null).orEmpty()
        if (raw.isBlank()) return AdminLabConfig()
        return runCatching { json.decodeFromString<AdminLabConfig>(raw) }.getOrDefault(AdminLabConfig())
    }

    @Synchronized
    fun saveConfig(config: AdminLabConfig) {
        runCatching {
            prefs.edit().putString(KEY_CONFIG, json.encodeToString(config)).apply()
        }
    }

    @Synchronized
    fun loadRoadmap(): List<AdminRoadmapItem> {
        val raw = prefs.getString(KEY_ROADMAP, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<AdminRoadmapItem>>(raw) }
            .getOrDefault(emptyList())
            .sortedWith(compareBy<AdminRoadmapItem> { it.done }.thenByDescending { it.createdAtMs })
    }

    @Synchronized
    fun addRoadmapItem(title: String, note: String = ""): List<AdminRoadmapItem> {
        val cleanTitle = title.trim().take(160)
        if (cleanTitle.isEmpty()) return loadRoadmap()
        val current = loadRoadmap().toMutableList()
        current.add(
            0,
            AdminRoadmapItem(
                id = UUID.randomUUID().toString(),
                title = cleanTitle,
                note = note.trim().take(320),
                done = false,
                createdAtMs = System.currentTimeMillis()
            )
        )
        val trimmed = current.take(MAX_ROADMAP_ITEMS)
        persistRoadmap(trimmed)
        return trimmed
    }

    @Synchronized
    fun toggleRoadmapItem(id: String): List<AdminRoadmapItem> {
        val updated = loadRoadmap().map {
            if (it.id == id) it.copy(done = !it.done) else it
        }.sortedWith(compareBy<AdminRoadmapItem> { it.done }.thenByDescending { it.createdAtMs })
        persistRoadmap(updated)
        return updated
    }

    @Synchronized
    fun deleteRoadmapItem(id: String): List<AdminRoadmapItem> {
        val updated = loadRoadmap().filterNot { it.id == id }
        persistRoadmap(updated)
        return updated
    }

    private fun persistRoadmap(items: List<AdminRoadmapItem>) {
        runCatching {
            prefs.edit().putString(KEY_ROADMAP, json.encodeToString(items)).apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "venom_admin_lab_v1"
        private const val KEY_CONFIG = "admin_lab_config"
        private const val KEY_ROADMAP = "admin_roadmap_items"
        private const val MAX_ROADMAP_ITEMS = 100
    }
}
