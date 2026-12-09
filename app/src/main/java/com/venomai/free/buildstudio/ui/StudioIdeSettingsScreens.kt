package com.venomai.free.buildstudio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.BuildConfig
import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.BuildStudioPalette
import com.venomai.free.ui.theme.VenomColors

/**
 * J. Dedicated Settings Hub & 10 Nested Sub-Screens (properly integrated into StudioBackStackState).
 */
@Composable
fun StudioSettingsHubScreen(
    subScreen: StudioSettingsSubScreen,
    uiState: VenomUiState,
    autosaveEnabled: Boolean,
    palette: BuildStudioPalette,
    onSelectSubScreen: (StudioSettingsSubScreen) -> Unit,
    onSelectThemeMode: (BuildStudioThemeMode) -> Unit,
    onToggleAutoVerify: (Boolean) -> Unit,
    onToggleAutoCheckpoint: (Boolean) -> Unit,
    onToggleAutoExportZip: (Boolean) -> Unit,
    onToggleAutoRunWebsite: (Boolean) -> Unit,
    onToggleAutosave: (Boolean) -> Unit,
    onOpenAiProviders: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenApiKey: () -> Unit,
    onOpenPlans: () -> Unit
) {
    if (subScreen == StudioSettingsSubScreen.ROOT) {
        val sections = StudioSettingsSubScreen.entries.filter { it != StudioSettingsSubScreen.ROOT }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sections, key = { it.name }) { sec ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSubScreen(sec) },
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sec.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                            Text(sec.subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        }
                        Text("›", style = MaterialTheme.typography.titleMedium, color = palette.textSecondary)
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (subScreen) {
            StudioSettingsSubScreen.APPEARANCE -> {
                item {
                    SettingsSectionCard(title = "Build Studio Theme", palette = palette) {
                        Text(
                            "Build Studio automatically syncs with your active Venom AI UI Design Theme, or lets you override Light / Dark / System mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            BuildStudioThemeMode.entries.forEach { mode ->
                                val sel = uiState.settings.buildStudioThemeMode == mode
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sel) palette.primary else palette.surface,
                                    border = BorderStroke(1.dp, if (sel) palette.primary else palette.border),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onSelectThemeMode(mode) }
                                ) {
                                    Text(
                                        mode.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (sel) VenomColors.onAccent(palette.primary) else palette.textPrimary,
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            StudioSettingsSubScreen.AI_PROVIDERS -> {
                item {
                    SettingsSectionCard(title = "Coding AI Providers & Encrypted Keys", palette = palette) {
                        Text(
                            "Configure Gemini, OpenRouter, Groq, NVIDIA NIM, or Custom OpenAI-compatible endpoints strictly isolated from your Live Voice API key.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onOpenAiProviders,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VenomColors.onAccent(palette.primary))
                        ) { Text("Configure Coding AI Providers") }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = onOpenApiKey, modifier = Modifier.fillMaxWidth()) {
                            Text("Manage Voice Live API Key", color = palette.textPrimary)
                        }
                    }
                }
            }
            StudioSettingsSubScreen.MODELS -> {
                item {
                    val webCfg = uiState.buildStudioAiConfig.websiteSettings
                    val andCfg = uiState.buildStudioAiConfig.androidSettings
                    SettingsSectionCard(title = "Active Coding Models", palette = palette) {
                        Text(
                            "Web / React Primary: ${webCfg.primaryProvider.displayName}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            "Model ID: ${uiState.buildStudioAiConfig.slotFor(com.venomai.free.buildstudio.providers.BuildTargetType.WEBSITE, webCfg.primaryProvider).effectiveModelLabel()}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = palette.secondary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Android Primary: ${andCfg.primaryProvider.displayName}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            "Model ID: ${uiState.buildStudioAiConfig.slotFor(com.venomai.free.buildstudio.providers.BuildTargetType.ANDROID, andCfg.primaryProvider).effectiveModelLabel()}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = palette.secondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onOpenAiProviders, modifier = Modifier.fillMaxWidth()) {
                            Text("Change Models & Fetch Live Catalog")
                        }
                    }
                }
            }
            StudioSettingsSubScreen.WORKSPACE -> {
                item {
                    SettingsSectionCard(title = "Workspace & Editor Automation", palette = palette) {
                        IdeToggleRow("Editor Autosave (1.5s debounce)", "Automatically save code edits to active workspace", autosaveEnabled, onToggleAutosave, palette)
                        IdeToggleRow("Auto-Verify Generated Files", "Validate syntax & workspace structure after AI edits", uiState.studioAutoVerifyFiles, onToggleAutoVerify, palette)
                        IdeToggleRow("Auto-Checkpoint Backups", "Create rollback snapshot before every AI edit", uiState.studioAutoCheckpoint, onToggleAutoCheckpoint, palette)
                        IdeToggleRow("Auto-Export Workspace ZIP", "Bundle downloadable ZIP after major builds", uiState.studioAutoExportZip, onToggleAutoExportZip, palette)
                    }
                }
            }
            StudioSettingsSubScreen.TERMINAL -> {
                item {
                    SettingsSectionCard(title = "Persistent Shell Configuration", palette = palette) {
                        Text("Shell Binary: /system/bin/sh (Persistent ProcessBuilder)", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium, color = palette.secondary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "PATH automatically includes Termux bin (/data/data/com.termux/files/usr/bin) when accessible, plus built-in workspace commands (ls, tree, pwd, cat, mv, touch, mkdir).",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }
            }
            StudioSettingsSubScreen.PREVIEW -> {
                item {
                    SettingsSectionCard(title = "Live Preview & Localhost Server", palette = palette) {
                        IdeToggleRow("Auto-Run Localhost Preview", "Start 127.0.0.1 server automatically when a website/React project builds", uiState.settings.autoRunWebsite, onToggleAutoRunWebsite, palette)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Server Status: ${if (uiState.localServerState.isRunning) "Running at ${uiState.localServerState.url}" else "Stopped"}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary
                        )
                    }
                }
            }
            StudioSettingsSubScreen.STORAGE_BACKUP -> {
                item {
                    SettingsSectionCard(title = "Storage & Encrypted Backups", palette = palette) {
                        Text(
                            "Saved Projects: ${uiState.buildStudioProjects.size} • Conversations: ${uiState.studioConversations.size}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onOpenBackup, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Encrypted Backup & Restore")
                        }
                    }
                }
            }
            StudioSettingsSubScreen.NOTIFICATIONS -> {
                item {
                    SettingsSectionCard(title = "IDE Notifications", palette = palette) {
                        Text(
                            "Build Studio displays real-time in-app snackbars and Agent Activity updates for file edits, terminal exits, and localhost server events.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }
            }
            StudioSettingsSubScreen.PERMISSIONS -> {
                item {
                    SettingsSectionCard(title = "Workspace & Runtime Permissions", palette = palette) {
                        Text(
                            "• Local App Storage: Active (private app filesDir — zero storage permission popup required)\n" +
                                "• Localhost Loopback (127.0.0.1): Active for real Live Preview\n" +
                                "• EncryptedSharedPreferences: Active for coding API keys",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }
            }
            StudioSettingsSubScreen.ABOUT -> {
                item {
                    SettingsSectionCard(title = "Venom Build Studio IDE", palette = palette) {
                        Text("Version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Native Kotlin + Jetpack Compose + Material 3 AI Coding Workspace with centralized 8-tier Android Back navigation, multi-session persistent shell, syntax-highlighted multi-tab editor, and real localhost React/HTML Live Preview.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = onOpenPlans, modifier = Modifier.fillMaxWidth()) {
                            Text("Plans & License", color = palette.primary)
                        }
                    }
                }
            }
            StudioSettingsSubScreen.ROOT -> Unit
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    palette: BuildStudioPalette,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            content()
        }
    }
}

@Composable
private fun IdeToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: BuildStudioPalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
