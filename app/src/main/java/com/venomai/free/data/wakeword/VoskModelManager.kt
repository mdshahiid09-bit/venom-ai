package com.venomai.free.data.wakeword

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

data class VoskModelValidationResult(
    val health: VoskModelHealth,
    val modelDir: File? = null,
    val source: String = "",
    val sizeMb: Double = 0.0,
    val message: String = ""
)

/**
 * Manages validation, safe internal storage extraction, and recovery for the official
 * offline Vosk model ("vosk-model-small-en-in-0.4").
 *
 * NEVER generates fake or empty model files. Strictly validates required Vosk acoustic
 * model ("am/final.mdl"), config ("conf/model.conf"), and graph/ivector files.
 */
object VoskModelManager {

    const val MODEL_DIR_NAME = "vosk-model-small-en-in-0.4"
    const val MODEL_ZIP_ASSET_NAME = "vosk-model-small-en-in-0.4.zip"
    private const val INTERNAL_PARENT_DIR = "vosk-models"
    private const val READY_MARKER = ".venom_vosk_ready"
    private const val MIN_FINAL_MDL_BYTES = 100_000L // Real Vosk final.mdl is multi-MB; reject empty/stub files

    fun getInternalModelDir(context: Context): File =
        File(File(context.filesDir, INTERNAL_PARENT_DIR), MODEL_DIR_NAME)

