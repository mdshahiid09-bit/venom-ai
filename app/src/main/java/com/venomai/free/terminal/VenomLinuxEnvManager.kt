package com.venomai.free.terminal

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

enum class LinuxEnvStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    EXTRACTING,
    INSTALLED,
    ERROR
}

data class LinuxEnvState(
    val status: LinuxEnvStatus = LinuxEnvStatus.NOT_INSTALLED,
    val progressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val installedSizeBytes: Long = 0L,
    val prootAvailable: Boolean = false,
    val rootfsPath: String = "",
    val statusMessage: String = "Not installed (~350–400 MB optional standalone Linux engine)"
)

/**
 * Phase 2 — Built-In Standalone Venom Linux Engine (~350–400 MB) Manager.
 * - Downloads an ARM64 Linux RootFS tarball (.tar.gz) from GitHub Releases or custom URL.
 * - Verifies integrity (optional SHA-256), extracts into app-private `files/venom_linux_rootfs`.
 * - Detects bundled `libproot.so` in `nativeLibraryDir` for Android 10–15 W^X compliant execution.
 * - Supports 1-tap Uninstall to immediately reclaim full storage.
 */
object VenomLinuxEnvManager {

    const val DEFAULT_ROOTFS_URL =
        "https://github.com/mdshahiid09-bit/venom-ai/releases/download/linux-rootfs-v1/venom-linux-arm64.tar.gz"

    private const val ROOTFS_DIR_NAME = "venom_linux_rootfs"
    private const val MARKER_FILE = ".venom_rootfs_ready"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(LinuxEnvState())
    val state: StateFlow<LinuxEnvState> = _state.asStateFlow()

    private val downloadClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun getRootfsDir(context: Context): File =
        File(context.applicationContext.filesDir, ROOTFS_DIR_NAME)

    fun findProotBinary(context: Context): File? {
        val nativeDir = context.applicationContext.applicationInfo.nativeLibraryDir ?: return null
        val candidate = File(nativeDir, "libproot.so")
        return if (candidate.exists() && candidate.canExecute()) candidate else null
    }

    fun refreshState(context: Context) {
        val rootfs = getRootfsDir(context)
        val marker = File(rootfs, MARKER_FILE)
        val proot = findProotBinary(context) != null
        if (marker.exists()) {
            val size = computeDirSize(rootfs)
            _state.value = LinuxEnvState(
                status = LinuxEnvStatus.INSTALLED,
                progressPercent = 100,
                installedSizeBytes = size,
                prootAvailable = proot,
                rootfsPath = rootfs.absolutePath,
                statusMessage = "Installed (${TerminalFormatters.formatBytes(size)}) • ${if (proot) "PRoot active" else "RootFS ready"}"
            )
        } else {
            _state.value = LinuxEnvState(
                status = LinuxEnvStatus.NOT_INSTALLED,
                progressPercent = 0,
                prootAvailable = proot,
                rootfsPath = rootfs.absolutePath,
                statusMessage = "Not installed — 1-tap download (~350–400 MB ARM64 Linux RootFS)"
            )
        }
    }

