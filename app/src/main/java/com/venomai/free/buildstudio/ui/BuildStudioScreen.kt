package com.venomai.free.buildstudio.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.buildstudio.BuildStudioAccessResolver
import com.venomai.free.buildstudio.chat.StudioChatMessage
import com.venomai.free.buildstudio.chat.StudioChatRole
import com.venomai.free.buildstudio.chat.StudioGeneratedArtifact
import com.venomai.free.buildstudio.chat.StudioTaskItem
import com.venomai.free.buildstudio.chat.StudioTaskStatus
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme

@Composable
fun BuildStudioScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSelectThemeMode: (BuildStudioThemeMode) -> Unit,
    onSelectChatTarget: (BuildTargetType) -> Unit,
    onSendChatMessage: (String) -> Unit,
    onClearChat: () -> Unit,
    onExportDownloads: (String, String, ByteArray) -> Unit,
    onExportSafUri: (Uri, ByteArray) -> Unit,
    onCreateShareIntent: (String, String, ByteArray) -> Intent,
    onResolveFallbackPrompt: (Boolean) -> Unit,
    onOpenPlansLicense: () -> Unit,
    onOpenBuyPlan: () -> Unit,
    onOpenApiKey: () -> Unit,
    onOpenAiProviders: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenWebsiteBuilder: () -> Unit,
    onOpenAndroidBuilder: () -> Unit,
    onOpenDeploy: () -> Unit,
    onOpenBackup: () -> Unit
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val context = LocalContext.current
        val entitlements = uiState.currentEntitlements()
        val access = remember(uiState.customerLicenseState, entitlements) {
            BuildStudioAccessResolver.resolve(uiState.customerLicenseState, entitlements)
        }

        var draftPrompt by remember { mutableStateOf("") }
        var pendingSafArtifact by remember { mutableStateOf<StudioGeneratedArtifact?>(null) }

        val safLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("*/*")
        ) { uri ->
            val artifact = pendingSafArtifact
            if (uri != null && artifact != null) {
                onExportSafUri(uri, artifact.bytes)
            }
            pendingSafArtifact = null
        }

        val listState = rememberLazyListState()
        LaunchedEffect(uiState.studioChatMessages.size) {
            if (uiState.studioChatMessages.isNotEmpty()) {
                listState.animateScrollToItem(uiState.studioChatMessages.lastIndex)
            }
        }

        val activeTargetSettings = if (uiState.studioChatTarget == BuildTargetType.WEBSITE) {
            uiState.buildStudioAiConfig.websiteSettings
        } else {
            uiState.buildStudioAiConfig.androidSettings
        }
        val selectedProvider = activeTargetSettings.primaryProvider
        val activeSlot = uiState.buildStudioAiConfig.slotFor(uiState.studioChatTarget, selectedProvider)
        val secretPreview = uiState.buildStudioSecretPreviews[uiState.studioChatTarget to selectedProvider]
        val hasProviderKey = secretPreview?.hasApiKey == true ||
            (selectedProvider == BuildProviderType.CUSTOM && activeSlot.baseUrl.isNotBlank())

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(palette.bgTop, palette.bgBottom)
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                            text = "Venom Build Studio",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${access.planTitle} • Dedicated AI Workspace",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (access.hasAnyBuilderAccess) palette.secondary else palette.warning
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (access.hasAnyBuilderAccess) palette.secondary.copy(alpha = 0.14f) else palette.warning.copy(alpha = 0.14f),
                        border = BorderStroke(
                            1.dp,
                            if (access.hasAnyBuilderAccess) palette.secondary.copy(alpha = 0.4f) else palette.warning.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.clickable {
                            if (access.hasAnyBuilderAccess) onOpenPlansLicense() else onOpenBuyPlan()
                        }
                    ) {
                        Text(
                            text = if (access.hasAnyBuilderAccess) "PAID" else "FREE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (access.hasAnyBuilderAccess) palette.secondary else palette.warning,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Multi-Section Navigation Strip (Chat + Full Functional Sections)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioSectionChip(
                        label = "Chat",
                        selected = true,
                        locked = false,
                        onClick = {}
                    )
                    StudioSectionChip(
                        label = "AI Config",
                        selected = false,
                        locked = false,
                        onClick = onOpenAiProviders
                    )
                    StudioSectionChip(
                        label = "Projects (${uiState.buildStudioProjects.size})",
                        selected = false,
                        locked = false,
                        onClick = onOpenProjects
                    )
                    StudioSectionChip(
                        label = "Website",
                        selected = false,
                        locked = !access.websiteBuilderUnlocked,
                        onClick = onOpenWebsiteBuilder
                    )
                    StudioSectionChip(
                        label = "Android ZIP",
                        selected = false,
                        locked = !access.androidZipBuilderUnlocked,
                        onClick = onOpenAndroidBuilder
                    )
                    StudioSectionChip(
                        label = "Deploy",
                        selected = false,
                        locked = false,
                        onClick = onOpenDeploy
                    )
                    StudioSectionChip(
                        label = "Backup & Restore",
                        selected = false,
                        locked = !entitlements.buildStudioBackupRestoreAllowed,
                        onClick = onOpenBackup
                    )
                }

                // Pipeline + Theme + Provider Status Bar
                ElevatedCard(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                                listOf(BuildTargetType.WEBSITE, BuildTargetType.ANDROID).forEachIndexed { idx, t ->
                                    SegmentedButton(
                                        selected = uiState.studioChatTarget == t,
                                        onClick = { onSelectChatTarget(t) },
                                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2),
                                        label = {
                                            Text(
                                                text = if (t == BuildTargetType.WEBSITE) "Web AI" else "Android AI",
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1
                                            )
                                        }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                BuildStudioThemeMode.entries.forEach { mode ->
                                    val selected = uiState.settings.buildStudioThemeMode == mode
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) palette.primary else palette.surfaceSubtle,
                                        modifier = Modifier.clickable { onSelectThemeMode(mode) }
                                    ) {
                                        Text(
                                            text = mode.label.take(1),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) Color.White else palette.textSecondary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val modelLabel = activeSlot.formattedModelLabel()
                                Text(
                                    text = "${selectedProvider.displayName} • $modelLabel",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (hasProviderKey) palette.textPrimary else palette.warning,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (hasProviderKey) {
                                        "Coding key active (Gemini Live voice key isolated)"
                                    } else {
                                        "Add provider key in AI Config to run real builds"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenAiProviders,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("AI Config")
                            }
                        }
                    }
                }

                // Chat Stream
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (uiState.studioChatMessages.isEmpty()) {
                        item {
                            StudioChatEmptyHero(
                                isPaid = access.hasAnyBuilderAccess,
                                onQuickPrompt = { prompt ->
                                    if (!uiState.isStudioChatBusy) {
                                        onSendChatMessage(prompt)
                                    }
                                },
                                onOpenBuyPlan = onOpenBuyPlan,
                                onOpenApiKey = onOpenApiKey
                            )
                        }
                    } else {
                        items(uiState.studioChatMessages, key = { it.id }) { msg ->
                            StudioChatBubble(
                                message = msg,
                                onDownloadArtifact = { art ->
                                    onExportDownloads(art.fileName, art.format.mimeType, art.bytes)
                                },
                                onSafArtifact = { art ->
                                    pendingSafArtifact = art
                                    safLauncher.launch(art.fileName)
                                },
                                onShareArtifact = { art ->
                                    val shareIntent = onCreateShareIntent(art.fileName, art.format.mimeType, art.bytes)
                                    context.startActivity(Intent.createChooser(shareIntent, "Share ${art.fileName}"))
                                }
                            )
                        }
                    }
                }

                // Quick File Task Bar + Composer
                Surface(
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "Build PDF Spec" to "Create a detailed project specification PDF (spec.pdf) and Markdown summary (README.md).",
                                "Generate ZIP" to "Create a complete multi-file starter package bundled as starter-bundle.zip.",
                                "Build MD + TXT" to "Write architecture.md and release-checklist.txt files.",
                                "Draft Web HTML" to "Build a modern responsive landing page as index.html."
                            ).forEach { (chipLabel, promptText) ->
                                FilterChip(
                                    selected = false,
                                    onClick = { draftPrompt = promptText },
                                    label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = draftPrompt,
                                onValueChange = { draftPrompt = it },
                                placeholder = {
                                    Text("Ask Studio AI to code, plan tasks, or build .pdf/.zip/.md/.txt files...")
                                },
                                modifier = Modifier.weight(1f),
                                maxLines = 4,
                                shape = RoundedCornerShape(16.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = {
                                        val clean = draftPrompt.trim()
                                        if (clean.isNotEmpty() && !uiState.isStudioChatBusy) {
                                            draftPrompt = ""
                                            onSendChatMessage(clean)
                                        }
                                    },
                                    enabled = draftPrompt.isNotBlank() && !uiState.isStudioChatBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primary,
                                        contentColor = Color.White
                                    )
                                ) {
                                    if (uiState.isStudioChatBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                    } else {
                                        Text("Run")
                                    }
                                }
                                if (uiState.studioChatMessages.isNotEmpty()) {
                                    TextButton(
                                        onClick = onClearChat,
                                        enabled = !uiState.isStudioChatBusy
                                    ) {
                                        Text("Clear", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val fallbackPrompt = uiState.pendingFallbackSwitchPrompt
        if (fallbackPrompt != null) {
            AlertDialog(
                onDismissRequest = { onResolveFallbackPrompt(false) },
                title = { Text("Switch AI Provider?") },
                text = {
                    Text(
                        "${fallbackPrompt.fromProvider.displayName} failed (${fallbackPrompt.failureReason}). Switch to ${fallbackPrompt.toProvider.displayName}?"
                    )
                },
                confirmButton = {
                    Button(onClick = { onResolveFallbackPrompt(true) }) {
                        Text("Switch & Retry")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { onResolveFallbackPrompt(false) }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun StudioSectionChip(
    label: String,
    selected: Boolean,
    locked: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = when {
            selected -> palette.primary
            else -> palette.surfaceElevated
        },
        border = BorderStroke(
            1.dp,
            if (selected) palette.primary else palette.border.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else palette.textPrimary
            )
            if (locked) {
                Text(
                    text = "PRO",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.warning,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun StudioChatEmptyHero(
    isPaid: Boolean,
    onQuickPrompt: (String) -> Unit,
    onOpenBuyPlan: () -> Unit,
    onOpenApiKey: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    ElevatedCard(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Build Studio Task & Code Agent",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
            Text(
                text = "Runs strictly on your configured coding AI provider (Part 2) with automatic fallback support. Tracks step-by-step tasks and generates downloadable .pdf, .zip, .md, .txt, .html, .json, and .kt artifacts.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "Generate a SaaS Architecture PDF + Markdown spec",
                    "Build a complete Android utility starter ZIP bundle",
                    "Create an interactive portfolio index.html + README.md"
                ).forEach { starter ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceSubtle,
                        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onQuickPrompt(starter) }
                    ) {
                        Text(
                            text = starter,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.primary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isPaid) {
                    Button(
                        onClick = onOpenBuyPlan,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                    ) {
                        Text("Upgrade Plan")
                    }
                }
                OutlinedButton(
                    onClick = onOpenApiKey,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Voice Live Key")
                }
            }
        }
    }
}

@Composable
private fun StudioChatBubble(
    message: StudioChatMessage,
    onDownloadArtifact: (StudioGeneratedArtifact) -> Unit,
    onSafArtifact: (StudioGeneratedArtifact) -> Unit,
    onShareArtifact: (StudioGeneratedArtifact) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val isUser = message.role == StudioChatRole.USER

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (isUser) palette.primary else palette.surfaceElevated,
            border = if (isUser) null else BorderStroke(1.dp, palette.border.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 0.98f)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isUser && message.providerUsed.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.secondary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${message.providerUsed} • ${message.modelUsed}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUser) Color.White else palette.textPrimary
                )

                if (message.tasks.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Task Execution (${message.tasks.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textSecondary
                        )
                        message.tasks.forEach { task ->
                            StudioTaskRow(task)
                        }
                    }
                }

                if (message.artifacts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Generated Files (${message.artifacts.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textSecondary
                        )
                        message.artifacts.forEach { art ->
                            StudioArtifactCard(
                                artifact = art,
                                onDownload = { onDownloadArtifact(art) },
                                onSaf = { onSafArtifact(art) },
                                onShare = { onShareArtifact(art) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioTaskRow(task: StudioTaskItem) {
    val palette = LocalBuildStudioPalette.current
    val badgeColor = when (task.status) {
        StudioTaskStatus.COMPLETED -> palette.secondary
        StudioTaskStatus.IN_PROGRESS -> palette.primary
        StudioTaskStatus.FAILED -> palette.danger
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surfaceSubtle,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                if (task.detail.isNotBlank()) {
                    Text(
                        text = task.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
            }
            Text(
                text = task.status.name,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun StudioArtifactCard(
    artifact: StudioGeneratedArtifact,
    onDownload: () -> Unit,
    onSaf: () -> Unit,
    onShare: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceSubtle,
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artifact.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "${artifact.format.label} • ${BuildStudioStorageUsage.formatBytes(artifact.bytes.size.toLong())}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = ".${artifact.format.ext.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (artifact.previewText.isNotBlank()) {
                Text(
                    text = artifact.previewText.take(260),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = palette.textSecondary,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onDownload,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) {
                    Text("Download")
                }
                OutlinedButton(onClick = onSaf, shape = RoundedCornerShape(10.dp)) {
                    Text("Save Folder")
                }
                OutlinedButton(onClick = onShare, shape = RoundedCornerShape(10.dp)) {
                    Text("Share")
                }
            }
        }
    }
}
