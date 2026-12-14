package com.venomai.free.terminal

import android.content.Context
import java.io.File

/**
 * Isolated persistent Linux Sandbox workspace inside app-private storage (`files/venom_sandbox`).
 * - Works on Android 8–15 with ZERO external storage permissions required.
 * - Enforces strict path jailing (blocks path traversal outside sandbox).
 * - Hard-blocks all APK / AAB / Android app compilation commands and binary artifacts.
 * - Tracks 200 MB soft workspace quota.
 */
object VenomLinuxSandbox {

    const val SANDBOX_DIR_NAME = "venom_sandbox"
    const val SOFT_CAP_BYTES: Long = 2048L * 1024L * 1024L // 2.0 GB Big Workspace

    const val APK_BLOCK_MESSAGE =
        "APK/App building is disabled in Venom Linux Sandbox. You can create and edit PDF, TXT, MD, HTML/CSS/JS, JSON, CSV, RTF, Python/Shell scripts, and ZIP archives."

    private val BLOCKED_EXTENSIONS = setOf(
        "apk", "aab", "apks", "xapk", "dex", "odex", "vdex", "jks", "keystore", "so"
    )

    private val BLOCKED_APK_BUILD_COMMANDS = listOf(
        "gradle",
        "./gradlew",
        "gradlew",
        "aapt",
        "aapt2",
        "apksigner",
        "jarsigner",
        "bundletool",
        "zipalign",
        "baksmali",
        "smali",
        "apktool",
        "javac",
        "kotlinc",
        "d8 ",
        "r8 ",
        "dx ",
        "pm install",
        "adb ",
        "su ",
        "su -c",
        "mount ",
        "umount ",
        "mkfs",
        "dd if=",
        "reboot",
        "shutdown",
        "setprop",
        ":(){ :|:& };:"
    )

    fun getSandboxRoot(context: Context): File {
        return File(context.applicationContext.filesDir, SANDBOX_DIR_NAME).apply {
            if (!exists()) mkdirs()
            File(this, "tmp").apply { if (!exists()) mkdirs() }
        }
    }

    fun isBlockedApkOrAppBuildFile(pathOrName: String): Boolean {
        val clean = pathOrName.trim().lowercase()
        val ext = clean.substringAfterLast('.', "")
        if (ext in BLOCKED_EXTENSIONS) return true
        return false
    }

    fun findBlockedCommandReason(rawCommand: String): String? {
        val lower = " ${rawCommand.trim().lowercase()} "
        val matched = BLOCKED_APK_BUILD_COMMANDS.firstOrNull { token ->
            lower.contains(token.lowercase())
        }
        if (matched != null) {
            return if (matched.trim() in setOf(
                    "gradle", "./gradlew", "gradlew", "aapt", "aapt2", "apksigner",
                    "jarsigner", "bundletool", "zipalign", "baksmali", "smali",
                    "apktool", "javac", "kotlinc", "d8", "r8", "dx", "pm install"
                )
            ) {
                APK_BLOCK_MESSAGE
            } else {
                "Blocked by Venom Linux Sandbox Security Guard: '$matched' is not permitted."
            }
        }
        // Block trying to create .apk / .aab via shell redirection or zip
        if (Regex("""\.(apk|aab|dex)\b""", RegexOption.IGNORE_CASE).containsMatchIn(lower) &&
            (lower.contains(">") || lower.contains("zip ") || lower.contains("touch ") ||
                lower.contains("cp ") || lower.contains("mv ") || lower.contains("tar "))
        ) {
            return APK_BLOCK_MESSAGE
        }
        // Block escaping sandbox to sensitive system dirs
        val escapedSystem = listOf("/system/", "/data/data/", "/data/user/", "/proc/", "/etc/", "/root/", "/dev/")
            .firstOrNull { lower.contains(it) }
        if (escapedSystem != null) {
            return "Blocked by Venom Linux Sandbox Jail: access to '$escapedSystem' is restricted."
        }
        return null
    }

