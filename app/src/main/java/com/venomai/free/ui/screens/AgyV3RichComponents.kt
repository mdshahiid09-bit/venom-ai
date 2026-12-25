package com.venomai.free.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.AgySourceCitation
import com.venomai.free.taskagent.AgyWebSearchMode
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

// ---------------------------------------------------------------------------
// 1. Minimal Worked Duration Label (replaces boxy "Thought for 0ms / Ran think" cards)
// ---------------------------------------------------------------------------

@Composable
fun AgyWorkedDurationLabel(
    durationSec: Int,
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val label = "Worked for ${durationSec.coerceAtLeast(1)}s"
    Row(
        modifier = modifier
            .then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(VenomColors.EmeraldAccent.copy(alpha = 0.78f))
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = VenomColors.TextMuted,
            fontWeight = FontWeight.Medium
        )
    }
}

// ---------------------------------------------------------------------------
// 2. Dynamic Color 3-Dot Progress Animation (Thinking / Coding / Searching)
// ---------------------------------------------------------------------------

enum class AgyActivePhase { THINKING, CODING, SEARCHING }

fun classifyAgyActivePhase(label: String?): AgyActivePhase {
    val lower = label.orEmpty().lowercase()
    return when {
        lower.contains("search") || lower.contains("web") || lower.contains("browse") || lower.contains("fetch") -> AgyActivePhase.SEARCHING
        lower.contains("code") || lower.contains("edit") || lower.contains("write") || lower.contains("build") ||
            lower.contains("test") || lower.contains("diff") || lower.contains("git") || lower.contains("patch") -> AgyActivePhase.CODING
        else -> AgyActivePhase.THINKING
    }
}

