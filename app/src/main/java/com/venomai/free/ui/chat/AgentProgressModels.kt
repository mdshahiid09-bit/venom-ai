package com.venomai.free.ui.chat

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

@Serializable
enum class AgentStepStatus {
    PENDING,
    ACTIVE,
    DONE,
    FAILED
}

@Serializable
enum class AgentActionKind {
    THOUGHT,
    RAN,
    EXPLORED,
    EDITED,
    SEARCHED,
    INFO
}

@Serializable
data class AgentChecklistStep(
    val id: String,
    val label: String,
    val status: AgentStepStatus
)

@Serializable
data class AgentActionLog(
    val id: String,
    val kind: AgentActionKind,
    val title: String,
    val detail: String = "",
    val elapsedMs: Long = 0L,
    val status: AgentStepStatus = AgentStepStatus.DONE
)

@Serializable
data class AgentProgressCardState(
    val messageId: String,
    val isRunning: Boolean = false,
    val activeStatusLine: String = "",
    val totalThoughtMs: Long = 0L,
    val thoughtSummary: String = "",
    val actions: List<AgentActionLog> = emptyList(),
    val steps: List<AgentChecklistStep> = emptyList()
) {
    val completedStepsCount: Int
        get() = steps.count { it.status == AgentStepStatus.DONE }

    val totalStepsCount: Int
        get() = steps.size

    val failedStepsCount: Int
        get() = steps.count { it.status == AgentStepStatus.FAILED }

    val progressHeaderText: String
        get() {
            val base = "$completedStepsCount/$totalStepsCount steps"
            val trimmed = activeStatusLine.trim()
            return if (trimmed.isNotEmpty()) "$base · $trimmed" else base
        }
}

object AgentProgressUtils {
    const val MAX_DETAIL_CHARS: Int = 4000
    private const val TRUNCATION_SUFFIX: String = "\n… [truncated]"
    private val SECRET_KEY_REGEX = Regex(
        "(?i)(key|token|secret|password|authorization|api[_-]?key)=([^&\\s]+)"
    )

    fun truncateDetail(raw: String, maxChars: Int = MAX_DETAIL_CHARS): String {
        if (maxChars <= 0) return ""
        val sanitized = raw.replace(SECRET_KEY_REGEX) { match ->
            "${match.groupValues[1]}=[REDACTED]"
        }
        if (sanitized.length <= maxChars) return sanitized
        if (maxChars <= TRUNCATION_SUFFIX.length) {
            return sanitized.take(maxChars)
        }
        val keep = maxChars - TRUNCATION_SUFFIX.length
        return sanitized.take(keep) + TRUNCATION_SUFFIX
    }

    fun formatElapsed(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        return when {
            safeMs < 1000L -> "${safeMs}ms"
            safeMs < 60_000L -> String.format(Locale.US, "%.1fs", safeMs / 1000.0)
            else -> {
                val totalSeconds = safeMs / 1000L
                val minutes = totalSeconds / 60L
                val seconds = totalSeconds % 60L
                String.format(Locale.US, "%dm %02ds", minutes, seconds)
            }
        }
    }

    fun actionKindVerb(kind: AgentActionKind): String = when (kind) {
        AgentActionKind.THOUGHT -> "Thought"
        AgentActionKind.RAN -> "Ran"
        AgentActionKind.EXPLORED -> "Explored"
        AgentActionKind.EDITED -> "Edited"
        AgentActionKind.SEARCHED -> "Searched"
        AgentActionKind.INFO -> "Info"
    }

    fun classifyToolAction(toolName: String): AgentActionKind {
        val lower = toolName.trim().lowercase(Locale.US)
        return when {
            lower.contains("search") || lower.contains("google") || lower.contains("web") ||
                lower.contains("places") || lower.contains("weather") -> AgentActionKind.SEARCHED
            lower.startsWith("read_") || lower.startsWith("get_") || lower.startsWith("list_") ||
                lower.startsWith("scan_") || lower.startsWith("inspect_") || lower.startsWith("check_") ||
                lower.contains("_info") || lower.contains("_status") || lower.contains("agenda") ->
                AgentActionKind.EXPLORED
            lower.startsWith("set_") || lower.startsWith("edit_") || lower.startsWith("write_") ||
                lower.startsWith("save_") || lower.startsWith("update_") || lower.startsWith("create_") ||
                lower.startsWith("delete_") || lower.startsWith("remember") || lower.startsWith("forget") ||
                lower.startsWith("manage_") || lower.startsWith("change_") || lower.startsWith("switch_") ||
                lower.startsWith("venom_keyboard_") -> AgentActionKind.EDITED
            lower.isBlank() -> AgentActionKind.INFO
            else -> AgentActionKind.RAN
        }
    }

