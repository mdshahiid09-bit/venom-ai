package com.venomai.free.brain

import com.venomai.free.data.model.MemoryCategories
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.storage.MemoryStore
import java.util.Locale

class AIContextProvider(
    private val memoryStore: MemoryStore
) {
    /**
     * Retrieves the most relevant saved memories for the current user input and intent
     * using token overlap + Important/Personal priority, without duplicating MemoryStore.
     */
    fun getRelevantMemories(input: String, intent: AIIntent, limit: Int = 12): List<MemoryEntry> {
        val all = memoryStore.all()
        if (all.isEmpty()) return emptyList()

        val queryTokens = tokenize(input)
        val entityTokens = intent.entities.values.flatMap { tokenize(it) }.toSet()
        val targetTokens = queryTokens + entityTokens

        return all
            .map { entry ->
                val entryTokens = tokenize(entry.text) + tokenize(entry.category)
                var score = 0
                score += entryTokens.count { it in targetTokens } * 20
                if (entry.category.equals(MemoryCategories.IMPORTANT, ignoreCase = true)) score += 12
                if (entry.category.equals(MemoryCategories.PERSONAL, ignoreCase = true)) score += 10
                if (intent.type == IntentType.MEMORY_RECALL || intent.type == IntentType.PERSONAL_QUERY) {
                    score += 15
                }
                Pair(entry, score)
            }
            .sortedWith(
                compareByDescending<Pair<MemoryEntry, Int>> { it.second }
                    .thenByDescending { it.first.effectiveUpdatedAt }
            )
            .take(limit)
            .map { it.first }
    }

    fun buildContextDigest(
        intent: AIIntent,
        relevantMemories: List<MemoryEntry>,
        recentContext: List<String>
    ): String {
        return buildString {
            append("[Brain Intent: ").append(intent.type.name)
            append(" | Confidence: ").append(String.format(Locale.US, "%.2f", intent.confidence))
            append(" | Strategy: ").append(intent.strategy.name).append("]")

            if (intent.isLowConfidence) {
                append("\nGuidance: Confidence is low — ask one brief clarifying question instead of guessing or executing a wrong action.")
            }
            if (intent.entities.isNotEmpty()) {
                val ent = intent.entities.entries.joinToString(", ") { "${it.key}=${it.value}" }
                append("\nEntities: ").append(ent)
            }
            if (relevantMemories.isNotEmpty()) {
                append("\nRelevant Memories: ")
                append(relevantMemories.take(5).joinToString(" ; ") { "[${it.category}] ${it.text}" })
            }
            if (recentContext.isNotEmpty() && intent.type == IntentType.FOLLOW_UP_QUESTION) {
                append("\nImmediate Previous Turn: ").append(recentContext.last())
            }
        }
    }

    private fun tokenize(text: String): Set<String> {
        return text.lowercase(Locale.ENGLISH)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .toSet()
    }
}
