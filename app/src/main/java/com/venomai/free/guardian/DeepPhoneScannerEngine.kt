package com.venomai.free.guardian

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.io.FileInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val paths: List<String>
) {
    val wastedBytes: Long get() = sizeBytes * (paths.size - 1).coerceAtLeast(0)
    val wastedMb: Double get() = wastedBytes / (1024.0 * 1024.0)
}

data class ScannedFileEntry(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val isProtected: Boolean
)

data class StorageCategorySummary(
    val category: String,
    val fileCount: Int,
    val totalBytes: Long
)

data class DeepScanProgress(
    val isRunning: Boolean = false,
    val progressPct: Int = 0,
    val currentStep: String = "Idle",
    val filesScanned: Int = 0,
    val skippedFilesCount: Int = 0,
    val duplicatesFound: Int = 0,
    val wastedBytesFound: Long = 0L,
    val cancelled: Boolean = false,
    val error: String? = null
)

data class DeviceHealthSnapshot(
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val batteryPct: Int,
    val batteryTempC: Float,
    val batteryVoltageMv: Int,
    val batteryHealth: String,
    val isCharging: Boolean,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val ramUsedPct: Int,
    val storageUsedBytes: Long,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long,
    val storageFreePct: Float,
    val networkType: String,
    val tcpPingMs: Long?,
    val userAppsCount: Int,
    val systemAppsCount: Int
)

data class DeepScanReport(
    val timestampMs: Long,
    val allFilesAccessGranted: Boolean,
    val scanMode: String,
    val scopedStorageNote: String,
    val totalFilesScanned: Int,
    val skippedFilesCount: Int = 0,
    val totalBytesScanned: Long,
    val duplicateGroups: List<DuplicateGroup>,
    val totalWastedBytes: Long,
    val largeFiles: List<ScannedFileEntry>,
    val leftoverApks: List<ScannedFileEntry>,
    val emptyFolders: List<String>,
    val categoryBreakdown: List<StorageCategorySummary>,
    val health: DeviceHealthSnapshot,
    val criticalAlert: CriticalAlert?
) {
    fun toCompactJsonSummary(): String {
        val wastedMb = "%.2f".format(Locale.US, totalWastedBytes / (1024.0 * 1024.0))
        val freeGb = "%.2f".format(Locale.US, health.storageFreeBytes / (1024.0 * 1024.0 * 1024.0))
        val totalGb = "%.2f".format(Locale.US, health.storageTotalBytes / (1024.0 * 1024.0 * 1024.0))
        val topDupes = duplicateGroups.take(5).joinToString("; ") { g ->
            val name = g.paths.firstOrNull()?.substringAfterLast('/') ?: "file"
            "$name x${g.paths.size} (${"%.1f".format(Locale.US, g.wastedMb)} MB wasted)"
        }
        val topLarge = largeFiles.take(5).joinToString("; ") { f ->
            "${f.name} (${"%.1f".format(Locale.US, f.sizeBytes / (1024.0 * 1024.0))} MB${if (f.isProtected) ", PROTECTED" else ""})"
        }
        return buildString {
            append("Deep Phone Scan COMPLETE (${scanMode}). ")
            append("Files scanned: $totalFilesScanned. ")
            if (skippedFilesCount > 0) append("Skipped unreadable files: $skippedFilesCount. ")
            append("Duplicate groups: ${duplicateGroups.size} (${wastedMb} MB wasted). ")
            if (topDupes.isNotBlank()) append("Top duplicates: $topDupes. ")
            append("Large files (>=50MB): ${largeFiles.size}. ")
            if (topLarge.isNotBlank()) append("Top large: $topLarge. ")
            append("Leftover APKs: ${leftoverApks.size}. Empty folders: ${emptyFolders.size}. ")
            append("Storage: ${freeGb} GB free / ${totalGb} GB total (${"%.1f".format(Locale.US, health.storageFreePct)}% free). ")
            append("RAM: ${health.ramUsedMb} / ${health.ramTotalMb} MB (${health.ramUsedPct}%). ")
            append("Battery: ${health.batteryPct}% (${health.batteryHealth}, ${"%.1f".format(Locale.US, health.batteryTempC)}°C, ${health.batteryVoltageMv}mV, charging=${health.isCharging}). ")
            append("Network: ${health.networkType}, ping=${health.tcpPingMs?.let { "${it}ms" } ?: "unreachable"}. ")
            append("Apps: ${health.userAppsCount} user, ${health.systemAppsCount} system. ")
            append("Note: $scopedStorageNote. ")
            if (criticalAlert != null) {
                append("ALERT [${criticalAlert.title}]: ${criticalAlert.message}. ")
            }
            append("RULE: Do NOT auto-delete anything. Present findings honestly and wait for explicit user checkbox selection + confirmation.")
        }
    }
}