    fun humanizeToolLabel(toolName: String): String {
        val cleaned = toolName.trim().replace('_', ' ').replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return "Execute task"
        return cleaned.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
        }
    }

    fun summarizeToolArgs(args: JsonObject, maxLen: Int = 72): String {
        if (args.isEmpty()) return ""
        val sensitiveKeys = setOf("apikey", "api_key", "key", "token", "secret", "password", "auth")
        val parts = args.entries.take(3).map { (k, v) ->
            val safeValue = if (k.lowercase(Locale.US) in sensitiveKeys) {
                "[REDACTED]"
            } else {
                val raw = runCatching { v.jsonPrimitive.contentOrNull }.getOrNull() ?: v.toString()
                raw.replace('\n', ' ').trim().take(36)
            }
            "$k=$safeValue"
        }
        val joined = parts.joinToString(", ")
        val clipped = if (joined.length > maxLen) joined.take(maxLen - 1) + "…" else joined
        return if (args.size > 3) "$clipped (+${args.size - 3})" else clipped
    }

    fun formatActionTitle(toolName: String, argsSummary: String): String {
        val cleanName = toolName.trim().ifEmpty { "task" }
        return if (argsSummary.isBlank()) cleanName else "$cleanName ($argsSummary)"
    }

    fun startStep(
        state: AgentProgressCardState,
        stepId: String,
        action: AgentActionLog,
        statusLine: String
    ): AgentProgressCardState {
        val nextSteps = state.steps.map { step ->
            if (step.id == stepId) step.copy(status = AgentStepStatus.ACTIVE) else step
        }
        val hasStep = nextSteps.any { it.id == stepId }
        val finalSteps = if (hasStep) {
            nextSteps
        } else {
            nextSteps + AgentChecklistStep(
                id = stepId,
                label = humanizeToolLabel(action.title.substringBefore(" (")),
                status = AgentStepStatus.ACTIVE
            )
        }
        val existingIdx = state.actions.indexOfFirst { it.id == action.id }
        val nextActions = if (existingIdx >= 0) {
            state.actions.toMutableList().apply { this[existingIdx] = action }
        } else {
            state.actions + action
        }
        return state.copy(
            isRunning = true,
            activeStatusLine = statusLine,
            steps = finalSteps,
            actions = nextActions
        )
    }

    fun finishStep(
        state: AgentProgressCardState,
        stepId: String,
        actionId: String,
        finalStatus: AgentStepStatus,
        detail: String,
        elapsedMs: Long,
        totalThoughtMs: Long,
        statusLine: String? = null
    ): AgentProgressCardState {
        val truncated = truncateDetail(detail, MAX_DETAIL_CHARS)
        val safeElapsed = elapsedMs.coerceAtLeast(0L)
        val nextSteps = state.steps.map { step ->
            if (step.id == stepId) step.copy(status = finalStatus) else step
        }
        val nextActions = state.actions.map { act ->
            if (act.id == actionId) {
                act.copy(
                    status = finalStatus,
                    detail = truncated,
                    elapsedMs = safeElapsed
                )
            } else {
                act
            }
        }
        val resolvedStatusLine = statusLine ?: run {
            val nextPending = nextSteps.firstOrNull { it.status == AgentStepStatus.PENDING || it.status == AgentStepStatus.ACTIVE }
            when {
                nextPending != null -> "${nextPending.label}..."
                nextSteps.any { it.status == AgentStepStatus.FAILED } -> "Finished with errors"
                else -> "Completed"
            }
        }
        return state.copy(
            activeStatusLine = resolvedStatusLine,
            totalThoughtMs = totalThoughtMs.coerceAtLeast(state.totalThoughtMs),
            steps = nextSteps,
            actions = nextActions
        )
    }

    fun finalizeCard(
        state: AgentProgressCardState,
        totalThoughtMs: Long,
        failureMessage: String? = null
    ): AgentProgressCardState {
        val safeFailure = failureMessage?.trim().orEmpty()
        val hasFailure = safeFailure.isNotEmpty()
        val nextSteps = state.steps.map { step ->
            if (step.status == AgentStepStatus.ACTIVE) {
                step.copy(status = if (hasFailure) AgentStepStatus.FAILED else AgentStepStatus.DONE)
            } else {
                step
            }
        }
        val nextActions = state.actions.map { act ->
            if (act.status == AgentStepStatus.ACTIVE) {
                act.copy(
                    status = if (hasFailure) AgentStepStatus.FAILED else AgentStepStatus.DONE,
                    detail = if (hasFailure && act.detail.isBlank()) truncateDetail(safeFailure) else act.detail
                )
            } else {
                act
            }
        }
        val anyFailed = nextSteps.any { it.status == AgentStepStatus.FAILED } ||
            nextActions.any { it.status == AgentStepStatus.FAILED }
        val finalLine = when {
            hasFailure -> safeFailure.take(64)
            anyFailed -> "Completed with errors"
            else -> "Done"
        }
        return state.copy(
            isRunning = false,
            activeStatusLine = finalLine,
            totalThoughtMs = totalThoughtMs.coerceAtLeast(state.totalThoughtMs),
            steps = nextSteps,
            actions = nextActions
        )
    }
}
