package com.venomai.free.brain

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiActionQueueEngineTest {

    @Test
    fun smartSchedulingOrderAndVariablePassingWork() = runBlocking {
        val executedOrder = mutableListOf<String>()
        var capturedMsg = ""

        val plan = MultiActionPlan(
            planId = "p1",
            title = "Weather + Torch + WhatsApp",
            steps = listOf(
                ActionStep(
                    stepId = "step_3",
                    toolName = "send_whatsapp_message",
                    args = buildJsonObject { put("message", JsonPrimitive("Weather: {{step_1.output}}")) },
                    category = ActionCategory.SENSITIVE_EXTERNAL,
                    dependsOnStepId = "step_1",
                    requiresConfirmation = true
                ),
                ActionStep(
                    stepId = "step_2",
                    toolName = "set_torch",
                    args = buildJsonObject { put("enabled", JsonPrimitive(true)) },
                    category = ActionCategory.SILENT_SYSTEM
                ),
                ActionStep(
                    stepId = "step_1",
                    toolName = "web_search",
                    args = buildJsonObject { put("query", JsonPrimitive("Patna weather")) },
                    category = ActionCategory.DATA_LOOKUP,
                    outputKey = "weather"
                )
            )
        )

        val engine = MultiActionQueueEngine(
            stepExecutor = { step, resolvedArgs ->
                executedOrder += step.stepId
                if (step.stepId == "step_1") {
                    StepOutcome(true, output = "26C Clear")
                } else {
                    if (step.stepId == "step_3") {
                        capturedMsg = resolvedArgs["message"]?.jsonPrimitive?.content.orEmpty()
                    }
                    StepOutcome(true, output = "Done")
                }
            },
            retryBackoffMs = 0L,
            uiSettleDelayMs = 0L
        )

        // Sensitive plan awaits single upfront confirmation
        val gated = engine.executeIfSafeOrAwait(plan)
        assertNull(gated)
        assertEquals(QueueLifecycleState.AWAITING_CONFIRMATION, engine.state.value.lifecycle)

        val receipt = engine.confirmAndExecutePending()
        assertTrue(receipt.allPassed)
        assertEquals(listOf("step_1", "step_2", "step_3"), executedOrder)
        assertEquals("Weather: 26C Clear", capturedMsg)
    }

    @Test
    fun transientRetryAndDependentSkipContinueIndependentSteps() = runBlocking {
        var step1Attempts = 0
        val plan = MultiActionPlan(
            planId = "p2",
            title = "Retry & Skip Test",
            steps = listOf(
                ActionStep("s1", "web_search", category = ActionCategory.DATA_LOOKUP),
                ActionStep("s2", "save_note", category = ActionCategory.SILENT_SYSTEM, dependsOnStepId = "s1"),
                ActionStep("s3", "set_torch", category = ActionCategory.SILENT_SYSTEM)
            )
        )

        val engine = MultiActionQueueEngine(
            stepExecutor = { step, _ ->
                when (step.stepId) {
                    "s1" -> {
                        step1Attempts++
                        StepOutcome(false, errorReason = "Network timeout", isTransientFailure = true)
                    }
                    else -> StepOutcome(true, output = "Torch ON")
                }
            },
            retryBackoffMs = 0L,
            uiSettleDelayMs = 0L
        )

        val receipt = engine.executeIfSafeOrAwait(plan)!!
        assertEquals(2, step1Attempts)
        assertFalse(receipt.allPassed)
        assertEquals(1, receipt.passedCount)
        assertEquals(1, receipt.failedCount)
        assertEquals(1, receipt.skippedCount)

        val promptBlock = ExecutionReceiptVerifier.buildPromptReceiptBlock(receipt)
        assertTrue(promptBlock.contains("ANTI-HALLUCINATION RULE"))
        assertTrue(promptBlock.contains("SKIPPED_DEPENDENCY_FAILED"))
    }
}