/**
 * Pure-Kotlin streaming duplicate file grouper (exact length -> 64KB head+tail partial hash -> full SHA-256).
 * Reusable across Android & JVM unit tests without Android framework dependencies.
 */
object StreamingDuplicateFinder {
    private const val PARTIAL_CHUNK_BYTES = 64 * 1024
    private const val FULL_HASH_BUFFER_BYTES = 64 * 1024
    private const val PROGRESS_MIN_INTERVAL_MS = 180L
    private const val PER_FILE_FULL_HASH_TIMEOUT_MS = 12_000L

    data class DuplicateScanResult(
        val groups: List<DuplicateGroup>,
        val skippedFilesCount: Int
    )

    private data class SizedFile(val file: File, val lengthBytes: Long)

    private fun readUpTo(input: FileInputStream, dest: ByteArray): Int {
        var total = 0
        while (total < dest.size) {
            val n = input.read(dest, total, dest.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun skipSafely(input: FileInputStream, bytesToSkip: Long): Boolean {
        var remaining = bytesToSkip
        var stalls = 0
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
                stalls = 0
            } else {
                val b = input.read()
                if (b < 0) return false
                remaining--
                stalls++
                if (stalls > 1024) return false
            }
        }
        return true
    }

    fun partialHash64Kb(file: File): String? {
        return runCatching {
            val len = file.length()
            if (len <= 0L) return null
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val headSize = minOf(len, PARTIAL_CHUNK_BYTES.toLong()).toInt()
                val headBuf = ByteArray(headSize)
                val headRead = readUpTo(input, headBuf)
                if (headRead <= 0) return null
                md.update(headBuf, 0, headRead)

                if (len > PARTIAL_CHUNK_BYTES.toLong() * 2L) {
                    val tailStart = len - PARTIAL_CHUNK_BYTES.toLong()
                    val toSkip = tailStart - headRead.toLong()
                    if (toSkip > 0L && skipSafely(input, toSkip)) {
                        val tailBuf = ByteArray(PARTIAL_CHUNK_BYTES)
                        val tailRead = readUpTo(input, tailBuf)
                        if (tailRead > 0) md.update(tailBuf, 0, tailRead)
                    }
                } else if (len > PARTIAL_CHUNK_BYTES.toLong()) {
                    val tailSize = (len - headRead.toLong()).toInt().coerceAtLeast(0)
                    if (tailSize > 0) {
                        val tailBuf = ByteArray(tailSize)
                        val tailRead = readUpTo(input, tailBuf)
                        if (tailRead > 0) md.update(tailBuf, 0, tailRead)
                    }
                }
            }
            md.digest().toHexString()
        }.getOrNull()
    }