@Composable
fun AgyDynamicThreeDotProgress(
    activeLabel: String?,
    elapsedSec: Int = 0,
    modifier: Modifier = Modifier
) {
    val phase = remember(activeLabel) { classifyAgyActivePhase(activeLabel) }
    val targetColor = when (phase) {
        AgyActivePhase.THINKING -> VenomColors.VioletAccent
        AgyActivePhase.CODING -> VenomColors.CyanAccent
        AgyActivePhase.SEARCHING -> VenomColors.EmeraldAccent
    }
    val dotColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "agyDotColor"
    )
    val inf = rememberInfiniteTransition(label = "agyThreeDots")
    val offsets = listOf(0, 140, 280).map { delayMs ->
        inf.animateFloat(
            initialValue = 0f,
            targetValue = -5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, delayMillis = delayMs, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_$delayMs"
        )
    }
    val phaseTitle = when (phase) {
        AgyActivePhase.THINKING -> "Thinking"
        AgyActivePhase.CODING -> "Coding"
        AgyActivePhase.SEARCHING -> "Searching"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            offsets.forEach { anim ->
                Box(
                    modifier = Modifier
                        .offset(y = anim.value.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }
        Text(
            text = activeLabel?.takeIf { it.isNotBlank() } ?: phaseTitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
            color = dotColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (elapsedSec > 0) {
            Text(
                text = "${elapsedSec}s",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                color = VenomColors.TextMuted
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 3. Top Terminal Logs Pill (ONLY shown when actively running or error occurs)
// ---------------------------------------------------------------------------

@Composable
fun AgyTopLiveLogsPill(
    isRunning: Boolean,
    hasError: Boolean,
    statusLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isRunning || hasError,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(220)),
        modifier = modifier
    ) {
        val accent = if (hasError) VenomColors.CrimsonAccent else VenomColors.CyanAccent
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(ClayColors.SurfaceWhite)
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = when {
                        hasError -> statusLabel?.takeIf { it.isNotBlank() } ?: "Error — tap for logs"
                        else -> statusLabel?.takeIf { it.isNotBlank() } ?: "Command running • logs"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasError) VenomColors.CrimsonAccent else VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4. Silent Persistent Auto-Auth Shimmer Pill (No flashing Auth Card!)
// ---------------------------------------------------------------------------

@Composable
fun AgySilentReconnectPill(
    text: String = "",
    modifier: Modifier = Modifier
) {
    // Add-on Requirement: ZERO visible "Connecting..." / "Connecting silently..." text!
    // Renders a smooth pulsing circular dot-wave matching VenomColors (light/dark adaptive).
    AgyConnectingDotWave(modifier = modifier)
}

/**
 * Compact Reconnect Failed pill shown ONLY after bounded auto-retry + 1 auto-restart fail.
 * Provides 1-tap Retry and Logs buttons (ZERO infinite spinner, ZERO false Sign-In card).
 */
@Composable
fun AgyReconnectFailedPill(
    reason: String,
    onRetry: () -> Unit,
    onViewLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
            .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.42f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_circle_alert),
            contentDescription = null,
            tint = VenomColors.CrimsonAccent,
            modifier = Modifier.size(16.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Reconnect Failed",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (reason.isNotBlank()) {
                Text(
                    text = reason,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = VenomColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = "Retry",
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.CyanAccent,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(CircleShape)
                .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                .clickable(onClick = onRetry)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
        Text(
            text = "Logs",
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(ClayColors.SurfaceSoft)
                .clickable(onClick = onViewLogs)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

// ---------------------------------------------------------------------------
// 5. Gemini-Style Smart Send <-> Stop Toggle + Web Search Toggle Chip
// ---------------------------------------------------------------------------

@Composable
fun AgySmartSendOrStopButton(
    hasTextOrAttachments: Boolean,
    isRunning: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val showStop = isRunning && !hasTextOrAttachments
    val showQueue = isRunning && hasTextOrAttachments
    val cyan = VenomColors.CyanAccent
    val bgBrush = when {
        showStop -> Brush.linearGradient(listOf(VenomColors.CrimsonAccent, VenomColors.CrimsonAccent.copy(alpha = 0.82f)))
        hasTextOrAttachments -> Brush.linearGradient(listOf(cyan, cyan.copy(alpha = 0.78f), VenomColors.VioletAccent.copy(alpha = 0.90f)))
        else -> Brush.linearGradient(listOf(ClayColors.SurfaceSoft, ClayColors.SurfaceSoft))
    }
    val borderColor = when {
        showStop -> VenomColors.CrimsonAccent.copy(alpha = 0.55f)
        hasTextOrAttachments -> cyan.copy(alpha = 0.60f)
        else -> VenomColors.GlassBorderSubtle
    }
    val tint = when {
        showStop -> Color.White
        hasTextOrAttachments -> VenomColors.onAccent(cyan)
        else -> VenomColors.TextMuted
    }

    Box(
        modifier = modifier
            .requiredSize(44.dp)
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.dp, borderColor, CircleShape)
            .clickable(enabled = showStop || hasTextOrAttachments) {
                if (showStop) onStop() else onSend()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(
                id = if (showStop) R.drawable.ic_stop_squircle else R.drawable.ic_arrow_up_send
            ),
            contentDescription = when {
                showStop -> "Stop active task"
                showQueue -> "Queue message"
                else -> "Send task"
            },
            tint = tint,
            modifier = Modifier.size(if (showStop) 16.dp else 20.dp)
        )
    }
}

@Composable
fun AgyWebSearchToggleChip(
    mode: AgyWebSearchMode,
    onCycleMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = mode != AgyWebSearchMode.OFF
    val accent = when (mode) {
        AgyWebSearchMode.ON -> VenomColors.EmeraldAccent
        AgyWebSearchMode.AUTO -> VenomColors.CyanAccent
        AgyWebSearchMode.OFF -> VenomColors.TextMuted
    }
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (active) accent.copy(alpha = 0.14f) else ClayColors.SurfaceSoft)
            .border(1.dp, if (active) accent.copy(alpha = 0.4f) else VenomColors.GlassBorderSubtle, CircleShape)
            .clickable(onClick = onCycleMode)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_globe_web),
            contentDescription = "Web search mode",
            tint = accent,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = mode.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = accent,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

// ---------------------------------------------------------------------------
// 6. Assistant Glowing Orb Badge (ZERO triangles!) + Live Model Switcher Header
// ---------------------------------------------------------------------------

@Composable
fun AgyAssistantOrbBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        VenomColors.VioletAccent.copy(alpha = 0.28f),
                        VenomColors.CyanAccent.copy(alpha = 0.28f)
                    )
                )
            )
            .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_spark_dot),
            contentDescription = null,
            tint = VenomColors.CyanAccent,
            modifier = Modifier.size(12.dp)
        )
    }
}

