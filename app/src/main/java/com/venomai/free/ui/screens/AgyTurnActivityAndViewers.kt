package com.venomai.free.ui.screens

import android.content.Intent
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.venomai.free.R
import com.venomai.free.taskagent.AgyChangedFileDiff
import com.venomai.free.taskagent.AgyStepStatus
import com.venomai.free.taskagent.LiveWorkStep
import com.venomai.free.taskagent.TaskMediaArtifact
import com.venomai.free.taskagent.buildStepChecklist
import com.venomai.free.taskagent.extractShellCommand
import com.venomai.free.taskagent.formatRelativeTimestamp
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.VenomCodeMiniCopyButton
import com.venomai.free.ui.theme.VenomColors
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Add-on Requirement: Zero visible "Connecting..." / "Connecting silently..." text!
 * Renders a smooth pulsing circular dot-wave + subtle sparkle glow matching VenomColors.
 */
@Composable
fun AgyConnectingDotWave(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "agyConnectingWave")
    val scales = listOf(0, 150, 300).map { delayMs ->
        inf.animateFloat(
            initialValue = 0.62f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 560, delayMillis = delayMs, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "waveScale_$delayMs"
        )
    }
    val alphas = listOf(0, 150, 300).map { delayMs ->
        inf.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 560, delayMillis = delayMs, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "waveAlpha_$delayMs"
        )
    }
    val colors = listOf(VenomColors.CyanAccent, VenomColors.VioletAccent, VenomColors.EmeraldAccent)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(ClayColors.SurfaceWhite)
                .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (i in 0..2) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .scale(scales[i].value)
                        .alpha(alphas[i].value)
                        .clip(CircleShape)
                        .background(colors[i])
                )
            }
        }
    }
}

/**
 * Animated sparkle "Thinking..." row shown immediately after sending.
 */
@Composable
fun AgySparkleThinkingRow(
    label: String = "Thinking...",
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "sparkleThinking")
    val pulse by inf.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(720, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "sparklePulse"
    )
    Row(
        modifier = modifier
            .then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_spark_dot),
            contentDescription = null,
            tint = VenomColors.CyanAccent.copy(alpha = pulse),
            modifier = Modifier.size(16.dp).scale(0.92f + 0.14f * pulse)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = VenomColors.TextSecondary.copy(alpha = 0.72f + 0.28f * pulse),
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Collapsible live 0/N -> N/N steps checklist card floating above the composer.
 */
