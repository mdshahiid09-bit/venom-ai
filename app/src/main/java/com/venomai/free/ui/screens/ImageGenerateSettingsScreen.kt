package com.venomai.free.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.imagegen.ImageGenerateConfig
import com.venomai.free.imagegen.ImageGenerateStatus
import com.venomai.free.imagegen.ImageGenerateTarget
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.claySurface

@Composable
fun ImageGenerateSettingsScreen(
    config: ImageGenerateConfig,
    status: ImageGenerateStatus,
    onBack: () -> Unit,
    onUpdateConfig: ((ImageGenerateConfig) -> ImageGenerateConfig) -> Unit,
    onOpenTaskSettings: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val context = LocalContext.current
    val accessibilityOn = VenomAccessibilityService.isRunning()
    var showInstalledPicker by remember { mutableStateOf(false) }

    val installedLaunchableApps = remember(showInstalledPicker) {
        if (!showInstalledPicker) emptyList()
        else runCatching {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(mainIntent, 0)
                .map { info ->
                    val label = info.loadLabel(pm).toString()
                    val pkg = info.activityInfo.packageName
                    label to pkg
                }
                .distinctBy { it.second }
                .sortedBy { it.first.lowercase() }
        }.getOrDefault(emptyList())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 7.dp)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_back),
                    contentDescription = "Back",
                    tint = ClayColors.TextDark,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Image Generate Studio",
                    style = MaterialTheme.typography.titleLarge,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Active: ${config.effectiveTargetLabel()} • Voice & Command Ready",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.AccentBlue,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
            // Live Status & Accessibility Health Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.UserBubbleSky, cornerRadius = 22.dp, depth = 7.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Status: ${status.statusText}",
                    style = MaterialTheme.typography.labelLarge,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (accessibilityOn) "Automation Service: Active" else "Automation Service: OFF (Tasks Tab Fallback Ready)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (accessibilityOn) Color(0xFF047857) else Color(0xFFD97706),
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!accessibilityOn) {
                        Text(
                            text = "Enable",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(ClayColors.AccentBlue)
                                .clickable(onClick = onOpenPermissions)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Target Destination Selector (ChatGPT / Gemini / Custom App / Tasks Tab)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 7.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Image Generation Provider",
                    style = MaterialTheme.typography.titleMedium,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Choose where Venom AI generates images on voice command (also switchable by voice).",
                    style = MaterialTheme.typography.bodySmall,
                    color = ClayColors.TextMuted
                )

                ImageGenerateTarget.entries.forEach { target ->
                    val selected = config.activeTarget == target
                    val installedBadge = when (target) {
                        ImageGenerateTarget.CHATGPT, ImageGenerateTarget.GEMINI -> {
                            val ok = context.packageManager.getLaunchIntentForPackage(target.defaultPackage) != null
                            if (ok) "Installed" else "Not Installed"
                        }
                        ImageGenerateTarget.TASKS_TAB -> "Built-in API"
                        ImageGenerateTarget.CUSTOM_APP -> config.customAppName.ifBlank { "Pick App" }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) ClayColors.AccentBlue.copy(alpha = 0.14f) else ClayColors.UserBubbleSky.copy(alpha = 0.4f))
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) ClayColors.AccentBlue else ClayColors.TextMuted.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onUpdateConfig { it.copy(activeTarget = target) } }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = target.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = ClayColors.TextDark,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = target.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = ClayColors.TextMuted
                            )
                        }
                        Text(
                            text = if (selected) "ACTIVE" else installedBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) Color.White else ClayColors.AccentBlue,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) ClayColors.AccentBlue else ClayColors.SurfaceWhite)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (config.activeTarget == ImageGenerateTarget.CUSTOM_APP) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = config.customAppName,
                        onValueChange = { n -> onUpdateConfig { it.copy(customAppName = n) } },
                        label = { Text("Custom App Name") },
                        placeholder = { Text("e.g., Meta AI, Grok, Bing") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ClayColors.TextDark,
                            unfocusedTextColor = ClayColors.TextDark,
                            focusedBorderColor = ClayColors.AccentBlue
                        )
                    )
                    OutlinedTextField(
                        value = config.customAppPackage,
                        onValueChange = { p -> onUpdateConfig { it.copy(customAppPackage = p) } },
                        label = { Text("Package Name") },
                        placeholder = { Text("e.g., ai.x.grok") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ClayColors.TextDark,
                            unfocusedTextColor = ClayColors.TextDark,
                            focusedBorderColor = ClayColors.AccentBlue
                        )
                    )
                    Text(
                        text = if (showInstalledPicker) "Hide Installed Apps" else "Pick from Installed Apps",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(ClayColors.AccentBlue)
                            .clickable { showInstalledPicker = !showInstalledPicker }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                    if (showInstalledPicker) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            installedLaunchableApps.take(40).forEach { (label, pkg) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ClayColors.UserBubbleSky.copy(alpha = 0.5f))
                                        .clickable {
                                            onUpdateConfig { it.copy(customAppName = label, customAppPackage = pkg) }
                                            showInstalledPicker = false
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelMedium, color = ClayColors.TextDark, fontWeight = FontWeight.Bold)
                                    Text(pkg, style = MaterialTheme.typography.labelSmall, color = ClayColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                if (config.activeTarget == ImageGenerateTarget.TASKS_TAB) {
                    Text(
                        text = "Configure Imagen / OpenRouter / OpenAI API Keys ->",
                        style = MaterialTheme.typography.labelMedium,
                        color = ClayColors.AccentBlue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable(onClick = onOpenTaskSettings)
                            .padding(vertical = 4.dp)
                    )
                }
            }

            // Smart Behavior Toggles
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 7.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Smart Voice & Analysis Behavior",
                    style = MaterialTheme.typography.titleMedium,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
                ImgGenToggle(
                    title = "Ask Ideas & Suggest Styles",
                    subtitle = "First asks what image to make and suggests 2-3 creative styles",
                    checked = config.askIdeasAndSuggestStyles,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(askIdeasAndSuggestStyles = v) } }
                )
                ImgGenToggle(
                    title = "Live Generation Progress Updates",
                    subtitle = "Announces when image is generating in ChatGPT / Gemini / Tasks Tab",
                    checked = config.announceLiveProgress,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(announceLiveProgress = v) } }
                )
                ImgGenToggle(
                    title = "Auto-Analyze Generated Image",
                    subtitle = "Inspects created image via Vision AI and describes details back to you",
                    checked = config.autoAnalyzeAfterGenerate,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(autoAnalyzeAfterGenerate = v) } }
                )
                ImgGenToggle(
                    title = "Smart Fallback to Tasks Tab API",
                    subtitle = "Auto-falls back to Tasks Tab if Accessibility is OFF or app is missing",
                    checked = config.smartFallbackToTasksTab,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(smartFallbackToTasksTab = v) } }
                )

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "External App Generation Wait Time",
                    style = MaterialTheme.typography.labelMedium,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(15, 25, 35, 45).forEach { sec ->
                        val active = config.externalWaitSeconds == sec
                        Text(
                            text = "${sec}s",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) Color.White else ClayColors.TextDark,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) ClayColors.AccentBlue else ClayColors.UserBubbleSky)
                                .clickable { onUpdateConfig { it.copy(externalWaitSeconds = sec) } }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ImgGenToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = ClayColors.TextDark, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ClayColors.TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ClayColors.AccentBlue)
        )
    }
}
