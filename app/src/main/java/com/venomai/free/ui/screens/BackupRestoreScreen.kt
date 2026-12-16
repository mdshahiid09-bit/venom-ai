package com.venomai.free.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import com.venomai.free.ui.components.VenomSectionHeroBanner
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.venomai.free.R
import com.venomai.free.data.backup.BackupPreviewSummary
import com.venomai.free.data.backup.BackupRestoreResult
import com.venomai.free.data.backup.BackupRestoreUiPhase
import com.venomai.free.data.backup.RestoreStage
import com.venomai.free.data.backup.VenomBackupRestoreEngine
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassIconButton
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun BackupRestoreScreen(
    memoriesCount: Int,
    conversationsCount: Int,
    favoriteContactsCount: Int,
    phase: BackupRestoreUiPhase,
    onBuildBackupJson: () -> String,
    onExportStatusMessage: (String) -> Unit,
    onInspectBackupJson: (fileName: String, fileSizeBytes: Long, rawJson: String) -> Unit,
    onReportInvalidFile: (title: String, message: String) -> Unit,
    onToggleCategory: (memories: Boolean, conversations: Boolean, contacts: Boolean) -> Unit,
    onStartRestoreNow: () -> Unit,
    onResetPhase: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isExportBusy by remember { mutableStateOf(false) }

    // 1. Save backup file (.json) via Storage Access Framework
    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isExportBusy = true
        scope.launch {
            try {
                val jsonText = withContext(Dispatchers.IO) { onBuildBackupJson() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(jsonText.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Could not open destination file for writing.")
                }
                val savedName = resolveDisplayFileName(context, uri) ?: "backup.json"
                onExportStatusMessage("Backup saved safely: $savedName")
            } catch (err: Exception) {
                onReportInvalidFile(
                    "Export Failed",
                    err.localizedMessage ?: "Unable to save backup .json file to storage."
                )
            } finally {
                isExportBusy = false
            }
        }
    }

    // 2. Choose backup file (.json ONLY) from file manager
    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val displayName = withContext(Dispatchers.IO) {
                    resolveDisplayFileName(context, uri) ?: uri.lastPathSegment ?: "unknown"
                }
                val mimeType = context.contentResolver.getType(uri)
                if (!VenomBackupRestoreEngine.isAllowedJsonFile(displayName, mimeType)) {
                    onReportInvalidFile(
                        "Only .json Files Supported",
                        "Selected file '$displayName' is not a .json file. Please choose a Venom AI .json backup."
                    )
                    return@launch
                }
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes()
                    } ?: error("Unable to read the selected file.")
                }
                if (bytes.isEmpty()) {
                    onReportInvalidFile(
                        "Empty Backup File",
                        "The selected file '$displayName' is 0 bytes and cannot be restored."
                    )
                    return@launch
                }
                val rawJson = bytes.toString(Charsets.UTF_8)
                onInspectBackupJson(displayName, bytes.size.toLong(), rawJson)
            } catch (err: Exception) {
                onReportInvalidFile(
                    "File Read Error",
                    err.localizedMessage ?: "Could not read selected .json file."
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top App Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassIconButton(
                    onClick = onBack,
                    iconRes = R.drawable.ic_arrow_back,
                    contentDescription = "Back"
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Backup & Restore",
                        style = MaterialTheme.typography.headlineSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Safe .json export & merge-only restore",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.16f))
                        .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "FREE",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // What is backed up + Privacy Shield Card
            VenomSectionHeroBanner(
                imageRes = R.drawable.bg_backup_hero_banner,
                badgeText = "🔒 SAFE .JSON VAULT",
                title = "Backup & Restore",
                subtitle = "Zero-key safe .json export & duplicate-free merge restore.",
                accentColor = Color(0xFF10B981)
            )

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Kya Backup Hota Hai (100% Real Data)",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BackupCountChip(
                        label = "Memories",
                        count = memoriesCount,
                        accent = VenomColors.CyanAccent,
                        modifier = Modifier.weight(1f)
                    )
                    BackupCountChip(
                        label = "Conversations",
                        count = conversationsCount,
                        accent = VenomColors.VioletAccent,
                        modifier = Modifier.weight(1f)
                    )
                    BackupCountChip(
                        label = "Contacts",
                        count = favoriteContactsCount,
                        accent = VenomColors.EmeraldAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.10f))
                        .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Privacy Guaranteed: API keys, License, aur Voice Print backup file mein kabhi include nahi hote. Ye .json file Google Drive ya WhatsApp par bhejna 100% safe hai.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextPrimary
                    )
                }
            }

            // Section 1: Export Backup (.json)
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.VioletAccent.copy(alpha = 0.55f)
            ) {
                Text(
                    text = "1. Export Backup (.json)",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Apne data ki ek safe .json copy phone mein save karein ya dusre phone par WhatsApp / Drive se bhejein.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            val defaultName = VenomBackupRestoreEngine.defaultBackupFileName()
                            saveDocumentLauncher.launch(defaultName)
                        },
                        enabled = !isExportBusy,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.CyanAccent,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_download),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isExportBusy) "Saving..." else "Save Backup",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            isExportBusy = true
                            scope.launch {
                                try {
                                    val shareFile = withContext(Dispatchers.IO) {
                                        val dir = File(context.cacheDir, "backups").apply { mkdirs() }
                                        // Clean old temp backups before writing fresh file
                                        dir.listFiles()?.forEach { old -> runCatching { old.delete() } }
                                        val file = File(dir, VenomBackupRestoreEngine.defaultBackupFileName())
                                        val jsonText = onBuildBackupJson()
                                        file.writeText(jsonText, Charsets.UTF_8)
                                        file
                                    }
                                    val contentUri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        shareFile
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_STREAM, contentUri)
                                        putExtra(Intent.EXTRA_SUBJECT, "Venom AI Backup (${shareFile.name})")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share Venom AI Backup (.json)")
                                    )
                                    onExportStatusMessage("Ready to share: ${shareFile.name}")
                                } catch (err: Exception) {
                                    onReportInvalidFile(
                                        "Share Failed",
                                        err.localizedMessage ?: "Unable to prepare .json backup for sharing."
                                    )
                                } finally {
                                    isExportBusy = false
                                }
                            }
                        },
                        enabled = !isExportBusy,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_share),
                            contentDescription = null,
                            tint = VenomColors.CyanAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Share Backup",
                            fontSize = 13.sp,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Section 2: Restore Backup (.json Only)
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.55f)
            ) {
                Text(
                    text = "2. Restore Backup (.json Only)",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Dusre device se Venom AI ki .json backup file yahan import karein.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.AmberAccent.copy(alpha = 0.10f))
                        .border(1.dp, VenomColors.AmberAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Note: Restore is phone mein sirf naya data jodta hai — yahan jo pehle se hai wo delete nahi hota, aur same .json file do baar import karne se koi duplicate nahi banta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        // Allow file managers to pick .json reliably; strict .json validation runs immediately on selection
                        openDocumentLauncher.launch(arrayOf("application/json", "text/json", "*/*"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.EmeraldAccent,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_attach_file),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Choose Backup (.json)",
                        fontWeight = FontWeight.Bold
                    )
                }

                // Dynamic Phase Cards inside Restore section
                when (phase) {
                    is BackupRestoreUiPhase.Inspecting -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Validating ${phase.fileName} & checking SHA-256...",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.CyanAccent
                        )
                    }

                    is BackupRestoreUiPhase.PreviewReady -> {
                        Spacer(modifier = Modifier.height(14.dp))
                        BackupPreviewCard(
                            preview = phase.preview,
                            includeMemories = phase.includeMemories,
                            includeConversations = phase.includeConversations,
                            includeContacts = phase.includeContacts,
                            anySelected = phase.anySelected,
                            onToggleCategory = onToggleCategory,
                            onRestoreNow = onStartRestoreNow,
                            onCancel = onResetPhase
                        )
                    }

                    is BackupRestoreUiPhase.Error -> {
                        Spacer(modifier = Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
                                .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                .padding(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_error),
                                        contentDescription = null,
                                        tint = VenomColors.CrimsonAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = phase.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = VenomColors.CrimsonAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = phase.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextPrimary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                OutlinedButton(
                                    onClick = onResetPhase,
                                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Dismiss", color = VenomColors.TextPrimary)
                                }
                            }
                        }
                    }

                    else -> Unit
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        // Full-Screen Immersive Animated Real-Progress Restore & Success Overlay
        AnimatedVisibility(
            visible = phase is BackupRestoreUiPhase.Restoring || phase is BackupRestoreUiPhase.RestoreSuccess,
            enter = fadeIn(animationSpec = tween(260)),
            exit = fadeOut(animationSpec = tween(220))
        ) {
            when (phase) {
                is BackupRestoreUiPhase.Restoring -> {
                    FullScreenRestoreProgressOverlay(phase = phase)
                }

                is BackupRestoreUiPhase.RestoreSuccess -> {
                    FullScreenRestoreSuccessOverlay(
                        result = phase.result,
                        onDone = onResetPhase
                    )
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun BackupCountChip(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleLarge,
            color = accent,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BackupPreviewCard(
    preview: BackupPreviewSummary,
    includeMemories: Boolean,
    includeConversations: Boolean,
    includeContacts: Boolean,
    anySelected: Boolean,
    onToggleCategory: (memories: Boolean, conversations: Boolean, contacts: Boolean) -> Unit,
    onRestoreNow: () -> Unit,
    onCancel: () -> Unit
) {
    val formattedDate = remember(preview.exportedAtMs) {
        if (preview.exportedAtMs > 0L) {
            SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(preview.exportedAtMs))
        } else {
            "Unknown date"
        }
    }
    val sizeKb = remember(preview.fileSizeBytes) {
        String.format(Locale.US, "%.1f KB", preview.fileSizeBytes / 1024.0)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(VenomColors.GlassFillStrong)
            .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preview.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$formattedDate • $sizeKb • SHA-256: ${preview.sha256Short}",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(VenomColors.EmeraldAccent.copy(alpha = 0.18f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "VERIFIED JSON",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        SelectiveRestoreCheckboxRow(
            title = "Memories",
            subtitle = "${preview.totalMemories} in file • +${preview.newMemories} new, ${preview.duplicateMemories} already present",
            checked = includeMemories,
            onCheckedChange = { onToggleCategory(it, includeConversations, includeContacts) }
        )
        SelectiveRestoreCheckboxRow(
            title = "Conversations",
            subtitle = "${preview.totalConversations} in file • +${preview.newConversations} new, ${preview.duplicateConversations} already present",
            checked = includeConversations,
            onCheckedChange = { onToggleCategory(includeMemories, it, includeContacts) }
        )
        SelectiveRestoreCheckboxRow(
            title = "Favourite Contacts",
            subtitle = "${preview.totalContacts} in file • +${preview.newContacts} new, ${preview.duplicateContacts} already present",
            checked = includeContacts,
            onCheckedChange = { onToggleCategory(includeMemories, includeConversations, it) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onRestoreNow,
                enabled = anySelected,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.CyanAccent,
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_refresh),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Restore Now",
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = onCancel,
                border = BorderStroke(1.dp, VenomColors.GlassBorderSubtle),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Cancel", color = VenomColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun SelectiveRestoreCheckboxRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = VenomColors.CyanAccent,
                uncheckedColor = VenomColors.TextSecondary,
                checkmarkColor = Color.Black
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
        }
    }
}

@Composable
private fun FullScreenRestoreProgressOverlay(
    phase: BackupRestoreUiPhase.Restoring
) {
    val infinite = rememberInfiniteTransition(label = "restore_orbital")
    val orbitAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_angle"
    )
    val pulseScale by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val smoothProgress by animateFloatAsState(
        targetValue = phase.progressFraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "restore_progress"
    )
    val pct = (smoothProgress * 100f).roundToInt()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        Color(0xFF0A1424),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Restoring Venom AI Backup",
                style = MaterialTheme.typography.headlineSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = phase.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(28.dp))

            // Cool Glowing Orbital Progress Ring
            Box(
                modifier = Modifier.size(196.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 12.dp.toPx()
                    val pad = strokePx + 10.dp.toPx()
                    val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                    val topLeft = Offset(pad, pad)

                    // Outer pulsing halo
                    drawCircle(
                        color = VenomColors.CyanAccent.copy(alpha = 0.08f),
                        radius = (size.minDimension / 2f) * pulseScale
                    )
                    // Track ring
                    drawArc(
                        color = VenomColors.GlassBorderSubtle.copy(alpha = 0.45f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                    // Real progress arc
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                VenomColors.CyanAccent,
                                VenomColors.VioletAccent,
                                VenomColors.EmeraldAccent,
                                VenomColors.CyanAccent
                            )
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f * smoothProgress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                    // Rotating orbital highlight arc
                    drawArc(
                        color = Color.White.copy(alpha = 0.65f),
                        startAngle = orbitAngle,
                        sweepAngle = 36f,
                        useCenter = false,
                        topLeft = Offset(pad - 6.dp.toPx(), pad - 6.dp.toPx()),
                        size = Size(arcSize.width + 12.dp.toPx(), arcSize.height + 12.dp.toPx()),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$pct%",
                        fontSize = 38.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = "MERGE-ONLY",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = phase.statusLine,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.CyanAccent,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))

            // 5 Real Live Pipeline Stage Indicators
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(VenomColors.GlassFillStrong)
                    .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RestoreStage.entries.forEach { stage ->
                    val isDone = stage in phase.completedStages
                    val isActive = stage == phase.currentStage && !isDone
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isDone -> VenomColors.EmeraldAccent.copy(alpha = 0.22f)
                                        isActive -> VenomColors.CyanAccent.copy(alpha = 0.22f)
                                        else -> VenomColors.GlassBorderSubtle.copy(alpha = 0.35f)
                                    }
                                )
                                .border(
                                    1.dp,
                                    when {
                                        isDone -> VenomColors.EmeraldAccent
                                        isActive -> VenomColors.CyanAccent
                                        else -> VenomColors.GlassBorderSubtle
                                    },
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isDone) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = VenomColors.EmeraldAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                            } else {
                                Text(
                                    text = "${stage.stepIndex + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isActive) VenomColors.CyanAccent else VenomColors.TextMuted,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = stage.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                isDone -> VenomColors.EmeraldAccent
                                isActive -> VenomColors.TextPrimary
                                else -> VenomColors.TextMuted
                            },
                            fontWeight = if (isActive || isDone) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenRestoreSuccessOverlay(
    result: BackupRestoreResult,
    onDone: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "success_halo")
    val haloScale by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        Color(0xFF091E1C),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(136.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = VenomColors.EmeraldAccent.copy(alpha = 0.14f),
                        radius = (size.minDimension / 2f) * haloScale
                    )
                    drawCircle(
                        color = VenomColors.EmeraldAccent,
                        radius = size.minDimension / 2.6f,
                        style = Stroke(width = 4.dp.toPx())
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "Restore Successful",
                    tint = VenomColors.EmeraldAccent,
                    modifier = Modifier.size(54.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Restore Completed!",
                style = MaterialTheme.typography.headlineMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (result.totalAdded > 0) {
                    "${result.totalAdded} new items safely merged without deleting any existing data."
                } else {
                    "Everything in this backup was already present on this phone (0 duplicates created)."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(VenomColors.GlassFillStrong)
                    .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RestoreSummaryMetricRow("Memories", "+${result.addedMemories} added", "${result.skippedMemories} skipped")
                RestoreSummaryMetricRow("Conversations", "+${result.addedConversations} added", "${result.skippedConversations} skipped")
                RestoreSummaryMetricRow("Favourite Contacts", "+${result.addedContacts} added", "${result.skippedContacts} skipped")
            }

            Spacer(modifier = Modifier.height(26.dp))
            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.EmeraldAccent,
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = "Done",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun RestoreSummaryMetricRow(
    label: String,
    addedText: String,
    skippedText: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = addedText,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.EmeraldAccent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "• $skippedText",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }
    }
}

private fun resolveDisplayFileName(context: android.content.Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    } catch (_: Exception) {
        null
    }
}
