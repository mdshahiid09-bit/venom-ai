package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyTurnActivityParsersTest {

    @Test
    fun parseGitNumstatAndDiff_handlesModifiedAndUntrackedFiles() {
        val numstat = "12\t3\tapp/src/Main.kt\n"
        val diff = """
            diff --git a/app/src/Main.kt b/app/src/Main.kt
            index 111..222 100644
            --- a/app/src/Main.kt
            +++ b/app/src/Main.kt
            @@ -1,2 +1,3 @@
            +val hi = 1
            -val old = 0
        """.trimIndent()
        val parsed = parseGitNumstatAndDiff(numstat, diff, listOf("README_NEW.md"))
        assertEquals(2, parsed.size)
        assertEquals("MODIFIED", parsed[0].status)
        assertEquals(12, parsed[0].addedLines)
        assertEquals(3, parsed[0].removedLines)
        assertTrue(parsed[0].diffLines.any { it == "+val hi = 1" })
        assertEquals("ADDED", parsed[1].status)
        assertTrue(parsed[1].isUntracked)
    }

    @Test
    fun buildStepChecklist_marksLastActiveWhenRunningAndAllDoneWhenComplete() {
        val steps = listOf(
            LiveWorkStep(icon = "read", title = "Read files"),
            LiveWorkStep(icon = "cmd", title = "Run tests")
        )
        val running = buildStepChecklist(steps, isRunning = true)
        assertEquals(AgyStepStatus.DONE, running[0].status)
        assertEquals(AgyStepStatus.ACTIVE, running[1].status)

        val finished = buildStepChecklist(steps, isRunning = false)
        assertTrue(finished.all { it.status == AgyStepStatus.DONE })
    }

    @Test
    fun formatRelativeTimestamp_formatsReadableLabels() {
        val now = 1_000_000L
        assertEquals("Just now", formatRelativeTimestamp(now - 10_000L, now))
        assertEquals("5m ago", formatRelativeTimestamp(now - 300_000L, now))
        assertEquals("2h ago", formatRelativeTimestamp(now - 7_200_000L, now))
    }

    @Test
    fun extractShellCommand_identifiesRealCmdSteps() {
        val cmdStep = LiveWorkStep(icon = "cmd", title = "Shell", detail = "git status -sb")
        assertEquals("git status -sb", extractShellCommand(cmdStep))
        val thinkStep = LiveWorkStep(icon = "think", title = "Thinking", detail = "")
        assertNull(extractShellCommand(thinkStep))
    }
}
