package com.venomai.free.buildstudio.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.venomai.free.R
import com.venomai.free.buildstudio.web.DiffLineType
import com.venomai.free.buildstudio.web.EditableHtmlElement
import com.venomai.free.buildstudio.web.WebsiteBuildStage
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme

private enum class WebsiteStudioTab(val label: String) {
    BUILD("Build"),
    PREVIEW("Preview"),
    EDIT_HISTORY("AI Edit & History")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildStudioWebsiteBuilderScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onStartGeneration: (String, String) -> Unit,
    onCancelGeneration: () -> Unit,
    onRetryGeneration: (String) -> Unit,
    onApplyAiPatch: (String, EditableHtmlElement?) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onRestoreVersion: (Int) -> Unit,
    onExportDownloads: (String, ByteArray) -> Unit,
    onExportSafUri: (Uri, ByteArray) -> Unit,
    onOpenChromeIntent: (String) -> Intent?,
    onCreateShareIntent: (String, ByteArray) -> Intent,
    onResolveFallbackPrompt: (Boolean) -> Unit,
    onOpenPlansLicense: () -> Unit,
    onOpenBuyPlan: () -> Unit,
    onRunLocalhost: (Boolean) -> Unit = {},
    onStopLocalhost: () -> Unit = {},
    onRefreshLocalhost: () -> Unit = {},
    onToggleAutoRunWebsite: (Boolean) -> Unit = {}
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val context = LocalContext.current
        val entitlements = uiState.currentEntitlements()
        val isUnlocked = entitlements.buildStudioWebsiteBuilderAllowed

        val activeProject = uiState.buildStudioProjects.firstOrNull { it.id == uiState.activeWebsiteProjectId }
        var selectedTab by remember(uiState.activeWebsiteHtml.isNotEmpty()) {
            mutableStateOf(
                if (uiState.activeWebsiteHtml.isNotEmpty()) WebsiteStudioTab.PREVIEW else WebsiteStudioTab.BUILD
            )
        }
        var projectNameDraft by remember(activeProject?.id) {
            mutableStateOf(activeProject?.name ?: "My Website")
        }
        var masterPromptDraft by remember { mutableStateOf("") }
        var editInstructionDraft by remember { mutableStateOf("") }
        var selectedElement by remember(uiState.activeWebsiteHtml) {
            mutableStateOf<EditableHtmlElement?>(null)
        }
        var mobileViewport by remember { mutableStateOf(true) }
        var fullScreenPreview by remember { mutableStateOf(false) }
        var reloadNonce by remember { mutableStateOf(0) }
        val activeLocalUrl = uiState.localServerState.url.takeIf {
            uiState.localServerState.isRunning && it.isNotBlank()
        }

