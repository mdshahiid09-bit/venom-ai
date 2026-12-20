package com.venomai.free.macros

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroEngineTest {

    @Test
    fun executor_runsAllStepsInOrderAndReportsHonestPartialFailure() = runBlocking {
        val macro = VoiceMacro(
            id = "t1",
            name = "Test Routine",
            triggerPhrase = "test routine",
            steps = listOf(
                MacroStep("1", "set_torch", "Torch ON", """{"on":true}"""),
                MacroStep("2", "set_dnd", "DND ON", """{"on":true}"""),
                MacroStep("3", "set_volume", "Volume 20%", """{"percent":20}""")
            )
        )
        val executed = mutableListOf<String>()
        val report = MacroExecutor.run(macro) { toolName, _ ->
            executed.add(toolName)
            if (toolName == "set_dnd") false to "Blocked by Admin" else true to "OK"
        }

        assertEquals(listOf("set_torch", "set_dnd", "set_volume"), executed)
        assertFalse(report.allSucceeded)
        assertEquals(2, report.results.count { it.success })
        assertTrue(report.summaryText.contains("Blocked by Admin"))
    }

    @Test
    fun findMatchingMacro_respectsEnabledFlagAndCaseInsensitivePhrase() {
        val presets = listOf(
            VoiceMacro("1", "Night", "night mode chalu karo", enabled = true),
            VoiceMacro("2", "Disabled", "secret mode", enabled = false)
        )
        assertNotNull(MacroStore.findMatchingMacro("Hey Venom, Night Mode Chalu Karo please", presets))
        assertNull(MacroStore.findMatchingMacro("secret mode", presets))
        assertNull(MacroStore.findMatchingMacro("", presets))
    }

    @Test
    fun executor_emptyMacroReportsHonestFailure() = runBlocking {
        val empty = VoiceMacro("e", "Empty", "empty", steps = emptyList())
        val report = MacroExecutor.run(empty) { _, _ -> true to "OK" }
        assertFalse(report.allSucceeded)
        assertTrue(report.summaryText.contains("No steps"))
    }
}
