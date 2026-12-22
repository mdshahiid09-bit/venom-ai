package com.venomai.free.guardian

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.ui.draw.drawBehind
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

fun isStrictV5HudTriggerTool(toolName: String): Boolean =
    com.venomai.free.jarvishud.JarvisHudV5Policy.isStrictV5Tool(toolName)

enum class DeepScanCardPhase {
    IDLE,
    RUNNING,
    COMPLETED,
    CANCELLED,
    ERROR
}

private enum class DeepScanReportTab(val label: String) {
    DUPLICATES("Duplicates"),
    LARGE("Large"),
    APKS("APKs"),
    HEALTH("Health"),
    APPS("Apps")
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
     * Leaves existing selections intact when blocking the final remaining copy.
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
 * Iron-Man Real-Time Diagnostic & Live Voice-Narrated Glass Card.
 * - Smoked Obsidian Glass (#EB070C17), cyan-violet bevel stroke, corner L-brackets, zero icon bleed.
 * - Strictly real data from DeepPhoneScannerEngine.progressFlow & lastReportFlow.
 * - Automatically pauses decorative radar sweep at >= 42°C thermal guard.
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

    var activeTab by remember { mutableStateOf(DeepScanReportTab.DUPLICATES) }
    var selectedToDelete by remember(lastReport?.timestampMs) { mutableStateOf<Set<String>>(emptySet()) }
    var safetyNotice by remember { mutableStateOf("") }
    var showConfirmDelete by remember { mutableStateOf(false) }
    var deleteFeedback by remember { mutableStateOf("") }

    val primary = Color(0xFF00E5FF)
    val secondary = Color(0xFF7C3AED)
    val cardShape = RoundedCornerShape(18.dp)
    val thermalHot = progress.batteryTempC >= 42.0f

    val animatedFraction by animateFloatAsState(
        targetValue = (uiModel.progressPct / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "ironman_scan_ring"
    )

    val radarAngle = if (uiModel.phase == DeepScanCardPhase.RUNNING && !thermalHot) {
        val inf = rememberInfiniteTransition(label = "ironman_radar")
        val a by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
            label = "radar_sweep"
        )
        a
    } else 0f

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
                brush = Brush.linearGradient(
                    listOf(primary.copy(alpha = 0.9f), secondary.copy(alpha = 0.85f), primary.copy(alpha = 0.75f))
                ),
                shape = cardShape
            )
            .drawBehind {
                // Crisp subtle Iron-Man corner L-brackets
                val arm = 12.dp.toPx()
                val pad = 4.dp.toPx()
                val sw = 1.6.dp.toPx()
                val c = primary.copy(alpha = 0.72f)
                drawLine(c, Offset(pad, pad), Offset(pad + arm, pad), sw)
                drawLine(c, Offset(pad, pad), Offset(pad, pad + arm), sw)
                drawLine(c, Offset(size.width - pad, pad), Offset(size.width - pad - arm, pad), sw)
                drawLine(c, Offset(size.width - pad, pad), Offset(size.width - pad, pad + arm), sw)
                drawLine(c, Offset(pad, size.height - pad), Offset(pad + arm, size.height - pad), sw)
                drawLine(c, Offset(pad, size.height - pad), Offset(pad, size.height - pad - arm), sw)
                drawLine(c, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - arm, size.height - pad), sw)
                drawLine(c, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - arm), sw)
            }
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // HEADER (Title + Mute Voice Narration Toggle + Close)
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
                Icon(painterResource(R.drawable.ic_shield), null, tint = primary, modifier = Modifier.size(15.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DIAGNOSTIC SCAN",
                    color = Color(0xFFF5F9FF),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.9.sp,
                    maxLines = 1
                )
                Text(
                    text = if (thermalHot) "Thermal saver active (>=42°C)" else when (uiModel.phase) {
                        DeepScanCardPhase.RUNNING -> "Live telemetry & SHA-256 verification"
                        DeepScanCardPhase.COMPLETED -> "Zero files auto-deleted"
                        DeepScanCardPhase.CANCELLED -> "Scan cancelled"
                        DeepScanCardPhase.ERROR -> "Scan failed"
                        DeepScanCardPhase.IDLE -> "Ready for diagnostic scan"
                    },
                    color = if (thermalHot) Color(0xFFFFB300) else Color(0xFF9EB8D4),
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // 1-Tap Mute Narration Toggle
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (progress.narrationMuted) Color(0x44FFB300) else primary.copy(alpha = 0.16f))
                    .border(0.8.dp, if (progress.narrationMuted) Color(0xCCFFB300) else primary.copy(alpha = 0.5f), CircleShape)
                    .clickable { DeepPhoneScannerEngine.setNarrationMuted(!progress.narrationMuted) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(if (progress.narrationMuted) R.drawable.ic_mic_off else R.drawable.ic_mic),
                    contentDescription = "Mute Narration",
                    tint = if (progress.narrationMuted) Color(0xFFFFB300) else primary,
                    modifier = Modifier.size(14.dp)
                )
            }
            // Close
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0x551B2C46))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_close), "Close Scan Card", tint = Color(0xFFF5F9FF), modifier = Modifier.size(14.dp))
            }
        }

        // ACTIVE SCAN LAYOUT (Cyber Radar + Phase Checklist + Folder Ticker + Category Bars)
        if (uiModel.phase == DeepScanCardPhase.RUNNING || uiModel.phase == DeepScanCardPhase.IDLE) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Spinning Cyber Radar + Progress Ring
                Box(modifier = Modifier.size(90.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.size(90.dp)) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerR = size.minDimension / 2f - 4.dp.toPx()
                        // Concentric radar rings
                        drawCircle(Color(0x2800E5FF), outerR * 0.72f, Offset(cx, cy), style = Stroke(1.dp.toPx()))
                        drawCircle(Color(0x2200E5FF), outerR * 0.44f, Offset(cx, cy), style = Stroke(1.dp.toPx()))
                        // Sweeping radar sector (paused when thermal >= 42°C)
                        if (uiModel.phase == DeepScanCardPhase.RUNNING && !thermalHot) {
                            drawArc(
                                color = primary.copy(alpha = 0.24f),
                                startAngle = radarAngle,
                                sweepAngle = 48f,
                                useCenter = true,
                                topLeft = Offset(cx - outerR + 6.dp.toPx(), cy - outerR + 6.dp.toPx()),
                                size = Size((outerR - 6.dp.toPx()) * 2f, (outerR - 6.dp.toPx()) * 2f)
                            )
                        }
                        // Outer progress track & arc
                        val trackStroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                        val pad = 4.dp.toPx()
                        val arcSz = Size(size.width - pad * 2f, size.height - pad * 2f)
                        drawArc(Color(0x3364748B), 0f, 360f, false, Offset(pad, pad), arcSz, style = trackStroke)
                        drawArc(
                            brush = Brush.sweepGradient(listOf(primary, secondary, primary)),
                            startAngle = -90f,
                            sweepAngle = (animatedFraction * 360f).coerceAtLeast(if (uiModel.phase == DeepScanCardPhase.RUNNING) 12f else 0f),
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSz,
                            style = trackStroke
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

                // Live 6-Phase Checklist
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    DeepScanStage.entries.forEach { st ->
                        val isDone = st in progress.completedStages
                        val isActive = uiModel.phase == DeepScanCardPhase.RUNNING && progress.activeStage == st && !isDone
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isDone -> primary
                                            isActive -> Color(0xFFFFB300)
                                            else -> Color(0x3364748B)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isDone) {
                                    Icon(painterResource(R.drawable.ic_check), null, tint = Color(0xFF030712), modifier = Modifier.size(7.dp))
                                }
                            }
                            Text(
                                text = st.label,
                                color = when {
                                    isDone -> primary
                                    isActive -> Color(0xFFF5F9FF)
                                    else -> Color(0xFF6E88A6)
                                },
                                fontSize = 9.5.sp,
                                fontWeight = if (isActive || isDone) FontWeight.Bold else FontWeight.Normal,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Active Step + Scrolling Folder Ticker
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x990B182E))
                    .border(0.7.dp, Color(0x3300E5FF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = uiModel.stepText,
                    color = Color(0xFFE2EEFC),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (progress.activeFolderTicker.isNotBlank()) {
                    Text(
                        text = progress.activeFolderTicker,
                        color = primary.copy(alpha = 0.85f),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Live Growing Category Bars
            if (progress.liveCategories.isNotEmpty()) {
                val maxBytes = progress.liveCategories.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    progress.liveCategories.take(4).forEach { cat ->
                        val frac = (cat.totalBytes.toFloat() / maxBytes.toFloat()).coerceIn(0.06f, 1f)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = cat.category.take(10),
                                color = Color(0xFF9EB8D4),
                                fontSize = 8.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(66.dp),
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x3364748B))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Brush.horizontalGradient(listOf(primary, secondary)))
                                )
                            }
                            Text(
                                text = DeepScanSelectionHelper.formatBytesHuman(cat.totalBytes),
                                color = Color(0xFFC8D8EE),
                                fontSize = 8.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Live Counters Strip (Files / Dupes / Wasted / Skipped)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ScanMetricTile("FILES", uiModel.filesCount.toString(), Color(0xFFF5F9FF), Modifier.weight(1f))
                ScanMetricTile("DUPES", uiModel.duplicateGroupsCount.toString(), Color(0xFFFFB300), Modifier.weight(0.9f))
                ScanMetricTile("WASTED", DeepScanSelectionHelper.formatBytesHuman(uiModel.wastedBytes), primary, Modifier.weight(1.1f))
                ScanMetricTile("SKIP", uiModel.skippedCount.toString(), Color(0xFF9EB8D4), Modifier.weight(0.75f))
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
                    Text("CANCEL SCAN", color = Color(0xFFFFB3C0), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, letterSpacing = 0.8.sp)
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
                Text(uiModel.errorText ?: uiModel.stepText, color = Color(0xFFFFC1CB), fontSize = 11.sp)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

        // COMPLETED REPORT LAYOUT (Animated Health Score Gauge + Top 3 Findings + 5 Tabs)
        val report = lastReport
        if (uiModel.phase == DeepScanCardPhase.COMPLETED && report != null) {
            val scoreInfo = remember(report.timestampMs) {
                report.healthScore ?: DeepPhoneScannerEngine.computeHealthScore(report)
            }
            val scoreColor = when (scoreInfo.grade) {
                HealthGrade.EXCELLENT -> Color(0xFF10F5A0)
                HealthGrade.GOOD -> primary
                HealthGrade.NEEDS_ATTENTION -> Color(0xFFFFB300)
                HealthGrade.CRITICAL -> Color(0xFFFF4D6D)
            }

            // Animated 0-100 Health Score Gauge + Top 3 Real Findings
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x990B182E))
                    .border(0.8.dp, scoreColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.size(66.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.size(66.dp)) {
                        val st = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                        val p = 3.dp.toPx()
                        val sz = Size(size.width - p * 2f, size.height - p * 2f)
                        drawArc(Color(0x3364748B), 0f, 360f, false, Offset(p, p), sz, style = st)
                        drawArc(scoreColor, -90f, (scoreInfo.score / 100f) * 360f, false, Offset(p, p), sz, style = st)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${scoreInfo.score}", color = scoreColor, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                        Text("/100", color = Color(0xFF8AA8C7), fontSize = 7.5.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = scoreInfo.grade.label.uppercase(Locale.ENGLISH),
                        color = scoreColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp
                    )
                    scoreInfo.topFindings.forEach { finding ->
                        Text(
                            text = "• $finding",
                            color = Color(0xFFD5E6F7),
                            fontSize = 9.5.sp,
                            lineHeight = 12.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Honest Scoped Storage / All Files Access Banner
            if (!report.allFilesAccessGranted) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x28FFB300))
                        .border(0.8.dp, Color(0x88FFB300), RoundedCornerShape(10.dp))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(report.scopedStorageNote, color = Color(0xFFFFE082), fontSize = 9.sp, lineHeight = 12.sp, modifier = Modifier.weight(1f))
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x44FFB300))
                                .clickable { openAllFilesAccessSettings(context) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("GRANT", color = Color(0xFFFFF3C4), fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }

            // Compact 5-Tab Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x77050B16))
                    .border(0.7.dp, Color(0x3300E5FF), RoundedCornerShape(999.dp))
                    .padding(horizontal = 3.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                DeepScanReportTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) primary.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable { activeTab = tab }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) Color(0xFFF5F9FF) else Color(0xFF8AA8C7),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                    }
                }
            }

            if (safetyNotice.isNotBlank()) {
                Text(safetyNotice, color = Color(0xFFFFB300), fontSize = 9.5.sp)
            }
            if (deleteFeedback.isNotBlank()) {
                Text(deleteFeedback, color = Color(0xFF10F5A0), fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
            }

            // Active Tab Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (activeTab) {
                    DeepScanReportTab.DUPLICATES -> {
                        if (report.duplicateGroups.isEmpty()) {
                            Text("No duplicate files found in accessible storage.", color = Color(0xFF9EB8D4), fontSize = 10.5.sp)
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
                                        text = "${group.paths.size} copies • ${DeepScanSelectionHelper.formatBytesHuman(group.wastedBytes)} wasted",
                                        color = Color(0xFFFFB300),
                                        fontSize = 9.sp,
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
                                                colors = CheckboxDefaults.colors(checkedColor = Color(0xFFFF4D6D), uncheckedColor = Color(0xFF64748B)),
                                                modifier = Modifier.size(26.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(path.substringAfterLast('/'), color = Color(0xFFF5F9FF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(path, color = Color(0xFF8AA8C7), fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (isProtected) {
                                                    Text("PROTECTED ZONE", color = Color(0xFFFF8FA3), fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    DeepScanReportTab.LARGE -> {
                        if (report.largeFiles.isEmpty()) {
                            Text("No files >= 50 MB found.", color = Color(0xFF9EB8D4), fontSize = 10.5.sp)
                        } else {
                            report.largeFiles.take(20).forEach { entry ->
                                FileEntryRow(entry)
                            }
                        }
                    }
                    DeepScanReportTab.APKS -> {
                        if (report.leftoverApks.isEmpty()) {
                            Text("No leftover APK installer files found.", color = Color(0xFF9EB8D4), fontSize = 10.5.sp)
                        } else {
                            report.leftoverApks.take(20).forEach { entry ->
                                val checked = entry.path in selectedToDelete
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color(0x88081020))
                                        .clickable {
                                            selectedToDelete = if (checked) selectedToDelete - entry.path else selectedToDelete + entry.path
                                        }
                                        .padding(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            selectedToDelete = if (checked) selectedToDelete - entry.path else selectedToDelete + entry.path
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = Color(0xFFFF4D6D), uncheckedColor = Color(0xFF64748B)),
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    FileEntryRow(entry, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    DeepScanReportTab.HEALTH -> {
                        val h = report.health
                        ScanMetricTile("BATTERY", "${h.batteryPct}% • ${String.format(Locale.US, "%.1f", h.batteryTempC)}°C • ${h.batteryHealth}${if (h.isCharging) " ⚡" else ""}", Color(0xFFF5F9FF), Modifier.fillMaxWidth())
                        ScanMetricTile("RAM", "${h.ramUsedMb} / ${h.ramTotalMb} MB (${h.ramUsedPct}%)", primary, Modifier.fillMaxWidth())
                        ScanMetricTile("STORAGE", "${DeepScanSelectionHelper.formatBytesHuman(h.storageFreeBytes)} free / ${DeepScanSelectionHelper.formatBytesHuman(h.storageTotalBytes)}", Color(0xFFC8D8EE), Modifier.fillMaxWidth())
                        ScanMetricTile("NETWORK", "${h.networkType} • Ping ${h.tcpPingMs?.let { "${it}ms" } ?: "N/A"}", Color(0xFF10F5A0), Modifier.fillMaxWidth())
                    }
                    DeepScanReportTab.APPS -> {
                        val h = report.health
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScanMetricTile("USER APPS", h.userAppsCount.toString(), primary, Modifier.weight(1f))
                            ScanMetricTile("SYSTEM APPS", h.systemAppsCount.toString(), Color(0xFFC8D8EE), Modifier.weight(1f))
                        }
                        if (report.skippedFilesCount > 0) {
                            Text("Skipped unreadable/cloud files: ${report.skippedFilesCount}", color = Color(0xFFFFB300), fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }

            // Action Footer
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
                        Text("DELETE (${selectedToDelete.size})", color = Color(0xFFFFD1DA), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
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
                        append("Permanently delete ${selectedToDelete.size} selected file(s)? ")
                        append("Keep-1-Copy safety lock remains enforced on duplicate groups.")
                        if (protectedCount > 0) {
                            append("\n\nWARNING: $protectedCount file(s) are inside a Protected Zone!")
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
                                if (runCatching { File(p).delete() }.getOrDefault(false)) ok++ else err++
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
private fun FileEntryRow(entry: ScannedFileEntry, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x66081020))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.name, color = Color(0xFFF5F9FF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.path, color = Color(0xFF8AA8C7), fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.isProtected) {
                Text("PROTECTED ZONE", color = Color(0xFFFF8FA3), fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(DeepScanSelectionHelper.formatBytesHuman(entry.sizeBytes), color = Color(0xFF00E5FF), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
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
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = Color(0xFF8AA8C7), fontSize = 7.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1)
        Text(value, color = valueColor, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun openAllFilesAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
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
