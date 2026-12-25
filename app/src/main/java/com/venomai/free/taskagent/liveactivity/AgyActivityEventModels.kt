package com.venomai.free.taskagent.liveactivity

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.Locale

@Serializable
enum class AgyEventKind {
    THOUGHT,
    PLAN,
    FILE_READ,
    FILE_SEARCH,
    FILE_CREATE,
    FILE_EDIT,
    FILE_DELETE,
    COMMAND,
    WEB_SEARCH,
    SUBAGENT,
    MESSAGE,
    ERROR,
    RESULT
}

@Serializable
enum class AgyEventStatus {
    RUNNING,
    DONE,
    FAILED,
    DENIED,
    CANCELLED
}

@Serializable
data class AgyPlanItem(
    val title: String,
    val status: String // "pending", "in_progress", "done", "skipped", "failed"
)

@Serializable
data class AgyActivityEvent(
    val id: String,
    val sessionId: String,
    val turnId: String,
    val conversationId: String = "",
    val stepIndex: Int = -1,
    val kind: AgyEventKind,
    val status: AgyEventStatus = AgyEventStatus.RUNNING,
    val title: String,
    val detail: String = "",
    val filePath: String = "",
    val linesInfo: String = "",
    val query: String = "",
    val command: String = "",
    val commandOutput: String = "",
    val exitCode: Int? = null,
    val thinkingText: String = "",
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val diffText: String = "",
    val planItems: List<AgyPlanItem> = emptyList(),
    val startedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val durationMs: Long? = null,
    val source: String = "stream",
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val thinkingTokens: Int? = null
)

