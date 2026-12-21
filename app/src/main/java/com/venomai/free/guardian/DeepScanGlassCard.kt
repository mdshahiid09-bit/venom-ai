package com.venomai.free.guardian

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Canonical visual routing for tools executed inside the Wake Word overlay.
 */
enum class WakeWordToolVisualRoute {
    DEEP_SCAN_CARD,
    FILE_VAULT_CARD,
    GAME_COACH_HUD,
    WEB_INTEL_HUD,
    LOCATION_HUD,
    DEFAULT_OVERLAY
}

fun routeToolToOverlayVisual(toolName: String): WakeWordToolVisualRoute = when (toolName.trim().lowercase(Locale.ROOT)) {
    "deep_phone_scan" -> WakeWordToolVisualRoute.DEEP_SCAN_CARD
    "find_manage_file" -> WakeWordToolVisualRoute.FILE_VAULT_CARD
    "game_mode_vision" -> WakeWordToolVisualRoute.GAME_COACH_HUD
    "web_search_tool" -> WakeWordToolVisualRoute.WEB_INTEL_HUD
    "get_exact_location" -> WakeWordToolVisualRoute.LOCATION_HUD
    else -> WakeWordToolVisualRoute.DEFAULT_OVERLAY
}

enum class DeepScanCardPhase {
    IDLE,
    RUNNING,
    COMPLETED,
    CANCELLED,
    ERROR
}

data class DeepScanUiModel(
    val phase: DeepScanCardPhase,
    val progressPct: Int,
    val stepText: String,
    val filesCount: Int,
    val skippedCount: Int,
    val duplicateGroupsCount: Int,
    val wastedBytes: Long,
    val errorText: String? = null
)

object DeepScanSelectionHelper {
    fun formatBytesHuman(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
            else -> "$safe B"
        }
    }

    fun mapProgressToUiModel(
        progress: DeepScanProgress,
        lastReport: DeepScanReport?
    ): DeepScanUiModel {
        val pct = progress.progressPct.coerceIn(0, 100)
        return when {
            progress.isRunning -> DeepScanUiModel(
                phase = DeepScanCardPhase.RUNNING,
                progressPct = pct,
                stepText = progress.currentStep.ifBlank { "Scanning..." },
                filesCount = progress.filesScanned,
                skippedCount = progress.skippedFilesCount,
                duplicateGroupsCount = progress.duplicatesFound,
                wastedBytes = progress.wastedBytesFound
            )
            progress.cancelled -> DeepScanUiModel(
                phase = DeepScanCardPhase.CANCELLED,
                progressPct = pct,
                stepText = progress.currentStep.ifBlank { "Scan cancelled" },
                filesCount = progress.filesScanned,
                skippedCount = progress.skippedFilesCount,
                duplicateGroupsCount = progress.duplicatesFound,
                wastedBytes = progress.wastedBytesFound
            )
            !progress.error.isNullOrBlank() -> DeepScanUiModel(
                phase = DeepScanCardPhase.ERROR,
                progressPct = pct,
                stepText = progress.currentStep.ifBlank { "Scan failed" },
                filesCount = progress.filesScanned,
                skippedCount = progress.skippedFilesCount,
                duplicateGroupsCount = progress.duplicatesFound,
                wastedBytes = progress.wastedBytesFound,
                errorText = progress.error
            )
            lastReport != null -> DeepScanUiModel(
                phase = DeepScanCardPhase.COMPLETED,
                progressPct = 100,
                stepText = "Scan Complete",
                filesCount = lastReport.totalFilesScanned,
                skippedCount = lastReport.skippedFilesCount,
                duplicateGroupsCount = lastReport.duplicateGroups.size,
                wastedBytes = lastReport.totalWastedBytes
            )
            else -> DeepScanUiModel(
                phase = DeepScanCardPhase.IDLE,
                progressPct = 0,
                stepText = "Ready to scan",
                filesCount = 0,
                skippedCount = 0,
                duplicateGroupsCount = 0,
                wastedBytes = 0L
            )
        }
    }

    /**
     * Toggles a duplicate copy checkbox while strictly enforcing Keep-At-Least-1-Copy safety lock.
     * Returns Pair(nextSelectedSet, blockedMessageOrNull).
     */
    fun toggleDuplicateSelection(
        groupPaths: List<String>,
        currentSelected: Set<String>,
        toggledPath: String
    ): Pair<Set<String>, String?> {
        if (toggledPath in currentSelected) {
            return (currentSelected - toggledPath) to null
        }
        val cleanGroup = groupPaths.distinct()
        val selectedInGroup = cleanGroup.filter { it in currentSelected }
        if (cleanGroup.size <= 1 || selectedInGroup.size + 1 >= cleanGroup.size) {
            return currentSelected to "Keep-1-Copy Lock: at least one copy must remain."
        }
        val candidate = currentSelected + toggledPath
        val (allowedInGroup, blockedInGroup) = HomeGuardianPolicy.enforceKeepAtLeastOneCopy(
            groupPaths = cleanGroup,
            selectedToDelete = candidate
        )
        if (blockedInGroup.isNotEmpty() && toggledPath in blockedInGroup) {
            return currentSelected to "Keep-1-Copy Lock: at least one copy must remain."
        }
        val outsideGroup = currentSelected - cleanGroup.toSet()
        return (outsideGroup + allowedInGroup) to null
    }
}

