package com.venomai.free.ui.chat

import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentProgressModelsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `step transitions PENDING to ACTIVE to DONE and FAILED update counter`() {
        val initial = AgentProgressCardState(
            messageId = "msg-1",
            isRunning = true,
            activeStatusLine = "Starting...",
            steps = listOf(
                AgentChecklistStep(id = "s1", label = "Get battery", status = AgentStepStatus.PENDING),
                AgentChecklistStep(id = "s2", label = "Set torch", status = AgentStepStatus.PENDING),
                AgentChecklistStep(id = "s3", label = "Search web", status = AgentStepStatus.PENDING)
            )
        )
        assertEquals(0, initial.completedStepsCount)
        assertEquals(3, initial.totalStepsCount)
        assertEquals("0/3 steps · Starting...", initial.progressHeaderText)

        val step1Active = AgentProgressUtils.startStep(
            state = initial,
            stepId = "s1",
            action = AgentActionLog(
                id = "a1",
                kind = AgentActionKind.EXPLORED,
                title = "get_battery",
                status = AgentStepStatus.ACTIVE
            ),
            statusLine = "Reading battery..."
        )
        assertEquals(AgentStepStatus.ACTIVE, step1Active.steps[0].status)
        assertEquals("0/3 steps · Reading battery...", step1Active.progressHeaderText)

        val step1Done = AgentProgressUtils.finishStep(
            state = step1Active,
            stepId = "s1",
            actionId = "a1",
            finalStatus = AgentStepStatus.DONE,
            detail = "Battery 82%, discharging",
            elapsedMs = 420L,
            totalThoughtMs = 600L
        )
        assertEquals(AgentStepStatus.DONE, step1Done.steps[0].status)
        assertEquals(1, step1Done.completedStepsCount)
        assertEquals("Battery 82%, discharging", step1Done.actions[0].detail)
        assertEquals(420L, step1Done.actions[0].elapsedMs)

        val step2Active = AgentProgressUtils.startStep(
            state = step1Done,
            stepId = "s2",
            action = AgentActionLog(
                id = "a2",
                kind = AgentActionKind.EDITED,
                title = "set_torch (on=true)",
                status = AgentStepStatus.ACTIVE
            ),
            statusLine = "Running set_torch..."
        )
        val step2Failed = AgentProgressUtils.finishStep(
            state = step2Active,
            stepId = "s2",
            actionId = "a2",
            finalStatus = AgentStepStatus.FAILED,
            detail = "Camera busy",
            elapsedMs = 210L,
            totalThoughtMs = 950L
        )
        assertEquals(AgentStepStatus.DONE, step2Failed.steps[0].status)
        assertEquals(AgentStepStatus.FAILED, step2Failed.steps[1].status)
        assertEquals(AgentStepStatus.PENDING, step2Failed.steps[2].status)
        assertEquals(1, step2Failed.completedStepsCount)
        assertEquals(1, step2Failed.failedStepsCount)

        val finalized = AgentProgressUtils.finalizeCard(step2Failed, totalThoughtMs = 1200L)
        assertFalse(finalized.isRunning)
        assertEquals(1200L, finalized.totalThoughtMs)
        assertEquals("Completed with errors", finalized.activeStatusLine)
        assertEquals("1/3 steps · Completed with errors", finalized.progressHeaderText)
    }

    @Test
    fun `truncateDetail caps output at 4000 chars and redacts secrets`() {
        val rawLong = "x".repeat(5200)
        val truncated = AgentProgressUtils.truncateDetail(rawLong, maxChars = 4000)
        assertTrue(truncated.length <= 4000)
        assertTrue(truncated.endsWith("[truncated]"))

        val withSecret = "GET https://example.com?api_key=SECRET123&mode=fast"
        val sanitized = AgentProgressUtils.truncateDetail(withSecret)
        assertFalse(sanitized.contains("SECRET123"))
        assertTrue(sanitized.contains("api_key=[REDACTED]"))

        val shortRaw = "ok: done"
        assertEquals(shortRaw, AgentProgressUtils.truncateDetail(shortRaw))
    }

    @Test
    fun `backward compatible deserialization when agentProgress is absent`() {
        val legacyJson = """
            {
              "id": "legacy-1",
              "role": "VENOM",
              "text": "Hello! Kaise ho?",
              "timestampMs": 1730000000000,
              "isFinal": true
            }
        """.trimIndent()
        val decoded = json.decodeFromString<TranscriptMessage>(legacyJson)
        assertEquals("legacy-1", decoded.id)
        assertEquals(TranscriptRole.VENOM, decoded.role)
        assertEquals("Hello! Kaise ho?", decoded.text)
        assertNull(decoded.agentProgress)
    }

    @Test
    fun `round-trip serialization preserves agentProgress card state`() {
        val card = AgentProgressCardState(
            messageId = "msg-42",
            isRunning = false,
            activeStatusLine = "Done",
            totalThoughtMs = 4200L,
            thoughtSummary = "Executed 2 tools in order.",
            actions = listOf(
                AgentActionLog(
                    id = "a1",
                    kind = AgentActionKind.EXPLORED,
                    title = "get_battery",
                    detail = "87% charging",
                    elapsedMs = 310L,
                    status = AgentStepStatus.DONE
                ),
                AgentActionLog(
                    id = "a2",
                    kind = AgentActionKind.SEARCHED,
                    title = "web_search (query=Kotlin 2.0)",
                    detail = "Found 5 results",
                    elapsedMs = 1850L,
                    status = AgentStepStatus.DONE
                )
            ),
            steps = listOf(
                AgentChecklistStep("s1", "Get battery", AgentStepStatus.DONE),
                AgentChecklistStep("s2", "Web search", AgentStepStatus.DONE)
            )
        )
        val msg = TranscriptMessage(
            id = "msg-42",
            role = TranscriptRole.VENOM,
            text = "Battery 87% hai.",
            timestampMs = 1730000001000L,
            isFinal = true,
            agentProgress = card
        )
        val encoded = json.encodeToString(msg)
        val decoded = json.decodeFromString<TranscriptMessage>(encoded)
        assertEquals(card, decoded.agentProgress)
        assertEquals("2/2 steps · Done", decoded.agentProgress?.progressHeaderText)
    }

    @Test
    fun `classifyToolAction and summarizeToolArgs handle real tool shapes`() {
        assertEquals(AgentActionKind.EXPLORED, AgentProgressUtils.classifyToolAction("get_battery"))
        assertEquals(AgentActionKind.EXPLORED, AgentProgressUtils.classifyToolAction("list_memories"))
        assertEquals(AgentActionKind.SEARCHED, AgentProgressUtils.classifyToolAction("web_search"))
        assertEquals(AgentActionKind.EDITED, AgentProgressUtils.classifyToolAction("set_torch"))
        assertEquals(AgentActionKind.EDITED, AgentProgressUtils.classifyToolAction("venom_keyboard_live_type"))
        assertEquals(AgentActionKind.RAN, AgentProgressUtils.classifyToolAction("open_app"))

        val args = buildJsonObject {
            put("recipient", "Rahul")
            put("api_key", "TOP_SECRET_VALUE")
            put("message", "On my way")
        }
        val summary = AgentProgressUtils.summarizeToolArgs(args)
        assertFalse(summary.contains("TOP_SECRET_VALUE"))
        assertTrue(summary.contains("api_key=[REDACTED]"))
        assertTrue(summary.contains("recipient=Rahul"))
    }
}
