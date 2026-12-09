package com.venomai.free.buildstudio.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.venomai.free.buildstudio.providers.BuildProviderType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class BuildStudioProjectRepository(
    private val rootDir: File
) {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val indexFile = File(rootDir, "projects_index.json")
    private val projectsDir = File(rootDir, "projects")

    init {
        if (!rootDir.exists()) rootDir.mkdirs()
        if (!projectsDir.exists()) projectsDir.mkdirs()
    }

    fun listProjects(): List<BuildStudioProject> = synchronized(lock) {
        readIndexLocked().projects.sortedByDescending { it.updatedAtMs }
    }

    fun getProject(projectId: String): BuildStudioProject? = synchronized(lock) {
        readIndexLocked().projects.firstOrNull { it.id == projectId }
    }

    fun getProjectFiles(projectId: String): Map<String, String> = synchronized(lock) {
        val dir = projectDir(projectId)
        if (!dir.exists()) return emptyMap()
        val files = mutableMapOf<String, String>()
        dir.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".zip", ignoreCase = true) }
            .forEach { file ->
                val rel = file.relativeTo(dir).path.replace('\\', '/')
                files[rel] = file.readText(Charsets.UTF_8)
            }
        files
    }

    fun getPrimaryHtml(projectId: String): String? = synchronized(lock) {
        val htmlFile = File(projectDir(projectId), "index.html")
        if (htmlFile.exists()) {
            htmlFile.readText(Charsets.UTF_8)
        } else {
            getProject(projectId)?.currentVersion()?.filesSnapshot?.get("index.html")
        }
    }

    fun getProjectZipFile(projectId: String): File? = synchronized(lock) {
        val project = getProject(projectId) ?: return null
        if (project.zipArtifactFileName.isBlank()) return null
        val file = File(File(projectDir(projectId), "exports"), project.zipArtifactFileName)
        if (file.exists()) file else null
    }

    /**
     * Saves a new project or updates an existing project.
     * Refuses to overwrite an existing project with the same name unless [allowOverwrite] == true.
     */
    fun saveProject(
        existingProjectId: String? = null,
        name: String,
        type: BuildProjectType,
        files: Map<String, String>,
        folder: String = "General",
        tags: List<String> = emptyList(),
        packageName: String = "",
        preferredProvider: BuildProviderType? = null,
        verificationStatus: BuildVerificationStatus = BuildVerificationStatus.UNVERIFIED,
        versionLabel: String = "Initial build",
        promptSummary: String = "",
        providerUsed: String = "",
        modelUsed: String = "",
        allowOverwrite: Boolean = false,
        binaryArtifacts: Map<String, ByteArray> = emptyMap(),
        zipArtifactFileName: String = "",
        zipArtifactSizeBytes: Long = 0L,
        zipArtifactSha256: String = ""
    ): ProjectSaveResult = synchronized(lock) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            return ProjectSaveResult.Error("Project name cannot be empty.")
        }
        if (files.isEmpty()) {
            return ProjectSaveResult.Error("Project must contain at least one generated file.")
        }

        val index = readIndexLocked()
        val now = System.currentTimeMillis()
        val existingById = existingProjectId?.let { id -> index.projects.firstOrNull { it.id == id } }
        val conflictByName = index.projects.firstOrNull {
            it.name.equals(cleanName, ignoreCase = true) && it.id != existingById?.id
        }
        if (conflictByName != null && !allowOverwrite) {
            return ProjectSaveResult.NameConflict(
                existingProject = conflictByName,
                message = "A project named '${conflictByName.name}' already exists. Confirm overwrite or rename."
            )
        }

        val targetExisting = existingById ?: if (allowOverwrite) conflictByName else null
        val projectId = targetExisting?.id ?: UUID.randomUUID().toString()
        val pDir = projectDir(projectId)
        writeProjectFilesToDisk(pDir, files, binaryArtifacts)
        val totalBytes = calculateDirectoryBytes(pDir)

        val nextVersionNum = (targetExisting?.versions?.maxOfOrNull { it.versionNumber } ?: 0) + 1
        val newVersion = BuildProjectVersion(
            versionId = UUID.randomUUID().toString(),
            versionNumber = nextVersionNum,
            label = versionLabel.trim().ifBlank { "Version $nextVersionNum" },
            promptSummary = promptSummary.trim().take(240),
            providerUsed = providerUsed,
            modelUsed = modelUsed,
            filesSnapshot = files,
            timestampMs = now,
            isAutoBackup = false
        )
        val baseVersions = targetExisting?.versions.orEmpty()
        val updatedVersions = (baseVersions + newVersion).takeLast(MAX_VERSIONS_PER_PROJECT)

        val updatedProject = if (targetExisting != null) {
            targetExisting.copy(
                name = cleanName,
                type = type,
                folder = folder.trim().ifBlank { "General" },
                tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                packageName = packageName.trim().ifBlank { targetExisting.packageName },
                preferredProvider = preferredProvider ?: targetExisting.preferredProvider,
                verificationStatus = verificationStatus,
                versions = updatedVersions,
                currentVersionNumber = nextVersionNum,
                undoCursorIndex = updatedVersions.lastIndex,
                zipArtifactFileName = zipArtifactFileName.ifBlank { targetExisting.zipArtifactFileName },
                zipArtifactSizeBytes = if (zipArtifactSizeBytes > 0L) zipArtifactSizeBytes else targetExisting.zipArtifactSizeBytes,
                zipArtifactSha256 = zipArtifactSha256.ifBlank { targetExisting.zipArtifactSha256 },
                sizeBytes = totalBytes,
                updatedAtMs = now
            )
        } else {
            BuildStudioProject(
                id = projectId,
                name = cleanName,
                type = type,
                folder = folder.trim().ifBlank { "General" },
                tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                packageName = packageName.trim(),
                preferredProvider = preferredProvider,
                verificationStatus = verificationStatus,
                versions = updatedVersions,
                currentVersionNumber = nextVersionNum,
                undoCursorIndex = updatedVersions.lastIndex,
                zipArtifactFileName = zipArtifactFileName,
                zipArtifactSizeBytes = zipArtifactSizeBytes,
                zipArtifactSha256 = zipArtifactSha256,
                sizeBytes = totalBytes,
                createdAtMs = now,
                updatedAtMs = now
            )
        }

        val nextList = (index.projects.filterNot { it.id == projectId } + updatedProject)
            .sortedByDescending { it.updatedAtMs }
        writeIndexLocked(BuildStudioProjectsIndex(projects = nextList))
        ProjectSaveResult.Success(updatedProject)
    }

    /**
     * Records an automatic pre-edit backup version before applying an AI patch (Part 5).
     */
    fun createAutoBackupBeforeEdit(projectId: String, label: String = "Auto-backup before AI edit"): BuildProjectVersion? =
        synchronized(lock) {
            val index = readIndexLocked()
            val project = index.projects.firstOrNull { it.id == projectId } ?: return null
            val currentFiles = getProjectFiles(projectId).ifEmpty {
                project.currentVersion()?.filesSnapshot ?: emptyMap()
            }
            if (currentFiles.isEmpty()) return null
            val now = System.currentTimeMillis()
            val nextNum = (project.versions.maxOfOrNull { it.versionNumber } ?: 0) + 1
            val backup = BuildProjectVersion(
                versionId = UUID.randomUUID().toString(),
                versionNumber = nextNum,
                label = label,
                filesSnapshot = currentFiles,
                timestampMs = now,
                isAutoBackup = true
            )
            val nextVersions = (project.versions + backup).takeLast(MAX_VERSIONS_PER_PROJECT)
            val updated = project.copy(
                versions = nextVersions,
                currentVersionNumber = nextNum,
                undoCursorIndex = nextVersions.lastIndex,
                updatedAtMs = now
            )
            saveProjectRecordLocked(index, updated)
            backup
        }

    /**
     * Applies a new edited version and truncates any redo tail beyond cursor cleanly.
     */
    fun commitEditedVersion(
        projectId: String,
        newFiles: Map<String, String>,
        label: String,
        promptSummary: String,
        providerUsed: String,
        modelUsed: String
    ): BuildStudioProject? = synchronized(lock) {
        val index = readIndexLocked()
        val project = index.projects.firstOrNull { it.id == projectId } ?: return null
        val now = System.currentTimeMillis()
        val pDir = projectDir(projectId)
        writeProjectFilesToDisk(pDir, newFiles, emptyMap())
        val totalBytes = calculateDirectoryBytes(pDir)

        val cursor = project.resolvedCursorIndex()
        val activeHistory = if (cursor in project.versions.indices) {
            project.versions.take(cursor + 1)
        } else {
            project.versions
        }
        val nextNum = (project.versions.maxOfOrNull { it.versionNumber } ?: 0) + 1
        val newVersion = BuildProjectVersion(
            versionId = UUID.randomUUID().toString(),
            versionNumber = nextNum,
            label = label,
            promptSummary = promptSummary.take(240),
            providerUsed = providerUsed,
            modelUsed = modelUsed,
            filesSnapshot = newFiles,
            timestampMs = now,
            isAutoBackup = false
        )
        val nextVersions = (activeHistory + newVersion).takeLast(MAX_VERSIONS_PER_PROJECT)
        val updated = project.copy(
            versions = nextVersions,
            currentVersionNumber = nextNum,
            undoCursorIndex = nextVersions.lastIndex,
            sizeBytes = totalBytes,
            updatedAtMs = now
        )
        saveProjectRecordLocked(index, updated)
        updated
    }

    fun undoVersion(projectId: String): BuildStudioProject? = synchronized(lock) {
        val index = readIndexLocked()
        val project = index.projects.firstOrNull { it.id == projectId } ?: return null
        val cursor = project.resolvedCursorIndex()
        if (cursor <= 0) return null
        val targetVersion = project.versions[cursor - 1]
        applyVersionSnapshotLocked(index, project, targetVersion, cursor - 1)
    }

    fun redoVersion(projectId: String): BuildStudioProject? = synchronized(lock) {
        val index = readIndexLocked()
        val project = index.projects.firstOrNull { it.id == projectId } ?: return null
        val cursor = project.resolvedCursorIndex()
        if (cursor < 0 || cursor >= project.versions.lastIndex) return null
        val targetVersion = project.versions[cursor + 1]
        applyVersionSnapshotLocked(index, project, targetVersion, cursor + 1)
    }

    fun restoreVersion(projectId: String, versionNumber: Int): BuildStudioProject? = synchronized(lock) {
        val index = readIndexLocked()
        val project = index.projects.firstOrNull { it.id == projectId } ?: return null
        val targetIdx = project.versions.indexOfFirst { it.versionNumber == versionNumber }
        if (targetIdx < 0) return null
        val targetVersion = project.versions[targetIdx]
        applyVersionSnapshotLocked(index, project, targetVersion, targetIdx)
    }

    fun renameProject(projectId: String, newName: String, allowOverwrite: Boolean = false): ProjectSaveResult =
        synchronized(lock) {
            val clean = newName.trim()
            if (clean.isEmpty()) return ProjectSaveResult.Error("Project name cannot be empty.")
            val index = readIndexLocked()
            val target = index.projects.firstOrNull { it.id == projectId }
                ?: return ProjectSaveResult.Error("Project not found.")
            val conflict = index.projects.firstOrNull {
                it.id != projectId && it.name.equals(clean, ignoreCase = true)
            }
            if (conflict != null && !allowOverwrite) {
                return ProjectSaveResult.NameConflict(conflict, "Project '${conflict.name}' already exists.")
            }
            val updated = target.copy(name = clean, updatedAtMs = System.currentTimeMillis())
            val nextList = index.projects
                .filterNot { it.id == projectId || (allowOverwrite && conflict?.id == it.id) } + updated
            if (allowOverwrite && conflict != null) {
                projectDir(conflict.id).deleteRecursively()
            }
            writeIndexLocked(BuildStudioProjectsIndex(projects = nextList.sortedByDescending { it.updatedAtMs }))
            ProjectSaveResult.Success(updated)
        }

    fun duplicateProject(projectId: String): BuildStudioProject? = synchronized(lock) {
        val index = readIndexLocked()
        val src = index.projects.firstOrNull { it.id == projectId } ?: return null
        val files = getProjectFiles(projectId).ifEmpty {
            src.currentVersion()?.filesSnapshot ?: emptyMap()
        }
        val baseName = "${src.name} Copy"
        var candidate = baseName
        var counter = 2
        while (index.projects.any { it.name.equals(candidate, ignoreCase = true) }) {
            candidate = "$baseName $counter"
            counter++
        }
        val now = System.currentTimeMillis()
        val newId = UUID.randomUUID().toString()
        val newDir = projectDir(newId)
        val zipBytes = getProjectZipFile(projectId)?.readBytes()
        val binaries = if (zipBytes != null && src.zipArtifactFileName.isNotBlank()) {
            mapOf("exports/${src.zipArtifactFileName}" to zipBytes)
        } else {
            emptyMap()
        }
        writeProjectFilesToDisk(newDir, files, binaries)
        val copyProj = src.copy(
            id = newId,
            name = candidate,
            isFavorite = false,
            createdAtMs = now,
            updatedAtMs = now,
            sizeBytes = calculateDirectoryBytes(newDir)
        )
        writeIndexLocked(BuildStudioProjectsIndex(projects = (index.projects + copyProj).sortedByDescending { it.updatedAtMs }))
        copyProj
    }

    fun deleteProject(projectId: String): Boolean = synchronized(lock) {
        val index = readIndexLocked()
        val remaining = index.projects.filterNot { it.id == projectId }
        if (remaining.size == index.projects.size) return false
        projectDir(projectId).deleteRecursively()
        writeIndexLocked(BuildStudioProjectsIndex(projects = remaining))
        true
    }

    fun toggleFavorite(projectId: String): BuildStudioProject? = synchronized(lock) {
        val index = readIndexLocked()
        val target = index.projects.firstOrNull { it.id == projectId } ?: return null
        val updated = target.copy(isFavorite = !target.isFavorite, updatedAtMs = System.currentTimeMillis())
        saveProjectRecordLocked(index, updated)
        updated
    }

    fun updateFolderAndTags(projectId: String, folder: String, tags: List<String>): BuildStudioProject? =
        synchronized(lock) {
            val index = readIndexLocked()
            val target = index.projects.firstOrNull { it.id == projectId } ?: return null
            val updated = target.copy(
                folder = folder.trim().ifBlank { "General" },
                tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                updatedAtMs = System.currentTimeMillis()
            )
            saveProjectRecordLocked(index, updated)
            updated
        }

    fun updateHostingMetadata(projectId: String, hosting: BuildHostingMetadata): BuildStudioProject? =
        synchronized(lock) {
            val index = readIndexLocked()
            val target = index.projects.firstOrNull { it.id == projectId } ?: return null
            val updated = target.copy(
                hosting = hosting,
                updatedAtMs = System.currentTimeMillis()
            )
            saveProjectRecordLocked(index, updated)
            updated
        }

    fun updateProjectIntelligence(
        projectId: String,
        intelligence: BuildProjectIntelligence
    ): BuildStudioProject? = synchronized(lock) {
        val index = readIndexLocked()
        val target = index.projects.firstOrNull { it.id == projectId } ?: return null
        val updated = target.copy(
            intelligence = intelligence,
            updatedAtMs = System.currentTimeMillis()
        )
        saveProjectRecordLocked(index, updated)
        updated
    }

    fun clearProjectIntelligence(projectId: String): BuildStudioProject? =
        updateProjectIntelligence(projectId, BuildProjectIntelligence())

    fun snapshotAllProjectsForRollback(): List<Pair<BuildStudioProject, Map<String, String>>> = synchronized(lock) {
        readIndexLocked().projects.map { p -> p to getProjectFiles(p.id) }
    }

    fun restoreProjectsBundle(
        bundles: List<Pair<BuildStudioProject, Map<String, String>>>,
        replaceMatchingType: BuildProjectType? = null
    ) = synchronized(lock) {
        val currentIndex = readIndexLocked()
        val kept = if (replaceMatchingType != null) {
            currentIndex.projects.filterNot { it.type == replaceMatchingType }
        } else {
            currentIndex.projects
        }
        if (replaceMatchingType != null) {
            currentIndex.projects.filter { it.type == replaceMatchingType }.forEach {
                projectDir(it.id).deleteRecursively()
            }
        }
        val restoredProjects = bundles.map { (proj, files) ->
            val pDir = projectDir(proj.id)
            writeProjectFilesToDisk(pDir, files, emptyMap())
            proj.copy(sizeBytes = calculateDirectoryBytes(pDir))
        }
        val merged = (kept.filterNot { k -> restoredProjects.any { it.id == k.id } } + restoredProjects)
            .sortedByDescending { it.updatedAtMs }
        writeIndexLocked(BuildStudioProjectsIndex(projects = merged))
    }

    fun calculateStorageUsage(): BuildStudioStorageUsage = synchronized(lock) {
        val projects = readIndexLocked().projects
        val used = calculateDirectoryBytes(projectsDir)
        val available = try {
            val stat = StatFs(rootDir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }
        BuildStudioStorageUsage(
            projectCount = projects.size,
            websiteCount = projects.count { it.type == BuildProjectType.WEBSITE },
            androidCount = projects.count { it.type == BuildProjectType.ANDROID_APP },
            totalBytesUsed = used,
            availableBytesOnDevice = available
        )
    }

    fun exportToSafUri(context: Context, uri: Uri, bytes: ByteArray): ExportFileResult {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: return ExportFileResult(false, "Selected Folder", "Could not open output stream for selected destination.")
            ExportFileResult(
                success = true,
                locationLabel = "Selected Folder (SAF)",
                message = "Saved ${BuildStudioStorageUsage.formatBytes(bytes.size.toLong())} to selected folder.",
                bytesWritten = bytes.size.toLong()
            )
        } catch (e: Exception) {
            ExportFileResult(false, "Selected Folder", "Export failed: ${e.localizedMessage ?: "I/O error"}")
        }
    }

    fun exportToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): ExportFileResult {
        val cleanName = fileName.trim().ifBlank { "venom_export.dat" }
        val permState = BuildStudioStoragePermissions.inspect(context)

        // Direct path when All Files Access (API 30+) or Legacy Write (API <= 28) is granted
        if (permState.hasDirectExternalAccess && Build.VERSION.SDK_INT != Build.VERSION_CODES.Q) {
            try {
                @Suppress("DEPRECATION")
                val dlRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val targetDir = File(dlRoot, "VenomBuildStudio")
                if (!targetDir.exists()) targetDir.mkdirs()
                val outFile = File(targetDir, cleanName)
                outFile.writeBytes(bytes)
                if (outFile.length() == bytes.size.toLong()) {
                    return ExportFileResult(
                        success = true,
                        locationLabel = "Downloads/VenomBuildStudio/$cleanName",
                        message = "Saved to Downloads/VenomBuildStudio/$cleanName (${BuildStudioStorageUsage.formatBytes(bytes.size.toLong())}).",
                        bytesWritten = bytes.size.toLong()
                    )
                }
            } catch (_: Exception) {
                // Fall back cleanly to MediaStore Downloads on Android 10+
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return try {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/VenomBuildStudio")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return ExportFileResult(false, "Downloads", "Unable to create file in Downloads.")
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: return ExportFileResult(false, "Downloads", "Unable to write to Downloads.")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                ExportFileResult(
                    success = true,
                    locationLabel = "Downloads/VenomBuildStudio/$cleanName",
                    message = "Saved to Downloads/VenomBuildStudio/$cleanName (${BuildStudioStorageUsage.formatBytes(bytes.size.toLong())}).",
                    bytesWritten = bytes.size.toLong()
                )
            } catch (e: Exception) {
                ExportFileResult(false, "Downloads", "Downloads export failed: ${e.localizedMessage ?: "Permission denied"}")
            }
        }

        // Fallback for Android 9 and below without permission -> internal storage backup
        return try {
            val exportDir = File(rootDir, "exports_fallback").apply { if (!exists()) mkdirs() }
            val outFile = File(exportDir, cleanName)
            outFile.writeBytes(bytes)
            ExportFileResult(
                success = true,
                locationLabel = "Internal App Storage",
                message = "Storage permission denied — saved safely to internal storage (${outFile.name}). Use SAF or Share to export.",
                bytesWritten = bytes.size.toLong()
            )
        } catch (e: Exception) {
            ExportFileResult(false, "Internal Storage", "Export failed: ${e.localizedMessage ?: "Error"}")
        }
    }

    fun prepareExportShareUri(context: Context, fileName: String, bytes: ByteArray): Uri {
        val exportDir = File(context.cacheDir, "buildstudio_exports").apply { if (!exists()) mkdirs() }
        val file = File(exportDir, fileName)
        file.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun createShareIntent(context: Context, fileName: String, mimeType: String, bytes: ByteArray): Intent {
        val uri = prepareExportShareUri(context, fileName, bytes)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share $fileName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun applyVersionSnapshotLocked(
        index: BuildStudioProjectsIndex,
        project: BuildStudioProject,
        version: BuildProjectVersion,
        cursorIdx: Int
    ): BuildStudioProject {
        val pDir = projectDir(project.id)
        writeProjectFilesToDisk(pDir, version.filesSnapshot, emptyMap())
        val updated = project.copy(
            currentVersionNumber = version.versionNumber,
            undoCursorIndex = cursorIdx,
            sizeBytes = calculateDirectoryBytes(pDir),
            updatedAtMs = System.currentTimeMillis()
        )
        saveProjectRecordLocked(index, updated)
        return updated
    }

    private fun saveProjectRecordLocked(index: BuildStudioProjectsIndex, updated: BuildStudioProject) {
        val nextList = (index.projects.filterNot { it.id == updated.id } + updated)
            .sortedByDescending { it.updatedAtMs }
        writeIndexLocked(BuildStudioProjectsIndex(projects = nextList))
    }

    private fun writeProjectFilesToDisk(
        projectDir: File,
        textFiles: Map<String, String>,
        binaryFiles: Map<String, ByteArray>
    ) {
        if (!projectDir.exists()) projectDir.mkdirs()
        // Keep exports directory if no new binaries replace it, clean stale source files
        projectDir.listFiles()?.forEach { child ->
            if (child.name != "exports") child.deleteRecursively()
        }
        textFiles.forEach { (relPath, content) ->
            val safeRel = relPath.trimStart('/').replace("..", "")
            if (safeRel.isNotEmpty()) {
                val target = File(projectDir, safeRel)
                target.parentFile?.mkdirs()
                target.writeText(content, Charsets.UTF_8)
            }
        }
        binaryFiles.forEach { (relPath, bytes) ->
            val safeRel = relPath.trimStart('/').replace("..", "")
            if (safeRel.isNotEmpty()) {
                val target = File(projectDir, safeRel)
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }
        }
    }

    fun getWorkspaceDirectory(projectId: String): File {
        val dir = projectDir(projectId)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Safely extracts a ZIP archive (blocking path traversal / zip-slip) into a persistent
     * Build Studio project workspace so AI can inspect and incrementally edit its files.
     */
    fun importZipArchiveAsProject(
        projectName: String,
        zipBytes: ByteArray,
        folder: String = "Imported ZIP"
    ): ProjectSaveResult {
        if (zipBytes.isEmpty()) return ProjectSaveResult.Error("ZIP archive is empty.")
        val extractedText = linkedMapOf<String, String>()
        val extractedBinary = linkedMapOf<String, ByteArray>()
        try {
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val safeRel = entry.name.replace('\\', '/').trimStart('/')
                        if (!safeRel.contains("..") && safeRel.isNotEmpty() && !safeRel.startsWith("__MACOSX/")) {
                            val data = zis.readBytes()
                            val ext = safeRel.substringAfterLast('.', "").lowercase()
                            val isText = ext in setOf(
                                "md", "txt", "json", "html", "htm", "css", "js", "ts", "kt", "kts",
                                "java", "xml", "gradle", "properties", "py", "sh", "yaml", "yml", "csv", "svg"
                            ) || safeRel.substringAfterLast('/').lowercase() in setOf("readme", "license", "gitignore")
                            if (isText) {
                                extractedText[safeRel] = String(data, Charsets.UTF_8)
                            } else {
                                extractedBinary[safeRel] = data
                            }
                        }
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            return ProjectSaveResult.Error("Failed to read ZIP archive: ${e.message}")
        }
        if (extractedText.isEmpty() && extractedBinary.isEmpty()) {
            return ProjectSaveResult.Error("ZIP archive contained no supported project files.")
        }
        val detectedType = if (extractedText.keys.any { it.endsWith(".kt") || it.endsWith(".gradle.kts") || it.endsWith("AndroidManifest.xml") }) {
            BuildProjectType.ANDROID_APP
        } else {
            BuildProjectType.WEBSITE
        }
        val safeName = projectName.trim().removeSuffix(".zip").ifBlank { "Imported Project" }
        return saveProject(
            name = safeName,
            type = detectedType,
            files = extractedText.ifEmpty { mapOf("README.md" to "# $safeName\n\nImported binary ZIP project.") },
            folder = folder,
            tags = listOf("zip-import", "workspace"),
            versionLabel = "Imported from ZIP",
            promptSummary = "Imported ${extractedText.size + extractedBinary.size} file(s) from ZIP",
            allowOverwrite = true,
            binaryArtifacts = extractedBinary
        )
    }

    /**
     * Packages all current workspace files (preserving directory hierarchy, excluding exports cache)
     * into a verified ZIP byte array.
     */
    fun exportProjectAsVerifiedZip(projectId: String): ByteArray? {
        val dir = projectDir(projectId)
        if (!dir.exists()) return null
        val files = dir.walkTopDown()
            .filter { it.isFile && !it.relativeTo(dir).path.startsWith("exports") }
            .sortedBy { it.relativeTo(dir).path }
            .toList()
        if (files.isEmpty()) return null
        val baos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { zos ->
            files.forEach { file ->
                val rel = file.relativeTo(dir).path.replace('\\', '/')
                zos.putNextEntry(java.util.zip.ZipEntry(rel))
                zos.write(file.readBytes())
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun projectDir(projectId: String): File = File(projectsDir, projectId)

    private fun calculateDirectoryBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun readIndexLocked(): BuildStudioProjectsIndex {
        if (!indexFile.exists()) return BuildStudioProjectsIndex()
        return try {
            val raw = indexFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) BuildStudioProjectsIndex() else json.decodeFromString(raw)
        } catch (_: Exception) {
            BuildStudioProjectsIndex()
        }
    }

    private fun writeIndexLocked(index: BuildStudioProjectsIndex) {
        val tmp = File(rootDir, "projects_index.json.tmp")
        tmp.writeText(json.encodeToString(index), Charsets.UTF_8)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        private const val MAX_VERSIONS_PER_PROJECT = 25

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