    suspend fun fullSha256(
        file: File,
        isCancelled: () -> Boolean = { false },
        timeoutMs: Long = PER_FILE_FULL_HASH_TIMEOUT_MS
    ): String? {
        val deadlineMs = System.currentTimeMillis() + timeoutMs
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(FULL_HASH_BUFFER_BYTES)
            FileInputStream(file).buffered(FULL_HASH_BUFFER_BYTES).use { input ->
                var chunks = 0
                while (true) {
                    if (isCancelled() || System.currentTimeMillis() > deadlineMs) return null
                    coroutineContext.ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                    chunks++
                    if (chunks % 16 == 0) yield()
                }
            }
            md.digest().toHexString()
        }.getOrNull()
    }

    suspend fun findDuplicates(
        files: List<File>,
        isCancelled: () -> Boolean = { false },
        onProgress: ((checked: Int, total: Int, groups: Int, wasted: Long) -> Unit)? = null
    ): List<DuplicateGroup> = findDuplicatesWithStats(files, isCancelled, onProgress).groups

    suspend fun findDuplicatesWithStats(
        files: List<File>,
        isCancelled: () -> Boolean = { false },
        onProgress: ((checked: Int, total: Int, groups: Int, wasted: Long) -> Unit)? = null,
        onStageProgress: ((pct: Int, step: String, groups: Int, wasted: Long, skipped: Int) -> Unit)? = null
    ): DuplicateScanResult = withContext(Dispatchers.IO) {
        var skipped = 0
        var lastEmitMs = 0L
        val totalInput = files.size.coerceAtLeast(1)

        // Stage 0: Size-index files in a SINGLE stat pass with live progress (55% -> 62%)
        // (Fixes real-device 55% freeze caused by 3x un-yielded JNI stat() calls across 25K files)
        val bySize = HashMap<Long, MutableList<SizedFile>>()
        var indexed = 0
        for (f in files) {
            if (isCancelled()) throw CancellationException("Scan cancelled")
            coroutineContext.ensureActive()
            val len = runCatching {
                if (f.isFile) f.length() else -1L
            }.getOrDefault(-1L)
            if (len > 0L) {
                bySize.getOrPut(len) { mutableListOf() }.add(SizedFile(f, len))
            } else if (len < 0L) {
                skipped++
            }
            indexed++
            val now = System.currentTimeMillis()
            if (files.size <= 100 || indexed == files.size || now - lastEmitMs >= PROGRESS_MIN_INTERVAL_MS) {
                lastEmitMs = now
                val pct = 55 + ((indexed * 7) / totalInput).coerceIn(0, 7)
                onStageProgress?.invoke(pct, "Checking file sizes ($indexed/${files.size})...", 0, 0L, skipped)
            }
            if (indexed % 150 == 0) yield()
        }

        val sizeCandidates = bySize.values.filter { it.size >= 2 }.flatten()
        if (sizeCandidates.isEmpty()) {
            onStageProgress?.invoke(90, "No duplicate size candidates found", 0, 0L, skipped)
            return@withContext DuplicateScanResult(emptyList(), skipped)
        }

        val smallSet = sizeCandidates.size <= 50

        // Stage A: Partial 64KB head+tail hash (62% -> 75%)
        val byPartial = mutableMapOf<Pair<Long, String>, MutableList<SizedFile>>()
        var checked = 0
        for (sf in sizeCandidates) {
            if (isCancelled()) throw CancellationException("Scan cancelled")
            coroutineContext.ensureActive()
            val pHash = partialHash64Kb(sf.file)
            if (pHash != null) {
                byPartial.getOrPut(sf.lengthBytes to pHash) { mutableListOf() }.add(sf)
            } else {
                skipped++
            }
            checked++
            val now = System.currentTimeMillis()
            if (smallSet || checked == sizeCandidates.size || now - lastEmitMs >= PROGRESS_MIN_INTERVAL_MS) {
                lastEmitMs = now
                val pct = 62 + ((checked * 13) / sizeCandidates.size.coerceAtLeast(1)).coerceIn(0, 13)
                onProgress?.invoke(checked, sizeCandidates.size, 0, 0L)
                onStageProgress?.invoke(pct, "Quick-hashing files ($checked/${sizeCandidates.size})...", 0, 0L, skipped)
            }
            if (checked % 8 == 0) yield()
        }

        // Stage B: Full SHA-256 verification with per-file timeout guard (75% -> 90%)
        val partialCandidates = byPartial.values.filter { it.size >= 2 }.flatten()
        val byFull = mutableMapOf<String, MutableList<SizedFile>>()
        var fullChecked = 0
        val groups = mutableListOf<DuplicateGroup>()

        for (sf in partialCandidates) {
            if (isCancelled()) throw CancellationException("Scan cancelled")
            coroutineContext.ensureActive()
            val fHash = fullSha256(sf.file, isCancelled)
            if (fHash != null) {
                byFull.getOrPut(fHash) { mutableListOf() }.add(sf)
            } else {
                if (isCancelled()) throw CancellationException("Scan cancelled")
                skipped++
            }
            fullChecked++
            val now = System.currentTimeMillis()
            if (partialCandidates.size <= 50 || fullChecked == partialCandidates.size || now - lastEmitMs >= PROGRESS_MIN_INTERVAL_MS) {
                lastEmitMs = now
                val runningGroups = byFull.values.count { it.size >= 2 }
                val runningWasted = byFull.values.filter { it.size >= 2 }.sumOf { list ->
                    list.first().lengthBytes * (list.size - 1)
                }
                val pct = 75 + ((fullChecked * 15) / partialCandidates.size.coerceAtLeast(1)).coerceIn(0, 15)
                onProgress?.invoke(fullChecked, partialCandidates.size, runningGroups, runningWasted)
                onStageProgress?.invoke(pct, "Verifying SHA-256 ($fullChecked/${partialCandidates.size})...", runningGroups, runningWasted, skipped)
            }
            if (fullChecked % 4 == 0) yield()
        }

        byFull.forEach { (hash, matched) ->
            if (matched.size >= 2) {
                val sz = matched.first().lengthBytes
                if (sz > 0L) {
                    groups += DuplicateGroup(
                        sha256 = hash,
                        sizeBytes = sz,
                        paths = matched.map { it.file.absolutePath }.sorted()
                    )
                }
            }
        }
        onStageProgress?.invoke(90, "Duplicate check complete", groups.size, groups.sumOf { it.wastedBytes }, skipped)
        DuplicateScanResult(
            groups = groups.sortedByDescending { it.wastedBytes },
            skippedFilesCount = skipped
        )
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}

