package com.venomai.free.taskagent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyMultiAgentEngineTest {

    @Test
    fun sequentialExecution_runsInStrictOrderAndPassesPriorSummary() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val coordinator = AgyMultiAgentCoordinator(scope)
        val callOrder = mutableListOf<AgyAgentRole>()
        val receivedPrompts = mutableMapOf<AgyAgentRole, String>()

        coordinator.executeSequential("Fix build issue") { role, prompt, _ ->
            callOrder.add(role)
            receivedPrompts[role] = prompt
            Result.success(
                AgyAgentRunOutput(
                    summary = "${role.displayName} verified output",
                    rawLog = "${role.displayName} ran successfully",
                    touchedFiles = if (role == AgyAgentRole.CODER) listOf("app/Foo.kt") else emptyList(),
                    diffSummary = if (role == AgyAgentRole.CODER) "1 file changed" else "",
                    testOutput = if (role == AgyAgentRole.TESTER) "Tests: passed" else "",
                    passed = true
                )
            )
        }

        assertEquals(AgyAgentRole.SEQUENTIAL_ORDER, callOrder)
        assertTrue(receivedPrompts.getValue(AgyAgentRole.CODER).contains("Planner verified output"))
        assertTrue(receivedPrompts.getValue(AgyAgentRole.TESTER).contains("app/Foo.kt"))
        assertTrue(receivedPrompts.getValue(AgyAgentRole.REVIEWER).contains("Tests: passed"))
        assertEquals(AgyAgentRunStatus.PASSED, coordinator.state.value.agents[AgyAgentRole.REVIEWER]?.status)
        assertFalse(coordinator.state.value.isRunning)
        scope.cancel()
    }

    @Test
    fun parallelExecution_aggregatesResultsWithoutCorruptingSiblingOnFailure() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = AgyMultiAgentCoordinator(scope, maxParallelConcurrency = 2)

        coordinator.executeParallel(
            goal = "Audit repo",
            roles = listOf(AgyAgentRole.PLANNER, AgyAgentRole.REVIEWER)
        ) { role, _, _ ->
            delay(20L)
            if (role == AgyAgentRole.REVIEWER) {
                Result.failure(IllegalStateException("Engine returned non-zero exit"))
            } else {
                Result.success(
                    AgyAgentRunOutput(
                        summary = "Plan ready",
                        rawLog = "step 1\nstep 2",
                        passed = true
                    )
                )
            }
        }

        val st = coordinator.state.value
        assertEquals(AgyAgentRunStatus.PASSED, st.agents[AgyAgentRole.PLANNER]?.status)
        assertEquals("Plan ready", st.agents[AgyAgentRole.PLANNER]?.summary)
        assertEquals(AgyAgentRunStatus.FAILED, st.agents[AgyAgentRole.REVIEWER]?.status)
        assertTrue(st.agents[AgyAgentRole.REVIEWER]?.errorMessage?.contains("non-zero") == true)
        assertFalse(st.isRunning)
        scope.cancel()
    }

    @Test
    fun cancelRun_marksActiveAgentsCancelledNeverPassed() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = AgyMultiAgentCoordinator(scope)
        coordinator.setMode(AgyExecutionMode.PARALLEL)
        coordinator.setTaskGoal("Long running audit")

        coordinator.startRun { _, _, _ ->
            delay(5_000L)
            Result.success(AgyAgentRunOutput("Should not reach", "", passed = true))
        }

        delay(80L)
        coordinator.cancelRun()
        delay(50L)

        val st = coordinator.state.value
        assertFalse(st.isRunning)
        val activeStatuses = st.selectedParallelRoles.map { st.agents[it]?.status }
        assertTrue(activeStatuses.all { it == AgyAgentRunStatus.CANCELLED })
        scope.cancel()
    }

    @Test
    fun fileConflictDetection_preventsSilentOverwriteAndSupportsResolutions() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val coordinator = AgyMultiAgentCoordinator(scope)

        coordinator.executeSequential("Edit shared file") { role, _, _ ->
            val files = when (role) {
                AgyAgentRole.PLANNER -> listOf("app/Shared.kt")
                AgyAgentRole.CODER -> listOf("app/Shared.kt", "app/New.kt")
                else -> emptyList()
            }
            Result.success(AgyAgentRunOutput("${role.displayName} done", "", touchedFiles = files, passed = true))
        }

        val st = coordinator.state.value
        // Sequential stopped cleanly at CODER due to explicit conflict on app/Shared.kt
        assertEquals(1, st.pendingConflicts.size)
        val conflict = st.pendingConflicts.first()
        assertEquals("app/Shared.kt", conflict.filePath)
        assertEquals(AgyAgentRole.PLANNER, conflict.existingOwner)
        assertEquals(AgyAgentRole.CODER, conflict.conflictingAgent)
        // Ownership of app/Shared.kt was NOT silently overwritten
        assertEquals(AgyAgentRole.PLANNER, st.sharedContext.touchedFiles["app/Shared.kt"])
        // Non-conflicting file was safely tracked
        assertEquals(AgyAgentRole.CODER, st.sharedContext.touchedFiles["app/New.kt"])

        // KEEP_EXISTING clears warning and preserves original owner
        val kept = AgyMultiAgentHelpers.applyConflictResolution(st, conflict, AgyConflictResolution.KEEP_EXISTING)
        assertTrue(kept.pendingConflicts.isEmpty())
        assertEquals(AgyAgentRole.PLANNER, kept.sharedContext.touchedFiles["app/Shared.kt"])
        scope.cancel()
    }

    @Test
    fun extractTouchedFiles_parsesGitDiffAndStatusPaths() {
        val sample = """
            diff --git a/app/A.kt b/app/A.kt
            M app/src/main/B.kt
            ?? app/src/test/C.kt
        """.trimIndent()
        val files = AgyMultiAgentHelpers.extractTouchedFiles(sample)
        assertTrue(files.contains("app/A.kt"))
        assertTrue(files.contains("app/src/main/B.kt"))
        assertTrue(files.contains("app/src/test/C.kt"))
    }
}
