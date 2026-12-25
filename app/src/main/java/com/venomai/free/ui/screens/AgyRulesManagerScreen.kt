package com.venomai.free.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.AgyRuleFileInfo
import com.venomai.free.taskagent.AgyRulesEngine
import com.venomai.free.terminal.VenomLinuxSandbox
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Clean minimal Rules Manager matching live System | Light | Dark theme:
 * - Zero dev jargon (no byte-limit bars, no YAML warnings, no truncated paths).
 * - Empty state + real list of rule files from ~/.gemini/ and active project.
 * - Tap to edit + Save + Delete (with confirmation).
 */
@Composable
fun AgyRulesManagerScreen(
    customWorkspacePath: String,
    createRequestTick: Int = 0,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var ruleFiles by remember { mutableStateOf<List<AgyRuleFileInfo>>(emptyList()) }
    var editingPath by remember { mutableStateOf<String?>(null) }
    var editingContent by remember { mutableStateOf("") }
    var pendingDeletePath by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val homeDir = remember {
        File(System.getProperty("user.home") ?: context.filesDir.absolutePath)
    }
    val projectDir = remember(customWorkspacePath) {
        val candidate = customWorkspacePath.trim().takeIf { it.isNotBlank() }?.let { File(it) }
        if (candidate != null && candidate.exists()) candidate else VenomLinuxSandbox.getBigWorkspaceRoot(context)
    }

    LaunchedEffect(createRequestTick) {
        if (createRequestTick > 0) showCreateDialog = true
    }

    LaunchedEffect(refreshTick, projectDir.absolutePath) {
        ruleFiles = withContext(Dispatchers.IO) {
            AgyRulesEngine.scanNativeRuleFiles(homeDir, projectDir)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (ruleFiles.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(ClayColors.SurfaceWhite)
                    .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(22.dp))
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "No rules yet",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "No rules yet. Tap + New to add instructions for Antigravity.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(ClayColors.SurfaceWhite)
                    .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(22.dp))
            ) {
                ruleFiles.forEachIndexed { idx, info ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    val txt = withContext(Dispatchers.IO) {
                                        runCatching { File(info.path).readText(StandardCharsets.UTF_8) }.getOrDefault("")
                                    }
                                    editingPath = info.path
                                    editingContent = txt
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = info.displayName.removeSuffix(".disabled"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (info.scope.equals("GLOBAL", ignoreCase = true)) "Global" else "Project",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextMuted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(VenomColors.CrimsonAccent.copy(alpha = 0.10f))
                                .clickable { pendingDeletePath = info.path },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_trash),
                                contentDescription = "Delete rule",
                                tint = VenomColors.CrimsonAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (idx < ruleFiles.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(1.dp)
                                .background(VenomColors.GlassBorderSubtle)
                        )
                    }
                }
            }
        }
    }

    // Rule Editor Dialog
    editingPath?.let { targetPath ->
        val existsOnDisk = remember(targetPath) { File(targetPath).exists() }
        AlertDialog(
            onDismissRequest = { editingPath = null },
            containerColor = ClayColors.SurfaceWhite,
            title = {
                Text(
                    text = File(targetPath).name.removeSuffix(".disabled"),
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                OutlinedTextField(
                    value = editingContent,
                    onValueChange = { editingContent = it },
                    placeholder = {
                        Text(
                            text = "Write instructions for Antigravity...",
                            color = VenomColors.TextMuted
                        )
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 300.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    shape = RoundedCornerShape(14.dp),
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
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val f = File(targetPath)
                                f.parentFile?.mkdirs()
                                f.writeText(editingContent, StandardCharsets.UTF_8)
                            }
                        }
                        editingPath = null
                        refreshTick++
                        onFeedback("Rule saved.")
                    }
                }) { Text("Save", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (existsOnDisk) {
                        TextButton(onClick = {
                            editingPath = null
                            pendingDeletePath = targetPath
                        }) { Text("Delete", color = VenomColors.CrimsonAccent) }
                    }
                    TextButton(onClick = { editingPath = null }) {
                        Text("Cancel", color = VenomColors.TextSecondary)
                    }
                }
            }
        )
    }

    // Delete Confirmation Dialog
    pendingDeletePath?.let { delPath ->
        AlertDialog(
            onDismissRequest = { pendingDeletePath = null },
            containerColor = ClayColors.SurfaceWhite,
            title = { Text("Delete rule?", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "Remove ${File(delPath).name.removeSuffix(".disabled")} permanently?",
                    color = VenomColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { File(delPath).delete() } }
                        pendingDeletePath = null
                        refreshTick++
                        onFeedback("Rule deleted.")
                    }
                }) { Text("Delete", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePath = null }) {
                    Text("Cancel", color = VenomColors.TextSecondary)
                }
            }
        )
    }

    // Create New Rule Dialog
    if (showCreateDialog) {
        var newName by remember { mutableStateOf("AGENTS.md") }
        var isGlobal by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = ClayColors.SurfaceWhite,
            title = { Text("New Rule", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayColors.SurfaceSoft)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(true to "Global", false to "Project").forEach { (globalOpt, label) ->
                            val active = isGlobal == globalOpt
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) ClayColors.SurfaceWhite else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable { isGlobal = globalOpt }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) VenomColors.TextPrimary else VenomColors.TextSecondary,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text("Filename", color = VenomColors.TextSecondary) },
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
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newName.trim().ifBlank { "AGENTS.md" }.let {
                        if (it.endsWith(".md", ignoreCase = true)) it else "$it.md"
                    }
                    val target = if (isGlobal) {
                        if (clean.equals("AGENTS.md", true) || clean.equals("GEMINI.md", true)) {
                            File(File(homeDir, ".gemini"), clean)
                        } else {
                            File(File(homeDir, ".gemini/config/rules"), clean)
                        }
                    } else {
                        if (clean.equals("AGENTS.md", true) || clean.equals("GEMINI.md", true)) {
                            File(projectDir, clean)
                        } else {
                            File(File(projectDir, ".agents/rules"), clean)
                        }
                    }
                    showCreateDialog = false
                    editingPath = target.absolutePath
                    editingContent = ""
                }) { Text("Create", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel", color = VenomColors.TextSecondary)
                }
            }
        )
    }
}