fun shortAgyModelName(raw: String?): String =
    com.venomai.free.ui.components.cleanShortAgyModelBadge(raw)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AgyModelSwitcherHeader(
    currentModel: String,
    availableModels: List<String>,
    onSelectModel: (String) -> Unit,
    onRefreshModels: (() -> Unit)? = null,
    currentEffort: String = "",
    onSelectEffort: ((resolvedModel: String, resolvedEffort: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showSheet by remember { mutableStateOf(false) }
    var showEffortSheet by remember { mutableStateOf(false) }
    val cleanCurrent = remember(currentModel) {
        com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.sanitizeModelId(currentModel)
    }
    val activeEffort = remember(cleanCurrent, currentEffort) {
        com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.effectiveDisplayedEffort(
            cleanCurrent,
            currentEffort
        )
    }
    val baseModels = remember(cleanCurrent, availableModels, activeEffort) {
        com.venomai.free.taskagent.AgyModelAndImageHelpers.groupRealModelsByBase(
            discoveredModels = availableModels,
            activeModel = cleanCurrent,
            preferredEffort = activeEffort
        )
    }
    val activeBaseKey = remember(cleanCurrent) {
        com.venomai.free.taskagent.AgyModelAndImageHelpers.extractBaseModelKey(cleanCurrent)
    }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(ClayColors.SurfaceSoft)
            .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
            .clickable {
                onRefreshModels?.invoke()
                showSheet = true
            }
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = shortAgyModelName(cleanCurrent).ifBlank { "Models" },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(VenomColors.CyanAccent)
        )
    }

    if (showSheet) {
        val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
            containerColor = ClayColors.SurfaceWhite,
            contentColor = VenomColors.TextPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 38.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassBorderSubtle)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Select Model",
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (baseModels.isEmpty()) "No models" else "${baseModels.size} available",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted
                        )
                    }
                    // Direct Effort button inside Select Model sheet
                    if (onSelectEffort != null) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                                .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.38f), CircleShape)
                                .clickable { showEffortSheet = true }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_bolt),
                                contentDescription = "Reasoning effort",
                                tint = VenomColors.CyanAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Effort: ${com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.formatEffortShort(activeEffort)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (baseModels.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(ClayColors.SurfaceSoft)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "No Antigravity CLI models discovered yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                        if (onRefreshModels != null) {
                            Text(
                                text = "Refresh models",
                                style = MaterialTheme.typography.labelMedium,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                                    .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.35f), CircleShape)
                                    .clickable { onRefreshModels() }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                } else {
                    val maxModelListHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.62f).dp
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxModelListHeight)
                            .verticalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(20.dp))
                            .background(ClayColors.SurfaceSoft)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(20.dp))
                    ) {
                        baseModels.forEachIndexed { idx, baseOpt ->
                            val isCurrent = baseOpt.familyKey.equals(activeBaseKey, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isCurrent) VenomColors.CyanAccent.copy(alpha = 0.10f) else Color.Transparent)
                                    .clickable {
                                        val (chosenId, chosenEff) = com.venomai.free.taskagent.AgyModelAndImageHelpers
                                            .resolveModelVariantForBase(baseOpt, activeEffort)
                                        showSheet = false
                                        onSelectModel(chosenId)
                                        if (onSelectEffort != null && chosenEff != activeEffort) {
                                            onSelectEffort(chosenId, chosenEff)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = baseOpt.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (baseOpt.supportedEfforts.isNotEmpty()) {
                                        Text(
                                            text = "Effort: ${baseOpt.supportedEfforts.joinToString(" · ")}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = VenomColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isCurrent) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_check),
                                        contentDescription = "Selected",
                                        tint = VenomColors.CyanAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.size(16.dp))
                                }
                            }
                            if (idx < baseModels.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .height(1.dp)
                                        .background(VenomColors.GlassBorderSubtle)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    if (showEffortSheet && onSelectEffort != null) {
        val effSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val embedded = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.modelHasEmbeddedEffort(cleanCurrent)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showEffortSheet = false },
            sheetState = effSheetState,
            containerColor = ClayColors.SurfaceWhite,
            contentColor = VenomColors.TextPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 38.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassBorderSubtle)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Reasoning Effort",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "agy --effort",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(20.dp))
                ) {
                    com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.SUPPORTED_EFFORT_OPTIONS.forEachIndexed { idx, opt ->
                        val isSelected = activeEffort.equals(opt.id, ignoreCase = true)
                        val accent = when (opt.id) {
                            "xhigh" -> VenomColors.VioletAccent
                            "high" -> VenomColors.CyanAccent
                            "medium" -> VenomColors.EmeraldAccent
                            "low" -> VenomColors.TextSecondary
                            else -> VenomColors.TextMuted
                        }
                        val (nextModel, nextEff) = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.resolveModelForEffort(
                            currentModel = cleanCurrent,
                            targetEffort = opt.id,
                            availableModels = availableModels
                        )
                        val switchesSibling = embedded && !nextModel.equals(cleanCurrent, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) accent.copy(alpha = 0.10f) else Color.Transparent)
                                .clickable {
                                    showEffortSheet = false
                                    onSelectEffort(nextModel, nextEff)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                    if (switchesSibling) {
                                        Text(
                                            text = "Model variant",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            color = VenomColors.CyanAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Text(
                                    text = opt.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = "Selected",
                                    tint = accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Spacer(modifier = Modifier.size(16.dp))
                            }
                        }
                        if (idx < com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.SUPPORTED_EFFORT_OPTIONS.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(1.dp)
                                    .background(VenomColors.GlassBorderSubtle)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 7. Source Citation Carousel + Inline Citation Pills (Chrome Custom Tab + Long-Press)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AgySourceCarousel(
    citations: List<AgySourceCitation>,
    onCopyLink: (String) -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (citations.isEmpty()) return
    val context = LocalContext.current
    val tabColor = VenomColors.MidnightSurface.toArgb()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Sources (${citations.size})",
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextMuted,
            fontWeight = FontWeight.SemiBold
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(citations, key = { "cit_${it.index}_${it.url}" }) { cit ->
                var showMenu by remember { mutableStateOf(false) }
                val siteLabel = cit.siteName.ifBlank {
                    runCatching { Uri.parse(cit.url).host.orEmpty().removePrefix("www.") }.getOrDefault("web")
                }
                Box {
                    Column(
                        modifier = Modifier
                            .width(176.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ClayColors.SurfaceWhite)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                            .combinedClickable(
                                onClick = { openInCustomTabOrBrowser(context, cit.url, tabColor) },
                                onLongClick = { showMenu = true }
                            )
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(VenomColors.CyanAccent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${cit.index}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = VenomColors.CyanAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = siteLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = VenomColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = cit.title.ifBlank { siteLabel },
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        modifier = Modifier.background(ClayColors.SurfaceWhite)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Copy link", color = VenomColors.TextPrimary) },
                            onClick = { showMenu = false; onCopyLink(cit.url) }
                        )
                        DropdownMenuItem(
                            text = { Text("Open external", color = VenomColors.TextPrimary) },
                            onClick = {
                                showMenu = false
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cit.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure { onFeedback("Could not open link.") }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share", color = VenomColors.TextPrimary) },
                            onClick = {
                                showMenu = false
                                runCatching {
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, cit.url)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Share source").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 8. Adaptive Rich Output: Code Cards, KPI Cards, Interactive Checklists, Citations
// ---------------------------------------------------------------------------

sealed class AgyRichBlock {
    data class Heading(val level: Int, val text: String) : AgyRichBlock()
    data class Code(val language: String, val content: String) : AgyRichBlock()
    data class Checklist(val items: List<Pair<Boolean, String>>) : AgyRichBlock()
    data class Metrics(val pairs: List<Pair<String, String>>) : AgyRichBlock()
    data class Paragraph(val text: String) : AgyRichBlock()
}

fun parseAgyRichBlocks(raw: String): List<AgyRichBlock> {
    val lines = raw.replace("\r\n", "\n").split('\n')
    val out = ArrayList<AgyRichBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trim = line.trim()
        when {
            trim.startsWith("```") -> {
                val lang = trim.removePrefix("```").trim().ifBlank { "code" }
                val sb = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    sb.append(lines[i]).append('\n')
                    i++
                }
                out.add(AgyRichBlock.Code(lang, sb.toString().trimEnd()))
            }
            trim.startsWith("- [ ] ") || trim.startsWith("- [x] ") || trim.startsWith("- [X] ") -> {
                val items = mutableListOf<Pair<Boolean, String>>()
                while (i < lines.size) {
                    val t = lines[i].trim()
                    when {
                        t.startsWith("- [ ] ") -> items.add(false to t.removePrefix("- [ ] ").trim())
                        t.startsWith("- [x] ") || t.startsWith("- [X] ") -> items.add(true to t.substring(6).trim())
                        else -> break
                    }
                    i++
                }
                out.add(AgyRichBlock.Checklist(items))
                continue
            }
            trim.startsWith("|") && trim.endsWith("|") && trim.count { it == '|' } >= 3 -> {
                val kpis = mutableListOf<Pair<String, String>>()
                while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().endsWith("|")) {
                    val row = lines[i].trim().trim('|').split('|').map { it.trim() }
                    if (row.size >= 2 && row.none { it.all { ch -> ch == '-' || ch == ':' || ch == ' ' } }) {
                        if (!(kpis.isEmpty() && (row[0].equals("Metric", true) || row[0].equals("Key", true)))) {
                            kpis.add(row[0] to row[1])
                        }
                    }
                    i++
                }
                if (kpis.isNotEmpty()) out.add(AgyRichBlock.Metrics(kpis))
                continue
            }
            trim.startsWith("### ") -> out.add(AgyRichBlock.Heading(3, trim.removePrefix("### ").trim()))
            trim.startsWith("## ") -> out.add(AgyRichBlock.Heading(2, trim.removePrefix("## ").trim()))
            trim.startsWith("# ") -> out.add(AgyRichBlock.Heading(1, trim.removePrefix("# ").trim()))
            trim.isNotBlank() -> {
                val sb = StringBuilder(line)
                while (i + 1 < lines.size) {
                    val next = lines[i + 1].trim()
                    if (next.isBlank() || next.startsWith("```") || next.startsWith("#") ||
                        next.startsWith("- [ ] ") || next.startsWith("- [x] ") || next.startsWith("- [X] ") ||
                        (next.startsWith("|") && next.endsWith("|"))
                    ) break
                    sb.append('\n').append(lines[++i])
                }
                out.add(AgyRichBlock.Paragraph(sb.toString()))
            }
        }
        i++
    }
    return out
}

@Composable
fun AgyAdaptiveRichMarkdown(
    markdown: String,
    citations: List<AgySourceCitation> = emptyList(),
    webSearchEnabled: Boolean = false,
    onRunCode: ((String) -> Unit)? = null,
    onApplyDiff: ((String) -> Unit)? = null,
    onFeedback: (String) -> Unit = {},
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    com.venomai.free.ui.components.RichAgyMarkdownRenderer(
        markdown = markdown,
        citations = citations,
        webSearchEnabled = webSearchEnabled,
        onRunCode = onRunCode,
        onApplyDiff = onApplyDiff,
        onFeedback = onFeedback,
        onLongPress = onLongPress,
        modifier = modifier
    )
}

// ---------------------------------------------------------------------------
// 9. Long-Press Message Action Menu
// ---------------------------------------------------------------------------

@Composable
fun AgyLongPressMessageMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
    onRegenerate: () -> Unit,
    onFork: () -> Unit,
    onShare: () -> Unit,
    onSaveToMemory: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(VenomColors.MidnightSurface)
    ) {
        DropdownMenuItem(text = { Text("Copy", color = VenomColors.TextPrimary) }, onClick = { onDismiss(); onCopy() })
        DropdownMenuItem(text = { Text("Regenerate", color = VenomColors.TextPrimary) }, onClick = { onDismiss(); onRegenerate() })
        if (onEdit != null) {
            DropdownMenuItem(text = { Text("Edit", color = VenomColors.TextPrimary) }, onClick = { onDismiss(); onEdit() })
        }
        DropdownMenuItem(text = { Text("Share", color = VenomColors.TextPrimary) }, onClick = { onDismiss(); onShare() })
        DropdownMenuItem(text = { Text("Fork", color = VenomColors.TextPrimary) }, onClick = { onDismiss(); onFork() })
        HorizontalDivider(color = VenomColors.GlassBorderSubtle)
        DropdownMenuItem(text = { Text("Save to Memory", color = VenomColors.CyanAccent) }, onClick = { onDismiss(); onSaveToMemory() })
        if (onDelete != null) {
            DropdownMenuItem(text = { Text("Delete", color = VenomColors.CrimsonAccent) }, onClick = { onDismiss(); onDelete() })
        }
    }
}

// ---------------------------------------------------------------------------
// 10. Dedicated Real State Banners (Offline, Starting, Error, Cancelled, Quota)
// ---------------------------------------------------------------------------

@Composable
fun AgyRealStateBanner(
    isOffline: Boolean,
    isEngineStarting: Boolean,
    isQuotaExceeded: Boolean,
    quotaResetLabel: String?,
    lastErrorMessage: String?,
    isLastMessageCancelled: Boolean,
    onRetry: () -> Unit,
    onViewErrorLog: () -> Unit,
    onResumeCancelled: () -> Unit,
    onEditAndResend: () -> Unit,
    onSwitchModel: () -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        isOffline -> {
            BannerCard(
                accent = VenomColors.AmberAccent,
                iconRes = R.drawable.ic_circle_alert,
                title = "Offline — waiting for network",
                detail = "Will auto-retry once internet connection returns.",
                modifier = modifier
            ) {
                TextButton(onClick = onRetry) {
                    Text("Retry", color = VenomColors.AmberAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
        isEngineStarting -> {
            // Add-on Requirement: ZERO visible "Connecting..." / "Engine starting / reconnecting..." text!
            AgyConnectingDotWave(modifier = modifier)
        }
        isQuotaExceeded -> {
            BannerCard(
                accent = VenomColors.AmberAccent,
                iconRes = R.drawable.ic_circle_alert,
                title = "Quota exceeded / Rate limit",
                detail = quotaResetLabel?.takeIf { it.isNotBlank() } ?: "Switch model or wait for reset.",
                modifier = modifier
            ) {
                TextButton(onClick = onSwitchModel) {
                    Text("Switch Model", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
        !lastErrorMessage.isNullOrBlank() -> {
            BannerCard(
                accent = VenomColors.CrimsonAccent,
                iconRes = R.drawable.ic_circle_alert,
                title = "Task failed",
                detail = lastErrorMessage,
                modifier = modifier
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onRetry) {
                        Text("Retry", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onViewErrorLog) {
                        Text("View Error Log", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        isLastMessageCancelled -> {
            BannerCard(
                accent = VenomColors.TextSecondary,
                iconRes = R.drawable.ic_stop_squircle,
                title = "Task stopped",
                detail = "Resume where it stopped or edit your prompt.",
                modifier = modifier
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onResumeCancelled) {
                        Text("Resume", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onEditAndResend) {
                        Text("Edit & Resend", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun BannerCard(
    accent: Color,
    iconRes: Int,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.11f))
            .border(1.dp, accent.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            actions()
        }
    }
}