/**
 * Tool #94: Deep Phone Guardian Engine.
 * Performs 100% real, cancellation-safe storage, duplicate (SHA-256), junk/APK, hardware, network, and app scans.
 */
object DeepPhoneScannerEngine {
    private const val LARGE_FILE_THRESHOLD_BYTES = 50L * 1024L * 1024L
    private const val MAX_WALK_FILES = 25_000

    private val _progressFlow = MutableStateFlow(DeepScanProgress())
    val progressFlow: StateFlow<DeepScanProgress> = _progressFlow.asStateFlow()

    private val _lastReportFlow = MutableStateFlow<DeepScanReport?>(null)
    val lastReportFlow: StateFlow<DeepScanReport?> = _lastReportFlow.asStateFlow()

    @Volatile
    private var cancelRequested = false

    fun requestCancel() {
        cancelRequested = true
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    suspend fun runDeepScan(context: Context): DeepScanReport = withContext(Dispatchers.IO) {
        cancelRequested = false
        val allAccess = hasAllFilesAccess()
        val scanMode = if (allAccess) "Full Storage (All Files Access)" else "MediaStore Safe Fallback (No All Files Access)"
        val scopedNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (allAccess) {
                "Android 13/14+ Scoped Storage blocks direct reads inside Android/data and Android/obb."
            } else {
                "Grant 'All Files Access' in Settings for full duplicate & APK scan. Currently scanned via MediaStore."
            }
        } else {
            if (allAccess) "Full accessible storage scanned." else "Limited scan; grant storage permission for full results."
        }

        try {
            _progressFlow.value = DeepScanProgress(
                isRunning = true,
                progressPct = 5,
                currentStep = "Collecting device & network health..."
            )
            val health = collectDeviceHealth(context)
            coroutineContext.ensureActive()
            if (cancelRequested) throw CancellationException("User cancelled deep scan")

            _progressFlow.value = _progressFlow.value.copy(
                progressPct = 18,
                currentStep = "Scanning accessible files..."
            )

            val collectedFiles = mutableListOf<File>()
            val emptyFolders = mutableListOf<String>()

            if (allAccess) {
                val root = Environment.getExternalStorageDirectory()
                walkAccessibleStorage(
                    root = root,
                    collectedFiles = collectedFiles,
                    emptyFolders = emptyFolders,
                    onFileCount = { count ->
                        _progressFlow.value = _progressFlow.value.copy(
                            filesScanned = count,
                            progressPct = (18 + (count.coerceAtMost(10_000) * 32 / 10_000)).coerceAtMost(50),
                            currentStep = "Scanning files ($count)..."
                        )
                    }
                )
            } else {
                collectFromMediaStore(context, collectedFiles)
                _progressFlow.value = _progressFlow.value.copy(
                    filesScanned = collectedFiles.size,
                    progressPct = 45,
                    currentStep = "Indexed ${collectedFiles.size} media files..."
                )
            }

            if (cancelRequested) throw CancellationException("User cancelled deep scan")

            _progressFlow.value = _progressFlow.value.copy(
                progressPct = 55,
                currentStep = "Checking file sizes (${collectedFiles.size})..."
            )
            val dupResult = StreamingDuplicateFinder.findDuplicatesWithStats(
                files = collectedFiles,
                isCancelled = { cancelRequested },
                onStageProgress = { pct, step, groups, wasted, skipped ->
                    _progressFlow.value = _progressFlow.value.copy(
                        progressPct = pct,
                        currentStep = step,
                        duplicatesFound = groups,
                        wastedBytesFound = wasted,
                        skippedFilesCount = skipped
                    )
                }
            )
            val duplicateGroups = dupResult.groups

            if (cancelRequested) throw CancellationException("User cancelled deep scan")

            _progressFlow.value = _progressFlow.value.copy(
                progressPct = 92,
                currentStep = "Building report & storage breakdown..."
            )

            val totalBytes = collectedFiles.sumOf { it.length() }
            val largeFiles = collectedFiles
                .filter { it.length() >= LARGE_FILE_THRESHOLD_BYTES }
                .sortedByDescending { it.length() }
                .take(40)
                .map { f ->
                    ScannedFileEntry(
                        name = f.name,
                        path = f.absolutePath,
                        sizeBytes = f.length(),
                        lastModifiedMs = f.lastModified(),
                        isProtected = HomeGuardianPolicy.isProtectedPath(f.absolutePath)
                    )
                }

            val leftoverApks = collectedFiles
                .filter { it.extension.equals("apk", ignoreCase = true) }
                .sortedByDescending { it.length() }
                .take(40)
                .map { f ->
                    ScannedFileEntry(
                        name = f.name,
                        path = f.absolutePath,
                        sizeBytes = f.length(),
                        lastModifiedMs = f.lastModified(),
                        isProtected = HomeGuardianPolicy.isProtectedPath(f.absolutePath)
                    )
                }

            val categories = categorizeFiles(collectedFiles)
            val totalWasted = duplicateGroups.sumOf { it.wastedBytes }
            val criticalAlert = HomeGuardianPolicy.evaluateCriticalAlert(
                tempC = health.batteryTempC,
                storageFreePct = health.storageFreePct,
                batteryPct = health.batteryPct,
                isCharging = health.isCharging
            )

            val report = DeepScanReport(
                timestampMs = System.currentTimeMillis(),
                allFilesAccessGranted = allAccess,
                scanMode = scanMode,
                scopedStorageNote = scopedNote,
                totalFilesScanned = collectedFiles.size,
                skippedFilesCount = dupResult.skippedFilesCount,
                totalBytesScanned = totalBytes,
                duplicateGroups = duplicateGroups,
                totalWastedBytes = totalWasted,
                largeFiles = largeFiles,
                leftoverApks = leftoverApks,
                emptyFolders = emptyFolders.take(50),
                categoryBreakdown = categories,
                health = health,
                criticalAlert = criticalAlert
            )

            _lastReportFlow.value = report
            _progressFlow.value = DeepScanProgress(
                isRunning = false,
                progressPct = 100,
                currentStep = "Scan Complete",
                filesScanned = collectedFiles.size,
                skippedFilesCount = dupResult.skippedFilesCount,
                duplicatesFound = duplicateGroups.size,
                wastedBytesFound = totalWasted
            )
            report
        } catch (ce: CancellationException) {
            _progressFlow.value = _progressFlow.value.copy(
                isRunning = false,
                cancelled = true,
                currentStep = "Scan cancelled"
            )
            throw ce
        } catch (e: Throwable) {
            _progressFlow.value = _progressFlow.value.copy(
                isRunning = false,
                error = e.message ?: "Scan failed",
                currentStep = "Scan failed"
            )
            throw e
        }
    }

