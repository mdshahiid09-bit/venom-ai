package com.venomai.free.buildstudio.chat

import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.buildstudio.web.WebsitePatchEngine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
enum class WorkspaceFileAction { CREATE, EDIT, RENAME, DELETE }

@Serializable
data class WorkspaceFileChange(
    val action: WorkspaceFileAction,
    val path: String,
    val detail: String = ""
)

@Serializable
data class WorkspaceCommandRun(
    val command: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long
)

@Serializable
data class WorkspaceFileOperation(
    val action: String, // create | edit | patch | rename | delete
    val path: String,
    val content: String = "",
    val search: String = "",
    val replace: String = "",
    val newPath: String = ""
)

data class WorkspaceMutationResult(
    val success: Boolean,
    val fileChanges: List<WorkspaceFileChange> = emptyList(),
    val updatedFiles: Map<String, String> = emptyMap(),
    val rolledBack: Boolean = false,
    val validationSummary: String = "",
    val errorMessage: String? = null
)

/**
 * Handles incremental workspace file operations (Create, Read, Edit/Patch, Rename, Delete),
 * automatic pre-edit checkpoint backups, integrity verification, rollback on failure,
 * and sandboxed workspace command / Python execution.
 */
object WorkspacePatchAndCommandEngine {

    private val json = Json { ignoreUnknownKeys = true }

    private val blockedCommandPatterns = listOf(
        "rm -rf /",
        "rm -rf /*",
        "mkfs",
        "dd if=",
        ":(){",
        "shutdown",
        "reboot",
        "su -c"
    )

    fun applyIncrementalOperations(
        projectId: String,
        operations: List<WorkspaceFileOperation>,
        repository: BuildStudioProjectRepository,
        providerUsed: String,
        modelUsed: String,
        promptSummary: String
    ): WorkspaceMutationResult {
        if (operations.isEmpty()) {
            return WorkspaceMutationResult(true, emptyList(), repository.getProjectFiles(projectId), validationSummary = "No workspace file changes.")
        }

        val checkpoint = repository.createAutoBackupBeforeEdit(
            projectId = projectId,
            label = "Checkpoint before AI incremental edit"
        )
        val workingFiles = repository.getProjectFiles(projectId).toMutableMap()
        val changes = mutableListOf<WorkspaceFileChange>()

        try {
            for (op in operations) {
                val safePath = sanitizeRelPath(op.path)
                if (safePath.isEmpty()) {
                    throw IllegalArgumentException("Invalid workspace file path: '${op.path}'")
                }
                when (op.action.trim().lowercase()) {
                    "create", "write" -> {
                        val existed = workingFiles.containsKey(safePath)
                        workingFiles[safePath] = op.content
                        changes.add(
                            WorkspaceFileChange(
                                action = if (existed) WorkspaceFileAction.EDIT else WorkspaceFileAction.CREATE,
                                path = safePath,
                                detail = "${op.content.length} chars"
                            )
                        )
                    }
                    "edit", "update" -> {
                        val current = workingFiles[safePath]
                            ?: throw IllegalStateException("Cannot edit missing file '$safePath'")
                        val next = when {
                            op.search.isNotEmpty() -> {
                                if (!current.contains(op.search)) {
                                    throw IllegalStateException("Search target not found in '$safePath'")
                                }
                                current.replaceFirst(op.search, op.replace)
                            }
                            op.content.contains("<<<SEARCH") && op.content.contains("===") -> {
                                val patch = WebsitePatchEngine.applyTargetedPatches(current, op.content)
                                if (!patch.success) {
                                    throw IllegalStateException(patch.errorMessage ?: "Targeted patch failed on '$safePath'")
                                }
                                patch.patchedHtml
                            }
                            op.content.isNotEmpty() -> op.content
                            else -> throw IllegalStateException("No replacement content provided for '$safePath'")
                        }
                        workingFiles[safePath] = next
                        changes.add(WorkspaceFileChange(WorkspaceFileAction.EDIT, safePath, "Updated (${next.length} chars)"))
                    }
                    "patch" -> {
                        val current = workingFiles[safePath]
                            ?: throw IllegalStateException("Cannot patch missing file '$safePath'")
                        val next = if (op.search.isNotEmpty()) {
                            if (!current.contains(op.search)) {
                                throw IllegalStateException("Patch snippet not found in '$safePath'")
                            }
                            current.replaceFirst(op.search, op.replace)
                        } else {
                            val patch = WebsitePatchEngine.applyTargetedPatches(current, op.content)
                            if (!patch.success) {
                                throw IllegalStateException(patch.errorMessage ?: "Targeted patch failed on '$safePath'")
                            }
                            patch.patchedHtml
                        }
                        workingFiles[safePath] = next
                        changes.add(WorkspaceFileChange(WorkspaceFileAction.EDIT, safePath, "Patched incrementally"))
                    }
                    "rename", "move" -> {
                        val safeNew = sanitizeRelPath(op.newPath)
                        if (safeNew.isEmpty()) throw IllegalArgumentException("Invalid target path '${op.newPath}'")
                        val body = workingFiles.remove(safePath)
                            ?: throw IllegalStateException("Cannot rename missing file '$safePath'")
                        workingFiles[safeNew] = body
                        changes.add(WorkspaceFileChange(WorkspaceFileAction.RENAME, "$safePath -> $safeNew"))
                    }
                    "delete", "remove" -> {
                        if (workingFiles.size <= 1) {
                            throw IllegalStateException("Refused to delete the last remaining file '$safePath'")
                        }
                        if (workingFiles.remove(safePath) == null) {
                            throw IllegalStateException("Cannot delete missing file '$safePath'")
                        }
                        changes.add(WorkspaceFileChange(WorkspaceFileAction.DELETE, safePath))
                    }
                    else -> throw IllegalArgumentException("Unsupported operation '${op.action}'")
                }
            }

            // Integrity verification of modified files before committing
            val validationError = verifyModifiedFiles(changes.map { it.path.substringAfter("-> ").trim() }, workingFiles)
            if (validationError != null) {
                throw IllegalStateException(validationError)
            }

            repository.commitEditedVersion(
                projectId = projectId,
                newFiles = workingFiles,
                label = "AI Incremental Edit (${changes.size} change(s))",
                promptSummary = promptSummary,
                providerUsed = providerUsed,
                modelUsed = modelUsed
            )

            return WorkspaceMutationResult(
                success = true,
                fileChanges = changes,
                updatedFiles = workingFiles,
                rolledBack = false,
                validationSummary = "Verified ${changes.size} incremental file change(s)."
            )
        } catch (e: Exception) {
            // Rollback cleanly to pre-edit checkpoint
            if (checkpoint != null) {
                repository.restoreVersion(projectId, checkpoint.versionNumber)
            }
            return WorkspaceMutationResult(
                success = false,
                fileChanges = changes,
                updatedFiles = repository.getProjectFiles(projectId),
                rolledBack = checkpoint != null,
                errorMessage = e.message ?: "Incremental workspace update failed."
            )
        }
    }

