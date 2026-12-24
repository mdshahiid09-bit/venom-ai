package com.venomai.free.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.AgyAgentCardState
import com.venomai.free.taskagent.AgyAgentRole
import com.venomai.free.taskagent.AgyAgentRunStatus
import com.venomai.free.taskagent.AgyConflictResolution
import com.venomai.free.taskagent.AgyExecutionMode
import com.venomai.free.taskagent.AgyFileConflict
import com.venomai.free.taskagent.AgyMultiAgentHelpers
import com.venomai.free.taskagent.AgyMultiAgentUiState
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

/**
 * Clean, theme-native 4-Agent System panel inside Chat -> Task Tab
 * (accessed via the Phase 1 Drawer -> Agents -> Active Agent View slot).
 * Auto-adapts Light Clay Pastel <-> Dark Obsidian Glass.
 */
@Composable
fun AgyMultiAgentPanel(
    state: AgyMultiAgentUiState,
    onBack: () -> Unit,
    onSelectMode: (AgyExecutionMode) -> Unit,
    onToggleParallelRole: (AgyAgentRole) -> Unit,
    onGoalChanged: (String) -> Unit,
    onRunAgents: () -> Unit,
    onCancelRun: () -> Unit,
    onRetryAgent: (AgyAgentRole) -> Unit,
    onToggleAgentLogs: (AgyAgentRole) -> Unit,
    onResolveConflict: (AgyFileConflict, AgyConflictResolution) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(ClayColors.SurfaceSoft)
                    .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_back),
                    contentDescription = "Back to Task chat",
                    tint = VenomColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Multi-Agent Studio",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (state.mode == AgyExecutionMode.SEQUENTIAL) {
                        "Planner → Coder → Tester → Reviewer"
                    } else {
                        "Run independent agents concurrently"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (state.isRunning) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "RUNNING",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Mode Selector + Goal + Run/Cancel Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = 14.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ClayColors.SurfaceSoft)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AgyExecutionMode.entries.forEach { mode ->
                    val active = state.mode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (active) VenomColors.VioletAccent else Color.Transparent)
                            .clickable(enabled = !state.isRunning) { onSelectMode(mode) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (state.mode == AgyExecutionMode.PARALLEL) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AgyAgentRole.SEQUENTIAL_ORDER.forEach { role ->
                        val selected = role in state.selectedParallelRoles
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) VenomColors.CyanAccent.copy(alpha = 0.18f) else ClayColors.SurfaceSoft
                                )
                                .border(
                                    1.dp,
                                    if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable(enabled = !state.isRunning) { onToggleParallelRole(role) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = role.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = state.taskGoal,
                onValueChange = onGoalChanged,
                enabled = !state.isRunning,
                label = { Text("Task goal", style = MaterialTheme.typography.labelMedium) },
                placeholder = { Text("Describe the coding or audit task...", color = VenomColors.TextMuted) },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ClayColors.SurfaceSoft,
                    unfocusedContainerColor = ClayColors.SurfaceSoft,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary,
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    cursorColor = VenomColors.CyanAccent
                )
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.isRunning) {
                    OutlinedButton(
                        onClick = onCancelRun,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = null,
                            tint = VenomColors.CrimsonAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cancel Run", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onRunAgents,
                        enabled = state.taskGoal.trim().isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.VioletAccent,
                            contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_bolt),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Run ${state.mode.label}",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Scrollable Conflicts + 4 Per-Agent Cards
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.pendingConflicts.isNotEmpty()) {
                items(
                    state.pendingConflicts,
                    key = { "conflict_${it.filePath}_${it.conflictingAgent.id}" }
                ) { conflict ->
                    ConflictWarningCard(
                        conflict = conflict,
                        onKeep = { onResolveConflict(conflict, AgyConflictResolution.KEEP_EXISTING) },
                        onRetry = { onResolveConflict(conflict, AgyConflictResolution.RETRY_AGENT) },
                        onSkip = { onResolveConflict(conflict, AgyConflictResolution.SKIP_FILE) }
                    )
                }
            }

            items(AgyAgentRole.SEQUENTIAL_ORDER, key = { "agent_${it.id}" }) { role ->
                val card = state.agents[role] ?: AgyAgentCardState(role)
                AgentStatusCard(
                    card = card,
                    onToggleLogs = { onToggleAgentLogs(role) },
                    onRetry = { onRetryAgent(role) },
                    retryEnabled = !state.isRunning && state.taskGoal.isNotBlank()
                )
            }

            item(key = "shared_ctx_footer") {
                if (state.sharedContext.touchedFiles.isNotEmpty()) {
                    GlassCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
                        Text(
                            text = "Shared Context • ${state.sharedContext.touchedFiles.size} file(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        state.sharedContext.touchedFiles.entries.take(8).forEach { (path, owner) ->
                            Text(
                                text = "• $path (${owner.displayName})",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                                color = VenomColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictWarningCard(
    conflict: AgyFileConflict,
    onKeep: () -> Unit,
    onRetry: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(VenomColors.AmberAccent.copy(alpha = 0.12f))
            .border(1.dp, VenomColors.AmberAccent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_warning),
                contentDescription = null,
                tint = VenomColors.AmberAccent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "File Conflict Warning",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.AmberAccent,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = "${conflict.conflictingAgent.displayName} attempted to modify a file owned by ${conflict.existingOwner.displayName}:",
            style = MaterialTheme.typography.bodySmall,
            color = VenomColors.TextPrimary
        )
        Text(
            text = conflict.filePath,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = VenomColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onKeep, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                Text("Keep", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                Text("Retry", color = VenomColors.CyanAccent, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            OutlinedButton(onClick = onSkip, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                Text("Skip", color = VenomColors.AmberAccent, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun AgentStatusCard(
    card: AgyAgentCardState,
    onToggleLogs: () -> Unit,
    onRetry: () -> Unit,
    retryEnabled: Boolean
) {
    val statusColor = when (card.status) {
        AgyAgentRunStatus.IDLE -> VenomColors.TextMuted
        AgyAgentRunStatus.RUNNING -> VenomColors.CyanAccent
        AgyAgentRunStatus.PASSED -> VenomColors.EmeraldAccent
        AgyAgentRunStatus.FAILED -> VenomColors.CrimsonAccent
        AgyAgentRunStatus.CANCELLED -> VenomColors.AmberAccent
    }
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        padding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(statusColor.copy(alpha = 0.14f))
                    .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (card.status == AgyAgentRunStatus.RUNNING) {
                    CircularProgressIndicator(
                        color = statusColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        painter = painterResource(
                            id = when (card.status) {
                                AgyAgentRunStatus.PASSED -> R.drawable.ic_check
                                AgyAgentRunStatus.FAILED -> R.drawable.ic_error
                                AgyAgentRunStatus.CANCELLED -> R.drawable.ic_close
                                else -> R.drawable.ic_layers
                            }
                        ),
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.role.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = card.role.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = card.status.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.Bold
                )
                if (card.elapsedMs > 0L) {
                    Text(
                        text = AgyMultiAgentHelpers.formatElapsedLabel(card.elapsedMs),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = VenomColors.TextMuted
                    )
                }
            }
        }

        if (card.summary.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = card.summary,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextPrimary
            )
        }
        if (!card.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = card.errorMessage,
                style = MaterialTheme.typography.labelSmall,
                color = statusColor
            )
        }

        // Actions: Collapsible Logs (collapsed by default) + Retry on FAILED/CANCELLED
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onToggleLogs) {
                Text(
                    text = if (card.logsExpanded) "Hide logs" else "Logs (${card.logEntries.size})",
                    color = VenomColors.CyanAccent,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if ((card.status == AgyAgentRunStatus.FAILED || card.status == AgyAgentRunStatus.CANCELLED) && retryEnabled) {
                TextButton(onClick = onRetry) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_refresh),
                        contentDescription = null,
                        tint = VenomColors.VioletAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Retry", color = VenomColors.VioletAccent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        AnimatedVisibility(visible = card.logsExpanded) {
            Column {
                HorizontalDivider(color = VenomColors.GlassBorderSubtle)
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp, max = 160.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                        .padding(8.dp)
                ) {
                    if (card.logEntries.isEmpty()) {
                        Text(
                            text = "No output recorded yet.",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = VenomColors.TextMuted
                        )
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(card.logEntries, key = { it.id }) { line ->
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp
                                    ),
                                    color = VenomColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
