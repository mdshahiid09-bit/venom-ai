package com.venomai.free.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val AgyCardBg = Color(0xFF0E1117)
private val AgyOutputBg = Color(0xFF070A0F)
private val AgyDivider = Color(0xFF1F2937)
private val AgyBorderDone = Color(0xFF283344)
private val AgyBorderActive = Color(0xFF38BDF8)
private val AgyBorderFailed = Color(0xFFEF4444)

private val AgyTextPrimary = Color(0xFFE6EDF3)
private val AgyTextSecondary = Color(0xFF9BA6B8)
private val AgyTextMuted = Color(0xFF6B778C)
private val AgyDoneGreen = Color(0xFF22C55E)
private val AgyActiveCyan = Color(0xFF38BDF8)
private val AgyActiveAmber = Color(0xFFF59E0B)
private val AgyFailRed = Color(0xFFEF4444)

@Composable
fun AgentProgressCard(
    state: AgentProgressCardState,
    modifier: Modifier = Modifier
) {
    val hasFailure = state.failedStepsCount > 0 ||
        state.actions.any { it.status == AgentStepStatus.FAILED }
    val borderColor = when {
        state.isRunning -> AgyBorderActive.copy(alpha = 0.72f)
        hasFailure -> AgyBorderFailed.copy(alpha = 0.65f)
        else -> AgyBorderDone
    }

    var liveElapsedMs by remember(state.messageId) { mutableLongStateOf(state.totalThoughtMs) }
    LaunchedEffect(state.messageId, state.isRunning) {
        if (state.isRunning) {
            val baseElapsed = state.totalThoughtMs
            val startedAt = System.currentTimeMillis()
            while (isActive) {
                liveElapsedMs = (baseElapsed + (System.currentTimeMillis() - startedAt))
                    .coerceAtLeast(state.totalThoughtMs)
                delay(100L)
            }
        } else {
            liveElapsedMs = state.totalThoughtMs
        }
    }
    LaunchedEffect(state.totalThoughtMs, state.isRunning) {
        if (!state.isRunning || state.totalThoughtMs > liveElapsedMs) {
            liveElapsedMs = state.totalThoughtMs
        }
    }

    var thoughtExpanded by remember(state.messageId) { mutableStateOf(false) }
    val expandedActions = remember(state.messageId) { mutableStateMapOf<String, Boolean>() }

    val pulseAlpha = if (state.isRunning) {
        val transition = rememberInfiniteTransition(label = "agy_pulse")
        val anim by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 720, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "agy_pulse_alpha"
        )
        anim
    } else {
        1f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AgyCardBg)
            .border(width = 0.6.dp, color = borderColor, shape = RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1. Thought row with live ticking timer (tap to expand/collapse summary)
        val hasSummary = state.thoughtSummary.isNotBlank()
        val thoughtLabel = buildString {
            append(if (state.isRunning) "Thinking for " else "Thought for ")
            append(AgentProgressUtils.formatElapsed(liveElapsedMs))
            if (hasSummary) {
                append(if (thoughtExpanded) " ▾" else " (...)")
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = hasSummary) { thoughtExpanded = !thoughtExpanded }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(
                        if (state.isRunning) AgyActiveCyan.copy(alpha = pulseAlpha)
                        else AgyTextMuted
                    )
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = thoughtLabel,
                color = if (state.isRunning) AgyTextPrimary else AgyTextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (state.isRunning) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        AnimatedVisibility(
            visible = thoughtExpanded && hasSummary,
            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
        ) {
            Text(
                text = state.thoughtSummary,
                color = AgyTextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, bottom = 2.dp)
            )
        }

        // 2. Action log rows with expandable raw output preview + 1-tap Copy
        if (state.actions.isNotEmpty()) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(AgyDivider)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.actions.forEach { action ->
                    key(action.id) {
                        val isExpanded = expandedActions[action.id] == true
                        AgentActionLogRow(
                            action = action,
                            pulseAlpha = pulseAlpha,
                            expanded = isExpanded,
                            onToggleExpand = {
                                if (action.detail.isNotBlank()) {
                                    expandedActions[action.id] = !isExpanded
                                }
                            }
                        )
                    }
                }
            }
        }

        // 3. Progress header + Live Checklist Stepper
        if (state.steps.isNotEmpty()) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(AgyDivider)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val headerDotColor = when {
                    state.isRunning -> AgyActiveAmber.copy(alpha = pulseAlpha)
                    hasFailure -> AgyFailRed
                    else -> AgyDoneGreen
                }
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(headerDotColor)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = state.progressHeaderText,
                    color = AgyTextPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Column(
                modifier = Modifier.padding(start = 2.dp, top = 1.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                state.steps.forEach { step ->
                    key(step.id) {
                        AgentChecklistStepRow(
                            step = step,
                            pulseAlpha = pulseAlpha
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentActionLogRow(
    action: AgentActionLog,
    pulseAlpha: Float,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val dotColor = when (action.status) {
        AgentStepStatus.DONE -> AgyDoneGreen
        AgentStepStatus.ACTIVE -> AgyActiveCyan.copy(alpha = pulseAlpha)
        AgentStepStatus.FAILED -> AgyFailRed
        AgentStepStatus.PENDING -> AgyTextMuted
    }
    val hasDetail = action.detail.isNotBlank()
    val verb = AgentProgressUtils.actionKindVerb(action.kind)
    val durationLabel = if (action.elapsedMs > 0L) AgentProgressUtils.formatElapsed(action.elapsedMs) else ""

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = hasDetail, onClick = onToggleExpand)
                .padding(vertical = 3.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = verb,
                color = AgyTextSecondary,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = action.title,
                color = if (action.status == AgentStepStatus.FAILED) Color(0xFFFCA5A5) else AgyTextPrimary,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (durationLabel.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = durationLabel,
                    color = AgyTextMuted,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
            }
            if (hasDetail) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (expanded) "▾" else "▸",
                    color = AgyTextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        AnimatedVisibility(
            visible = expanded && hasDetail,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
        ) {
            AgentOutputPreviewBox(
                detail = action.detail,
                isFailed = action.status == AgentStepStatus.FAILED
            )
        }
    }
}

@Composable
private fun AgentOutputPreviewBox(
    detail: String,
    isFailed: Boolean
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember(detail) { mutableStateOf(false) }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, top = 3.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(AgyOutputBg)
            .border(
                width = 0.6.dp,
                color = if (isFailed) AgyBorderFailed.copy(alpha = 0.45f) else AgyDivider,
                shape = RoundedCornerShape(8.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF131924))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isFailed) "error output" else "output",
                color = if (isFailed) Color(0xFFFCA5A5) else AgyTextMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF1E2636))
                    .clickable {
                        clipboard.setText(AnnotatedString(detail))
                        copied = true
                        scope.launch {
                            delay(1500L)
                            copied = false
                        }
                    }
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(
                        id = if (copied) R.drawable.ic_check else R.drawable.ic_copy
                    ),
                    contentDescription = if (copied) "Copied" else "Copy output",
                    tint = if (copied) AgyDoneGreen else AgyTextSecondary,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (copied) "Copied" else "Copy",
                    color = if (copied) AgyDoneGreen else AgyTextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 180.dp)
                .verticalScroll(vScroll)
                .horizontalScroll(hScroll)
                .padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            Text(
                text = detail,
                color = if (isFailed) Color(0xFFFECACA) else Color(0xFFD1DAE8),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun AgentChecklistStepRow(
    step: AgentChecklistStep,
    pulseAlpha: Float
) {
    val labelColor = when (step.status) {
        AgentStepStatus.PENDING -> AgyTextMuted
        AgentStepStatus.ACTIVE -> AgyTextPrimary
        AgentStepStatus.DONE -> AgyTextSecondary
        AgentStepStatus.FAILED -> Color(0xFFFCA5A5)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(12.dp)) {
            val radius = size.minDimension / 2f
            when (step.status) {
                AgentStepStatus.PENDING -> {
                    drawCircle(
                        color = AgyTextMuted,
                        radius = radius - 1.2.dp.toPx(),
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
                AgentStepStatus.ACTIVE -> {
                    drawCircle(
                        color = AgyActiveAmber.copy(alpha = 0.25f * pulseAlpha),
                        radius = radius
                    )
                    drawCircle(
                        color = AgyActiveAmber.copy(alpha = pulseAlpha),
                        radius = radius * 0.56f
                    )
                }
                AgentStepStatus.DONE -> {
                    drawCircle(
                        color = AgyDoneGreen,
                        radius = radius * 0.58f
                    )
                }
                AgentStepStatus.FAILED -> {
                    drawCircle(
                        color = AgyFailRed,
                        radius = radius * 0.58f
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = step.label,
            color = labelColor,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (step.status == AgentStepStatus.ACTIVE) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
