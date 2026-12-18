package com.venomai.free.terminal

import android.content.Context
import android.system.Os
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
import java.nio.file.Files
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
    val speedBytesPerSec: Long = 0L,
    val installedSizeBytes: Long = 0L,
    val prootAvailable: Boolean = false,
    val rootfsPath: String = "",
    val currentStage: String = "",
    val currentFileName: String = "venom-linux-arm64.tar.gz",
    val sourceLabel: String = "",
    val statusMessage: String = "Not installed (~400 MB ARM64 Linux + Node 22 + Python 3 + Git + Agy CLI)"
)

/**
 * Built-In Standalone Venom Linux Engine Manager.
 * - Downloads ARM64 Linux RootFS tarball (.tar.gz) from GitHub Releases or custom URL.
 * - Verifies integrity (optional SHA-256).
 * - Full POSIX + PAX tar.gz extractor supporting regular files, directories, symlinks ('2' via Os.symlink),
 *   hardlinks ('1' via Os.link with copy fallback), GNU LongName/LongLink ('L'/'K'), and PAX ('x') path/linkpath.
 * - Anchors path-traversal check on canonicalFile so Android /data/user/0 vs /data/data symlinks never skip files.
 * - Verifies usr/bin/node exists after extraction before writing ready marker.
 */
object VenomLinuxEnvManager {

    const val DEFAULT_ROOTFS_URL =
        "https://github.com/mdshahiid09-bit/venom-ai-releases/releases/download/linux-rootfs-v1/venom-linux-arm64.tar.gz"
    const val LEGACY_ROOTFS_URL =
        "https://github.com/mdshahiid09-bit/venom-ai/releases/download/linux-rootfs-v1/venom-linux-arm64.tar.gz"

    private const val ROOTFS_DIR_NAME = "venom_linux_rootfs"
    private const val AUTH_VAULT_DIR_NAME = "venom_agy_auth_vault"
    private const val MARKER_FILE = ".venom_rootfs_ready"
    private const val ROOTFS_SCHEMA_VERSION = "v3_pax_symlinks"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(LinuxEnvState())
    val state: StateFlow<LinuxEnvState> = _state.asStateFlow()

    private val downloadClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun getRootfsDir(context: Context): File =
        File(context.applicationContext.filesDir.canonicalFile, ROOTFS_DIR_NAME)

    /**
     * External persistent Auth Vault stored OUTSIDE venom_linux_rootfs so Agy CLI OAuth tokens,
     * config, and sessions survive app updates, bridge restarts, and rootfs soft/full repairs.
     */
    fun getAuthVaultDir(context: Context): File =
        File(context.applicationContext.filesDir.canonicalFile, AUTH_VAULT_DIR_NAME)

    fun ensureAuthVaultDirs(context: Context): File {
        val vault = getAuthVaultDir(context).apply { mkdirs() }
        listOf("config", "local_state", "antigravity", "agy").forEach { sub ->
            File(vault, sub).mkdirs()
        }
        val rootfs = getRootfsDir(context)
        if (rootfs.exists()) {
            listOf(
                "root/.config",
                "root/.local/share",
                "root/.local/state",
                "root/.antigravity",
                "root/.agy"
            ).forEach { rel ->
                File(rootfs, rel).mkdirs()
            }
        }
        return vault
    }

    /**
     * One-time safe migration of any existing Agy credentials stored inside rootfs/root
     * into the external persistent vault (never overwrites newer vault files).
     */
    fun migrateLegacyAuthToVault(context: Context) {
        runCatching {
            val rootfs = getRootfsDir(context)
            if (!rootfs.exists()) return
            val vault = ensureAuthVaultDirs(context)
            val mappings = listOf(
                "root/.config" to "config",
                "root/.local/state" to "local_state",
                "root/.antigravity" to "antigravity",
                "root/.agy" to "agy"
            )
            for ((srcRel, dstRel) in mappings) {
                val srcDir = File(rootfs, srcRel)
                val dstDir = File(vault, dstRel)
                if (srcDir.exists() && srcDir.isDirectory) {
                    copyDirPreserveNewer(srcDir, dstDir)
                }
            }
        }
    }

