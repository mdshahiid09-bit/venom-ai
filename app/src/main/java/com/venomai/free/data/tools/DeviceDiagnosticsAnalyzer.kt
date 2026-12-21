package com.venomai.free.data.tools

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.venomai.free.automation.ThermalCoolingEngine
import com.venomai.free.automation.ThermalGuardEvaluator
import com.venomai.free.automation.ThermalSeverity
import com.venomai.free.automation.ThermalSnapshot
import java.io.File
import java.util.Locale

data class StorageCategorySize(
    val label: String,
    val bytes: Long,
    val fileCount: Int
)

data class LargeFileItem(
    val name: String,
    val parentLabel: String,
    val bytes: Long
)

data class StorageAnalysisReport(
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val usedPct: Int,
    val freePct: Int,
    val lowStorage: Boolean,
    val allFilesAccessGranted: Boolean,
    val categories: List<StorageCategorySize>,
    val largestFiles: List<LargeFileItem>,
    val venomAppBytes: Long,
    val venomCacheBytes: Long,
    val scannedFiles: Int,
    val truncated: Boolean,
    val recommendations: List<String>
)

/**
 * Real, bounded Android temperature/thermal & storage breakdown analyzer.
 * - Zero fake numbers or placeholders.
 * - Honestly reports when Scoped Storage limits external folder visibility.
 * - Pure formatters & bounded scanner are unit-testable without an emulator.
 */
object DeviceDiagnosticsAnalyzer {

    private const val GB_DIV = 1024.0 * 1024.0 * 1024.0
    private const val MB_DIV = 1024.0 * 1024.0
    private const val MAX_SCAN_DEPTH = 4
    private const val MAX_SCAN_FILES = 2_000
    private const val SCAN_TIME_BUDGET_MS = 1_200L
    private const val LARGE_FILE_THRESHOLD_BYTES = 20L * 1024L * 1024L // 20 MB

