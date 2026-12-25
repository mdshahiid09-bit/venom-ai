package com.venomai.free.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.ImageGenProvider
import com.venomai.free.taskagent.TaskAgentConfig
import com.venomai.free.taskagent.TaskAgentUiState
import com.venomai.free.taskagent.TaskAiProvider
import com.venomai.free.taskagent.TaskMacro
import com.venomai.free.taskagent.TaskOutputStyle
import com.venomai.free.taskagent.VideoGenProvider
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors
import java.util.UUID

private enum class TaskSettingsPage(val title: String, val subtitle: String, val badge: String) {
    HUB("Antigravity Studio", "Engine, models, quota, Linux runtime and workspace controls", ""),
    AGY_ENGINE("Engine & Auth", "Google Sign-In, Auth Vault and 24/7 service controls", "Auth"),
    AGY_MODELS("Models Studio", "Live plan models, reasoning effort and execution mode", "Models"),
    AGY_QUOTA("Quota & Usage", "Live usage meters, plan limits and session telemetry", "Quota"),
    AGY_EXTENSIONS("Agents, MCP & Plugins", "Manage agents, MCP servers, plugins and CLI console", "CLI"),
    LINUX_ENGINE("Built-In Linux Engine", "ARM64 RootFS, PRoot runtime and zero-redownload repair", "Linux"),
    CODING_MEMORY("Workspace & Memory", "Sandbox or custom project folder and coding memory", "Memory"),
    RULES_MANAGER("Rules Manager", "Global ~/.gemini & workspace .agents/rules/*.md", "Rules"),
    MEDIA_GEN("Image & Video Studio", "Google Flow, Veo, Imagen, Flux and custom media APIs", "Studio"),
    WORKSPACE("Storage Paths", "Default storage root and protected directory rules", "Storage"),
    SAFETY("Safety & Guards", "Delete or overwrite confirmation and blocked commands", "Guard"),
    TERMINAL("Hidden Terminal", "File operations, shell runner, APK, ZIP, PDF and OCR", "Engine"),
    INSPECTOR("Live Voice Inspector", "Real-time task inspection and voice summary alerts", "Live"),
    LIMITS("Execution Limits", "Max steps, automatic retries and task chat history", "Limits"),
    SAFE_TRASH("Safe Trash & Undo", "Restore deleted files from protected trash folder", "Undo"),
    PROMPT_STYLE("Prompt & Style", "Output format, tone, language and custom instructions", "Prompt"),
    MACROS("Quick Macros", "Saved one-tap task automations for Tasks tab", "Macros")
}

