package com.venomai.free.taskagent.liveactivity

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.screens.AgyGlassEmptyState
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Official Antigravity Bottom Progress Tray (flush above composer):
 * - 100% real `update_steps` data from transcript.jsonl ONLY (zero fake/demo/dummy steps).
 * - Starts compact (1-line header) so chat stays completely open & readable.
 * - Renders ONLY when 2+ real items exist.
 * - Calm subtle surface + 1dp hairline border matching live System | Light | Dark theme.
 */
@Composable
fun AgyBottomPlanProgressTray(
    items: List<AgyPlanItem>,
    sessionKey: String = "",
    modifier: Modifier = Modifier
) {
    if (items.size < 2) return
    var expanded by remember(sessionKey) { mutableStateOf(false) }
    val doneCount = items.count { it.status == "done" || it.status == "skipped" }
    val totalCount = items.size
    val allDone = doneCount == totalCount
    val activeItem = remember(items) {
        items.firstOrNull { it.status == "in_progress" }
            ?: items.firstOrNull { it.status == "failed" }
            ?: items.firstOrNull { it.status == "pending" }
    }
    val headerText = if (allDone) "$doneCount/$totalCount steps" else activeItem?.title.orEmpty().ifBlank { "$doneCount/$totalCount steps" }
    val hasActive = items.any { it.status == "in_progress" }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "planTrayChevron"
    )
    val infTransition = if (hasActive) rememberInfiniteTransition(label = "planTrayArc") else null
    val arcAngle by (infTransition?.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "planArcAngle"
    ) ?: remember { mutableStateOf(0f) })

    val topShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val calmSurface = ClayColors.SurfaceSoft
    val hairline = VenomColors.GlassBorderSubtle
    val ringTrack = VenomColors.GlassBorderSubtle
    val ringAccent = VenomColors.TextSecondary
    val doneOutline = VenomColors.EmeraldAccent

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(topShape)
            .background(calmSurface)
            .border(1.dp, hairline, topShape)
            .animateContentSize(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing))
    ) {
        // Expanded checklist animates smoothly upward above the compact header row
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(200, easing = FastOutSlowInEasing), expandFrom = Alignment.Bottom) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Bottom) + fadeOut(tween(120))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items.forEach { item ->
                    val isDone = item.status == "done" || item.status == "skipped"
                    val isActive = item.status == "in_progress"
                    val isFailed = item.status == "failed"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            isDone -> Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .border(1.3.dp, doneOutline, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = "Done",
                                    tint = doneOutline,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            isFailed -> Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .border(1.3.dp, VenomColors.CrimsonAccent, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_close),
                                    contentDescription = "Failed",
                                    tint = VenomColors.CrimsonAccent,
                                    modifier = Modifier.size(9.dp)
                                )
                            }
                            isActive -> CircularProgressIndicator(
                                color = ringAccent,
                                strokeWidth = 1.6.dp,
                                modifier = Modifier.size(15.dp)
                            )
                            else -> Box(
                                modifier = Modifier
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .border(1.2.dp, VenomColors.GlassBorderSubtle, CircleShape)
                            )
                        }
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                isDone -> VenomColors.TextSecondary
                                isFailed -> VenomColors.CrimsonAccent
                                isActive -> VenomColors.TextPrimary
                                else -> VenomColors.TextMuted
                            },
                            fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (expanded) {
            HorizontalDivider(color = hairline, modifier = Modifier.padding(horizontal = 14.dp))
        }

        // Compact 1-line Header Row (always visible)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(modifier = Modifier.size(17.dp), contentAlignment = Alignment.Center) {
                when {
                    allDone -> Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .border(1.3.dp, doneOutline, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = "Completed",
                            tint = doneOutline,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                    hasActive -> Canvas(modifier = Modifier.size(15.dp)) {
                        val sw = 1.7.dp.toPx()
                        val sz = Size(size.width - sw, size.height - sw)
                        val tl = Offset(sw / 2f, sw / 2f)
                        drawArc(
                            color = ringTrack,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = tl,
                            size = sz,
                            style = Stroke(width = sw, cap = StrokeCap.Round)
                        )
                        rotate(degrees = arcAngle) {
                            drawArc(
                                color = ringAccent,
                                startAngle = -90f,
                                sweepAngle = 110f,
                                useCenter = false,
                                topLeft = tl,
                                size = sz,
                                style = Stroke(width = sw, cap = StrokeCap.Round)
                            )
                        }
                    }
                    else -> Box(
                        modifier = Modifier
                            .size(15.dp)
                            .clip(CircleShape)
                            .border(1.3.dp, VenomColors.GlassBorder, CircleShape)
                    )
                }
            }
            Text(
                text = headerText,
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$doneCount/$totalCount",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = VenomColors.TextMuted,
                fontWeight = FontWeight.Medium
            )
            Icon(
                painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                contentDescription = null,
                tint = VenomColors.TextMuted,
                modifier = Modifier
                    .size(14.dp)
                    .rotate(90f + chevronRotation)
            )
        }
    }
}

