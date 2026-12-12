package com.venomai.free.data.chat

import android.content.Context
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Serializable
data class LocalChatSession(
    val id: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val messages: List<TranscriptMessage> = emptyList(),
    val summary: String = ""
) {
    fun previewSnippet(): String {
        if (summary.isNotBlank()) {
            return if (summary.length > 96) summary.take(93) + "..." else summary
        }
        val lastText = messages.lastOrNull {
            (it.role == TranscriptRole.USER || it.role == TranscriptRole.VENOM) && it.text.isNotBlank()
        }?.text?.trim().orEmpty()
        return if (lastText.length > 90) lastText.take(87) + "..." else lastText.ifEmpty { "Empty session" }
    }

    fun compactLocalDigest(): String {
        if (summary.isNotBlank()) return summary.trim()
        val turns = messages.filter {
            (it.role == TranscriptRole.USER || it.role == TranscriptRole.VENOM) && it.text.isNotBlank()
        }
        if (turns.isEmpty()) return "No conversation messages"
        val picked = if (turns.size <= 3) {
            turns
        } else {
            listOf(turns.first()) + turns.takeLast(2)
        }
        return picked.joinToString(" | ") { m ->
            val who = if (m.role == TranscriptRole.USER) "User" else "AI"
            "$who: ${m.text.replace(Regex("\\s+"), " ").trim().take(95)}"
        }
    }
}

