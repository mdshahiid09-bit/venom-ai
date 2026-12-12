package com.venomai.free.data.chat

import android.content.Context
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class LocalChatSession(
    val id: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val messages: List<TranscriptMessage> = emptyList()
) {
    fun previewSnippet(): String {
        val lastText = messages.lastOrNull {
            (it.role == TranscriptRole.USER || it.role == TranscriptRole.VENOM) && it.text.isNotBlank()
        }?.text?.trim().orEmpty()
        return if (lastText.length > 90) lastText.take(87) + "..." else lastText.ifEmpty { "Empty session" }
    }
}

/**
 * 100% local on-device Chat Session History store saved inside app internal storage
 * (filesDir/venom_chat_sessions_v1.json). Zero cloud sync required; survives app restarts.
 */
class ChatSessionHistoryStore(context: Context) {
    private val appContext = context.applicationContext
    private val storageFile = File(appContext.filesDir, FILE_NAME)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun getActiveSessionId(): String {
        val existing = prefs.getString(KEY_ACTIVE_SESSION_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val fresh = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_ACTIVE_SESSION_ID, fresh).apply()
        return fresh
    }

    fun setActiveSessionId(sessionId: String) {
        prefs.edit().putString(KEY_ACTIVE_SESSION_ID, sessionId).apply()
    }

    @Synchronized
    fun loadAllSessions(): List<LocalChatSession> {
        if (!storageFile.exists()) return emptyList()
        return try {
            val raw = storageFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return emptyList()
            json.decodeFromString<List<LocalChatSession>>(raw)
                .sortedByDescending { it.updatedAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun getSession(sessionId: String): LocalChatSession? =
        loadAllSessions().firstOrNull { it.id == sessionId }

    @Synchronized
    fun saveOrUpdateSession(
        sessionId: String,
        messages: List<TranscriptMessage>,
        explicitTitle: String? = null
    ): List<LocalChatSession> {
        if (messages.isEmpty()) return loadAllSessions()
        val now = System.currentTimeMillis()
        val current = loadAllSessions().toMutableList()
        val existingIdx = current.indexOfFirst { it.id == sessionId }
        val existing = if (existingIdx >= 0) current[existingIdx] else null

        val resolvedTitle = when {
            !explicitTitle.isNullOrBlank() -> explicitTitle.trim().take(60)
            existing != null && existing.title.isNotBlank() && existing.title != DEFAULT_TITLE -> existing.title
            else -> deriveAutoTitle(messages)
        }

        val updatedSession = LocalChatSession(
            id = sessionId,
            title = resolvedTitle,
            createdAtMs = existing?.createdAtMs ?: (messages.firstOrNull()?.timestampMs ?: now),
            updatedAtMs = messages.lastOrNull()?.timestampMs ?: now,
            messages = messages
        )

        if (existingIdx >= 0) {
            current[existingIdx] = updatedSession
        } else {
            current.add(0, updatedSession)
        }

        val sorted = current.sortedByDescending { it.updatedAtMs }.take(MAX_SESSIONS)
        persistList(sorted)
        return sorted
    }

    @Synchronized
    fun renameSession(sessionId: String, newTitle: String): List<LocalChatSession> {
        val clean = newTitle.trim().take(60)
        if (clean.isEmpty()) return loadAllSessions()
        val updated = loadAllSessions().map {
            if (it.id == sessionId) it.copy(title = clean) else it
        }
        persistList(updated)
        return updated
    }

    @Synchronized
    fun deleteSession(sessionId: String): List<LocalChatSession> {
        val updated = loadAllSessions().filterNot { it.id == sessionId }
        persistList(updated)
        return updated
    }

    private fun persistList(list: List<LocalChatSession>) {
        runCatching {
            val tmp = File(appContext.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(list), Charsets.UTF_8)
            if (!tmp.renameTo(storageFile)) {
                storageFile.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val FILE_NAME = "venom_chat_sessions_v1.json"
        private const val PREFS_NAME = "venom_chat_sessions_prefs"
        private const val KEY_ACTIVE_SESSION_ID = "active_session_id"
        private const val DEFAULT_TITLE = "New Chat Session"
        private const val MAX_SESSIONS = 100

        fun deriveAutoTitle(messages: List<TranscriptMessage>): String {
            val firstUser = messages.firstOrNull {
                it.role == TranscriptRole.USER && it.text.isNotBlank()
            }?.text?.trim()
                ?: messages.firstOrNull { it.text.isNotBlank() }?.text?.trim()
                ?: return DEFAULT_TITLE

            val singleLine = firstUser.replace(Regex("\\s+"), " ").trim()
            return if (singleLine.length > 44) singleLine.take(41) + "..." else singleLine
        }
    }
}
