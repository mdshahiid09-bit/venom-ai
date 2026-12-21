package com.venomai.free.data.memory

import com.venomai.free.data.model.PlanTier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure-JVM policy engine for Persistent Session Memory v2:
 * - Strict account isolation
 * - Plan-based retention (FREE: 7 days unpinned, pinned always kept; PRO/MAX/Admin: unlimited)
 * - Token-budgeted recall context builder (<= 1,800 chars ~450 tokens, safe for 65K-TPM Live budget)
 * - Ranked cross-session keyword search across title, summary, keyFacts, and transcript turns
 */
object SessionMemoryPolicy {

    const val FREE_RETENTION_DAYS = 7L
    const val DAY_MS = 86_400_000L
    const val FREE_RETENTION_MS = FREE_RETENTION_DAYS * DAY_MS
    const val RECALL_CONTEXT_MAX_CHARS = 1_800
    const val ROLLING_SUMMARY_TURN_INTERVAL = 6
    const val MAX_STORED_SESSIONS_PER_ACCOUNT = 250

    fun isUnlimitedHistory(tier: PlanTier, isAdminUnlimited: Boolean): Boolean =
        isAdminUnlimited || tier == PlanTier.PRO || tier == PlanTier.MAX

    fun retentionLabel(tier: PlanTier, isAdminUnlimited: Boolean): String =
        if (isUnlimitedHistory(tier, isAdminUnlimited)) "Unlimited history" else "7-day history (Free)"

    fun filterByAccount(
        sessions: List<PersistentSessionRecord>,
        accountKey: String
    ): List<PersistentSessionRecord> {
        if (accountKey.isBlank()) return emptyList()
        return sessions
            .filter { it.accountKey == accountKey }
            .sortedWith(compareByDescending<PersistentSessionRecord> { it.isPinned }.thenByDescending { it.effectiveEndMs() })
    }

    fun filterFactsByAccount(
        facts: List<PinnedFactRecord>,
        accountKey: String
    ): List<PinnedFactRecord> {
        if (accountKey.isBlank()) return emptyList()
        return facts
            .filter { it.accountKey == accountKey }
            .sortedByDescending { it.createdAtMs }
    }

    /**
     * Retains ALL pinned sessions across all tiers.
     * Unpinned sessions older than 7 days are pruned ONLY on FREE tier (non-admin).
     * Other accounts' sessions are left untouched during pruning for [accountKey].
     */
    fun pruneForRetention(
        sessions: List<PersistentSessionRecord>,
        accountKey: String,
        tier: PlanTier,
        isAdminUnlimited: Boolean,
        nowMs: Long
    ): List<PersistentSessionRecord> {
        if (isUnlimitedHistory(tier, isAdminUnlimited)) {
            val own = sessions.filter { it.accountKey == accountKey }
            val others = sessions.filter { it.accountKey != accountKey }
            val pinnedOwn = own.filter { it.isPinned }
            val unpinnedOwn = own.filterNot { it.isPinned }
                .sortedByDescending { it.effectiveEndMs() }
                .take(MAX_STORED_SESSIONS_PER_ACCOUNT)
            return others + pinnedOwn + unpinnedOwn
        }
        val cutoffMs = nowMs - FREE_RETENTION_MS
        return sessions.filter { session ->
            session.accountKey != accountKey ||
                session.isPinned ||
                session.effectiveEndMs() >= cutoffMs
        }
    }

