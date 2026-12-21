package com.venomai.free.guardian

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class VaultFileMatch(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String,
    val isProtected: Boolean,
    val protectedReason: String?,
    val matchScore: Int
)

sealed class VaultActionResult {
    data class MatchesFound(val query: String, val matches: List<VaultFileMatch>) : VaultActionResult()
    data class Opened(val match: VaultFileMatch) : VaultActionResult()
    data class ConfirmationRequired(val match: VaultFileMatch, val doubleWarning: Boolean) : VaultActionResult()
    data class Deleted(val match: VaultFileMatch) : VaultActionResult()
    data class NotFound(val query: String, val scannedScope: String) : VaultActionResult()
    data class Error(val message: String) : VaultActionResult()
}

/**
 * Tool #95: Exact File Vault Manager.
 * Search-first exact/normalized filename lookup, safe FileProvider open, and strictly confirm-gated delete.
 */
object ExactFileVaultManager {

    private const val MAX_SEARCH_FILES = 15_000
    private const val SEARCH_TIME_BUDGET_MS = 4_000L

    fun matchFromExactPath(exactPath: String): VaultFileMatch? {
        val clean = exactPath.trim()
        if (clean.isBlank()) return null
        val file = File(clean)
        if (!file.exists() || !file.isFile) return null
        val prot = HomeGuardianPolicy.isProtectedPath(file.absolutePath)
        return VaultFileMatch(
            name = file.name,
            path = file.absolutePath,
            sizeBytes = runCatching { file.length() }.getOrDefault(0L),
            lastModifiedMs = runCatching { file.lastModified() }.getOrDefault(0L),
            mimeType = detectMimeType(file),
            isProtected = prot,
            protectedReason = HomeGuardianPolicy.protectedZoneReason(file.absolutePath),
            matchScore = 100
        )
    }

    fun listDirectoryEntries(dirPath: String, maxEntries: Int = 40): Result<List<VaultFileMatch>> = runCatching {
        val target = if (dirPath.isBlank()) Environment.getExternalStorageDirectory() else File(dirPath.trim())
        if (!target.exists() || !target.isDirectory) error("Folder does not exist: ${target.absolutePath}")
        val children = target.listFiles()?.toList().orEmpty()
        children
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            .take(maxEntries)
            .map { f ->
                VaultFileMatch(
                    name = if (f.isDirectory) "${f.name}/" else f.name,
                    path = f.absolutePath,
                    sizeBytes = if (f.isFile) runCatching { f.length() }.getOrDefault(0L) else 0L,
                    lastModifiedMs = runCatching { f.lastModified() }.getOrDefault(0L),
                    mimeType = if (f.isDirectory) "inode/directory" else detectMimeType(f),
                    isProtected = HomeGuardianPolicy.isProtectedPath(f.absolutePath),
                    protectedReason = HomeGuardianPolicy.protectedZoneReason(f.absolutePath),
                    matchScore = 100
                )
            }
    }

    fun createDirectory(dirPath: String): Result<File> = runCatching {
        val target = File(dirPath.trim())
        if (target.exists() && target.isDirectory) return@runCatching target
        if (!target.mkdirs()) error("Could not create folder: ${target.absolutePath}")
        target
    }

    fun copyFileSafe(srcPath: String, dstPath: String): Result<File> = runCatching {
        val src = File(srcPath.trim())
        val dst = File(dstPath.trim())
        if (!src.isFile) error("Source file not found: ${src.absolutePath}")
        dst.parentFile?.mkdirs()
        src.inputStream().buffered().use { inp ->
            dst.outputStream().buffered().use { out -> inp.copyTo(out) }
        }
        dst
    }

    fun moveOrRenameSafe(
        srcPath: String,
        dstPath: String,
        confirmed: Boolean,
        protectedDoubleConfirmed: Boolean = false
    ): Result<String> = runCatching {
        val src = File(srcPath.trim())
        val dst = File(dstPath.trim())
        if (!src.exists()) error("Source not found: ${src.absolutePath}")
        val isProt = HomeGuardianPolicy.isProtectedPath(src.absolutePath)
        if (!confirmed || (isProt && !protectedDoubleConfirmed)) {
            error("CONFIRMATION_REQUIRED")
        }
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return@runCatching "Moved to ${dst.absolutePath}"
        // Cross-volume fallback: copy + delete
        if (src.isFile) {
            src.inputStream().buffered().use { inp ->
                dst.outputStream().buffered().use { out -> inp.copyTo(out) }
            }
            if (!src.delete()) error("Copied to ${dst.absolutePath}, but Android blocked removing original.")
            return@runCatching "Moved to ${dst.absolutePath}"
        }
        error("Could not move folder across volumes.")
    }