/**
 * 100% local on-device Chat Session History store saved inside app internal storage
 * (filesDir/venom_chat_sessions_v1.json). Zero cloud sync required; survives app restarts.
 * Supports automatic summaries, cross-session recall digests, and full-text past session search.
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
        explicitTitle: String? = null,
        explicitSummary: String? = null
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
        val resolvedSummary = when {
            !explicitSummary.isNullOrBlank() -> explicitSummary.trim().take(360)
            existing != null -> existing.summary
            else -> ""
        }

        val updatedSession = LocalChatSession(
            id = sessionId,
            title = resolvedTitle,
            createdAtMs = existing?.createdAtMs ?: (messages.firstOrNull()?.timestampMs ?: now),
            updatedAtMs = messages.lastOrNull()?.timestampMs ?: now,
            messages = messages,
            summary = resolvedSummary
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
    fun updateSessionSummary(sessionId: String, summary: String): List<LocalChatSession> {
        val clean = summary.trim().take(360)
        if (clean.isEmpty()) return loadAllSessions()
        val current = loadAllSessions()
        var changed = false
        val updated = current.map { session ->
            if (session.id == sessionId) {
                changed = true
                session.copy(summary = clean)
            } else {
                session
            }
        }
        if (changed) persistList(updated)
        return updated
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

    /**
     * Builds a compact cross-session digest of previous sessions (newest first, excluding the active
     * session) so Venom AI always remembers what happened across earlier conversations.
     */
    @Synchronized
    fun buildCrossSessionDigest(
        activeSessionId: String,
        maxSessions: Int = 18,
        maxChars: Int = 4500
    ): String {
        val pastSessions = loadAllSessions()
            .filter { it.id != activeSessionId && it.messages.isNotEmpty() }
            .take(maxSessions)
        if (pastSessions.isEmpty()) return ""

        val dateFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
        val sb = StringBuilder()
        for (session in pastSessions) {
            val whenStr = if (session.updatedAtMs > 0L) dateFmt.format(Date(session.updatedAtMs)) else "Past"
            val userTurnCount = session.messages.count { it.role == TranscriptRole.USER && it.text.isNotBlank() }
            val line = "- [$whenStr] \"${session.title}\" ($userTurnCount user msgs): ${session.compactLocalDigest()}\n"
            if (sb.length + line.length > maxChars) break
            sb.append(line)
        }
        return sb.toString().trim()
    }

    /**
     * Searches across ALL saved local sessions (up to MAX_SESSIONS) by keyword/topic and returns
     * matching session titles, timestamps, and surrounding User/Assistant dialogue turns.
     * Passing blank or "recent"/"all" returns an overview of the latest sessions.
     */
    @Synchronized
    fun searchPastSessions(query: String, maxMatches: Int = 6): String {
        val sessions = loadAllSessions().filter { it.messages.isNotEmpty() }
        if (sessions.isEmpty()) return "No saved past sessions found on this device yet."

        val dateFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
        val cleanQuery = query.trim()
        val isRecentBrowse = cleanQuery.isBlank() ||
            cleanQuery.equals("recent", ignoreCase = true) ||
            cleanQuery.equals("all", ignoreCase = true) ||
            cleanQuery.equals("latest", ignoreCase = true)

        if (isRecentBrowse) {
            val sb = StringBuilder("Recent saved sessions (${sessions.size} total):\n")
            sessions.take(maxMatches.coerceIn(1, 15)).forEachIndexed { idx, session ->
                val whenStr = if (session.updatedAtMs > 0L) dateFmt.format(Date(session.updatedAtMs)) else "Unknown time"
                sb.append("${idx + 1}. [$whenStr] \"${session.title}\" (${session.messages.size} msgs)\n")
                sb.append("   Summary: ${session.compactLocalDigest()}\n")
            }
            return sb.toString().trim()
        }

        val tokens = cleanQuery.lowercase(Locale.ENGLISH)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }
            .distinct()

        data class SessionHit(
            val session: LocalChatSession,
            val score: Int,
            val matchedMessageIndices: List<Int>
        )

        val hits = sessions.mapNotNull { session ->
            val titleLower = session.title.lowercase(Locale.ENGLISH)
            val summaryLower = session.summary.lowercase(Locale.ENGLISH)
            var score = 0
            if (titleLower.contains(cleanQuery, ignoreCase = true)) score += 10
            if (summaryLower.contains(cleanQuery, ignoreCase = true)) score += 8
            tokens.forEach { tok ->
                if (titleLower.contains(tok)) score += 3
                if (summaryLower.contains(tok)) score += 3
            }

            val matchedIndices = mutableListOf<Int>()
            session.messages.forEachIndexed { idx, msg ->
                if (msg.role != TranscriptRole.USER && msg.role != TranscriptRole.VENOM) return@forEachIndexed
                val textLower = msg.text.lowercase(Locale.ENGLISH)
                var msgScore = 0
                if (textLower.contains(cleanQuery, ignoreCase = true)) msgScore += 8
                tokens.forEach { tok -> if (textLower.contains(tok)) msgScore += 2 }
                if (msgScore > 0) {
                    score += msgScore
                    matchedIndices.add(idx)
                }
            }
            if (score > 0) SessionHit(session, score, matchedIndices) else null
        }.sortedWith(compareByDescending<SessionHit> { it.score }.thenByDescending { it.session.updatedAtMs })
            .take(maxMatches.coerceIn(1, 10))

        if (hits.isEmpty()) {
            return "No past session matched '$cleanQuery'. Total saved sessions: ${sessions.size}."
        }

        val sb = StringBuilder("Found ${hits.size} matching past session(s) for '$cleanQuery':\n")
        hits.forEachIndexed { idx, hit ->
            val s = hit.session
            val whenStr = if (s.updatedAtMs > 0L) dateFmt.format(Date(s.updatedAtMs)) else "Past"
            sb.append("\n${idx + 1}. [$whenStr] \"${s.title}\"\n")
            if (s.summary.isNotBlank()) {
                sb.append("   Summary: ${s.summary}\n")
            }
            val windowIndices = linkedSetOf<Int>()
            hit.matchedMessageIndices.take(4).forEach { mIdx ->
                if (mIdx - 1 >= 0) windowIndices.add(mIdx - 1)
                windowIndices.add(mIdx)
                if (mIdx + 1 < s.messages.size) windowIndices.add(mIdx + 1)
            }
            val snippetMsgs = if (windowIndices.isNotEmpty()) {
                windowIndices.sorted().take(8).map { s.messages[it] }
            } else {
                s.messages.takeLast(4)
            }
            snippetMsgs.forEach { m ->
                if (m.role == TranscriptRole.USER || m.role == TranscriptRole.VENOM) {
                    val who = if (m.role == TranscriptRole.USER) "User" else "Venom"
                    sb.append("   - $who: ${m.text.replace(Regex("\\s+"), " ").trim().take(260)}\n")
                }
            }
        }
        return sb.toString().trim().take(5500)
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
