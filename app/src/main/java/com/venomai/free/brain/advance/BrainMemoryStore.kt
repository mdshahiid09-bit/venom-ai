package com.venomai.free.brain.advance

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

class BrainMemoryStore(
    private val prefs: SharedPreferences? = null
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var snapshot: BrainMemorySnapshot = loadFromPrefs()

    @Volatile
    private var cachedConfig: AdvanceBrainConfig = loadConfigFromPrefs()

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    fun current(): BrainMemorySnapshot = snapshot

    fun loadConfig(): AdvanceBrainConfig = cachedConfig

    fun saveConfig(config: AdvanceBrainConfig) {
        val clamped = config.copy(
            silenceIntervalSeconds = config.silenceIntervalSeconds.coerceIn(
                AdvanceBrainConfig.MIN_SILENCE_INTERVAL_SECONDS,
                AdvanceBrainConfig.MAX_SILENCE_INTERVAL_SECONDS
            )
        )
        cachedConfig = clamped
        val p = prefs ?: return
        runCatching {
            p.edit().putString(KEY_CONFIG, json.encodeToString(clamped)).apply()
        }
    }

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

    fun exportJsonl(): String {
        val lines = mutableListOf<String>()
        snapshot.habits.forEach { h ->
            lines += buildJsonObject {
                put("layer", "habit")
                put("id", h.id)
                put("category", h.category)
                put("summary", h.summary)
                put("confidence", h.confidence)
                put("lastObservedAtMs", h.lastObservedAtMs)
            }.toString()
        }
        snapshot.ongoingTopics.forEach { t ->
            lines += buildJsonObject {
                put("layer", "ongoing_topic")
                put("id", t.id)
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
            put("lastFeedbackAtMs", snapshot.engagement.lastFeedbackAtMs)
        }.toString()
        lines += buildJsonObject {
            put("layer", "style_profile")
            put("preferredVibe", snapshot.styleProfile.preferredVibe)
            put("humorLevel", snapshot.styleProfile.humorLevel)
            put("warmthLevel", snapshot.styleProfile.warmthLevel)
            put("prefersShortReplies", snapshot.styleProfile.prefersShortReplies)
            put("updatedAtMs", snapshot.styleProfile.updatedAtMs)
        }.toString()
        return lines.joinToString("\n")
    }

    fun importJsonl(raw: String, replaceExisting: Boolean = false): Int {
        var habits = if (replaceExisting) mutableListOf() else snapshot.habits.toMutableList()
        var topics = if (replaceExisting) mutableListOf() else snapshot.ongoingTopics.toMutableList()
        var engagement = if (replaceExisting) EngagementStats() else snapshot.engagement
        var style = if (replaceExisting) StyleProfile() else snapshot.styleProfile
        var imported = 0
        val nowMs = System.currentTimeMillis()

        raw.lineSequence().forEachIndexed { idx, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEachIndexed
            val obj = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull()
                ?: return@forEachIndexed
            val layer = obj["layer"]?.jsonPrimitive?.contentOrNull ?: return@forEachIndexed
            when (layer) {
                "habit" -> {
                    val summary = obj["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (summary.isEmpty()) return@forEachIndexed
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: "imp_h_${idx}_${summary.hashCode()}"
                    val entry = HabitEntry(
                        id = id,
                        category = obj["category"]?.jsonPrimitive?.contentOrNull?.ifBlank { "general" } ?: "general",
                        summary = summary,
                        confidence = (obj["confidence"]?.jsonPrimitive?.floatOrNull ?: 0.6f).coerceIn(0f, 1f),
                        lastObservedAtMs = obj["lastObservedAtMs"]?.jsonPrimitive?.longOrNull ?: nowMs
                    )
                    habits = (habits.filterNot { it.id == entry.id } + entry).toMutableList()
                    imported++
                }
                "ongoing_topic" -> {
                    val topicText = obj["topic"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (topicText.isEmpty()) return@forEachIndexed
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: "imp_t_${idx}_${topicText.hashCode()}"
                    val entry = OngoingTopic(
                        id = id,
                        topic = topicText,
                        status = obj["status"]?.jsonPrimitive?.contentOrNull?.ifBlank { "open" } ?: "open",
                        updatedAtMs = obj["updatedAtMs"]?.jsonPrimitive?.longOrNull ?: nowMs
                    )
                    topics = (topics.filterNot { it.id == entry.id } + entry).toMutableList()
                    imported++
                }
                "engagement" -> {
                    engagement = EngagementStats(
                        score = (obj["score"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(-10, 50),
                        engagedCount = (obj["engagedCount"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0),
                        ignoredCount = (obj["ignoredCount"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0),
                        lastFeedbackAtMs = obj["lastFeedbackAtMs"]?.jsonPrimitive?.longOrNull ?: nowMs
                    )
                    imported++
                }
                "style_profile" -> {
                    style = StyleProfile(
                        preferredVibe = obj["preferredVibe"]?.jsonPrimitive?.contentOrNull?.ifBlank { "casual_hinglish" }
                            ?: "casual_hinglish",
                        humorLevel = (obj["humorLevel"]?.jsonPrimitive?.intOrNull ?: 2).coerceIn(0, 5),
                        warmthLevel = (obj["warmthLevel"]?.jsonPrimitive?.intOrNull ?: 2).coerceIn(0, 5),
                        prefersShortReplies = obj["prefersShortReplies"]?.jsonPrimitive?.booleanOrNull ?: true,
                        updatedAtMs = obj["updatedAtMs"]?.jsonPrimitive?.longOrNull ?: nowMs
                    )
                    imported++
                }
            }
        }

        if (imported > 0 || replaceExisting) {
            snapshot = BrainMemorySnapshot(
                habits = habits.sortedByDescending { it.lastObservedAtMs }.take(MAX_HABITS),
                ongoingTopics = topics.sortedByDescending { it.updatedAtMs }.take(MAX_TOPICS),
                engagement = engagement,
                styleProfile = style
            )
            persist()
        }
        return imported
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

    private fun loadConfigFromPrefs(): AdvanceBrainConfig {
        val raw = prefs?.getString(KEY_CONFIG, null) ?: return AdvanceBrainConfig()
        return runCatching { json.decodeFromString<AdvanceBrainConfig>(raw) }
            .getOrDefault(AdvanceBrainConfig())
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
        private const val KEY_CONFIG = "advance_brain_config_v1"
        private const val MAX_HABITS = 50
        private const val MAX_TOPICS = 30
    }
}