    /**
     * Pure-Kotlin deterministic exact/normalized/partial matcher for JVM unit testing.
     * Higher matchScore = closer match (100 = exact case-insensitive, 85 = normalized stem, 60 = prefix, 40 = contains).
     */
    fun scoreFileNameMatch(query: String, candidateName: String): Int {
        val q = query.trim().lowercase(Locale.ROOT)
        val c = candidateName.trim().lowercase(Locale.ROOT)
        if (q.isBlank() || c.isBlank()) return 0
        if (q == c) return 100

        val qNorm = q.replace(Regex("[\\s_\\-]+"), "")
        val cNorm = c.replace(Regex("[\\s_\\-]+"), "")
        if (qNorm == cNorm) return 92

        val cStem = c.substringBeforeLast('.')
        if (q == cStem) return 85
        val cStemNorm = cStem.replace(Regex("[\\s_\\-]+"), "")
        if (qNorm == cStemNorm) return 80

        if (c.startsWith(q) || cNorm.startsWith(qNorm)) return 60
        if (c.contains(q) || cNorm.contains(qNorm)) return 40
        return 0
    }

    fun rankMatches(query: String, files: List<VaultFileMatch>, limit: Int = 10): List<VaultFileMatch> {
        return files
            .mapNotNull { f ->
                val s = scoreFileNameMatch(query, f.name)
                if (s > 0) f.copy(matchScore = s) else null
            }
            .sortedWith(compareByDescending<VaultFileMatch> { it.matchScore }.thenByDescending { it.lastModifiedMs })
            .take(limit)
    }