    /**
     * Builds a strictly token-budgeted recall anchor in canonical priority order:
     * 1) [PINNED CORE FACTS]
     * 2) [RECENT SESSION RECAP]
     * 3) [ACTIVE SESSION ROLLING SUMMARY]
     * Every segment is scrubbed by [SessionSecretRedactor] before inclusion.
     */
    fun buildCompactRecallContext(
        pinnedCoreFacts: List<PinnedFactRecord>,
        sessions: List<PersistentSessionRecord>,
        accountKey: String,
        activeSessionId: String = "",
        activeSessionSummary: String = "",
        maxRecentSessions: Int = 5,
        maxChars: Int = RECALL_CONTEXT_MAX_CHARS
    ): String {
        val budget = maxChars.coerceAtLeast(160)
        val sb = StringBuilder()

        fun appendSection(block: String): Boolean {
            if (block.isBlank()) return true
            val sep = if (sb.isEmpty()) "" else "\n\n"
            val remaining = budget - sb.length - sep.length
            if (remaining <= 0) return false
            if (block.length <= remaining) {
                sb.append(sep).append(block)
                return true
            }
            if (remaining >= 24) {
                sb.append(sep).append(block.take(remaining - 3).trimEnd()).append("...")
            }
            return false
        }

        val facts = filterFactsByAccount(pinnedCoreFacts, accountKey)
            .map { SessionSecretRedactor.redact(it.text.trim()) }
            .filter { it.isNotBlank() }
        if (facts.isNotEmpty()) {
            val factBlock = buildString {
                append("[PINNED CORE FACTS]")
                facts.take(8).forEach { f -> append("\n- ").append(f.take(140)) }
            }
            appendSection(factBlock)
        }

        val recent = sessions
            .filter { it.accountKey == accountKey && it.sessionId != activeSessionId && it.turns.isNotEmpty() }
            .sortedByDescending { it.effectiveEndMs() }
            .take(maxRecentSessions.coerceIn(1, 5))

        if (recent.isNotEmpty() && sb.length < budget - 40) {
            val fmt = SimpleDateFormat("dd MMM", Locale.ENGLISH)
            val recapSb = StringBuilder("[RECENT SESSION RECAP]")
            for (s in recent) {
                val dateLabel = if (s.effectiveEndMs() > 0L) fmt.format(Date(s.effectiveEndMs())) else "Past"
                val safeTitle = SessionSecretRedactor.redact(s.title.trim()).take(48)
                val safeSummary = SessionSecretRedactor.redact(s.previewSummary().replace(Regex("\\s+"), " ").trim()).take(150)
                val line = "\n- [$dateLabel] $safeTitle: $safeSummary"
                if (sb.length + recapSb.length + line.length + 4 > budget) break
                recapSb.append(line)
            }
            if (recapSb.length > "[RECENT SESSION RECAP]".length) {
                appendSection(recapSb.toString())
            }
        }

        val cleanActive = SessionSecretRedactor.redact(activeSessionSummary.replace(Regex("\\s+"), " ").trim())
        if (cleanActive.isNotBlank() && sb.length < budget - 40) {
            appendSection("[ACTIVE SESSION ROLLING SUMMARY]\n${cleanActive.take(360)}")
        }

        return sb.toString().take(budget).trim()
    }

    fun searchSessions(
        sessions: List<PersistentSessionRecord>,
        accountKey: String,
        query: String,
        maxMatches: Int = 6
    ): List<SessionSearchHit> {
        val scoped = filterByAccount(sessions, accountKey).filter { it.turns.isNotEmpty() || it.rollingSummary.isNotBlank() }
        if (scoped.isEmpty()) return emptyList()

        val cleanQuery = query.trim()
        val isRecentBrowse = cleanQuery.isBlank() ||
            cleanQuery.equals("recent", ignoreCase = true) ||
            cleanQuery.equals("all", ignoreCase = true) ||
            cleanQuery.equals("latest", ignoreCase = true)

        if (isRecentBrowse) {
            return scoped.take(maxMatches.coerceIn(1, 15)).map { s ->
                SessionSearchHit(
                    sessionId = s.sessionId,
                    title = SessionSecretRedactor.redact(s.title),
                    mode = s.mode,
                    startedAtMs = s.startedAtMs,
                    summary = SessionSecretRedactor.redact(s.previewSummary()),
                    matchedSnippet = SessionSecretRedactor.redact(
                        s.turns.lastOrNull()?.text?.take(180).orEmpty()
                    ),
                    isPinned = s.isPinned,
                    score = if (s.isPinned) 100 else 50
                )
            }
        }

        val qLower = cleanQuery.lowercase(Locale.ENGLISH)
        val tokens = qLower.split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }
            .distinct()

