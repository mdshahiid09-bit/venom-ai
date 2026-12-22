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

    @Test
    fun parseStepsJson_preservesExplicitDelayMs() {
        val raw = """
            [
              {"tool":"open_app","args":{"name":"Calculator"},"delayMs":0,"label":"Open Calculator"},
              {"tool":"set_torch","args":{"on":true},"delay_ms":5000,"label":"Flashlight ON"}
            ]
        """.trimIndent()
        val steps = TimedActionSchedulerEngine.parseStepsJson(raw)
        assertEquals(2, steps.size)
        assertEquals(0L, steps[0].delayBeforeMs)
        assertEquals(5000L, steps[1].delayBeforeMs)
        assertEquals(5, steps[1].delayBeforeSeconds)
    }

    @Test
    fun parseUtteranceDelayMs_handlesHinglishEnglishAndNonDelayedPhrases() {
        assertEquals(5_000L, TimedActionSchedulerEngine.parseUtteranceDelayMs("Calculator kholo, phir 5 second baad flashlight on karo"))
        assertEquals(5_000L, TimedActionSchedulerEngine.parseUtteranceDelayMs("Open calculator then 5s baad torch on"))
        assertEquals(5_000L, TimedActionSchedulerEngine.parseUtteranceDelayMs("Open calculator, after 5 sec turn on flashlight"))
        assertEquals(5_000L, TimedActionSchedulerEngine.parseUtteranceDelayMs("wait 5 seconds then turn on torch"))
        assertEquals(5_000L, TimedActionSchedulerEngine.parseUtteranceDelayMs("कैलकुलेटर खोलो, फिर 5 सेकंड बाद टॉर्च ऑन करो"))
        assertEquals(0L, TimedActionSchedulerEngine.parseUtteranceDelayMs("Calculator kholo"))
        assertEquals(0L, TimedActionSchedulerEngine.parseUtteranceDelayMs("Volume 5 percent karo"))
        assertEquals(0L, TimedActionSchedulerEngine.parseUtteranceDelayMs("5 baje alarm lagao"))
    }

    @Test
    fun pendingUtteranceDelayGuard_enforcesFull5000msMonotonicWaitForT03() = runBlocking {
        val utterance = "Calculator kholo, phir 5 second baad flashlight on karo"
        var fakeClockMs = 1_000L
        val logs = mutableListOf<String>()
        val guard = PendingUtteranceDelayGuard(
            monotonicClockMs = { fakeClockMs },
            logger = { logs += it }
        )

        // Step 1: open_app("Calculator") executes immediately at t = 1000ms and arms the 5s barrier
        val waitBeforeCalc = guard.awaitIfPending("open_app", utterance) { ms -> fakeClockMs += ms }
        val calcExecutedAtMs = fakeClockMs
        assertEquals(0L, waitBeforeCalc)
        val armedMs = guard.armAfterFirstStep(utterance, "open_app")
        assertEquals(5_000L, armedMs)

        // Simulate Gemini emitting set_torch(true) just 120ms later
        fakeClockMs += 120L
        val waitBeforeTorch = guard.awaitIfPending("set_torch", utterance) { ms -> fakeClockMs += ms }
        val torchExecutedAtMs = fakeClockMs

        assertEquals(4_880L, waitBeforeTorch)
        assertTrue("Expected >= 5000ms elapsed before torch, got ${torchExecutedAtMs - calcExecutedAtMs}ms", torchExecutedAtMs - calcExecutedAtMs >= 5_000L)
        assertTrue(logs.any { it.contains("ARMED") && it.contains("parsedDelayMs=5000") })
        assertTrue(logs.any { it.contains("WAIT_START") })
        assertTrue(logs.any { it.contains("WAIT_END") })

        // Subsequent unrelated command must NOT wait again
        val subsequentWait = guard.awaitIfPending("get_battery", "battery kitni hai") { ms -> fakeClockMs += ms }
        assertEquals(0L, subsequentWait)
    }
}
