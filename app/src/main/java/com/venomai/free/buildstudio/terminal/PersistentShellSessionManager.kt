package com.venomai.free.buildstudio.terminal

import com.venomai.free.buildstudio.chat.WorkspaceCommandRun
import com.venomai.free.buildstudio.chat.WorkspacePatchAndCommandEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class TerminalOutputLine(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isCommand: Boolean = false,
    val isError: Boolean = false,
    val isSystem: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PersistentTerminalSessionUi(
    val id: String,
    val title: String,
    val workingDirPath: String,
    val isAlive: Boolean,
    val isBusy: Boolean,
    val lastExitCode: Int?,
    val lines: List<TerminalOutputLine>,
    val commandHistory: List<String>
)

/**
 * Real persistent multi-session shell manager backed by Android's `/system/bin/sh` ProcessBuilder.
 *
 * - Maintains live persistent interactive shell processes (preserving env vars & `cd` working directory)
 * - Streams real stdout and stderr continuously without freezing UI
 * - Supports multiple concurrent sessions, command history, stop/restart, clear, and real exit codes
 * - Shares the exact same workspace filesystem as the AI coding agent
 */
class PersistentShellSessionManager {

    private class LiveShellProcess(
        val id: String,
        var title: String,
        var workingDir: File,
        var process: Process? = null,
        var writer: BufferedWriter? = null,
        var readerThread: Thread? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val processes = ConcurrentHashMap<String, LiveShellProcess>()

    private val _sessions = MutableStateFlow<List<PersistentTerminalSessionUi>>(emptyList())
    val sessions: StateFlow<List<PersistentTerminalSessionUi>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private var sessionCounter = 0

    fun ensureDefaultSession(workspaceDir: File): String {
        val existing = _sessions.value.firstOrNull()
        if (existing != null) {
            return _activeSessionId.value ?: existing.id
        }
        return createSession(workspaceDir)
    }

    fun createSession(workspaceDir: File, customTitle: String? = null): String {
        if (!workspaceDir.exists()) workspaceDir.mkdirs()
        sessionCounter++
        val id = UUID.randomUUID().toString()
        val title = customTitle ?: "sh $sessionCounter"
        val live = LiveShellProcess(id = id, title = title, workingDir = workspaceDir)
        processes[id] = live

        val initialLines = listOf(
            TerminalOutputLine(
                text = "Venom IDE Shell ($title) • ${workspaceDir.name}",
                isSystem = true
            ),
            TerminalOutputLine(
                text = "Working dir: ${workspaceDir.absolutePath}",
                isSystem = true
            )
        )
        val ui = PersistentTerminalSessionUi(
            id = id,
            title = title,
            workingDirPath = workspaceDir.absolutePath,
            isAlive = false,
            isBusy = false,
            lastExitCode = null,
            lines = initialLines,
            commandHistory = emptyList()
        )
        _sessions.update { it + ui }
        _activeSessionId.value = id
        startShellProcess(live)
        return id
    }

    fun selectSession(sessionId: String) {
        if (_sessions.value.any { it.id == sessionId }) {
            _activeSessionId.value = sessionId
        }
    }

    fun switchWorkspaceDir(workspaceDir: File) {
        if (!workspaceDir.exists()) workspaceDir.mkdirs()
        val activeId = _activeSessionId.value ?: return
        val live = processes[activeId] ?: return
        if (live.workingDir.absolutePath == workspaceDir.absolutePath) return
        live.workingDir = workspaceDir
        val escaped = workspaceDir.absolutePath.replace("'", "'\\''")
        runCommand(activeId, "cd '$escaped' && pwd", echoCommand = false)
    }

    fun runCommand(
        sessionId: String,
        rawCommand: String,
        echoCommand: Boolean = true,
        onFinished: ((exitCode: Int) -> Unit)? = null
    ) {
        val clean = rawCommand.trim()
        if (clean.isEmpty()) return
        if (clean.equals("clear", ignoreCase = true)) {
            clearSession(sessionId)
            onFinished?.invoke(0)
            return
        }

        val live = processes[sessionId] ?: return

        // Update history + echo
        _sessions.update { list ->
            list.map { s ->
                if (s.id != sessionId) s else s.copy(
                    isBusy = true,
                    commandHistory = (s.commandHistory.filterNot { it == clean } + clean).takeLast(50),
                    lines = if (echoCommand) {
                        (s.lines + TerminalOutputLine(text = "$ $clean", isCommand = true)).takeLast(400)
                    } else s.lines
                )
            }
        }

        // Built-in reliable workspace commands (help, tree, mv, touch, mkdir)
        val head = clean.substringBefore(' ').lowercase()
        if (head in setOf("help", "tree", "mv", "touch", "mkdir")) {
            scope.launch {
                val res = WorkspacePatchAndCommandEngine.executeWorkspaceCommand(live.workingDir, clean)
                appendCommandRunToSession(sessionId, res, echoCommand = false)
                onFinished?.invoke(res.exitCode)
            }
            return
        }

        // Execute inside the persistent live `/system/bin/sh` process
        scope.launch {
            try {
                if (live.process == null || live.process?.isAlive != true) {
                    startShellProcess(live)
                }
                val writer = live.writer
                if (writer == null) {
                    // Fallback to direct one-shot execution if persistent stream failed
                    val res = WorkspacePatchAndCommandEngine.executeWorkspaceCommand(live.workingDir, clean)
                    appendCommandRunToSession(sessionId, res, echoCommand = false)
                    onFinished?.invoke(res.exitCode)
                    return@launch
                }
                val marker = "__VENOM_EXIT_${System.nanoTime()}__"
                synchronized(live) {
                    writer.write("$clean\n")
                    writer.write("printf '\\n${marker}:%d:%s\\n' \"$?\" \"\$(pwd)\"\n")
                    writer.flush()
                }
            } catch (e: Exception) {
                appendLine(
                    sessionId,
                    TerminalOutputLine(text = "Shell error: ${e.message ?: "process write failed"}", isError = true)
                )
                setBusy(sessionId, busy = false, exitCode = -1)
                onFinished?.invoke(-1)
            }
        }
    }

    /**
     * Records an AI-agent executed command run into the active terminal session so the user
     * sees the exact real commands & outputs executed by the AI in real time.
     */
    fun appendAgentCommandRun(workspaceDir: File, run: WorkspaceCommandRun) {
        val sid = ensureDefaultSession(workspaceDir)
        appendCommandRunToSession(sid, run, echoCommand = true, prefix = "[AI] $ ")
    }

    private fun appendCommandRunToSession(
        sessionId: String,
        run: WorkspaceCommandRun,
        echoCommand: Boolean,
        prefix: String = "$ "
    ) {
        val newLines = mutableListOf<TerminalOutputLine>()
        if (echoCommand) {
            newLines.add(TerminalOutputLine(text = "$prefix${run.command}", isCommand = true))
        }
        if (run.stdout.isNotBlank()) {
            run.stdout.lines().forEach { l -> newLines.add(TerminalOutputLine(text = l)) }
        }
        if (run.stderr.isNotBlank()) {
            run.stderr.lines().forEach { l -> newLines.add(TerminalOutputLine(text = l, isError = true)) }
        }
        _sessions.update { list ->
            list.map { s ->
                if (s.id != sessionId) s else s.copy(
                    isBusy = false,
                    lastExitCode = run.exitCode,
                    lines = (s.lines + newLines).takeLast(400)
                )
            }
        }
    }

    fun stopProcess(sessionId: String) {
        val live = processes[sessionId] ?: return
        runCatching { live.process?.destroyForcibly() }
        live.process = null
        live.writer = null
        appendLine(sessionId, TerminalOutputLine(text = "^C Process stopped.", isSystem = true))
        _sessions.update { list ->
            list.map { s -> if (s.id == sessionId) s.copy(isAlive = false, isBusy = false) else s }
        }
    }

    fun restartSession(sessionId: String) {
        val live = processes[sessionId] ?: return
        stopProcess(sessionId)
        appendLine(sessionId, TerminalOutputLine(text = "Restarting shell session...", isSystem = true))
        startShellProcess(live)
    }

    fun clearSession(sessionId: String) {
        _sessions.update { list ->
            list.map { s -> if (s.id == sessionId) s.copy(lines = emptyList()) else s }
        }
    }

    fun closeSession(sessionId: String) {
        stopProcess(sessionId)
        processes.remove(sessionId)
        _sessions.update { list -> list.filterNot { it.id == sessionId } }
        if (_activeSessionId.value == sessionId) {
            _activeSessionId.value = _sessions.value.lastOrNull()?.id
        }
    }

    fun shutdownAll() {
        processes.values.forEach { live ->
            runCatching { live.process?.destroyForcibly() }
            live.process = null
            live.writer = null
        }
        processes.clear()
    }

    private fun startShellProcess(live: LiveShellProcess) {
        scope.launch {
            try {
                val pb = ProcessBuilder("/system/bin/sh")
                pb.directory(live.workingDir)
                pb.redirectErrorStream(true)
                val env = pb.environment()
                val existingPath = env["PATH"] ?: "/system/bin:/system/xbin"
                val termuxBin = "/data/data/com.termux/files/usr/bin"
                env["PATH"] = "$termuxBin:$existingPath"
                env["HOME"] = live.workingDir.absolutePath
                env["TERM"] = "xterm-256color"

                val proc = pb.start()
                live.process = proc
                live.writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))

                _sessions.update { list ->
                    list.map { s -> if (s.id == live.id) s.copy(isAlive = true) else s }
                }

                val reader = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))
                val t = Thread {
                    try {
                        var rawLine: String? = reader.readLine()
                        while (rawLine != null) {
                            val line = rawLine
                            val markerIdx = line.indexOf("__VENOM_EXIT_")
                            if (markerIdx >= 0) {
                                val tail = line.substring(markerIdx)
                                val parts = tail.split(":")
                                val code = parts.getOrNull(1)?.toIntOrNull() ?: 0
                                val pwd = parts.drop(2).joinToString(":").trim()
                                if (pwd.isNotBlank() && File(pwd).isDirectory) {
                                    live.workingDir = File(pwd)
                                }
                                _sessions.update { list ->
                                    list.map { s ->
                                        if (s.id != live.id) s else s.copy(
                                            isBusy = false,
                                            lastExitCode = code,
                                            workingDirPath = live.workingDir.absolutePath
                                        )
                                    }
                                }
                            } else {
                                val cleaned = line.replace(Regex("\u001B\\[[;\\d]*m"), "")
                                val looksErr = cleaned.contains("not found", ignoreCase = true) ||
                                    cleaned.contains("error:", ignoreCase = true) ||
                                    cleaned.contains("permission denied", ignoreCase = true)
                                appendLine(live.id, TerminalOutputLine(text = cleaned, isError = looksErr))
                            }
                            rawLine = reader.readLine()
                        }
                    } catch (_: Exception) {
                    } finally {
                        _sessions.update { list ->
                            list.map { s -> if (s.id == live.id) s.copy(isAlive = false, isBusy = false) else s }
                        }
                    }
                }.apply {
                    isDaemon = true
                    name = "VenomShellReader-${live.id.take(6)}"
                    start()
                }
                live.readerThread = t
            } catch (e: Exception) {
                appendLine(
                    live.id,
                    TerminalOutputLine(
                        text = "Interactive shell unavailable (${e.message ?: "sandbox restriction"}); built-in commands remain active.",
                        isSystem = true
                    )
                )
            }
        }
    }

    private fun appendLine(sessionId: String, line: TerminalOutputLine) {
        _sessions.update { list ->
            list.map { s ->
                if (s.id != sessionId) s else s.copy(lines = (s.lines + line).takeLast(400))
            }
        }
    }

    private fun setBusy(sessionId: String, busy: Boolean, exitCode: Int?) {
        _sessions.update { list ->
            list.map { s ->
                if (s.id != sessionId) s else s.copy(isBusy = busy, lastExitCode = exitCode ?: s.lastExitCode)
            }
        }
    }
}