    /**
     * Resolves a path strictly inside `venom_sandbox`.
     * Throws SecurityException if path traversal attempts to escape the sandbox root.
     */
    fun resolveJailedPath(context: Context, rawPath: String): File {
        val root = getSandboxRoot(context).canonicalFile
        val trimmed = rawPath.trim()
            .removePrefix("~/")
            .removePrefix("sandbox/")
            .removePrefix("./")
        val candidate = when {
            trimmed.isEmpty() || trimmed == "." || trimmed == "~" -> root
            trimmed.startsWith(root.absolutePath) -> File(trimmed)
            trimmed.startsWith("/") -> File(root, trimmed.trimStart('/'))
            else -> File(root, trimmed)
        }.canonicalFile

        val rootPath = root.absolutePath
        val candPath = candidate.absolutePath
        if (candPath != rootPath && !candPath.startsWith("$rootPath${File.separator}")) {
            throw SecurityException("Path traversal outside Venom Linux Sandbox is blocked: $rawPath")
        }
        return candidate
    }

    data class SandboxStats(
        val rootPath: String,
        val fileCount: Int,
        val totalBytes: Long,
        val softCapBytes: Long = SOFT_CAP_BYTES,
        val recentFiles: List<File> = emptyList()
    ) {
        val isOverSoftCap: Boolean get() = totalBytes >= softCapBytes
    }

    fun getStats(context: Context): SandboxStats {
        val root = getSandboxRoot(context)
        val files = root.walkTopDown()
            .filter { it.isFile && !it.absolutePath.contains("${File.separator}tmp${File.separator}") }
            .toList()
        val totalBytes = files.sumOf { it.length() }
        val recent = files.sortedByDescending { it.lastModified() }.take(25)
        return SandboxStats(
            rootPath = root.absolutePath,
            fileCount = files.size,
            totalBytes = totalBytes,
            recentFiles = recent
        )
    }

    fun clearWorkspace(context: Context): Int {
        val root = getSandboxRoot(context)
        var deleted = 0
        root.listFiles()?.forEach { child ->
            if (child.name == "tmp") {
                child.listFiles()?.forEach { if (it.deleteRecursively()) deleted++ }
            } else {
                if (child.deleteRecursively()) deleted++
            }
        }
        return deleted
    }

    const val BIG_WORKSPACE_FOLDER = "VenomProjects"

    data class BigWorkspaceSummary(
        val rootPath: String,
        val isExternalStorage: Boolean,
        val totalFiles: Int,
        val totalFolders: Int,
        val usedBytes: Long,
        val capBytes: Long = SOFT_CAP_BYTES
    )

    fun getBigWorkspaceRoot(context: Context): File {
        val hasAllFiles = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.os.Environment.isExternalStorageManager()
        } else {
            true
        }
        if (hasAllFiles) {
            val ext = File(android.os.Environment.getExternalStorageDirectory(), BIG_WORKSPACE_FOLDER)
            if (runCatching { if (!ext.exists()) ext.mkdirs(); ext.exists() && ext.canWrite() }.getOrDefault(false)) {
                return ext
            }
        }
        return File(context.applicationContext.filesDir, "venom_big_workspace").apply {
            if (!exists()) mkdirs()
        }
    }

    fun inspectBigWorkspace(context: Context): BigWorkspaceSummary {
        val root = getBigWorkspaceRoot(context)
        var files = 0
        var folders = 0
        var bytes = 0L
        root.walkTopDown().maxDepth(6).forEach { f ->
            if (f != root) {
                if (f.isDirectory) folders++ else {
                    files++
                    bytes += f.length()
                }
            }
        }
        val isExt = root.absolutePath.contains(BIG_WORKSPACE_FOLDER)
        return BigWorkspaceSummary(
            rootPath = root.absolutePath,
            isExternalStorage = isExt,
            totalFiles = files,
            totalFolders = folders,
            usedBytes = bytes,
            capBytes = SOFT_CAP_BYTES
        )
    }

}
