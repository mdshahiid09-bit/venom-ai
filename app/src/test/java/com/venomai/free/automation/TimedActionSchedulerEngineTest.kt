package com.venomai.free.automation

import com.venomai.free.data.tools.ToolExecutionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimedActionSchedulerEngineTest {

    @Test
    fun parseStepsJson_supportsDelayAliasesAndStringSeconds() {
        val raw = """
            [
              {"tool":"open_app","args":{"name":"Calculator"},"delay_seconds":0,"label":"Open Calculator"},
              {"tool":"set_torch","args":{"on":true},"seconds":"5","label":"Flashlight ON"}
            ]
        """.trimIndent()
        val steps = TimedActionSchedulerEngine.parseStepsJson(raw)
        assertEquals(2, steps.size)
        assertEquals("open_app", steps[0].toolName)
        assertEquals(0, steps[0].delayBeforeSeconds)
        assertEquals("set_torch", steps[1].toolName)
        assertEquals(5, steps[1].delayBeforeSeconds)
        assertEquals("Flashlight ON", steps[1].label)
    }

    @Test
    fun executeChainSteps_runsDelayedMultiStepInExactOrder() = runBlocking {
        val raw = """
            [
              {"tool":"open_app","args":{"name":"Calculator"},"delay_seconds":0,"label":"Open Calculator"},
              {"tool":"set_torch","args":{"on":true},"delay_seconds":5,"label":"Flashlight ON"}
            ]
        """.trimIndent()
        val steps = TimedActionSchedulerEngine.parseStepsJson(raw)
        val events = mutableListOf<String>()

        val (succeeded, failed) = TimedActionSchedulerEngine.executeChainSteps(
            steps = steps,
            executor = { tool, args ->
                events += "exec:$tool:$args"
                ToolExecutionResult("$tool ok", "$tool ok")
            },
            delayFn = { ms -> events += "delay:$ms" }
        )

        assertEquals(listOf("Open Calculator", "Flashlight ON"), succeeded)
        assertTrue(failed.isEmpty())
        assertEquals(
            listOf(
                "exec:open_app:{\"name\":\"Calculator\"}",
                "delay:5000",
                "exec:set_torch:{\"on\":true}"
            ),
            events
        )
    }

    @Test
    fun executeChainSteps_pureDelayStepDoesNotDoubleWaitAndReportsFailureAfterRetry() = runBlocking {
        val raw = """
            [
              {"tool":"delay","args":{"seconds":5},"delay_seconds":5,"label":"Wait 5s"},
              {"tool":"set_torch","args":{"on":true},"delay_seconds":0,"label":"Flashlight ON"}
            ]
        """.trimIndent()
        val steps = TimedActionSchedulerEngine.parseStepsJson(raw)
        val delays = mutableListOf<Long>()
        var torchAttempts = 0

        val (succeeded, failed) = TimedActionSchedulerEngine.executeChainSteps(
            steps = steps,
            executor = { tool, _ ->
                if (tool == "set_torch") {
                    torchAttempts++
                    ToolExecutionResult("camera flash busy", "flash busy", isError = true)
                } else {
                    ToolExecutionResult("ok", "ok")
                }
            },
            delayFn = { ms -> delays += ms }
        )

        assertEquals(listOf(5000L, 450L), delays)
        assertEquals(2, torchAttempts)
        assertEquals(listOf("Wait 5s"), succeeded)
        assertEquals(listOf("Flashlight ON (flash busy)"), failed)
    }
}