    private fun copyDirPreserveNewer(src: File, dst: File) {
        if (!dst.exists()) dst.mkdirs()
        val children = src.listFiles() ?: return
        for (child in children) {
            runCatching {
                if (Files.isSymbolicLink(child.toPath())) return@runCatching
                val target = File(dst, child.name)
                if (child.isDirectory) {
                    copyDirPreserveNewer(child, target)
                } else if (child.isFile && child.length() > 0L) {
                    if (!target.exists() || child.lastModified() > target.lastModified()) {
                        child.copyTo(target, overwrite = true)
                    }
                }
            }
        }
    }

    /**
     * Soft-repairs an existing 400 MB Linux RootFS (restores marker, DNS, permissions, and auth vault)
     * WITHOUT wiping or redownloading the archive.
     */
    fun softRepairIfPresent(context: Context): Boolean {
        val appCtx = context.applicationContext
        val rootfs = getRootfsDir(appCtx)
        val nodeBin = File(rootfs, "usr/bin/node")
        val libExists = File(rootfs, "lib").exists() || File(rootfs, "usr/lib").exists()
        if (!nodeBin.exists() || !libExists) return false

        migrateLegacyAuthToVault(appCtx)
        ensureAuthVaultDirs(appCtx)
        ensureNetworkConfig(rootfs)

        val agyExists = File(rootfs, "usr/local/bin/agy").exists() || File(rootfs, "root/.local/bin/agy").exists()
        runCatching {
            File(rootfs, MARKER_FILE).writeText(
                "schema=$ROOTFS_SCHEMA_VERSION\nsoftRepaired=true\nagy=$agyExists\nrepaired=${System.currentTimeMillis()}\n"
            )
        }
        val size = computeDirSize(rootfs)
        val proot = findProotBinary(appCtx) != null
        _state.value = LinuxEnvState(
            status = LinuxEnvStatus.INSTALLED,
            progressPercent = 100,
            installedSizeBytes = size,
            prootAvailable = proot,
            rootfsPath = rootfs.absolutePath,
            statusMessage = "Ready (${TerminalFormatters.formatBytes(size)}) • Soft-repaired (Auth Vault preserved)"
        )
        return true
    }

    fun isInstalled(context: Context): Boolean {
        val rootfs = getRootfsDir(context)
        return File(rootfs, MARKER_FILE).exists() && File(rootfs, "usr/bin/node").exists()
    }

    fun findProotBinary(context: Context): File? {
        val nativeDir = context.applicationContext.applicationInfo.nativeLibraryDir ?: return null
        val candidate = File(nativeDir, "libproot.so")
        return if (candidate.exists() && candidate.canExecute()) candidate else null
    }

    fun findProotLoader(context: Context): File? {
        val nativeDir = context.applicationContext.applicationInfo.nativeLibraryDir ?: return null
        val candidate = File(nativeDir, "libproot_loader.so")
        return if (candidate.exists() && candidate.canExecute()) candidate else null
    }

    fun ensureNetworkConfig(rootfs: File) {
        runCatching {
            val etcDir = File(rootfs, "etc").apply { mkdirs() }
            val resolv = File(etcDir, "resolv.conf")
            runCatching { Files.deleteIfExists(resolv.toPath()) }
            resolv.writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")
            val hosts = File(etcDir, "hosts")
            if (!hosts.exists() || hosts.length() == 0L) {
                runCatching { Files.deleteIfExists(hosts.toPath()) }
                hosts.writeText("127.0.0.1 localhost\n::1 localhost\n")
            }
            File(rootfs, "tmp").mkdirs()
            File(rootfs, "root/.config").mkdirs()
            File(rootfs, "root/.local/share").mkdirs()
            File(rootfs, "root/.local/state").mkdirs()
            File(rootfs, "root/.local/bin").mkdirs()
            File(rootfs, "root/.antigravity").mkdirs()
            File(rootfs, "root/.agy").mkdirs()
            File(rootfs, "venom_bridge").mkdirs()
            File(rootfs, "venom_files").mkdirs()

            // Ensure critical binaries are executable
            listOf(
                "usr/bin/node",
                "usr/bin/env",
                "usr/bin/bash",
                "usr/bin/sh",
                "bin/sh",
                "bin/bash",
                "root/.local/bin/agy",
                "usr/local/bin/agy"
            ).forEach { rel ->
                val f = File(rootfs, rel)
                if (f.exists() && !Files.isSymbolicLink(f.toPath())) {
                    f.setExecutable(true, false)
                }
            }
        }
    }

