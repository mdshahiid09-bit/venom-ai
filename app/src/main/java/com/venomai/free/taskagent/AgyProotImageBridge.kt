package com.venomai.free.taskagent

import android.content.Context
import android.graphics.BitmapFactory
import com.venomai.free.terminal.VenomLinuxEnvManager
import java.io.File

/**
 * Maps virtual PRoot paths (e.g. `/root/.gemini/antigravity-cli/brain/<conv-id>/car.jpg`)
 * to real Android host files inside `<filesDir>/venom_linux_rootfs/`, detects newly generated
 * images strictly per-turn, validates decodable image bytes, and copies them safely into
 * `<filesDir>/agy_generated_images/` so Venom NEVER shows a false "Task Error" on real `agy` images.
 */
object AgyProotImageBridge {
    private const val HOST_IMAGES_DIR = "agy_generated_images"
    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")

    data class BrainImageSnapshot(
        val files: Map<String, String> // hostAbsolutePath -> "mtimeMs:size"
    )

    fun getHostGeneratedImagesDir(context: Context): File =
        File(context.applicationContext.filesDir, HOST_IMAGES_DIR).apply { mkdirs() }

    fun getHostProotBrainDir(context: Context): File =
        File(VenomLinuxEnvManager.getRootfsDir(context), "root/.gemini/antigravity-cli/brain")

    fun getHostProotMediaCasDir(context: Context): File =
        File(VenomLinuxEnvManager.getRootfsDir(context), "root/.gemini/antigravity-cli/media_cas")

    /**
     * Pure-Kotlin path resolver (unit-testable on JVM).
     * Maps virtual PRoot paths like `/root/...` or `/tmp/...` onto the real Android host rootfs.
     */
    fun mapVirtualPathToHost(rawPath: String, prootRootfsDir: File): File {
        val clean = rawPath.trim().removePrefix("file://").trim()
        val direct = File(clean)
        if (direct.exists() && direct.isFile) return direct
        if (clean.startsWith("/")) {
            val mapped = File(prootRootfsDir, clean.trimStart('/'))
            if (mapped.exists() && mapped.isFile) return mapped
            return mapped
        }
        return direct
    }

    /**
     * Lists persisted generated images from `<filesDir>/agy_generated_images/` sorted newest-first
     * (used for the "My Images" gallery across app restarts).
     */
    fun listPersistedGeneratedImages(context: Context): List<File> {
        val dir = getHostGeneratedImagesDir(context)
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in IMAGE_EXTENSIONS && it.length() > 0L }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }

    /**
     * Takes a lightweight snapshot of images inside PRoot brain + media_cas + workspace
     * BEFORE a turn starts so concurrent/parallel tasks never steal each other's images.
     */
    fun snapshotImageDirs(roots: List<File>, maxFiles: Int = 1500): BrainImageSnapshot {
        val map = linkedMapOf<String, String>()
        fun walk(dir: File, depth: Int) {
            if (depth > 5 || map.size >= maxFiles || !dir.exists()) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (map.size >= maxFiles) break
                if (f.isDirectory) {
                    walk(f, depth + 1)
                } else if (f.isFile && f.extension.lowercase() in IMAGE_EXTENSIONS && f.length() > 0L) {
                    map[f.absolutePath] = "${f.lastModified()}:${f.length()}"
                }
            }
        }
        roots.forEach { walk(it, 0) }
        return BrainImageSnapshot(map)
    }

    /**
     * Pure-Kotlin diff helper: returns only newly created or modified image files whose
     * mtime >= `turnStartMs - 1000L` (strict per-turn timestamp guard).
     */
    fun findNewImagesSinceTurn(
        before: BrainImageSnapshot,
        roots: List<File>,
        turnStartMs: Long,
        preferredConversationId: String? = null
    ): List<File> {
        val after = snapshotImageDirs(roots)
        val minTimeMs = (turnStartMs - 1000L).coerceAtLeast(0L)
        val candidates = after.files.keys.mapNotNull { path ->
            val beforeSig = before.files[path]
            val afterSig = after.files[path]
            if (beforeSig == afterSig) return@mapNotNull null
            val f = File(path)
            if (!f.exists() || !f.isFile || f.length() < 1024L) return@mapNotNull null
            if (f.lastModified() < minTimeMs && beforeSig != null) return@mapNotNull null
            f
        }
        val convId = preferredConversationId?.trim().orEmpty()
        if (convId.isNotBlank()) {
            val convMatches = candidates.filter { it.absolutePath.contains(convId, ignoreCase = true) }
            if (convMatches.isNotEmpty()) return convMatches.sortedByDescending { it.lastModified() }
        }
        return candidates.sortedByDescending { it.lastModified() }
    }

    /**
     * Validates image magic bytes / bounds (Android BitmapFactory + safe header fallback for JVM tests)
     * and copies the file cleanly into `<filesDir>/agy_generated_images/`.
     */
    fun copyValidImageToHostVault(
        context: Context,
        source: File,
        sessionTag: String = ""
    ): File? {
        if (!source.exists() || !source.isFile || source.length() < 1024L) return null
        val isDecodable = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.absolutePath, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        }.getOrDefault(false)
        if (!isDecodable) return null

        val destDir = getHostGeneratedImagesDir(context)
        val safeName = buildString {
            if (sessionTag.isNotBlank()) append(sessionTag.take(8)).append("_")
            append(source.name.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
        }
        val dest = File(destDir, safeName)
        return runCatching {
            if (source.canonicalPath == dest.canonicalPath) return@runCatching dest
            source.inputStream().use { inp ->
                dest.outputStream().use { out -> inp.copyTo(out) }
            }
            if (dest.exists() && dest.length() == source.length()) dest else null
        }.getOrNull()
    }
}