/**
 * Calm inline plan checklist (used inside expanded timeline sheet).
 */
@Composable
fun AgyRealPlanCard(
    items: List<AgyPlanItem>,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    AgyBottomPlanProgressTray(
        items = items,
        modifier = modifier
    )
}

/**
 * In-chat PreToolUse Command Approval Card (blocks command execution BEFORE it runs).
 */
@Composable
fun AgyCommandApprovalCard(
    request: AgyApprovalRequest,
    onAllowOnce: () -> Unit,
    onAlwaysAllowProject: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.5.dp, VenomColors.AmberAccent.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(VenomColors.AmberAccent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_shield),
                    contentDescription = null,
                    tint = VenomColors.AmberAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Allow ${request.toolName.ifBlank { "command" }}?",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Paused before execution",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.AmberAccent
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ClayColors.SurfaceSoft)
                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                .horizontalScroll(rememberScrollState())
                .padding(10.dp)
        ) {
            Text(
                text = request.command.ifBlank { request.toolName },
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp),
                color = VenomColors.TextPrimary
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionChoicePill("Allow once", VenomColors.EmeraldAccent, Modifier.weight(1f), onAllowOnce)
            ActionChoicePill("Always allow", VenomColors.CyanAccent, Modifier.weight(1f), onAlwaysAllowProject)
            ActionChoicePill("Deny", VenomColors.CrimsonAccent, Modifier.weight(1f), onDeny)
        }
    }
}

