package com.venomai.free.brain.advance

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Local privacy-first persistence for Advance Venom Brain's 4-layer self-learning state:
 * - Layer 1: HabitEntry list
 * - Layer 2: OngoingTopic tracker
 * - Layer 3: EngagementStats (+1 engaged / -1 ignored)
 * - Layer 4: StyleProfile (vibe mirroring)
 *
 * Includes optional 1-tap JSONL dataset export for Admin fine-tuning workflows.
 */
class BrainMemoryStore(
    private val prefs: SharedPreferences? = null
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var snapshot: BrainMemorySnapshot = loadFromPrefs()

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    fun current(): BrainMemorySnapshot = snapshot

    fun recordHabit(habit: HabitEntry) {
        val updatedHabits = (snapshot.habits.filterNot { it.id == habit.id } + habit)
            .sortedByDescending { it.lastObservedAtMs }
            .take(MAX_HABITS)
        snapshot = snapshot.copy(habits = updatedHabits)
        persist()
    }

    fun upsertOngoingTopic(topic: OngoingTopic) {
        val updatedTopics = (snapshot.ongoingTopics.filterNot { it.id == topic.id } + topic)
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_TOPICS)
        snapshot = snapshot.copy(ongoingTopics = updatedTopics)
        persist()
    }

    fun resolveTopic(topicId: String, nowMs: Long = System.currentTimeMillis()) {
        val updatedTopics = snapshot.ongoingTopics.map {
            if (it.id == topicId) it.copy(status = "resolved", updatedAtMs = nowMs) else it
        }
        snapshot = snapshot.copy(ongoingTopics = updatedTopics)
        persist()
    }

    /**
     * Layer 3 Reinforcement Engagement Score:
     * +1 when user responds/engages with proactive speech, -1 when ignored/dismissed.
     */
    fun recordEngagement(engaged: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val cur = snapshot.engagement
        val next = if (engaged) {
            cur.copy(
                score = (cur.score + 1).coerceIn(-10, 50),
                engagedCount = cur.engagedCount + 1,
                lastFeedbackAtMs = nowMs
            )
        } else {
            cur.copy(
                score = (cur.score - 1).coerceIn(-10, 50),
                ignoredCount = cur.ignoredCount + 1,
                lastFeedbackAtMs = nowMs
            )
        }
        snapshot = snapshot.copy(engagement = next)
        persist()
    }

    fun updateStyleProfile(profile: StyleProfile) {
        snapshot = snapshot.copy(styleProfile = profile)
        persist()
    }

    /**
     * Optional Admin 1-tap JSONL training dataset export (local-only, zero automatic upload).
     */
    fun exportJsonl(): String {
        val lines = mutableListOf<String>()
        snapshot.habits.forEach { h ->
            lines += buildJsonObject {
                put("layer", "habit")
                put("category", h.category)
                put("summary", h.summary)
                put("confidence", h.confidence)
                put("lastObservedAtMs", h.lastObservedAtMs)
            }.toString()
        }
        snapshot.ongoingTopics.forEach { t ->
            lines += buildJsonObject {
                put("layer", "ongoing_topic")
                put("topic", t.topic)
                put("status", t.status)
                put("updatedAtMs", t.updatedAtMs)
            }.toString()
        }
        lines += buildJsonObject {
            put("layer", "engagement")
            put("score", snapshot.engagement.score)
            put("engagedCount", snapshot.engagement.engagedCount)
            put("ignoredCount", snapshot.engagement.ignoredCount)
        }.toString()
        lines += buildJsonObject {
            put("layer", "style_profile")
            put("preferredVibe", snapshot.styleProfile.preferredVibe)
            put("humorLevel", snapshot.styleProfile.humorLevel)
            put("warmthLevel", snapshot.styleProfile.warmthLevel)
            put("prefersShortReplies", snapshot.styleProfile.prefersShortReplies)
        }.toString()
        return lines.joinToString("\n")
    }

    fun clearAll() {
        snapshot = BrainMemorySnapshot()
        persist()
    }

    private fun loadFromPrefs(): BrainMemorySnapshot {
        val raw = prefs?.getString(KEY_SNAPSHOT, null) ?: return BrainMemorySnapshot()
        return runCatching { json.decodeFromString<BrainMemorySnapshot>(raw) }
            .getOrDefault(BrainMemorySnapshot())
    }

    private fun persist() {
        val p = prefs ?: return
        runCatching {
            p.edit().putString(KEY_SNAPSHOT, json.encodeToString(snapshot)).apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "venom_advance_brain_memory"
        private const val KEY_SNAPSHOT = "brain_memory_snapshot_v1"
        private const val MAX_HABITS = 50
        private const val MAX_TOPICS = 30
    }
}