    fun formatBytesHuman(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= (1024L * 1024L * 1024L) -> String.format(Locale.US, "%.2f GB", safe / GB_DIV)
            safe >= (1024L * 1024L) -> String.format(Locale.US, "%.1f MB", safe / MB_DIV)
            safe >= 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
            else -> "$safe B"
        }
    }

    fun hasExternalScanPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun buildStorageRecommendations(
        freePct: Int,
        freeBytes: Long,
        categories: List<StorageCategorySize>,
        venomCacheBytes: Long,
        allFilesAccessGranted: Boolean
    ): List<String> {
        val tips = mutableListOf<String>()
        val freeGb = freeBytes / GB_DIV
        if (freePct < 10 || freeGb < 2.0) {
            tips += "Free space is critically low (<10% or <2 GB); clear unused downloads/videos promptly"
        } else if (freePct < 20) {
            tips += "Storage is getting tight (${freePct}% free); review large media and Downloads"
        }
        val topCat = categories.maxByOrNull { it.bytes }
        if (topCat != null && topCat.bytes >= 200L * 1024L * 1024L) {
            tips += "Largest scanned category is ${topCat.label} (${formatBytesHuman(topCat.bytes)})"
        }
        if (venomCacheBytes >= 50L * 1024L * 1024L) {
            tips += "Venom AI cache is ${formatBytesHuman(venomCacheBytes)}; clearing cache frees space safely"
        }
        if (!allFilesAccessGranted) {
            tips += "Grant All Files Access in Permission Manager for full Downloads/DCIM/Videos breakdown"
        }
        if (tips.isEmpty()) {
            tips += "Storage health looks good (${freePct}% free)"
        }
        return tips
    }

    fun scanDirectoryBounded(
        dir: File,
        maxDepth: Int = MAX_SCAN_DEPTH,
        maxFiles: Int = MAX_SCAN_FILES,
        deadlineMs: Long = Long.MAX_VALUE,
        largeSink: MutableList<LargeFileItem>? = null,
        parentLabel: String = dir.name
    ): Triple<Long, Int, Boolean> {
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return Triple(0L, 0, false)
        var totalBytes = 0L
        var fileCount = 0
        var truncated = false
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.add(dir to 0)

        while (stack.isNotEmpty()) {
            if (fileCount >= maxFiles || System.currentTimeMillis() > deadlineMs) {
                truncated = true
                break
            }
            val (current, depth) = stack.removeLast()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (fileCount >= maxFiles || System.currentTimeMillis() > deadlineMs) {
                    truncated = true
                    break
                }
                val isSymLink = runCatching {
                    child.canonicalPath != child.absolutePath &&
                        child.parentFile?.canonicalPath?.let { p ->
                            child.canonicalPath != File(p, child.name).path
                        } == true
                }.getOrDefault(false)
                if (isSymLink) continue

                if (child.isDirectory) {
                    if (depth < maxDepth) stack.add(child to (depth + 1))
                } else if (child.isFile) {
                    val len = runCatching { child.length() }.getOrDefault(0L).coerceAtLeast(0L)
                    totalBytes += len
                    fileCount++
                    if (largeSink != null && len >= LARGE_FILE_THRESHOLD_BYTES) {
                        largeSink.add(LargeFileItem(child.name, parentLabel, len))
                    }
                }
            }
        }
        return Triple(totalBytes, fileCount, truncated)
    }

    fun analyzeDeviceStorage(context: Context): StorageAnalysisReport {
        val appCtx = context.applicationContext
        val dataDir = Environment.getDataDirectory()
        val stat = StatFs(dataDir.path)
        val totalBytes = stat.totalBytes.coerceAtLeast(1L)
        val freeBytes = stat.availableBytes.coerceAtLeast(0L)
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
        val usedPct = ((usedBytes * 100.0) / totalBytes).toInt().coerceIn(0, 100)
        val freePct = ((freeBytes * 100.0) / totalBytes).toInt().coerceIn(0, 100)
        val lowStorage = freePct < 10 || (freeBytes / GB_DIV) < 2.0

        val deadlineMs = System.currentTimeMillis() + SCAN_TIME_BUDGET_MS
        var remainingBudget = MAX_SCAN_FILES
        var totalScanned = 0
        var truncated = false
        val largeFiles = mutableListOf<LargeFileItem>()

        fun scanBucket(dirs: List<File>, label: String): StorageCategorySize {
            var b = 0L
            var c = 0
            for (d in dirs) {
                if (remainingBudget <= 0 || System.currentTimeMillis() > deadlineMs) {
                    truncated = true
                    break
                }
                val (sz, cnt, hit) = scanDirectoryBounded(
                    dir = d,
                    maxDepth = MAX_SCAN_DEPTH,
                    maxFiles = remainingBudget,
                    deadlineMs = deadlineMs,
                    largeSink = largeFiles,
                    parentLabel = label
                )
                b += sz
                c += cnt
                totalScanned += cnt
                remainingBudget = (remainingBudget - cnt).coerceAtLeast(0)
                if (hit) truncated = true
            }
            return StorageCategorySize(label, b, c)
        }

        val venomFilesBytes = scanBucket(listOf(appCtx.filesDir), "Venom Data").bytes
        val cacheDirs = listOfNotNull(appCtx.cacheDir, appCtx.externalCacheDir)
        val venomCacheBytes = scanBucket(cacheDirs, "Venom Cache").bytes

        val allFilesGranted = hasExternalScanPermission(appCtx)
        val categories = mutableListOf<StorageCategorySize>()
        if (allFilesGranted) {
            val extRoot = Environment.getExternalStorageDirectory()
            val buckets = listOf(
                "Downloads" to listOf(File(extRoot, Environment.DIRECTORY_DOWNLOADS)),
                "Photos" to listOf(
                    File(extRoot, Environment.DIRECTORY_DCIM),
                    File(extRoot, Environment.DIRECTORY_PICTURES)
                ),
                "Videos" to listOf(File(extRoot, Environment.DIRECTORY_MOVIES)),
                "Audio" to listOf(
                    File(extRoot, Environment.DIRECTORY_MUSIC),
                    File(extRoot, Environment.DIRECTORY_PODCASTS),
                    File(extRoot, Environment.DIRECTORY_ALARMS)
                ),
                "Documents" to listOf(File(extRoot, Environment.DIRECTORY_DOCUMENTS))
            )
            for ((label, dirs) in buckets) {
                categories += scanBucket(dirs, label)
            }
        }

        val topLarge = largeFiles.sortedByDescending { it.bytes }.take(3)
        val recommendations = buildStorageRecommendations(
            freePct = freePct,
            freeBytes = freeBytes,
            categories = categories,
            venomCacheBytes = venomCacheBytes,
            allFilesAccessGranted = allFilesGranted
        )

        return StorageAnalysisReport(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            freeBytes = freeBytes,
            usedPct = usedPct,
            freePct = freePct,
            lowStorage = lowStorage,
            allFilesAccessGranted = allFilesGranted,
            categories = categories.sortedByDescending { it.bytes },
            largestFiles = topLarge,
            venomAppBytes = venomFilesBytes + venomCacheBytes,
            venomCacheBytes = venomCacheBytes,
            scannedFiles = totalScanned,
            truncated = truncated,
            recommendations = recommendations
        )
    }

    fun formatStorageReportText(report: StorageAnalysisReport): String = buildString {
        val flag = if (report.lowStorage) " [LOW STORAGE WARNING]" else ""
        append(
            "Internal Storage: ${formatBytesHuman(report.freeBytes)} free of ${formatBytesHuman(report.totalBytes)} " +
                "(${formatBytesHuman(report.usedBytes)} used, ${report.usedPct}% used / ${report.freePct}% free)$flag"
        )
        append(" | Venom AI App: ${formatBytesHuman(report.venomAppBytes)} (cache ${formatBytesHuman(report.venomCacheBytes)})")
        if (report.allFilesAccessGranted) {
            if (report.categories.isNotEmpty()) {
                val catStr = report.categories.joinToString(", ") {
                    "${it.label}: ${formatBytesHuman(it.bytes)} (${it.fileCount} files)"
                }
                append(" | Breakdown: $catStr")
            }
            if (report.largestFiles.isNotEmpty()) {
                val largeStr = report.largestFiles.joinToString(", ") {
                    "${it.name} (${formatBytesHuman(it.bytes)} in ${it.parentLabel})"
                }
                append(" | Largest Files: $largeStr")
            }
            if (report.truncated) {
                append(" | Note: Scan capped at ${report.scannedFiles} files for speed")
            }
        } else {
            append(" | External folder breakdown unavailable (All Files Access not granted)")
        }
        if (report.recommendations.isNotEmpty()) {
            append(" | Tips: ${report.recommendations.joinToString("; ")}")
        }
    }

    fun formatThermalAnalysisText(
        tempC: Float,
        isCharging: Boolean,
        chargingSource: String,
        batteryPct: Int?,
        healthLabel: String,
        voltageV: Float?,
        osThermalLabel: String,
        headroom: Float?,
        severity: ThermalSeverity,
        ramUsedPct: Int?,
        ramLowMemory: Boolean,
        coolDownActive: Boolean,
        actionSummary: String?,
        tips: String
    ): String = buildString {
        val tempStr = if (tempC > 0f) String.format(Locale.US, "%.1f°C", tempC) else "unavailable"
        append("Thermal Analysis: Battery Temp $tempStr | Severity: ${severity.label} | OS Thermal Status: $osThermalLabel")
        append(" | Thermal Headroom (10s): ${ThermalGuardEvaluator.formatHeadroom(headroom)}")
        batteryPct?.let { append(" | Battery: $it%") }
        append(" | Charging: ${if (isCharging) chargingSource else "Discharging"}")
        append(" | Health: $healthLabel")
        voltageV?.let { append(String.format(Locale.US, " | Voltage: %.2fV", it)) }
        ramUsedPct?.let {
            append(" | RAM Load: $it%${if (ramLowMemory) " (LOW)" else ""}")
        }
        append(" | Cool-Down Active: $coolDownActive")
        if (!actionSummary.isNullOrBlank()) {
            append(" | Actions Applied: $actionSummary")
        }
        append(" | Tips: $tips")
    }

    fun readThermalDetails(context: Context): Pair<ThermalSnapshot, String> {
        val appCtx = context.applicationContext
        val snap = ThermalCoolingEngine.readSnapshot(appCtx)
        val batIntent = runCatching {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val lvl = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scl = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (lvl >= 0 && scl > 0) ((lvl * 100) / scl).coerceIn(0, 100) else null

        val plugged = batIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val chargingSource = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Charging (AC Wall)"
            BatteryManager.BATTERY_PLUGGED_USB -> "Charging (USB)"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Charging (Wireless)"
            else -> if (snap.isCharging) "Charging" else "Discharging"
        }
        val healthLabel = when (batIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }
        val voltageMv = batIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val voltageV = if (voltageMv > 0) voltageMv / 1000f else null

        var ramUsedPct: Int? = null
        var ramLow = false
        runCatching {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            if (mi.totalMem > 0L) {
                ramUsedPct = (((mi.totalMem - mi.availMem) * 100.0) / mi.totalMem).toInt().coerceIn(0, 100)
                ramLow = mi.lowMemory
            }
        }
        val tips = ThermalCoolingEngine.buildContextualTips(snap)
        val report = formatThermalAnalysisText(
            tempC = snap.tempCelsius,
            isCharging = snap.isCharging,
            chargingSource = chargingSource,
            batteryPct = batteryPct,
            healthLabel = healthLabel,
            voltageV = voltageV,
            osThermalLabel = snap.thermalStatusLabel,
            headroom = snap.thermalHeadroom,
            severity = snap.severity,
            ramUsedPct = ramUsedPct,
            ramLowMemory = ramLow,
            coolDownActive = snap.coolDownActive,
            actionSummary = null,
            tips = tips
        )
        return snap to report
    }
}
