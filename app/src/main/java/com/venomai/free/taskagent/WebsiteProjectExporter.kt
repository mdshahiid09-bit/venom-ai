package com.venomai.free.taskagent

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Real ZIP exporter and Deploy-Ready package builder for Agy-generated websites.
 * Skips node_modules/ and .git/ so exported ZIPs stay clean, lightweight, and ready
 * for GitHub Pages, Netlify, or Vercel.
 */
object WebsiteProjectExporter {

    suspend fun exportProjectZip(
        context: Context,
        projectDir: File,
        includeDeployGuide: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(projectDir.exists() && projectDir.isDirectory) {
                "Website project folder not found: ${projectDir.absolutePath}"
            }
            val outDir = File(context.cacheDir, "website_exports").apply { mkdirs() }
            val safeName = projectDir.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "venom_site" }
            val suffix = if (includeDeployGuide) "_deploy_ready" else ""
            val zipFile = File(outDir, "${safeName}${suffix}.zip")
            if (zipFile.exists()) zipFile.delete()

            val hasPkgJson = File(projectDir, "package.json").exists()
            val techStack = if (hasPkgJson) WebsiteTechStack.REACT_VITE_TAILWIND else WebsiteTechStack.STATIC_HTML

            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                projectDir.walkTopDown()
                    .onEnter { dir -> dir.name != "node_modules" && dir.name != ".git" }
                    .filter { it.isFile }
                    .forEach { file ->
                        val relPath = file.relativeTo(projectDir).path.replace('\\', '/')
                        zos.putNextEntry(ZipEntry(relPath))
                        file.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                if (includeDeployGuide) {
                    val guideBytes = AgyWebsiteBuilderEngine.buildDeployGuideMarkdown(projectDir.name, techStack)
                        .toByteArray(Charsets.UTF_8)
                    zos.putNextEntry(ZipEntry("DEPLOY_GUIDE.md"))
                    zos.write(guideBytes)
                    zos.closeEntry()
                }
            }
            check(zipFile.exists() && zipFile.length() > 0L) { "ZIP export produced an empty file." }
            zipFile
        }
    }

    fun shareZip(context: Context, zipFile: File): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, zipFile.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share ${zipFile.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    suspend fun saveZipToDownloads(context: Context, zipFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, zipFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VenomWebsites")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create Downloads entry.")
                resolver.openOutputStream(uri)?.use { out ->
                    zipFile.inputStream().use { it.copyTo(out) }
                } ?: error("Could not write to Downloads.")
                "Downloads/VenomWebsites/${zipFile.name}"
            } else {
                @Suppress("DEPRECATION")
                val dl = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "VenomWebsites").apply { mkdirs() }
                val dest = File(dl, zipFile.name)
                zipFile.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        }
    }
}
