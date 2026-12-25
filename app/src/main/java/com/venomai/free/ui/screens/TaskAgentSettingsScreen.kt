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
import androidx.compose.foundation.layout.navigationBarsPadding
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
    HUB("Menu", "Account, usage, appearance, permissions and rules", ""),
    AGY_ENGINE("Account Profile", "Google profile, Sign In, Switch Account and Sign Out", ""),
    AGY_MODELS("Models Studio", "Live plan models, reasoning effort and execution mode", "Models"),
    AGY_QUOTA("Usage", "Plan status, Weekly & 5-hour limits", ""),
    APPEARANCE("Appearance", "System, Light or Dark", ""),
    AGY_EXTENSIONS("Agents, MCP & Plugins", "Manage agents, MCP servers, plugins and CLI console", "CLI"),
    LINUX_ENGINE("Built-In Linux Engine", "ARM64 RootFS, PRoot runtime and zero-redownload repair", "Linux"),
    CODING_MEMORY("Workspace & Memory", "Sandbox or custom project folder and coding memory", "Memory"),
    RULES_MANAGER("Rules", "Custom instructions for Antigravity", ""),
    MEDIA_GEN("Image & Video Studio", "Google Flow, Veo, Imagen, Flux and custom media APIs", "Studio"),
    WORKSPACE("Storage Paths", "Default storage root and protected directory rules", "Storage"),
    SAFETY("Permissions", "Sandbox vs strict confirmation and safety guards", ""),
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
    var activePage by remember {
        mutableStateOf(
            when (com.venomai.free.taskagent.AgyStudioNavBridge.consumePendingPage()) {
                "SAFETY" -> TaskSettingsPage.SAFETY
                "USAGE", "AGY_QUOTA" -> TaskSettingsPage.AGY_QUOTA
                "APPEARANCE" -> TaskSettingsPage.APPEARANCE
                else -> TaskSettingsPage.HUB
            }
        )
    }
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
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Unified Minimal Reference Top Bar: circular Back + centered title + contextual action
        var rulesCreateTick by remember { mutableStateOf(0) }
        val showRefresh = activePage == TaskSettingsPage.AGY_QUOTA || activePage == TaskSettingsPage.AGY_ENGINE
        val isRulesPage = activePage == TaskSettingsPage.RULES_MANAGER
        AgyMinimalScreenHeader(
            title = activePage.title,
            subtitle = null,
            onBack = {
                if (activePage == TaskSettingsPage.HUB) onBack() else activePage = TaskSettingsPage.HUB
            },
            onActionClick = when {
                isRulesPage -> { { rulesCreateTick++ } }
                showRefresh -> {
                    {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                        onFeedback("Syncing Antigravity CLI...")
                    }
                }
                else -> null
            },
            actionIconRes = R.drawable.ic_refresh,
            actionContentDescription = if (isRulesPage) "New rule" else "Refresh",
            actionText = if (isRulesPage) "+ New" else null
        )

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activePage) {
                TaskSettingsPage.HUB -> {
                    // Ultra-clean core 5-item Antigravity Menu (zero Studio Bento bloat, zero Logs/Terminal/Update clutter)
                    val coreMenuItems = listOf(
                        TaskSettingsPage.AGY_ENGINE,
                        TaskSettingsPage.AGY_QUOTA,
                        TaskSettingsPage.APPEARANCE,
                        TaskSettingsPage.SAFETY,
                        TaskSettingsPage.RULES_MANAGER
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(ClayColors.SurfaceWhite)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(22.dp))
                    ) {
                        val cachedProfile by com.venomai.free.taskagent.AgyReferencePreferences.profileFlow.collectAsState()
                        val effectiveProfile = remember(agy.accountEmail, agy.accountName, agy.accountPictureUrl, agy.accountPlan, cachedProfile) {
                            resolveEffectiveAgyProfile(agy.accountEmail, agy.accountName, agy.accountPictureUrl, agy.accountPlan, cachedProfile)
                        }
                        coreMenuItems.forEachIndexed { idx, page ->
                            val subtitleText = when (page) {
                                TaskSettingsPage.AGY_ENGINE -> effectiveProfile.email.ifBlank {
                                    effectiveProfile.bestDisplayName.ifBlank {
                                        if (agy.authenticated) "Signed in" else "Sign in with Google"
                                    }
                                }
                                else -> page.subtitle
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (page == TaskSettingsPage.AGY_QUOTA) {
                                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                                        }
                                        activePage = page
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val (iconRes, iconAccent, tintIcon) = studioPageVisual(page)
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(iconAccent.copy(alpha = 0.14f))
                                        .border(1.dp, iconAccent.copy(alpha = 0.30f), RoundedCornerShape(12.dp)),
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
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VenomColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                                    contentDescription = null,
                                    tint = VenomColors.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (idx < coreMenuItems.lastIndex) {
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

                TaskSettingsPage.AGY_QUOTA -> AgyUsageReferenceScreen(
                    taskState = taskState,
                    onFeedback = onFeedback
                )

                TaskSettingsPage.APPEARANCE -> AgyAppearanceReferenceScreen(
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
                    createRequestTick = rulesCreateTick,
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
private fun AntigravityEngineAuthPage(
    taskState: TaskAgentUiState,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val agy = taskState.agyBridgeStatus
    val context = LocalContext.current
    val bridgeSvc by com.venomai.free.terminal.VenomBridgeService.state.collectAsState()
    val cachedProfile by com.venomai.free.taskagent.AgyReferencePreferences.profileFlow.collectAsState()
    val profile = remember(agy.accountEmail, agy.accountName, agy.accountPictureUrl, agy.accountPlan, cachedProfile) {
        resolveEffectiveAgyProfile(
            liveEmail = agy.accountEmail,
            liveName = agy.accountName,
            livePictureUrl = agy.accountPictureUrl,
            livePlan = agy.accountPlan,
            cached = cachedProfile
        )
    }
    var authCodeInput by remember { mutableStateOf("") }
    var showInlineAuthCodeField by remember { mutableStateOf(false) }

    // Real Google / Antigravity Account Profile Card (zero developer RootFS/CLI/Vault pills)
    AgyAccountProfileCard(
        authenticated = agy.authenticated,
        profile = profile,
        cliVersion = agy.cliVersion,
        bridgeOnline = agy.bridgeOnline || bridgeSvc.bridgeReachable,
        onSignInOrSwitch = {
            val engineReady = agy.bridgeOnline || bridgeSvc.bridgeReachable || (bridgeSvc.hasRootfs && bridgeSvc.hasNode)
            if (!engineReady) {
                onFeedback("Built-in Linux engine is not installed yet.")
            } else {
                showInlineAuthCodeField = true
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.triggerAgyLogin { authUrl, msg ->
                    onFeedback(msg)
                    if (authUrl.isNotBlank()) {
                        openInCustomTabOrBrowser(context, authUrl, android.graphics.Color.TRANSPARENT)
                    }
                }
            }
        },
        onSignOut = {
            if (!agy.bridgeOnline && !bridgeSvc.bridgeReachable) {
                onFeedback("Engine is offline — start it before signing out.")
            } else {
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.logoutAgyBridge { msg ->
                    onFeedback(msg)
                }
            }
        }
    )

    AnimatedVisibility(visible = showInlineAuthCodeField || authCodeInput.isNotBlank()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(ClayColors.SurfaceWhite)
                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClayTextField(
                value = authCodeInput,
                onValueChange = { authCodeInput = it },
                label = "Authorize Code",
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
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun StatusChip(label: String, ok: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (ok) VenomColors.EmeraldAccent.copy(alpha = 0.14f) else VenomColors.CrimsonAccent.copy(alpha = 0.14f))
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
                        Text(agentLine, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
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
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = m.id,
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Text(
                            text = m.tier.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) VenomColors.GlassFillStrong else VenomColors.CyanAccent.copy(alpha = 0.14f))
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
                .background(ClayColors.SurfaceSoft)
                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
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
                        .background(if (linuxState.prootAvailable) VenomColors.EmeraldAccent.copy(alpha = 0.14f) else ClayColors.SurfaceWhite)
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
    var vidKeyInput by remember { mutableStateOf("") }

    SettingsCard(
        title = "Image Generation (Agy-Only)",
        subtitle = "Powered directly by Venom Code — no separate image API keys needed"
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
    val context = LocalContext.current
    val currentToolPerm by com.venomai.free.taskagent.AgyReferencePreferences.toolPermissionFlow.collectAsState()
    var showFullAccessConfirm by remember { mutableStateOf(false) }
    val isFullAccessOn = cfg.agyMode.equals("full-access", ignoreCase = true) || cfg.agyMode.equals("auto", ignoreCase = true)

    SettingsCard(
        title = "Terminal Access",
        subtitle = "Synced live to ~/.gemini/antigravity-cli/settings.json"
    ) {
        if (isFullAccessOn) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.AmberAccent.copy(alpha = 0.14f))
                    .border(1.dp, VenomColors.AmberAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Full Access ON",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.AmberAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Turn OFF",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        com.venomai.free.taskagent.AgyReferencePreferences.setToolPermission(
                            context,
                            com.venomai.free.taskagent.AgyToolPermission.STRICT
                        )
                        onUpdateConfig { it.copy(agyMode = com.venomai.free.taskagent.AgyToolPermission.STRICT.wireValue) }
                    }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
        com.venomai.free.taskagent.AgyToolPermission.entries.forEach { perm ->
            val selected = currentToolPerm == perm && !isFullAccessOn
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) VenomColors.CyanAccent.copy(alpha = 0.12f) else ClayColors.SurfaceSoft)
                    .border(
                        width = 1.dp,
                        color = if (selected) VenomColors.CyanAccent.copy(alpha = 0.5f) else VenomColors.GlassBorderSubtle,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable {
                        com.venomai.free.taskagent.AgyReferencePreferences.setToolPermission(context, perm)
                        onUpdateConfig { it.copy(agyMode = perm.wireValue) }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = perm.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (perm == com.venomai.free.taskagent.AgyToolPermission.PROCEED_IN_SANDBOX)
                            "Auto-proceed safely inside the active project sandbox"
                        else "Ask before edits or commands (default safe mode)",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                }
                if (selected) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = "Selected",
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isFullAccessOn) VenomColors.AmberAccent.copy(alpha = 0.12f) else ClayColors.SurfaceSoft)
                .border(
                    width = 1.dp,
                    color = if (isFullAccessOn) VenomColors.AmberAccent.copy(alpha = 0.5f) else VenomColors.GlassBorderSubtle,
                    shape = RoundedCornerShape(14.dp)
                )
                .clickable {
                    if (!isFullAccessOn) showFullAccessConfirm = true
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Full Access (Auto)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Runs commands automatically; app-level catastrophic guards remain active",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextMuted
                )
            }
            if (isFullAccessOn) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "Selected",
                    tint = VenomColors.AmberAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Runs in background mode cannot pause mid-task for individual command prompts.",
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextMuted
        )
    }
    if (showFullAccessConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showFullAccessConfirm = false },
            containerColor = ClayColors.SurfaceWhite,
            title = {
                Text("Enable Full Access?", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Antigravity CLI will run edits and shell commands without prompting. App-level blocks for catastrophic commands (rm -rf /, mkfs, dd, force-push) stay ON.",
                    color = VenomColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showFullAccessConfirm = false
                    onUpdateConfig { it.copy(agyMode = "auto") }
                }) {
                    Text("Enable Full Access", color = VenomColors.AmberAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showFullAccessConfirm = false }) {
                    Text("Cancel", color = VenomColors.TextSecondary)
                }
            }
        )
    }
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
                        .background(ClayColors.SurfaceSoft)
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
            .clip(RoundedCornerShape(20.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(20.dp))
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
            .border(1.dp, if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextSecondary,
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
    focusedContainerColor = ClayColors.SurfaceSoft,
    unfocusedContainerColor = ClayColors.SurfaceSoft,
    focusedBorderColor = VenomColors.CyanAccent,
    unfocusedBorderColor = VenomColors.GlassBorderSubtle
)

private fun studioPageVisual(page: TaskSettingsPage): Triple<Int, Color, Boolean> = when (page) {
    TaskSettingsPage.HUB -> Triple(R.drawable.ic_spark, VenomColors.CyanAccent, true)
    TaskSettingsPage.AGY_ENGINE -> Triple(R.drawable.ic_google_logo, VenomColors.CyanAccent, false)
    TaskSettingsPage.AGY_MODELS -> Triple(R.drawable.ic_spark_dot, VenomColors.VioletAccent, true)
    TaskSettingsPage.AGY_QUOTA -> Triple(R.drawable.ic_bolt, VenomColors.EmeraldAccent, true)
    TaskSettingsPage.APPEARANCE -> Triple(R.drawable.ic_spark, VenomColors.CyanAccent, true)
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