    private fun walkAccessibleStorage(
        root: File,
        collectedFiles: MutableList<File>,
        emptyFolders: MutableList<String>,
        onFileCount: (Int) -> Unit
    ) {
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty() && collectedFiles.size < MAX_WALK_FILES && !cancelRequested) {
            val dir = stack.removeLast()
            val norm = HomeGuardianPolicy.normalizePath(dir.absolutePath)
            // Skip Android/data and Android/obb honestly (Scoped Storage restricted on Android 13/14+)
            if (norm.endsWith("/android/data") || norm.endsWith("/android/obb")) continue

            val children = try {
                dir.listFiles()
            } catch (_: Throwable) {
                null
            } ?: continue

            if (children.isEmpty() && !HomeGuardianPolicy.isProtectedPath(dir.absolutePath)) {
                emptyFolders += dir.absolutePath
                continue
            }

            for (child in children) {
                if (cancelRequested || collectedFiles.size >= MAX_WALK_FILES) break
                if (child.isDirectory) {
                    if (!child.name.startsWith(".thumbnails", ignoreCase = true)) {
                        stack.add(child)
                    }
                } else if (child.isFile && child.canRead()) {
                    collectedFiles += child
                    if (collectedFiles.size % 100 == 0) {
                        onFileCount(collectedFiles.size)
                    }
                }
            }
        }
        onFileCount(collectedFiles.size)
    }

    private fun collectFromMediaStore(context: Context, out: MutableList<File>) {
        val uris = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Files.getContentUri("external")
        )
        val seen = HashSet<String>()
        val projection = arrayOf(MediaStore.MediaColumns.DATA)
        for (uri in uris) {
            runCatching {
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (idx < 0) return@use
                    while (cursor.moveToNext() && out.size < MAX_WALK_FILES && !cancelRequested) {
                        val path = cursor.getString(idx) ?: continue
                        if (!seen.add(path)) continue
                        val f = File(path)
                        if (f.isFile && f.canRead()) out += f
                    }
                }
            }
        }
    }

    private fun categorizeFiles(files: List<File>): List<StorageCategorySummary> {
        val buckets = linkedMapOf(
            "Photos" to mutableListOf<Long>(),
            "Videos" to mutableListOf<Long>(),
            "Audio" to mutableListOf<Long>(),
            "Documents" to mutableListOf<Long>(),
            "APKs" to mutableListOf<Long>(),
            "WhatsApp Media" to mutableListOf<Long>(),
            "Downloads" to mutableListOf<Long>(),
            "Other" to mutableListOf<Long>()
        )
        for (f in files) {
            val pathLower = f.absolutePath.lowercase(Locale.ROOT)
            val ext = f.extension.lowercase(Locale.ROOT)
            val key = when {
                pathLower.contains("/whatsapp/") -> "WhatsApp Media"
                ext == "apk" -> "APKs"
                ext in setOf("jpg", "jpeg", "png", "webp", "heic", "gif") -> "Photos"
                ext in setOf("mp4", "mkv", "mov", "avi", "3gp", "webm") -> "Videos"
                ext in setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus") -> "Audio"
                ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "json", "zip") -> "Documents"
                pathLower.contains("/download/") -> "Downloads"
                else -> "Other"
            }
            buckets[key]?.add(f.length())
        }
        return buckets.map { (k, sizes) ->
            StorageCategorySummary(k, sizes.size, sizes.sum())
        }.filter { it.fileCount > 0 }.sortedByDescending { it.totalBytes }
    }

    fun collectDeviceHealth(context: Context): DeviceHealthSnapshot {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f
        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val healthCode = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val batteryHealth = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val ramTotalMb = memInfo.totalMem / (1024L * 1024L)
        val ramAvailMb = memInfo.availMem / (1024L * 1024L)
        val ramUsedMb = (ramTotalMb - ramAvailMb).coerceAtLeast(0L)
        val ramUsedPct = if (ramTotalMb > 0) ((ramUsedMb * 100) / ramTotalMb).toInt() else 0

        val stat = StatFs(Environment.getDataDirectory().path)
        val storageTotal = stat.blockCountLong * stat.blockSizeLong
        val storageFree = stat.availableBlocksLong * stat.blockSizeLong
        val storageUsed = (storageTotal - storageFree).coerceAtLeast(0L)
        val storageFreePct = if (storageTotal > 0L) (storageFree * 100f) / storageTotal else 0f

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null
        val netType = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }

        val pingMs = if (netType != "Offline") measureTcpPingMs("8.8.8.8", 53, 1500) else null

        var userApps = 0
        var systemApps = 0
        runCatching {
            val pkgs = context.packageManager.getInstalledApplications(0)
            for (app in pkgs) {
                if ((app.flags and ApplicationInfo.FLAG_SYSTEM) != 0) systemApps++ else userApps++
            }
        }

        return DeviceHealthSnapshot(
            model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString(),
            sdkInt = Build.VERSION.SDK_INT,
            batteryPct = batteryPct,
            batteryTempC = tempC,
            batteryVoltageMv = voltageMv,
            batteryHealth = batteryHealth,
            isCharging = isCharging,
            ramUsedMb = ramUsedMb,
            ramTotalMb = ramTotalMb,
            ramUsedPct = ramUsedPct,
            storageUsedBytes = storageUsed,
            storageTotalBytes = storageTotal,
            storageFreeBytes = storageFree,
            storageFreePct = storageFreePct,
            networkType = netType,
            tcpPingMs = pingMs,
            userAppsCount = userApps,
            systemAppsCount = systemApps
        )
    }

    private fun measureTcpPingMs(host: String, port: Int, timeoutMs: Int): Long? {
        return runCatching {
            val start = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            (System.currentTimeMillis() - start).coerceAtLeast(1L)
        }.getOrNull()
    }
}