        val safCreateLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("text/html")
        ) { uri ->
            if (uri != null && uiState.activeWebsiteHtml.isNotBlank()) {
                onExportSafUri(uri, uiState.activeWebsiteHtml.toByteArray(Charsets.UTF_8))
            }
        }

        val isBuilding = uiState.websiteBuildStage in setOf(
            WebsiteBuildStage.PREPARING,
            WebsiteBuildStage.CALLING_AI,
            WebsiteBuildStage.VALIDATING,
            WebsiteBuildStage.SAVING
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)))
        ) {
            if (fullScreenPreview && uiState.activeWebsiteHtml.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.surface)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (mobileViewport) "Mobile Preview" else "Desktop Preview",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                reloadNonce++
                                if (activeLocalUrl != null) onRefreshLocalhost()
                            }) {
                                Text("Refresh")
                            }
                            OutlinedButton(onClick = { onRunLocalhost(true) }) {
                                Text("Chrome")
                            }
                            OutlinedButton(onClick = { mobileViewport = !mobileViewport }) {
                                Text(if (mobileViewport) "Desktop" else "Mobile")
                            }
                            Button(onClick = { fullScreenPreview = false }) {
                                Text("Exit")
                            }
                        }
                    }
                    SecureWebsiteWebView(
                        html = uiState.activeWebsiteHtml,
                        previewUrl = activeLocalUrl,
                        reloadNonce = reloadNonce,
                        mobileViewport = mobileViewport,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = onBack,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = palette.surfaceElevated,
                                contentColor = palette.textPrimary
                            )
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "Back",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Website Builder",
                                style = MaterialTheme.typography.headlineSmall,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (activeLocalUrl != null) "Live: $activeLocalUrl" else "Single-file HTML/CSS/JS + Localhost",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (activeLocalUrl != null) palette.secondary else palette.textSecondary,
                                maxLines = 1
                            )
                        }
                    }

                    // Prominent Top Toolbar: Run, Preview, Refresh, Stop, Open in Chrome + Auto-Run Toggle
                    if (isUnlocked && uiState.activeWebsiteHtml.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(onClick = { onRunLocalhost(true) }) {
                                Text(if (activeLocalUrl != null) "Run / Open Chrome" else "Run")
                            }
                            FilledTonalButton(onClick = {
                                selectedTab = WebsiteStudioTab.PREVIEW
                                fullScreenPreview = true
                            }) {
                                Text("Preview")
                            }
                            OutlinedButton(onClick = {
                                reloadNonce++
                                if (activeLocalUrl != null) onRefreshLocalhost()
                            }) {
                                Text("Refresh")
                            }
                            if (activeLocalUrl != null) {
                                OutlinedButton(onClick = onStopLocalhost) {
                                    Text("Stop", color = MaterialTheme.colorScheme.error)
                                }
                            }
                            OutlinedButton(onClick = {
                                if (activeLocalUrl != null) {
                                    onRunLocalhost(true)
                                } else {
                                    val intent = onOpenChromeIntent(uiState.activeWebsiteHtml)
                                    if (intent != null) {
                                        try { context.startActivity(intent) } catch (_: Exception) {}
                                    }
                                }
                            }) {
                                Text("Open in Chrome")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Auto Run Website (Localhost + Chrome on finish)",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary
                            )
                            Switch(
                                checked = uiState.settings.autoRunWebsite,
                                onCheckedChange = onToggleAutoRunWebsite
                            )
                        }
                    }

                    if (!isUnlocked) {
                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Paid Plan Required",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.warning,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Website Generation & AI Editing are locked on the Free plan. Activate a PRO or MAX key to unlock.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(onClick = onOpenPlansLicense, modifier = Modifier.weight(1f)) {
                                        Text("Activate Key")
                                    }
                                    OutlinedButton(onClick = onOpenBuyPlan, modifier = Modifier.weight(1f)) {
                                        Text("View Plans")
                                    }
                                }
                            }
                        }
                    } else {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            WebsiteStudioTab.entries.forEachIndexed { idx, tab ->
                                SegmentedButton(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    shape = SegmentedButtonDefaults.itemShape(idx, WebsiteStudioTab.entries.size)
                                ) {
                                    Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        AnimatedVisibility(visible = isBuilding) {
                            ElevatedCard(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Live Build Monitor: ${uiState.websiteBuildStage.label}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = palette.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    if (uiState.websiteDetectedSections.isNotEmpty()) {
                                        Text(
                                            text = "Completed: ${uiState.websiteDetectedSections.joinToString(" • ")}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.success
                                        )
                                    }
                                    OutlinedButton(onClick = onCancelGeneration) {
                                        Text("Cancel Build")
                                    }
                                }
                            }
                        }

                        when (selectedTab) {
                            WebsiteStudioTab.BUILD -> {
                                ElevatedCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateContentSize(),
                                    shape = RoundedCornerShape(22.dp),
                                    colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = projectNameDraft,
                                            onValueChange = { projectNameDraft = it },
                                            label = { Text("Project Name") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = masterPromptDraft,
                                            onValueChange = { masterPromptDraft = it },
                                            label = { Text("Master Prompt (responsive single-file index.html)") },
                                            minLines = 4,
                                            maxLines = 8,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Button(
                                                onClick = { onStartGeneration(projectNameDraft, masterPromptDraft) },
                                                enabled = !isBuilding,
                                                modifier = Modifier.weight(1f),
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                                            ) {
                                                Text("Generate Website")
                                            }
                                            if (uiState.websiteBuildStage == WebsiteBuildStage.FAILED ||
                                                uiState.websiteBuildStage == WebsiteBuildStage.CANCELLED
                                            ) {
                                                OutlinedButton(onClick = { onRetryGeneration(projectNameDraft) }) {
                                                    Text("Retry")
                                                }
                                            }
                                        }

                                        uiState.websiteBuildError?.let { err ->
                                            Text(err, style = MaterialTheme.typography.bodyMedium, color = palette.danger)
                                        }
                                        uiState.websiteBackendNotice?.let { notice ->
                                            Surface(
                                                color = palette.warning.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.4f))
                                            ) {
                                                Text(
                                                    text = "Backend Note: $notice",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = palette.textPrimary,
                                                    modifier = Modifier.padding(12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            WebsiteStudioTab.PREVIEW -> {
                                if (uiState.activeWebsiteHtml.isBlank()) {
                                    ElevatedCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                                    ) {
                                        Text(
                                            text = "No website generated or opened yet. Use the Build tab or open one from My Projects.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.textSecondary,
                                            modifier = Modifier.padding(18.dp)
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilterChip(
                                            selected = mobileViewport,
                                            onClick = { mobileViewport = true },
                                            label = { Text("Mobile") }
                                        )
                                        FilterChip(
                                            selected = !mobileViewport,
                                            onClick = { mobileViewport = false },
                                            label = { Text("Desktop") }
                                        )
                                        FilledTonalButton(onClick = { fullScreenPreview = true }) {
                                            Text("Full Screen")
                                        }
                                        OutlinedButton(onClick = {
                                            val intent = onOpenChromeIntent(uiState.activeWebsiteHtml)
                                            if (intent != null) {
                                                try { context.startActivity(intent) } catch (_: Exception) {}
                                            }
                                        }) {
                                            Text("Open in Chrome")
                                        }
                                    }

                                    SecureWebsiteWebView(
                                        html = uiState.activeWebsiteHtml,
                                        previewUrl = activeLocalUrl,
                                        reloadNonce = reloadNonce,
                                        mobileViewport = mobileViewport,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(440.dp)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val htmlBytes = uiState.activeWebsiteHtml.toByteArray(Charsets.UTF_8)
                                        val fileName = "${projectNameDraft.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "website" }}-index.html"
                                        Button(onClick = { onExportDownloads(fileName, htmlBytes) }) {
                                            Text("Download HTML")
                                        }
                                        OutlinedButton(onClick = { safCreateLauncher.launch(fileName) }) {
                                            Text("Save to Folder (SAF)")
                                        }
                                        OutlinedButton(onClick = {
                                            try {
                                                context.startActivity(onCreateShareIntent(fileName, htmlBytes))
                                            } catch (_: Exception) {}
                                        }) {
                                            Text("Share HTML")
                                        }
                                    }
                                }
                            }

                            WebsiteStudioTab.EDIT_HISTORY -> {
                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Targeted AI Patch Editor",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                OutlinedButton(
                                                    onClick = onUndo,
                                                    enabled = activeProject?.canUndo() == true
                                                ) { Text("Undo") }
                                                OutlinedButton(
                                                    onClick = onRedo,
                                                    enabled = activeProject?.canRedo() == true
                                                ) { Text("Redo") }
                                            }
                                        }

                                        if (uiState.websiteEditableElements.isNotEmpty()) {
                                            Text(
                                                text = "Visual Element Selection (optional — tap target element):",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = palette.textSecondary
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                FilterChip(
                                                    selected = selectedElement == null,
                                                    onClick = { selectedElement = null },
                                                    label = { Text("Auto-Detect Section") }
                                                )
                                                uiState.websiteEditableElements.forEach { el ->
                                                    FilterChip(
                                                        selected = selectedElement?.index == el.index,
                                                        onClick = { selectedElement = el },
                                                        label = { Text(el.displayLabel(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    )
                                                }
                                            }
                                        }

                                        OutlinedTextField(
                                            value = editInstructionDraft,
                                            onValueChange = { editInstructionDraft = it },
                                            label = { Text("Targeted Edit Instruction (auto-backup & rollback protected)") },
                                            minLines = 3,
                                            maxLines = 5,
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        Button(
                                            onClick = { onApplyAiPatch(editInstructionDraft, selectedElement) },
                                            enabled = !isBuilding && uiState.activeWebsiteHtml.isNotBlank(),
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                                        ) {
                                            Text("Apply Targeted Patch (Auto-Backup First)")
                                        }

                                        if (uiState.lastPatchDiffLines.isNotEmpty()) {
                                            Text(
                                                text = "Before / After Diff Viewer",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Surface(
                                                color = palette.surfaceSubtle,
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, palette.border)
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp)) {
                                                    uiState.lastPatchDiffLines.take(80).forEach { line ->
                                                        val prefix = when (line.type) {
                                                            DiffLineType.ADDED -> "+ "
                                                            DiffLineType.REMOVED -> "- "
                                                            DiffLineType.UNCHANGED -> "  "
                                                        }
                                                        val color = when (line.type) {
                                                            DiffLineType.ADDED -> palette.success
                                                            DiffLineType.REMOVED -> palette.danger
                                                            DiffLineType.UNCHANGED -> palette.textSecondary
                                                        }
                                                        Text(
                                                            text = "$prefix${line.content}",
                                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                            color = color,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        val versions = activeProject?.versions.orEmpty()
                                        if (versions.isNotEmpty()) {
                                            Text(
                                                text = "Version History (${versions.size} snapshots)",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            versions.reversed().forEach { v ->
                                                val isCurrent = v.versionNumber == activeProject?.currentVersionNumber
                                                Surface(
                                                    color = palette.surfaceSubtle,
                                                    shape = RoundedCornerShape(12.dp),
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isCurrent) palette.primary else palette.border
                                                    )
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            val tag = if (v.isAutoBackup) " • Auto-Backup" else ""
                                                            Text(
                                                                text = "v${v.versionNumber}: ${v.label}$tag",
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                color = palette.textPrimary,
                                                                fontWeight = FontWeight.SemiBold
                                                            )
                                                            if (v.promptSummary.isNotBlank()) {
                                                                Text(
                                                                    text = v.promptSummary,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = palette.textSecondary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }
                                                        if (!isCurrent) {
                                                            OutlinedButton(onClick = { onRestoreVersion(v.versionNumber) }) {
                                                                Text("Restore")
                                                            }
                                                        } else {
                                                            Text("ACTIVE", style = MaterialTheme.typography.labelLarge, color = palette.primary)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            val pendingPrompt = uiState.pendingFallbackSwitchPrompt
            if (pendingPrompt != null) {
                AlertDialog(
                    onDismissRequest = { onResolveFallbackPrompt(false) },
                    title = { Text("Confirm Fallback Provider Switch") },
                    text = {
                        Text(
                            "${pendingPrompt.fromProvider.displayName} failed (${pendingPrompt.failureReason}). Switch to ${pendingPrompt.toProvider.displayName}?"
                        )
                    },
                    confirmButton = {
                        Button(onClick = { onResolveFallbackPrompt(true) }) { Text("Switch & Retry") }
                    },
                    dismissButton = {
                        TextButton(onClick = { onResolveFallbackPrompt(false) }) { Text("Cancel") }
                    }
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SecureWebsiteWebView(
    html: String,
    previewUrl: String? = null,
    reloadNonce: Int = 0,
    mobileViewport: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalBuildStudioPalette.current
    Box(
        modifier = modifier
            .background(palette.surfaceSubtle, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        val frameModifier = if (mobileViewport) {
            Modifier.width(380.dp).fillMaxSize()
        } else {
            Modifier.fillMaxSize()
        }
        AndroidView(
            modifier = frameModifier,
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val scheme = request?.url?.scheme?.lowercase().orEmpty()
                            return scheme != "http" && scheme != "https"
                        }
                    }
                }
            },
            update = { webView ->
                val loadKey = "${previewUrl.orEmpty()}|${html.hashCode()}|$reloadNonce"
                if (webView.tag != loadKey) {
                    webView.tag = loadKey
                    if (!previewUrl.isNullOrBlank()) {
                        webView.loadUrl(previewUrl)
                    } else {
                        webView.loadDataWithBaseURL("http://127.0.0.1/", html, "text/html", "utf-8", null)
                    }
                }
            }
        )
    }
}