@Serializable
data class AgyApprovalRequest(
    val id: String,
    val sessionId: String,
    val toolName: String,
    val command: String,
    val cwd: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class AgyChangedFileRecord(
    val path: String, // relative path inside workspace
    val absolutePath: String,
    val changeType: String, // "CREATED", "EDITED", "DELETED"
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val diffText: String = "",
    val isBinary: Boolean = false,
    val undone: Boolean = false
)

@Serializable
data class AgyTurnSummary(
    val turnId: String,
    val sessionId: String,
    val status: String, // "COMPLETED", "FAILED", "CANCELLED"
    val durationMs: Long,
    val stepCount: Int,
    val commandCount: Int,
    val changedFiles: List<AgyChangedFileRecord> = emptyList(),
    val totalAdded: Int = 0,
    val totalRemoved: Int = 0,
    val snapshotAvailable: Boolean = false,
    val snapshotCommitSha: String = "",
    val snapshotNote: String = "",
    val workspaceDir: String = "",
    val previewUrl: String = "",
    val finishedAtMs: Long = System.currentTimeMillis()
)

/**
 * Redacts API keys, tokens, and secrets before storing, displaying, logging, or notifying.
 */
object AgySecretMasker {
    private val patterns = listOf(
        Regex("\\bAIza[0-9A-Za-z\\-_]{20,}\\b") to "[REDACTED_KEY]",
        Regex("\\bsk-[0-9A-Za-z\\-_]{16,}\\b") to "[REDACTED_KEY]",
        Regex("\\bgh[pousr]_[0-9A-Za-z]{20,}\\b") to "[REDACTED_TOKEN]",
        Regex("\\b(Bearer\\s+)[0-9A-Za-z.\\-_]{12,}", RegexOption.IGNORE_CASE) to "$1[REDACTED]",
        Regex("([?&](?:key|token|access_token|api_key|apikey)=)[^&\\s\"'`]+", RegexOption.IGNORE_CASE) to "$1[REDACTED]",
        Regex("((?:API_KEY|TOKEN|SECRET|PASSWORD|OAUTH_TOKEN|GEMINI_API_KEY)\\s*[=:]\\s*[\"']?)[^\\s\"'`,;]+", RegexOption.IGNORE_CASE) to "$1[REDACTED]"
    )

    fun mask(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        var out: String = raw
        for ((re, rep) in patterns) {
            out = re.replace(out, rep)
        }
        return out
    }
}

/**
 * Pure Kotlin unified diff helper built from real before/after text content.
 * Caps diff line count safely so huge files never stall Compose layout.
 */
object AgyLineDiffBuilder {
    data class DiffResult(
        val added: Int,
        val removed: Int,
        val unifiedDiff: String
    )

    fun compute(before: String, after: String, maxLines: Int = 220): DiffResult {
        val a = before.replace("\r\n", "\n").lines()
        val b = after.replace("\r\n", "\n").lines()
        if (a == b) return DiffResult(0, 0, "")
        // Simple prefix/suffix trim keeps common edits O(N) & tiny memory on Android
        var start = 0
        while (start < a.size && start < b.size && a[start] == b[start]) start++
        var endA = a.size - 1
        var endB = b.size - 1
        while (endA >= start && endB >= start && a[endA] == b[endB]) {
            endA--; endB--
        }
        val remLines = if (endA >= start) a.subList(start, endA + 1) else emptyList()
        val addLines = if (endB >= start) b.subList(start, endB + 1) else emptyList()
        val sb = StringBuilder()
        var written = 0
        sb.append("@@ -${start + 1},${remLines.size} +${start + 1},${addLines.size} @@\n")
        val ctxBefore = (start - 2).coerceAtLeast(0)
        for (i in ctxBefore until start) {
            if (written++ >= maxLines) break
            sb.append(' ').append(a[i]).append('\n')
        }
        for (l in remLines) {
            if (written++ >= maxLines) break
            sb.append('-').append(l).append('\n')
        }
        for (l in addLines) {
            if (written++ >= maxLines) break
            sb.append('+').append(l).append('\n')
        }
        val ctxAfterStart = endA + 1
        val ctxAfterEnd = (ctxAfterStart + 2).coerceAtMost(a.size)
        for (i in ctxAfterStart until ctxAfterEnd) {
            if (written++ >= maxLines) break
            sb.append(' ').append(a[i]).append('\n')
        }
        if (remLines.size + addLines.size > maxLines) {
            sb.append("... (truncated)\n")
        }
        return DiffResult(addLines.size, remLines.size, sb.toString().trimEnd())
    }
}

sealed interface AgyTimelineDisplayRow {
    val key: String

    data class SingleEvent(val event: AgyActivityEvent) : AgyTimelineDisplayRow {
        override val key: String get() = "ev_${event.id}"
    }

    data class GroupedReads(
        override val key: String,
        val events: List<AgyActivityEvent>
    ) : AgyTimelineDisplayRow
}

/**
 * Merges real `stream-json` and `transcript.jsonl` events into one deduplicated timeline.
 * Tolerates partial JSON lines and unknown events without crashing.
 */
object AgyActivityMerger {
    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseNdjsonToEvent(
        rawLine: String,
        sessionId: String,
        turnId: String,
        nowMs: Long = System.currentTimeMillis()
    ): AgyActivityEvent? {
        val trimmed = rawLine.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        val obj = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return null
        return parseBridgeActivityObject(obj, sessionId, turnId, nowMs)
    }

    fun parseBridgeActivityObject(
        obj: JsonObject,
        sessionId: String,
        turnId: String,
        nowMs: Long = System.currentTimeMillis()
    ): AgyActivityEvent? {
        val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase(Locale.ROOT)
        if (type != "activity") return null

        val source = obj["source"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "stream" }
        val eventKindRaw = obj["eventKind"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase(Locale.ROOT)
        val stepType = obj["stepType"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase(Locale.ROOT)
        val convId = obj["conversationId"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val stepIndex = obj["stepIndex"]?.jsonPrimitive?.intOrNull ?: -1
        val rawState = obj["state"]?.jsonPrimitive?.contentOrNull.orEmpty().uppercase(Locale.ROOT)
        val toolName = obj["toolName"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        val params = obj["parameters"] as? JsonObject
        val rawOutput = AgySecretMasker.mask(obj["output"]?.jsonPrimitive?.contentOrNull.orEmpty())
        val rawError = AgySecretMasker.mask(obj["error"]?.jsonPrimitive?.contentOrNull.orEmpty())
        val durMs = obj["durationSeconds"]?.jsonPrimitive?.doubleOrNull?.let { (it * 1000.0).toLong().coerceAtLeast(0L) }
        val exitCode = obj["exitCode"]?.jsonPrimitive?.intOrNull
            ?: extractExitCodeFromOutput(rawOutput)
        val usage = obj["usage"] as? JsonObject
        val inTok = usage?.get("input_tokens")?.jsonPrimitive?.intOrNull
        val outTok = usage?.get("output_tokens")?.jsonPrimitive?.intOrNull
        val thinkTok = usage?.get("thinking_tokens")?.jsonPrimitive?.intOrNull

        val status = when {
            rawError.contains("denied", ignoreCase = true) || rawState == "DENIED" -> AgyEventStatus.DENIED
            rawState == "CANCELLED" -> AgyEventStatus.CANCELLED
            rawState == "ERROR" || rawState == "FAILED" || (exitCode != null && exitCode != 0) -> AgyEventStatus.FAILED
            rawState == "DONE" || rawState == "SUCCESS" || rawState == "COMPLETED" -> AgyEventStatus.DONE
            else -> AgyEventStatus.RUNNING
        }

        val eventKey = if (convId.isNotBlank() && stepIndex >= 0) {
            "${turnId}_${convId}_$stepIndex"
        } else {
            "${turnId}_${source}_${eventKindRaw}_${stepIndex}_$nowMs"
        }

        // 1. Real Thinking text (from transcript.jsonl)
        if (eventKindRaw == "thought") {
            val thinking = AgySecretMasker.mask(obj["thinking"]?.jsonPrimitive?.contentOrNull.orEmpty()).trim()
            if (thinking.isBlank()) return null
            return AgyActivityEvent(
                id = "${eventKey}_thought",
                sessionId = sessionId,
                turnId = turnId,
                conversationId = convId,
                stepIndex = stepIndex,
                kind = AgyEventKind.THOUGHT,
                status = AgyEventStatus.DONE,
                title = "Thought",
                thinkingText = thinking,
                startedAtMs = nowMs,
                updatedAtMs = nowMs,
                source = source
            )
        }

        // 2. Real Plan checklist (from transcript.jsonl update_steps)
        if (eventKindRaw == "plan") {
            val itemsArr = obj["planSteps"] as? JsonArray ?: return null
            val items = itemsArr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val t = o["title"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                val st = o["status"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase(Locale.ROOT).ifBlank { "pending" }
                if (t.isBlank()) null else AgyPlanItem(title = t, status = st)
            }
            if (items.isEmpty()) return null
            return AgyActivityEvent(
                id = "${turnId}_plan_latest",
                sessionId = sessionId,
                turnId = turnId,
                conversationId = convId,
                stepIndex = stepIndex,
                kind = AgyEventKind.PLAN,
                status = if (items.all { it.status == "done" || it.status == "skipped" }) AgyEventStatus.DONE else AgyEventStatus.RUNNING,
                title = "Plan",
                planItems = items,
                startedAtMs = nowMs,
                updatedAtMs = nowMs,
                source = source
            )
        }

        // 3. Turn Result
        if (eventKindRaw == "result") {
            return AgyActivityEvent(
                id = "${turnId}_result",
                sessionId = sessionId,
                turnId = turnId,
                conversationId = convId,
                stepIndex = stepIndex,
                kind = AgyEventKind.RESULT,
                status = if (status == AgyEventStatus.FAILED) AgyEventStatus.FAILED else AgyEventStatus.DONE,
                title = if (status == AgyEventStatus.FAILED) "Task failed" else "Result",
                detail = rawError,
                startedAtMs = nowMs,
                updatedAtMs = nowMs,
                durationMs = durMs,
                source = source,
                inputTokens = inTok,
                outputTokens = outTok,
                thinkingTokens = thinkTok
            )
        }

        // 4. Transcript tool_result enrichment (merges into existing tool step by stepIndex)
        if (eventKindRaw == "tool_result") {
            if (stepIndex < 0) return null
            return AgyActivityEvent(
                id = eventKey,
                sessionId = sessionId,
                turnId = turnId,
                conversationId = convId,
                stepIndex = stepIndex,
                kind = if (rawError.isNotBlank()) AgyEventKind.ERROR else AgyEventKind.COMMAND,
                status = status,
                title = "",
                commandOutput = cleanCommandOutput(rawOutput),
                exitCode = exitCode,
                detail = rawError,
                updatedAtMs = nowMs,
                source = source
            )
        }

        // 5. Agent text delta / response step (only if real text exists; skip empty usage-only rows)
        if (stepType == "agent_response") {
            val delta = obj["textDelta"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (delta.isBlank()) return null
            return AgyActivityEvent(
                id = eventKey,
                sessionId = sessionId,
                turnId = turnId,
                conversationId = convId,
                stepIndex = stepIndex,
                kind = AgyEventKind.MESSAGE,
                status = status,
                title = "Message",
                detail = AgySecretMasker.mask(delta),
                startedAtMs = nowMs,
                updatedAtMs = nowMs,
                durationMs = durMs,
                source = source,
                inputTokens = inTok,
                outputTokens = outTok,
                thinkingTokens = thinkTok
            )
        }

        // 6. Skip echoed user_input step
        if (stepType == "user_input") return null

        // 7. Tool call / update
        if (toolName.isNotBlank()) {
            val lower = toolName.lowercase(Locale.ROOT)
            val path = AgySecretMasker.mask(extractParam(params, "Path", "path", "file_path", "target_file", "filename", "TargetFile"))
            val shortName = if (path.isNotBlank()) File(path).name else ""
            val cmd = AgySecretMasker.mask(extractParam(params, "CommandLine", "command", "cmd"))
            val query = AgySecretMasker.mask(extractParam(params, "query", "Query", "pattern", "Pattern", "glob"))
            val linesInfo = buildLinesInfo(params, rawOutput)
            val beforeText = extractParam(params, "Target", "old_str")
            val afterText = extractParam(params, "Replacement", "new_str")
            val diffRes = if (beforeText.isNotEmpty() || afterText.isNotEmpty()) {
                AgyLineDiffBuilder.compute(beforeText, afterText)
            } else null

            val kind = when {
                lower in setOf("run_command", "bash", "shell", "terminal", "command_status") -> AgyEventKind.COMMAND
                lower in setOf("read_file", "view_file", "cat") -> AgyEventKind.FILE_READ
                lower in setOf("grep_search", "find_by_name", "list_dir", "search_files") -> AgyEventKind.FILE_SEARCH
                lower in setOf("write_file", "write_to_file", "create_file") -> AgyEventKind.FILE_CREATE
                lower in setOf("edit_file", "replace_file_content", "multi_replace_file_content", "sed_file", "notebook_edit") -> AgyEventKind.FILE_EDIT
                lower.contains("delete") || lower.contains("remove") -> AgyEventKind.FILE_DELETE
                lower in setOf("search_web", "read_url_content") -> AgyEventKind.WEB_SEARCH
                lower.contains("subagent") || lower == "invoke_subagent" -> AgyEventKind.SUBAGENT
                else -> AgyEventKind.COMMAND
            }

            val title = when (kind) {
                AgyEventKind.COMMAND -> cmd.lineSequence().firstOrNull()?.take(72)?.ifBlank { toolName } ?: toolName
                AgyEventKind.FILE_READ -> if (shortName.isNotBlank()) shortName else "Reading file"
                AgyEventKind.FILE_SEARCH -> if (query.isNotBlank()) query.take(60) else (shortName.ifBlank { "Searching files" })
                AgyEventKind.FILE_CREATE -> if (shortName.isNotBlank()) "Created $shortName" else "Creating file"
                AgyEventKind.FILE_EDIT -> if (shortName.isNotBlank()) "Edited $shortName" else "Editing file"
                AgyEventKind.FILE_DELETE -> if (shortName.isNotBlank()) "Deleted $shortName" else "Deleting file"
                AgyEventKind.WEB_SEARCH -> if (query.isNotBlank()) query.take(64) else "Web search"
                AgyEventKind.SUBAGENT -> extractParam(params, "Role", "TypeName").ifBlank { "Subagent" }
                else -> toolName
            }

            val cleanedOut = if (kind == AgyEventKind.COMMAND) cleanCommandOutput(rawOutput) else rawOutput

            return AgyActivityEvent(
                id = eventKey,
                sessionId = sessionId,
                turnId = turnId,
                conversationId = convId,
                stepIndex = stepIndex,
                kind = kind,
                status = status,
                title = title,
                detail = rawError.ifBlank { if (kind != AgyEventKind.COMMAND) cleanedOut.take(400) else "" },
                filePath = path,
                linesInfo = linesInfo,
                query = query,
                command = cmd,
                commandOutput = cleanedOut,
                exitCode = exitCode,
                addedLines = diffRes?.added ?: 0,
                removedLines = diffRes?.removed ?: 0,
                diffText = diffRes?.unifiedDiff.orEmpty(),
                startedAtMs = nowMs,
                updatedAtMs = nowMs,
                durationMs = durMs,
                source = source
            )
        }

        return null
    }

    /**
     * Merges an incoming event into the current ordered list, deduplicating by `id`.
     * Enriches fields without erasing previously received non-empty real values.
     */
    fun mergeEvent(existing: List<AgyActivityEvent>, incoming: AgyActivityEvent): List<AgyActivityEvent> {
        val idx = existing.indexOfFirst { it.id == incoming.id }
        if (idx < 0) {
            // Transcript tool_result with empty title should not create a bogus standalone card
            if (incoming.source == "transcript" && incoming.title.isBlank() && incoming.kind != AgyEventKind.THOUGHT && incoming.kind != AgyEventKind.PLAN) {
                return existing
            }
            return existing + incoming
        }
        val prev = existing[idx]
        val mergedStatus = when {
            incoming.status == AgyEventStatus.DENIED || prev.status == AgyEventStatus.DENIED -> AgyEventStatus.DENIED
            incoming.status == AgyEventStatus.CANCELLED || prev.status == AgyEventStatus.CANCELLED -> AgyEventStatus.CANCELLED
            incoming.status == AgyEventStatus.FAILED -> AgyEventStatus.FAILED
            incoming.status == AgyEventStatus.DONE -> AgyEventStatus.DONE
            else -> prev.status
        }
        val merged = prev.copy(
            status = mergedStatus,
            title = prev.title.ifBlank { incoming.title },
            detail = incoming.detail.ifBlank { prev.detail },
            filePath = prev.filePath.ifBlank { incoming.filePath },
            linesInfo = incoming.linesInfo.ifBlank { prev.linesInfo },
            query = prev.query.ifBlank { incoming.query },
            command = prev.command.ifBlank { incoming.command },
            commandOutput = if (incoming.commandOutput.length >= prev.commandOutput.length) incoming.commandOutput else prev.commandOutput,
            exitCode = incoming.exitCode ?: prev.exitCode,
            thinkingText = if (incoming.thinkingText.length >= prev.thinkingText.length) incoming.thinkingText else prev.thinkingText,
            addedLines = if (incoming.addedLines > 0) incoming.addedLines else prev.addedLines,
            removedLines = if (incoming.removedLines > 0) incoming.removedLines else prev.removedLines,
            diffText = incoming.diffText.ifBlank { prev.diffText },
            planItems = if (incoming.planItems.isNotEmpty()) incoming.planItems else prev.planItems,
            updatedAtMs = incoming.updatedAtMs,
            durationMs = incoming.durationMs ?: prev.durationMs
        )
        return existing.toMutableList().apply { this[idx] = merged }
    }

    /**
     * Groups 2+ consecutive FILE_READ / FILE_SEARCH events into one compact row ("6 files padhi").
     */
    fun groupForDisplay(events: List<AgyActivityEvent>): List<AgyTimelineDisplayRow> {
        val visible = events.filter { it.kind != AgyEventKind.PLAN && it.kind != AgyEventKind.RESULT && it.kind != AgyEventKind.MESSAGE }
        val out = mutableListOf<AgyTimelineDisplayRow>()
        val readBuf = mutableListOf<AgyActivityEvent>()
        fun flushReads() {
            if (readBuf.size >= 2) {
                out += AgyTimelineDisplayRow.GroupedReads(
                    key = "grp_${readBuf.first().id}",
                    events = readBuf.toList()
                )
            } else if (readBuf.size == 1) {
                out += AgyTimelineDisplayRow.SingleEvent(readBuf.first())
            }
            readBuf.clear()
        }
        for (ev in visible) {
            if (ev.kind == AgyEventKind.FILE_READ || ev.kind == AgyEventKind.FILE_SEARCH) {
                readBuf += ev
            } else {
                flushReads()
                out += AgyTimelineDisplayRow.SingleEvent(ev)
            }
        }
        flushReads()
        return out
    }

    private fun extractParam(params: JsonObject?, vararg keys: String): String {
        if (params == null) return ""
        for (k in keys) {
            val el = params[k] ?: continue
            val s = (el as? JsonPrimitive)?.contentOrNull ?: el.toString()
            val cleaned = s.trim().trim('"')
            if (cleaned.isNotEmpty() && cleaned != "null") return cleaned
        }
        return ""
    }

    private fun buildLinesInfo(params: JsonObject?, output: String): String {
        val s = extractParam(params, "StartLine", "start_line")
        val e = extractParam(params, "EndLine", "end_line")
        if (s.isNotBlank() && e.isNotBlank()) return "L$s-$e"
        if (s.isNotBlank()) return "from L$s"
        val m = Regex("(\\d+\\s+lines(?:,\\s*\\d+\\s+bytes)?)", RegexOption.IGNORE_CASE).find(output)
        return m?.groupValues?.get(1).orEmpty()
    }

    fun extractExitCodeFromOutput(output: String): Int? {
        if (output.isBlank()) return null
        return Regex("exited with code\\s+(-?\\d+)", RegexOption.IGNORE_CASE)
            .find(output)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun cleanCommandOutput(raw: String): String {
        val idx = raw.indexOf("Command output:")
        return if (idx >= 0) raw.substring(idx + "Command output:".length).trimStart('\r', '\n') else raw
    }
}
