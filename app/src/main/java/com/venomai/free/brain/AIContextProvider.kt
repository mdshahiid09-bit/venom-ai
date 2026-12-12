package com.venomai.free.brain

import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.MemoryCategories
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.storage.MemoryStore
import java.util.Locale

class AIContextProvider(
    private val memoryStore: MemoryStore
) {
    /**
     * Retrieves the most relevant saved memories for the current user input and intent
     * using token overlap + Important/Personal priority, respecting memory pause controls
     * and never duplicating MemoryStore.
     */
    fun getRelevantMemories(
        input: String,
        intent: AIIntent,
        limit: Int = DEFAULT_MEMORY_LIMIT,
        memoryPaused: Boolean = false
    ): List<MemoryEntry> {
        if (memoryPaused) return emptyList()
        return selectRelevantMemories(
            allMemories = memoryStore.all(),
            input = input,
            intent = intent,
            memoryPaused = false,
            limit = limit
        )
    }

    fun buildContextDigest(
        intent: AIIntent,
        relevantMemories: List<MemoryEntry>,
        recentContext: List<String>,
        planTier: String = "FREE",
        modeLabel: String = "LIVE_VOICE"
    ): String {
        val boundedHistory = assembleBoundedContext(recentContext)
        return buildString {
            append("[Brain Intent: ").append(intent.type.name)
            append(" | Confidence: ").append(String.format(Locale.US, "%.2f", intent.confidence))
            append(" | Strategy: ").append(intent.strategy.name)
            append(" | Mode: ").append(modeLabel)
            append(" | Plan: ").append(planTier).append("]")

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
            if (boundedHistory.isNotEmpty() && intent.type == IntentType.FOLLOW_UP_QUESTION) {
                append("\nImmediate Previous Turn: ").append(boundedHistory.last())
            }
        }
    }

    companion object {
        const val DEFAULT_MEMORY_LIMIT: Int = 12
        const val MAX_CONTEXT_TURNS: Int = 60
        const val MAX_CONTEXT_CHARS: Int = 18000

        /**
         * Pure, testable memory relevance selector that enforces memory pause,
         * filters protected identity override attempts, and ranks by token overlap + priority.
         */
        fun selectRelevantMemories(
            allMemories: List<MemoryEntry>,
            input: String,
            intent: AIIntent,
            memoryPaused: Boolean = false,
            limit: Int = DEFAULT_MEMORY_LIMIT
        ): List<MemoryEntry> {
            if (memoryPaused || allMemories.isEmpty() || limit <= 0) return emptyList()

            val safeMemories = allMemories.filterNot {
                DeveloperIdentity.isProtectedIdentityOverrideAttempt(it.text)
            }
            if (safeMemories.isEmpty()) return emptyList()

            val queryTokens = tokenize(input)
            val entityTokens = intent.entities.values.flatMap { tokenize(it) }.toSet()
            val targetTokens = queryTokens + entityTokens

            return safeMemories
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

        /**
         * Enforces bounded conversation context size (max turns & max total characters)
         * so unbounded history is never injected into AI requests.
         */
        fun assembleBoundedContext(
            recentContext: List<String>,
            maxTurns: Int = MAX_CONTEXT_TURNS,
            maxTotalChars: Int = MAX_CONTEXT_CHARS
        ): List<String> {
            if (recentContext.isEmpty() || maxTurns <= 0 || maxTotalChars <= 0) return emptyList()
            val tail = recentContext
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .takeLast(maxTurns)
            val selected = ArrayDeque<String>()
            var totalChars = 0
            for (i in tail.indices.reversed()) {
                val item = tail[i]
                if (totalChars + item.length > maxTotalChars && selected.isNotEmpty()) {
                    break
                }
                val clipped = if (item.length > maxTotalChars) item.take(maxTotalChars) else item
                selected.addFirst(clipped)
                totalChars += clipped.length
            }
            return selected.toList()
        }

        private fun tokenize(text: String): Set<String> {
            return text.lowercase(Locale.ENGLISH)
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 2 }
                .toSet()
        }
    }
}
