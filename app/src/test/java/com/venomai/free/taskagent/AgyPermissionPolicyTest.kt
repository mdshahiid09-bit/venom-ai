package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyPermissionPolicyTest {

    @Test
    fun `fromAnyWire maps canonical and legacy modes accurately`() {
        assertEquals(AgyPolicyMode.ASK, AgyPolicyMode.fromAnyWire("ask"))
        assertEquals(AgyPolicyMode.ASK, AgyPolicyMode.fromAnyWire("strict"))
        assertEquals(AgyPolicyMode.ASK, AgyPolicyMode.fromAnyWire("plan"))
        assertEquals(AgyPolicyMode.ASK, AgyPolicyMode.fromAnyWire(null))
        assertEquals(AgyPolicyMode.ASK, AgyPolicyMode.fromAnyWire("unknown"))

        assertEquals(AgyPolicyMode.AUTO_EDIT, AgyPolicyMode.fromAnyWire("auto_edit"))
        assertEquals(AgyPolicyMode.AUTO_EDIT, AgyPolicyMode.fromAnyWire("auto-edit"))
        assertEquals(AgyPolicyMode.AUTO_EDIT, AgyPolicyMode.fromAnyWire("accept-edits"))
        assertEquals(AgyPolicyMode.AUTO_EDIT, AgyPolicyMode.fromAnyWire("proceed-in-sandbox"))

        assertEquals(AgyPolicyMode.FULL_ACCESS, AgyPolicyMode.fromAnyWire("full_access"))
        assertEquals(AgyPolicyMode.FULL_ACCESS, AgyPolicyMode.fromAnyWire("full-access"))
        assertEquals(AgyPolicyMode.FULL_ACCESS, AgyPolicyMode.fromAnyWire("auto"))
        assertEquals(AgyPolicyMode.FULL_ACCESS, AgyPolicyMode.fromAnyWire("full"))
    }

    @Test
    fun `full_access allows read edit delete and shell commands with zero prompts`() {
        val mode = AgyPolicyMode.FULL_ACCESS
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "read_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "edit_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "write_file", "/tmp/b.txt"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "delete_file", "/tmp/b.txt"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "run_command", "rm -rf build"))
    }

    @Test
    fun `auto_edit allows reads and non-destructive edits but asks for commands and deletes`() {
        val mode = AgyPolicyMode.AUTO_EDIT
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "read_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "grep_search", "foo"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "write_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "edit_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "replace_file_content", "/tmp/a.txt"))

        assertEquals(AgyPermissionDecision.ASK, AgyPermissionPolicy.evaluate(mode, "run_command", "ls -la"))
        assertEquals(AgyPermissionDecision.ASK, AgyPermissionPolicy.evaluate(mode, "delete_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ASK, AgyPermissionPolicy.evaluate(mode, "rm", "/tmp/a.txt"))
    }

    @Test
    fun `ask allows read-only tools but asks for edits deletes and commands`() {
        val mode = AgyPolicyMode.ASK
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "read_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "list_dir", "/tmp"))
        assertEquals(AgyPermissionDecision.ALLOW, AgyPermissionPolicy.evaluate(mode, "search_web", "kotlin"))

        assertEquals(AgyPermissionDecision.ASK, AgyPermissionPolicy.evaluate(mode, "write_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ASK, AgyPermissionPolicy.evaluate(mode, "edit_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ASK, AgyPermissionPolicy.evaluate(mode, "delete_file", "/tmp/a.txt"))
        assertEquals(AgyPermissionDecision.ASK, AgyPermissionPolicy.evaluate(mode, "run_command", "echo hi"))
    }

    @Test
    fun `always allow rules match by normalized command prefix and optional cwd scope`() {
        val globalRule = AgyAlwaysAllowRule(
            toolName = "run_command",
            pattern = "git status",
            cwd = ""
        )
        val scopedRule = AgyAlwaysAllowRule(
            toolName = "run_command",
            pattern = "npm test",
            cwd = "/work/app"
        )
        val editRule = AgyAlwaysAllowRule(
            toolName = "edit_file",
            pattern = "/work/app/src/",
            cwd = ""
        )

        assertTrue(AgyPermissionPolicy.ruleMatches(globalRule, "run_command", "git   status", "/anywhere"))
        assertTrue(AgyPermissionPolicy.ruleMatches(globalRule, "run_command", "git status -s", "/anywhere"))
        assertFalse(AgyPermissionPolicy.ruleMatches(globalRule, "run_command", "git push origin main", "/anywhere"))

        assertTrue(AgyPermissionPolicy.ruleMatches(scopedRule, "run_command", "npm test", "/work/app"))
        assertTrue(AgyPermissionPolicy.ruleMatches(scopedRule, "run_command", "npm test", "/work/app/"))
        assertFalse(AgyPermissionPolicy.ruleMatches(scopedRule, "run_command", "npm test", "/other/repo"))

        assertEquals(
            AgyPermissionDecision.ALLOW,
            AgyPermissionPolicy.evaluate(
                mode = AgyPolicyMode.ASK,
                toolName = "run_command",
                commandOrPath = "git status -s",
                cwd = "/repo",
                rules = listOf(globalRule)
            )
        )
        assertEquals(
            AgyPermissionDecision.ASK,
            AgyPermissionPolicy.evaluate(
                mode = AgyPolicyMode.ASK,
                toolName = "run_command",
                commandOrPath = "npm test",
                cwd = "/other/repo",
                rules = listOf(scopedRule)
            )
        )
        assertEquals(
            AgyPermissionDecision.ALLOW,
            AgyPermissionPolicy.evaluate(
                mode = AgyPolicyMode.ASK,
                toolName = "edit_file",
                commandOrPath = "/work/app/src/Main.kt",
                cwd = "/work/app",
                rules = listOf(editRule)
            )
        )
    }

    @Test
    fun `allow once does not persist rule so subsequent call asks again`() {
        val noRules = emptyList<AgyAlwaysAllowRule>()
        assertEquals(
            AgyPermissionDecision.ASK,
            AgyPermissionPolicy.evaluate(AgyPolicyMode.ASK, "run_command", "echo test", "/repo", noRules)
        )
        // After Allow once, rules list stays empty -> next invocation still asks
        assertEquals(
            AgyPermissionDecision.ASK,
            AgyPermissionPolicy.evaluate(AgyPolicyMode.ASK, "run_command", "echo test", "/repo", noRules)
        )
    }
}