    fun startInstall(context: Context, downloadUrl: String = DEFAULT_ROOTFS_URL, expectedSha256: String = "") {
        val url = downloadUrl.trim().ifBlank { DEFAULT_ROOTFS_URL }
        activeJob?.cancel()
        val appCtx = context.applicationContext
        val proot = findProotBinary(appCtx) != null
        val rootfs = getRootfsDir(appCtx)
        val archiveFile = File(appCtx.cacheDir, "venom_linux_rootfs.tar.gz")

        activeJob = scope.launch {
            try {
                _state.value = LinuxEnvState(
                    status = LinuxEnvStatus.DOWNLOADING,
                    progressPercent = 0,
                    prootAvailable = proot,
                    rootfsPath = rootfs.absolutePath,
                    statusMessage = "Connecting to Linux RootFS server..."
                )

                val req = Request.Builder().url(url).get().build()
                downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val msg = if (resp.code == 404) {
                            "RootFS archive not yet published at URL (HTTP 404). Upload venom-linux-arm64.tar.gz to GitHub Release 'linux-rootfs-v1' or enter a custom .tar.gz URL."
                        } else {
                            "Download failed (HTTP ${resp.code})."
                        }
                        _state.update { it.copy(status = LinuxEnvStatus.ERROR, statusMessage = msg) }
                        return@launch
                    }
                    val body = resp.body ?: error("Empty download response")
                    val total = body.contentLength().coerceAtLeast(0L)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloaded = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(archiveFile).use { out ->
                            val buf = ByteArray(64 * 1024)
                            var lastUiMs = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                digest.update(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastUiMs > 250L) {
                                    lastUiMs = now
                                    val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 99) else 0
                                    _state.update {
                                        it.copy(
                                            status = LinuxEnvStatus.DOWNLOADING,
                                            progressPercent = pct,
                                            downloadedBytes = downloaded,
                                            totalBytes = total,
                                            statusMessage = "Downloading Linux RootFS: ${TerminalFormatters.formatBytes(downloaded)}" +
                                                if (total > 0L) " / ${TerminalFormatters.formatBytes(total)} ($pct%)" else ""
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (expectedSha256.isNotBlank()) {
                        val actual = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                            archiveFile.delete()
                            _state.update {
                                it.copy(
                                    status = LinuxEnvStatus.ERROR,
                                    statusMessage = "SHA-256 checksum mismatch! Download aborted for safety."
                                )
                            }
                            return@launch
                        }
                    }
                }

                _state.update {
                    it.copy(
                        status = LinuxEnvStatus.EXTRACTING,
                        progressPercent = 99,
                        statusMessage = "Extracting Linux RootFS into isolated sandbox..."
                    )
                }

                if (rootfs.exists()) rootfs.deleteRecursively()
                rootfs.mkdirs()
                extractTarGzSafe(archiveFile, rootfs)
                archiveFile.delete()
                File(rootfs, MARKER_FILE).writeText("installed=${System.currentTimeMillis()}\nurl=$url\n")

                val finalSize = computeDirSize(rootfs)
                _state.value = LinuxEnvState(
                    status = LinuxEnvStatus.INSTALLED,
                    progressPercent = 100,
                    installedSizeBytes = finalSize,
                    prootAvailable = proot,
                    rootfsPath = rootfs.absolutePath,
                    statusMessage = "Venom Linux Engine installed (${TerminalFormatters.formatBytes(finalSize)})!"
                )
            } catch (_: CancellationException) {
                archiveFile.delete()
                refreshState(appCtx)
            } catch (e: Exception) {
                archiveFile.delete()
                _state.update {
                    it.copy(
                        status = LinuxEnvStatus.ERROR,
                        statusMessage = "Install error: ${e.message ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun cancelInstall(context: Context) {
        activeJob?.cancel()
        activeJob = null
        refreshState(context)
    }

    fun uninstall(context: Context) {
        activeJob?.cancel()
        activeJob = null
        val appCtx = context.applicationContext
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { getRootfsDir(appCtx).deleteRecursively() }
                runCatching { File(appCtx.cacheDir, "venom_linux_rootfs.tar.gz").delete() }
            }
            refreshState(appCtx)
        }
    }

    /**
     * Pure-JVM POSIX tar.gz extractor with strict path-traversal protection (zero external deps).
     */
    private fun extractTarGzSafe(tarGz: File, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        GZIPInputStream(BufferedInputStream(FileInputStream(tarGz), 65536)).use { gis ->
            val header = ByteArray(512)
            while (true) {
                val read = readFully(gis, header)
                if (read < 512) break
                if (header.all { it == 0.toByte() }) break

                val name = parseNullTerminated(header, 0, 100).trimStart('/')
                val prefix = parseNullTerminated(header, 345, 155).trimStart('/')
                val fullName = if (prefix.isNotBlank()) "$prefix/$name" else name
                val mode = parseOctal(header, 100, 8)
                val size = parseOctal(header, 124, 12)
                val typeFlag = header[156].toInt().toChar()

                if (fullName.isNotBlank()) {
                    val outFile = File(destDir, fullName)
                    if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                        skipFully(gis, ((size + 511L) / 512L) * 512L)
                        continue
                    }
                    when (typeFlag) {
                        '5' -> outFile.mkdirs()
                        '0', '\u0000' -> {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                var remaining = size
                                val buf = ByteArray(32768)
                                while (remaining > 0L) {
                                    val toRead = minOf(remaining, buf.size.toLong()).toInt()
                                    val r = gis.read(buf, 0, toRead)
                                    if (r <= 0) break
                                    fos.write(buf, 0, r)
                                    remaining -= r
                                }
                            }
                            if ((mode and 0b001001001L) != 0L) {
                                outFile.setExecutable(true, false)
                            }
                            val pad = (512L - (size % 512L)) % 512L
                            if (pad > 0L) skipFully(gis, pad)
                            continue
                        }
                    }
                }
                val padded = ((size + 511L) / 512L) * 512L
                if (padded > 0L) skipFully(gis, padded)
            }
        }
    }

    private fun readFully(inp: java.io.InputStream, buf: ByteArray): Int {
        var offset = 0
        while (offset < buf.size) {
            val r = inp.read(buf, offset, buf.size - offset)
            if (r < 0) return offset
            offset += r
        }
        return offset
    }

    private fun skipFully(inp: java.io.InputStream, bytes: Long) {
        var rem = bytes
        val trash = ByteArray(8192)
        while (rem > 0L) {
            val r = inp.read(trash, 0, minOf(rem, trash.size.toLong()).toInt())
            if (r <= 0) break
            rem -= r
        }
    }

    private fun parseNullTerminated(buf: ByteArray, offset: Int, len: Int): String {
        var end = offset
        val max = offset + len
        while (end < max && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8)
    }

    private fun parseOctal(buf: ByteArray, offset: Int, len: Int): Long {
        val raw = parseNullTerminated(buf, offset, len).trim()
        if (raw.isEmpty()) return 0L
        return raw.toLongOrNull(8) ?: 0L
    }

    private fun computeDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) total += f.length() }
        return total
    }
}