    private fun verifyModifiedFiles(paths: List<String>, files: Map<String, String>): String? {
        for (path in paths) {
            val content = files[path] ?: continue // deleted
            if (path.endsWith(".json", ignoreCase = true)) {
                try {
                    json.parseToJsonElement(content)
                } catch (e: Exception) {
                    return "Invalid JSON syntax in '$path': ${e.message}"
                }
            } else if (path.endsWith(".html", ignoreCase = true) || path.endsWith(".htm", ignoreCase = true)) {
                if (!content.contains("<html", ignoreCase = true) && !content.contains("<!doctype", ignoreCase = true)) {
                    return "HTML file '$path' is missing <html> or <!DOCTYPE html> structure."
                }
            }
        }
        return null
    }

    /**
     * Executes a real shell or Python command inside the project's local workspace directory.
     * Never fakes stdout/stderr; returns exact OS exit code or an honest environment error.
     */
    fun executeWorkspaceCommand(
        workspaceDir: File,
        rawCommand: String,
        timeoutSeconds: Long = 20L
    ): WorkspaceCommandRun {
        val clean = rawCommand.trim()
        if (clean.isEmpty()) {
            return WorkspaceCommandRun(clean, -1, "", "Command cannot be empty.", 0L)
        }
        val lower = clean.lowercase()
        if (blockedCommandPatterns.any { lower.contains(it) }) {
            return WorkspaceCommandRun(clean, -1, "", "Blocked unsafe system command outside workspace.", 0L)
        }
        if (!workspaceDir.exists()) workspaceDir.mkdirs()

        val start = System.currentTimeMillis()
        // Built-in pure-Kotlin workspace terminal commands so basic file ops & tree work 100% reliably on every Android OEM
        val builtIn = tryBuiltInWorkspaceCommand(workspaceDir, clean, start)
        if (builtIn != null) return builtIn

        return try {
            val pb = ProcessBuilder("sh", "-c", clean)
                .directory(workspaceDir)
            val process = pb.start()
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return WorkspaceCommandRun(
                    command = clean,
                    exitCode = -1,
                    stdout = "",
                    stderr = "Command timed out after ${timeoutSeconds}s.",
                    durationMs = System.currentTimeMillis() - start
                )
            }
            val stdout = process.inputStream.bufferedReader(Charsets.UTF_8).readText().take(8000)
            val stderr = process.errorStream.bufferedReader(Charsets.UTF_8).readText().take(4000)
            WorkspaceCommandRun(
                command = clean,
                exitCode = process.exitValue(),
                stdout = stdout,
                stderr = stderr,
                durationMs = System.currentTimeMillis() - start
            )
        } catch (e: Exception) {
            WorkspaceCommandRun(
                command = clean,
                exitCode = -1,
                stdout = "",
                stderr = e.message ?: "Command execution unavailable in this runtime.",
                durationMs = System.currentTimeMillis() - start
            )
        }
    }


    private fun tryBuiltInWorkspaceCommand(
        workspaceDir: File,
        clean: String,
        start: Long
    ): WorkspaceCommandRun? {
        val parts = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return null
        val cmd = parts[0].lowercase()
        val elapsed = { System.currentTimeMillis() - start }

        return when (cmd) {
            "help" -> WorkspaceCommandRun(
                command = clean,
                exitCode = 0,
                stdout = buildString {
                    appendLine("Venom Build Studio Terminal — Available Commands:")
                    appendLine("  ls / ls -la        List workspace files & sizes")
                    appendLine("  tree               Show full project directory tree")
                    appendLine("  pwd                Print active workspace path")
                    appendLine("  cat <file>         Display file contents")
                    appendLine("  touch <file>       Create an empty file")
                    appendLine("  mkdir <dir>        Create a directory")
                    appendLine("  mv <old> <new>     Rename or move a file")
                    appendLine("  rm <file>          Delete a file inside workspace")
                    appendLine("  clear              Clear terminal output")
                    appendLine("  <any sh cmd>       Execute shell command in workspace")
                }.trimEnd(),
                stderr = "",
                durationMs = elapsed()
            )
            "pwd" -> WorkspaceCommandRun(clean, 0, workspaceDir.absolutePath, "", elapsed())
            "tree" -> {
                val sb = StringBuilder()
                sb.appendLine(workspaceDir.name + "/")
                fun walk(dir: File, prefix: String) {
                    val items = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) ?: return
                    items.forEachIndexed { idx, f ->
                        val isLast = idx == items.lastIndex
                        val branch = if (isLast) "└── " else "├── "
                        val sizeTag = if (f.isFile) " (${f.length()} B)" else "/"
                        sb.appendLine("$prefix$branch${f.name}$sizeTag")
                        if (f.isDirectory) walk(f, prefix + if (isLast) "    " else "│   ")
                    }
                }
                walk(workspaceDir, "")
                WorkspaceCommandRun(clean, 0, sb.toString().trimEnd(), "", elapsed())
            }
            "mv" -> {
                if (parts.size < 3) {
                    WorkspaceCommandRun(clean, 1, "", "Usage: mv <old_path> <new_path>", elapsed())
                } else {
                    val src = File(workspaceDir, sanitizeRelPath(parts[1]))
                    val dst = File(workspaceDir, sanitizeRelPath(parts[2]))
                    if (!src.exists()) {
                        WorkspaceCommandRun(clean, 1, "", "mv: '${parts[1]}' not found", elapsed())
                    } else {
                        dst.parentFile?.mkdirs()
                        val ok = src.renameTo(dst) || run {
                            src.copyRecursively(dst, overwrite = true)
                            src.deleteRecursively()
                        }
                        if (ok) WorkspaceCommandRun(clean, 0, "Renamed '${parts[1]}' -> '${parts[2]}'", "", elapsed())
                        else WorkspaceCommandRun(clean, 1, "", "mv: failed to rename '${parts[1]}'", elapsed())
                    }
                }
            }
            "touch" -> {
                if (parts.size < 2) {
                    WorkspaceCommandRun(clean, 1, "", "Usage: touch <file_path>", elapsed())
                } else {
                    val f = File(workspaceDir, sanitizeRelPath(parts[1]))
                    f.parentFile?.mkdirs()
                    if (!f.exists()) f.writeText("")
                    WorkspaceCommandRun(clean, 0, "Created '${parts[1]}'", "", elapsed())
                }
            }
            "mkdir" -> {
                val target = parts.lastOrNull { !it.startsWith("-") }
                if (target.isNullOrBlank()) {
                    WorkspaceCommandRun(clean, 1, "", "Usage: mkdir <dir_path>", elapsed())
                } else {
                    val d = File(workspaceDir, sanitizeRelPath(target))
                    d.mkdirs()
                    WorkspaceCommandRun(clean, 0, "Created directory '$target/'", "", elapsed())
                }
            }
            else -> null
        }
    }

    private fun sanitizeRelPath(raw: String): String =
        raw.trim().replace('\\', '/').trimStart('/').replace("..", "")
}
