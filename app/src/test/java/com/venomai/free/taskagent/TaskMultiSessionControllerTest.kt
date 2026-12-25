package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskMultiSessionControllerTest {

    @Test
    fun canStartTask_enforcesHardMax3SimultaneousLimit() {
        val ctrl = TaskMultiSessionController()
        assertTrue(ctrl.canStartTask(emptySet(), "s1"))
        assertTrue(ctrl.canStartTask(setOf("s1"), "s2"))
        assertTrue(ctrl.canStartTask(setOf("s1", "s2"), "s3"))
        assertFalse(ctrl.canStartTask(setOf("s1", "s2", "s3"), "s4"))
        // Existing running session is allowed to stay keyed under itself
        assertTrue(ctrl.canStartTask(setOf("s1", "s2", "s3"), "s2"))
    }

    @Test
    fun isolatedPerSessionRuntime_doesNotOverwriteOtherSessions() {
        val ctrl = TaskMultiSessionController()
        ctrl.markStarted("a", "Working on A")
        ctrl.markStarted("b", "Working on B")

        ctrl.recordLiveStep("a", LiveWorkStep(icon = "cmd", title = "Step A1"))
        ctrl.updateStreamingPreview("a", "Preview A")
        ctrl.updateStreamingPreview("b", "Preview B")

        assertEquals(1, ctrl.runtimeFor("a")?.liveSteps?.size)
        assertEquals(0, ctrl.runtimeFor("b")?.liveSteps?.size)
        assertEquals("Preview A", ctrl.runtimeFor("a")?.streamingPreview)
        assertEquals("Preview B", ctrl.runtimeFor("b")?.streamingPreview)

        // Stopping session A leaves session B completely untouched
        ctrl.finishAndRemove("a")
        assertNull(ctrl.runtimeFor("a"))
        assertNotNull(ctrl.runtimeFor("b"))
        assertEquals("Preview B", ctrl.runtimeFor("b")?.streamingPreview)
    }

    @Test
    fun emitBackgroundCompletionIfNeeded_onlyFiresForNonActiveSessions() {
        val ctrl = TaskMultiSessionController()
        assertNull(ctrl.emitBackgroundCompletionIfNeeded("a", "a", "Session A", isError = false))
        val alert = ctrl.emitBackgroundCompletionIfNeeded("b", "a", "Session B", isError = false)
        assertNotNull(alert)
        assertEquals("b", alert?.sessionId)
        assertEquals("Session B", alert?.sessionTitle)
        assertEquals(false, alert?.isError)
        assertEquals("b", ctrl.completionAlertFlow.value?.sessionId)
        ctrl.dismissCompletionAlert()
        assertNull(ctrl.completionAlertFlow.value)
    }
}