        fun tokenMatches(haystack: String, tok: String): Boolean {
            return if (tok.length <= 3) {
                Regex("""(?<![\p{L}\p{N}])${Regex.escape(tok)}(?![\p{L}\p{N}])""").containsMatchIn(haystack)
            } else {
                haystack.contains(tok)
            }
        }

        return scoped.mapNotNull { s ->
            var score = 0
            val titleLower = s.title.lowercase(Locale.ENGLISH)
            val summaryLower = s.rollingSummary.lowercase(Locale.ENGLISH)
            if (titleLower.contains(qLower)) score += 12
            if (summaryLower.contains(qLower)) score += 10
            tokens.forEach { tok ->
                if (tokenMatches(titleLower, tok)) score += 3
                if (tokenMatches(summaryLower, tok)) score += 3
            }

            var matchedSnippet = ""
            for (fact in s.keyFacts) {
                val fLower = fact.lowercase(Locale.ENGLISH)
                if (fLower.contains(qLower)) {
                    score += 8
                    if (matchedSnippet.isBlank()) matchedSnippet = "Fact: $fact"
                } else {
                    val tokHits = tokens.count { tokenMatches(fLower, it) }
                    if (tokHits > 0) {
                        score += tokHits * 2
                        if (matchedSnippet.isBlank()) matchedSnippet = "Fact: $fact"
                    }
                }
            }

            for (turn in s.turns) {
                val tLower = turn.text.lowercase(Locale.ENGLISH)
                var turnScore = 0
                if (tLower.contains(qLower)) turnScore += 9
                tokens.forEach { tok -> if (tokenMatches(tLower, tok)) turnScore += 2 }
                if (turnScore > 0) {
                    score += turnScore
                    if (matchedSnippet.isBlank()) {
                        val speaker = if (turn.role == "USER") "User" else "Venom"
                        matchedSnippet = "$speaker: ${turn.text.replace(Regex("\\s+"), " ").trim().take(200)}"
                    }
                }
            }

            if (score <= 0) return@mapNotNull null
            SessionSearchHit(
                sessionId = s.sessionId,
                title = SessionSecretRedactor.redact(s.title),
                mode = s.mode,
                startedAtMs = s.startedAtMs,
                summary = SessionSecretRedactor.redact(s.previewSummary()),
                matchedSnippet = SessionSecretRedactor.redact(matchedSnippet.ifBlank { s.previewSummary() }),
                isPinned = s.isPinned,
                score = score
            )
        }.sortedWith(compareByDescending<SessionSearchHit> { it.score }.thenByDescending { it.startedAtMs })
            .take(maxMatches.coerceIn(1, 12))
    }

    fun formatSearchHitsForTool(query: String, hits: List<SessionSearchHit>): String {
        if (hits.isEmpty()) {
            return if (query.isBlank()) {
                "No saved sessions found for this account yet."
            } else {
                "No saved session matched '${SessionSecretRedactor.redact(query)}'."
            }
        }
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
        return buildString {
            append("Found ${hits.size} session(s)")
            if (query.isNotBlank() && !query.equals("recent", ignoreCase = true) && !query.equals("all", ignoreCase = true)) {
                append(" matching '${SessionSecretRedactor.redact(query)}'")
            }
            append(":\n")
            hits.forEachIndexed { idx, hit ->
                val dateStr = if (hit.startedAtMs > 0L) fmt.format(Date(hit.startedAtMs)) else "Past"
                val pinTag = if (hit.isPinned) " [PINNED]" else ""
                append("\n${idx + 1}. [$dateStr] (${hit.mode.badgeLabel})$pinTag \"${hit.title}\"\n")
                if (hit.summary.isNotBlank()) append("   Summary: ${hit.summary}\n")
                if (hit.matchedSnippet.isNotBlank() && hit.matchedSnippet != hit.summary) {
                    append("   Match: ${hit.matchedSnippet}\n")
                }
            }
        }.trim().take(4800)
    }
}
