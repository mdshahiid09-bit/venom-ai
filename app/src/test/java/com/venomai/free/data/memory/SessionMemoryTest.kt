package com.venomai.free.data.memory

import com.venomai.free.data.model.PlanTier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionMemoryTest {

    @Test
    fun secretRedactor_masksSensitiveSecretsAndPreservesNormalText() {
        val sampleOtp = SessionSecretRedactor.redact("My OTP is 482910 please don't share it")
        assertTrue(sampleOtp.contains(SessionSecretRedactor.REDACTION_TOKEN))
        assertFalse(sampleOtp.contains("482910"))

        val sampleReversedOtp = SessionSecretRedactor.redact("913402 is my verification code")
        assertFalse(sampleReversedOtp.contains("913402"))
        assertTrue(sampleReversedOtp.contains(SessionSecretRedactor.REDACTION_TOKEN))

        val googleKey = SessionSecretRedactor.redact("key=AIzaSyDummyKeyValue1234567890abcdef")
        assertFalse(googleKey.contains("AIzaSyDummy"))
        assertTrue(googleKey.contains(SessionSecretRedactor.REDACTION_TOKEN))

        val ghPat = SessionSecretRedactor.redact("token ghp_1234567890abcdefghijklmnopqrstuv")
        assertFalse(ghPat.contains("ghp_1234567890"))
        assertTrue(ghPat.contains(SessionSecretRedactor.REDACTION_TOKEN))

        val skKey = SessionSecretRedactor.redact("openai sk-proj1234567890abcdef")
        assertFalse(skKey.contains("sk-proj1234567890"))
        assertTrue(skKey.contains(SessionSecretRedactor.REDACTION_TOKEN))

        val pwd = SessionSecretRedactor.redact("my password is SuperSecret!99 and wifi works")
        assertFalse(pwd.contains("SuperSecret!99"))
        assertTrue(pwd.contains("wifi works"))

        val card = SessionSecretRedactor.redact("card 4532 1488 0343 6467 and cvv 738")
        assertFalse(card.contains("4532 1488"))
        assertFalse(card.contains("738"))

        val normal = "Let's meet at 4:30 pm to plan our 2026 Android release goals."
        assertEquals(normal, SessionSecretRedactor.redact(normal))
    }

    @Test
    fun policy_enforces7DayRetentionOnFreeWhilePreservingPinnedAndUnlimitedOnPaidAdmin() {
        val now = 1_750_000_000_000L
        val tenDaysAgo = now - (10L * SessionMemoryPolicy.DAY_MS)
        val twoDaysAgo = now - (2L * SessionMemoryPolicy.DAY_MS)

        val sessions = listOf(
            PersistentSessionRecord("s_old_unpinned", "acct_a", SessionMode.CHAT, tenDaysAgo, tenDaysAgo, "Old unpinned"),
            PersistentSessionRecord("s_old_pinned", "acct_a", SessionMode.LIVE_VOICE, tenDaysAgo, tenDaysAgo, "Old pinned", isPinned = true),
            PersistentSessionRecord("s_recent", "acct_a", SessionMode.WAKE_WORD, twoDaysAgo, twoDaysAgo, "Recent"),
            PersistentSessionRecord("s_other_acct", "acct_b", SessionMode.CHAT, tenDaysAgo, tenDaysAgo, "Other user old")
        )

        val freePruned = SessionMemoryPolicy.pruneForRetention(sessions, "acct_a", PlanTier.FREE, isAdminUnlimited = false, nowMs = now)
        assertTrue(freePruned.any { it.sessionId == "s_old_pinned" })
        assertTrue(freePruned.any { it.sessionId == "s_recent" })
        assertFalse(freePruned.any { it.sessionId == "s_old_unpinned" })
        assertTrue(freePruned.any { it.sessionId == "s_other_acct" })
        assertEquals("7-day history (Free)", SessionMemoryPolicy.retentionLabel(PlanTier.FREE, false))

        val proPruned = SessionMemoryPolicy.pruneForRetention(sessions, "acct_a", PlanTier.PRO, isAdminUnlimited = false, nowMs = now)
        assertEquals(4, proPruned.size)
        assertEquals("Unlimited history", SessionMemoryPolicy.retentionLabel(PlanTier.PRO, false))

        val maxPruned = SessionMemoryPolicy.pruneForRetention(sessions, "acct_a", PlanTier.MAX, isAdminUnlimited = false, nowMs = now)
        assertEquals(4, maxPruned.size)
        assertEquals("Unlimited history", SessionMemoryPolicy.retentionLabel(PlanTier.MAX, false))

        val adminPruned = SessionMemoryPolicy.pruneForRetention(sessions, "acct_a", PlanTier.FREE, isAdminUnlimited = true, nowMs = now)
        assertEquals(4, adminPruned.size)
        assertEquals("Unlimited history", SessionMemoryPolicy.retentionLabel(PlanTier.FREE, true))
    }

    @Test
    fun buildCompactRecallContext_ordersSectionsAndEnforcesCharBudget() {
        val now = 1_750_000_000_000L
        val facts = listOf(
            PinnedFactRecord("f1", "acct_a", "Boss prefers concise Hinglish replies.", now),
            PinnedFactRecord("f2", "acct_b", "LEAK SHOULD NEVER APPEAR", now)
        )
        val sessions = listOf(
            PersistentSessionRecord(
                sessionId = "s_prev",
                accountKey = "acct_a",
                mode = SessionMode.LIVE_VOICE,
                startedAtMs = now - 3_600_000L,
                endedAtMs = now - 3_500_000L,
                title = "Release Planning",
                turns = listOf(SessionTurn("USER", "Plan v1.0.371", now - 3_600_000L)),
                rollingSummary = "Discussed shipping persistent encrypted session memory with OTP 994422."
            ),
            PersistentSessionRecord(
                sessionId = "s_other",
                accountKey = "acct_b",
                mode = SessionMode.CHAT,
                startedAtMs = now - 1_000L,
                endedAtMs = now - 500L,
                title = "Secret Other User",
                turns = listOf(SessionTurn("USER", "Private B info", now - 1_000L)),
                rollingSummary = "Private B summary"
            )
        )

        val ctx = SessionMemoryPolicy.buildCompactRecallContext(
            pinnedCoreFacts = facts,
            sessions = sessions,
            accountKey = "acct_a",
            activeSessionId = "s_active",
            activeSessionSummary = "Currently testing rolling summary reconnect recall.",
            maxChars = 1_800
        )

        assertTrue(ctx.length <= 1_800)
        val idxPinned = ctx.indexOf("[PINNED CORE FACTS]")
        val idxRecent = ctx.indexOf("[RECENT SESSION RECAP]")
        val idxActive = ctx.indexOf("[ACTIVE SESSION ROLLING SUMMARY]")
        assertTrue(idxPinned >= 0 && idxRecent > idxPinned && idxActive > idxRecent)
        assertFalse(ctx.contains("LEAK SHOULD NEVER APPEAR"))
        assertFalse(ctx.contains("Private B"))
        assertFalse(ctx.contains("994422"))
        assertTrue(ctx.contains(SessionSecretRedactor.REDACTION_TOKEN))

        val tight = SessionMemoryPolicy.buildCompactRecallContext(
            pinnedCoreFacts = facts,
            sessions = sessions,
            accountKey = "acct_a",
            activeSessionSummary = "A".repeat(800),
            maxChars = 200
        )
        assertTrue(tight.length <= 200)
    }

    @Test
    fun accountIsolation_neverReturnsOtherUsersSessions() {
        val sessions = listOf(
            PersistentSessionRecord("s1", "acct_a", SessionMode.CHAT, 1000L, 2000L, "Alpha Workspace", turns = listOf(SessionTurn("USER", "mars rocket schedule", 1500L))),
            PersistentSessionRecord("s2", "acct_b", SessionMode.CHAT, 1000L, 2000L, "Beta Vault", turns = listOf(SessionTurn("USER", "jupiter orbit blueprint", 1500L)))
        )

        val forA = SessionMemoryPolicy.filterByAccount(sessions, "acct_a")
        assertEquals(1, forA.size)
        assertEquals("s1", forA.first().sessionId)

        val searchBInA = SessionMemoryPolicy.searchSessions(sessions, "acct_a", "jupiter orbit blueprint")
        assertTrue(searchBInA.isEmpty())
    }

    @Test
    fun summaryEngine_deterministicFallbackHandlesEmptyAndExtractsFacts() = runBlocking {
        val emptyResult = SessionSummaryEngine.summarizeWithFallback(emptyList())
        assertEquals("", emptyResult.first)
        assertTrue(emptyResult.second.isEmpty())

        val turns = listOf(
            SessionTurn("USER", "Hi", 1L),
            SessionTurn("USER", "I prefer dark smoked obsidian HUD and remember my deadline is Friday.", 2L),
            SessionTurn("VENOM", "Got it, I will keep the smoked obsidian HUD and remind you before Friday.", 3L)
        )
        val (summary, facts) = SessionSummaryEngine.summarizeWithFallback(
            turns = turns,
            remoteSummarizer = { throw RuntimeException("offline") }
        )
        assertTrue(summary.isNotBlank())
        assertTrue(summary.contains("Topic:"))
        assertTrue(facts.any { it.contains("deadline", ignoreCase = true) })
        val title = SessionSummaryEngine.buildDeterministicTitle(turns)
        assertFalse(title.equals("Hi", ignoreCase = true))
        assertTrue(title.contains("obsidian", ignoreCase = true))
    }

    @Test
    fun searchPastSessions_matchesKeywordsAcrossSummaryAndTranscriptTurns() {
        val sessions = listOf(
            PersistentSessionRecord(
                sessionId = "s_kotlin",
                accountKey = "acct_a",
                mode = SessionMode.LIVE_VOICE,
                startedAtMs = 10_000L,
                endedAtMs = 20_000L,
                title = "Build Optimization",
                rollingSummary = "Tuned GitHub Actions caching and reduced compile duration.",
                turns = listOf(
                    SessionTurn("USER", "Can we make gradle ci faster?", 11_000L),
                    SessionTurn("VENOM", "Yes, enable build-cache and parallel workers.", 12_000L)
                )
            ),
            PersistentSessionRecord(
                sessionId = "s_food",
                accountKey = "acct_a",
                mode = SessionMode.CHAT,
                startedAtMs = 30_000L,
                endedAtMs = 40_000L,
                title = "Dinner Ideas",
                rollingSummary = "Planned spicy biryani dinner.",
                turns = listOf(SessionTurn("USER", "Suggest biryani recipe", 31_000L))
            )
        )

        val summaryHits = SessionMemoryPolicy.searchSessions(sessions, "acct_a", "GitHub Actions")
        assertEquals(1, summaryHits.size)
        assertEquals("s_kotlin", summaryHits.first().sessionId)

        val turnHits = SessionMemoryPolicy.searchSessions(sessions, "acct_a", "gradle ci")
        assertEquals(1, turnHits.size)
        assertEquals("s_kotlin", turnHits.first().sessionId)
        assertTrue(turnHits.first().matchedSnippet.contains("gradle", ignoreCase = true))

        val formatted = SessionMemoryPolicy.formatSearchHitsForTool("gradle ci", turnHits)
        assertTrue(formatted.contains("Build Optimization"))
    }
}
