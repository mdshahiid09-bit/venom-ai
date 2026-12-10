package com.venomai.free.taskagent

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Environment
import androidx.core.content.FileProvider
import com.venomai.free.terminal.TerminalFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 1-Tap Save to Gallery/Downloads & Share utility for Task Agent generated/modified media & files.
 */
object TaskMediaExporter {

    suspend fun saveToPublicStorage(
        context: Context,
        artifact: TaskMediaArtifact
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(artifact.localPath)
            if (!src.exists()) error("File not found: ${artifact.displayName}")

            val baseDir = when (artifact.mediaType) {
                TaskMediaType.IMAGE -> File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "VenomAI"
                )
                TaskMediaType.VIDEO -> File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "VenomAI"
                )
                TaskMediaType.PDF, TaskMediaType.FILE -> File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "VenomAI"
                )
            }
            baseDir.mkdirs()
            val dest = File(baseDir, artifact.displayName)
            if (src.absolutePath != dest.absolutePath) {
                src.copyTo(dest, overwrite = true)
            }
            MediaScannerConnection.scanFile(
                context.applicationContext,
                arrayOf(dest.absolutePath),
                arrayOf(artifact.mimeType),
                null
            )
            "Saved to ${dest.parentFile?.name}/${dest.name} (${TerminalFormatters.formatBytes(dest.length())})"
        }
    }

    fun shareArtifact(context: Context, artifact: TaskMediaArtifact): Result<Unit> {
        return runCatching {
            val file = File(artifact.localPath)
            if (!file.exists()) error("File not found: ${artifact.displayName}")
            val shareDir = File(context.cacheDir, "shared_task_media").apply { mkdirs() }
            val staged = File(shareDir, file.name)
            if (file.absolutePath != staged.absolutePath) {
                file.copyTo(staged, overwrite = true)
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                staged
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = artifact.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${artifact.displayName}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
}