@Composable
private fun ActionChoicePill(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Changed Files Summary Card rendered at task completion, failure, or cancellation.
 */
@Composable
fun AgyChangedFilesSummaryCard(
    summary: AgyTurnSummary,
    onViewDiff: (AgyChangedFileRecord) -> Unit,
    onOpenFile: (AgyChangedFileRecord) -> Unit,
    onOpenPreview: (String) -> Unit,
    onOpenTimeline: () -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showUndoAllConfirm by remember { mutableStateOf(false) }
    var pendingUndoFile by remember { mutableStateOf<AgyChangedFileRecord?>(null) }
    val uniqueFiles = remember(summary.changedFiles) {
        com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.deduplicateChangedFiles(summary.changedFiles)
    }

    val statusColor = when (summary.status) {
        "FAILED" -> VenomColors.CrimsonAccent
        "CANCELLED" -> VenomColors.AmberAccent
        else -> VenomColors.EmeraldAccent
    }
    val statusLabel = when (summary.status) {
        "FAILED" -> "Failed"
        "CANCELLED" -> "Cancelled"
        else -> "Completed"
    }
    val durSec = (summary.durationMs / 1000L).coerceAtLeast(1L)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Text(
                    text = "${uniqueFiles.size} file${if (uniqueFiles.size == 1) "" else "s"} changed",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = statusColor,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (summary.totalAdded > 0) {
                Text("+${summary.totalAdded}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = VenomColors.EmeraldAccent, fontWeight = FontWeight.Bold)
            }
            if (summary.totalRemoved > 0) {
                Text("-${summary.totalRemoved}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold)
            }
            Text("${durSec}s", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextMuted)
            if (summary.commandCount > 0) {
                Text("${summary.commandCount} cmd", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextMuted)
            }
        }

        if (uniqueFiles.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                uniqueFiles.forEach { file ->
                    val badgeColor = when (file.changeType) {
                        "CREATED" -> VenomColors.EmeraldAccent
                        "DELETED" -> VenomColors.CrimsonAccent
                        else -> VenomColors.CyanAccent
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ClayColors.SurfaceSoft)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = file.changeType.take(3),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontFamily = FontFamily.Monospace),
                            color = badgeColor,
                            fontWeight = FontWeight.Bold
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.path,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = VenomColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (file.undone) "Undone" else "+${file.addedLines} -${file.removedLines}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (file.undone) VenomColors.TextMuted else VenomColors.TextSecondary
                            )
                        }
                        if (!file.undone && file.diffText.isNotBlank()) {
                            Text(
                                text = "Diff",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { onViewDiff(file) }.padding(4.dp)
                            )
                        }
                        if (!file.undone && file.changeType != "DELETED") {
                            Text(
                                text = "Open",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable { onOpenFile(file) }.padding(4.dp)
                            )
                        }
                        if (!file.undone && summary.snapshotAvailable) {
                            Text(
                                text = "Undo",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.AmberAccent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { pendingUndoFile = file }.padding(4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Actions Row: Undo All / Open Preview / Activity Timeline
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (uniqueFiles.any { !it.undone }) {
                val canUndo = summary.snapshotAvailable
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (canUndo) VenomColors.AmberAccent.copy(alpha = 0.14f) else ClayColors.SurfaceSoft)
                        .border(
                            1.dp,
                            if (canUndo) VenomColors.AmberAccent.copy(alpha = 0.4f) else VenomColors.GlassBorderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(enabled = canUndo) { showUndoAllConfirm = true }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = if (canUndo) "Undo all" else "Undo unavailable",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (canUndo) VenomColors.AmberAccent else VenomColors.TextMuted,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (summary.previewUrl.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f))
                        .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .clickable { onOpenPreview(summary.previewUrl) }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Open preview",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Activity dekho (${summary.stepCount})",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onOpenTimeline).padding(vertical = 6.dp)
            )
        }
    }

    if (showUndoAllConfirm) {
        AlertDialog(
            onDismissRequest = { showUndoAllConfirm = false },
            containerColor = ClayColors.SurfaceWhite,
            title = { Text("Undo all changes?", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Restore ${summary.changedFiles.count { !it.undone }} file(s) to before this task. Network, database, or package install changes cannot be undone.",
                    color = VenomColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showUndoAllConfirm = false
                    val res = AgyShadowGitUndo.undoAll(context, summary)
                    res.onSuccess {
                        AgyLiveActivityRuntime.markAllUndone(summary.sessionId, summary.turnId)
                        onFeedback(it)
                    }.onFailure { onFeedback(it.message ?: "Undo failed.") }
                }) { Text("Undo all", color = VenomColors.AmberAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showUndoAllConfirm = false }) { Text("Cancel", color = VenomColors.TextSecondary) }
            }
        )
    }

    pendingUndoFile?.let { f ->
        AlertDialog(
            onDismissRequest = { pendingUndoFile = null },
            containerColor = ClayColors.SurfaceWhite,
            title = { Text("Undo ${f.path}?", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Restore this file to its snapshot before the task.",
                    color = VenomColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingUndoFile = null
                    val res = AgyShadowGitUndo.undoFile(context, summary.workspaceDir, summary.snapshotCommitSha, f.path, f.changeType)
                    res.onSuccess {
                        AgyLiveActivityRuntime.markFileUndone(summary.sessionId, summary.turnId, f.path)
                        onFeedback(it)
                    }.onFailure { onFeedback(it.message ?: "Undo failed.") }
                }) { Text("Undo", color = VenomColors.AmberAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingUndoFile = null }) { Text("Cancel", color = VenomColors.TextSecondary) }
            }
        )
    }
}

