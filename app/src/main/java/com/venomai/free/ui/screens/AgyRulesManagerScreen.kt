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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
 * 6. Professional Rules Manager (Live System | Light | Dark glass UI):
 * - Search bar filtering by filename or scope
 * - Real Total / Active / Disabled summary strip
 * - Enable/Disable toggle per rule (renames .md <-> .md.disabled on IO)
 * - Create (+ New), Edit (scrollable dialog), Delete (confirm)
 * - Clean vector-icon empty state (ZERO dev jargon, ZERO emojis, ZERO triangles)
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
    var searchQuery by remember { mutableStateOf("") }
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

    val filteredRules = remember(ruleFiles, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) ruleFiles
        else ruleFiles.filter {
            it.displayName.removeSuffix(".disabled").contains(q, ignoreCase = true) ||
                it.scope.contains(q, ignoreCase = true)
        }
    }
    val activeCount = remember(ruleFiles) { ruleFiles.count { it.enabled } }
    val disabledCount = remember(ruleFiles) { ruleFiles.count { !it.enabled } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Real Search Bar + Summary Strip (only when rules exist)
        if (ruleFiles.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Search rules...",
                        color = VenomColors.TextMuted,
                        maxLines = 1
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_document),
                        contentDescription = null,
                        tint = VenomColors.TextMuted,
                        modifier = Modifier.size(17.dp)
                    )
                },
                trailingIcon = if (searchQuery.isNotBlank()) {
                    {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { searchQuery = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Clear search",
                                tint = VenomColors.TextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ClayColors.SurfaceWhite,
                    unfocusedContainerColor = ClayColors.SurfaceWhite,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary,
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    cursorColor = VenomColors.CyanAccent
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AgyMiniMetaChip(text = "${ruleFiles.size} total", accent = VenomColors.CyanAccent)
                AgyMiniMetaChip(text = "$activeCount active", accent = VenomColors.EmeraldAccent)
                if (disabledCount > 0) {
                    AgyMiniMetaChip(text = "$disabledCount paused", accent = VenomColors.TextMuted)
                }
            }
        }

        when {
            ruleFiles.isEmpty() -> {
                AgyGlassEmptyState(
                    iconRes = R.drawable.ic_document,
                    title = "No rules yet",
                    subtitle = "Add instructions to guide how Antigravity writes and edits for you.",
                    accent = VenomColors.VioletAccent,
                    actionLabel = "Create Rule",
                    onAction = { showCreateDialog = true }
                )
            }

            filteredRules.isEmpty() -> {
                AgyGlassEmptyState(
                    iconRes = R.drawable.ic_document,
                    title = "No matching rules",
                    subtitle = "Try another keyword or clear your search filter.",
                    accent = VenomColors.CyanAccent,
                    actionLabel = "Clear Search",
                    onAction = { searchQuery = "" }
                )
            }

            else -> {
                AgyGlassCard(cornerRadius = 22.dp, contentPadding = 0.dp) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        filteredRules.forEachIndexed { idx, info ->
                            val cleanName = info.displayName.removeSuffix(".disabled")
                            val isGlobal = info.scope.equals("GLOBAL", ignoreCase = true)
                            val scopeColor = if (isGlobal) VenomColors.CyanAccent else VenomColors.VioletAccent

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
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .alpha(if (info.enabled) 1f else 0.62f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(scopeColor.copy(alpha = 0.13f))
                                        .border(1.dp, scopeColor.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            id = if (isGlobal) R.drawable.ic_globe_web else R.drawable.ic_document
                                        ),
                                        contentDescription = null,
                                        tint = scopeColor,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = cleanName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (isGlobal) "Global" else "Project",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = scopeColor,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (info.enabled) "Active" else "Paused",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = if (info.enabled) VenomColors.EmeraldAccent else VenomColors.TextMuted
                                        )
                                    }
                                }

                                Switch(
                                    checked = info.enabled,
                                    onCheckedChange = { enable ->
                                        scope.launch {
                                            val ok = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    val src = File(info.path)
                                                    val targetName = if (enable) {
                                                        src.name.removeSuffix(".disabled")
                                                    } else {
                                                        if (src.name.endsWith(".disabled")) src.name else "${src.name}.disabled"
                                                    }
                                                    val dst = File(src.parentFile, targetName)
                                                    if (src.absolutePath != dst.absolutePath) {
                                                        if (dst.exists()) dst.delete()
                                                        src.renameTo(dst)
                                                    } else true
                                                }.getOrDefault(false)
                                            }
                                            if (ok) {
                                                refreshTick++
                                                onFeedback(if (enable) "Rule enabled." else "Rule paused.")
                                            } else {
                                                onFeedback("Could not update rule status.")
                                            }
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = VenomColors.EmeraldAccent,
                                        uncheckedThumbColor = VenomColors.TextSecondary,
                                        uncheckedTrackColor = VenomColors.GlassFillStrong,
                                        uncheckedBorderColor = VenomColors.GlassBorder
                                    )
                                )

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

                            if (idx < filteredRules.lastIndex) {
                                HorizontalDivider(
                                    color = VenomColors.GlassBorderSubtle,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Scrollable Rule Editor Dialog (fixed title & actions, scrollable editor body)
    editingPath?.let { targetPath ->
        val existsOnDisk = remember(targetPath) { File(targetPath).exists() }
        AlertDialog(
            onDismissRequest = { editingPath = null },
            containerColor = ClayColors.SurfaceWhite,
            modifier = Modifier.imePadding(),
            title = {
                Text(
                    text = File(targetPath).name.removeSuffix(".disabled"),
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = editingContent,
                        onValueChange = { editingContent = it },
                        placeholder = {
                            Text(
                                text = "Write instructions for Antigravity...",
                                color = VenomColors.TextMuted
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        ),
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
                }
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
                                    .background(if (active) ClayColors.SurfaceWhite else Color.Transparent)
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
                        label = { Text("Rule name", color = VenomColors.TextSecondary) },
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
