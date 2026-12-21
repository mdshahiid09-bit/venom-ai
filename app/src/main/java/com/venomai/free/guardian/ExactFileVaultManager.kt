package com.venomai.free.guardian

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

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

    private const val MAX_SEARCH_FILES = 30_000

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

        val found = mutableListOf<VaultFileMatch>()
        val seenPaths = HashSet<String>()
        val allAccess = DeepPhoneScannerEngine.hasAllFilesAccess()

        if (allAccess) {
            val root = Environment.getExternalStorageDirectory()
            val stack = ArrayDeque<File>()
            stack.add(root)
            var visited = 0
            while (stack.isNotEmpty() && visited < MAX_SEARCH_FILES) {
                val dir = stack.removeLast()
                val norm = HomeGuardianPolicy.normalizePath(dir.absolutePath)
                if (norm.endsWith("/android/data") || norm.endsWith("/android/obb")) continue
                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                for (child in children) {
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
                                sizeBytes = child.length(),
                                lastModifiedMs = child.lastModified(),
                                mimeType = detectMimeType(child),
                                isProtected = prot,
                                protectedReason = HomeGuardianPolicy.protectedZoneReason(child.absolutePath),
                                matchScore = score
                            )
                        }
                    }
                }
            }
        }

        // MediaStore fallback/supplement
        runCatching {
            val uri = MediaStore.Files.getContentUri("external")
            val proj = arrayOf(
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.MIME_TYPE
            )
            context.contentResolver.query(uri, proj, null, null, null)?.use { c ->
                val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeIdx = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                while (c.moveToNext()) {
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
        protectedZoneDoubleConfirmed: Boolean = false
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
        return if (file.delete()) {
            VaultActionResult.Deleted(match)
        } else {
            VaultActionResult.Error("Android blocked deleting '${match.name}' at ${match.path}. Check All Files Access permission.")
        }
    }

    fun detectMimeType(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}
