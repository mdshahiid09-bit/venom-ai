package com.venomai.free.terminal

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume

/**
 * Complete on-demand File Manager & Media Inspector Engine for Venom AI.
 * Supports CRUD, Duplicate APK & Large File scanning, PDF/APK/ZIP/OCR reading,
 * Safe Trash (.venom_trash) undo recovery, and mandatory Delete/Overwrite confirmation.
 */
class VenomFileManagerEngine(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    companion object {
        const val DEFAULT_ROOT = "/storage/emulated/0"
        private const val TRASH_DIR_NAME = ".venom_trash"
        private const val TRASH_INDEX_FILE = "trash_index.json"
        private const val MAX_TEXT_READ_BYTES = 180_000
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun resolvePath(rawPath: String, workingDir: String = DEFAULT_ROOT): File {
        val cleaned = rawPath.trim()
        if (cleaned.isEmpty() || cleaned == ".") return File(workingDir)
        if (cleaned.startsWith("/")) return File(cleaned)
        if (cleaned.startsWith("~")) {
            return File(workingDir, cleaned.removePrefix("~").removePrefix("/"))
        }
        return File(workingDir, cleaned)
    }

    private fun isProtected(target: File, protectedFolders: List<String>): Boolean {
        val abs = target.absolutePath
        return protectedFolders.any { folder ->
            val clean = folder.trim().removePrefix("/")
            clean.isNotEmpty() && (abs.endsWith("/$clean") || abs.contains("/$clean/"))
        }
    }

    suspend fun listDirectory(
        rawPath: String,
        workingDir: String = DEFAULT_ROOT,
        maxItems: Int = 60
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val dir = resolvePath(rawPath, workingDir)
        if (!dir.exists()) {
            return@withContext FileOperationResult(false, "Folder nahi mila: ${dir.absolutePath}")
        }
        if (!dir.isDirectory) {
            return@withContext FileOperationResult(false, "Ye folder nahi, ek file hai: ${dir.name}")
        }
        val children = dir.listFiles()?.sortedWith(
            compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
        ) ?: return@withContext FileOperationResult(
            false,
            "Storage access denied ya empty: ${dir.absolutePath}. Permission Manager mein All Files Access check karein."
        )

        val shown = children.take(maxItems.coerceIn(5, 150))
        val lines = shown.map { f ->
            if (f.isDirectory) {
                val count = f.listFiles()?.size ?: 0
                "📁 ${f.name}/ ($count items)"
            } else {
                "📄 ${f.name} (${TerminalFormatters.formatBytes(f.length())})"
            }
        }
        val extra = if (children.size > shown.size) "\n...aur ${children.size - shown.size} items" else ""
        FileOperationResult(
            success = true,
            message = "Listed ${shown.size} of ${children.size} items in ${dir.absolutePath}",
            affectedPath = dir.absolutePath,
            contentPreview = lines.joinToString("\n") + extra
        )
    }

    suspend fun createFolder(
        rawPath: String,
        workingDir: String = DEFAULT_ROOT
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val dir = resolvePath(rawPath, workingDir)
        if (dir.exists() && dir.isDirectory) {
            return@withContext FileOperationResult(true, "Folder pehle se maujood hai: ${dir.absolutePath}", dir.absolutePath, dir.name)
        }
        val ok = dir.mkdirs()
        if (ok) {
            FileOperationResult(true, "Folder bana diya gaya: ${dir.absolutePath}", dir.absolutePath, dir.name)
        } else {
            FileOperationResult(false, "Folder nahi ban saka: ${dir.absolutePath}. All Files Access permission check karein.")
        }
    }

    suspend fun writeFile(
        rawPath: String,
        content: String,
        workingDir: String = DEFAULT_ROOT,
        append: Boolean = false,
        requireOverwriteConfirmation: Boolean = true,
        confirmed: Boolean = false,
        protectedFolders: List<String> = emptyList()
    ): FileOperationResult = withContext(Dispatchers.IO) {
        if (VenomLinuxSandbox.isBlockedApkOrAppBuildFile(rawPath)) {
            return@withContext FileOperationResult(false, VenomLinuxSandbox.APK_BLOCK_MESSAGE)
        }
        val file = resolvePath(rawPath, workingDir)
        if (isProtected(file, protectedFolders)) {
            return@withContext FileOperationResult(false, "Protected folder mein write blocked hai: ${file.absolutePath}")
        }
        if (file.exists() && file.isFile && !append && requireOverwriteConfirmation && !confirmed) {
            val size = file.length()
            val pending = PendingDestructiveAction(
                id = UUID.randomUUID().toString(),
                actionType = "OVERWRITE",
                affectedPath = file.absolutePath,
                fileName = file.name,
                sizeBytes = size,
                summaryPrompt = "File '${file.name}' (${TerminalFormatters.formatBytes(size)}) pehle se maujood hai. Overwrite karne ke liye 'Haan' ya Confirm dabayein.",
                newContent = content
            )
            return@withContext FileOperationResult(
                success = false,
                message = pending.summaryPrompt,
                affectedPath = file.absolutePath,
                fileName = file.name,
                sizeBytes = size,
                requiresConfirmation = true,
                pendingAction = pending
            )
        }
        runCatching {
            file.parentFile?.mkdirs()
            if (append && file.exists()) {
                file.appendText(content)
            } else {
                file.writeText(content)
            }
            val newSize = file.length()
            FileOperationResult(
                success = true,
                message = "${if (append) "Appended to" else "Saved"} ${file.name} (${TerminalFormatters.formatBytes(newSize)}) at ${file.absolutePath}",
                affectedPath = file.absolutePath,
                fileName = file.name,
                sizeBytes = newSize
            )
        }.getOrElse { err ->
            FileOperationResult(false, "File write failed: ${err.message ?: "unknown error"}")
        }
    }

    suspend fun renameOrMove(
        sourceRaw: String,
        destRaw: String,
        workingDir: String = DEFAULT_ROOT,
        requireOverwriteConfirmation: Boolean = true,
        confirmed: Boolean = false,
        protectedFolders: List<String> = emptyList()
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val src = resolvePath(sourceRaw, workingDir)
        val dst = resolvePath(destRaw, workingDir)
        if (!src.exists()) return@withContext FileOperationResult(false, "Source nahi mila: ${src.absolutePath}")
        if (isProtected(src, protectedFolders) || isProtected(dst, protectedFolders)) {
            return@withContext FileOperationResult(false, "Protected folder par rename/move blocked hai.")
        }
        if (dst.exists() && requireOverwriteConfirmation && !confirmed) {
            val pending = PendingDestructiveAction(
                id = UUID.randomUUID().toString(),
                actionType = "OVERWRITE",
                affectedPath = src.absolutePath,
                fileName = dst.name,
                sizeBytes = dst.length(),
                destPath = dst.absolutePath,
                summaryPrompt = "Destination '${dst.name}' (${TerminalFormatters.formatBytes(dst.length())}) pehle se hai. Replace karne ke liye Confirm karein."
            )
            return@withContext FileOperationResult(
                success = false,
                message = pending.summaryPrompt,
                affectedPath = dst.absolutePath,
                fileName = dst.name,
                sizeBytes = dst.length(),
                requiresConfirmation = true,
                pendingAction = pending
            )
        }
        runCatching {
            dst.parentFile?.mkdirs()
            if (dst.exists()) dst.deleteRecursively()
            val renamed = src.renameTo(dst)
            if (renamed) {
                FileOperationResult(true, "Moved/Renamed to ${dst.absolutePath}", dst.absolutePath, dst.name, dst.length())
            } else {
                src.copyRecursively(dst, overwrite = true)
                src.deleteRecursively()
                FileOperationResult(true, "Moved to ${dst.absolutePath}", dst.absolutePath, dst.name, dst.length())
            }
        }.getOrElse { err ->
            FileOperationResult(false, "Rename/Move failed: ${err.message}")
        }
    }

    suspend fun deletePath(
        rawPath: String,
        workingDir: String = DEFAULT_ROOT,
        requireConfirmation: Boolean = true,
        confirmed: Boolean = false,
        useSafeTrash: Boolean = true,
        protectedFolders: List<String> = emptyList()
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val target = resolvePath(rawPath, workingDir)
        if (!target.exists()) return@withContext FileOperationResult(false, "File/Folder nahi mila: ${target.absolutePath}")
        if (isProtected(target, protectedFolders)) {
            return@withContext FileOperationResult(false, "Protected folder delete nahi kar sakte: ${target.absolutePath}")
        }
        val (sizeBytes, itemCount) = computeSizeAndCount(target)
        if (requireConfirmation && !confirmed) {
            val pending = PendingDestructiveAction(
                id = UUID.randomUUID().toString(),
                actionType = "DELETE",
                affectedPath = target.absolutePath,
                fileName = target.name,
                sizeBytes = sizeBytes,
                itemCount = itemCount,
                summaryPrompt = "Delete confirm karein: '${target.name}' (${TerminalFormatters.formatBytes(sizeBytes)}, $itemCount item${if (itemCount > 1) "s" else ""}). Kya main delete kar du? 'Haan' ya Confirm dabayein."
            )
            return@withContext FileOperationResult(
                success = false,
                message = pending.summaryPrompt,
                affectedPath = target.absolutePath,
                fileName = target.name,
                sizeBytes = sizeBytes,
                requiresConfirmation = true,
                pendingAction = pending
            )
        }

        if (useSafeTrash) {
            val moved = moveToTrash(target, sizeBytes)
            if (moved != null) {
                return@withContext FileOperationResult(
                    success = true,
                    message = "Moved '${target.name}' (${TerminalFormatters.formatBytes(sizeBytes)}) to Safe Trash. Undo karne ke liye 'Last deleted file wapas lao' bolein.",
                    affectedPath = target.absolutePath,
                    fileName = target.name,
                    sizeBytes = sizeBytes
                )
            }
        }

        val deleted = target.deleteRecursively()
        if (deleted) {
            FileOperationResult(
                success = true,
                message = "Deleted '${target.name}' (${TerminalFormatters.formatBytes(sizeBytes)}).",
                affectedPath = target.absolutePath,
                fileName = target.name,
                sizeBytes = sizeBytes
            )
        } else {
            FileOperationResult(false, "Delete fail ho gaya: ${target.absolutePath}")
        }
    }

    suspend fun readFileSmart(
        rawPath: String,
        workingDir: String = DEFAULT_ROOT,
        enableApkZipPdfOcr: Boolean = true
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val file = resolvePath(rawPath, workingDir)
        if (!file.exists() || !file.isFile) {
            return@withContext FileOperationResult(false, "File nahi mili: ${file.absolutePath}")
        }
        val ext = file.extension.lowercase()
        val size = file.length()
        return@withContext when {
            ext == "apk" && enableApkZipPdfOcr -> readApkMetadata(file)
            ext == "zip" && enableApkZipPdfOcr -> readZipListing(file)
            ext == "pdf" && enableApkZipPdfOcr -> readPdfSmart(file)
            ext in setOf("jpg", "jpeg", "png", "webp", "bmp") && enableApkZipPdfOcr -> readImageOcr(file)
            else -> runCatching {
                val bytes = if (size > MAX_TEXT_READ_BYTES) {
                    FileInputStream(file).use { fis ->
                        val arr = ByteArray(MAX_TEXT_READ_BYTES)
                        val read = fis.read(arr)
                        if (read > 0) arr.copyOf(read) else ByteArray(0)
                    }
                } else {
                    file.readBytes()
                }
                val text = String(bytes, Charsets.UTF_8)
                val truncatedNote = if (size > MAX_TEXT_READ_BYTES) "\n...[truncated at 180 KB]" else ""
                FileOperationResult(
                    success = true,
                    message = "Read ${file.name} (${TerminalFormatters.formatBytes(size)})",
                    affectedPath = file.absolutePath,
                    fileName = file.name,
                    sizeBytes = size,
                    contentPreview = text + truncatedNote
                )
            }.getOrElse { err ->
                FileOperationResult(false, "File read error: ${err.message}")
            }
        }
    }

    private fun readApkMetadata(file: File): FileOperationResult {
        val pm = appContext.packageManager
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, 0)
            }
        }.getOrNull()

        val summary = if (info != null) {
            val appInfo = info.applicationInfo?.apply {
                sourceDir = file.absolutePath
                publicSourceDir = file.absolutePath
            }
            val label = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: file.nameWithoutExtension
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            "APK: $label\nPackage: ${info.packageName}\nVersion: ${info.versionName ?: "N/A"} (code $vCode)\nSize: ${TerminalFormatters.formatBytes(file.length())}\nPath: ${file.absolutePath}"
        } else {
            "APK file: ${file.name} (${TerminalFormatters.formatBytes(file.length())}) — metadata parse nahi ho paya."
        }
        return FileOperationResult(true, "APK inspected: ${file.name}", file.absolutePath, file.name, file.length(), summary)
    }

    private fun readZipListing(file: File): FileOperationResult {
        return runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries().asSequence().take(80).map { e ->
                    "${if (e.isDirectory) "📁" else "📄"} ${e.name} (${TerminalFormatters.formatBytes(e.size.coerceAtLeast(0L))})"
                }.toList()
                val text = "ZIP Archive: ${file.name} (${TerminalFormatters.formatBytes(file.length())})\nEntries (${entries.size} shown):\n" + entries.joinToString("\n")
                FileOperationResult(true, "ZIP inspected: ${file.name}", file.absolutePath, file.name, file.length(), text)
            }
        }.getOrElse { err ->
            FileOperationResult(false, "ZIP read failed: ${err.message}")
        }
    }

    private suspend fun readPdfSmart(file: File): FileOperationResult {
        return runCatching {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val extractedPages = StringBuilder()
            var totalPages = 0
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    totalPages = renderer.pageCount
                    val pagesToScan = minOf(totalPages, 3)
                    for (i in 0 until pagesToScan) {
                        renderer.openPage(i).use { page ->
                            val scale = (1200f / maxOf(page.width, page.height, 1)).coerceIn(1f, 2f)
                            val w = (page.width * scale).toInt().coerceIn(200, 1600)
                            val h = (page.height * scale).toInt().coerceIn(200, 2200)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val pageText = runMlKitOcr(bmp)
                            bmp.recycle()
                            if (pageText.isNotBlank()) {
                                extractedPages.append("--- Page ${i + 1} ---\n").append(pageText).append("\n\n")
                            }
                        }
                    }
                }
            }
            val body = extractedPages.toString().trim().ifBlank { "(No readable text detected in first pages)" }
            FileOperationResult(
                success = true,
                message = "PDF read (${file.name}, $totalPages pages, ${TerminalFormatters.formatBytes(file.length())})",
                affectedPath = file.absolutePath,
                fileName = file.name,
                sizeBytes = file.length(),
                contentPreview = "PDF: ${file.name} ($totalPages pages)\n\n$body"
            )
        }.getOrElse { err ->
            FileOperationResult(false, "PDF read failed: ${err.message}")
        }
    }

    private suspend fun readImageOcr(file: File): FileOperationResult {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                ?: return FileOperationResult(false, "Image decode nahi ho saki: ${file.name}")
            val ocrText = runMlKitOcr(bmp)
            val dims = "${bmp.width}x${bmp.height}"
            bmp.recycle()
            val preview = "Image: ${file.name} ($dims, ${TerminalFormatters.formatBytes(file.length())})\nOCR Text:\n${ocrText.ifBlank { "(No text detected in image)" }}"
            FileOperationResult(true, "Image OCR complete: ${file.name}", file.absolutePath, file.name, file.length(), preview)
        }.getOrElse { err ->
            FileOperationResult(false, "Image OCR failed: ${err.message}")
        }
    }

    private suspend fun runMlKitOcr(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val input = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(input)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text.trim())
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume("")
            }
    }

    suspend fun searchFiles(
        query: String,
        rootPath: String = DEFAULT_ROOT,
        extensionFilter: String? = null,
        maxResults: Int = 50
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.exists() || !root.isDirectory) {
            return@withContext FileOperationResult(false, "Search folder nahi mila: $rootPath")
        }
        val q = query.trim().lowercase()
        val ext = extensionFilter?.trim()?.removePrefix(".")?.lowercase()
        val matches = mutableListOf<File>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)

        while (queue.isNotEmpty() && matches.size < maxResults) {
            val (dir, depth) = queue.removeFirst()
            if (depth > 6) continue
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.name == TRASH_DIR_NAME || child.name == "Android") continue
                if (child.isDirectory) {
                    if (q.isNotEmpty() && ext.isNullOrBlank() && child.name.lowercase().contains(q)) {
                        matches.add(child)
                    }
                    queue.add(child to depth + 1)
                } else {
                    val nameMatch = q.isEmpty() || child.name.lowercase().contains(q)
                    val extMatch = ext.isNullOrBlank() || child.extension.lowercase() == ext
                    if (nameMatch && extMatch) {
                        matches.add(child)
                        if (matches.size >= maxResults) break
                    }
                }
            }
        }

        val summary = if (matches.isEmpty()) {
            "Koi matching file nahi mili ('$query')."
        } else {
            matches.joinToString("\n") { f ->
                "${if (f.isDirectory) "📁" else "📄"} ${f.absolutePath} (${TerminalFormatters.formatBytes(f.length())})"
            }
        }
        FileOperationResult(true, "Found ${matches.size} match(es) for '$query'", rootPath, contentPreview = summary)
    }

    suspend fun scanDuplicateApksAndLargeFiles(
        rootPath: String = DEFAULT_ROOT,
        largeThresholdMb: Int = 50
    ): DuplicateScanReport = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        val apks = mutableListOf<DuplicateApkItem>()
        val largeFiles = mutableListOf<LargeFileItem>()
        val junkFiles = mutableListOf<LargeFileItem>()
        var totalScanned = 0
        val largeThresholdBytes = largeThresholdMb.coerceAtLeast(10).toLong() * 1024L * 1024L
        val pm = appContext.packageManager

        val queue = ArrayDeque<Pair<File, Int>>()
        if (root.exists() && root.isDirectory) queue.add(root to 0)

        while (queue.isNotEmpty() && totalScanned < 6000) {
            val (dir, depth) = queue.removeFirst()
            if (depth > 6) continue
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.name == TRASH_DIR_NAME || child.name == "Android") continue
                if (child.isDirectory) {
                    queue.add(child to depth + 1)
                } else {
                    totalScanned++
                    val len = child.length()
                    val ext = child.extension.lowercase()
                    if (ext == "apk") {
                        val pkgInfo = runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                pm.getPackageArchiveInfo(child.absolutePath, PackageManager.PackageInfoFlags.of(0))
                            } else {
                                @Suppress("DEPRECATION")
                                pm.getPackageArchiveInfo(child.absolutePath, 0)
                            }
                        }.getOrNull()
                        val pkgName = pkgInfo?.packageName ?: child.nameWithoutExtension.replace(Regex("[\\s_-]?\\(?\\d+\\)?$"), "").lowercase()
                        apks.add(
                            DuplicateApkItem(
                                filePath = child.absolutePath,
                                fileName = child.name,
                                packageName = pkgName,
                                versionName = pkgInfo?.versionName ?: "?",
                                sizeBytes = len,
                                lastModifiedMs = child.lastModified()
                            )
                        )
                    }
                    if (len >= largeThresholdBytes) {
                        largeFiles.add(LargeFileItem(child.absolutePath, child.name, len))
                    }
                    if (ext in setOf("tmp", "bak", "log", "cache") || (len == 0L && ext != "nomedia")) {
                        junkFiles.add(LargeFileItem(child.absolutePath, child.name, len))
                    }
                }
            }
        }

        val duplicateGroups = apks
            .groupBy { it.packageName }
            .filter { it.value.size > 1 }
            .map { (pkg, list) ->
                val sorted = list.sortedByDescending { it.lastModifiedMs }
                val reclaim = sorted.drop(1).sumOf { it.sizeBytes }
                DuplicateApkGroup(
                    key = pkg,
                    label = pkg,
                    items = sorted,
                    reclaimableBytes = reclaim
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        val totalReclaimable = duplicateGroups.sumOf { it.reclaimableBytes } + junkFiles.sumOf { it.sizeBytes }
        DuplicateScanReport(
            scannedDir = rootPath,
            totalFilesScanned = totalScanned,
            duplicateApkGroups = duplicateGroups,
            largeFiles = largeFiles.sortedByDescending { it.sizeBytes }.take(20),
            junkFiles = junkFiles.sortedByDescending { it.sizeBytes }.take(30),
            totalReclaimableBytes = totalReclaimable
        )
    }

    suspend fun zipPath(
        sourceRaw: String,
        outputZipRaw: String,
        workingDir: String = DEFAULT_ROOT
    ): FileOperationResult = withContext(Dispatchers.IO) {
        if (VenomLinuxSandbox.isBlockedApkOrAppBuildFile(outputZipRaw)) {
            return@withContext FileOperationResult(false, VenomLinuxSandbox.APK_BLOCK_MESSAGE)
        }
        val src = resolvePath(sourceRaw, workingDir)
        val outZip = resolvePath(outputZipRaw, workingDir)
        if (!src.exists()) return@withContext FileOperationResult(false, "Source nahi mila: ${src.absolutePath}")
        runCatching {
            outZip.parentFile?.mkdirs()
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
                fun addEntry(file: File, baseName: String) {
                    if (file.isDirectory) {
                        file.listFiles()?.forEach { child -> addEntry(child, "$baseName/${child.name}") }
                    } else {
                        zos.putNextEntry(ZipEntry(baseName))
                        BufferedInputStream(FileInputStream(file)).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                addEntry(src, src.name)
            }
            FileOperationResult(true, "ZIP created: ${outZip.absolutePath} (${TerminalFormatters.formatBytes(outZip.length())})", outZip.absolutePath, outZip.name, outZip.length())
        }.getOrElse { err ->
            FileOperationResult(false, "ZIP creation failed: ${err.message}")
        }
    }

    suspend fun unzipFile(
        zipRaw: String,
        destDirRaw: String,
        workingDir: String = DEFAULT_ROOT
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val zipFile = resolvePath(zipRaw, workingDir)
        val destDir = resolvePath(destDirRaw, workingDir)
        if (!zipFile.exists() || !zipFile.isFile) {
            return@withContext FileOperationResult(false, "ZIP file nahi mili: ${zipFile.absolutePath}")
        }
        runCatching {
            destDir.mkdirs()
            val canonicalDest = destDir.canonicalPath
            var count = 0
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(destDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                        throw SecurityException("Zip Slip blocked: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { zis.copyTo(it) }
                        count++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            FileOperationResult(true, "Unzipped $count files into ${destDir.absolutePath}", destDir.absolutePath, destDir.name)
        }.getOrElse { err ->
            FileOperationResult(false, "Unzip failed: ${err.message}")
        }
    }

    // ─── SAFE TRASH (.venom_trash) ───────────────────────────────────────────────

    /**
     * Real in-place file editor: modifies the EXACT existing file without creating a duplicate copy.
     * Supports modes: replace, append, prepend, insert_after, replace_lines, full_update.
     */
    suspend fun editFileInPlace(
        rawPath: String,
        mode: String,
        oldText: String = "",
        newText: String = "",
        startLine: Int = 1,
        endLine: Int = 1,
        workingDir: String = DEFAULT_ROOT
    ): FileOperationResult = withContext(Dispatchers.IO) {
        if (VenomLinuxSandbox.isBlockedApkOrAppBuildFile(rawPath)) {
            return@withContext FileOperationResult(false, VenomLinuxSandbox.APK_BLOCK_MESSAGE)
        }
        val file = resolvePath(rawPath, workingDir)
        if (!file.exists() || !file.isFile) {
            return@withContext FileOperationResult(false, "File not found to edit: ${file.absolutePath}")
        }
        runCatching {
            val original = file.readText(Charsets.UTF_8)
            val updated = when (mode.trim().lowercase()) {
                "append" -> {
                    val sep = if (original.isEmpty() || original.endsWith("\n")) "" else "\n"
                    original + sep + newText
                }
                "prepend" -> {
                    val sep = if (newText.endsWith("\n") || original.isEmpty()) "" else "\n"
                    newText + sep + original
                }
                "insert_after" -> {
                    if (oldText.isBlank() || !original.contains(oldText)) {
                        return@withContext FileOperationResult(false, "Anchor text not found in ${file.name} for insert_after.")
                    }
                    original.replaceFirst(oldText, oldText + "\n" + newText)
                }
                "replace" -> {
                    if (oldText.isBlank() || !original.contains(oldText)) {
                        return@withContext FileOperationResult(false, "Target text not found in ${file.name} for replace.")
                    }
                    original.replace(oldText, newText)
                }
                "replace_lines" -> {
                    val lines = original.split("\n").toMutableList()
                    val s = (startLine - 1).coerceIn(0, lines.size)
                    val e = endLine.coerceIn(s, lines.size)
                    val replacementLines = if (newText.isEmpty()) emptyList() else newText.split("\n")
                    lines.subList(s, e).clear()
                    lines.addAll(s, replacementLines)
                    lines.joinToString("\n")
                }
                "full_update" -> newText
                else -> return@withContext FileOperationResult(false, "Unsupported edit mode: $mode")
            }
            file.writeText(updated, Charsets.UTF_8)
            val lineCount = updated.count { it == '\n' } + 1
            FileOperationResult(
                success = true,
                message = "Edited in-place (${mode}): ${file.name} ($lineCount lines, ${TerminalFormatters.formatBytes(file.length())})",
                affectedPath = file.absolutePath,
                fileName = file.name,
                sizeBytes = file.length(),
                contentPreview = updated.take(3500)
            )
        }.getOrElse { err ->
            FileOperationResult(false, "Edit failed: ${err.message}")
        }
    }

    suspend fun createPdfFile(
        rawPath: String,
        title: String,
        markdownContent: String,
        workingDir: String = DEFAULT_ROOT
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val normalized = if (rawPath.trim().lowercase().endsWith(".pdf")) rawPath.trim() else "${rawPath.trim()}.pdf"
        if (VenomLinuxSandbox.isBlockedApkOrAppBuildFile(normalized)) {
            return@withContext FileOperationResult(false, VenomLinuxSandbox.APK_BLOCK_MESSAGE)
        }
        val outFile = resolvePath(normalized, workingDir)
        val res = VenomDocumentBuilder.createFormattedPdf(outFile, title, markdownContent)
        FileOperationResult(
            success = res.success,
            message = res.message,
            affectedPath = outFile.absolutePath,
            fileName = outFile.name,
            sizeBytes = res.sizeBytes,
            contentPreview = if (res.success) "Formatted PDF (${res.pageCount} pages) saved at ${outFile.absolutePath}" else res.message
        )
    }

    suspend fun createRtfFile(
        rawPath: String,
        title: String,
        markdownContent: String,
        workingDir: String = DEFAULT_ROOT
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val normalized = if (rawPath.trim().lowercase().endsWith(".rtf") || rawPath.trim().lowercase().endsWith(".doc")) {
            rawPath.trim()
        } else {
            "${rawPath.trim()}.rtf"
        }
        if (VenomLinuxSandbox.isBlockedApkOrAppBuildFile(normalized)) {
            return@withContext FileOperationResult(false, VenomLinuxSandbox.APK_BLOCK_MESSAGE)
        }
        val outFile = resolvePath(normalized, workingDir)
        val res = VenomDocumentBuilder.createRtfDocument(outFile, title, markdownContent)
        FileOperationResult(
            success = res.success,
            message = res.message,
            affectedPath = outFile.absolutePath,
            fileName = outFile.name,
            sizeBytes = res.sizeBytes,
            contentPreview = if (res.success) "Word-compatible RTF saved at ${outFile.absolutePath}" else res.message
        )
    }

    suspend fun convertHtmlToPdfFile(
        sourceHtmlRaw: String,
        outputPdfRaw: String,
        workingDir: String = DEFAULT_ROOT
    ): FileOperationResult = withContext(Dispatchers.IO) {
        val srcFile = resolvePath(sourceHtmlRaw, workingDir)
        if (!srcFile.exists() || !srcFile.isFile) {
            return@withContext FileOperationResult(false, "HTML file not found: ${srcFile.absolutePath}")
        }
        val outNorm = if (outputPdfRaw.trim().lowercase().endsWith(".pdf")) outputPdfRaw.trim() else "${outputPdfRaw.trim()}.pdf"
        val outFile = resolvePath(outNorm, workingDir)
        val html = runCatching { srcFile.readText(Charsets.UTF_8) }.getOrElse { "" }
        val res = VenomDocumentBuilder.convertHtmlToPdf(outFile, html, srcFile.nameWithoutExtension)
        FileOperationResult(
            success = res.success,
            message = res.message,
            affectedPath = outFile.absolutePath,
            fileName = outFile.name,
            sizeBytes = res.sizeBytes,
            contentPreview = if (res.success) "Converted HTML to PDF (${res.pageCount} pages): ${outFile.absolutePath}" else res.message
        )
    }

    private fun trashRoot(): File = File(appContext.filesDir, TRASH_DIR_NAME).apply { mkdirs() }

    private fun readTrashIndex(): MutableList<TrashEntry> {
        val idxFile = File(trashRoot(), TRASH_INDEX_FILE)
        if (!idxFile.exists()) return mutableListOf()
        return runCatching {
            json.decodeFromString<List<TrashEntry>>(idxFile.readText()).toMutableList()
        }.getOrDefault(mutableListOf())
    }

    private fun writeTrashIndex(entries: List<TrashEntry>) {
        runCatching {
            File(trashRoot(), TRASH_INDEX_FILE).writeText(json.encodeToString(entries))
        }
    }

    private fun moveToTrash(target: File, sizeBytes: Long): TrashEntry? {
        return runCatching {
            val id = UUID.randomUUID().toString()
            val dest = File(trashRoot(), "${System.currentTimeMillis()}_${target.name}")
            if (!target.renameTo(dest)) {
                target.copyRecursively(dest, overwrite = true)
                target.deleteRecursively()
            }
            val entry = TrashEntry(
                id = id,
                originalPath = target.absolutePath,
                trashPath = dest.absolutePath,
                fileName = target.name,
                sizeBytes = sizeBytes,
                deletedAtMs = System.currentTimeMillis()
            )
            val list = readTrashIndex()
            list.add(entry)
            writeTrashIndex(list.takeLast(50))
            entry
        }.getOrNull()
    }

    suspend fun listTrash(): List<TrashEntry> = withContext(Dispatchers.IO) {
        readTrashIndex().filter { File(it.trashPath).exists() }.sortedByDescending { it.deletedAtMs }
    }

    suspend fun restoreTrashEntry(entryId: String? = null): FileOperationResult = withContext(Dispatchers.IO) {
        val list = readTrashIndex()
        val entry = if (entryId.isNullOrBlank()) list.lastOrNull() else list.firstOrNull { it.id == entryId }
        if (entry == null) {
            return@withContext FileOperationResult(false, "Safe Trash mein koi deleted file nahi mili.")
        }
        val trashFile = File(entry.trashPath)
        if (!trashFile.exists()) {
            list.removeAll { it.id == entry.id }
            writeTrashIndex(list)
            return@withContext FileOperationResult(false, "Trash item already removed: ${entry.fileName}")
        }
        val orig = File(entry.originalPath)
        runCatching {
            orig.parentFile?.mkdirs()
            if (!trashFile.renameTo(orig)) {
                trashFile.copyRecursively(orig, overwrite = true)
                trashFile.deleteRecursively()
            }
            list.removeAll { it.id == entry.id }
            writeTrashIndex(list)
            FileOperationResult(
                success = true,
                message = "Restored '${entry.fileName}' (${TerminalFormatters.formatBytes(entry.sizeBytes)}) back to ${orig.absolutePath}",
                affectedPath = orig.absolutePath,
                fileName = entry.fileName,
                sizeBytes = entry.sizeBytes
            )
        }.getOrElse { err ->
            FileOperationResult(false, "Restore failed: ${err.message}")
        }
    }

    suspend fun emptyTrash(): Int = withContext(Dispatchers.IO) {
        val list = readTrashIndex()
        var count = 0
        list.forEach { entry ->
            if (File(entry.trashPath).deleteRecursively()) count++
        }
        writeTrashIndex(emptyList())
        count
    }

    private fun computeSizeAndCount(file: File): Pair<Long, Int> {
        if (!file.isDirectory) return file.length() to 1
        var size = 0L
        var count = 0
        file.walkTopDown().forEach {
            if (it.isFile) size += it.length()
            count++
        }
        return size to count
    }
}