    suspend fun searchByExactName(context: Context, rawQuery: String): List<VaultFileMatch> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isBlank()) return@withContext emptyList()

        // If caller passed an absolute file path directly, resolve in <1ms (zero disk walk!)
        if (query.startsWith("/")) {
            matchFromExactPath(query)?.let { return@withContext listOf(it) }
        }

        val found = mutableListOf<VaultFileMatch>()
        val seenPaths = HashSet<String>()

        // 1) FAST INDEXED MediaStore query FIRST (~15ms with SQL LIKE filter!)
        runCatching {
            val uri = MediaStore.Files.getContentUri("external")
            val proj = arrayOf(
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.MIME_TYPE
            )
            val stem = query.substringBeforeLast('.').ifBlank { query }
            val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR ${MediaStore.MediaColumns.DATA} LIKE ?"
            val selArgs = arrayOf("%$stem%", "%$stem%")
            context.contentResolver.query(uri, proj, selection, selArgs, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
                val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeIdx = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                while (c.moveToNext() && found.size < 40) {
                    coroutineContext.ensureActive()
                    val path = if (dataIdx >= 0) c.getString(dataIdx) else null
                    val name = if (nameIdx >= 0) c.getString(nameIdx) else path?.substringAfterLast('/')
                    if (path.isNullOrBlank() || name.isNullOrBlank()) continue
                    val score = scoreFileNameMatch(query, name)
                    if (score > 0 && seenPaths.add(path)) {
                        val size = if (sizeIdx >= 0) c.getLong(sizeIdx) else File(path).length()
                        val mod = if (modIdx >= 0) c.getLong(modIdx) * 1000L else File(path).lastModified()
                        val mime = (if (mimeIdx >= 0) c.getString(mimeIdx) else null) ?: detectMimeType(File(path))
                        val prot = HomeGuardianPolicy.isProtectedPath(path)
                        found += VaultFileMatch(
                            name = name,
                            path = path,
                            sizeBytes = size,
                            lastModifiedMs = mod,
                            mimeType = mime,
                            isProtected = prot,
                            protectedReason = HomeGuardianPolicy.protectedZoneReason(path),
                            matchScore = score
                        )
                    }
                }
            }
        }

        // Fast return if MediaStore already found exact match(es)
        if (found.any { it.matchScore >= 92 }) {
            return@withContext rankMatches(query, found, limit = 10)
        }

        // 2) Bounded 4-second DFS fallback ONLY if All Files Access is granted and MediaStore missed it
        val allAccess = DeepPhoneScannerEngine.hasAllFilesAccess()
        if (allAccess && found.size < 5) {
            val deadlineMs = System.currentTimeMillis() + SEARCH_TIME_BUDGET_MS
            val root = Environment.getExternalStorageDirectory()
            val stack = ArrayDeque<File>()
            stack.add(root)
            var visited = 0
            while (stack.isNotEmpty() && visited < MAX_SEARCH_FILES && System.currentTimeMillis() < deadlineMs) {
                coroutineContext.ensureActive()
                val dir = stack.removeLast()
                val norm = HomeGuardianPolicy.normalizePath(dir.absolutePath)
                if (norm.endsWith("/android/data") || norm.endsWith("/android/obb")) continue
                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                for (child in children) {
                    if (System.currentTimeMillis() >= deadlineMs || visited >= MAX_SEARCH_FILES) break
                    if (child.isDirectory) {
                        if (!child.name.startsWith(".thumbnails", ignoreCase = true)) {
                            stack.add(child)
                        }
                    } else if (child.isFile) {
                        visited++
                        val score = scoreFileNameMatch(query, child.name)
                        if (score > 0 && seenPaths.add(child.absolutePath)) {
                            val prot = HomeGuardianPolicy.isProtectedPath(child.absolutePath)
                            found += VaultFileMatch(
                                name = child.name,
                                path = child.absolutePath,
                                sizeBytes = runCatching { child.length() }.getOrDefault(0L),
                                lastModifiedMs = runCatching { child.lastModified() }.getOrDefault(0L),
                                mimeType = detectMimeType(child),
                                isProtected = prot,
                                protectedReason = HomeGuardianPolicy.protectedZoneReason(child.absolutePath),
                                matchScore = score
                            )
                            if (score == 100) return@withContext rankMatches(query, found, limit = 10)
                        }
                    }
                }
            }
        }

        rankMatches(query, found, limit = 10)
    }

    fun openFileSafely(context: Context, match: VaultFileMatch): VaultActionResult {
        val file = File(match.path)
        if (!file.exists()) return VaultActionResult.Error("File no longer exists: ${match.path}")
        return try {
            val authority = "${context.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, match.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            VaultActionResult.Opened(match)
        } catch (e: Throwable) {
            VaultActionResult.Error("Cannot open '${match.name}': ${e.message ?: "No compatible app or FileProvider scope"}")
        }
    }

    /**
     * Strictly confirm-gated deletion (Rule 1 & Rule 2).
     * Never deletes without explicit confirmation. Extra double-warning for Protected Zones.
     */
    fun deleteFileConfirmed(
        match: VaultFileMatch,
        userConfirmed: Boolean,
        protectedZoneDoubleConfirmed: Boolean = false,
        context: Context? = null
    ): VaultActionResult {
        if (!userConfirmed) {
            return VaultActionResult.ConfirmationRequired(match, doubleWarning = match.isProtected)
        }
        if (match.isProtected && !protectedZoneDoubleConfirmed) {
            return VaultActionResult.ConfirmationRequired(match, doubleWarning = true)
        }
        val file = File(match.path)
        if (!file.exists()) {
            return VaultActionResult.Error("File not found at ${match.path}")
        }
        // 1) Direct POSIX delete (instant with All Files Access)
        val directDeleted = runCatching { file.delete() }.getOrDefault(false)
        if (directDeleted) {
            if (context != null) {
                runCatching { MediaScannerConnection.scanFile(context.applicationContext, arrayOf(match.path), null, null) }
            }
            return VaultActionResult.Deleted(match)
        }
        // 2) Scoped Storage MediaStore fallback delete
        if (context != null) {
            val rows = runCatching {
                context.applicationContext.contentResolver.delete(
                    MediaStore.Files.getContentUri("external"),
                    "${MediaStore.MediaColumns.DATA} = ?",
                    arrayOf(match.path)
                )
            }.getOrDefault(0)
            if (rows > 0 && !file.exists()) {
                return VaultActionResult.Deleted(match)
            }
        }
        return VaultActionResult.Error(
            "Android blocked deleting '${match.name}' at ${match.path}. Grant 'All Files Access' in Settings for full Termux-style file delete."
        )
    }

    fun detectMimeType(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext.isBlank()) return "application/octet-stream"
        val androidMime = runCatching {
            MimeTypeMap.getSingleton()?.getMimeTypeFromExtension(ext)
        }.getOrNull()
        if (!androidMime.isNullOrBlank()) return androidMime
        return when (ext) {
            "txt", "log", "md", "csv" -> "text/plain"
            "json" -> "application/json"
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }
}