    /**
     * Strictly validates a local directory as a real Vosk model folder (also resolves
     * single-level nested extraction like vosk-model-small-en-in-0.4/vosk-model-small-en-in-0.4).
     */
    fun validateModelDir(dir: File, sourceLabel: String = "Internal Storage"): VoskModelValidationResult {
        if (!dir.exists() || !dir.isDirectory) {
            return VoskModelValidationResult(
                health = VoskModelHealth.MISSING,
                message = "Vosk model folder '$MODEL_DIR_NAME' not found."
            )
        }

        val resolved = resolveNestedModelRoot(dir)
        val finalMdl = File(resolved, "am/final.mdl")
        val modelConf = File(resolved, "conf/model.conf")
        val graphDir = File(resolved, "graph")
        val ivectorDir = File(resolved, "ivector")

        if (!finalMdl.exists() || !finalMdl.isFile) {
            return VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "Missing required 'am/final.mdl' inside ${resolved.name}."
            )
        }
        if (finalMdl.length() < MIN_FINAL_MDL_BYTES) {
            return VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "Corrupt or empty 'am/final.mdl' (${finalMdl.length()} bytes). Re-extract official $MODEL_DIR_NAME."
            )
        }
        if (!modelConf.exists() || !modelConf.isFile || modelConf.length() < 10L) {
            return VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "Missing or empty 'conf/model.conf' inside ${resolved.name}."
            )
        }
        val hasGraph = graphDir.exists() && graphDir.isDirectory && (graphDir.listFiles()?.isNotEmpty() == true)
        val hasIvector = ivectorDir.exists() && ivectorDir.isDirectory && (ivectorDir.listFiles()?.isNotEmpty() == true)
        if (!hasGraph && !hasIvector) {
            return VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "Missing required 'graph/' or 'ivector/' files inside ${resolved.name}."
            )
        }

        val totalBytes = calculateDirectorySize(resolved)
        val sizeMb = totalBytes / (1024.0 * 1024.0)
        return VoskModelValidationResult(
            health = VoskModelHealth.READY,
            modelDir = resolved,
            source = sourceLabel,
            sizeMb = sizeMb,
            message = "Vosk model ready (${String.format(java.util.Locale.US, "%.1f", sizeMb)} MB • $sourceLabel)"
        )
    }

    /**
     * Checks existing internal model first; if missing, safely copies from:
     * 1) APK assets (`app/src/main/assets/vosk-model-small-en-in-0.4`)
     * 2) Phone Downloads (`/storage/emulated/0/Download/vosk-model-small-en-in-0.4`)
     */
    suspend fun ensureModelReady(context: Context): VoskModelValidationResult = withContext(Dispatchers.IO) {
        val internalDir = getInternalModelDir(context)
        val readyFile = File(internalDir, READY_MARKER)
        if (readyFile.exists()) {
            val existing = validateModelDir(internalDir, "App Internal Storage")
            if (existing.health == VoskModelHealth.READY) return@withContext existing
        }

        // 1A. Primary: Extract built-in APK asset ZIP (app/src/main/assets/vosk-model-small-en-in-0.4.zip)
        if (hasBundledZipAsset(context)) {
            val zipRes = extractBundledZipAssetToInternal(context, internalDir)
            return@withContext zipRes
        }

        // 1B. Secondary: Copy from bundled APK asset folder (app/src/main/assets/vosk-model-small-en-in-0.4)
        if (hasBundledAssetModel(context)) {
            val assetRes = copyFromAssetsToInternal(context, internalDir)
            return@withContext assetRes
        }

        // 2. Try copying from Phone Downloads folder (/storage/emulated/0/Download/vosk-model-small-en-in-0.4)
        val downloadCandidates = buildDownloadCandidates()
        for (candidate in downloadCandidates) {
            if (candidate.exists() && candidate.isDirectory && candidate.canRead()) {
                val preCheck = validateModelDir(candidate, "Downloads")
                if (preCheck.health == VoskModelHealth.READY && preCheck.modelDir != null) {
                    val copied = copyDirectoryAtomically(preCheck.modelDir, internalDir, "Downloads → Internal")
                    if (copied.health == VoskModelHealth.READY) return@withContext copied
                }
            }
        }

        // 3. Check if internal dir exists without marker (e.g. partial copy)
        if (internalDir.exists()) {
            val check = validateModelDir(internalDir, "App Internal Storage")
            if (check.health == VoskModelHealth.READY) {
                runCatching { readyFile.writeText("ok") }
                return@withContext check
            }
            return@withContext check
        }

        VoskModelValidationResult(
            health = VoskModelHealth.MISSING,
            message = "Built-in offline wake word engine not initialized yet. Tap 'Repair Engine' to initialize."
        )
    }

    /**
     * Imports extracted model folder via Android Storage Access Framework (OpenDocumentTree).
     */
    suspend fun importModelFromTreeUri(context: Context, treeUri: Uri): VoskModelValidationResult = withContext(Dispatchers.IO) {
        val internalDir = getInternalModelDir(context)
        val stagingDir = File(internalDir.parentFile, "${MODEL_DIR_NAME}_staging")
        runCatching {
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            copyDocumentTreeRecursively(context, treeUri, rootDocId, stagingDir)

            val check = validateModelDir(stagingDir, "Imported Folder")
            if (check.health != VoskModelHealth.READY || check.modelDir == null) {
                stagingDir.deleteRecursively()
                return@withContext check
            }

            promoteStagingToInternal(check.modelDir, internalDir, stagingDir, "Imported Folder")
        }.getOrElse { err ->
            stagingDir.deleteRecursively()
            VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "Folder import failed: ${err.localizedMessage ?: "unreadable folder"}"
            )
        }
    }

    /**
     * Imports official vosk-model-small-en-in-0.4.zip via Android Storage Access Framework (OpenDocument).
     */
    suspend fun importModelFromZipUri(context: Context, zipUri: Uri): VoskModelValidationResult = withContext(Dispatchers.IO) {
        val internalDir = getInternalModelDir(context)
        val stagingDir = File(internalDir.parentFile, "${MODEL_DIR_NAME}_zip_staging")
        runCatching {
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            val input = context.contentResolver.openInputStream(zipUri)
                ?: return@withContext VoskModelValidationResult(
                    health = VoskModelHealth.CORRUPT,
                    message = "Could not open selected ZIP file."
                )

            val canonicalStaging = stagingDir.canonicalPath
            input.use { raw ->
                ZipInputStream(raw.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(stagingDir, entry.name)
                        if (!outFile.canonicalPath.startsWith(canonicalStaging + File.separator)) {
                            throw SecurityException("Blocked unsafe ZIP entry path: ${entry.name}")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            val check = validateModelDir(stagingDir, "Imported ZIP")
            if (check.health != VoskModelHealth.READY || check.modelDir == null) {
                stagingDir.deleteRecursively()
                return@withContext check
            }
            promoteStagingToInternal(check.modelDir, internalDir, stagingDir, "Imported ZIP")
        }.getOrElse { err ->
            stagingDir.deleteRecursively()
            VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "ZIP extraction failed: ${err.localizedMessage ?: "invalid archive"}"
            )
        }
    }

    private fun resolveNestedModelRoot(dir: File): File {
        if (File(dir, "am/final.mdl").exists()) return dir
        val directChild = File(dir, MODEL_DIR_NAME)
        if (directChild.exists() && directChild.isDirectory) {
            if (File(directChild, "am/final.mdl").exists()) return directChild
            val doubleChild = File(directChild, MODEL_DIR_NAME)
            if (doubleChild.exists() && File(doubleChild, "am/final.mdl").exists()) return doubleChild
        }
        val singleSub = dir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        if (singleSub.size == 1 && File(singleSub.first(), "am/final.mdl").exists()) {
            return singleSub.first()
        }
        return dir
    }

    private fun hasBundledZipAsset(context: Context): Boolean = runCatching {
        context.assets.open(MODEL_ZIP_ASSET_NAME).use { true }
    }.getOrDefault(false)

    private fun extractBundledZipAssetToInternal(context: Context, internalDir: File): VoskModelValidationResult {
        val stagingDir = File(internalDir.parentFile, "${MODEL_DIR_NAME}_asset_zip_staging")
        return runCatching {
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()
            val canonicalStaging = stagingDir.canonicalPath
            context.assets.open(MODEL_ZIP_ASSET_NAME).use { raw ->
                ZipInputStream(raw.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(stagingDir, entry.name)
                        if (!outFile.canonicalPath.startsWith(canonicalStaging + File.separator)) {
                            throw SecurityException("Blocked unsafe ZIP entry path: ${entry.name}")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            val check = validateModelDir(stagingDir, "Built-In Engine")
            if (check.health != VoskModelHealth.READY || check.modelDir == null) {
                stagingDir.deleteRecursively()
                return check
            }
            promoteStagingToInternal(check.modelDir, internalDir, stagingDir, "Built-In Engine")
        }.getOrElse { err ->
            stagingDir.deleteRecursively()
            VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "Built-in engine extraction failed: ${err.localizedMessage ?: "storage error"}"
            )
        }
    }

    private fun hasBundledAssetModel(context: Context): Boolean = runCatching {
        val list = context.assets.list(MODEL_DIR_NAME)
        !list.isNullOrEmpty()
    }.getOrDefault(false)

    private fun copyFromAssetsToInternal(context: Context, internalDir: File): VoskModelValidationResult {
        val stagingDir = File(internalDir.parentFile, "${MODEL_DIR_NAME}_asset_staging")
        return runCatching {
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()
            copyAssetPathRecursively(context, MODEL_DIR_NAME, stagingDir)
            val check = validateModelDir(stagingDir, "Bundled Assets")
            if (check.health != VoskModelHealth.READY || check.modelDir == null) {
                stagingDir.deleteRecursively()
                return check
            }
            promoteStagingToInternal(check.modelDir, internalDir, stagingDir, "Bundled Assets")
        }.getOrElse { err ->
            stagingDir.deleteRecursively()
            VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "Asset copy failed: ${err.localizedMessage ?: "IO error"}"
            )
        }
    }

    private fun copyAssetPathRecursively(context: Context, assetPath: String, destDir: File) {
        val children = context.assets.list(assetPath) ?: emptyArray()
        if (children.isEmpty()) {
            runCatching {
                context.assets.open(assetPath).use { input ->
                    destDir.parentFile?.mkdirs()
                    FileOutputStream(destDir).use { output -> input.copyTo(output) }
                }
            }
        } else {
            destDir.mkdirs()
            for (child in children) {
                copyAssetPathRecursively(context, "$assetPath/$child", File(destDir, child))
            }
        }
    }

    private fun copyDirectoryAtomically(src: File, internalDir: File, sourceLabel: String): VoskModelValidationResult {
        val stagingDir = File(internalDir.parentFile, "${MODEL_DIR_NAME}_dl_staging")
        return runCatching {
            stagingDir.deleteRecursively()
            src.copyRecursively(stagingDir, overwrite = true)
            val check = validateModelDir(stagingDir, sourceLabel)
            if (check.health != VoskModelHealth.READY || check.modelDir == null) {
                stagingDir.deleteRecursively()
                return check
            }
            promoteStagingToInternal(check.modelDir, internalDir, stagingDir, sourceLabel)
        }.getOrElse { err ->
            stagingDir.deleteRecursively()
            VoskModelValidationResult(
                health = VoskModelHealth.CORRUPT,
                message = "Copy from Downloads failed: ${err.localizedMessage ?: "permission denied"}"
            )
        }
    }

    private fun promoteStagingToInternal(
        validatedRoot: File,
        internalDir: File,
        stagingRoot: File,
        sourceLabel: String
    ): VoskModelValidationResult {
        internalDir.deleteRecursively()
        internalDir.parentFile?.mkdirs()
        if (validatedRoot.canonicalPath == stagingRoot.canonicalPath) {
            if (!stagingRoot.renameTo(internalDir)) {
                stagingRoot.copyRecursively(internalDir, overwrite = true)
                stagingRoot.deleteRecursively()
            }
        } else {
            validatedRoot.copyRecursively(internalDir, overwrite = true)
            stagingRoot.deleteRecursively()
        }
        File(internalDir, READY_MARKER).writeText("ok")
        return validateModelDir(internalDir, sourceLabel)
    }

    private fun copyDocumentTreeRecursively(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        destDir: File
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2) ?: ""
                val target = File(destDir, name)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    target.mkdirs()
                    copyDocumentTreeRecursively(context, treeUri, docId, target)
                } else {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    target.parentFile?.mkdirs()
                    context.contentResolver.openInputStream(docUri)?.use { input ->
                        FileOutputStream(target).use { output -> input.copyTo(output) }
                    }
                }
            }
        }
    }

    private fun buildDownloadCandidates(): List<File> {
        val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return listOf(
            File(dl, MODEL_DIR_NAME),
            File(dl, "$MODEL_DIR_NAME/$MODEL_DIR_NAME"),
            File("/storage/emulated/0/Download/$MODEL_DIR_NAME")
        ).distinctBy { it.absolutePath }
    }

    private fun calculateDirectorySize(dir: File): Long {
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}
