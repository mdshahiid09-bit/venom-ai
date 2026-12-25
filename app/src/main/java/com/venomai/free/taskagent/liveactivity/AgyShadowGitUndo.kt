package com.venomai.free.taskagent.liveactivity

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * App-private shadow git snapshot manager for safe per-file & full-task Undo.
 * Uses `GIT_DIR` inside `filesDir/shadow_git/<hash>` + `GIT_WORK_TREE = workspaceDir`
 * so the user's own `.git` repository is NEVER touched.
 *
 * Honestly reports `available = false` if `git` binary is missing or snapshot fails.
 */
object AgyShadowGitUndo {
    data class SnapshotHandle(
        val available: Boolean,
        val shadowGitDir: File? = null,
        val workTreeDir: File? = null,
        val baseCommitSha: String = "",
        val reason: String = ""
    )

    private data class CmdOut(val exitCode: Int, val stdout: String, val stderr: String)

    private fun runGit(
        shadowGitDir: File,
        workTreeDir: File,
        args: List<String>,
        timeoutSec: Long = 20L
    ): CmdOut {
        return runCatching {
            val pb = ProcessBuilder(listOf("git") + args).apply {
                directory(workTreeDir)
                environment()["GIT_DIR"] = shadowGitDir.absolutePath
                environment()["GIT_WORK_TREE"] = workTreeDir.absolutePath
                environment()["GIT_AUTHOR_NAME"] = "Venom Snapshot"
                environment()["GIT_AUTHOR_EMAIL"] = "snapshot@venom.local"
                environment()["GIT_COMMITTER_NAME"] = "Venom Snapshot"
                environment()["GIT_COMMITTER_EMAIL"] = "snapshot@venom.local"
            }
            val proc = pb.start()
            val out = proc.inputStream.bufferedReader().readText()
            val err = proc.errorStream.bufferedReader().readText()
            val done = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!done) {
                proc.destroyForcibly()
                CmdOut(-1, "", "git command timed out")
            } else {
                CmdOut(proc.exitValue(), out, err)
            }
        }.getOrElse { err ->
            CmdOut(-1, "", err.message ?: "git unavailable")
        }
    }

    private fun hashKey(workspacePath: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(workspacePath.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
    }

    fun captureBeforeTurn(context: Context, workspaceDirPath: String): SnapshotHandle {
        val workTree = File(workspaceDirPath)
        if (!workTree.exists() || !workTree.isDirectory) {
            return SnapshotHandle(false, reason = "Workspace folder not accessible.")
        }
        val gitDir = File(context.applicationContext.filesDir, "shadow_git/${hashKey(workTree.absolutePath)}")
        gitDir.mkdirs()
        if (!File(gitDir, "HEAD").exists()) {
            val initRes = runGit(gitDir, workTree, listOf("init", "--bare"))
            if (initRes.exitCode != 0) {
                return SnapshotHandle(false, reason = "Undo unavailable (${initRes.stderr.take(80).ifBlank { "git missing" }}).")
            }
            // Exclude heavy/internal dirs & user .git from shadow snapshot
            runCatching {
                File(gitDir, "info/exclude").apply {
                    parentFile?.mkdirs()
                    writeText(".git/\nnode_modules/\nbuild/\n.gradle/\n.agents/venom-pre-tool-gate.mjs\n")
                }
            }
        }
        runGit(gitDir, workTree, listOf("add", "-A"))
        runGit(gitDir, workTree, listOf("commit", "--allow-empty", "-m", "venom-before-turn"))
        val head = runGit(gitDir, workTree, listOf("rev-parse", "HEAD"))
        return if (head.exitCode == 0 && head.stdout.trim().isNotBlank()) {
            SnapshotHandle(
                available = true,
                shadowGitDir = gitDir,
                workTreeDir = workTree,
                baseCommitSha = head.stdout.trim()
            )
        } else {
            SnapshotHandle(false, reason = "Could not create shadow snapshot.")
        }
    }

    fun diffSinceSnapshot(handle: SnapshotHandle): List<AgyChangedFileRecord> {
        if (!handle.available || handle.shadowGitDir == null || handle.workTreeDir == null || handle.baseCommitSha.isBlank()) {
            return emptyList()
        }
        val gitDir = handle.shadowGitDir
        val workTree = handle.workTreeDir
        runGit(gitDir, workTree, listOf("add", "-A"))
        val statusRes = runGit(gitDir, workTree, listOf("diff", "--name-status", handle.baseCommitSha))
        if (statusRes.exitCode != 0) return emptyList()
        val numstatMap = mutableMapOf<String, Pair<Int, Int>>()
        val numRes = runGit(gitDir, workTree, listOf("diff", "--numstat", handle.baseCommitSha))
        numRes.stdout.lineSequence().forEach { line ->
            val cols = line.split('\t')
            if (cols.size >= 3) {
                val add = cols[0].toIntOrNull() ?: 0
                val rem = cols[1].toIntOrNull() ?: 0
                numstatMap[cols[2].trim()] = add to rem
            }
        }
        val out = mutableListOf<AgyChangedFileRecord>()
        statusRes.stdout.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isBlank()) return@forEach
            val parts = line.split('\t')
            if (parts.size < 2) return@forEach
            val code = parts[0].trim().firstOrNull() ?: 'M'
            val relPath = parts.last().trim()
            if (relPath.isBlank()) return@forEach
            val changeType = when (code) {
                'A' -> "CREATED"
                'D' -> "DELETED"
                else -> "EDITED"
            }
            val (add, rem) = numstatMap[relPath] ?: (0 to 0)
            val diffOut = runGit(gitDir, workTree, listOf("diff", "-U3", handle.baseCommitSha, "--", relPath)).stdout
            val cleanedDiff = AgySecretMasker.mask(diffOut.lines().dropWhile { !it.startsWith("@@") }.take(220).joinToString("\n"))
            out += AgyChangedFileRecord(
                path = relPath,
                absolutePath = File(workTree, relPath).absolutePath,
                changeType = changeType,
                addedLines = add,
                removedLines = rem,
                diffText = cleanedDiff,
                isBinary = diffOut.contains("Binary files ")
            )
        }
        return out
    }

    fun undoFile(context: Context, workspaceDirPath: String, baseCommitSha: String, relPath: String, changeType: String): Result<String> {
        val workTree = File(workspaceDirPath)
        val gitDir = File(context.applicationContext.filesDir, "shadow_git/${hashKey(workTree.absolutePath)}")
        if (!gitDir.exists() || baseCommitSha.isBlank()) {
            return Result.failure(IllegalStateException("Shadow snapshot unavailable."))
        }
        return if (changeType == "CREATED") {
            val f = File(workTree, relPath)
            val deleted = !f.exists() || f.delete()
            if (deleted) Result.success("Removed $relPath")
            else Result.failure(IllegalStateException("Could not remove $relPath"))
        } else {
            val res = runGit(gitDir, workTree, listOf("checkout", baseCommitSha, "--", relPath))
            if (res.exitCode == 0) Result.success("Restored $relPath")
            else Result.failure(IllegalStateException(res.stderr.ifBlank { "Undo failed for $relPath" }))
        }
    }

    fun undoAll(context: Context, summary: AgyTurnSummary): Result<String> {
        if (!summary.snapshotAvailable || summary.snapshotCommitSha.isBlank() || summary.workspaceDir.isBlank()) {
            return Result.failure(IllegalStateException("Undo snapshot is unavailable for this task."))
        }
        var okCount = 0
        var failCount = 0
        for (file in summary.changedFiles) {
            if (file.undone) continue
            val r = undoFile(context, summary.workspaceDir, summary.snapshotCommitSha, file.path, file.changeType)
            if (r.isSuccess) okCount++ else failCount++
        }
        return if (failCount == 0) {
            Result.success("Undone $okCount file(s). Note: network, database, or package changes cannot be undone.")
        } else {
            Result.failure(IllegalStateException("Restored $okCount file(s), $failCount failed."))
        }
    }
}
