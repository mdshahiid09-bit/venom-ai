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
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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

enum class DeepScanStage(val order: Int, val label: String) {
    HEALTH_CHECK(0, "Health Check"),
    FILE_DISCOVERY(1, "File Scan"),
    PARTIAL_HASH(2, "Partial Hash"),
    FULL_SHA256(3, "SHA-256 Verify"),
    JUNK_AND_BREAKDOWN(4, "APKs & Large"),
    COMPLETED(5, "Final Score")
}

data class DeepScanStageEvent(
    val stage: DeepScanStage,
    val summary: String,
    val progressPct: Int,
    val metricsSnapshot: String,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class HealthGrade(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    NEEDS_ATTENTION("Needs Attention"),
    CRITICAL("Critical")
}

data class PhoneHealthScoreBreakdown(
    val score: Int,
    val grade: HealthGrade,
    val topFindings: List<String>
)

/**
 * Pure-Kotlin non-overlapping voice narration coalescer for Gemini Live stage updates.
 * Guarantees at most one pending milestone — never queues overlapping prompts while AI speaks.
 */
class DeepScanNarrationCoalescer {
    @Volatile
    private var pendingLatest: DeepScanStageEvent? = null

    @Synchronized
    fun submit(
        event: DeepScanStageEvent,
        isSpeaking: Boolean,
        isMuted: Boolean
    ): DeepScanStageEvent? {
        if (isMuted) {
            pendingLatest = null
            return null
        }
        if (isSpeaking) {
            pendingLatest = event
            return null
        }
        pendingLatest = null
        return event
    }

    @Synchronized
    fun drainPendingIfIdle(
        isSpeaking: Boolean,
        isMuted: Boolean
    ): DeepScanStageEvent? {
        if (isMuted || isSpeaking) return null
        val next = pendingLatest
        pendingLatest = null
        return next
    }

    @Synchronized
    fun clear() {
        pendingLatest = null
    }

    companion object {
        fun buildDynamicNarrationPrompt(event: DeepScanStageEvent): String {
            return "Live phone diagnostic milestone [${event.stage.label}, ${event.progressPct}%]: " +
                "${event.summary}. Exact metrics: ${event.metricsSnapshot}. " +
                "Speak ONE brief, natural, real-time status update right now in the user's active language (Hinglish female voice if Hinglish) — " +
                "mention exact live numbers naturally without robotic filler, max 1-2 short sentences."
        }
    }
}

data class DeepScanProgress(
    val isRunning: Boolean = false,
    val progressPct: Int = 0,
    val currentStep: String = "Idle",
    val activeStage: DeepScanStage = DeepScanStage.HEALTH_CHECK,
    val completedStages: Set<DeepScanStage> = emptySet(),
    val activeFolderTicker: String = "",
    val liveCategories: List<StorageCategorySummary> = emptyList(),
    val batteryTempC: Float = 0f,
    val narrationMuted: Boolean = false,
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
    val criticalAlert: CriticalAlert?,
    val healthScore: PhoneHealthScoreBreakdown? = null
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
            if (healthScore != null) {
                append("Health Score: ${healthScore.score}/100 (${healthScore.grade.label}). ")
                if (healthScore.topFindings.isNotEmpty()) {
                    append("Top findings: ${healthScore.topFindings.joinToString(" | ")}. ")
                }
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

    private val _lastHealthFlow = MutableStateFlow<DeviceHealthSnapshot?>(null)
    val lastHealthFlow: StateFlow<DeviceHealthSnapshot?> = _lastHealthFlow.asStateFlow()

    private val _stageEvents = MutableSharedFlow<DeepScanStageEvent>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val stageEvents: SharedFlow<DeepScanStageEvent> = _stageEvents.asSharedFlow()

    @Volatile
    private var cancelRequested = false

    fun requestCancel() {
        cancelRequested = true
    }

    fun setNarrationMuted(muted: Boolean) {
        _progressFlow.value = _progressFlow.value.copy(narrationMuted = muted)
    }

    private fun emitStage(
        stage: DeepScanStage,
        summary: String,
        progressPct: Int,
        metricsSnapshot: String
    ) {
        _stageEvents.tryEmit(
            DeepScanStageEvent(
                stage = stage,
                summary = summary,
                progressPct = progressPct.coerceIn(0, 100),
                metricsSnapshot = metricsSnapshot
            )
        )
    }

    /**
     * Pure-Kotlin deterministic 0-100 Phone Health Score from real report metrics only.
     * Zero fake/demo values; returns top 3 real actionable findings sorted by severity.
     */
    fun computeHealthScore(report: DeepScanReport): PhoneHealthScoreBreakdown {
        var score = 100
        val weightedFindings = mutableListOf<Pair<Int, String>>() // (severityPenalty, message)
        val h = report.health

        // 1. Storage free %
        when {
            h.storageFreePct < 5f -> {
                score -= 35
                weightedFindings += 35 to "Storage critically low (${String.format(Locale.US, "%.1f", h.storageFreePct)}% free)"
            }
            h.storageFreePct < 10f -> {
                score -= 22
                weightedFindings += 22 to "Storage running low (${String.format(Locale.US, "%.1f", h.storageFreePct)}% free)"
            }
            h.storageFreePct < 15f -> {
                score -= 10
                weightedFindings += 10 to "Storage getting tight (${String.format(Locale.US, "%.1f", h.storageFreePct)}% free)"
            }
        }

        // 2. Thermal / battery temp °C
        when {
            h.batteryTempC >= 45f -> {
                score -= 30
                weightedFindings += 30 to "Battery temperature critical (${String.format(Locale.US, "%.1f", h.batteryTempC)}°C)"
            }
            h.batteryTempC >= 42f -> {
                score -= 18
                weightedFindings += 18 to "Phone running hot (${String.format(Locale.US, "%.1f", h.batteryTempC)}°C)"
            }
            h.batteryTempC >= 40f -> {
                score -= 8
                weightedFindings += 8 to "Battery slightly warm (${String.format(Locale.US, "%.1f", h.batteryTempC)}°C)"
            }
        }

        // 3. Battery health state
        when (h.batteryHealth) {
            "Overheat", "Dead" -> {
                score -= 20
                weightedFindings += 20 to "Battery health warning: ${h.batteryHealth}"
            }
            "Over Voltage" -> {
                score -= 12
                weightedFindings += 12 to "Battery reported over-voltage"
            }
        }

        // 4. RAM load %
        when {
            h.ramUsedPct >= 92 -> {
                score -= 18
                weightedFindings += 18 to "RAM load very high (${h.ramUsedPct}% used)"
            }
            h.ramUsedPct >= 85 -> {
                score -= 10
                weightedFindings += 10 to "RAM load elevated (${h.ramUsedPct}% used)"
            }
        }

        // 5. Duplicate waste
        val wastedMb = report.totalWastedBytes / (1024.0 * 1024.0)
        when {
            wastedMb >= 500.0 -> {
                score -= 15
                weightedFindings += 15 to "${report.duplicateGroups.size} duplicate groups wasting ${String.format(Locale.US, "%.0f", wastedMb)} MB"
            }
            wastedMb >= 100.0 -> {
                score -= 8
                weightedFindings += 8 to "${report.duplicateGroups.size} duplicate groups wasting ${String.format(Locale.US, "%.0f", wastedMb)} MB"
            }
            wastedMb >= 25.0 -> {
                score -= 4
                weightedFindings += 4 to "${report.duplicateGroups.size} duplicate groups wasting ${String.format(Locale.US, "%.0f", wastedMb)} MB"
            }
        }

        // 6. Leftover APKs
        when {
            report.leftoverApks.size >= 5 -> {
                score -= 8
                weightedFindings += 8 to "${report.leftoverApks.size} leftover APK installer files found"
            }
            report.leftoverApks.size >= 2 -> {
                score -= 4
                weightedFindings += 4 to "${report.leftoverApks.size} leftover APK files can be reviewed"
            }
        }

        val clamped = score.coerceIn(0, 100)
        val grade = when {
            clamped >= 85 -> HealthGrade.EXCELLENT
            clamped >= 70 -> HealthGrade.GOOD
            clamped >= 45 -> HealthGrade.NEEDS_ATTENTION
            else -> HealthGrade.CRITICAL
        }
        val topFindings = weightedFindings
            .sortedByDescending { it.first }
            .map { it.second }
            .take(3)
            .ifEmpty {
                listOf("Battery, storage, and RAM look healthy right now.")
            }
        return PhoneHealthScoreBreakdown(
            score = clamped,
            grade = grade,
            topFindings = topFindings
        )
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    private val scanScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )
    @Volatile
    private var activeScanJob: kotlinx.coroutines.Job? = null

    /**
     * Non-blocking Deep Phone Scan launcher (PR 5.4).
     * Returns immediately (<20ms) so Gemini Live receives sendToolResponses right away
     * and can greet the user + speak every live stageEvents milestone in real time.
     */
    fun startDeepScanAsync(context: Context): Boolean {
        val existing = activeScanJob
        if (existing != null && existing.isActive) return false
        val appCtx = context.applicationContext
        activeScanJob = scanScope.launch {
            runCatching { runDeepScan(appCtx) }
        }
        return true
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
            val mutedKeep = _progressFlow.value.narrationMuted
            _progressFlow.value = DeepScanProgress(
                isRunning = true,
                progressPct = 5,
                currentStep = "Collecting device & network health...",
                activeStage = DeepScanStage.HEALTH_CHECK,
                completedStages = emptySet(),
                narrationMuted = mutedKeep
            )
            val health = collectDeviceHealth(context)
            _lastHealthFlow.value = health
            coroutineContext.ensureActive()
            if (cancelRequested) throw CancellationException("User cancelled deep scan")

            val doneHealth = setOf(DeepScanStage.HEALTH_CHECK)
            _progressFlow.value = _progressFlow.value.copy(
                progressPct = 15,
                currentStep = "Hardware & network health collected",
                activeStage = DeepScanStage.HEALTH_CHECK,
                completedStages = doneHealth,
                batteryTempC = health.batteryTempC
            )
            emitStage(
                stage = DeepScanStage.HEALTH_CHECK,
                summary = "Hardware & network health collected",
                progressPct = 15,
                metricsSnapshot = "Battery ${health.batteryPct}% (${String.format(Locale.US, "%.1f", health.batteryTempC)}°C), RAM ${health.ramUsedPct}%, Free ${String.format(Locale.US, "%.1f", health.storageFreePct)}%, Net ${health.networkType}${health.tcpPingMs?.let { " ${it}ms" } ?: ""}"
            )

            _progressFlow.value = _progressFlow.value.copy(
                progressPct = 18,
                currentStep = "Scanning accessible files...",
                activeStage = DeepScanStage.FILE_DISCOVERY,
                completedStages = doneHealth,
                batteryTempC = health.batteryTempC
            )

            val collectedFiles = mutableListOf<File>()
            val emptyFolders = mutableListOf<String>()
            var lastFolderEmitMs = 0L

            if (allAccess) {
                val root = Environment.getExternalStorageDirectory()
                walkAccessibleStorage(
                    root = root,
                    collectedFiles = collectedFiles,
                    emptyFolders = emptyFolders,
                    onFileCount = { count, activePath ->
                        val now = System.currentTimeMillis()
                        if (count < 200 || now - lastFolderEmitMs >= 180L) {
                            lastFolderEmitMs = now
                            val liveCats = if (count % 400 == 0 || count <= 100) categorizeFiles(collectedFiles) else _progressFlow.value.liveCategories
                            _progressFlow.value = _progressFlow.value.copy(
                                filesScanned = count,
                                activeFolderTicker = activePath,
                                liveCategories = liveCats,
                                progressPct = (18 + (count.coerceAtMost(10_000) * 32 / 10_000)).coerceAtMost(50),
                                currentStep = "Scanning files ($count)..."
                            )
                        }
                    }
                )
            } else {
                collectFromMediaStore(context, collectedFiles)
                _progressFlow.value = _progressFlow.value.copy(
                    filesScanned = collectedFiles.size,
                    activeFolderTicker = "MediaStore Index",
                    liveCategories = categorizeFiles(collectedFiles),
                    progressPct = 45,
                    currentStep = "Indexed ${collectedFiles.size} media files..."
                )
            }

            if (cancelRequested) throw CancellationException("User cancelled deep scan")

            val doneDiscovery = doneHealth + DeepScanStage.FILE_DISCOVERY
            val discoveredCats = categorizeFiles(collectedFiles)
            emitStage(
                stage = DeepScanStage.FILE_DISCOVERY,
                summary = "Indexed ${collectedFiles.size} accessible files",
                progressPct = 52,
                metricsSnapshot = "Files=${collectedFiles.size}, TopCategory=${discoveredCats.firstOrNull()?.category ?: "None"}, EmptyFolders=${emptyFolders.size}"
            )

            _progressFlow.value = _progressFlow.value.copy(
                progressPct = 55,
                currentStep = "Checking file sizes (${collectedFiles.size})...",
                activeStage = DeepScanStage.PARTIAL_HASH,
                completedStages = doneDiscovery,
                liveCategories = discoveredCats
            )
            var emittedPartialMilestone = false
            var emittedFullMilestone = false
            val dupResult = StreamingDuplicateFinder.findDuplicatesWithStats(
                files = collectedFiles,
                isCancelled = { cancelRequested },
                onStageProgress = { pct, step, groups, wasted, skipped ->
                    val stageNow = when {
                        pct < 75 -> DeepScanStage.PARTIAL_HASH
                        else -> DeepScanStage.FULL_SHA256
                    }
                    val completedNow = if (stageNow == DeepScanStage.FULL_SHA256) {
                        doneDiscovery + DeepScanStage.PARTIAL_HASH
                    } else {
                        doneDiscovery
                    }
                    if (!emittedPartialMilestone && pct >= 62) {
                        emittedPartialMilestone = true
                        emitStage(
                            stage = DeepScanStage.PARTIAL_HASH,
                            summary = "Comparing candidate duplicate signatures",
                            progressPct = pct,
                            metricsSnapshot = "Step=$step, Skipped=$skipped"
                        )
                    }
                    if (!emittedFullMilestone && pct >= 76) {
                        emittedFullMilestone = true
                        emitStage(
                            stage = DeepScanStage.FULL_SHA256,
                            summary = "Confirming exact duplicate files with SHA-256",
                            progressPct = pct,
                            metricsSnapshot = "GroupsSoFar=$groups, Wasted=${DeepScanSelectionHelper.formatBytesHuman(wasted)}"
                        )
                    }
                    _progressFlow.value = _progressFlow.value.copy(
                        progressPct = pct,
                        currentStep = step,
                        activeStage = stageNow,
                        completedStages = completedNow,
                        duplicatesFound = groups,
                        wastedBytesFound = wasted,
                        skippedFilesCount = skipped
                    )
                }
            )
            val duplicateGroups = dupResult.groups

            if (cancelRequested) throw CancellationException("User cancelled deep scan")

            val doneSha = doneDiscovery + DeepScanStage.PARTIAL_HASH + DeepScanStage.FULL_SHA256
            _progressFlow.value = _progressFlow.value.copy(
                progressPct = 92,
                currentStep = "Building report & storage breakdown...",
                activeStage = DeepScanStage.JUNK_AND_BREAKDOWN,
                completedStages = doneSha
            )

            val totalBytes = collectedFiles.sumOf { runCatching { it.length() }.getOrDefault(0L) }
            val largeFiles = collectedFiles
                .filter { runCatching { it.length() >= LARGE_FILE_THRESHOLD_BYTES }.getOrDefault(false) }
                .sortedByDescending { runCatching { it.length() }.getOrDefault(0L) }
                .take(40)
                .map { f ->
                    ScannedFileEntry(
                        name = f.name,
                        path = f.absolutePath,
                        sizeBytes = runCatching { f.length() }.getOrDefault(0L),
                        lastModifiedMs = runCatching { f.lastModified() }.getOrDefault(0L),
                        isProtected = HomeGuardianPolicy.isProtectedPath(f.absolutePath)
                    )
                }

            val leftoverApks = collectedFiles
                .filter { it.extension.equals("apk", ignoreCase = true) }
                .sortedByDescending { runCatching { it.length() }.getOrDefault(0L) }
                .take(40)
                .map { f ->
                    ScannedFileEntry(
                        name = f.name,
                        path = f.absolutePath,
                        sizeBytes = runCatching { f.length() }.getOrDefault(0L),
                        lastModifiedMs = runCatching { f.lastModified() }.getOrDefault(0L),
                        isProtected = HomeGuardianPolicy.isProtectedPath(f.absolutePath)
                    )
                }

            val categories = discoveredCats
            val totalWasted = duplicateGroups.sumOf { it.wastedBytes }
            val criticalAlert = HomeGuardianPolicy.evaluateCriticalAlert(
                tempC = health.batteryTempC,
                storageFreePct = health.storageFreePct,
                batteryPct = health.batteryPct,
                isCharging = health.isCharging
            )

            emitStage(
                stage = DeepScanStage.JUNK_AND_BREAKDOWN,
                summary = "Analyzed large files, APKs & storage categories",
                progressPct = 95,
                metricsSnapshot = "Large>=50MB=${largeFiles.size}, LeftoverAPKs=${leftoverApks.size}, EmptyFolders=${emptyFolders.size}, Dupes=${duplicateGroups.size}"
            )

            val baseReport = DeepScanReport(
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
            val scoreBreakdown = computeHealthScore(baseReport)
            val report = baseReport.copy(healthScore = scoreBreakdown)

            _lastReportFlow.value = report
            _progressFlow.value = DeepScanProgress(
                isRunning = false,
                progressPct = 100,
                currentStep = "Scan Complete — ${scoreBreakdown.score}/100 (${scoreBreakdown.grade.label})",
                activeStage = DeepScanStage.COMPLETED,
                completedStages = DeepScanStage.entries.toSet(),
                liveCategories = categories,
                batteryTempC = health.batteryTempC,
                narrationMuted = mutedKeep,
                filesScanned = collectedFiles.size,
                skippedFilesCount = dupResult.skippedFilesCount,
                duplicatesFound = duplicateGroups.size,
                wastedBytesFound = totalWasted
            )
            emitStage(
                stage = DeepScanStage.COMPLETED,
                summary = "Phone scan finished with Health Score ${scoreBreakdown.score}/100 (${scoreBreakdown.grade.label})",
                progressPct = 100,
                metricsSnapshot = "Score=${scoreBreakdown.score}/100, TopFindings=${scoreBreakdown.topFindings.joinToString("; ")}"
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
        onFileCount: (Int, String) -> Unit
    ) {
        val stack = ArrayDeque<File>()
        stack.add(root)
        var lastDirLabel = root.name.ifBlank { "Storage" }
        while (stack.isNotEmpty() && collectedFiles.size < MAX_WALK_FILES && !cancelRequested) {
            val dir = stack.removeLast()
            val norm = HomeGuardianPolicy.normalizePath(dir.absolutePath)
            // Skip Android/data and Android/obb honestly (Scoped Storage restricted on Android 13/14+)
            if (norm.endsWith("/android/data") || norm.endsWith("/android/obb")) continue
            lastDirLabel = dir.absolutePath.removePrefix(root.absolutePath).ifBlank { "/" }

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
                    if (collectedFiles.size % 50 == 0) {
                        onFileCount(collectedFiles.size, lastDirLabel)
                    }
                }
            }
        }
        onFileCount(collectedFiles.size, lastDirLabel)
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
