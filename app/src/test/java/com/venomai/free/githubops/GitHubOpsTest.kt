package com.venomai.free.githubops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubOpsTest {

    @Test
    fun requireGetOnlyAllowsGetAndBlocksMutations() {
        val client = GitHubOpsApiClient()
        client.requireGetOnly("GET")
        client.requireGetOnly("get")
        for (method in listOf("POST", "PUT", "PATCH", "DELETE")) {
            var blocked = false
            try {
                client.requireGetOnly(method)
            } catch (_: SecurityException) {
                blocked = true
            }
            assertTrue("Method $method must be blocked", blocked)
        }
    }

    @Test
    fun redactSecretsStripsTokens() {
        val raw = "curl -H \"Authorization: Bearer ghp_1234567890abcdefghijklmnop\" github_pat_11AA22BB33CC44DD55EE66"
        val cleaned = GitHubOpsLogAnalyzer.redactSecrets(raw)
        assertFalse(cleaned.contains("ghp_123456"))
        assertFalse(cleaned.contains("github_pat_11AA22"))
        assertTrue(cleaned.contains("[REDACTED"))
    }

    @Test
    fun analyzeLogExtractsSmartCastAdvice() {
        val raw = """
            > Task :app:compileDebugKotlin
            e: file:///repo/BrainMemoryStore.kt:140:18 Only safe (?.) or non-null asserted (!!.) calls are allowed on a nullable receiver
            FAILURE: Build failed with an exception.
        """.trimIndent()
        val analysis = GitHubOpsLogAnalyzer.analyzeLog(1L, 2L, "Build APK", raw, truncated = false)
        assertTrue(analysis.errorLines.isNotEmpty())
        assertTrue(analysis.fixAdviceHinglish.contains("smart-cast", ignoreCase = true))
    }

    @Test
    fun detectTransitionFiresOnceOnFailureAndGreen() {
        val cfg = GitHubOpsConfig()
        val failedRun = GitHubRunItem(
            id = 500L,
            runNumber = 786,
            name = "Build APK",
            displayTitle = "fix(voice): speed",
            headBranch = "main",
            headSha = "88d24023e052f530",
            event = "push",
            status = "completed",
            conclusion = "failure",
            htmlUrl = "https://github.com/mdshahiid09-bit/venom-ai/actions/runs/500",
            createdAt = "2026-12-20T10:00:00Z",
            updatedAt = "2026-12-20T10:03:00Z"
        )
        val (k1, t1) = GitHubOpsLogAnalyzer.detectTransition("in_progress:", failedRun, emptyList(), cfg) { false }
        assertEquals("completed:failure", k1)
        assertNotNull(t1)
        assertEquals(GitHubTransitionType.BUILD_FAILED, t1!!.type)

        val (_, t2) = GitHubOpsLogAnalyzer.detectTransition("completed:failure", failedRun, emptyList(), cfg) { false }
        assertNull(t2)
    }

    @Test
    fun formatDurationAndLivePromptBlockWork() {
        assertEquals("2m 15s", GitHubOpsLogAnalyzer.formatDuration(135L))
        assertEquals("42s", GitHubOpsLogAnalyzer.formatDuration(42L))
        assertEquals("—", GitHubOpsLogAnalyzer.formatDuration(null))

        val snap = GitHubOpsSnapshot(
            config = GitHubOpsConfig(owner = "mdshahiid09-bit", repo = "venom-ai"),
            selectedRun = GitHubRunItem(
                id = 1L,
                runNumber = 790,
                name = "Build APK",
                displayTitle = "feat(githubops)",
                headBranch = "main",
                headSha = "abcdef123456",
                event = "push",
                status = "in_progress",
                conclusion = null,
                htmlUrl = "https://example.com",
                createdAt = "2026-12-20T12:00:00Z",
                updatedAt = "2026-12-20T12:01:00Z"
            ),
            jobs = listOf(
                GitHubJobItem(
                    id = 10L,
                    name = "Build Debug & Signed Release APKs",
                    status = "in_progress",
                    steps = listOf(
                        GitHubStepItem(1, "Set up job", "completed", "success"),
                        GitHubStepItem(2, "Build Debug & Signed Release APKs", "in_progress", null)
                    )
                )
            )
        )
        val block = GitHubOpsLogAnalyzer.buildLivePromptBlock(snap)
        assertTrue(block.contains("#790"))
        assertTrue(block.contains("Active Running Step: Build Debug & Signed Release APKs"))
    }
}