/**
 * Reusable Smoked Obsidian Glass Deep Phone Scan Card (In-App & Over Any App).
 * Strictly binds to real DeepPhoneScannerEngine.progressFlow & lastReportFlow.
 * Zero fake/demo data, zero heavy blur/particle storms, lightweight & thermal-safe.
 */
@Composable
fun DeepScanGlassCard(
    modifier: Modifier = Modifier,
    onClose: () -> Unit = {},
    onRescan: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progress by DeepPhoneScannerEngine.progressFlow.collectAsState()
    val lastReport by DeepPhoneScannerEngine.lastReportFlow.collectAsState()
    val uiModel = remember(progress, lastReport) {
        DeepScanSelectionHelper.mapProgressToUiModel(progress, lastReport)
    }

    var expandedDuplicates by remember { mutableStateOf(true) }
    var selectedToDelete by remember(lastReport?.timestampMs) { mutableStateOf<Set<String>>(emptySet()) }
    var safetyNotice by remember { mutableStateOf("") }
    var showConfirmDelete by remember { mutableStateOf(false) }
    var deleteFeedback by remember { mutableStateOf("") }

    val primary = Color(0xFF00E5FF)
    val secondary = Color(0xFF7C3AED)
    val cardShape = RoundedCornerShape(18.dp)

    val animatedFraction by animateFloatAsState(
        targetValue = (uiModel.progressPct / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "deep_scan_ring"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xF20A1120), Color(0xEB070C17), Color(0xEE060A14))
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(primary.copy(alpha = 0.85f), secondary.copy(alpha = 0.85f), primary.copy(alpha = 0.7f))),
                shape = cardShape
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DEEP PHONE SCAN",
                    color = Color(0xFFF5F9FF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                    maxLines = 1
                )
                Text(
                    text = when (uiModel.phase) {
                        DeepScanCardPhase.RUNNING -> "Live storage & duplicate verification"
                        DeepScanCardPhase.COMPLETED -> "Report ready — zero files auto-deleted"
                        DeepScanCardPhase.CANCELLED -> "Scan cancelled by user"
                        DeepScanCardPhase.ERROR -> "Scan encountered an error"
                        DeepScanCardPhase.IDLE -> "Ready to inspect storage & health"
                    },
                    color = Color(0xFF9EB8D4),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0x551B2C46))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = "Close Scan Card",
                    tint = Color(0xFFF5F9FF),
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // ACTIVE SCAN STATE
        if (uiModel.phase == DeepScanCardPhase.RUNNING || uiModel.phase == DeepScanCardPhase.IDLE) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier.size(82.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(82.dp)) {
                        val stroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                        val pad = stroke.width / 2f
                        val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
                        drawArc(
                            color = Color(0x3364748B),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = stroke
                        )
                        drawArc(
                            brush = Brush.sweepGradient(listOf(primary, secondary, primary)),
                            startAngle = -90f,
                            sweepAngle = (animatedFraction * 360f).coerceAtLeast(if (uiModel.phase == DeepScanCardPhase.RUNNING) 12f else 0f),
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = stroke
                        )
                    }
                    Text(
                        text = "${uiModel.progressPct}%",
                        color = Color(0xFFF5F9FF),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = uiModel.stepText,
                        color = Color(0xFFC8D8EE),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (uiModel.skippedCount > 0) {
                        Text(
                            text = "Skipped unreadable: ${uiModel.skippedCount}",
                            color = Color(0xFFFFB300),
                            fontSize = 9.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // Live 3-Metric Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScanMetricTile("FILES", uiModel.filesCount.toString(), Color(0xFFF5F9FF), Modifier.weight(1f))
                ScanMetricTile("DUPES", uiModel.duplicateGroupsCount.toString(), Color(0xFFFFB300), Modifier.weight(1f))
                ScanMetricTile("WASTED", DeepScanSelectionHelper.formatBytesHuman(uiModel.wastedBytes), primary, Modifier.weight(1f))
            }

            if (uiModel.phase == DeepScanCardPhase.RUNNING) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x33FF4D6D))
                        .border(0.9.dp, Color(0x99FF4D6D), RoundedCornerShape(12.dp))
                        .clickable { DeepPhoneScannerEngine.requestCancel() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "CANCEL SCAN",
                        color = Color(0xFFFFB3C0),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }

        // CANCELLED / ERROR STATE
        if (uiModel.phase == DeepScanCardPhase.CANCELLED || uiModel.phase == DeepScanCardPhase.ERROR) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x28FF4D6D))
                    .border(0.8.dp, Color(0x88FF4D6D), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = uiModel.errorText ?: uiModel.stepText,
                    color = Color(0xFFFFC1CB),
                    fontSize = 11.5.sp
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onRescan != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(primary.copy(alpha = 0.18f))
                            .border(0.9.dp, primary.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            .clickable { onRescan() }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("RESCAN", color = Color(0xFFF5F9FF), fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x441B2C46))
                        .clickable { onClose() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("CLOSE", color = Color(0xFFC8D8EE), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // COMPLETED REPORT STATE
        val report = lastReport
        if (uiModel.phase == DeepScanCardPhase.COMPLETED && report != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Summary Strip
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScanMetricTile("FILES", report.totalFilesScanned.toString(), Color(0xFFF5F9FF), Modifier.weight(1f))
                    ScanMetricTile("DUPES", "${report.duplicateGroups.size} (${DeepScanSelectionHelper.formatBytesHuman(report.totalWastedBytes)})", Color(0xFFFFB300), Modifier.weight(1.3f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScanMetricTile("LARGE 50M+", report.largeFiles.size.toString(), Color(0xFFC8D8EE), Modifier.weight(1f))
                    ScanMetricTile("APKS", report.leftoverApks.size.toString(), Color(0xFFC8D8EE), Modifier.weight(1f))
                    ScanMetricTile("EMPTY", report.emptyFolders.size.toString(), Color(0xFFC8D8EE), Modifier.weight(1f))
                }

                // Hardware & Network Strip
                val h = report.health
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x880B182E))
                        .border(0.7.dp, Color(0x4400E5FF), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "BAT ${h.batteryPct}% • ${String.format(Locale.US, "%.1f", h.batteryTempC)}°C • ${h.batteryHealth}${if (h.isCharging) " • CHARGING" else ""}",
                        color = Color(0xFFE2EEFC),
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "RAM ${h.ramUsedMb}/${h.ramTotalMb} MB (${h.ramUsedPct}%) • FREE ${DeepScanSelectionHelper.formatBytesHuman(h.storageFreeBytes)}/${DeepScanSelectionHelper.formatBytesHuman(h.storageTotalBytes)}",
                        color = Color(0xFFC8D8EE),
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "NET ${h.networkType} • PING ${h.tcpPingMs?.let { "${it}ms" } ?: "N/A"} • APPS ${h.userAppsCount}U/${h.systemAppsCount}S",
                        color = Color(0xFF9EB8D4),
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    if (report.skippedFilesCount > 0) {
                        Text(
                            text = "Skipped unreadable files: ${report.skippedFilesCount}",
                            color = Color(0xFFFFB300),
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // Honest Scoped Storage / All Files Access Banner
                if (!report.allFilesAccessGranted) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x28FFB300))
                            .border(0.8.dp, Color(0x88FFB300), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = report.scopedStorageNote,
                            color = Color(0xFFFFE082),
                            fontSize = 10.sp,
                            lineHeight = 14.sp
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x44FFB300))
                                    .clickable { openAllFilesAccessSettings(context) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("GRANT ALL FILES ACCESS", color = Color(0xFFFFF3C4), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }

                if (safetyNotice.isNotBlank()) {
                    Text(safetyNotice, color = Color(0xFFFFB300), fontSize = 10.sp)
                }
                if (deleteFeedback.isNotBlank()) {
                    Text(deleteFeedback, color = Color(0xFF10F5A0), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }

                // Expandable Duplicate Groups with Keep-1-Copy safety lock
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x660E1B30))
                        .clickable { expandedDuplicates = !expandedDuplicates }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DUPLICATE GROUPS (${report.duplicateGroups.size})",
                        color = primary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (expandedDuplicates) "HIDE" else "EXPAND",
                        color = Color(0xFFC8D8EE),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                if (expandedDuplicates) {
                    if (report.duplicateGroups.isEmpty()) {
                        Text(
                            text = "No duplicate files found in accessible storage.",
                            color = Color(0xFF9EB8D4),
                            fontSize = 10.5.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    } else {
                        report.duplicateGroups.take(15).forEach { group ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x88081020))
                                    .border(0.7.dp, Color(0x337C3AED), RoundedCornerShape(10.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${group.paths.size} copies • ${DeepScanSelectionHelper.formatBytesHuman(group.sizeBytes)} each • ${DeepScanSelectionHelper.formatBytesHuman(group.wastedBytes)} wasted",
                                    color = Color(0xFFFFB300),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                group.paths.forEach { path ->
                                    val isProtected = HomeGuardianPolicy.isProtectedPath(path)
                                    val checked = path in selectedToDelete
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val (next, msg) = DeepScanSelectionHelper.toggleDuplicateSelection(
                                                    groupPaths = group.paths,
                                                    currentSelected = selectedToDelete,
                                                    toggledPath = path
                                                )
                                                selectedToDelete = next
                                                safetyNotice = msg.orEmpty()
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = {
                                                val (next, msg) = DeepScanSelectionHelper.toggleDuplicateSelection(
                                                    groupPaths = group.paths,
                                                    currentSelected = selectedToDelete,
                                                    toggledPath = path
                                                )
                                                selectedToDelete = next
                                                safetyNotice = msg.orEmpty()
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = Color(0xFFFF4D6D),
                                                uncheckedColor = Color(0xFF64748B)
                                            ),
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = path.substringAfterLast('/'),
                                                color = Color(0xFFF5F9FF),
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = path,
                                                color = Color(0xFF8AA8C7),
                                                fontSize = 8.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isProtected) {
                                                Text(
                                                    text = "PROTECTED ZONE",
                                                    color = Color(0xFFFF8FA3),
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Action Buttons
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selectedToDelete.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1.3f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x44FF4D6D))
                            .border(0.9.dp, Color(0xCCFF4D6D), RoundedCornerShape(12.dp))
                            .clickable { showConfirmDelete = true }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "DELETE (${selectedToDelete.size})",
                            color = Color(0xFFFFD1DA),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                if (onRescan != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(primary.copy(alpha = 0.16f))
                            .border(0.9.dp, primary.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .clickable { onRescan() }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("RESCAN", color = Color(0xFFF5F9FF), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x441B2C46))
                        .clickable { onClose() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("CLOSE", color = Color(0xFFC8D8EE), fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }

    if (showConfirmDelete && lastReport != null) {
        val protectedCount = selectedToDelete.count { HomeGuardianPolicy.isProtectedPath(it) }
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            containerColor = Color(0xFF0A1120),
            title = { Text("Confirm Delete (${selectedToDelete.size})", color = Color(0xFFF5F9FF)) },
            text = {
                Text(
                    text = buildString {
                        append("Permanently delete ${selectedToDelete.size} selected duplicate file(s)? ")
                        append("Keep-1-Copy safety lock ensures at least one copy remains in every group.")
                        if (protectedCount > 0) {
                            append("\n\nWARNING: $protectedCount selected file(s) are inside a Protected Zone.")
                        }
                    },
                    color = Color(0xFFC8D8EE),
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmDelete = false
                    val toDelete = selectedToDelete.toList()
                    scope.launch {
                        val (deleted, failed) = withContext(Dispatchers.IO) {
                            var ok = 0
                            var err = 0
                            for (p in toDelete) {
                                val res = runCatching { File(p).delete() }.getOrDefault(false)
                                if (res) ok++ else err++
                            }
                            ok to err
                        }
                        selectedToDelete = emptySet()
                        deleteFeedback = "Deleted $deleted file(s)" + if (failed > 0) ", $failed failed." else "."
                    }
                }) {
                    Text("Delete", color = Color(0xFFFF6B81), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text("Cancel", color = Color(0xFF9EB8D4))
                }
            }
        )
    }
}

@Composable
private fun ScanMetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x990B182E))
            .border(0.7.dp, Color(0x3300E5FF), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = Color(0xFF8AA8C7),
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun openAllFilesAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }
}
