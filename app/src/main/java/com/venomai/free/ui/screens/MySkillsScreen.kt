package com.venomai.free.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.skills.SkillCategory
import com.venomai.free.skills.SkillDefinition
import com.venomai.free.skills.SkillPermissionDecision
import com.venomai.free.skills.SkillRiskAction
import com.venomai.free.skills.SkillRuntime
import com.venomai.free.skills.SkillSecurityGuard
import com.venomai.free.skills.SkillSource
import com.venomai.free.skills.SkillStore
import com.venomai.free.skills.SkillTriggerMode
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

/**
 * Full-Screen Venom Skills + Custom Skills Studio (inside Venom Lab).
 * Single Clean List with Search, Category Chips, ON/OFF switches, Form Builder,
 * Edit, Preview, Test Runner, Code-Level Permission Popup, Always-Confirm Delete,
 * and Paid SAF `.md` / `.zip` Import & Export.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MySkillsScreen(
    isPaidPlan: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { SkillRuntime.store(context) }
    val guard = remember { SkillRuntime.permissionGuard }

    var skills by remember { mutableStateOf(store.listAll()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<SkillCategory?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var editingSkill by remember { mutableStateOf<SkillDefinition?>(null) }
    var showBuilderDialog by remember { mutableStateOf(false) }
    var previewSkill by remember { mutableStateOf<SkillDefinition?>(null) }
    var pendingDeleteSkill by remember { mutableStateOf<SkillDefinition?>(null) }
    var pendingExportSkill by remember { mutableStateOf<SkillDefinition?>(null) }
    var testSkill by remember { mutableStateOf<SkillDefinition?>(null) }
    var permissionPromptAction by remember { mutableStateOf<Pair<SkillDefinition, SkillRiskAction>?>(null) }

    fun refresh() {
        skills = store.listAll()
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val name = uri.lastPathSegment?.lowercase().orEmpty()
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to open file")
            val result = if (name.endsWith(".zip")) {
                store.importFromZipBytes(bytes, isPaidPlan)
            } else {
                store.importFromMarkdown(bytes.toString(Charsets.UTF_8), isPaidPlan)
            }
            if (result.ok && result.skill != null) {
                refresh()
                errorMessage = null
                statusMessage = "Imported '${result.skill.name}' (defaults OFF — preview before enabling)."
                previewSkill = result.skill
            } else {
                errorMessage = result.error
            }
        }.onFailure { err ->
            errorMessage = "Import failed: ${err.message ?: "unknown error"}"
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val target = pendingExportSkill ?: return@rememberLauncherForActivityResult
        pendingExportSkill = null
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val md = store.exportMarkdown(target)
            context.contentResolver.openOutputStream(uri)?.use { it.write(md.toByteArray(Charsets.UTF_8)) }
                ?: error("Unable to write file")
            errorMessage = null
            statusMessage = "Exported '${target.name}' as SKILL.md."
        }.onFailure { err ->
            errorMessage = "Export failed: ${err.message ?: "unknown error"}"
        }
    }

    val filtered = skills.filter { s ->
        val matchesQuery = searchQuery.isBlank() ||
            s.name.lowercase().contains(searchQuery.trim().lowercase()) ||
            s.description.lowercase().contains(searchQuery.trim().lowercase())
        val matchesCat = selectedCategory == null || s.category == selectedCategory
        matchesQuery && matchesCat
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = VenomColors.CyanAccent,
        unfocusedBorderColor = VenomColors.TextSecondary.copy(alpha = 0.4f),
        focusedTextColor = VenomColors.TextPrimary,
        unfocusedTextColor = VenomColors.TextPrimary
    )

    SectionScaffold(
        title = "Venom Skills Studio",
        subtitle = if (isPaidPlan) {
            "Built-in + unlimited custom SKILL.md & .md/.zip import/export"
        } else {
            "Free: Built-in + ${store.customCount()}/${SkillStore.FREE_CUSTOM_LIMIT} custom skills"
        },
        onBack = onBack
    ) {
        // Top Action Bar: Create + Import
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        editingSkill = null
                        showBuilderDialog = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                ) { Text("+ Create Skill", color = VenomColors.TextPrimary) }
                OutlinedButton(
                    onClick = {
                        if (!isPaidPlan) {
                            errorMessage = "Import .md/.zip requires PRO, MAX, or Admin plan."
                        } else {
                            importLauncher.launch(arrayOf("*/*"))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Import .md/.zip", color = VenomColors.TextPrimary) }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search skills...") },
                singleLine = true,
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All") }
                )
                SkillCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) }
                    )
                }
            }
            if (!statusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = VenomColors.EmeraldAccent)
            }
            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(errorMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = VenomColors.CrimsonAccent)
            }
        }

        // Single Clean List of Skills
        filtered.forEach { skill ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = when {
                    skill.needsPreviewBeforeEnable -> VenomColors.AmberAccent.copy(alpha = 0.75f)
                    skill.enabled -> VenomColors.EmeraldAccent.copy(alpha = 0.55f)
                    else -> VenomColors.TextSecondary.copy(alpha = 0.28f)
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(skill.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = VenomColors.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SkillBadge(skill.source.label, VenomColors.CyanAccent)
                            SkillBadge(skill.category.label, VenomColors.VioletAccent)
                            SkillBadge(skill.triggerMode.label, VenomColors.AmberAccent)
                        }
                    }
                    Switch(
                        checked = skill.enabled,
                        onCheckedChange = { enable ->
                            if (enable && skill.needsPreviewBeforeEnable) {
                                previewSkill = skill
                                statusMessage = "Preview imported SKILL.md content before enabling."
                            } else {
                                store.setEnabled(skill.id, enable)
                                refresh()
                            }
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = VenomColors.TextPrimary, checkedTrackColor = VenomColors.EmeraldAccent)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(skill.description, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { previewSkill = skill }, shape = RoundedCornerShape(10.dp)) {
                        Text("Preview", fontSize = 11.sp, color = VenomColors.TextPrimary)
                    }
                    OutlinedButton(onClick = { testSkill = skill }, shape = RoundedCornerShape(10.dp)) {
                        Text("Test", fontSize = 11.sp, color = VenomColors.EmeraldAccent)
                    }
                    if (skill.source != SkillSource.BUILTIN) {
                        OutlinedButton(onClick = { editingSkill = skill; showBuilderDialog = true }, shape = RoundedCornerShape(10.dp)) {
                            Text("Edit", fontSize = 11.sp, color = VenomColors.CyanAccent)
                        }
                    }
                    if (isPaidPlan) {
                        OutlinedButton(
                            onClick = {
                                pendingExportSkill = skill
                                exportLauncher.launch("${skill.id}.SKILL.md")
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("Export", fontSize = 11.sp, color = VenomColors.AmberAccent) }
                    }
                    if (skill.source != SkillSource.BUILTIN) {
                        OutlinedButton(
                            onClick = { pendingDeleteSkill = skill },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.65f))
                        ) { Text("Delete", fontSize = 11.sp, color = VenomColors.CrimsonAccent) }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.TextSecondary.copy(alpha = 0.3f)) {
                Text("No skills match your search/filter.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
            }
        }
    }

    // Form Builder / Edit Dialog
    if (showBuilderDialog) {
        SkillBuilderDialog(
            initial = editingSkill,
            onDismiss = { showBuilderDialog = false },
            onSave = { draft ->
                val res = store.upsertCustom(draft, isPaidPlan)
                if (res.ok) {
                    showBuilderDialog = false
                    refresh()
                    errorMessage = null
                    statusMessage = "Saved skill '${draft.name}'."
                } else {
                    errorMessage = res.error
                }
            }
        )
    }

    // Full Preview Dialog (mandatory before enabling imported skills)
    previewSkill?.let { s ->
        AlertDialog(
            onDismissRequest = { previewSkill = null },
            title = { Text("${s.name} (SKILL.md)") },
            text = { Text(store.exportMarkdown(s), style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(onClick = {
                    if (s.needsPreviewBeforeEnable) {
                        store.setEnabled(s.id, true)
                        refresh()
                        statusMessage = "Enabled imported skill '${s.name}'."
                    }
                    previewSkill = null
                }) { Text(if (s.needsPreviewBeforeEnable) "Approve & Enable" else "Close") }
            },
            dismissButton = {
                if (s.needsPreviewBeforeEnable) {
                    TextButton(onClick = { previewSkill = null }) { Text("Keep OFF") }
                }
            }
        )
    }

    // Live Test Runner Dialog
    testSkill?.let { s ->
        val scan = SkillSecurityGuard.scanContent(s)
        AlertDialog(
            onDismissRequest = { testSkill = null },
            title = { Text("Test Skill: ${s.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Trigger Mode: ${s.triggerMode.label}")
                    Text("Allowed Tools: ${s.allowedTools.ifEmpty { listOf("none") }.joinToString(", ")}")
                    Text("Security Scan: ${if (scan.ok) "PASS (no secrets/bypasses)" else scan.reason}")
                    Text("Simulate Permission Gate:", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            val act = SkillRiskAction.TERMINAL
                            if (guard.needsConfirmation(act)) {
                                permissionPromptAction = s to act
                            } else {
                                statusMessage = "Terminal action allowed via active session."
                            }
                            testSkill = null
                        }) { Text("Run Terminal", fontSize = 11.sp) }
                        OutlinedButton(onClick = {
                            permissionPromptAction = s to SkillRiskAction.DELETE
                            testSkill = null
                        }) { Text("Test Delete", fontSize = 11.sp) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { testSkill = null }) { Text("Close") } }
        )
    }

    // Code-Level Permission Popup (Allow Once / Allow Session / Deny; DELETE never cached)
    permissionPromptAction?.let { (s, action) ->
        AlertDialog(
            onDismissRequest = { permissionPromptAction = null },
            title = { Text("Permission Required: ${action.label}") },
            text = {
                Text(
                    if (action.alwaysConfirm) {
                        "Skill '${s.name}' wants to run a DELETE action. Delete always requires confirmation every time."
                    } else {
                        "Skill '${s.name}' wants permission for ${action.label}."
                    }
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = {
                        guard.recordDecision(action, SkillPermissionDecision.ALLOW_ONCE)
                        statusMessage = "${action.label}: Allowed Once."
                        permissionPromptAction = null
                    }) { Text("Allow Once") }
                    if (!action.alwaysConfirm) {
                        OutlinedButton(onClick = {
                            guard.recordDecision(action, SkillPermissionDecision.ALLOW_SESSION)
                            statusMessage = "${action.label}: Allowed for This Session."
                            permissionPromptAction = null
                        }) { Text("Session") }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    guard.recordDecision(action, SkillPermissionDecision.DENY)
                    statusMessage = "${action.label}: Denied."
                    permissionPromptAction = null
                }) { Text("Deny") }
            }
        )
    }

    // Always-Confirm Delete Dialog
    pendingDeleteSkill?.let { s ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSkill = null },
            title = { Text("Delete '${s.name}'?") },
            text = { Text("This custom skill will be permanently removed. Confirm delete?") },
            confirmButton = {
                Button(
                    onClick = {
                        store.deleteCustom(s.id)
                        refresh()
                        statusMessage = "Deleted '${s.name}'."
                        pendingDeleteSkill = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CrimsonAccent)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSkill = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SkillBadge(label: String, color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillBuilderDialog(
    initial: SkillDefinition?,
    onDismiss: () -> Unit,
    onSave: (SkillDefinition) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var desc by remember { mutableStateOf(initial?.description.orEmpty()) }
    var body by remember { mutableStateOf(initial?.body.orEmpty()) }
    var toolsText by remember { mutableStateOf(initial?.allowedTools?.joinToString(", ").orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: SkillCategory.CUSTOM) }
    var triggerMode by remember { mutableStateOf(initial?.triggerMode ?: SkillTriggerMode.AUTO) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Create Custom Skill" else "Edit Skill") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Skill Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Short Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = toolsText, onValueChange = { toolsText = it }, label = { Text("Allowed Tools (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkillTriggerMode.entries.forEach { tm ->
                        FilterChip(selected = triggerMode == tm, onClick = { triggerMode = tm }, label = { Text(tm.label) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkillCategory.entries.forEach { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat.label) })
                    }
                }
                OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("SKILL.md Instructions") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().isNotEmpty(),
                onClick = {
                    val slug = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "custom-${System.currentTimeMillis()}" }
                    onSave(
                        SkillDefinition(
                            id = initial?.id ?: "custom_$slug",
                            name = name.trim(),
                            description = desc.trim().ifBlank { "Custom Venom skill" },
                            category = category,
                            triggerMode = triggerMode,
                            allowedTools = toolsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                            body = body.trim(),
                            enabled = initial?.enabled ?: true,
                            source = initial?.source ?: SkillSource.CUSTOM,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
