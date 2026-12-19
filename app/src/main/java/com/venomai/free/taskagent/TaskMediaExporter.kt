package com.venomai.free.taskagent

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.venomai.free.terminal.TerminalFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 1-Tap Save to Downloads/VenomAI (Android 10+ MediaStore safe, zero storage permissions)
 * & Share utility for Task Agent & Linux Sandbox generated/modified files.
 */
object TaskMediaExporter {

    suspend fun saveToPublicStorage(
        context: Context,
        artifact: TaskMediaArtifact
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(artifact.localPath)
            if (!src.exists()) error("File not found: ${artifact.displayName}")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && artifact.mediaType == TaskMediaType.IMAGE) {
                val resolver = context.applicationContext.contentResolver
                val safeMime = artifact.mimeType.ifBlank {
                    when (src.extension.lowercase()) {
                        "jpg", "jpeg" -> "image/jpeg"
                        "webp" -> "image/webp"
                        else -> "image/png"
                    }
                }
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, artifact.displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, safeMime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/VenomAI")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore could not create Gallery entry in Pictures/VenomAI")
                resolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Unable to write image to Gallery")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return@runCatching "Saved to Gallery: Pictures/VenomAI/${artifact.displayName} (${TerminalFormatters.formatBytes(src.length())})"
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                (artifact.mediaType == TaskMediaType.PDF || artifact.mediaType == TaskMediaType.FILE)
            ) {
                val resolver = context.applicationContext.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, artifact.displayName)
                    put(MediaStore.Downloads.MIME_TYPE, artifact.mimeType.ifBlank { "application/octet-stream" })
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/VenomAI")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore could not create entry in Downloads/VenomAI")
                resolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Unable to write exported file stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return@runCatching "Saved to Downloads/VenomAI/${artifact.displayName} (${TerminalFormatters.formatBytes(src.length())})"
            }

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