@Composable
fun AgyLiveStepsChecklistCard(
    steps: List<LiveWorkStep>,
    isRunning: Boolean,
    onOpenTurnActivity: () -> Unit,
    modifier: Modifier = Modifier
) {
    val items = remember(steps, isRunning) { buildStepChecklist(steps, isRunning) }
    if (items.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val doneCount = items.count { it.status == AgyStepStatus.DONE }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
            .animateContentSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isRunning) {
                    CircularProgressIndicator(
                        color = VenomColors.CyanAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier.size(16.dp).clip(CircleShape).background(VenomColors.EmeraldAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painter = painterResource(id = R.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                    }
                }
                Text(
                    text = "$doneCount/${items.size} steps",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "Activity",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onOpenTurnActivity)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items.takeLast(8).forEach { st ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (st.status) {
                            AgyStepStatus.DONE -> Box(
                                modifier = Modifier.size(15.dp).clip(CircleShape).background(VenomColors.EmeraldAccent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(painter = painterResource(id = R.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(9.dp))
                            }
                            AgyStepStatus.ACTIVE -> CircularProgressIndicator(color = VenomColors.CyanAccent, strokeWidth = 1.8.dp, modifier = Modifier.size(14.dp))
                            AgyStepStatus.PENDING -> Box(modifier = Modifier.size(14.dp).clip(CircleShape).border(1.5.dp, VenomColors.GlassBorder, CircleShape))
                        }
                        Text(
                            text = st.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (st.status == AgyStepStatus.DONE) VenomColors.TextSecondary else VenomColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Inline Dynamic Morph Pill:
 * - While running: sleek capsule (RoundedCornerShape(50)) with animated soft cyan/primary
 *   light-sweep border, minimal context icon, real live CLI status/thought text, and `>` arc chevron.
 * - When done: smoothly collapses inline to `● Worked for Xs >`.
 * - Tapping opens the tall rounded "Turn activity" bottom sheet.
 */
@Composable
fun AgyDynamicMorphPill(
    isRunning: Boolean,
    liveLabel: String?,
    workedDurationSec: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanLabel = remember(liveLabel) {
        val raw = liveLabel.orEmpty().trim()
        val low = raw.lowercase()
        when {
            raw.isBlank() ||
                low.contains("starting antigravity cli") ||
                low.contains("connecting to antigravity cli") ||
                low.contains("no output produced") ||
                low.contains("cli diagnostic") ||
                low.startsWith("agy:") ||
                low.startsWith("warning:") ||
                low.startsWith("stderr:") -> "Thinking..."
            low.contains("image-generator") || low.contains("generate_image") -> "Creating image..."
            else -> raw
        }
    }

    val contextIconRes = remember(cleanLabel) {
        val low = cleanLabel.lowercase()
        when {
            low.contains("search") || low.contains("web") || low.contains("fetch") -> R.drawable.ic_globe_web
            low.contains("edit") || low.contains("write") || low.contains("file") || low.contains("diff") -> R.drawable.ic_document
            low.contains("run") || low.contains("cmd") || low.contains("shell") || low.contains("build") || low.contains("test") -> R.drawable.ic_bolt
            else -> R.drawable.ic_spark_dot
        }
    }

    if (!isRunning) {
        // Collapsed completed state: ● Worked for Xs >
        Row(
            modifier = modifier
                .animateContentSize()
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(VenomColors.EmeraldAccent)
            )
            Text(
                text = "Worked for ${workedDurationSec.coerceAtLeast(1)}s",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                color = VenomColors.TextMuted,
                fontWeight = FontWeight.Medium
            )
            Icon(
                painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                contentDescription = "Open turn activity",
                tint = VenomColors.TextMuted,
                modifier = Modifier.size(12.dp)
            )
        }
        return
    }

    val inf = rememberInfiniteTransition(label = "morphSweep")
    val sweepShift by inf.animateFloat(
        initialValue = -200f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepShift"
    )
    val iconPulse by inf.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 760, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "morphIconPulse"
    )
    val borderBrush = androidx.compose.ui.graphics.Brush.linearGradient(
        colors = listOf(
            VenomColors.GlassBorderSubtle,
            VenomColors.CyanAccent,
            VenomColors.VioletAccent,
            VenomColors.GlassBorderSubtle
        ),
        start = androidx.compose.ui.geometry.Offset(sweepShift, 0f),
        end = androidx.compose.ui.geometry.Offset(sweepShift + 220f, 80f)
    )

    Row(
        modifier = modifier
            .animateContentSize()
            .clip(RoundedCornerShape(50))
            .background(ClayColors.SurfaceWhite)
            .border(1.25.dp, borderBrush, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(id = contextIconRes),
            contentDescription = null,
            tint = VenomColors.CyanAccent.copy(alpha = iconPulse),
            modifier = Modifier.size(14.dp).scale(0.92f + 0.12f * iconPulse)
        )
        Text(
            text = cleanLabel,
            style = MaterialTheme.typography.labelMedium,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Icon(
            painter = painterResource(id = R.drawable.ic_arc_chevron_right),
            contentDescription = "Open turn activity",
            tint = VenomColors.TextMuted,
            modifier = Modifier.size(13.dp)
        )
    }
}

/**
 * Attached N/N steps Expandable Tray (ref 1000009370.jpg):
 * - Sits flush above the "Steer or ask" composer bar (top rounded corners only).
 * - Strict rule: renders ONLY when Antigravity CLI emits 2+ real steps (hidden for simple 1-turn chats).
 */
@Composable
fun AgyAttachedStepsTray(
    steps: List<LiveWorkStep>,
    isRunning: Boolean,
    modifier: Modifier = Modifier
) {
    val items = remember(steps, isRunning) { buildStepChecklist(steps, isRunning) }
    if (items.size < 2) return
    var expanded by remember { mutableStateOf(false) }
    val doneCount = items.count { it.status == AgyStepStatus.DONE }
    val totalCount = items.size
    val progress = (doneCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
    val allDone = doneCount == totalCount && !isRunning

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ClayColors.SurfaceSoft)
            .border(
                width = 1.dp,
                color = VenomColors.GlassBorderSubtle,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            )
            .animateContentSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    if (allDone) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(VenomColors.EmeraldAccent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_check),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    } else {
                        val trackColor = VenomColors.GlassBorderSubtle
                        val arcColor = VenomColors.CyanAccent
                        androidx.compose.foundation.Canvas(modifier = Modifier.size(16.dp)) {
                            val sw = 2.dp.toPx()
                            val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                            val tl = androidx.compose.ui.geometry.Offset(sw / 2f, sw / 2f)
                            drawArc(
                                color = trackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = tl,
                                size = sz,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            )
                            drawArc(
                                color = arcColor,
                                startAngle = -90f,
                                sweepAngle = (360f * progress).coerceAtLeast(28f),
                                useCenter = false,
                                topLeft = tl,
                                size = sz,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            )
                        }
                    }
                }
                Text(
                    text = "$doneCount/$totalCount steps",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "$doneCount/$totalCount ${if (expanded) "⌃" else "⌄"}",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted,
                fontWeight = FontWeight.SemiBold
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEach { st ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (st.status) {
                            AgyStepStatus.DONE -> Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .border(1.3.dp, VenomColors.EmeraldAccent, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = "Done",
                                    tint = VenomColors.EmeraldAccent,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            AgyStepStatus.ACTIVE -> CircularProgressIndicator(
                                color = VenomColors.CyanAccent,
                                strokeWidth = 1.8.dp,
                                modifier = Modifier.size(15.dp)
                            )
                            AgyStepStatus.PENDING -> Box(
                                modifier = Modifier
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .border(1.3.dp, VenomColors.GlassBorderSubtle, CircleShape)
                            )
                        }
                        Text(
                            text = st.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (st.status == AgyStepStatus.DONE) VenomColors.TextSecondary else VenomColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full-height rounded "Turn activity" ModalBottomSheet (Done top-right):
 * Vertical connector timeline, dots, elapsed tags, live blue Running badges,
 * expandable Shell Command cards (sh + Copy), thinking blocks, and Edited file rows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgyTurnActivitySheet(
    steps: List<LiveWorkStep>,
    isRunning: Boolean,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.80f).dp

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ClayColors.SurfaceWhite,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 260.dp, max = maxSheetHeight)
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
                    text = "Turn activity",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onDismiss) {
                    Text("Done", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            }
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            if (steps.isEmpty()) {
                AgyGlassEmptyState(
                    iconRes = R.drawable.ic_history,
                    title = "No activity yet",
                    subtitle = "Live tool steps and reasoning events will appear here during a turn.",
                    accent = VenomColors.CyanAccent,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    items(steps.size, key = { "ta_${steps[it].id}" }) { idx ->
                        val step = steps[idx]
                        val nextTs = steps.getOrNull(idx + 1)?.timestampMs ?: System.currentTimeMillis()
                        val elapsedSec = ((nextTs - step.timestampMs) / 1000L).coerceAtLeast(1L)
                        val isActive = isRunning && idx == steps.lastIndex
                        val shellCmd = remember(step) { extractShellCommand(step) }
                        var expanded by remember { mutableStateOf(shellCmd != null) }
                        val dotColor = when {
                            isActive -> VenomColors.CyanAccent
                            step.icon == "error" -> VenomColors.CrimsonAccent
                            step.icon == "edit" || step.icon == "file" -> VenomColors.EmeraldAccent
                            else -> VenomColors.VioletAccent
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Vertical timeline rail
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(16.dp)) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                                if (idx < steps.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.5.dp)
                                            .weight(1f)
                                            .background(VenomColors.GlassBorderSubtle)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = 14.dp)
                                    .clickable { expanded = !expanded },
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val isEditedStep = step.icon == "edit" || step.icon == "file"
                                    val rowTitle = if (isEditedStep && !step.title.startsWith("Edited", true)) {
                                        "Edited ${step.title}"
                                    } else {
                                        step.title
                                    }
                                    Text(
                                        text = rowTitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isActive) {
                                        Text(
                                            text = "Running",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = VenomColors.CyanAccent,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    } else {
                                        Text(
                                            text = "${elapsedSec}s",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                                            color = VenomColors.TextMuted
                                        )
                                    }
                                }
                                if ((expanded || isActive) && shellCmd != null) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ClayColors.SurfaceSoft)
                                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("sh", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "Copy",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = VenomColors.TextSecondary,
                                                modifier = Modifier.clickable {
                                                    clipboard.setText(AnnotatedString(shellCmd))
                                                    onFeedback("Command copied.")
                                                }
                                            )
                                        }
                                        Text(
                                            text = shellCmd,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                            color = VenomColors.TextPrimary
                                        )
                                    }
                                } else if ((expanded || isActive) && step.detail.isNotBlank()) {
                                    Text(
                                        text = step.detail.take(600),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                        color = VenomColors.TextSecondary,
                                        maxLines = if (isActive) 6 else 18,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ClayColors.SurfaceSoft)
                                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                                            .padding(8.dp)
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

/**
 * Ultra-clean AI Response Action Row:
 * Copy (existing 5-second green tick ✓) + relative timestamp ("Just now").
 */
@Composable
fun AgyResponseActionRow(
    timestampMs: Long,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.padding(top = 4.dp, start = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        VenomCodeMiniCopyButton(
            onCopy = onCopy,
            contentDescription = "Copy response",
            iconSize = 14.dp
        )
        Text(
            text = formatRelativeTimestamp(timestampMs),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = VenomColors.TextMuted
        )
    }
}

/**
 * Compact rounded "X files changed  +N" Diff Card below completed responses.
 */
@Composable
fun AgyDiffSummaryCard(
    diffs: List<AgyChangedFileDiff>,
    onReviewClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (diffs.isEmpty()) return
    val totalAdd = diffs.sumOf { it.addedLines }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onReviewClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "${diffs.size} file${if (diffs.size == 1) "" else "s"} changed",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            if (totalAdd > 0) {
                Text(
                    text = "+$totalAdd",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (diffs.size > 1) "View all ${diffs.size} files" else "Review",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.Bold
            )
            Icon(painter = painterResource(id = R.drawable.ic_arc_chevron_right), contentDescription = null, tint = VenomColors.CyanAccent, modifier = Modifier.size(14.dp))
        }
    }
}

/**
 * Full-screen HTML/Page Artifact Viewer with [Preview | Code] pill, SAF Save to device, Share, Copy code.
 */
@Composable
fun AgyHtmlArtifactViewerDialog(
    artifact: TaskMediaArtifact,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var mode by remember { mutableStateOf("PREVIEW") } // "PREVIEW" or "CODE"
    var showOverflow by remember { mutableStateOf(false) }
    val htmlContent = remember(artifact.localPath) {
        runCatching { File(artifact.localPath).readText(StandardCharsets.UTF_8) }.getOrDefault("")
    }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(htmlContent.toByteArray(StandardCharsets.UTF_8))
                } ?: error("No stream")
            }.onSuccess {
                Toast.makeText(context, "Saved to device", Toast.LENGTH_SHORT).show()
                onFeedback("Saved to device")
            }.onFailure {
                Toast.makeText(context, "Couldn't save file", Toast.LENGTH_SHORT).show()
                onFeedback("Couldn't save file")
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val dialogView = LocalView.current
        val useLightBars = !VenomColors.isDarkMode
        SideEffect {
            val window = (dialogView.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowInsetsControllerCompat(window, dialogView)
            controller.isAppearanceLightStatusBars = useLightBars
            controller.isAppearanceLightNavigationBars = useLightBars
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VenomColors.DeepSpace)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(ClayColors.SurfaceWhite).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painter = painterResource(id = R.drawable.ic_arrow_back), contentDescription = "Back", tint = VenomColors.TextPrimary, modifier = Modifier.size(17.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(artifact.displayName, style = MaterialTheme.typography.labelLarge, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(TerminalFormatters.formatBytes(artifact.sizeBytes), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = VenomColors.TextMuted)
                }
                // [Preview | Code] segmented pill
                Row(
                    modifier = Modifier.clip(CircleShape).background(ClayColors.SurfaceSoft).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf("PREVIEW" to "Preview", "CODE" to "Code").forEach { (k, label) ->
                        val active = mode == k
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) VenomColors.TextPrimary else VenomColors.TextMuted,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) ClayColors.SurfaceWhite else Color.Transparent)
                                .clickable { mode = k }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                Box {
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape).background(ClayColors.SurfaceWhite).clickable { showOverflow = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⋮", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }, modifier = Modifier.background(ClayColors.SurfaceWhite)) {
                        DropdownMenuItem(
                            text = { Text("Save to device", color = VenomColors.TextPrimary) },
                            onClick = { showOverflow = false; safLauncher.launch(artifact.displayName) }
                        )
                        DropdownMenuItem(
                            text = { Text("Share file", color = VenomColors.TextPrimary) },
                            onClick = {
                                showOverflow = false
                                runCatching {
                                    val f = File(artifact.localPath)
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/html"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Share file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure { onFeedback("Share failed.") }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Copy code", color = VenomColors.TextPrimary) },
                            onClick = { showOverflow = false; clipboard.setText(AnnotatedString(htmlContent)); onFeedback("Code copied.") }
                        )
                    }
                }
            }
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            if (mode == "PREVIEW") {
                val webBg = VenomColors.DeepSpace.toArgb()
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(webBg)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                        }
                    },
                    update = {
                        it.setBackgroundColor(webBg)
                        it.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            } else {
                val highlighted = remember(htmlContent) {
                    highlightHtmlCode(
                        code = htmlContent.ifBlank { "(Empty file)" },
                        tagColor = VenomColors.CyanAccent,
                        attrColor = VenomColors.VioletAccent,
                        stringColor = VenomColors.EmeraldAccent,
                        commentColor = VenomColors.TextMuted,
                        defaultColor = VenomColors.TextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    Text(
                        text = highlighted,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 16.sp)
                    )
                }
            }
        }
    }
}

private fun highlightHtmlCode(
    code: String,
    tagColor: Color,
    attrColor: Color,
    stringColor: Color,
    commentColor: Color,
    defaultColor: Color
): AnnotatedString = buildAnnotatedString {
    val tokenRegex = Regex("(<!--[\\s\\S]*?-->)|(\"</?[A-Za-z0-9-]+|</?[A-Za-z0-9-]+|>|/>)|(\"[^\"]*\"|'[^']*')|(\\b[a-zA-Z-]+(?==))")
    var cursor = 0
    tokenRegex.findAll(code).forEach { m ->
        if (m.range.first > cursor) {
            withStyle(SpanStyle(color = defaultColor)) { append(code.substring(cursor, m.range.first)) }
        }
        val color = when {
            m.groups[1] != null -> commentColor
            m.groups[2] != null -> tagColor
            m.groups[3] != null -> stringColor
            m.groups[4] != null -> attrColor
            else -> defaultColor
        }
        withStyle(SpanStyle(color = color)) { append(m.value) }
        cursor = m.range.last + 1
    }
    if (cursor < code.length) {
        withStyle(SpanStyle(color = defaultColor)) { append(code.substring(cursor)) }
    }
}

/**
 * Full-screen "Review Changes" Diff Viewer listing ADDED/MODIFIED files, +N/-M counts,
 * unified green/red diff lines, and View File button.
 */
@Composable
fun AgyReviewChangesDialog(
    diffs: List<AgyChangedFileDiff>,
    onViewFile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val dialogView = LocalView.current
        val useLightBars = !VenomColors.isDarkMode
        SideEffect {
            val window = (dialogView.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowInsetsControllerCompat(window, dialogView)
            controller.isAppearanceLightStatusBars = useLightBars
            controller.isAppearanceLightNavigationBars = useLightBars
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VenomColors.DeepSpace)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AgyMinimalScreenHeader(
                title = "Review Changes",
                subtitle = "${diffs.size} file${if (diffs.size == 1) "" else "s"} changed",
                onBack = onDismiss
            )
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(diffs, key = { "diff_${it.path}" }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(ClayColors.SurfaceWhite)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(18.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val badgeColor = if (item.status == "ADDED") VenomColors.EmeraldAccent else VenomColors.CyanAccent
                            Text(
                                text = item.status,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = badgeColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(badgeColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                            Text(
                                text = item.path,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "+${item.addedLines} -${item.removedLines}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                                color = VenomColors.EmeraldAccent
                            )
                        }
                        if (item.diffLines.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ClayColors.SurfaceSoft)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(8.dp)
                            ) {
                                item.diffLines.take(40).forEach { dl ->
                                    val c = when {
                                        dl.startsWith("+") -> VenomColors.EmeraldAccent
                                        dl.startsWith("-") -> VenomColors.CrimsonAccent
                                        dl.startsWith("@@") -> VenomColors.CyanAccent
                                        else -> VenomColors.TextSecondary
                                    }
                                    Text(
                                        text = dl,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.5.sp),
                                        color = c
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onViewFile(item.path) }.padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text("View File", style = MaterialTheme.typography.labelSmall, color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                            Icon(painter = painterResource(id = R.drawable.ic_arc_chevron_right), contentDescription = null, tint = VenomColors.CyanAccent, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}
