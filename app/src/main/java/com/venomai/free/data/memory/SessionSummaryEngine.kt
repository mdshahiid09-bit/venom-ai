package com.venomai.free.data.memory

import java.util.Locale

/**
 * Pure-Kotlin live rolling & session-end summarizer with automatic deterministic fallback.
 * - Zero crash on empty/noisy input
 * - Redacts every output through [SessionSecretRedactor]
 * - Extracts durable preferences, decisions, and pending follow-ups offline & instantaneously
 */
object SessionSummaryEngine {

    private val FACT_SIGNAL_KEYWORDS = listOf(
        "prefer", "remember", "always", "never", "my name", "i am ", "i work",
        "i like", "i love", "i hate", "favorite", "favourite", "deadline", "todo",
        "remind", "plan to", "decided", "need to", "must ", "will finish",
        "yaad", "mera", "meri", "mujhe", "pasand", "kal ", "hamesha", "kabhi mat", "decision"
    )

    private val NOISE_PREFIXES = setOf(
        "hi", "hello", "hey", "hey venom", "ok", "okay", "hmm", "yes", "no", "haan", "theek hai", "thanks", "thank you"
    )

    fun buildDeterministicTitle(turns: List<SessionTurn>): String {
        val candidate = turns
            .filter { it.role == "USER" && it.text.isNotBlank() }
            .map { SessionSecretRedactor.redact(it.text.replace(Regex("\\s+"), " ").trim()) }
            .firstOrNull { line ->
                val lower = line.lowercase(Locale.ENGLISH).trimEnd('.', '!', '?')
                lower.length >= 4 && lower !in NOISE_PREFIXES
            }
            ?: turns.firstOrNull { it.text.isNotBlank() }?.text?.replace(Regex("\\s+"), " ")?.trim()
            ?: return "Empty Session"

        val safe = SessionSecretRedactor.redact(candidate)
        return if (safe.length <= 56) safe else safe.take(53).trimEnd() + "..."
    }

    fun buildDeterministicSummary(
        turns: List<SessionTurn>,
        previousSummary: String = ""
    ): String {
        val cleanTurns = turns
            .filter { it.text.isNotBlank() }
            .map { it.copy(text = SessionSecretRedactor.redact(it.text.replace(Regex("\\s+"), " ").trim())) }
        if (cleanTurns.isEmpty()) return SessionSecretRedactor.redact(previousSummary.trim()).take(320)

        val userTurns = cleanTurns.filter { it.role == "USER" }
        val venomTurns = cleanTurns.filter { it.role == "VENOM" }

        val opening = userTurns.firstOrNull()?.text?.take(110).orEmpty()
        val latestUser = if (userTurns.size > 1) userTurns.last().text.take(100) else ""
        val latestReply = venomTurns.lastOrNull()?.text?.take(110).orEmpty()

        val parts = buildList {
            if (opening.isNotBlank()) add("Topic: $opening")
            if (latestUser.isNotBlank() && !latestUser.equals(opening, ignoreCase = true)) {
                add("Latest ask: $latestUser")
            }
            if (latestReply.isNotBlank()) {
                add("Outcome: $latestReply")
            }
        }
        val combined = if (parts.isNotEmpty()) {
            parts.joinToString(" | ")
        } else {
            cleanTurns.takeLast(2).joinToString(" | ") { it.text.take(100) }
        }
        val redacted = SessionSecretRedactor.redact(combined)
        return if (redacted.length <= 320) redacted else redacted.take(317).trimEnd() + "..."
    }

    fun extractDeterministicKeyFacts(
        turns: List<SessionTurn>,
        existingFacts: List<String> = emptyList(),
        maxFacts: Int = 6
    ): List<String> {
        val out = linkedSetOf<String>()
        existingFacts.map { SessionSecretRedactor.redact(it.trim()) }
            .filter { it.length >= 6 }
            .forEach { out.add(it.take(140)) }

        for (turn in turns) {
            if (turn.role != "USER") continue
            val clean = SessionSecretRedactor.redact(turn.text.replace(Regex("\\s+"), " ").trim())
            if (clean.length < 8) continue
            val sentences = clean.split(Regex("(?<=[.!?])\\s+"))
            for (s in sentences) {
                val trimmed = s.trim()
                if (trimmed.length < 10) continue
                val lower = trimmed.lowercase(Locale.ENGLISH)
                if (FACT_SIGNAL_KEYWORDS.any { lower.contains(it) }) {
                    val clipped = if (trimmed.length <= 140) trimmed else trimmed.take(137).trimEnd() + "..."
                    if (out.none { it.equals(clipped, ignoreCase = true) }) {
                        out.add(clipped)
                    }
                    if (out.size >= maxFacts) return out.toList()
                }
            }
        }
        return out.take(maxFacts)
    }

    /**
     * Produces updated summary + key facts using an optional remote summarizer when available,
     * ALWAYS falling back cleanly to the deterministic local summarizer offline or on timeout.
     */
    suspend fun summarizeWithFallback(
        turns: List<SessionTurn>,
        previousSummary: String = "",
        existingFacts: List<String> = emptyList(),
        remoteSummarizer: (suspend (List<SessionTurn>) -> Pair<String, List<String>>?)? = null
    ): Pair<String, List<String>> {
        if (turns.isEmpty()) return "" to existingFacts
        val remote = runCatching { remoteSummarizer?.invoke(turns) }.getOrNull()
        val rawSummary = remote?.first?.takeIf { it.isNotBlank() }
            ?: buildDeterministicSummary(turns, previousSummary)
        val mergedFacts = buildList {
            remote?.second.orEmpty().forEach { add(SessionSecretRedactor.redact(it.trim()).take(140)) }
            extractDeterministicKeyFacts(turns, existingFacts).forEach { add(it) }
        }.filter { it.length >= 6 }
            .distinctBy { it.lowercase(Locale.ENGLISH) }
            .take(8)
        return SessionSecretRedactor.redact(rawSummary).take(320) to mergedFacts
    }
}
