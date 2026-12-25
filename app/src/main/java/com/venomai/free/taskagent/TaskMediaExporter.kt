package com.venomai.free.taskagent

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.venomai.free.terminal.TerminalFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Outcome returned by [TaskMediaExporter.saveImageToGalleryWithDedup].
 */
data class SaveGalleryOutcome(
    val message: String,
    val uri: Uri?,
    val alreadySaved: Boolean,
    val sha256: String = ""
)

/**
 * Persisted metadata for an image saved to the device Gallery.
 */
data class SavedGalleryRecord(
    val sha256: String,
    val uriString: String,
    val displayName: String,
    val savedAtMs: Long
)

/**
 * Abstraction for persisting [SavedGalleryRecord] entries so deduplication logic is 100% unit-testable.
 */
interface SavedGalleryStore {
    fun get(sha256: String): SavedGalleryRecord?
    fun put(record: SavedGalleryRecord)
    fun remove(sha256: String)
}

/**
 * Pure deduplication registry backed by SHA-256 hash + live existence verification.
 * Removes stale entries whenever a previously saved Gallery item was deleted or trashed.
 */
class SavedGalleryDedupRegistry(
    private val store: SavedGalleryStore,
    private val existsVerifier: (String) -> Boolean
) {
    fun findExistingValidRecord(sha256: String): SavedGalleryRecord? {
        if (sha256.isBlank()) return null
        val record = store.get(sha256) ?: return null
        if (record.uriString.isBlank() || !existsVerifier(record.uriString)) {
            store.remove(sha256)
            return null
        }
        return record
    }

    fun recordSaved(sha256: String, uriString: String, displayName: String, nowMs: Long = System.currentTimeMillis()) {
        if (sha256.isBlank() || uriString.isBlank()) return
        store.put(
            SavedGalleryRecord(
                sha256 = sha256,
                uriString = uriString,
                displayName = displayName,
                savedAtMs = nowMs
            )
        )
    }

    fun remove(sha256: String) {
        if (sha256.isNotBlank()) store.remove(sha256)
    }
}

private class SharedPrefsSavedGalleryStore(context: Context) : SavedGalleryStore {
    private val prefs = context.applicationContext.getSharedPreferences(
        "venom_saved_gallery_registry",
        Context.MODE_PRIVATE
    )

    override fun get(sha256: String): SavedGalleryRecord? {
        val raw = prefs.getString(sha256, null) ?: return null
        val parts = raw.split('\u001F')
        if (parts.size < 3) return null
        val uriString = parts[0]
        val displayName = parts[1]
        val savedAtMs = parts[2].toLongOrNull() ?: 0L
        return SavedGalleryRecord(
            sha256 = sha256,
            uriString = uriString,
            displayName = displayName,
            savedAtMs = savedAtMs
        )
    }

    override fun put(record: SavedGalleryRecord) {
        val safeName = record.displayName.replace('\u001F', '_')
        val encoded = "${record.uriString}\u001F$safeName\u001F${record.savedAtMs}"
        prefs.edit().putString(record.sha256, encoded).apply()
    }

    override fun remove(sha256: String) {
        prefs.edit().remove(sha256).apply()
    }
}

/**
 * 1-Tap Save to Pictures/VenomAI or Downloads/VenomAI (Android 10+ MediaStore safe, zero storage permissions)
 * with SHA-256 + live ContentResolver duplicate prevention, in-flight mutex lock, & Share utility.
 */
object TaskMediaExporter {

