package com.venomai.free.data.update
import com.venomai.free.config.DeveloperIdentity

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.VenomApplication
import com.venomai.free.data.model.GitHubReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class GitHubUpdateManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun currentCleanVersion(): String {
        return BuildConfig.VERSION_NAME.substringBefore("-").trim()
    }

    suspend fun checkLatestRelease(): Result<GitHubReleaseInfo?> = withContext(Dispatchers.IO) {
        try {
            val url =
                "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "VenomAi-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    // Public repo has no published release yet
                    return@withContext Result.success(null)
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("GitHub update check failed (HTTP ${response.code})")
                    )
                }

                val body = response.body?.string()
                    ?: return@withContext Result.failure(IllegalStateException("Empty GitHub release response"))

                val root = json.parseToJsonElement(body).jsonObject
                val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val versionName = tagName.removePrefix("v").removePrefix("V").trim()
                val title = root["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { "${DeveloperIdentity.APP_NAME} $tagName" }
                    ?: "${DeveloperIdentity.APP_NAME} $tagName"
                val notes = root["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val publishedAt = root["published_at"]?.jsonPrimitive?.contentOrNull.orEmpty()

                val assets = root["assets"]?.jsonArray ?: emptyList()
                val apkAsset = assets.map { it.jsonObject }
                    .filter {
                        it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true
                    }
                    .sortedByDescending {
                        val n = it["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        n.contains("release", ignoreCase = true)
                    }
                    .firstOrNull()

                if (apkAsset == null || versionName.isBlank()) {
                    return@withContext Result.success(null)
                }

                val downloadUrl = apkAsset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val fileName = apkAsset["name"]?.jsonPrimitive?.contentOrNull ?: "VenomAi-$tagName.apk"
                val rawAssetSize = apkAsset["size"]?.jsonPrimitive?.longOrNull ?: 0L

                if (downloadUrl.isBlank()) {
                    return@withContext Result.success(null)
                }

                val resolvedSizeBytes = if (rawAssetSize > 0L) {
                    rawAssetSize
                } else {
                    fetchRemoteContentLength(downloadUrl)
                }

                val info = GitHubReleaseInfo(
                    tagName = tagName,
                    versionName = versionName,
                    releaseTitle = title,
                    releaseNotes = notes,
                    apkDownloadUrl = downloadUrl,
                    apkFileName = fileName,
                    apkSizeBytes = resolvedSizeBytes,
                    htmlUrl = htmlUrl,
                    publishedAt = publishedAt
                )

                if (isNewerVersion(remote = info.versionName, local = currentCleanVersion())) {
                    Result.success(info)
                } else {
                    Result.success(null)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchRemoteContentLength(url: String): Long {
        return try {
            val headRequest = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", "VenomAi-Android/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(headRequest).execute().use { resp ->
                resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: 0L
            }
        } catch (_: Exception) {
            0L
        }
    }

    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            val targetFile = File(updatesDir, "venom-ai-${release.versionName}.apk")
            if (targetFile.exists()) targetFile.delete()

            showDownloadNotification(release.versionName, 0, "Connecting to GitHub release server...")

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "VenomAi-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    cancelDownloadNotification()
                    return@withContext Result.failure(
                        IllegalStateException("APK download failed (HTTP ${response.code})")
                    )
                }

                val body = response.body
                    ?: return@withContext Result.failure(IllegalStateException("Empty APK stream"))

                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                val startTime = System.currentTimeMillis()
                var lastEmitTime = 0L

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 150L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastEmitTime = now
                                val elapsedSec = ((now - startTime) / 1000.0).coerceAtLeast(0.1)
                                val speed = (downloaded / elapsedSec).toLong()
                                val pct = if (totalBytes > 0L) {
                                    ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                } else {
                                    0
                                }
                                onProgress(pct, downloaded, totalBytes, speed)
                                val speedLabel = formatSpeed(speed)
                                val sizeLabel = if (totalBytes > 0L) {
                                    "${formatFileSize(downloaded)} / ${formatFileSize(totalBytes)}"
                                } else {
                                    "${formatFileSize(downloaded)} • Calculating size..."
                                }
                                showDownloadNotification(
                                    release.versionName,
                                    pct,
                                    if (totalBytes > 0L) "$pct% • $sizeLabel ($speedLabel)" else "$sizeLabel ($speedLabel)"
                                )
                            }
                        }
                        output.flush()
                    }
                }

                val actualFileSize = targetFile.length()
                if (actualFileSize <= 0L) {
                    targetFile.delete()
                    cancelDownloadNotification()
                    return@withContext Result.failure(
                        IllegalStateException("Downloaded APK file is empty. Please retry.")
                    )
                }
                if (totalBytes > 0L && actualFileSize < totalBytes) {
                    targetFile.delete()
                    cancelDownloadNotification()
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Incomplete download (${formatFileSize(actualFileSize)} of ${formatFileSize(totalBytes)}). Please retry."
                        )
                    )
                }

                showDownloadCompleteNotification(release.versionName)
                onProgress(100, actualFileSize, actualFileSize, 0L)
                Result.success(targetFile)
            }
        } catch (e: Exception) {
            cancelDownloadNotification()
            Result.failure(e)
        }
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    data class ApkArchiveVersion(
        val versionName: String,
        val versionCode: Long,
        val packageName: String = "",
        val signingCertMatchesInstalled: Boolean = false
    )

    fun inspectDownloadedApk(apkFile: File): ApkArchiveVersion? {
        return try {
            val pm = appContext.packageManager
            val rawArchivePkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }
            val archivePkgInfo = rawArchivePkg ?: return null

            val rawInstalledPkg: android.content.pm.PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    appContext.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNATURES)
            }
            val installedPkgInfo = rawInstalledPkg ?: return null

            val archiveDigests = extractSignatureSha256Set(archivePkgInfo)
            val installedDigests = extractSignatureSha256Set(installedPkgInfo)
            val certMatches = archiveDigests.isNotEmpty() &&
                installedDigests.isNotEmpty() &&
                archiveDigests.any { it in installedDigests }

            val vName = archivePkgInfo.versionName?.substringBefore("-")?.trim().orEmpty()
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                archivePkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                archivePkgInfo.versionCode.toLong()
            }
            ApkArchiveVersion(
                versionName = vName,
                versionCode = vCode,
                packageName = archivePkgInfo.packageName.orEmpty(),
                signingCertMatchesInstalled = certMatches
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun extractSignatureSha256Set(pkgInfo: android.content.pm.PackageInfo): Set<String> {
        val rawSigners = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.let { info ->
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return rawSigners.map { sig ->
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    fun launchApkInstaller(apkFile: File): Boolean {
        return try {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(installIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun showDownloadNotification(versionName: String, progress: Int, statusText: String) {
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(appContext, VenomApplication.CHANNEL_APP_UPDATES)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle("Downloading ${DeveloperIdentity.APP_NAME} v$versionName")
            .setContentText(statusText)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(100, progress, progress == 0)
            .build()
        notificationManager?.notify(UPDATE_NOTIFICATION_ID, notification)
    }

    private fun showDownloadCompleteNotification(versionName: String) {
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(appContext, VenomApplication.CHANNEL_APP_UPDATES)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle("${DeveloperIdentity.APP_NAME} v$versionName Ready")
            .setContentText("Download complete. Tap Install Update inside ${DeveloperIdentity.APP_NAME}.")
            .setOngoing(false)
            .setAutoCancel(true)
            .setProgress(0, 0, false)
            .build()
        notificationManager?.notify(UPDATE_NOTIFICATION_ID, notification)
    }

    private fun cancelDownloadNotification() {
        notificationManager?.cancel(UPDATE_NOTIFICATION_ID)
    }

    companion object {
        private const val UPDATE_NOTIFICATION_ID = 4202

        fun isNewerVersion(remote: String, local: String): Boolean {
            val remoteParts = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val localParts = local.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val maxLen = maxOf(remoteParts.size, localParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r > l) return true
                if (r < l) return false
            }
            return false
        }

        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0L) return "Size unavailable"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(java.util.Locale.US, "%.2f GB", gb)
                mb >= 10.0 -> String.format(java.util.Locale.US, "%.1f MB", mb)
                mb >= 1.0 -> String.format(java.util.Locale.US, "%.2f MB", mb)
                kb >= 1.0 -> String.format(java.util.Locale.US, "%.0f KB", kb)
                else -> "$bytes B"
            }
        }

        fun formatMegabytes(bytes: Long): String = formatFileSize(bytes)

        fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return "0 KB/s"
            val mb = bytesPerSec / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(java.util.Locale.US, "%.1f MB/s", mb)
            } else {
                String.format(java.util.Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
            }
        }
    }
}
