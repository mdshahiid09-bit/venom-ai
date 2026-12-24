package com.venomai.free.taskagent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class AgyAgentRole(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isReadOnly: Boolean
) {
    PLANNER("planner", "Planner", "Ordered steps & affected files", isReadOnly = true),
    CODER("coder", "Coder", "Applies edits & prepares diffs", isReadOnly = false),
    TESTER("tester", "Tester", "Runs real tests & reports pass/fail", isReadOnly = true),
    REVIEWER("reviewer", "Reviewer", "Audits diff, edge cases & safety", isReadOnly = true);

    companion object {
        val SEQUENTIAL_ORDER: List<AgyAgentRole> = listOf(PLANNER, CODER, TESTER, REVIEWER)
    }
}

enum class AgyExecutionMode(val label: String) {
    SEQUENTIAL("Sequential"),
    PARALLEL("Parallel")
}

enum class AgyAgentRunStatus(val label: String) {
    IDLE("Idle"),
    RUNNING("Running"),
    PASSED("Passed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

enum class AgyConflictResolution {
    KEEP_EXISTING,
    RETRY_AGENT,
    SKIP_FILE
}

data class AgySharedRunContext(
    val taskGoal: String = "",
    val touchedFiles: Map<String, AgyAgentRole> = emptyMap(),
    val diffSummary: String = "",
    val testOutput: String = "",
    val summariesByRole: Map<AgyAgentRole, String> = emptyMap()
)

data class AgyFileConflict(
    val filePath: String,
    val existingOwner: AgyAgentRole,
    val conflictingAgent: AgyAgentRole,
    val pendingSummary: String = "",
    val resolved: Boolean = false,
    val resolution: AgyConflictResolution? = null
)

data class AgyAgentRunOutput(
    val summary: String,
    val rawLog: String,
    val touchedFiles: List<String> = emptyList(),
    val diffSummary: String = "",
    val testOutput: String = "",
    val passed: Boolean = true,
    val errorMessage: String? = null
)

data class AgyAgentCardState(
    val role: AgyAgentRole,
    val status: AgyAgentRunStatus = AgyAgentRunStatus.IDLE,
    val startedAtMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val summary: String = "",
    val logEntries: List<LogLineEntry> = emptyList(),
    val touchedFiles: List<String> = emptyList(),
    val logsExpanded: Boolean = false,
    val errorMessage: String? = null
)

data class AgyMultiAgentUiState(
    val mode: AgyExecutionMode = AgyExecutionMode.SEQUENTIAL,
    val selectedParallelRoles: Set<AgyAgentRole> = setOf(AgyAgentRole.PLANNER, AgyAgentRole.REVIEWER),
    val taskGoal: String = "",
    val isRunning: Boolean = false,
    val sharedContext: AgySharedRunContext = AgySharedRunContext(),
    val agents: Map<AgyAgentRole, AgyAgentCardState> = AgyAgentRole.entries.associateWith { AgyAgentCardState(it) },
    val pendingConflicts: List<AgyFileConflict> = emptyList()
)

typealias AgyAgentRunner = suspend (role: AgyAgentRole, prompt: String, context: AgySharedRunContext) -> Result<AgyAgentRunOutput>

object AgyMultiAgentHelpers {
    private val diffGitRegex = Regex("^diff --git a/\\S+ b/(\\S+)", RegexOption.MULTILINE)
    private val gitStatusLineRegex = Regex("^\\s*[MADRCU?]{1,2}\\s+(\\S+)$", RegexOption.MULTILINE)

    /**
     * Extracts real file paths mentioned in git diff or git status output.
     * Never invents files.
     */
    fun extractTouchedFiles(output: String): List<String> {
        if (output.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()
        diffGitRegex.findAll(output).forEach { m ->
            val path = m.groupValues[1].trim()
            if (path.isNotEmpty() && path != "/dev/null") found.add(path)
        }
        gitStatusLineRegex.findAll(output).forEach { m ->
            val path = m.groupValues[1].trim()
            if (path.isNotEmpty() && (path.contains('/') || path.contains('.'))) found.add(path)
        }
        return found.toList()
    }

    /**
     * Detects overlapping edits to the same file path by two different agents.
     * NEVER silently overwrites — callers must surface an explicit Conflict Warning card.
     */
    fun detectFileConflicts(
        existingOwners: Map<String, AgyAgentRole>,
        incomingAgent: AgyAgentRole,
        proposedFiles: List<String>,
        pendingSummary: String = ""
    ): List<AgyFileConflict> {
        if (proposedFiles.isEmpty()) return emptyList()
        val conflicts = ArrayList<AgyFileConflict>()
        for (rawPath in proposedFiles.distinct()) {
            val clean = rawPath.trim()
            if (clean.isEmpty()) continue
            val owner = existingOwners[clean]
            if (owner != null && owner != incomingAgent) {
                conflicts.add(
                    AgyFileConflict(
                        filePath = clean,
                        existingOwner = owner,
                        conflictingAgent = incomingAgent,
                        pendingSummary = pendingSummary
                    )
                )
            }
        }
        return conflicts
    }

    /**
     * Builds a concise role-scoped prompt using real shared context from previous agents.
     */
    fun buildPromptForAgent(
        role: AgyAgentRole,
        context: AgySharedRunContext,
        mode: AgyExecutionMode
    ): String = buildString {
        append("[AGENT: ${role.displayName} | MODE: ${mode.label}]\n")
        append("Task Goal: ${context.taskGoal.trim()}\n")
        if (context.touchedFiles.isNotEmpty()) {
            append("Touched Files: ")
            append(context.touchedFiles.entries.joinToString(", ") { "${it.key} (${it.value.displayName})" })
            append("\n")
        }
        if (context.summariesByRole.isNotEmpty()) {
            append("Verified Prior Agent Summaries:\n")
            context.summariesByRole.forEach { (r, sum) ->
                append("- ${r.displayName}: ${sum.take(400)}\n")
            }
        }
        if (context.diffSummary.isNotBlank()) {
            append("Diff Summary:\n${context.diffSummary.take(600)}\n")
        }
        if (context.testOutput.isNotBlank()) {
            append("Test Output:\n${context.testOutput.take(600)}\n")
        }
        append("\nRole Instructions:\n")
        when (role) {
            AgyAgentRole.PLANNER -> append("Break the goal into concise ordered steps and list exact affected files. Read-only — do not edit files.")
            AgyAgentRole.CODER -> append("Apply minimal scoped edits for the goal and report exact diff summary and modified files.")
            AgyAgentRole.TESTER -> append("Run relevant unit tests/checks honestly and report real pass/fail output. NEVER fake passing tests.")
            AgyAgentRole.REVIEWER -> append("Audit changes for bugs, edge cases, missing tests, and safety rules. Read-only — never silently overwrite files.")
        }
    }

    fun applyConflictResolution(
        state: AgyMultiAgentUiState,
        conflict: AgyFileConflict,
        resolution: AgyConflictResolution
    ): AgyMultiAgentUiState {
        val updatedConflicts = state.pendingConflicts.filterNot {
            it.filePath == conflict.filePath && it.conflictingAgent == conflict.conflictingAgent
        }
        val nextTouched = state.sharedContext.touchedFiles.toMutableMap()
        when (resolution) {
            AgyConflictResolution.KEEP_EXISTING -> {
                nextTouched[conflict.filePath] = conflict.existingOwner
            }
            AgyConflictResolution.SKIP_FILE -> {
                // Keep existing owner untouched and skip conflicting agent's edit to this file
                nextTouched[conflict.filePath] = conflict.existingOwner
            }
            AgyConflictResolution.RETRY_AGENT -> {
                // Allow caller to re-run conflicting agent with current shared context
            }
        }
        return state.copy(
            sharedContext = state.sharedContext.copy(touchedFiles = nextTouched),
            pendingConflicts = updatedConflicts
        )
    }

    fun formatElapsedLabel(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"
    }
}

/**
 * Real coroutine-based coordinator for the 4-Agent system.
 * Supports Sequential (`Planner -> Coder -> Tester -> Reviewer`) and bounded Parallel execution,
 * shared run context, explicit file-conflict warnings, safe cancellation, and per-agent retry.
 *
 * ZERO fake outputs — every result comes strictly from [runner].
 */
class AgyMultiAgentCoordinator(
    private val scope: CoroutineScope,
    private val maxParallelConcurrency: Int = 3,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private val _state = MutableStateFlow(AgyMultiAgentUiState())
    val state: StateFlow<AgyMultiAgentUiState> = _state.asStateFlow()

    private var activeRunJob: Job? = null
    private val agentLogBuffers = AgyAgentRole.entries.associateWith {
        BoundedLogRingBuffer(maxLines = 250)
    }

    fun setMode(mode: AgyExecutionMode) {
        _state.update { it.copy(mode = mode) }
    }

    fun setTaskGoal(goal: String) {
        _state.update { it.copy(taskGoal = goal) }
    }

    fun toggleParallelRole(role: AgyAgentRole) {
        _state.update { st ->
            val next = st.selectedParallelRoles.toMutableSet()
            if (role in next) {
                if (next.size > 1) next.remove(role)
            } else {
                next.add(role)
            }
            st.copy(selectedParallelRoles = next)
        }
    }

    fun toggleAgentLogsExpanded(role: AgyAgentRole) {
        _state.update { st ->
            val cur = st.agents[role] ?: AgyAgentCardState(role)
            st.copy(agents = st.agents + (role to cur.copy(logsExpanded = !cur.logsExpanded)))
        }
    }

    fun startRun(runner: AgyAgentRunner) {
        val current = _state.value
        val goal = current.taskGoal.trim()
        if (goal.isEmpty()) return
        activeRunJob?.cancel()
        activeRunJob = scope.launch {
            if (current.mode == AgyExecutionMode.SEQUENTIAL) {
                executeSequential(goal, AgyAgentRole.SEQUENTIAL_ORDER, runner)
            } else {
                val roles = AgyAgentRole.SEQUENTIAL_ORDER.filter { it in current.selectedParallelRoles }
                    .ifEmpty { listOf(AgyAgentRole.PLANNER, AgyAgentRole.REVIEWER) }
                executeParallel(goal, roles, runner)
            }
        }
    }

    suspend fun executeSequential(
        goal: String,
        roles: List<AgyAgentRole> = AgyAgentRole.SEQUENTIAL_ORDER,
        runner: AgyAgentRunner
    ) {
        resetForRun(goal, roles)
        try {
            for (role in roles) {
                val ok = runSingleAgent(role, AgyExecutionMode.SEQUENTIAL, runner)
                if (!ok) break
                // Pause sequential pipeline if an explicit file conflict needs user decision
                if (_state.value.pendingConflicts.isNotEmpty()) break
            }
        } catch (ce: CancellationException) {
            markRunningAgentsCancelled()
            throw ce
        } finally {
            _state.update { it.copy(isRunning = false) }
        }
    }

    suspend fun executeParallel(
        goal: String,
        roles: List<AgyAgentRole>,
        runner: AgyAgentRunner
    ) {
        resetForRun(goal, roles)
        val semaphore = Semaphore(maxParallelConcurrency.coerceAtLeast(1))
        try {
            supervisorScope {
                roles.map { role ->
                    async {
                        semaphore.withPermit {
                            runSingleAgent(role, AgyExecutionMode.PARALLEL, runner)
                        }
                    }
                }.awaitAll()
            }
        } catch (ce: CancellationException) {
            markRunningAgentsCancelled()
            throw ce
        } finally {
            _state.update { it.copy(isRunning = false) }
        }
    }

    fun retryAgent(role: AgyAgentRole, runner: AgyAgentRunner) {
        val current = _state.value
        if (current.taskGoal.isBlank()) return
        activeRunJob?.cancel()
        activeRunJob = scope.launch {
            _state.update { it.copy(isRunning = true) }
            try {
                runSingleAgent(role, current.mode, runner)
            } catch (ce: CancellationException) {
                markRunningAgentsCancelled()
                throw ce
            } finally {
                _state.update { it.copy(isRunning = false) }
            }
        }
    }

    fun resolveConflict(
        conflict: AgyFileConflict,
        resolution: AgyConflictResolution,
        runner: AgyAgentRunner
    ) {
        _state.update { AgyMultiAgentHelpers.applyConflictResolution(it, conflict, resolution) }
        if (resolution == AgyConflictResolution.RETRY_AGENT) {
            retryAgent(conflict.conflictingAgent, runner)
        }
    }

    fun cancelRun() {
        activeRunJob?.cancel()
        activeRunJob = null
        markRunningAgentsCancelled()
        _state.update { it.copy(isRunning = false) }
    }

    private fun resetForRun(goal: String, roles: List<AgyAgentRole>) {
        agentLogBuffers.values.forEach { it.clear() }
        val freshAgents = AgyAgentRole.entries.associateWith { role ->
            AgyAgentCardState(
                role = role,
                status = AgyAgentRunStatus.IDLE,
                summary = if (role in roles) "" else "Not selected for this run."
            )
        }
        _state.value = _state.value.copy(
            taskGoal = goal,
            isRunning = true,
            sharedContext = AgySharedRunContext(taskGoal = goal),
            agents = freshAgents,
            pendingConflicts = emptyList()
        )
    }

    private suspend fun runSingleAgent(
        role: AgyAgentRole,
        mode: AgyExecutionMode,
        runner: AgyAgentRunner
    ): Boolean {
        val startMs = nowMs()
        val buf = agentLogBuffers.getValue(role)
        buf.clear()
        val snapshotCtx = _state.value.sharedContext
        val prompt = AgyMultiAgentHelpers.buildPromptForAgent(role, snapshotCtx, mode)

        _state.update { st ->
            st.copy(
                agents = st.agents + (role to AgyAgentCardState(
                    role = role,
                    status = AgyAgentRunStatus.RUNNING,
                    startedAtMs = startMs,
                    logsExpanded = st.agents[role]?.logsExpanded ?: false
                ))
            )
        }

        val result = try {
            runner(role, prompt, snapshotCtx)
        } catch (ce: CancellationException) {
            val elapsed = (nowMs() - startMs).coerceAtLeast(0L)
            buf.append("[CANCELLED] Agent cancelled.")
            _state.update { st ->
                val cur = st.agents[role] ?: AgyAgentCardState(role)
                st.copy(
                    agents = st.agents + (role to cur.copy(
                        status = AgyAgentRunStatus.CANCELLED,
                        elapsedMs = elapsed,
                        logEntries = buf.snapshot(),
                        errorMessage = "Cancelled by user."
                    ))
                )
            }
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }

        val elapsed = (nowMs() - startMs).coerceAtLeast(0L)
        return result.fold(
            onSuccess = { out ->
                if (out.rawLog.isNotBlank()) buf.appendBlock(out.rawLog)
                val extractedFiles = (out.touchedFiles + AgyMultiAgentHelpers.extractTouchedFiles(out.rawLog)).distinct()
                val newConflicts = AgyMultiAgentHelpers.detectFileConflicts(
                    existingOwners = _state.value.sharedContext.touchedFiles,
                    incomingAgent = role,
                    proposedFiles = extractedFiles,
                    pendingSummary = out.summary
                )
                val conflictPaths = newConflicts.map { it.filePath }.toSet()
                val finalStatus = if (out.passed) AgyAgentRunStatus.PASSED else AgyAgentRunStatus.FAILED

                _state.update { st ->
                    val nextTouched = st.sharedContext.touchedFiles.toMutableMap()
                    // Only claim ownership of NON-conflicting files — NEVER silently overwrite!
                    extractedFiles.filterNot { it in conflictPaths }.forEach { path ->
                        if (!nextTouched.containsKey(path)) nextTouched[path] = role
                    }
                    val nextCtx = st.sharedContext.copy(
                        touchedFiles = nextTouched,
                        diffSummary = out.diffSummary.ifBlank { st.sharedContext.diffSummary },
                        testOutput = out.testOutput.ifBlank { st.sharedContext.testOutput },
                        summariesByRole = st.sharedContext.summariesByRole + (role to out.summary)
                    )
                    val cur = st.agents[role] ?: AgyAgentCardState(role)
                    st.copy(
                        sharedContext = nextCtx,
                        pendingConflicts = st.pendingConflicts + newConflicts,
                        agents = st.agents + (role to cur.copy(
                            status = finalStatus,
                            elapsedMs = elapsed,
                            summary = out.summary,
                            logEntries = buf.snapshot(),
                            touchedFiles = extractedFiles,
                            errorMessage = out.errorMessage
                        ))
                    )
                }
                out.passed
            },
            onFailure = { err ->
                val msg = err.message?.takeIf { it.isNotBlank() } ?: "Agent execution failed."
                buf.append("[ERROR] $msg")
                _state.update { st ->
                    val cur = st.agents[role] ?: AgyAgentCardState(role)
                    st.copy(
                        agents = st.agents + (role to cur.copy(
                            status = AgyAgentRunStatus.FAILED,
                            elapsedMs = elapsed,
                            summary = "",
                            logEntries = buf.snapshot(),
                            errorMessage = msg
                        ))
                    )
                }
                false
            }
        )
    }

    private fun markRunningAgentsCancelled() {
        val now = nowMs()
        _state.update { st ->
            val updated = st.agents.mapValues { (role, card) ->
                if (card.status == AgyAgentRunStatus.RUNNING) {
                    val buf = agentLogBuffers.getValue(role)
                    buf.append("[CANCELLED]")
                    card.copy(
                        status = AgyAgentRunStatus.CANCELLED,
                        elapsedMs = if (card.startedAtMs > 0L) (now - card.startedAtMs).coerceAtLeast(0L) else card.elapsedMs,
                        logEntries = buf.snapshot(),
                        errorMessage = "Cancelled by user."
                    )
                } else {
                    card
                }
            }
            st.copy(agents = updated)
        }
    }
}
