package com.venomai.free.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.BuildConfig
import com.venomai.free.auth.AdminLabConfig
import com.venomai.free.auth.AdminPlanPreviewMode
import com.venomai.free.auth.AdminRoadmapItem
import com.venomai.free.auth.PromptTokenBudgetSnapshot
import com.venomai.free.auth.VenomAuthUser
import com.venomai.free.brain.AdminSystemAdvisor
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val AdminGold = Color(0xFFF59E0B)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminCommandCenterScreen(
    uiState: VenomUiState,
    authUser: VenomAuthUser?,
    chatSessionsCount: Int,
    labConfig: AdminLabConfig,
    previewMode: AdminPlanPreviewMode,
    tokenBudget: PromptTokenBudgetSnapshot,
    roadmapItems: List<AdminRoadmapItem>,
    onBack: () -> Unit,
    onSelectPlanPreview: (AdminPlanPreviewMode) -> Unit,
    onSaveLabConfig: (AdminLabConfig) -> Unit,
    onForceRefreshRtdb: () -> Unit,
    onClearErrorLogs: () -> Unit,
    onAddRoadmapItem: (String, String) -> Unit,
    onToggleRoadmapItem: (String) -> Unit,
    onDeleteRoadmapItem: (String) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val healthReport = remember(uiState.logs.size, uiState.rtdbState.connectionState, uiState.settings.hasApiKey, uiState.memories.size, chatSessionsCount) {
        AdminSystemAdvisor.computeHealthReport(context, uiState, chatSessionsCount)
    }

    var liveOverrideDraft by remember(labConfig.customLiveModelOverride) { mutableStateOf(labConfig.customLiveModelOverride) }
    var chatOverrideDraft by remember(labConfig.customChatModelOverride) { mutableStateOf(labConfig.customChatModelOverride) }
    var newRoadmapTitle by remember { mutableStateOf("") }
    var newRoadmapNote by remember { mutableStateOf("") }

    val errorLogs = remember(uiState.logs) {
        uiState.logs.filter { it.isError }.takeLast(12).reversed()
    }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        onFeedback("$label copied to clipboard (keys redacted).")
    }

    SectionScaffold(
        title = "Admin Command Center",
        subtitle = "Verified Creator Diagnostics, Lab & Roadmap",
        onBack = onBack,
        extraBottomPadding = 32.dp
    ) {
        // 1. Creator Master Admin Crown Banner
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = AdminGold.copy(alpha = 0.8f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(AdminGold.copy(alpha = 0.28f), VenomColors.CyanAccent.copy(alpha = 0.24f))
                                    )
                                )
                                .border(1.dp, AdminGold.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "CREATOR • ADMIN",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = AdminGold
                            )
                        }
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} (B${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = authUser?.bestDisplayName() ?: "Shahid (Creator)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = authUser?.email.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.CyanAccent
                    )
                }

                // Health Score Ring Pill
                val scoreColor = when {
                    healthReport.score >= 90 -> VenomColors.EmeraldAccent
                    healthReport.score >= 75 -> VenomColors.CyanAccent
                    healthReport.score >= 55 -> AdminGold
                    else -> VenomColors.CrimsonAccent
                }
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(scoreColor.copy(alpha = 0.14f))
                        .border(2.dp, scoreColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${healthReport.score}",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = scoreColor
                        )
                        Text(
                            text = "HEALTH",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = scoreColor
                        )
                    }
                }
            }
        }

        // 2. 1-Tap Plan Preview Switcher (Testing Mode)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "1-Tap Plan Preview Switcher",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "Bina Sign Out kiye test karein ki FREE / PRO / MAX users ko UI aur limits kaisi dikhti hain. App restart par automatically ADMIN wapas aa jata hai.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AdminPlanPreviewMode.entries.forEach { mode ->
                    val selected = previewMode == mode
                    val chipAccent = if (mode == AdminPlanPreviewMode.ADMIN) AdminGold else VenomColors.CyanAccent
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) chipAccent.copy(alpha = 0.22f) else Color(0x16475569))
                            .border(1.dp, if (selected) chipAccent else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { onSelectPlanPreview(mode) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) chipAccent else VenomColors.TextSecondary
                        )
                    }
                }
            }
        }

        // 3. Live System Health & Permissions Checks
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live System Health (${healthReport.statusLabel})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Copy JSON",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.CyanAccent,
                    modifier = Modifier.clickable {
                        val json = AdminSystemAdvisor.buildExportDiagnosticsJson(
                            context, uiState, chatSessionsCount, labConfig, previewMode, tokenBudget
                        )
                        copyToClipboard("Venom Diagnostics JSON", json)
                    }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                healthReport.checks.forEach { chk ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x14475569))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chk.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = chk.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background((if (chk.ok) VenomColors.EmeraldAccent else AdminGold).copy(alpha = 0.16f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (chk.ok) "OK" else "CHECK",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (chk.ok) VenomColors.EmeraldAccent else AdminGold
                            )
                        }
                    }
                }
            }
        }

        // 4. Admin Experimental Lab & Live Prompt Token-Budget Monitor
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.5f)
        ) {
            Text(
                text = "Admin Experimental Lab",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Token-Budget Live Readout
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.CyanAccent.copy(alpha = 0.10f))
                    .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Prompt Token-Budget Monitor (Smart Quota Guard)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.CyanAccent
                    )
                    if (tokenBudget.updatedAtMs > 0L) {
                        Text(
                            text = "~${tokenBudget.estimatedTokens} est. tokens (${tokenBudget.systemPromptChars} chars) • Mode: ${tokenBudget.modeLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Memories in prompt: ${tokenBudget.memoriesInjected}/${tokenBudget.memoriesTotal} • Active turns: ${tokenBudget.activeContextTurns} • Past digest: ${tokenBudget.pastSessionsChars} chars",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )
                    } else {
                        Text(
                            text = "Send 1 chat or start Live Voice to see live token-budget stats.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verbose Tool & WebSocket Logging",
                        style = MaterialTheme.typography.labelLarge,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Deep diagnostics logging for troubleshooting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = labConfig.verboseDebugLogging,
                    onCheckedChange = { checked ->
                        onSaveLabConfig(labConfig.copy(verboseDebugLogging = checked))
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = liveOverrideDraft,
                onValueChange = { liveOverrideDraft = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Custom Live Model Override (Optional)") },
                placeholder = { Text("e.g. gemini-2.5-flash-native-audio-preview-12-2025") },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = chatOverrideDraft,
                onValueChange = { chatOverrideDraft = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Custom Text Chat Model Override (Optional)") },
                placeholder = { Text("e.g. gemini-2.5-pro") },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSaveLabConfig(
                            labConfig.copy(
                                customLiveModelOverride = liveOverrideDraft.trim(),
                                customChatModelOverride = chatOverrideDraft.trim()
                            )
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent, contentColor = Color(0xFF06101F))
                ) {
                    Text("Apply Overrides", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onForceRefreshRtdb,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AdminGold.copy(alpha = 0.7f))
                ) {
                    Text("Sync RTDB & Role", color = AdminGold, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 5. Recent Error & Crash Log Viewer
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Error & Crash Logs (${errorLogs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Copy",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.CyanAccent,
                        modifier = Modifier.clickable {
                            copyToClipboard("Venom Error Logs", AdminSystemAdvisor.buildFilteredLogsReport(uiState, "error", 25))
                        }
                    )
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.CrimsonAccent,
                        modifier = Modifier.clickable(onClick = onClearErrorLogs)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (errorLogs.isEmpty()) {
                Text(
                    text = "Clean session — 0 errors logged right now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.EmeraldAccent
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    errorLogs.forEach { log ->
                        val safe = AdminSystemAdvisor.sanitizeSensitive(log.message, uiState.settings.apiKey, uiState.licenseState.licenseKeyId)
                        Text(
                            text = "[${timeFmt.format(Date(log.timestampMs))}] ${log.tag}: $safe",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.CrimsonAccent,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 6. Local App Improvement Roadmap Checklist
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = AdminGold.copy(alpha = 0.45f)
        ) {
            Text(
                text = "App Improvement Roadmap (${roadmapItems.count { !it.done }} pending)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = newRoadmapTitle,
                onValueChange = { if (it.length <= 160) newRoadmapTitle = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Add improvement idea or next feature...") },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AdminGold,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newRoadmapNote,
                    onValueChange = { if (it.length <= 240) newRoadmapNote = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Optional note...") },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AdminGold,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                Button(
                    onClick = {
                        if (newRoadmapTitle.isNotBlank()) {
                            onAddRoadmapItem(newRoadmapTitle, newRoadmapNote)
                            newRoadmapTitle = ""
                            newRoadmapNote = ""
                        }
                    },
                    enabled = newRoadmapTitle.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AdminGold, contentColor = Color(0xFF111827))
                ) {
                    Text("Add", fontWeight = FontWeight.Bold)
                }
            }

            if (roadmapItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    roadmapItems.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x14475569))
                                .clickable { onToggleRoadmapItem(item.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = (if (item.done) "✓ " else "○ ") + item.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.done) VenomColors.TextMuted else VenomColors.TextPrimary,
                                    textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None
                                )
                                if (item.note.isNotBlank()) {
                                    Text(
                                        text = item.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VenomColors.TextSecondary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Del",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.CrimsonAccent,
                                modifier = Modifier.clickable { onDeleteRoadmapItem(item.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}
