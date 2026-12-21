package com.venomai.free.data.memory

import kotlinx.serialization.Serializable

@Serializable
enum class SessionMode(val badgeLabel: String) {
    LIVE_VOICE("Voice"),
    WAKE_WORD("Wake"),
    CHAT("Chat")
}

@Serializable
data class SessionTurn(
    val role: String, // "USER" or "VENOM"
    val text: String,
    val timestampMs: Long
)

@Serializable
data class PersistentSessionRecord(
    val sessionId: String,
    val accountKey: String,
    val mode: SessionMode,
    val startedAtMs: Long,
    val endedAtMs: Long = 0L,
    val title: String = "New Session",
    val turns: List<SessionTurn> = emptyList(),
    val rollingSummary: String = "",
    val keyFacts: List<String> = emptyList(),
    val isPinned: Boolean = false
) {
    fun effectiveEndMs(): Long = if (endedAtMs > 0L) endedAtMs else (turns.lastOrNull()?.timestampMs ?: startedAtMs)

    fun previewSummary(): String {
        if (rollingSummary.isNotBlank()) {
            return if (rollingSummary.length > 140) rollingSummary.take(137) + "..." else rollingSummary
        }
        val firstUser = turns.firstOrNull { it.role == "USER" && it.text.isNotBlank() }?.text?.trim().orEmpty()
        return when {
            firstUser.isBlank() -> "No conversation content yet."
            firstUser.length > 120 -> firstUser.take(117) + "..."
            else -> firstUser
        }
    }
}

@Serializable
data class PinnedFactRecord(
    val id: String,
    val accountKey: String,
    val text: String,
    val createdAtMs: Long
)

@Serializable
data class SessionMemoryState(
    val sessions: List<PersistentSessionRecord> = emptyList(),
    val pinnedCoreFacts: List<PinnedFactRecord> = emptyList()
)

data class SessionSearchHit(
    val sessionId: String,
    val title: String,
    val mode: SessionMode,
    val startedAtMs: Long,
    val summary: String,
    val matchedSnippet: String,
    val isPinned: Boolean,
    val score: Int
)
