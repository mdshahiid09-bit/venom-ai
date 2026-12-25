package com.venomai.free.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.taskagent.AgySessionRecord
import com.venomai.free.taskagent.TaskAgentUiState
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors

/**
 * Real working Agent Monitor (replaces "Phase 3 multi-agent soon" placeholder in Left Drawer).
 * Shows active running agent(s), session history, live status, and instant session switch/stop.
 */
@Composable
fun AgyAgentMonitorDialog(
    taskState: TaskAgentUiState,
    onSwitchSession: (String) -> Unit,
    onStopSession: (String) -> Unit,
    onNewAgentSession: () -> Unit,
    onDismiss: () -> Unit
) {
    val activeRuns = taskState.sessions.filter { it.id in taskState.runningSessionIds }
    val history = taskState.sessions.sortedByDescending { it.updatedAtMs }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClayColors.SurfaceWhite,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Agent Monitor", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    text = "${activeRuns.size} active",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (activeRuns.isNotEmpty()) VenomColors.CyanAccent else VenomColors.TextMuted,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "am_active_hdr") {
                    Text("ACTIVE AGENTS", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = VenomColors.TextMuted, fontWeight = FontWeight.Bold)
                }
                if (activeRuns.isEmpty()) {
                    item(key = "am_no_active") {
                        Text("No agents currently running.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
                    }
                } else {
                    items(activeRuns, key = { "active_${it.id}" }) { rec ->
                        AgentMonitorRow(
                            rec = rec,
                            isCurrent = rec.id == taskState.activeSessionId,
                            isRunning = true,
                            stepLabel = taskState.runningSessionStepLabels[rec.id] ?: "Running...",
                            onOpen = { onSwitchSession(rec.id); onDismiss() },
                            onStop = { onStopSession(rec.id) }
                        )
                    }
                }

                item(key = "am_hist_hdr") {
                    Text(
                        "HISTORY (${history.size})",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = VenomColors.TextMuted,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(history, key = { "hist_${it.id}" }) { rec ->
                    val running = rec.id in taskState.runningSessionIds
                    val hasErr = rec.messages.lastOrNull()?.isError == true
                    AgentMonitorRow(
                        rec = rec,
                        isCurrent = rec.id == taskState.activeSessionId,
                        isRunning = running,
                        stepLabel = when {
                            running -> taskState.runningSessionStepLabels[rec.id] ?: "Running..."
                            hasErr -> "Last turn failed"
                            else -> "${rec.messages.size} msg(s)"
                        },
                        onOpen = { onSwitchSession(rec.id); onDismiss() },
                        onStop = if (running) ({ onStopSession(rec.id) }) else null
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onNewAgentSession(); onDismiss() }) {
                    Text("+ New Agent", color = VenomColors.VioletAccent, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onDismiss) { Text("Close", color = VenomColors.CyanAccent) }
            }
        }
    )
}

@Composable
private fun AgentMonitorRow(
    rec: AgySessionRecord,
    isCurrent: Boolean,
    isRunning: Boolean,
    stepLabel: String,
    onOpen: () -> Unit,
    onStop: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) VenomColors.VioletAccent.copy(alpha = 0.14f) else ClayColors.SurfaceSoft)
            .border(1.dp, if (isCurrent) VenomColors.VioletAccent.copy(alpha = 0.45f) else VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isRunning) {
            CircularProgressIndicator(color = VenomColors.CyanAccent, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        } else {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (isCurrent) VenomColors.EmeraldAccent else VenomColors.TextMuted))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(rec.title.ifBlank { "Untitled task" }, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stepLabel, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = VenomColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onStop != null) {
            Text(
                text = "Stop",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CrimsonAccent,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onStop).padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
