package com.venomai.free.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.AgyRuleFileInfo
import com.venomai.free.taskagent.AgyRulesEngine
import com.venomai.free.terminal.VenomLinuxSandbox
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Official Google Antigravity CLI Rules Manager (native paths):
 * - Global: ~/.gemini/AGENTS.md, ~/.gemini/GEMINI.md, ~/.gemini/config/rules/ (flat .md scan)
 * - Workspace: <project>/AGENTS.md, <project>/GEMINI.md, <project>/.agents/rules/ (flat .md scan)
 * Live 24,000-byte meter, YAML trigger validation, @reference awareness, Create/Edit/Toggle.
 */
@Composable
fun AgyRulesManagerScreen(
    customWorkspacePath: String,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var ruleFiles by remember { mutableStateOf<List<AgyRuleFileInfo>>(emptyList()) }
    var editingPath by remember { mutableStateOf<String?>(null) }
    var editingContent by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }

    val homeDir = remember {
        File(System.getProperty("user.home") ?: context.filesDir.absolutePath)
    }
    val projectDir = remember(customWorkspacePath) {
        val candidate = customWorkspacePath.trim().takeIf { it.isNotBlank() }?.let { File(it) }
        if (candidate != null && candidate.exists()) candidate else VenomLinuxSandbox.getBigWorkspaceRoot(context)
    }

    LaunchedEffect(refreshTick, projectDir.absolutePath) {
        ruleFiles = withContext(Dispatchers.IO) {
            AgyRulesEngine.scanNativeRuleFiles(homeDir, projectDir)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Native Antigravity Rules",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "24,000-byte limit per file • YAML trigger validation",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Button(
                    onClick = { showCreateDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    )
                ) {
                    Text("+ Rule", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Global: ~/.gemini/  •  Workspace: ${projectDir.name}/.agents/rules/",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                color = VenomColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (ruleFiles.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = 16.dp) {
                Text(
                    text = "No rule files found yet. Tap '+ Rule' to create AGENTS.md, GEMINI.md, or a triggered .agents/rules/*.md file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
        } else {
            ruleFiles.forEach { info ->
                val ratio = (info.byteCount.toFloat() / AgyRulesEngine.MAX_RULE_BYTES.toFloat()).coerceIn(0f, 1f)
                val barColor = when {
                    info.byteCount > AgyRulesEngine.MAX_RULE_BYTES -> VenomColors.CrimsonAccent
                    ratio >= AgyRulesEngine.NEAR_LIMIT_RATIO -> VenomColors.AmberAccent
                    else -> VenomColors.EmeraldAccent
                }
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    padding = 12.dp,
                    onClick = {
                        scope.launch {
                            val txt = withContext(Dispatchers.IO) {
                                runCatching { File(info.path).readText(StandardCharsets.UTF_8) }.getOrDefault("")
                            }
                            editingPath = info.path
                            editingContent = txt
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = info.displayName.removeSuffix(".disabled"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = info.scope,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = VenomColors.CyanAccent,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                            Text(
                                text = "${info.byteCount} / ${AgyRulesEngine.MAX_RULE_BYTES} B" +
                                    (info.trigger?.let { " • trigger: $it" } ?: ""),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                                color = if (info.warningCount > 0) VenomColors.AmberAccent else VenomColors.TextMuted
                            )
                        }
                        Switch(
                            checked = info.enabled,
                            onCheckedChange = { enable ->
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        val src = File(info.path)
                                        val dst = if (enable) {
                                            File(info.path.removeSuffix(".disabled"))
                                        } else {
                                            File("${info.path.removeSuffix(".disabled")}.disabled")
                                        }
                                        runCatching { src.renameTo(dst) }
                                    }
                                    refreshTick++
                                    onFeedback(if (enable) "Rule enabled." else "Rule disabled.")
                                }
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                        color = barColor,
                        trackColor = ClayColors.SurfaceSoft
                    )
                    if (info.warningCount > 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_circle_alert),
                                contentDescription = null,
                                tint = VenomColors.AmberAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "${info.warningCount} warning(s) — tap to inspect & fix",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.AmberAccent
                            )
                        }
                    }
                }
            }
        }
    }

    // Rule Editor Dialog
    editingPath?.let { targetPath ->
        val validation = remember(targetPath, editingContent) {
            AgyRulesEngine.validateRuleFile(targetPath, editingContent)
        }
        AlertDialog(
            onDismissRequest = { editingPath = null },
            containerColor = ClayColors.SurfaceWhite,
            title = {
                Text(
                    text = File(targetPath).name.removeSuffix(".disabled"),
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${validation.byteCount} / ${validation.maxBytes} bytes",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (validation.isOverLimit) VenomColors.CrimsonAccent else VenomColors.TextSecondary
                    )
                    LinearProgressIndicator(
                        progress = { (validation.byteCount.toFloat() / validation.maxBytes.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (validation.isOverLimit) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent,
                        trackColor = ClayColors.SurfaceSoft
                    )
                    validation.warnings.forEach { w ->
                        Text(text = "• $w", style = MaterialTheme.typography.labelSmall, color = VenomColors.AmberAccent)
                    }
                    if (validation.atReferences.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            validation.atReferences.forEach { ref ->
                                Text(
                                    text = "@$ref",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = VenomColors.CyanAccent,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = editingContent,
                        onValueChange = { editingContent = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 280.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ClayColors.SurfaceSoft,
                            unfocusedContainerColor = ClayColors.SurfaceSoft,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary,
                            focusedBorderColor = VenomColors.CyanAccent,
                            unfocusedBorderColor = VenomColors.GlassBorderSubtle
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
                TextButton(onClick = { editingPath = null }) { Text("Cancel", color = VenomColors.TextSecondary) }
            }
        )
    }

    // Create Rule Dialog
    if (showCreateDialog) {
        var newName by remember { mutableStateOf("coding-standards.md") }
        var isGlobal by remember { mutableStateOf(false) }
        var trigger by remember { mutableStateOf("always_on") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = ClayColors.SurfaceWhite,
            title = { Text("Create Rule File", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { isGlobal = false }, modifier = Modifier.weight(1f)) {
                            Text("Workspace", color = if (!isGlobal) VenomColors.CyanAccent else VenomColors.TextSecondary)
                        }
                        OutlinedButton(onClick = { isGlobal = true }, modifier = Modifier.weight(1f)) {
                            Text("Global", color = if (isGlobal) VenomColors.CyanAccent else VenomColors.TextSecondary)
                        }
                    }
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text("Filename (.md)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Trigger frontmatter", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AgyRulesEngine.VALID_TRIGGERS.forEach { t ->
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (trigger == t) VenomColors.VioletAccent else ClayColors.SurfaceSoft)
                                    .clickable { trigger = t }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = t,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (trigger == t) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newName.trim().let { if (it.endsWith(".md")) it else "$it.md" }
                    val dir = if (isGlobal) File(homeDir, ".gemini/config/rules") else File(projectDir, ".agents/rules")
                    val target = File(dir, clean)
                    val template = "---\ntrigger: $trigger\n---\n\n# ${clean.removeSuffix(".md")}\n\nWrite concise instructions here.\n"
                    showCreateDialog = false
                    editingPath = target.absolutePath
                    editingContent = template
                }) { Text("Create", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel", color = VenomColors.TextSecondary) }
            }
        )
    }
}