    fun refreshState(context: Context) {
        val rootfs = getRootfsDir(context)
        val marker = File(rootfs, MARKER_FILE)
        val proot = findProotBinary(context) != null
        val nodeExists = File(rootfs, "usr/bin/node").exists()
        val agyExists = File(rootfs, "usr/local/bin/agy").exists() || File(rootfs, "root/.local/bin/agy").exists()

        if (marker.exists() && nodeExists) {
            val size = computeDirSize(rootfs)
            _state.value = LinuxEnvState(
                status = LinuxEnvStatus.INSTALLED,
                progressPercent = 100,
                installedSizeBytes = size,
                prootAvailable = proot,
                rootfsPath = rootfs.absolutePath,
                statusMessage = "Installed (${TerminalFormatters.formatBytes(size)}) • Node 22 ${if (agyExists) "+ agy CLI " else ""}• ${if (proot) "PRoot OK" else "RootFS ready"}"
            )
        } else if (marker.exists() && !nodeExists) {
            val size = computeDirSize(rootfs)
            _state.value = LinuxEnvState(
                status = LinuxEnvStatus.ERROR,
                progressPercent = 0,
                installedSizeBytes = size,
                prootAvailable = proot,
                rootfsPath = rootfs.absolutePath,
                statusMessage = "Incomplete RootFS detected (missing usr/bin/node). Tap Download & Install to extract cleanly."
            )
        } else {
            _state.value = LinuxEnvState(
                status = LinuxEnvStatus.NOT_INSTALLED,
                progressPercent = 0,
                prootAvailable = proot,
                rootfsPath = rootfs.absolutePath,
                statusMessage = "Not installed — 1-tap download (~400 MB ARM64 Linux + Node 22 + Python 3 + GCC + agy)"
            )
        }
    }

