package com.venomai.free.terminal

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class TerminalCommandResult(
    val command: String,
    val workingDir: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val requiresConfirmation: Boolean = false,
    val pendingAction: PendingDestructiveAction? = null
) {
    val isSuccess: Boolean get() = exitCode == 0 && !requiresConfirmation
}

@Serializable
data class PendingDestructiveAction(
    val id: String,
    val actionType: String, // "DELETE", "OVERWRITE", "SHELL_DESTRUCTIVE"
    val targetPath: String,
    val fileName: String,
    val sizeBytes: Long,
    val itemCount: Int = 1,
    val summaryPrompt: String,
    val rawCommand: String? = null,
    val newContent: String? = null,
    val destPath: String? = null
)

@Serializable
data class FileOperationResult(
    val success: Boolean,
    val message: String,
    val affectedPath: String? = null,
    val fileName: String? = null,
    val sizeBytes: Long = 0L,
    val contentPreview: String? = null,
    val requiresConfirmation: Boolean = false,
    val pendingAction: PendingDestructiveAction? = null
)

@Serializable
data class DuplicateApkItem(
    val filePath: String,
    val fileName: String,
    val packageName: String,
    val versionName: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

@Serializable
data class DuplicateApkGroup(
    val key: String,
    val label: String,
    val items: List<DuplicateApkItem>,
    val reclaimableBytes: Long
)

@Serializable
data class LargeFileItem(
    val filePath: String,
    val fileName: String,
    val sizeBytes: Long
)

@Serializable
data class DuplicateScanReport(
    val scannedDir: String,
    val totalFilesScanned: Int,
    val duplicateApkGroups: List<DuplicateApkGroup>,
    val largeFiles: List<LargeFileItem>,
    val junkFiles: List<LargeFileItem>,
    val totalReclaimableBytes: Long
)

@Serializable
data class TrashEntry(
    val id: String,
    val originalPath: String,
    val trashPath: String,
    val fileName: String,
    val sizeBytes: Long,
    val deletedAtMs: Long
)

object TerminalFormatters {
    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
