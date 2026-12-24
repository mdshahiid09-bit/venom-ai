package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyV3Phase2EnginesTest {

    @Test
    fun permissionMode_defaultsToAutoNeverFullAccess() {
        assertEquals(AgyPermissionMode.AUTO, AgyPermissionMode.fromWire(null))
        assertEquals(AgyPermissionMode.AUTO, AgyPermissionMode.fromWire("accept-edits"))
        assertEquals(AgyPermissionMode.ASK, AgyPermissionMode.fromWire("plan"))
        assertEquals(AgyPermissionMode.FULL_ACCESS, AgyPermissionMode.fromWire("full-access"))
    }

    @Test
    fun safetyGuard_blocksCatastrophicCommandsEvenInFullAccess() {
        assertTrue(AgySafetyGuard.isCatastrophicCommand("rm -rf /"))
        assertTrue(AgySafetyGuard.isCatastrophicCommand("rm -rf /*"))
        assertTrue(AgySafetyGuard.isCatastrophicCommand("mkfs.ext4 /dev/sda1"))
        assertTrue(AgySafetyGuard.isCatastrophicCommand("dd if=/dev/zero of=/dev/block/bootdevice"))
        assertFalse(AgySafetyGuard.isCatastrophicCommand("git status -sb"))
        assertFalse(AgySafetyGuard.isCatastrophicCommand("rm -f temp_note.txt"))
    }

    @Test
    fun cliUpdatePolicy_dailyCheckAndVersionSpecificSkip() {
        val now = 10_000_000_000L
        assertTrue(AgyCliUpdatePolicy.shouldCheckUpdateNow(0L, now))
        assertFalse(AgyCliUpdatePolicy.shouldCheckUpdateNow(now - 3600_000L, now))
        assertTrue(AgyCliUpdatePolicy.shouldCheckUpdateNow(now - AgyCliUpdatePolicy.ONE_DAY_MS, now))

        assertTrue(AgyCliUpdatePolicy.isNewerVersion("1.6.4", "1.6.5"))
        assertTrue(AgyCliUpdatePolicy.isNewerVersion("1.6.4", "1.7.0"))
        assertFalse(AgyCliUpdatePolicy.isNewerVersion("1.6.4", "1.6.4"))
        assertFalse(AgyCliUpdatePolicy.isNewerVersion("1.6.5", "1.6.4"))

        // Skip ignores ONLY that specific version; newer version triggers popup again!
        assertFalse(AgyCliUpdatePolicy.shouldShowUpdatePopup("1.6.4", "1.6.5", "1.6.5"))
        assertTrue(AgyCliUpdatePolicy.shouldShowUpdatePopup("1.6.4", "1.6.6", "1.6.5"))
    }

    @Test
    fun rulesEngine_validatesBytesFrontmatterTriggerAndAtReferences() {
        val validRule = """
            ---
            trigger: always_on
            ---
            See @[Schema](docs/rtdb_contract.json) and @AGENTS.md
        """.trimIndent()
        val ok = AgyRulesEngine.validateRuleFile("/repo/.agents/rules/safety.md", validRule)
        assertTrue(ok.triggerValid)
        assertEquals("always_on", ok.triggerValue)
        assertFalse(ok.isOverLimit)
        assertTrue(ok.atReferences.contains("docs/rtdb_contract.json"))
        assertTrue(ok.atReferences.contains("AGENTS.md"))

        val missingTrigger = "Always write clean code."
        val bad = AgyRulesEngine.validateRuleFile("/repo/.agents/rules/no_fm.md", missingTrigger)
        assertFalse(bad.triggerValid)
        assertTrue(bad.warnings.any { it.contains("trigger") })

        val oversized = "a".repeat(24_500)
        val over = AgyRulesEngine.validateRuleFile("/repo/AGENTS.md", oversized)
        assertTrue(over.isOverLimit)
        assertTrue(over.warnings.any { it.contains("24,000-byte") })
    }
}
