package com.venomai.free.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.taskagent.AgySafetyGuard
import com.venomai.free.taskagent.LogLineEntry
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors

/**
 * Multi-Tab Live Terminal Console:
 * - "Agy Logs" tab + "Interactive Shell" tab
 * - Command history chips + customizable quick-command chips
 * - Live exit-code pill
 * - Strict catastrophic command guard (blocks rm -rf /, mkfs, etc. EVEN in Full Access!)
 */
@Composable
fun AgyMultiTabConsoleDialog(
    agyLogEntries: List<LogLineEntry>,
    shellEntries: List<LogLineEntry>,
    isRunning: Boolean,
    lastExitCode: Int?,
    onRunCommand: (String) -> Unit,
    onFixErrorWithAgy: (String) -> Unit,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    var activeTab by remember { mutableStateOf("SHELL") } // "LOGS" or "SHELL"
    var cmdInput by remember { mutableStateOf("") }
    var blockedWarning by remember { mutableStateOf<String?>(null) }
    val historyChips = remember { mutableStateListOf<String>() }
    val quickChips = remember {
        mutableStateListOf("git status -sb", "git diff --stat", "node -v", "python3 --version", "ls -la")
    }
    var showAddChip by remember { mutableStateOf(false) }
    var newChipCmd by remember { mutableStateOf("") }

    fun executeSafe(raw: String) {
        val cmd = raw.trim()
        if (cmd.isEmpty()) return
        if (AgySafetyGuard.isCatastrophicCommand(cmd)) {
            blockedWarning = "BLOCKED by Safety Guard: '$cmd' is a catastrophic command and is disabled even in Full Access mode."
            return
        }
        blockedWarning = null
        if (cmd !in historyChips) {
            historyChips.add(0, cmd)
            if (historyChips.size > 10) historyChips.removeAt(historyChips.lastIndex)
        }
        cmdInput = ""
        onRunCommand(cmd)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClayColors.SurfaceWhite,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Live Terminal", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                if (lastExitCode != null) {
                    val ok = lastExitCode == 0
                    Text(
                        text = "EXIT $lastExitCode",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                        color = if (ok) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background((if (ok) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent).copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Tabs
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConsoleTabPill("Agy Logs", activeTab == "LOGS") { activeTab = "LOGS" }
                    ConsoleTabPill("Interactive Shell", activeTab == "SHELL") { activeTab = "SHELL" }
                }

                // Log Viewport
                val displayList = if (activeTab == "LOGS") agyLogEntries else shellEntries
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 150.dp, max = 250.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    if (displayList.isEmpty()) {
                        item(key = "empty_console") {
                            Text(
                                text = if (activeTab == "LOGS") "No Agy logs yet." else "ARM64 shell ready (git, python3, node, npm, curl, zip, grep, find).",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = VenomColors.TextMuted
                            )
                        }
                    } else {
                        items(displayList, key = { it.id }) { line ->
                            Text(
                                text = line.text,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                color = if (line.text.startsWith("[ERROR]") || line.text.contains("EXIT 1")) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent
                            )
                        }
                    }
                }

                blockedWarning?.let { warn ->
                    Text(
                        text = warn,
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (activeTab == "SHELL") {
                    // Quick-command chips (+ add custom)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickChips.forEach { qc ->
                            Text(
                                text = qc,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                                color = VenomColors.CyanAccent,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(VenomColors.CyanAccent.copy(alpha = 0.12f))
                                    .clickable(enabled = !isRunning) { executeSafe(qc) }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = "+ Chip",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = VenomColors.VioletAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(VenomColors.VioletAccent.copy(alpha = 0.14f))
                                .clickable { showAddChip = !showAddChip }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    if (showAddChip) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = newChipCmd,
                                onValueChange = { newChipCmd = it },
                                placeholder = { Text("Custom command") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                val c = newChipCmd.trim()
                                if (c.isNotEmpty() && c !in quickChips) {
                                    quickChips.add(c)
                                    onFeedback("Added chip: $c")
                                }
                                newChipCmd = ""
                                showAddChip = false
                            }) { Text("Add", color = VenomColors.CyanAccent) }
                        }
                    }
                    if (historyChips.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            historyChips.forEach { hc ->
                                Text(
                                    text = hc,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                                    color = VenomColors.TextSecondary,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(ClayColors.SurfaceSoft)
                                        .clickable { cmdInput = hc }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = cmdInput,
                            onValueChange = { cmdInput = it },
                            placeholder = { Text("e.g. git status -sb", color = VenomColors.TextMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ClayColors.SurfaceSoft,
                                unfocusedContainerColor = ClayColors.SurfaceSoft,
                                focusedTextColor = VenomColors.TextPrimary,
                                unfocusedTextColor = VenomColors.TextPrimary,
                                focusedBorderColor = VenomColors.CyanAccent,
                                unfocusedBorderColor = VenomColors.GlassBorderSubtle
                            )
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isRunning) VenomColors.GlassFillStrong else VenomColors.VioletAccent)
                                .clickable(enabled = !isRunning && cmdInput.isNotBlank()) { executeSafe(cmdInput) }
                                .padding(horizontal = 12.dp, vertical = 14.dp)
                        ) {
                            Text(if (isRunning) "..." else "Run", color = VenomColors.onAccent(VenomColors.VioletAccent), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lastExitCode != null && lastExitCode != 0 && shellEntries.isNotEmpty()) {
                    TextButton(onClick = {
                        val snippet = shellEntries.takeLast(30).joinToString("\n") { it.text }.take(1200)
                        onDismiss()
                        onFixErrorWithAgy(snippet)
                    }) {
                        Text("Fix with Agy", color = VenomColors.AmberAccent, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Close", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold) }
            }
        }
    )
}

@Composable
private fun ConsoleTabPill(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (active) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextSecondary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) VenomColors.VioletAccent else ClayColors.SurfaceSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}