@Composable
fun TaskAgentSettingsScreen(
    taskState: TaskAgentUiState,
    onBack: () -> Unit,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onSaveApiKey: (slot: String, key: String) -> Unit,
    onFetchModels: () -> Unit,
    onFetchImageModels: () -> Unit = {},
    onFetchVideoModels: () -> Unit = {},
    onTestConnection: () -> Unit,
    onClearHistory: () -> Unit,
    onRefreshTrash: () -> Unit,
    onRestoreTrash: (String?) -> Unit,
    onEmptyTrash: () -> Unit,
    onRunMacro: (TaskMacro) -> Unit,
    onFeedback: (String) -> Unit
) {
    var activePage by remember { mutableStateOf(TaskSettingsPage.HUB) }
    val cfg = taskState.config
    val bridgeSvcGlobal by com.venomai.free.terminal.VenomBridgeService.state.collectAsState()
    val rawAgy = taskState.agyBridgeStatus
    val agy = if (!rawAgy.bridgeOnline && bridgeSvcGlobal.bridgeReachable) {
        rawAgy.copy(
            bridgeOnline = true,
            agyInstalled = rawAgy.agyInstalled || bridgeSvcGlobal.hasAgy
        )
    } else {
        rawAgy
    }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VenomColors.DeepSpace)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ClayColors.SurfaceSoft)
                    .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                    .clickable {
                        if (activePage == TaskSettingsPage.HUB) onBack() else activePage = TaskSettingsPage.HUB
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_back),
                    contentDescription = "Back",
                    tint = VenomColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activePage.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = activePage.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        when {
                            agy.bridgeOnline && agy.authenticated -> Color(0x2210B981)
                            agy.bridgeOnline -> Color(0x22F59E0B)
                            else -> Color(0x22EF4444)
                        }
                    )
                    .clickable {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                        onFeedback("Syncing Antigravity CLI...")
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = when {
                        taskState.isCheckingAgyBridge -> "Sync..."
                        agy.bridgeOnline && agy.authenticated -> "● LIVE"
                        agy.bridgeOnline -> "● AUTH"
                        else -> "● OFF"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        agy.bridgeOnline && agy.authenticated -> VenomColors.EmeraldAccent
                        agy.bridgeOnline -> VenomColors.AmberAccent
                        else -> VenomColors.CrimsonAccent
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activePage) {
                TaskSettingsPage.HUB -> {
                    // Premium Dark Antigravity Hero Dashboard Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(ClayColors.SurfaceWhite)
                            .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(24.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val permMode = com.venomai.free.taskagent.AgyPermissionMode.fromWire(cfg.agyMode)
                        val quotaInfo = remember(agy.quotaMetrics, agy.quotaText, agy.authenticated) {
                            resolveStudioQuotaDisplay(agy)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                agy.bridgeOnline && agy.authenticated -> VenomColors.EmeraldAccent
                                                agy.bridgeOnline -> VenomColors.AmberAccent
                                                else -> VenomColors.CrimsonAccent
                                            }
                                        )
                                )
                                Text(
                                    text = "Antigravity CLI ${agy.cliVersion.ifBlank { "(agy)" }}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = permMode.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = when (permMode) {
                                    com.venomai.free.taskagent.AgyPermissionMode.FULL_ACCESS -> VenomColors.AmberAccent
                                    com.venomai.free.taskagent.AgyPermissionMode.ASK -> VenomColors.EmeraldAccent
                                    else -> VenomColors.CyanAccent
                                },
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(VenomColors.GlassFillStrong)
                                    .clickable {
                                        val next = when (permMode) {
                                            com.venomai.free.taskagent.AgyPermissionMode.ASK -> com.venomai.free.taskagent.AgyPermissionMode.AUTO
                                            com.venomai.free.taskagent.AgyPermissionMode.AUTO -> com.venomai.free.taskagent.AgyPermissionMode.FULL_ACCESS
                                            com.venomai.free.taskagent.AgyPermissionMode.FULL_ACCESS -> com.venomai.free.taskagent.AgyPermissionMode.ASK
                                        }
                                        onUpdateConfig { it.copy(agyMode = next.wireMode) }
                                        onFeedback("Permission mode: ${next.label}")
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }

                        Text(
                            text = "Model: ${cfg.primaryModel.ifBlank { "Auto / Syncing..." }}  •  ${permMode.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            fontWeight = FontWeight.Medium
                        )

                        // Honest live Quota bar (never misreports "100% remaining" as "100% used"!)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Quota",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextMuted
                                )
                                Text(
                                    text = quotaInfo.labelText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = quotaInfo.accentColor,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            LinearProgressIndicator(
                                progress = { quotaInfo.barFraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                                color = quotaInfo.accentColor,
                                trackColor = ClayColors.SurfaceSoft
                            )
                        }

                        // 3 Quick-Jump Production Studio Tiles
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HubQuickTile(
                                title = "${agy.models.size.takeIf { it > 0 } ?: taskState.fetchedModels.size}",
                                label = "Models",
                                accent = VenomColors.CyanAccent,
                                modifier = Modifier.weight(1f)
                            ) { activePage = TaskSettingsPage.AGY_MODELS }

                            HubQuickTile(
                                title = if (agy.authenticated) "LIVE" else "AUTH",
                                label = "Quota",
                                accent = VenomColors.EmeraldAccent,
                                modifier = Modifier.weight(1f)
                            ) { activePage = TaskSettingsPage.AGY_QUOTA }

                            HubQuickTile(
                                title = if (cfg.codingWorkspaceMode == "CUSTOM") "CUSTOM" else "SANDBOX",
                                label = "Linux",
                                accent = VenomColors.VioletAccent,
                                modifier = Modifier.weight(1f)
                            ) { activePage = TaskSettingsPage.LINUX_ENGINE }
                        }
                    }

                    val sectionGroups = listOf(
                        "CORE ENGINE & AUTH" to listOf(
                            TaskSettingsPage.AGY_ENGINE,
                            TaskSettingsPage.AGY_MODELS,
                            TaskSettingsPage.AGY_QUOTA,
                            TaskSettingsPage.LINUX_ENGINE
                        ),
                        "DEVELOPER & CLI" to listOf(
                            TaskSettingsPage.RULES_MANAGER,
                            TaskSettingsPage.AGY_EXTENSIONS,
                            TaskSettingsPage.CODING_MEMORY,
                            TaskSettingsPage.TERMINAL,
                            TaskSettingsPage.WORKSPACE
                        ),
                        "CREATIVE & AUTOMATION" to listOf(
                            TaskSettingsPage.MEDIA_GEN,
                            TaskSettingsPage.INSPECTOR,
                            TaskSettingsPage.MACROS,
                            TaskSettingsPage.PROMPT_STYLE
                        ),
                        "SAFETY & RELIABILITY" to listOf(
                            TaskSettingsPage.SAFETY,
                            TaskSettingsPage.LIMITS,
                            TaskSettingsPage.SAFE_TRASH
                        )
                    )

                    sectionGroups.forEach { (groupTitle, pages) ->
                        Text(
                            text = groupTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(ClayColors.SurfaceWhite)
                                .border(1.dp, VenomColors.GlassFillStrong, RoundedCornerShape(20.dp))
                        ) {
                            pages.forEachIndexed { idx, page ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (page == TaskSettingsPage.SAFE_TRASH) onRefreshTrash()
                                            if (page == TaskSettingsPage.AGY_MODELS || page == TaskSettingsPage.AGY_QUOTA) {
                                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                                            }
                                            activePage = page
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    val (iconRes, iconAccent, tintIcon) = studioPageVisual(page)
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(iconAccent.copy(alpha = 0.14f))
                                            .border(1.dp, iconAccent.copy(alpha = 0.34f), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(id = iconRes),
                                            contentDescription = null,
                                            tint = if (tintIcon) iconAccent else Color.Unspecified,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = page.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = VenomColors.TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = page.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = VenomColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (page.badge.isNotBlank()) {
                                        Text(
                                            text = page.badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = iconAccent,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(iconAccent.copy(alpha = 0.12f))
                                                .border(1.dp, iconAccent.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                                        contentDescription = null,
                                        tint = VenomColors.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                if (idx < pages.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                            .height(1.dp)
                                            .background(VenomColors.GlassFillStrong)
                                    )
                                }
                            }
                        }
                    }
                }

                TaskSettingsPage.AGY_ENGINE -> AntigravityEngineAuthPage(
                    taskState = taskState,
                    onUpdateConfig = onUpdateConfig,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.AGY_MODELS -> AntigravityModelsStudioPage(
                    taskState = taskState,
                    onUpdateConfig = onUpdateConfig,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.AGY_QUOTA -> AntigravityQuotaUsagePage(
                    taskState = taskState,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.AGY_EXTENSIONS -> AntigravityExtensionsPage(
                    taskState = taskState,
                    onUpdateConfig = onUpdateConfig,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.LINUX_ENGINE -> BuiltInLinuxEnginePage(
                    taskState = taskState,
                    onUpdateConfig = onUpdateConfig,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.RULES_MANAGER -> AgyRulesManagerScreen(
                    customWorkspacePath = cfg.customCodingWorkspacePath,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.CODING_MEMORY -> CodingWorkspaceMemoryPage(
                    taskState = taskState,
                    onUpdateConfig = onUpdateConfig,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.MEDIA_GEN -> MediaGenerationSection(
                    taskState = taskState,
                    onUpdateConfig = onUpdateConfig,
                    onSaveApiKey = onSaveApiKey,
                    onFetchImageModels = onFetchImageModels,
                    onFetchVideoModels = onFetchVideoModels,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.WORKSPACE -> WorkspacePathsSection(
                    cfg = cfg,
                    onUpdateConfig = onUpdateConfig,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.SAFETY -> SafetyRulesSection(
                    cfg = cfg,
                    onUpdateConfig = onUpdateConfig
                )

                TaskSettingsPage.TERMINAL -> HiddenTerminalControlsSection(
                    cfg = cfg,
                    onUpdateConfig = onUpdateConfig
                )

                TaskSettingsPage.INSPECTOR -> InspectorVoiceSection(
                    cfg = cfg,
                    onUpdateConfig = onUpdateConfig
                )

                TaskSettingsPage.LIMITS -> ExecutionLimitsSection(
                    cfg = cfg,
                    messageCount = taskState.messages.size,
                    onUpdateConfig = onUpdateConfig,
                    onClearHistory = onClearHistory,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.SAFE_TRASH -> SafeTrashSection(
                    taskState = taskState,
                    onUpdateConfig = onUpdateConfig,
                    onRestoreTrash = onRestoreTrash,
                    onEmptyTrash = onEmptyTrash
                )

                TaskSettingsPage.PROMPT_STYLE -> PromptOutputStyleSection(
                    cfg = cfg,
                    onUpdateConfig = onUpdateConfig
                )

                TaskSettingsPage.MACROS -> QuickMacrosSection(
                    cfg = cfg,
                    onUpdateConfig = onUpdateConfig,
                    onRunMacro = { macro ->
                        onBack()
                        onRunMacro(macro)
                    }
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun HubQuickTile(
    title: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(VenomColors.GlassFillStrong)
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = accent,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextSecondary
        )
    }
}

@Composable
private fun AntigravityEngineAuthPage(
    taskState: TaskAgentUiState,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val cfg = taskState.config
    val agy = taskState.agyBridgeStatus
    val context = LocalContext.current
    val bridgeSvc by com.venomai.free.terminal.VenomBridgeService.state.collectAsState()
    var authCodeInput by remember { mutableStateOf("") }

    // 1. Account & Connection Hero Card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        !agy.bridgeOnline -> "Engine Offline / Starting"
                        !agy.agyInstalled -> "Antigravity CLI Missing in RootFS"
                        !agy.authenticated -> "Google Sign-In Required"
                        else -> "Account Authenticated"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = when {
                        !agy.bridgeOnline || !agy.agyInstalled -> VenomColors.CrimsonAccent
                        !agy.authenticated -> VenomColors.AmberAccent
                        else -> VenomColors.EmeraldAccent
                    },
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (agy.accountEmail.isNotBlank()) agy.accountEmail
                    else if (agy.authenticated) "Official Google Antigravity Session Active"
                    else "Not signed in • Official Google OAuth (zero API keys)",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
            }
            Text(
                text = "agy ${agy.cliVersion.ifBlank { "--" }}",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CyanAccent,
                fontFamily = FontFamily.Monospace
            )
        }

        // Pre-Flight Health Badges (2 clean full-width rows — zero right-edge clipping)
        val vaultReady = com.venomai.free.terminal.VenomLinuxEnvManager.getAuthVaultDir(context).exists()
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusChip("RootFS", bridgeSvc.hasRootfs, modifier = Modifier.weight(1f))
                StatusChip("PRoot", bridgeSvc.hasProot, modifier = Modifier.weight(1f))
                StatusChip("Node 22", bridgeSvc.hasNode, modifier = Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusChip("agy CLI", bridgeSvc.hasAgy || agy.agyInstalled, modifier = Modifier.weight(1f))
                StatusChip("Auth", agy.authenticated, modifier = Modifier.weight(1f))
                StatusChip("Vault", vaultReady, modifier = Modifier.weight(1f))
            }
        }

        // 1. SINGLE UNIFIED Auth + Engine Card (zero duplicate sections, zero solid white buttons)
        var showInlineAuthCodeField by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    ActionPill("Official Sign-In", VenomColors.CyanAccent, modifier = Modifier.fillMaxWidth()) {
                        val engineReady = agy.bridgeOnline || bridgeSvc.bridgeReachable || (bridgeSvc.hasRootfs && bridgeSvc.hasNode)
                        if (!engineReady) {
                            onFeedback("Install the Built-In Linux Engine first (400 MB RootFS) to generate the Sign-In URL.")
                        } else {
                            if (!agy.bridgeOnline && !bridgeSvc.bridgeReachable) {
                                onFeedback("Starting Linux Engine and generating Sign-In URL...")
                            }
                            showInlineAuthCodeField = true
                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.triggerAgyLogin { authUrl, msg ->
                                onFeedback(msg)
                                if (authUrl.isNotBlank()) {
                                    openInCustomTabOrBrowser(context, authUrl, android.graphics.Color.TRANSPARENT)
                                }
                            }
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    ActionPill(if (taskState.isCheckingAgyBridge) "Syncing" else "Sync Status", VenomColors.EmeraldAccent, modifier = Modifier.fillMaxWidth()) {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    ActionPill("Update CLI", VenomColors.VioletAccent, modifier = Modifier.fillMaxWidth()) {
                        if (!agy.bridgeOnline) {
                            onFeedback("Engine is offline.")
                        } else {
                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateAgyCli { msg ->
                                onFeedback(msg)
                            }
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    ActionPill("Sign Out", VenomColors.CrimsonAccent, modifier = Modifier.fillMaxWidth()) {
                        if (!agy.bridgeOnline) {
                            onFeedback("Engine is offline — start the engine before signing out.")
                        } else {
                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.logoutAgyBridge { msg ->
                                onFeedback(msg)
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(visible = showInlineAuthCodeField || authCodeInput.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClayTextField(
                        value = authCodeInput,
                        onValueChange = { authCodeInput = it },
                        label = "Authorize Code / Token",
                        placeholder = "Paste copied auth code from browser..."
                    )
                    ActionPill("Verify Auth Code", VenomColors.EmeraldAccent, modifier = Modifier.fillMaxWidth()) {
                        if (authCodeInput.isNotBlank()) {
                            val code = authCodeInput.trim()
                            authCodeInput = ""
                            showInlineAuthCodeField = false
                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.submitAgyAuthCode(code) { _, msg ->
                                onFeedback(msg)
                            }
                        } else {
                            onFeedback("Paste the copied Authorize code first.")
                        }
                    }
                }
            }
            if (!agy.authenticated && !showInlineAuthCodeField && authCodeInput.isBlank()) {
                Text(
                    text = "Already have an authorize code? Tap to paste",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CyanAccent,
                    modifier = Modifier
                        .clickable { showInlineAuthCodeField = true }
                        .padding(vertical = 2.dp)
                )
            }
        }
    }

    // 2. 24/7 Built-In Linux Engine Service & Live Diagnostics
    SettingsCard(
        title = when (bridgeSvc.mode) { "BUILTIN_LINUX" -> "Built-In Linux Engine • Active"; "STARTING" -> "Built-In Linux Engine • Starting"; "NOT_INSTALLED" -> "Built-In Linux Engine • Not Installed"; "NEEDS_REINSTALL" -> "Built-In Linux Engine • Needs Repair"; else -> "Built-In Linux Engine • Idle" },
        subtitle = bridgeSvc.lastStatusText
    ) {
        ToggleRow(
            title = "Keep Coding Engine Alive 24/7",
            subtitle = "Runs Foreground Service + Auto-Start on phone reboot",
            checked = cfg.agyKeepAlive24x7,
            onCheckedChange = { enabled ->
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.setBridgeKeepAlive24x7(enabled)
                onFeedback(if (enabled) "24/7 Coding Engine enabled!" else "24/7 Keep-Alive disabled.")
            }
        )
        ToggleRow(
            title = "Native Termux Bridge Mode (0ms PRoot)",
            subtitle = "Routes to native Termux bridge on :8799 when active; auto-falls back to Built-In Engine",
            checked = cfg.preferNativeTermuxBridge,
            onCheckedChange = { enabled ->
                onUpdateConfig { it.copy(preferNativeTermuxBridge = enabled) }
                onFeedback(
                    if (enabled) "Native Termux Bridge (:8799) enabled with Built-In auto-fallback."
                    else "Switched back to Built-In Linux Engine."
                )
            }
        )
        if (cfg.preferNativeTermuxBridge) {
            val clipMgr = androidx.compose.ui.platform.LocalClipboardManager.current
            ActionPill("Copy Termux Bridge Command", tint = VenomColors.EmeraldAccent, modifier = Modifier.fillMaxWidth()) {
                clipMgr.setText(androidx.compose.ui.text.AnnotatedString("node \"/storage/emulated/0/Venom Ai/venom-ai/scripts/venom_agy_bridge.mjs\" --port 8799"))
                onFeedback("Termux command copied! Paste in Termux to run at native 0ms speed.")
            }
        }
        ToggleRow(
            title = "Voice-to-Agy Milestone Updates",
            subtitle = "Speaks short progress updates via Venom Live when tasks are started by voice",
            checked = cfg.agyVoiceMilestonesEnabled,
            onCheckedChange = { enabled ->
                onUpdateConfig { it.copy(agyVoiceMilestonesEnabled = enabled) }
            }
        )
        ToggleRow(
            title = "Auto-Open Localhost Preview in Chrome",
            subtitle = "Automatically opens built websites on http://127.0.0.1:8788 when Venom AI is in foreground",
            checked = cfg.autoOpenLocalhostPreview,
            onCheckedChange = { enabled ->
                onUpdateConfig { it.copy(autoOpenLocalhostPreview = enabled) }
                onFeedback(if (enabled) "Auto-Open Website Preview enabled." else "Auto-Open Website Preview disabled.")
            }
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                ActionPill("Start / Restart", modifier = Modifier.fillMaxWidth()) {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startOrRestartBridgeService()
                    onFeedback("Restarting Built-In Linux Engine...")
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                ActionPill("Soft-Repair (0 MB)", VenomColors.EmeraldAccent, modifier = Modifier.fillMaxWidth()) {
                    val repaired = com.venomai.free.terminal.VenomLinuxEnvManager.softRepairIfPresent(context)
                    if (repaired) {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startOrRestartBridgeService()
                        onFeedback("RootFS soft-repaired (Auth Vault safe, 0 MB download)!")
                    } else {
                        onFeedback("400 MB RootFS installed nahi hai — Built-In Linux Engine section se install karein.")
                    }
                }
            }
        }
        if (bridgeSvc.engineLogs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ClayColors.SurfaceWhite)
                    .padding(10.dp)
            ) {
                Text(
                    text = bridgeSvc.engineLogs.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    ),
                    color = VenomColors.CyanAccent
                )
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, ok: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (ok) Color(0x2210B981) else Color(0x22EF4444))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${if (ok) "✓" else "✕"} $label",
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun AntigravityExtensionsPage(
    taskState: TaskAgentUiState,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val cfg = taskState.config
    val agy = taskState.agyBridgeStatus

    SettingsCard(
        title = "Antigravity Agents (${agy.agents.size})",
        subtitle = "Active agent flag (--agent): ${cfg.agyAgent.ifBlank { "Default" }}"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill("Refresh CLI Data") {
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                onFeedback("Syncing agents, MCP, plugins & sessions...")
            }
            if (cfg.agyAgent.isNotBlank()) {
                ActionPill("Reset Default", VenomColors.TextMuted) {
                    onUpdateConfig { it.copy(agyAgent = "") }
                    onFeedback("Agent reset to Default.")
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (agy.agents.isEmpty()) {
            Text("No custom agents listed yet (or engine offline).", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                agy.agents.forEach { agentLine ->
                    val agentId = agentLine.split(Regex("\\s+")).firstOrNull().orEmpty()
                    val selected = cfg.agyAgent.equals(agentId, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) ClayColors.SurfaceWhite else ClayColors.SurfaceSoft)
                            .clickable {
                                onUpdateConfig { it.copy(agyAgent = agentId) }
                                onFeedback("Selected agent: $agentId")
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(agentLine, style = MaterialTheme.typography.bodySmall, color = if (selected) Color.White else VenomColors.TextPrimary)
                        if (selected) Text("✓", color = VenomColors.EmeraldAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    var mcpName by remember { mutableStateOf("") }
    var mcpTarget by remember { mutableStateOf("") }
    var pluginName by remember { mutableStateOf("") }
    var cliCommand by remember { mutableStateOf("agy --version && node -v && python3 --version") }
    var cliOutput by remember { mutableStateOf("") }
    var runningCli by remember { mutableStateOf(false) }

    SettingsCard(
        title = "MCP Servers (${agy.mcpServers.size})",
        subtitle = "Add, list & remove real `agy mcp` servers"
    ) {
        OutlinedTextField(
            value = mcpName,
            onValueChange = { mcpName = it },
            label = { Text("Server Name (e.g. github, filesystem)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = mcpTarget,
            onValueChange = { mcpTarget = it },
            label = { Text("Command or URL (e.g. npx -y @modelcontextprotocol/server-github)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill("Add MCP", VenomColors.EmeraldAccent) {
                if (mcpName.isBlank() || mcpTarget.isBlank()) {
                    onFeedback("Enter both MCP server name and command/URL.")
                } else {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.addAgyMcpServer(mcpName, mcpTarget) { msg ->
                        mcpName = ""
                        mcpTarget = ""
                        onFeedback(msg)
                    }
                }
            }
            ActionPill("Remove MCP", VenomColors.CrimsonAccent) {
                if (mcpName.isBlank()) {
                    onFeedback("Enter MCP server name to remove.")
                } else {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.removeAgyMcpServer(mcpName) { msg ->
                        mcpName = ""
                        onFeedback(msg)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (agy.mcpServers.isEmpty()) {
            Text("No MCP servers configured yet.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
        } else {
            agy.mcpServers.forEach { line ->
                Text("• $line", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary, fontFamily = FontFamily.Monospace)
            }
        }
    }

    SettingsCard(
        title = "Installed Plugins (${agy.plugins.size})",
        subtitle = "Install & remove real `agy plugin` packages"
    ) {
        OutlinedTextField(
            value = pluginName,
            onValueChange = { pluginName = it },
            label = { Text("Plugin name or package") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill("Install Plugin", VenomColors.VioletAccent) {
                if (pluginName.isBlank()) {
                    onFeedback("Enter plugin name to install.")
                } else {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.installAgyPlugin(pluginName) { msg ->
                        pluginName = ""
                        onFeedback(msg)
                    }
                }
            }
            ActionPill("Remove Plugin", VenomColors.CrimsonAccent) {
                if (pluginName.isBlank()) {
                    onFeedback("Enter plugin name to remove.")
                } else {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.removeAgyPlugin(pluginName) { msg ->
                        pluginName = ""
                        onFeedback(msg)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (agy.plugins.isEmpty()) {
            Text("No plugins installed yet.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
        } else {
            agy.plugins.forEach { line ->
                Text("• $line", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary, fontFamily = FontFamily.Monospace)
            }
        }
    }

    SettingsCard(
        title = "Built-In Linux & agy CLI Console",
        subtitle = "Run any real agy or Debian Linux command directly inside Venom"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "agy --version",
                "agy usage",
                "agy models",
                "agy changelog",
                "node -v && python3 --version && gcc --version"
            ).forEach { preset ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(VenomColors.GlassFillStrong)
                        .clickable { cliCommand = preset }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(preset, style = MaterialTheme.typography.labelSmall, color = VenomColors.CyanAccent, fontFamily = FontFamily.Monospace)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = cliCommand,
            onValueChange = { cliCommand = it },
            label = { Text("Linux / agy command") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        ActionPill(if (runningCli) "Running..." else "Run Command", Color(0xFF0EA5E9)) {
            if (!runningCli && cliCommand.isNotBlank()) {
                runningCli = true
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.runAgyCliCommand(cliCommand) { out ->
                    cliOutput = out
                    runningCli = false
                }
            }
        }
        if (cliOutput.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.DeepSpace)
                    .padding(10.dp)
            ) {
                Text(
                    text = cliOutput,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CyanAccent,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }

    SettingsCard(
        title = "Saved CLI Conversations (${agy.conversations.size})",
        subtitle = "Live output of `agy conversations list`"
    ) {
        ActionPill("Clean Old Conversations", VenomColors.CrimsonAccent) {
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.cleanAgyConversations { msg ->
                onFeedback(msg)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (agy.conversations.isEmpty()) {
            Text("No saved CLI conversations yet.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
        } else {
            agy.conversations.take(12).forEach { line ->
                Text("• $line", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun AntigravityModelsStudioPage(
    taskState: TaskAgentUiState,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val cfg = taskState.config
    val agy = taskState.agyBridgeStatus
    var searchQuery by remember { mutableStateOf("") }

    val modelEntries = remember(agy.modelEntries, agy.models, taskState.fetchedModels) {
        when {
            agy.modelEntries.isNotEmpty() -> agy.modelEntries
            agy.models.isNotEmpty() -> agy.models.map { com.venomai.free.taskagent.AgyModelInfo(it, it) }
            else -> taskState.fetchedModels.map { com.venomai.free.taskagent.AgyModelInfo(it, it) }
        }
    }
    val filtered = remember(modelEntries, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) modelEntries
        else modelEntries.filter {
            it.id.contains(q, ignoreCase = true) ||
                it.displayName.contains(q, ignoreCase = true) ||
                it.tier.contains(q, ignoreCase = true)
        }
    }

    // Reasoning Effort & Execution Mode Studio Card
    SettingsCard(
        title = "Reasoning Effort & Execution Mode",
        subtitle = "Direct Antigravity CLI flags (--effort, --mode, --sandbox, --continue)"
    ) {
        Text("Reasoning Effort", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("none", "low", "medium", "high", "xhigh", "max").forEach { eff ->
                SelectableChip(
                    label = eff.uppercase(),
                    selected = cfg.agyEffort.equals(eff, ignoreCase = true),
                    onClick = { onUpdateConfig { it.copy(agyEffort = eff) } }
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text("Agent Execution Mode", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("accept-edits" to "Accept Edits", "auto" to "Full Auto", "plan" to "Plan Only").forEach { (id, label) ->
                SelectableChip(
                    label = label,
                    selected = cfg.agyMode.equals(id, ignoreCase = true),
                    onClick = { onUpdateConfig { it.copy(agyMode = id) } }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow(
            title = "Session Continuity (--continue)",
            subtitle = "Continue active Antigravity CLI coding context across turns",
            checked = cfg.agyContinueSession,
            onCheckedChange = { v -> onUpdateConfig { it.copy(agyContinueSession = v) } }
        )
        ToggleRow(
            title = "Terminal Sandbox (--sandbox)",
            subtitle = "Keep shell execution inside restricted Antigravity sandbox",
            checked = cfg.agySandbox,
            onCheckedChange = { v -> onUpdateConfig { it.copy(agySandbox = v) } }
        )
    }

    // Live Models Catalog
    SettingsCard(
        title = "Live Google-Plan Models (${modelEntries.size})",
        subtitle = "100% fetched directly from `agy models` — zero hardcoded or rate-limited APIs"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionPill(if (taskState.isCheckingAgyBridge) "Syncing..." else "Refresh Live Models") {
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                onFeedback("Refreshing live Antigravity models...")
            }
            if (taskState.isCheckingAgyBridge) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = VenomColors.CyanAccent)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        ClayTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = "Filter Models",
            placeholder = "Search Gemini 4, Claude, High, XHigh..."
        )
        Spacer(modifier = Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Text(
                text = if (!agy.bridgeOnline) {
                    "Bridge offline hai — pehle Engine & Auth page se bridge connect karein."
                } else if (!agy.authenticated) {
                    "Sign-in required — Official Sign-In complete karte hi aapke plan ke models yahan load ho jayenge."
                } else {
                    "Koi matching model nahi mila."
                },
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filtered.forEach { m ->
                    val selected = cfg.primaryModel.trim().equals(m.id, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) ClayColors.SurfaceWhite else ClayColors.SurfaceSoft)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable {
                                onUpdateConfig { it.withSavedModelFor(TaskAiProvider.ANTIGRAVITY_CLI, m.id, clearValidationFlag = true) }
                                onFeedback("Active model: ${m.displayName}")
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = m.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) Color.White else VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = m.id,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) VenomColors.TextSecondary else VenomColors.TextSecondary,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Text(
                            text = m.tier.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) VenomColors.CyanAccent else VenomColors.CyanAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) VenomColors.GlassFillStrong else Color(0x2238BDF8))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                        if (selected) {
                            Text(
                                text = "✓",
                                style = MaterialTheme.typography.titleMedium,
                                color = VenomColors.EmeraldAccent,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AntigravityQuotaUsagePage(
    taskState: TaskAgentUiState,
    onFeedback: (String) -> Unit
) {
    val agy = taskState.agyBridgeStatus
    val cfg = taskState.config

    // Live Telemetry Banner
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Account Quota & Telemetry",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (agy.authenticated) "Live data from `agy usage`" else "Sign in to load account quota",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
            }
            ActionPill(if (taskState.isCheckingAgyBridge) "Syncing..." else "Refresh") {
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                onFeedback("Refreshing live quota...")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HubQuickTile(
                title = agy.cliVersion.ifBlank { "--" },
                label = "CLI Version",
                accent = VenomColors.CyanAccent,
                modifier = Modifier.weight(1f)
            ) {}
            HubQuickTile(
                title = "${agy.models.size}",
                label = "Plan Models",
                accent = VenomColors.EmeraldAccent,
                modifier = Modifier.weight(1f)
            ) {}
            HubQuickTile(
                title = "${agy.uptimeSec}s",
                label = "Bridge Up",
                accent = VenomColors.VioletAccent,
                modifier = Modifier.weight(1f)
            ) {}
        }
    }

    // Parsed Quota Meters
    if (agy.quotaMetrics.isNotEmpty()) {
        SettingsCard(
            title = "Live Quota Breakdown",
            subtitle = "Parsed directly from your official Antigravity CLI account"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                agy.quotaMetrics.forEach { metric ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayColors.SurfaceSoft)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = metric.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = metric.valueText,
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        val pct = metric.percent
                        if (pct != null) {
                            val barColor = when {
                                pct >= 85 -> VenomColors.CrimsonAccent
                                pct >= 60 -> VenomColors.AmberAccent
                                else -> VenomColors.EmeraldAccent
                            }
                            LinearProgressIndicator(
                                progress = { (pct / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                                color = barColor,
                                trackColor = Color(0x22000000)
                            )
                        }
                    }
                }
            }
        }
    }

    // Raw CLI Quota Output Terminal
    SettingsCard(
        title = "Live `agy usage` Output",
        subtitle = "Active model: ${cfg.primaryModel.ifBlank { "default" }} • Effort: ${cfg.agyEffort.uppercase()}"
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ClayColors.SurfaceWhite)
                .padding(12.dp)
        ) {
            Text(
                text = agy.quotaText.ifBlank {
                    if (!agy.bridgeOnline) "Bridge offline. Start Built-In Engine or Termux bridge and tap Refresh."
                    else "No quota output yet — tap Refresh to query `agy usage`."
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                ),
                color = VenomColors.TextPrimary
            )
        }
    }
}

@Composable
private fun BuiltInLinuxEnginePage(
    taskState: TaskAgentUiState,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val linuxState by com.venomai.free.terminal.VenomLinuxEnvManager.state.collectAsState()
    val bridgeSvc by com.venomai.free.terminal.VenomBridgeService.state.collectAsState()
    var rootfsUrl by remember { mutableStateOf(com.venomai.free.terminal.VenomLinuxEnvManager.DEFAULT_ROOTFS_URL) }
    var expectedSha256 by remember { mutableStateOf("") }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.venomai.free.terminal.VenomLinuxEnvManager.refreshState(context)
    }

    var showAdvancedMirror by remember { mutableStateOf(false) }

    SettingsCard(
        title = "Built-In ARM64 Linux Runtime",
        subtitle = "Debian Bookworm + Node 22 + Python 3 + Git + Agy CLI (~400 MB)"
    ) {
        // Live Status + Download Telemetry Box
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A0F1D))
                .border(1.dp, VenomColors.GlassFillStrong, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = linuxState.currentStage.ifBlank {
                        when (linuxState.status) {
                            com.venomai.free.terminal.LinuxEnvStatus.INSTALLED -> "Installed & Ready"
                            com.venomai.free.terminal.LinuxEnvStatus.ERROR -> "Attention Required"
                            else -> "Not Installed"
                        }
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = when (linuxState.status) {
                        com.venomai.free.terminal.LinuxEnvStatus.INSTALLED -> VenomColors.EmeraldAccent
                        com.venomai.free.terminal.LinuxEnvStatus.ERROR -> VenomColors.CrimsonAccent
                        com.venomai.free.terminal.LinuxEnvStatus.DOWNLOADING,
                        com.venomai.free.terminal.LinuxEnvStatus.EXTRACTING -> VenomColors.CyanAccent
                        else -> VenomColors.TextPrimary
                    },
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (linuxState.prootAvailable) Color(0x2210B981) else Color(0x2294A3B8))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (linuxState.prootAvailable) "PRoot Ready" else "PRoot Check",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (linuxState.prootAvailable) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (linuxState.status == com.venomai.free.terminal.LinuxEnvStatus.DOWNLOADING ||
                linuxState.status == com.venomai.free.terminal.LinuxEnvStatus.EXTRACTING
            ) {
                Text(
                    text = "Package: ${linuxState.currentFileName}" +
                        if (linuxState.sourceLabel.isNotBlank()) " • Source: ${linuxState.sourceLabel}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary,
                    fontFamily = FontFamily.Monospace
                )
                LinearProgressIndicator(
                    progress = { (linuxState.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(6.dp)),
                    color = VenomColors.CyanAccent,
                    trackColor = VenomColors.GlassFillStrong
                )
            }

            Text(
                text = linuxState.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (linuxState.status) {
                com.venomai.free.terminal.LinuxEnvStatus.DOWNLOADING,
                com.venomai.free.terminal.LinuxEnvStatus.EXTRACTING -> {
                    ActionPill("Cancel Download", tint = VenomColors.CrimsonAccent, modifier = Modifier.weight(1f)) {
                        com.venomai.free.terminal.VenomLinuxEnvManager.cancelInstall(context)
                        onFeedback("Linux Engine install cancelled.")
                    }
                }
                com.venomai.free.terminal.LinuxEnvStatus.INSTALLED -> {
                    ActionPill("Soft-Repair (0 MB)", tint = Color(0xFF0D9488), modifier = Modifier.weight(1f)) {
                        val ok = com.venomai.free.terminal.VenomLinuxEnvManager.softRepairIfPresent(context)
                        if (ok) com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startOrRestartBridgeService()
                        onFeedback(if (ok) "Linux Engine soft-repaired cleanly." else "RootFS missing — tap Reinstall.")
                    }
                    ActionPill("Uninstall", tint = VenomColors.GlassBorder, modifier = Modifier.weight(1f)) {
                        com.venomai.free.terminal.VenomLinuxEnvManager.uninstall(context)
                        onFeedback("Built-In Linux Engine uninstalled.")
                    }
                }
                else -> {
                    ActionPill("Download & Install (~400 MB)", tint = VenomColors.VioletAccent, modifier = Modifier.weight(1f)) {
                        com.venomai.free.terminal.VenomLinuxEnvManager.startInstall(context, rootfsUrl, expectedSha256)
                        onFeedback("Downloading venom-linux-arm64.tar.gz...")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { showAdvancedMirror = !showAdvancedMirror }
                .padding(vertical = 6.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Advanced Mirror URL & SHA-256",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = if (showAdvancedMirror) "Hide" else "Show",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.Bold
            )
        }

        if (showAdvancedMirror) {
            ClayTextField(
                value = rootfsUrl,
                onValueChange = { rootfsUrl = it },
                label = "ARM64 RootFS Archive URL (.tar.gz)",
                placeholder = com.venomai.free.terminal.VenomLinuxEnvManager.DEFAULT_ROOTFS_URL
            )
            Spacer(modifier = Modifier.height(6.dp))
            ClayTextField(
                value = expectedSha256,
                onValueChange = { expectedSha256 = it },
                label = "Optional SHA-256 Checksum",
                placeholder = "Leave empty or paste 64-char SHA-256"
            )
            if (linuxState.status == com.venomai.free.terminal.LinuxEnvStatus.INSTALLED) {
                Spacer(modifier = Modifier.height(8.dp))
                ActionPill("Force Full Reinstall (~400 MB)", tint = Color(0xFF475569), modifier = Modifier.fillMaxWidth()) {
                    com.venomai.free.terminal.VenomLinuxEnvManager.startInstall(context, rootfsUrl, expectedSha256, forceReinstall = true)
                    onFeedback("Force reinstalling venom-linux-arm64.tar.gz...")
                }
            }
        }
    }

    SettingsCard(
        title = "Engine Watchdog Service",
        subtitle = "Mode: ${bridgeSvc.mode} • Restarts: ${bridgeSvc.restartCount}"
    ) {
        Text(
            text = bridgeSvc.lastStatusText,
            style = MaterialTheme.typography.bodySmall,
            color = VenomColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow(
            title = "24/7 Keep-Alive & Auto-Start on Boot",
            subtitle = "Automatically keeps Built-In Linux Bridge alive in background",
            checked = taskState.config.agyKeepAlive24x7,
            onCheckedChange = { enabled ->
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.setBridgeKeepAlive24x7(enabled)
                onFeedback(if (enabled) "24/7 Engine Service enabled!" else "24/7 Engine Service stopped.")
            }
        )
        ActionPill("Start / Restart Built-In Engine") {
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startOrRestartBridgeService()
            onFeedback("Built-In Linux Engine restarted.")
        }
        if (bridgeSvc.engineLogs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ClayColors.SurfaceWhite)
                    .padding(10.dp)
            ) {
                Text(
                    text = bridgeSvc.engineLogs.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    ),
                    color = VenomColors.CyanAccent
                )
            }
        }
    }
}

@Composable
private fun CodingWorkspaceMemoryPage(
    taskState: TaskAgentUiState,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val cfg = taskState.config
    var newMemoryNote by remember { mutableStateOf("") }
    var newMemoryScope by remember { mutableStateOf("global") }

    SettingsCard(
        title = "Coding Workspace Mode",
        subtitle = "Choose where Antigravity CLI reads, writes & edits project files"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectableChip(
                label = "Isolated Sandbox",
                selected = cfg.codingWorkspaceMode != "CUSTOM",
                onClick = { onUpdateConfig { it.copy(codingWorkspaceMode = "SANDBOX") } }
            )
            SelectableChip(
                label = "Custom Folder",
                selected = cfg.codingWorkspaceMode == "CUSTOM",
                onClick = { onUpdateConfig { it.copy(codingWorkspaceMode = "CUSTOM") } }
            )
        }
        if (cfg.codingWorkspaceMode == "CUSTOM") {
            Spacer(modifier = Modifier.height(8.dp))
            ClayTextField(
                value = cfg.customCodingWorkspacePath,
                onValueChange = { p -> onUpdateConfig { it.copy(customCodingWorkspacePath = p) } },
                label = "Custom Project Folder Path",
                placeholder = "/storage/emulated/0/Venom Ai/venom-ai"
            )
        }
    }

    SettingsCard(
        title = "Long-Term Coding Memory (${taskState.codingMemories.size})",
        subtitle = "Automatically injected into every Antigravity CLI coding session"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectableChip(label = "Global Rule", selected = newMemoryScope == "global", onClick = { newMemoryScope = "global" })
            SelectableChip(label = "Current Project", selected = newMemoryScope == "project", onClick = { newMemoryScope = "project" })
        }
        Spacer(modifier = Modifier.height(6.dp))
        ClayTextField(
            value = newMemoryNote,
            onValueChange = { newMemoryNote = it },
            label = "Add Coding Preference / Architecture Rule",
            placeholder = "e.g., Always use Kotlin + Material 3, never touch whatsapp/"
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill("Save Memory") {
                if (newMemoryNote.isNotBlank()) {
                    val scopeTag = if (newMemoryScope == "global") "global" else {
                        java.io.File(cfg.customCodingWorkspacePath.trim()).name.ifBlank { "venom_sandbox" }
                    }
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.addCodingMemoryNote(scopeTag, "preference", newMemoryNote)
                    newMemoryNote = ""
                    onFeedback("Coding memory saved!")
                }
            }
            if (taskState.codingMemories.isNotEmpty()) {
                ActionPill("Clear All") {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.clearCodingMemory()
                    onFeedback("Coding memory cleared.")
                }
            }
        }
        if (taskState.codingMemories.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                taskState.codingMemories.take(15).forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ClayColors.SurfaceSoft)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "[${entry.scope}] ${entry.category}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = entry.content,
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextPrimary
                            )
                        }
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.deleteCodingMemoryNote(entry.id)
                                }
                                .padding(6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaGenerationSection(
    taskState: TaskAgentUiState,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onSaveApiKey: (String, String) -> Unit,
    onFetchImageModels: () -> Unit,
    onFetchVideoModels: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val cfg = taskState.config
    var imgKeyInput by remember { mutableStateOf("") }
    var vidKeyInput by remember { mutableStateOf("") }

    SettingsCard(
        title = "Image Generation (Agy-Only)",
        subtitle = "Powered directly by Antigravity CLI (Agy) — no separate image API keys needed"
    ) {
        Text(
            text = "All image requests from Tasks chat (auto-detected or via + menu) are routed straight to Agy. Generated images render inline with 1-tap Save to Gallery (Pictures/VenomAI), Preview, Share, and Regenerate.",
            style = MaterialTheme.typography.bodySmall,
            color = VenomColors.TextSecondary
        )
    }

    SettingsCard(title = "Video Generation (Google Flow / Veo & Custom)", subtitle = "Generate videos directly inside Tasks tab") {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VideoGenProvider.entries.forEach { p ->
                SelectableChip(
                    label = p.displayName,
                    selected = cfg.videoProvider == p,
                    onClick = { onUpdateConfig { it.copy(videoProvider = p, videoModel = "") } }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        ClayTextField(
            value = cfg.videoModel,
            onValueChange = { m -> onUpdateConfig { it.copy(videoModel = m) } },
            label = "Video Model ID",
            placeholder = "Fetch live video models and pick one"
        )
        if (taskState.fetchedVideoModels.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                taskState.fetchedVideoModels.take(12).forEach { m ->
                    SelectableChip(
                        label = m,
                        selected = cfg.videoModel.trim().equals(m, ignoreCase = true),
                        onClick = { onUpdateConfig { it.copy(videoModel = m) } }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionPill(if (taskState.isFetchingVideoModels) "Fetching..." else "Fetch Live Video Models") {
                if (vidKeyInput.isNotBlank()) {
                    onSaveApiKey("video", vidKeyInput)
                    vidKeyInput = ""
                }
                onFetchVideoModels()
            }
            if (taskState.isFetchingVideoModels) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = VenomColors.CyanAccent)
            }
        }
        if (!taskState.mediaStatusMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = taskState.mediaStatusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = if (taskState.mediaStatusMessage.startsWith("Fetched")) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (cfg.videoProvider == VideoGenProvider.CUSTOM_VIDEO_API) {
            Spacer(modifier = Modifier.height(8.dp))
            ClayTextField(
                value = cfg.customVideoEndpointUrl,
                onValueChange = { u -> onUpdateConfig { it.copy(customVideoEndpointUrl = u) } },
                label = "Custom Video Endpoint URL (Replicate/Fal/Kling)",
                placeholder = "https://api.example.com/v1/video/generate"
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("16:9", "9:16").forEach { ar ->
                SelectableChip(label = ar, selected = cfg.videoAspectRatio == ar, onClick = {
                    onUpdateConfig { it.copy(videoAspectRatio = ar) }
                })
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = vidKeyInput,
                onValueChange = { vidKeyInput = it },
                label = { Text(if (taskState.hasVideoKey) "Video API Key (Saved)" else "Video API Key (optional if Gemini key set)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.weight(1f),
                colors = clayTextFieldColors()
            )
            ActionPill("Save") {
                if (vidKeyInput.isNotBlank()) {
                    onSaveApiKey("video", vidKeyInput)
                    vidKeyInput = ""
                    onFeedback("Video API key saved.")
                }
            }
        }
    }
}

@Composable
private fun WorkspacePathsSection(
    cfg: TaskAgentConfig,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val hasAllFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true

    SettingsCard(title = "All Files Storage Access", subtitle = "Required to manage /storage/emulated/0 folders & duplicate APKs") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (hasAllFiles) "Granted (Full Internal Storage)" else "Not Granted",
                style = MaterialTheme.typography.labelLarge,
                color = if (hasAllFiles) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent,
                fontWeight = FontWeight.Bold
            )
            if (!hasAllFiles && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ActionPill("Grant Access") {
                    runCatching {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                            data = Uri.parse("package:${context.packageName}")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }.onFailure { onFeedback("Open Android Settings -> All Files Access manually.") }
                }
            }
        }
    }

    SettingsCard(title = "Default Paths", subtitle = "Where Hidden Terminal & File Manager operate") {
        ClayTextField(
            value = cfg.defaultWorkingDir,
            onValueChange = { p -> onUpdateConfig { it.copy(defaultWorkingDir = p) } },
            label = "Default Working Directory",
            placeholder = "/storage/emulated/0"
        )
        Spacer(modifier = Modifier.height(8.dp))
        ClayTextField(
            value = cfg.defaultOutputSubfolder,
            onValueChange = { f -> onUpdateConfig { it.copy(defaultOutputSubfolder = f) } },
            label = "Default Output Subfolder",
            placeholder = "VenomTasks"
        )
        Spacer(modifier = Modifier.height(8.dp))
        ClayTextField(
            value = cfg.protectedFolders.joinToString(", "),
            onValueChange = { raw ->
                val list = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
                onUpdateConfig { it.copy(protectedFolders = list) }
            },
            label = "Protected Folders (comma-separated)",
            placeholder = "Android/data, DCIM/Camera"
        )
    }
}

@Composable
private fun SafetyRulesSection(
    cfg: TaskAgentConfig,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit
) {
    SettingsCard(title = "Confirmation & Safety Guards", subtitle = "Prevents accidental file loss or destructive commands") {
        ToggleRow(
            title = "Confirm Before Delete",
            subtitle = "Show exact file name + size and wait for 'Haan / Confirm'",
            checked = cfg.requireDeleteConfirmation,
            onCheckedChange = { v -> onUpdateConfig { it.copy(requireDeleteConfirmation = v) } }
        )
        ToggleRow(
            title = "Confirm Before Overwrite",
            subtitle = "Ask confirmation before replacing existing files",
            checked = cfg.requireOverwriteConfirmation,
            onCheckedChange = { v -> onUpdateConfig { it.copy(requireOverwriteConfirmation = v) } }
        )
        ToggleRow(
            title = "Block Catastrophic Shell Commands",
            subtitle = "Hard-blocks rm -rf /, mkfs, dd, reboot, etc.",
            checked = cfg.blockDestructiveShell,
            onCheckedChange = { v -> onUpdateConfig { it.copy(blockDestructiveShell = v) } }
        )
        Spacer(modifier = Modifier.height(6.dp))
        ClayTextField(
            value = cfg.customBlockedKeywords.joinToString(", "),
            onValueChange = { raw ->
                onUpdateConfig { it.copy(customBlockedKeywords = raw.split(",").map { s -> s.trim() }.filter { s -> s.isNotBlank() }) }
            },
            label = "Extra Blocked Keywords",
            placeholder = "format, wipe, factory"
        )
    }
}

@Composable
private fun HiddenTerminalControlsSection(
    cfg: TaskAgentConfig,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit
) {
    SettingsCard(title = "Hidden Terminal Capabilities", subtitle = "Runs silently on-demand without any visible terminal menu") {
        ToggleRow(
            title = "File Manager Operations",
            subtitle = "Create, edit, rename, move, delete, search & scan duplicates",
            checked = cfg.enableFileOps,
            onCheckedChange = { v -> onUpdateConfig { it.copy(enableFileOps = v) } }
        )
        ToggleRow(
            title = "Real Android Shell (/system/bin/sh)",
            subtitle = "Allow shell commands when required by multi-step tasks",
            checked = cfg.enableShellCommands,
            onCheckedChange = { v -> onUpdateConfig { it.copy(enableShellCommands = v) } }
        )
        ToggleRow(
            title = "APK / ZIP / PDF / Image OCR Inspector",
            subtitle = "Read APK package info, ZIP contents, PDF pages & image text",
            checked = cfg.enableApkZipPdfOcr,
            onCheckedChange = { v -> onUpdateConfig { it.copy(enableApkZipPdfOcr = v) } }
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text("Command Timeout (seconds)", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(10, 15, 30, 45).forEach { sec ->
                SelectableChip(label = "${sec}s", selected = cfg.commandTimeoutSec == sec, onClick = {
                    onUpdateConfig { it.copy(commandTimeoutSec = sec) }
                })
            }
        }
    }
}

@Composable
private fun InspectorVoiceSection(
    cfg: TaskAgentConfig,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit
) {
    SettingsCard(title = "Gemini Live Inspector & Summary", subtitle = "Controls how Gemini Live monitors Tasks tab work") {
        ToggleRow(
            title = "Gemini Live Real-Time Inspection",
            subtitle = "Allow Gemini Live to inspect ongoing steps in Tasks tab",
            checked = cfg.liveInspectionEnabled,
            onCheckedChange = { v -> onUpdateConfig { it.copy(liveInspectionEnabled = v) } }
        )
        ToggleRow(
            title = "Auto Voice Summary on Completion",
            subtitle = "Gemini Live summarizes finished tasks automatically",
            checked = cfg.autoVoiceSummaryEnabled,
            onCheckedChange = { v -> onUpdateConfig { it.copy(autoVoiceSummaryEnabled = v) } }
        )
        ToggleRow(
            title = "2-Second Subtle Terminal Chip",
            subtitle = "Briefly flash command status while hidden terminal runs",
            checked = cfg.showSubtleTerminalChip,
            onCheckedChange = { v -> onUpdateConfig { it.copy(showSubtleTerminalChip = v) } }
        )
    }
}

@Composable
private fun ExecutionLimitsSection(
    cfg: TaskAgentConfig,
    messageCount: Int,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onClearHistory: () -> Unit,
    onFeedback: (String) -> Unit
) {
    SettingsCard(title = "Execution Limits & History", subtitle = "Control agent loop depth and saved Task chat logs") {
        Text("Max Steps Per Task", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(4, 8, 12, 15).forEach { steps ->
                SelectableChip(label = "$steps steps", selected = cfg.maxStepsPerTask == steps, onClick = {
                    onUpdateConfig { it.copy(maxStepsPerTask = steps) }
                })
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow(
            title = "Auto-Retry on Transient Error",
            subtitle = "Retry or switch to fallback provider automatically",
            checked = cfg.autoRetryOnError,
            onCheckedChange = { v -> onUpdateConfig { it.copy(autoRetryOnError = v) } }
        )
        ToggleRow(
            title = "Persist Task Chat History",
            subtitle = "Keep task messages and artifact cards across restarts",
            checked = cfg.keepTaskHistory,
            onCheckedChange = { v -> onUpdateConfig { it.copy(keepTaskHistory = v) } }
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Saved Messages: $messageCount", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            ActionPill("Clear Task History", tint = VenomColors.CrimsonAccent) {
                onClearHistory()
                onFeedback("Task chat history cleared.")
            }
        }
    }
}

@Composable
private fun SafeTrashSection(
    taskState: TaskAgentUiState,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onRestoreTrash: (String?) -> Unit,
    onEmptyTrash: () -> Unit
) {
    val cfg = taskState.config
    val sandboxContext = androidx.compose.ui.platform.LocalContext.current
    var sandboxStats by remember { mutableStateOf(com.venomai.free.terminal.VenomLinuxSandbox.getStats(sandboxContext)) }
    SettingsCard(
        title = "Linux Sandbox Workspace (venom_sandbox)",
        subtitle = "Persistent isolated workspace • 200 MB soft cap • APK/App builds blocked"
    ) {
        val usedStr = TerminalFormatters.formatBytes(sandboxStats.totalBytes)
        Text(
            text = "Files: ${sandboxStats.fileCount} • Used: $usedStr / 200 MB",
            style = MaterialTheme.typography.labelLarge,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionPill("Refresh Stats", tint = VenomColors.CyanAccent) {
                sandboxStats = com.venomai.free.terminal.VenomLinuxSandbox.getStats(sandboxContext)
            }
            if (sandboxStats.fileCount > 0) {
                ActionPill("Clear Sandbox Workspace", tint = VenomColors.CrimsonAccent) {
                    com.venomai.free.terminal.VenomLinuxSandbox.clearWorkspace(sandboxContext)
                    sandboxStats = com.venomai.free.terminal.VenomLinuxSandbox.getStats(sandboxContext)
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
    SettingsCard(
        title = "Coding Workspace Mode",
        subtitle = "Default isolated Venom Sandbox ya Admin/Power Custom Project Folder"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isSandbox = cfg.codingWorkspaceMode != "CUSTOM"
            ActionPill(
                label = if (isSandbox) "✓ Venom Sandbox" else "Venom Sandbox",
                tint = if (isSandbox) VenomColors.CyanAccent else VenomColors.TextMuted
            ) {
                onUpdateConfig { it.copy(codingWorkspaceMode = "SANDBOX") }
            }
            ActionPill(
                label = if (!isSandbox) "✓ Custom Project" else "Custom Project",
                tint = if (!isSandbox) VenomColors.VioletAccent else VenomColors.TextMuted
            ) {
                onUpdateConfig { it.copy(codingWorkspaceMode = "CUSTOM") }
            }
        }
        if (cfg.codingWorkspaceMode == "CUSTOM") {
            Spacer(modifier = Modifier.height(8.dp))
            ClayTextField(
                value = cfg.customCodingWorkspacePath,
                onValueChange = { p -> onUpdateConfig { it.copy(customCodingWorkspacePath = p) } },
                label = "Custom Project Folder Path",
                placeholder = "/storage/emulated/0/Venom Ai"
            )
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
    var newMemScope by remember { mutableStateOf("GLOBAL") }
    var newMemText by remember { mutableStateOf("") }
    SettingsCard(
        title = "Long-Term Coding Memory (${taskState.codingMemories.size})",
        subtitle = "Global + per-project coding style, architecture & file history"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill(
                label = if (newMemScope == "GLOBAL") "✓ Global" else "Global",
                tint = if (newMemScope == "GLOBAL") VenomColors.CyanAccent else VenomColors.TextMuted
            ) { newMemScope = "GLOBAL" }
            ActionPill(
                label = if (newMemScope != "GLOBAL") "✓ Active Project" else "Active Project",
                tint = if (newMemScope != "GLOBAL") VenomColors.EmeraldAccent else VenomColors.TextMuted
            ) {
                newMemScope = if (cfg.codingWorkspaceMode == "CUSTOM") {
                    java.io.File(cfg.customCodingWorkspacePath.trim()).name.ifBlank { "custom_project" }
                } else "venom_sandbox"
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        ClayTextField(
            value = newMemText,
            onValueChange = { newMemText = it },
            label = "Add Coding Memory Rule / Note ($newMemScope)",
            placeholder = "e.g. Always use Kotlin + Jetpack Compose Material 3..."
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill("Save Memory", tint = VenomColors.EmeraldAccent) {
                if (newMemText.isNotBlank()) {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.addCodingMemoryNote(
                        scopeName = newMemScope,
                        category = "STYLE",
                        content = newMemText.trim()
                    )
                    newMemText = ""
                }
            }
            if (taskState.codingMemories.isNotEmpty()) {
                ActionPill("Clear All", tint = VenomColors.CrimsonAccent) {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.clearCodingMemory()
                }
            }
        }
        if (taskState.codingMemories.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            taskState.codingMemories.takeLast(10).reversed().forEach { mem ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x14000000))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "[${mem.scope} • ${mem.category}]",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = mem.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextPrimary,
                            maxLines = 2
                        )
                    }
                    Text(
                        text = "✕",
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.deleteCodingMemoryNote(mem.id)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
    val linuxEnvState by com.venomai.free.terminal.VenomLinuxEnvManager.state.collectAsState()
    var rootfsUrlInput by remember { mutableStateOf(com.venomai.free.terminal.VenomLinuxEnvManager.DEFAULT_ROOTFS_URL) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.venomai.free.terminal.VenomLinuxEnvManager.refreshState(sandboxContext)
    }
    SettingsCard(
        title = "Venom Built-In Linux Engine (~350–400 MB)",
        subtitle = "Standalone ARM64 Linux RootFS (Python 3, Node.js, Git, Bash) — Zero Termux required"
    ) {
        Text(
            text = linuxEnvState.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = if (linuxEnvState.status == com.venomai.free.terminal.LinuxEnvStatus.ERROR) VenomColors.CrimsonAccent else VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
        if (linuxEnvState.status == com.venomai.free.terminal.LinuxEnvStatus.DOWNLOADING ||
            linuxEnvState.status == com.venomai.free.terminal.LinuxEnvStatus.EXTRACTING
        ) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (linuxEnvState.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                color = VenomColors.CyanAccent
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        ClayTextField(
            value = rootfsUrlInput,
            onValueChange = { rootfsUrlInput = it },
            label = "ARM64 RootFS (.tar.gz) Release URL",
            placeholder = com.venomai.free.terminal.VenomLinuxEnvManager.DEFAULT_ROOTFS_URL
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (linuxEnvState.status) {
                com.venomai.free.terminal.LinuxEnvStatus.DOWNLOADING,
                com.venomai.free.terminal.LinuxEnvStatus.EXTRACTING -> {
                    ActionPill("Cancel", tint = VenomColors.CrimsonAccent) {
                        com.venomai.free.terminal.VenomLinuxEnvManager.cancelInstall(sandboxContext)
                    }
                }
                com.venomai.free.terminal.LinuxEnvStatus.INSTALLED -> {
                    ActionPill("Uninstall (Free Space)", tint = VenomColors.CrimsonAccent) {
                        com.venomai.free.terminal.VenomLinuxEnvManager.uninstall(sandboxContext)
                    }
                }
                else -> {
                    ActionPill("Download & Install", tint = VenomColors.EmeraldAccent) {
                        com.venomai.free.terminal.VenomLinuxEnvManager.startInstall(sandboxContext, rootfsUrlInput)
                    }
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
    SettingsCard(title = "Safe Trash (.venom_trash)", subtitle = "Undo accidental deletes with 1 tap or voice") {
        ToggleRow(
            title = "Enable Safe Trash Recovery",
            subtitle = "Move deleted files to hidden backup instead of permanent rm",
            checked = cfg.safeTrashEnabled,
            onCheckedChange = { v -> onUpdateConfig { it.copy(safeTrashEnabled = v) } }
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Deleted Items (${taskState.trashEntries.size})", style = MaterialTheme.typography.labelLarge, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            if (taskState.trashEntries.isNotEmpty()) {
                ActionPill("Empty Trash", tint = VenomColors.CrimsonAccent) { onEmptyTrash() }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        if (taskState.trashEntries.isEmpty()) {
            Text("Safe Trash is empty.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
        } else {
            taskState.trashEntries.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ClayColors.SurfaceSoft)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.fileName, style = MaterialTheme.typography.labelLarge, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                        Text(TerminalFormatters.formatBytes(entry.sizeBytes), style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                    }
                    ActionPill("Restore") { onRestoreTrash(entry.id) }
                }
            }
        }
    }
}

@Composable
private fun PromptOutputStyleSection(
    cfg: TaskAgentConfig,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit
) {
    SettingsCard(title = "Task Prompt & Output Style", subtitle = "How Task AI writes files, notes, and summaries") {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TaskOutputStyle.entries.forEach { style ->
                SelectableChip(label = style.displayName, selected = cfg.outputStyle == style, onClick = {
                    onUpdateConfig { it.copy(outputStyle = style) }
                })
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text("Preferred Language", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Hinglish", "English", "Hindi").forEach { lang ->
                SelectableChip(label = lang, selected = cfg.preferredLanguage == lang, onClick = {
                    onUpdateConfig { it.copy(preferredLanguage = lang) }
                })
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text("Default File Extension", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(".md", ".txt", ".json", ".html").forEach { ext ->
                SelectableChip(label = ext, selected = cfg.defaultFileExtension == ext, onClick = {
                    onUpdateConfig { it.copy(defaultFileExtension = ext) }
                })
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        ClayTextField(
            value = cfg.customSystemInstructions,
            onValueChange = { ins -> onUpdateConfig { it.copy(customSystemInstructions = ins) } },
            label = "Custom System Instructions (optional)",
            placeholder = "e.g., Always organize files inside /VenomTasks with clear headings"
        )
    }
}

@Composable
private fun QuickMacrosSection(
    cfg: TaskAgentConfig,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onRunMacro: (TaskMacro) -> Unit
) {
    var newTitle by remember { mutableStateOf("") }
    var newPrompt by remember { mutableStateOf("") }

    SettingsCard(title = "Saved Workflows & Macros", subtitle = "Tap Run to execute immediately in Tasks tab") {
        cfg.macros.forEach { macro ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ClayColors.SurfaceSoft)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(macro.title, style = MaterialTheme.typography.labelLarge, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                    Text(macro.prompt, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
                }
                ActionPill("Run") { onRunMacro(macro) }
                ActionPill("Del", tint = VenomColors.CrimsonAccent) {
                    onUpdateConfig { it.copy(macros = it.macros.filterNot { m -> m.id == macro.id }) }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        ClayTextField(value = newTitle, onValueChange = { newTitle = it }, label = "New Macro Title", placeholder = "e.g., Clean Downloads")
        Spacer(modifier = Modifier.height(6.dp))
        ClayTextField(value = newPrompt, onValueChange = { newPrompt = it }, label = "Macro Prompt", placeholder = "What should Task AI do?")
        Spacer(modifier = Modifier.height(8.dp))
        ActionPill("Add Macro") {
            if (newTitle.isNotBlank() && newPrompt.isNotBlank()) {
                val added = TaskMacro(UUID.randomUUID().toString(), newTitle.trim(), newPrompt.trim())
                onUpdateConfig { it.copy(macros = it.macros + added) }
                newTitle = ""
                newPrompt = ""
            }
        }
    }
}

// ─── FLAGSHIP DARK OBSIDIAN STUDIO COMPONENTS ────────────────────────────────────

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    onHeaderClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF111827))
            .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onHeaderClick != null) Modifier.clickable(onClick = onHeaderClick) else Modifier),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
        }
        Spacer(modifier = Modifier.height(2.dp))
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = VenomColors.TextPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = VenomColors.VioletAccent,
                uncheckedThumbColor = VenomColors.TextSecondary,
                uncheckedTrackColor = VenomColors.GlassFillStrong,
                uncheckedBorderColor = VenomColors.GlassBorder
            )
        )
    }
}

@Composable
private fun SelectableChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) VenomColors.VioletAccent else ClayColors.SurfaceSoft)
            .border(1.dp, if (selected) Color(0xFF3B82F6) else Color(0xFF293548), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) Color.White else VenomColors.TextSecondary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun ActionPill(
    label: String,
    tint: Color = VenomColors.CyanAccent,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val labelColor = if (VenomColors.isDarkMode) tint else VenomColors.TextPrimary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = if (VenomColors.isDarkMode) 0.16f else 0.14f))
            .border(1.dp, tint.copy(alpha = 0.48f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = labelColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ClayTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = VenomColors.TextSecondary) },
        placeholder = { Text(placeholder, color = VenomColors.TextMuted) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
        colors = clayTextFieldColors()
    )
}

@Composable
private fun clayTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = VenomColors.TextPrimary,
    unfocusedTextColor = VenomColors.TextPrimary,
    cursorColor = VenomColors.CyanAccent,
    focusedContainerColor = Color(0xFF0A0F1D),
    unfocusedContainerColor = Color(0xFF0A0F1D),
    focusedBorderColor = VenomColors.CyanAccent,
    unfocusedBorderColor = Color(0xFF243044)
)

private data class StudioQuotaDisplay(
    val labelText: String,
    val barFraction: Float,
    val accentColor: Color
)

/**
 * Honest quota display resolver: prevents "100% remaining" from being shown as "100% used" (red bar).
 * Shows real live status without fake 100% red bars when exact usage percentage is unavailable.
 */
private fun resolveStudioQuotaDisplay(agy: com.venomai.free.taskagent.AgyBridgeStatus): StudioQuotaDisplay {
    val metric = agy.quotaMetrics.firstOrNull { it.percent != null }
    if (metric != null) {
        val rawText = "${metric.label} ${metric.valueText}".lowercase()
        val isRemaining = (rawText.contains("remaining") || rawText.contains("left") || rawText.contains("available") || rawText.contains("free")) &&
            !rawText.contains("used")
        val pct = metric.percent!!.coerceIn(0, 100)
        // Extract explicit printed number in valueText when available so remaining displays faithfully
        val printedNum = Regex("(\\d{1,3})\\s*%").find(metric.valueText)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
        return if (isRemaining) {
            val rem = printedNum ?: (100 - pct)
            val color = when {
                rem <= 15 -> VenomColors.CrimsonAccent
                rem <= 35 -> VenomColors.AmberAccent
                else -> VenomColors.EmeraldAccent
            }
            StudioQuotaDisplay(labelText = "$rem% remaining", barFraction = rem / 100f, accentColor = color)
        } else {
            val used = printedNum ?: pct
            val color = when {
                used >= 85 -> VenomColors.CrimsonAccent
                used >= 65 -> VenomColors.AmberAccent
                else -> VenomColors.EmeraldAccent
            }
            StudioQuotaDisplay(labelText = "$used% used", barFraction = used / 100f, accentColor = color)
        }
    }
    val fallbackText = agy.quotaText.trim().take(32)
    return when {
        !agy.authenticated -> StudioQuotaDisplay("Sign in required", 0f, VenomColors.AmberAccent)
        fallbackText.isNotBlank() -> StudioQuotaDisplay(fallbackText, 0.25f, VenomColors.EmeraldAccent)
        else -> StudioQuotaDisplay("Active • Live", 0.25f, VenomColors.EmeraldAccent)
    }
}

private fun studioPageVisual(page: TaskSettingsPage): Triple<Int, Color, Boolean> = when (page) {
    TaskSettingsPage.HUB -> Triple(R.drawable.ic_spark, VenomColors.CyanAccent, true)
    TaskSettingsPage.AGY_ENGINE -> Triple(R.drawable.ic_google_logo, VenomColors.CyanAccent, false)
    TaskSettingsPage.AGY_MODELS -> Triple(R.drawable.ic_spark_dot, VenomColors.VioletAccent, true)
    TaskSettingsPage.AGY_QUOTA -> Triple(R.drawable.ic_bolt, VenomColors.EmeraldAccent, true)
    TaskSettingsPage.LINUX_ENGINE -> Triple(R.drawable.ic_layers, VenomColors.CyanAccent, true)
    TaskSettingsPage.RULES_MANAGER -> Triple(R.drawable.ic_shield, VenomColors.VioletAccent, true)
    TaskSettingsPage.AGY_EXTENSIONS -> Triple(R.drawable.ic_shortcuts_grid, VenomColors.CyanAccent, true)
    TaskSettingsPage.CODING_MEMORY -> Triple(R.drawable.ic_history, VenomColors.EmeraldAccent, true)
    TaskSettingsPage.TERMINAL -> Triple(R.drawable.ic_bolt, VenomColors.AmberAccent, true)
    TaskSettingsPage.WORKSPACE -> Triple(R.drawable.ic_document, VenomColors.CyanAccent, true)
    TaskSettingsPage.MEDIA_GEN -> Triple(R.drawable.ic_image, VenomColors.VioletAccent, true)
    TaskSettingsPage.INSPECTOR -> Triple(R.drawable.ic_mic, VenomColors.EmeraldAccent, true)
    TaskSettingsPage.MACROS -> Triple(R.drawable.ic_spark, VenomColors.AmberAccent, true)
    TaskSettingsPage.PROMPT_STYLE -> Triple(R.drawable.ic_chat, VenomColors.CyanAccent, true)
    TaskSettingsPage.SAFETY -> Triple(R.drawable.ic_shield, VenomColors.EmeraldAccent, true)
    TaskSettingsPage.LIMITS -> Triple(R.drawable.ic_alarm_clock, VenomColors.AmberAccent, true)
    TaskSettingsPage.SAFE_TRASH -> Triple(R.drawable.ic_trash, VenomColors.CrimsonAccent, true)
}