    private val saveMutex = Mutex()

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun verifyMediaEntryExists(context: Context, uriString: String): Boolean {
        return if (uriString.startsWith("content://")) {
            runCatching {
                val uri = Uri.parse(uriString)
                val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_TRASHED)
                } else {
                    arrayOf(MediaStore.MediaColumns._ID)
                }
                context.applicationContext.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val trashedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                        if (trashedIdx >= 0 && cursor.getInt(trashedIdx) != 0) {
                            return@use false
                        }
                    }
                    true
                } ?: false
            }.getOrDefault(false)
        } else {
            val f = File(uriString)
            f.exists() && f.length() > 0L
        }
    }

    private fun registryFor(context: Context): SavedGalleryDedupRegistry {
        return SavedGalleryDedupRegistry(
            store = SharedPrefsSavedGalleryStore(context),
            existsVerifier = { uriStr -> verifyMediaEntryExists(context, uriStr) }
        )
    }

    /**
     * Saves an image to Gallery (`Pictures/VenomAI`) while guaranteeing:
     * 1. No concurrent duplicate writes (serialized by [saveMutex]).
     * 2. No duplicate copies when the exact SHA-256 image already exists in Gallery
     *    (returns [SaveGalleryOutcome.alreadySaved] = true with its live [Uri]).
     * 3. Automatically re-saves if the user deleted or trashed the previous Gallery copy.
     */
    suspend fun saveImageToGalleryWithDedup(
        context: Context,
        artifact: TaskMediaArtifact
    ): Result<SaveGalleryOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(artifact.localPath)
            if (!src.exists() || src.length() <= 0L) error("File not found: ${artifact.displayName}")

            val sha256 = computeFileSha256(src)
            saveMutex.withLock {
                val registry = registryFor(context)
                val existing = registry.findExistingValidRecord(sha256)
                if (existing != null) {
                    val existingUri = if (existing.uriString.startsWith("content://")) {
                        Uri.parse(existing.uriString)
                    } else {
                        val f = File(existing.uriString)
                        runCatching {
                            FileProvider.getUriForFile(
                                context.applicationContext,
                                "${context.packageName}.fileprovider",
                                f
                            )
                        }.getOrElse { Uri.fromFile(f) }
                    }
                    return@withLock SaveGalleryOutcome(
                        message = "Already saved in Gallery",
                        uri = existingUri,
                        alreadySaved = true,
                        sha256 = sha256
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
                    try {
                        resolver.openOutputStream(uri)?.use { out ->
                            src.inputStream().use { inp -> inp.copyTo(out) }
                        } ?: error("Unable to write image to Gallery")
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    } catch (e: Throwable) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw e
                    }
                    registry.recordSaved(sha256, uri.toString(), artifact.displayName)
                    return@withLock SaveGalleryOutcome(
                        message = "Saved to Gallery: Pictures/VenomAI/${artifact.displayName} (${TerminalFormatters.formatBytes(src.length())})",
                        uri = uri,
                        alreadySaved = false,
                        sha256 = sha256
                    )
                } else {
                    val baseDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "VenomAI"
                    )
                    baseDir.mkdirs()
                    val dest = File(baseDir, artifact.displayName)
                    if (src.absolutePath != dest.absolutePath) {
                        src.copyTo(dest, overwrite = true)
                    }
                    MediaScannerConnection.scanFile(
                        context.applicationContext,
                        arrayOf(dest.absolutePath),
                        arrayOf(artifact.mimeType.ifBlank { "image/*" }),
                        null
                    )
                    registry.recordSaved(sha256, dest.absolutePath, dest.name)
                    val openUri = runCatching {
                        FileProvider.getUriForFile(
                            context.applicationContext,
                            "${context.packageName}.fileprovider",
                            dest
                        )
                    }.getOrElse { Uri.fromFile(dest) }
                    return@withLock SaveGalleryOutcome(
                        message = "Saved to Pictures/VenomAI/${dest.name} (${TerminalFormatters.formatBytes(dest.length())})",
                        uri = openUri,
                        alreadySaved = false,
                        sha256 = sha256
                    )
                }
            }
        }
    }

    /**
     * Opens a saved Gallery image URI in the system Gallery / Photos viewer.
     */
    fun openGalleryUri(context: Context, uri: Uri): Result<Unit> {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    suspend fun saveToPublicStorage(
        context: Context,
        artifact: TaskMediaArtifact
    ): Result<String> = withContext(Dispatchers.IO) {
        if (artifact.mediaType == TaskMediaType.IMAGE) {
            return@withContext saveImageToGalleryWithDedup(context, artifact).map { it.message }
        }
        runCatching {
            val src = File(artifact.localPath)
            if (!src.exists()) error("File not found: ${artifact.displayName}")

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

    suspend fun prepareShareIntent(context: Context, artifact: TaskMediaArtifact): Result<Intent> =
        withContext(Dispatchers.IO) {
            runCatching {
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
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = artifact.mimeType.ifBlank { "*/*" }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                Intent.createChooser(sendIntent, "Share ${artifact.displayName}").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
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