    fun startInstall(
        context: Context,
        downloadUrl: String = DEFAULT_ROOTFS_URL,
        expectedSha256: String = "",
        forceReinstall: Boolean = false
    ) {
        val primaryUrl = downloadUrl.trim().ifBlank { DEFAULT_ROOTFS_URL }
        activeJob?.cancel()
        val appCtx = context.applicationContext
        val proot = findProotBinary(appCtx) != null
        val rootfs = getRootfsDir(appCtx)
        val archiveFile = File(appCtx.cacheDir.canonicalFile, "venom_linux_rootfs.tar.gz")

        activeJob = scope.launch {
            try {
                // Always back up any existing Agy credentials into persistent external vault first
                migrateLegacyAuthToVault(appCtx)
                ensureAuthVaultDirs(appCtx)

                // Soft-repair first so we never waste 400 MB redownloading an intact Linux RootFS
                if (!forceReinstall && softRepairIfPresent(appCtx)) {
                    return@launch
                }

                _state.value = LinuxEnvState(
                    status = LinuxEnvStatus.DOWNLOADING,
                    progressPercent = 0,
                    prootAvailable = proot,
                    rootfsPath = rootfs.absolutePath,
                    statusMessage = "Connecting to Venom Linux RootFS release..."
                )

                var url = primaryUrl
                var sourceTag = if (url.contains("venom-ai-releases")) "venom-ai-releases" else "github.com"
                _state.update {
                    it.copy(
                        currentStage = "Step 1/3 • Connecting",
                        currentFileName = "venom-linux-arm64.tar.gz",
                        sourceLabel = sourceTag
                    )
                }
                var resp = runCatching {
                    downloadClient.newCall(Request.Builder().url(url).get().build()).execute()
                }.getOrNull()
                if ((resp == null || !resp.isSuccessful) && url == DEFAULT_ROOTFS_URL) {
                    runCatching { resp?.close() }
                    url = LEGACY_ROOTFS_URL
                    sourceTag = "venom-ai (mirror)"
                    _state.update {
                        it.copy(
                            currentStage = "Step 1/3 • Switching to mirror",
                            sourceLabel = sourceTag,
                            statusMessage = "Connecting to fallback Linux RootFS mirror..."
                        )
                    }
                    resp = downloadClient.newCall(Request.Builder().url(url).get().build()).execute()
                }
                if (resp == null) error("Network unreachable while downloading Linux RootFS.")
                resp.use { resp ->
                    if (!resp.isSuccessful) {
                        val msg = if (resp.code == 404) {
                            "Linux RootFS archive not found (HTTP 404) on both release repos."
                        } else {
                            "Download failed (HTTP ${resp.code}). Please check internet and retry."
                        }
                        _state.update { it.copy(status = LinuxEnvStatus.ERROR, currentStage = "Download Failed", statusMessage = msg) }
                        return@launch
                    }
                    val body = resp.body ?: error("Empty download response")
                    val total = body.contentLength().coerceAtLeast(0L)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloaded = 0L
                    val startedMs = System.currentTimeMillis()

                    body.byteStream().use { input ->
                        FileOutputStream(archiveFile).use { out ->
                            val buf = ByteArray(64 * 1024)
                            var lastUiMs = 0L
                            var lastBytes = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                digest.update(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                val dt = now - lastUiMs
                                if (dt > 350L) {
                                    val deltaBytes = (downloaded - lastBytes).coerceAtLeast(0L)
                                    val speedBps = if (lastUiMs > 0L && dt > 0L) (deltaBytes * 1000L) / dt
                                    else {
                                        val elapsed = (now - startedMs).coerceAtLeast(1L)
                                        (downloaded * 1000L) / elapsed
                                    }
                                    lastUiMs = now
                                    lastBytes = downloaded
                                    val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 99) else 0
                                    val speedText = "${TerminalFormatters.formatBytes(speedBps)}/s"
                                    _state.update {
                                        it.copy(
                                            status = LinuxEnvStatus.DOWNLOADING,
                                            progressPercent = pct,
                                            downloadedBytes = downloaded,
                                            totalBytes = total,
                                            speedBytesPerSec = speedBps,
                                            currentStage = "Step 1/3 • Downloading ARM64 Linux ($pct%)",
                                            currentFileName = "venom-linux-arm64.tar.gz",
                                            sourceLabel = sourceTag,
                                            statusMessage = "${TerminalFormatters.formatBytes(downloaded)}" +
                                                (if (total > 0L) " / ${TerminalFormatters.formatBytes(total)}" else "") +
                                                " • $speedText"
                                        )
                                    }
                                }
                            }
                        }
                    }
                    _state.update {
                        it.copy(
                            status = LinuxEnvStatus.EXTRACTING,
                            currentStage = "Step 2/3 • Extracting Linux RootFS",
                            speedBytesPerSec = 0L,
                            statusMessage = "Extracting Debian ARM64 + Node 22 + Python 3 + Agy CLI..."
                        )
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
                        statusMessage = "Extracting ARM64 Linux RootFS + POSIX symlinks (may take 30-60s)..."
                    )
                }

                // Stop running engine before replacing RootFS
                VenomBridgeService.stop(appCtx)
                if (rootfs.exists()) deleteTreeSafe(rootfs)
                rootfs.mkdirs()

                var lastExtractUi = 0L
                val extractedCount = extractTarGzSafe(archiveFile, rootfs) { count ->
                    val now = System.currentTimeMillis()
                    if (now - lastExtractUi > 350L) {
                        lastExtractUi = now
                        _state.update {
                            it.copy(
                                status = LinuxEnvStatus.EXTRACTING,
                                progressPercent = 99,
                                statusMessage = "Extracting ARM64 Linux RootFS ($count files extracted)..."
                            )
                        }
                    }
                }
                archiveFile.delete()
                ensureNetworkConfig(rootfs)

                val nodeExists = File(rootfs, "usr/bin/node").exists()
                val agyExists = File(rootfs, "usr/local/bin/agy").exists() || File(rootfs, "root/.local/bin/agy").exists()
                if (extractedCount < 50 || !nodeExists) {
                    val topEntries = rootfs.list()?.take(8)?.joinToString(", ").orEmpty()
                    _state.update {
                        it.copy(
                            status = LinuxEnvStatus.ERROR,
                            statusMessage = "Extraction verification failed (files=$extractedCount, node=$nodeExists, top=[$topEntries]). Please retry."
                        )
                    }
                    return@launch
                }

                File(rootfs, MARKER_FILE).writeText(
                    "schema=$ROOTFS_SCHEMA_VERSION\nfiles=$extractedCount\nagy=$agyExists\ninstalled=${System.currentTimeMillis()}\nurl=$url\n"
                )

                val finalSize = computeDirSize(rootfs)
                _state.value = LinuxEnvState(
                    status = LinuxEnvStatus.INSTALLED,
                    progressPercent = 100,
                    installedSizeBytes = finalSize,
                    prootAvailable = proot,
                    rootfsPath = rootfs.absolutePath,
                    statusMessage = "Linux Engine installed (${TerminalFormatters.formatBytes(finalSize)}, $extractedCount files) • Starting engine..."
                )
                // Auto-start Built-In Linux Engine immediately after install!
                VenomBridgeService.start(appCtx, keepAlive24x7 = VenomBridgeService.getSavedKeepAlive(appCtx))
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
                VenomBridgeService.stop(appCtx)
                runCatching { deleteTreeSafe(getRootfsDir(appCtx)) }
                runCatching { File(appCtx.cacheDir, "venom_linux_rootfs.tar.gz").delete() }
            }
            refreshState(appCtx)
        }
    }

    private fun deleteTreeSafe(dir: File) {
        if (!dir.exists() && !Files.isSymbolicLink(dir.toPath())) return
        val path = dir.toPath()
        if (Files.isSymbolicLink(path) || !dir.isDirectory) {
            runCatching { Files.deleteIfExists(path) }
            return
        }
        dir.listFiles()?.forEach { child -> deleteTreeSafe(child) }
        runCatching { Files.deleteIfExists(path) }
    }

    /**
     * Full POSIX + PAX tar.gz extractor with canonical path-traversal guard, symlinks ('2'),
     * hardlinks ('1'), GNU LongName/LongLink ('L'/'K'), and PAX ('x') path/linkpath support.
     */
    private fun extractTarGzSafe(tarGz: File, destDir: File, onProgress: (Int) -> Unit = {}): Int {
        val canonicalDestFile = destDir.canonicalFile
        val canonicalDestPath = canonicalDestFile.toPath().normalize()
        val deferredHardlinks = mutableListOf<Pair<File, File>>()
        var pendingLongName: String? = null
        var pendingLongLink: String? = null
        var paxPath: String? = null
        var paxLinkPath: String? = null
        var extractedCount = 0

        GZIPInputStream(BufferedInputStream(FileInputStream(tarGz), 65536)).use { gis ->
            val header = ByteArray(512)
            while (true) {
                val read = readFully(gis, header)
                if (read < 512) break
                if (header.all { it == 0.toByte() }) break

                val rawName = parseNullTerminated(header, 0, 100)
                val prefix = parseNullTerminated(header, 345, 155)
                val baseName = if (prefix.isNotBlank()) "$prefix/$rawName" else rawName
                val rawLink = parseNullTerminated(header, 157, 100)
                val mode = parseOctal(header, 100, 8)
                val size = parseOctal(header, 124, 12)
                val typeFlag = header[156].toInt().toChar()

                // GNU LongName ('L') & LongLink ('K')
                if (typeFlag == 'L' || typeFlag == 'K') {
                    val data = readExactBytes(gis, size)
                    val pad = (512L - (size % 512L)) % 512L
                    if (pad > 0L) skipFully(gis, pad)
                    val str = String(data, Charsets.UTF_8).trimEnd('\u0000', '\n')
                    if (typeFlag == 'L') pendingLongName = str else pendingLongLink = str
                    continue
                }

                // PAX extended header ('x') — parse path= and linkpath= (used by docker export!)
                if (typeFlag == 'x') {
                    val data = readExactBytes(gis, size)
                    val pad = (512L - (size % 512L)) % 512L
                    if (pad > 0L) skipFully(gis, pad)
                    val paxText = String(data, Charsets.UTF_8)
                    paxText.lines().forEach { line ->
                        val sp = line.indexOf(' ')
                        if (sp > 0 && sp < line.length - 1) {
                            val kv = line.substring(sp + 1)
                            when {
                                kv.startsWith("path=") -> paxPath = kv.removePrefix("path=")
                                kv.startsWith("linkpath=") -> paxLinkPath = kv.removePrefix("linkpath=")
                            }
                        }
                    }
                    continue
                }

                // PAX global header ('g') — skip safely
                if (typeFlag == 'g') {
                    val padded = ((size + 511L) / 512L) * 512L
                    if (padded > 0L) skipFully(gis, padded)
                    continue
                }

                val fullName = (paxPath ?: pendingLongName ?: baseName).trimStart('/').removePrefix("./")
                val linkTarget = (paxLinkPath ?: pendingLongLink ?: rawLink)
                pendingLongName = null
                pendingLongLink = null
                paxPath = null
                paxLinkPath = null

                if (fullName.isNotBlank() && fullName != ".") {
                    val outFile = File(canonicalDestFile, fullName)
                    val outPath = outFile.toPath().normalize()
                    if (!outPath.startsWith(canonicalDestPath)) {
                        val padded = ((size + 511L) / 512L) * 512L
                        if (padded > 0L) skipFully(gis, padded)
                        continue
                    }

                    when (typeFlag) {
                        '5' -> {
                            outFile.mkdirs()
                            extractedCount++
                        }
                        '2' -> {
                            // POSIX Symlink (critical for /bin, /lib, node, libc, ld-linux, agy)
                            outFile.parentFile?.mkdirs()
                            runCatching { Files.deleteIfExists(outFile.toPath()) }
                            runCatching { Os.symlink(linkTarget, outFile.absolutePath) }
                            extractedCount++
                        }
                        '1' -> {
                            // POSIX Hardlink (defer until target exists)
                            val targetClean = linkTarget.trimStart('/').removePrefix("./")
                            if (targetClean.isNotBlank()) {
                                val targetFile = File(canonicalDestFile, targetClean)
                                if (targetFile.exists()) {
                                    outFile.parentFile?.mkdirs()
                                    runCatching { Files.deleteIfExists(outFile.toPath()) }
                                    runCatching { Os.link(targetFile.absolutePath, outFile.absolutePath) }
                                        .onFailure { runCatching { targetFile.copyTo(outFile, overwrite = true) } }
                                } else {
                                    deferredHardlinks.add(outFile to targetFile)
                                }
                            }
                            extractedCount++
                        }
                        '0', '\u0000' -> {
                            outFile.parentFile?.mkdirs()
                            runCatching { Files.deleteIfExists(outFile.toPath()) }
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
                            extractedCount++
                            if (extractedCount % 250 == 0) onProgress(extractedCount)
                            val pad = (512L - (size % 512L)) % 512L
                            if (pad > 0L) skipFully(gis, pad)
                            continue
                        }
                    }
                    if (extractedCount % 250 == 0) onProgress(extractedCount)
                }
                val padded = ((size + 511L) / 512L) * 512L
                if (padded > 0L) skipFully(gis, padded)
            }
        }

        // Resolve deferred hardlinks
        deferredHardlinks.forEach { (linkFile, targetFile) ->
            if (targetFile.exists()) {
                linkFile.parentFile?.mkdirs()
                runCatching { Files.deleteIfExists(linkFile.toPath()) }
                runCatching { Os.link(targetFile.absolutePath, linkFile.absolutePath) }
                    .onFailure { runCatching { targetFile.copyTo(linkFile, overwrite = true) } }
            }
        }
        return extractedCount
    }

    private fun readExactBytes(inp: java.io.InputStream, size: Long): ByteArray {
        val len = size.coerceIn(0L, 65536L).toInt()
        val buf = ByteArray(len)
        readFully(inp, buf)
        if (size > len) skipFully(inp, size - len)
        return buf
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
        fun walk(f: File) {
            val p = f.toPath()
            if (Files.isSymbolicLink(p)) return
            if (f.isDirectory) {
                f.listFiles()?.forEach { walk(it) }
            } else if (f.isFile) {
                total += f.length()
            }
        }
        runCatching { walk(dir) }
        return total
    }
}
