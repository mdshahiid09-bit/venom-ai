package com.venomai.free.brain

import com.venomai.free.cursor.ScreenPerceptionSnapshot

/**
 * Pure-JVM Smart 4-Layer Context Window Manager for Venom AI.
 *
 * Keeps tight-TPM Gemini Live prompts strictly under budget (`< 18,000` chars) while:
 * 1. Layer 1 (Protected Core Slot): NEVER truncates core identity, honesty directive,
 *    live cursor rules (Normal + GF Mode), or safety guardrails.
 * 2. Layer 2 (Sliding Window + Auto-Summary): Keeps last 6–8 live turns verbatim and
 *    compresses older turns into a crisp 2–3 line rolling summary.
 * 3. Layer 3 (Active-Only Screen & Action Memory): Injects ONLY the latest
 *    `ScreenPerceptionSnapshot` + last 3–5 verified cursor steps (drops stale frames).
 * 4. Layer 4 (On-Demand Local Memory Hint): Surfaces compact local-memory pointers
 *    without stuffing raw database dumps into the live prompt.
 */
data class ContextTurn(
    val role: String,
    val text: String,
    val timestampMs: Long = 0L
)

data class VerifiedActionMemory(
    val stepNumber: Int,
    val summary: String,
    val ok: Boolean
) {
    fun format(): String = "$stepNumber. ${summary.take(64)} [${if (ok) "OK" else "FAIL"}]"
}

data class SmartContextPayload(
    val fullPrompt: String,
    val protectedCoreIntact: Boolean,
    val retainedTurnCount: Int,
    val summarizedTurnCount: Int,
    val retainedActionCount: Int,
    val totalChars: Int
)

class SmartContextWindowManager(
    private val maxTotalChars: Int = DEFAULT_MAX_COMPACT_CHARS,
    private val maxRecentTurns: Int = DEFAULT_MAX_RECENT_TURNS,
    private val maxRecentActions: Int = DEFAULT_MAX_RECENT_ACTIONS,
    private val maxSummaryLines: Int = 3
) {
    private val turns = ArrayList<ContextTurn>()
    private val verifiedActions = ArrayList<VerifiedActionMemory>()
    private var rollingSummaryLines: List<String> = emptyList()

    @Volatile
    private var latestSnapshot: ScreenPerceptionSnapshot? = null

    fun recordTurn(role: String, text: String, timestampMs: Long = 0L) {
        val clean = text.trim()
        if (clean.isBlank()) return
        turns.add(ContextTurn(role = role.trim(), text = clean, timestampMs = timestampMs))
        compactOldTurnsIfNeeded()
    }

    fun recordVerifiedAction(summary: String, ok: Boolean) {
        val nextStep = (verifiedActions.lastOrNull()?.stepNumber ?: 0) + 1
        verifiedActions.add(VerifiedActionMemory(stepNumber = nextStep, summary = summary.trim(), ok = ok))
        while (verifiedActions.size > maxRecentActions) {
            verifiedActions.removeAt(0)
        }
    }

    fun updateLatestScreenSnapshot(snapshot: ScreenPerceptionSnapshot?) {
        latestSnapshot = snapshot
    }

    fun clearSession() {
        turns.clear()
        verifiedActions.clear()
        rollingSummaryLines = emptyList()
        latestSnapshot = null
    }

    fun buildPrompt(
        protectedCore: String,
        onDemandMemoryHint: String = ""
    ): SmartContextPayload {
        val protectedBlock = protectedCore.trim()
        val sections = ArrayList<String>(5)
        sections.add(protectedBlock)

        var budgetRemaining = (maxTotalChars - protectedBlock.length - 32).coerceAtLeast(0)

        // Layer 3a: Latest active screen snapshot ONLY (never stale history).
        val snapText = latestSnapshot?.toCompactPromptSummary(maxChars = minOf(1800, budgetRemaining / 2))
            .orEmpty()
        if (snapText.isNotBlank() && snapText.length <= budgetRemaining) {
            sections.add(snapText)
            budgetRemaining -= snapText.length + 2
        }

        // Layer 3b: Last 3–5 verified cursor actions.
        val actionsBlock = if (verifiedActions.isNotEmpty()) {
            "RECENT_ACTIONS:\n" + verifiedActions.joinToString("\n") { it.format() }
        } else {
            ""
        }
        if (actionsBlock.isNotBlank() && actionsBlock.length <= budgetRemaining) {
            sections.add(actionsBlock)
            budgetRemaining -= actionsBlock.length + 2
        }

        // Layer 4: On-demand local persistent memory hint (compact pointer only).
        val memoryHint = onDemandMemoryHint.trim().take(360)
        if (memoryHint.isNotBlank() && memoryHint.length + 14 <= budgetRemaining) {
            val block = "LOCAL_MEMORY:\n$memoryHint"
            sections.add(block)
            budgetRemaining -= block.length + 2
        }

        // Layer 2a: Rolling summary of older compressed turns.
        val summaryBlock = if (rollingSummaryLines.isNotEmpty()) {
            "PRIOR_SUMMARY:\n" + rollingSummaryLines.joinToString("\n")
        } else {
            ""
        }
        if (summaryBlock.isNotBlank() && summaryBlock.length <= budgetRemaining) {
            sections.add(summaryBlock)
            budgetRemaining -= summaryBlock.length + 2
        }

        // Layer 2b: Recent verbatim turns (most recent kept first if budget tight).
        val includedTurns = ArrayList<String>()
        var usedTurnChars = 0
        for (turn in turns.asReversed()) {
            val line = "${turn.role}: ${turn.text.take(260)}"
            if (usedTurnChars + line.length + 1 > budgetRemaining) break
            includedTurns.add(0, line)
            usedTurnChars += line.length + 1
        }
        if (includedTurns.isNotEmpty()) {
            sections.add("RECENT_TURNS:\n" + includedTurns.joinToString("\n"))
        }

        val combined = sections.joinToString("\n\n")
        return SmartContextPayload(
            fullPrompt = combined,
            protectedCoreIntact = combined.startsWith(protectedBlock),
            retainedTurnCount = includedTurns.size,
            summarizedTurnCount = rollingSummaryLines.size,
            retainedActionCount = verifiedActions.size,
            totalChars = combined.length
        )
    }

    private fun compactOldTurnsIfNeeded() {
        while (turns.size > maxRecentTurns) {
            val evicted = turns.removeAt(0)
            val snippet = "${evicted.role}: ${evicted.text.replace('\n', ' ').take(90)}"
            val nextLines = (rollingSummaryLines + snippet).takeLast(maxSummaryLines)
            rollingSummaryLines = nextLines
        }
    }

    companion object {
        const val DEFAULT_MAX_COMPACT_CHARS = 17_800
        const val DEFAULT_MAX_RECENT_TURNS = 8
        const val DEFAULT_MAX_RECENT_ACTIONS = 5
    }
}
