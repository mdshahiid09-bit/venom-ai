package com.venomai.free.terminal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Lightweight 100% hidden Android shell executor (/system/bin/sh).
 * Runs strictly on-demand inside the configured working directory with timeout,
 * blocked catastrophic command protection, and explicit confirmation gating for rm/overwrite.
 */
class VenomTerminalEngine {

    companion object {
        const val DEFAULT_ROOT = "/storage/emulated/0"
        private const val MAX_OUTPUT_CHARS = 14_000

        private val HARD_BLOCKED_PATTERNS = listOf(
            "rm -rf /",
            "rm -rf /*",
            "rm -rf /storage/emulated/0$",
            "mkfs",
            "dd if=",
            "reboot",
            "shutdown",
            "setprop",
            "su -c",
            ":(){ :|:& };:"
        )

        private val DESTRUCTIVE_TOKENS = listOf(
            "rm ",
            "rmdir ",
            "unlink ",
            "truncate ",
            "shred ",
            " > ",
            "mv -f "
        )
    }

    suspend fun executeShell(
        command: String,
        workingDir: String = DEFAULT_ROOT,
        timeoutSec: Int = 15,
        blockDestructiveShell: Boolean = true,
        customBlockedKeywords: List<String> = emptyList(),
        requireConfirmationForDelete: Boolean = true,
        confirmed: Boolean = false
    ): TerminalCommandResult = withContext(Dispatchers.IO) {
        val cleanCmd = command.trim()
        if (cleanCmd.isBlank()) {
            return@withContext TerminalCommandResult(
                command = cleanCmd,
                workingDir = workingDir,
                exitCode = 1,
                stdout = "",
                stderr = "Empty command.",
                durationMs = 0L
            )
        }

        // Hard-block APK/Android app compilation & sandbox jail escapes unconditionally
        val sandboxBlockReason = VenomLinuxSandbox.findBlockedCommandReason(cleanCmd)
        if (sandboxBlockReason != null) {
            return@withContext TerminalCommandResult(
                command = cleanCmd,
                workingDir = workingDir,
                exitCode = 126,
                stdout = "",
                stderr = sandboxBlockReason,
                durationMs = 0L
            )
        }

        val lower = cleanCmd.lowercase()
        if (blockDestructiveShell) {
            val blocked = HARD_BLOCKED_PATTERNS.firstOrNull { lower.contains(it.lowercase()) }
                ?: customBlockedKeywords.firstOrNull { it.isNotBlank() && lower.contains(it.trim().lowercase()) }
            if (blocked != null) {
                return@withContext TerminalCommandResult(
                    command = cleanCmd,
                    workingDir = workingDir,
                    exitCode = 126,
                    stdout = "",
                    stderr = "Blocked by Venom Safety Guard: command matches protected pattern '$blocked'.",
                    durationMs = 0L
                )
            }
        }

        val isDestructive = DESTRUCTIVE_TOKENS.any { token ->
            lower.startsWith(token.trim() + " ") || lower.contains(token)
        }
        if (isDestructive && requireConfirmationForDelete && !confirmed) {
            val action = PendingDestructiveAction(
                id = UUID.randomUUID().toString(),
                actionType = "SHELL_DESTRUCTIVE",
                targetPath = workingDir,
                fileName = cleanCmd.take(80),
                sizeBytes = 0L,
                itemCount = 1,
                summaryPrompt = "Shell command `$cleanCmd` files delete ya modify kar sakta hai. Confirm karne ke liye 'Haan' ya Confirm button dabayein.",
                rawCommand = cleanCmd
            )
            return@withContext TerminalCommandResult(
                command = cleanCmd,
                workingDir = workingDir,
                exitCode = -1,
                stdout = "",
                stderr = action.summaryPrompt,
                durationMs = 0L,
                requiresConfirmation = true,
                pendingAction = action
            )
        }

        val startMs = System.currentTimeMillis()
        val dirFile = File(workingDir).takeIf { it.exists() && it.isDirectory }
            ?: File(DEFAULT_ROOT).takeIf { it.exists() && it.isDirectory }

        runCatching {
            val pb = ProcessBuilder("/system/bin/sh", "-c", cleanCmd)
            if (dirFile != null) {
                dirFile.mkdirs()
                pb.directory(dirFile)
            }
            val safeRoot = dirFile?.absolutePath ?: DEFAULT_ROOT
            val tmpDir = File(safeRoot, "tmp").apply { mkdirs() }
            pb.environment()["HOME"] = safeRoot
            pb.environment()["PWD"] = safeRoot
            pb.environment()["TMPDIR"] = tmpDir.absolutePath
            pb.environment()["VENOM_SANDBOX"] = "1" 
            val process = pb.start()

            val stdoutBuilder = StringBuilder()
            val stderrBuilder = StringBuilder()

            val outThread = Thread {
                runCatching {
                    process.inputStream.bufferedReader().use { reader ->
                        val buf = CharArray(2048)
                        while (true) {
                            val read = reader.read(buf)
                            if (read <= 0) break
                            if (stdoutBuilder.length < MAX_OUTPUT_CHARS) {
                                stdoutBuilder.append(buf, 0, minOf(read, MAX_OUTPUT_CHARS - stdoutBuilder.length))
                            }
                        }
                    }
                }
            }
            val errThread = Thread {
                runCatching {
                    process.errorStream.bufferedReader().use { reader ->
                        val buf = CharArray(1024)
                        while (true) {
                            val read = reader.read(buf)
                            if (read <= 0) break
                            if (stderrBuilder.length < 4000) {
                                stderrBuilder.append(buf, 0, minOf(read, 4000 - stderrBuilder.length))
                            }
                        }
                    }
                }
            }
            outThread.start()
            errThread.start()

            val clampedTimeout = timeoutSec.coerceIn(3, 60).toLong()
            val finished = process.waitFor(clampedTimeout, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                outThread.join(300)
                errThread.join(300)
                return@withContext TerminalCommandResult(
                    command = cleanCmd,
                    workingDir = dirFile?.absolutePath ?: workingDir,
                    exitCode = 124,
                    stdout = stdoutBuilder.toString().trim(),
                    stderr = "Command timed out after ${clampedTimeout}s.",
                    durationMs = System.currentTimeMillis() - startMs
                )
            }

            outThread.join(500)
            errThread.join(500)
            TerminalCommandResult(
                command = cleanCmd,
                workingDir = dirFile?.absolutePath ?: workingDir,
                exitCode = process.exitValue(),
                stdout = stdoutBuilder.toString().trim(),
                stderr = stderrBuilder.toString().trim(),
                durationMs = System.currentTimeMillis() - startMs
            )
        }.getOrElse { err ->
            TerminalCommandResult(
                command = cleanCmd,
                workingDir = workingDir,
                exitCode = 1,
                stdout = "",
                stderr = "Shell execution error: ${err.message ?: "unknown"}",
                durationMs = System.currentTimeMillis() - startMs
            )
        }
    }
}
