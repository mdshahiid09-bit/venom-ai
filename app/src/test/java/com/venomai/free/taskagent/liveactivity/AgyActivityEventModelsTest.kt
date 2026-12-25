package com.venomai.free.taskagent.liveactivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyActivityEventModelsTest {

    @Test
    fun secretMaskerRedactsKeysAndTokens() {
        val raw = "curl -H 'Authorization: Bearer abcdef1234567890' 'https://x.io?key=AIzaSyABCDEFGHIJKLMNOPQRSTUVWXYZ1234' api_key=sk-1234567890abcdef1234"
        val masked = AgySecretMasker.mask(raw)
        assertFalse(masked.contains("abcdef1234567890"))
        assertFalse(masked.contains("AIzaSy"))
        assertFalse(masked.contains("sk-1234567890"))
        assertTrue(masked.contains("[REDACTED"))
    }

    @Test
    fun parserIgnoresPartialAndUnknownEventsSafely() {
        assertNull(AgyActivityMerger.parseNdjsonToEvent("{broken json", "s1", "t1"))
        assertNull(AgyActivityMerger.parseNdjsonToEvent("plain log text", "s1", "t1"))
        assertNull(AgyActivityMerger.parseNdjsonToEvent("""{"type":"unknown_event","foo":1}""", "s1", "t1"))
    }

    @Test
    fun mergesStreamCommandWithTranscriptExitCodeWithoutDuplicates() {
        val activeLine = """{"type":"activity","source":"stream","conversationId":"c1","stepIndex":2,"state":"ACTIVE","stepType":"tool","toolName":"run_command","parameters":{"CommandLine":"echo step_one && echo step_two"}}"""
        val doneLine = """{"type":"activity","source":"stream","conversationId":"c1","stepIndex":2,"state":"DONE","stepType":"tool","toolName":"run_command","durationSeconds":2.35,"output":"Command exited with code 0.\n\nCommand output:\nstep_one\nstep_two\n"}"""
        val trLine = """{"type":"activity","source":"transcript","eventKind":"tool_result","conversationId":"c1","stepIndex":2,"state":"DONE","exitCode":0,"output":"Command output:\nstep_one\nstep_two\n"}"""

        val e1 = AgyActivityMerger.parseNdjsonToEvent(activeLine, "s1", "t1")!!
        val e2 = AgyActivityMerger.parseNdjsonToEvent(doneLine, "s1", "t1")!!
        val e3 = AgyActivityMerger.parseNdjsonToEvent(trLine, "s1", "t1")!!

        var list = AgyActivityMerger.mergeEvent(emptyList(), e1)
        list = AgyActivityMerger.mergeEvent(list, e2)
        list = AgyActivityMerger.mergeEvent(list, e3)

        assertEquals(1, list.size)
        assertEquals(AgyEventKind.COMMAND, list[0].kind)
        assertEquals(AgyEventStatus.DONE, list[0].status)
        assertEquals(0, list[0].exitCode)
        assertTrue(list[0].commandOutput.contains("step_one"))
        assertEquals(2350L, list[0].durationMs)
    }

    @Test
    fun parsesRealThinkingAndPlanChecklistEvents() {
        val thoughtJson = """{"type":"activity","source":"transcript","eventKind":"thought","conversationId":"c1","stepIndex":5,"state":"DONE","thinking":"Inspecting file before editing."}"""
        val planJson = """{"type":"activity","source":"transcript","eventKind":"plan","conversationId":"c1","stepIndex":3,"state":"DONE","planSteps":[{"title":"Read code","status":"done"},{"title":"Apply fix","status":"in_progress"}]}"""

        val thought = AgyActivityMerger.parseNdjsonToEvent(thoughtJson, "s1", "t1")
        assertNotNull(thought)
        assertEquals(AgyEventKind.THOUGHT, thought!!.kind)
        assertEquals("Inspecting file before editing.", thought.thinkingText)

        val plan = AgyActivityMerger.parseNdjsonToEvent(planJson, "s1", "t1")
        assertNotNull(plan)
        assertEquals(AgyEventKind.PLAN, plan!!.kind)
        assertEquals(2, plan.planItems.size)
        assertEquals("done", plan.planItems[0].status)
        assertEquals("in_progress", plan.planItems[1].status)
    }

    @Test
    fun groupsConsecutiveReadEvents() {
        val r1 = AgyActivityMerger.parseNdjsonToEvent("""{"type":"activity","source":"stream","conversationId":"c1","stepIndex":1,"state":"DONE","toolName":"read_file","parameters":{"Path":"/a.kt"}}""", "s1", "t1")!!
        val r2 = AgyActivityMerger.parseNdjsonToEvent("""{"type":"activity","source":"stream","conversationId":"c1","stepIndex":2,"state":"DONE","toolName":"read_file","parameters":{"Path":"/b.kt"}}""", "s1", "t1")!!
        val cmd = AgyActivityMerger.parseNdjsonToEvent("""{"type":"activity","source":"stream","conversationId":"c1","stepIndex":3,"state":"DONE","toolName":"run_command","parameters":{"CommandLine":"ls"}}""", "s1", "t1")!!

        val rows = AgyActivityMerger.groupForDisplay(listOf(r1, r2, cmd))
        assertEquals(2, rows.size)
        assertTrue(rows[0] is AgyTimelineDisplayRow.GroupedReads)
        assertEquals(2, (rows[0] as AgyTimelineDisplayRow.GroupedReads).events.size)
        assertTrue(rows[1] is AgyTimelineDisplayRow.SingleEvent)
    }

    @Test
    fun detectsPreToolUseHookDeniedStatus() {
        val deniedJson = """{"type":"activity","source":"stream","conversationId":"c1","stepIndex":4,"state":"ERROR","toolName":"run_command","parameters":{"CommandLine":"rm -rf tmp"},"error":"tool call denied by pre-tool hook: Blocked"}"""
        val ev = AgyActivityMerger.parseNdjsonToEvent(deniedJson, "s1", "t1")!!
        assertEquals(AgyEventStatus.DENIED, ev.status)
    }

    @Test
    fun computesRealLineDiff() {
        val diff = AgyLineDiffBuilder.compute("line1\nhi\nline3", "line1\nhello\nworld\nline3")
        assertEquals(2, diff.added)
        assertEquals(1, diff.removed)
        assertTrue(diff.unifiedDiff.contains("-hi"))
        assertTrue(diff.unifiedDiff.contains("+hello"))
        assertTrue(diff.unifiedDiff.contains("+world"))
    }
}