/**
 * Full real-time Activity Timeline Bottom Sheet with:
 * - Pinned real Plan checklist (only when agy emitted `update_steps`)
 * - Collapsed Thought cards (only when real `thinkingText` exists)
 * - Grouped consecutive Read/Search rows ("6 files padhi")
 * - Lazy syntax-highlighted Diff cards
 * - Monospace Command cards (real elapsed timer while running, full output + exit code + Copy on done)
 * - Smart auto-scroll pause + "Latest" jump pill
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgyLiveActivityTimelineSheet(
    events: List<AgyActivityEvent>,
    isRunning: Boolean,
    onRetry: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.84f).dp
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val latestPlan = remember(events) { events.lastOrNull { it.kind == AgyEventKind.PLAN }?.planItems.orEmpty() }
    val displayRows = remember(events) { AgyActivityMerger.groupForDisplay(events) }
    val isAtBottom by remember {
        derivedStateOf {
            val lastIdx = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total <= 1 || lastIdx >= total - 2
        }
    }

    LaunchedEffect(displayRows.size) {
        if (displayRows.isNotEmpty() && isAtBottom) {
            listState.animateScrollToItem(displayRows.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ClayColors.SurfaceWhite,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp, max = maxHeight)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Live activity (${displayRows.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onDismiss) {
                    Text("Done", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            }
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)

            if (latestPlan.isNotEmpty()) {
                AgyRealPlanCard(items = latestPlan)
            }

            if (displayRows.isEmpty()) {
                AgyGlassEmptyState(
                    iconRes = R.drawable.ic_history,
                    title = "No events yet",
                    subtitle = "Real tool calls, thoughts, edits, and commands from Antigravity will stream here.",
                    accent = VenomColors.CyanAccent
                )
            } else {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(displayRows, key = { it.key }) { row ->
                            when (row) {
                                is AgyTimelineDisplayRow.GroupedReads -> AgyGroupedReadsCard(row.events)
                                is AgyTimelineDisplayRow.SingleEvent -> AgyTimelineEventCard(
                                    event = row.event,
                                    onRetry = onRetry,
                                    onFeedback = onFeedback
                                )
                            }
                        }
                    }
                    if (!isAtBottom && displayRows.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                                .clip(CircleShape)
                                .background(VenomColors.CyanAccent)
                                .clickable {
                                    scope.launch { listState.animateScrollToItem(displayRows.lastIndex) }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Latest",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.onAccent(VenomColors.CyanAccent),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgyGroupedReadsCard(events: List<AgyActivityEvent>) {
    var expanded by remember { mutableStateOf(false) }
    val anyRunning = events.any { it.status == AgyEventStatus.RUNNING }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ClayColors.SurfaceSoft)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
            .clickable { expanded = !expanded }
            .animateContentSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (anyRunning) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = VenomColors.CyanAccent)
            } else {
                Icon(
                    painter = painterResource(id = R.drawable.ic_document),
                    contentDescription = null,
                    tint = VenomColors.CyanAccent,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = "${events.size} files padhi",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (expanded) "Hide" else "Show",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted
            )
        }
        if (expanded) {
            events.forEach { ev ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = ev.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = VenomColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (ev.linesInfo.isNotBlank()) {
                        Text(ev.linesInfo, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = VenomColors.TextMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgyTimelineEventCard(
    event: AgyActivityEvent,
    onRetry: (() -> Unit)?,
    onFeedback: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(event.kind == AgyEventKind.ERROR || (event.kind == AgyEventKind.COMMAND && event.status == AgyEventStatus.FAILED)) }
    var elapsedNowMs by remember(event.id, event.status) { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(event.id, event.status) {
        if (event.status == AgyEventStatus.RUNNING) {
            while (true) {
                elapsedNowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val iconRes = when (event.kind) {
        AgyEventKind.THOUGHT -> R.drawable.ic_spark_dot
        AgyEventKind.FILE_READ -> R.drawable.ic_document
        AgyEventKind.FILE_SEARCH -> R.drawable.ic_layers
        AgyEventKind.FILE_CREATE, AgyEventKind.FILE_EDIT -> R.drawable.ic_auto_fix_high
        AgyEventKind.FILE_DELETE -> R.drawable.ic_trash
        AgyEventKind.COMMAND -> R.drawable.ic_bolt
        AgyEventKind.WEB_SEARCH -> R.drawable.ic_globe_web
        AgyEventKind.SUBAGENT -> R.drawable.ic_spark
        AgyEventKind.ERROR -> R.drawable.ic_error
        else -> R.drawable.ic_info
    }
    val statusColor = when (event.status) {
        AgyEventStatus.RUNNING -> VenomColors.CyanAccent
        AgyEventStatus.DONE -> VenomColors.EmeraldAccent
        AgyEventStatus.FAILED -> VenomColors.CrimsonAccent
        AgyEventStatus.DENIED, AgyEventStatus.CANCELLED -> VenomColors.AmberAccent
    }
    val durText = when {
        event.durationMs != null -> String.format("%.1fs", event.durationMs / 1000.0)
        event.status == AgyEventStatus.RUNNING -> "${((elapsedNowMs - event.startedAtMs) / 1000L).coerceAtLeast(0L)}s"
        else -> ""
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ClayColors.SurfaceSoft)
            .border(
                1.dp,
                if (event.status == AgyEventStatus.FAILED) VenomColors.CrimsonAccent.copy(alpha = 0.45f)
                else VenomColors.GlassBorderSubtle,
                RoundedCornerShape(16.dp)
            )
            .clickable { expanded = !expanded }
            .animateContentSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (event.status == AgyEventStatus.RUNNING) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = statusColor)
            } else {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = event.title.ifBlank { event.kind.name },
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (event.addedLines > 0 || event.removedLines > 0) {
                Text(
                    text = "+${event.addedLines} -${event.removedLines}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                    color = VenomColors.EmeraldAccent
                )
            }
            if (event.exitCode != null) {
                Text(
                    text = "exit ${event.exitCode}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                    color = if (event.exitCode == 0) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent
                )
            }
            if (durText.isNotBlank()) {
                Text(
                    text = durText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = VenomColors.TextMuted
                )
            }
        }

        if (expanded) {
            when (event.kind) {
                AgyEventKind.THOUGHT -> if (event.thinkingText.isNotBlank()) {
                    Text(
                        text = event.thinkingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                AgyEventKind.COMMAND -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (event.command.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Command", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextMuted)
                                Text(
                                    text = "Copy",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.CyanAccent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        clipboard.setText(AnnotatedString(event.command))
                                        onFeedback("Command copied.")
                                    }
                                )
                            }
                            Text(
                                text = event.command,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = VenomColors.TextPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ClayColors.SurfaceWhite)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(8.dp)
                            )
                        }
                        if (event.commandOutput.isNotBlank()) {
                            Text(
                                text = event.commandOutput.take(3500),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.5.sp),
                                color = VenomColors.TextSecondary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ClayColors.SurfaceWhite)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(8.dp)
                            )
                        } else if (event.status == AgyEventStatus.RUNNING) {
                            Text(
                                text = "Running (output appears when command completes)...",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextMuted
                            )
                        }
                        if (event.detail.isNotBlank()) {
                            Text(event.detail, style = MaterialTheme.typography.labelSmall, color = VenomColors.CrimsonAccent)
                        }
                    }
                }
                AgyEventKind.FILE_EDIT, AgyEventKind.FILE_CREATE, AgyEventKind.FILE_DELETE -> {
                    if (event.diffText.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ClayColors.SurfaceWhite)
                                .horizontalScroll(rememberScrollState())
                                .padding(8.dp)
                        ) {
                            event.diffText.lines().take(120).forEach { line ->
                                val c = when {
                                    line.startsWith("+") -> VenomColors.EmeraldAccent
                                    line.startsWith("-") -> VenomColors.CrimsonAccent
                                    line.startsWith("@@") -> VenomColors.CyanAccent
                                    else -> VenomColors.TextSecondary
                                }
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.5.sp),
                                    color = c
                                )
                            }
                        }
                    } else if (event.filePath.isNotBlank()) {
                        Text(
                            text = event.filePath,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = VenomColors.TextSecondary
                        )
                    }
                }
                AgyEventKind.ERROR -> {
                    if (event.detail.isNotBlank()) {
                        Text(event.detail, style = MaterialTheme.typography.labelSmall, color = VenomColors.CrimsonAccent)
                    }
                    if (onRetry != null) {
                        Text(
                            text = "Retry",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable(onClick = onRetry).padding(top = 4.dp)
                        )
                    }
                }
                else -> {
                    if (event.detail.isNotBlank()) {
                        Text(event.detail, style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                    } else if (event.linesInfo.isNotBlank()) {
                        Text(event.linesInfo, style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                    }
                }
            }
        }
    }
}
