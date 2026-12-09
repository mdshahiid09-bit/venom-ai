package com.venomai.free.buildstudio.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.buildstudio.backup.BackupScheduleFrequency
import com.venomai.free.buildstudio.backup.BackupSection
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BuildStudioBackupScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onCreateBackup: (String, Set<BackupSection>) -> Unit,
    onSetSchedule: (BackupScheduleFrequency) -> Unit,
    onPreviewFromBytes: (ByteArray, String) -> Unit,
    onPreviewHistoryFile: (String, String) -> Unit,
    onExecuteRestore: (Set<BackupSection>) -> Unit,
    onDeleteBackup: (String) -> Unit,
    onGetBackupBytes: (String) -> ByteArray?,
    onExportDownloads: (String, ByteArray) -> Unit,
    onCreateShareIntent: (String, ByteArray) -> Intent,
    onOpenPlansLicense: () -> Unit,
    onOpenBuyPlan: () -> Unit
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val context = LocalContext.current
        val entitlements = uiState.currentEntitlements()
        val isUnlocked = entitlements.buildStudioBackupRestoreAllowed

        var selectedBackupSections by remember { mutableStateOf(BackupSection.entries.toSet()) }
        var backupPassword by remember { mutableStateOf("") }
        var restorePassword by remember { mutableStateOf("") }
        var restoreSectionsSelected by remember(uiState.restorePreview?.manifest) {
            mutableStateOf(
                uiState.restorePreview?.manifest?.sections?.toSet() ?: BackupSection.entries.toSet()
            )
        }

        val pickBackupFileLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            if (uri != null) {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes != null) {
                        onPreviewFromBytes(bytes, restorePassword)
                    }
                } catch (_: Exception) {}
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)))
        ) {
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
                            text = "Backup & Restore Center",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "AES-256-GCM Encrypted • Selective & Rollback Safe",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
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
                                text = "Encrypted Backup & Restore is unlocked on eligible paid plans (PRO / MAX). Free plan & Restricted Trial keep it locked.",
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
                    if (uiState.isBackupBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    if (uiState.backupStatusMessage.isNotBlank()) {
                        Text(
                            text = uiState.backupStatusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.primary
                        )
                    }

                    // Create Encrypted Backup Card
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Create Encrypted Backup",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "API keys and secret headers are never exported unencrypted.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                BackupSection.entries.forEach { sec ->
                                    val selected = sec in selectedBackupSections
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            selectedBackupSections = if (selected) {
                                                selectedBackupSections - sec
                                            } else {
                                                selectedBackupSections + sec
                                            }
                                        },
                                        label = { Text(sec.label) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = backupPassword,
                                onValueChange = { backupPassword = it },
                                label = { Text("Encryption Password (min 4 chars)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onCreateBackup(backupPassword, selectedBackupSections) },
                                enabled = !uiState.isBackupBusy && selectedBackupSections.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                            ) {
                                Text("Create Encrypted Backup ZIP")
                            }

                            Text(
                                text = "Scheduled Auto-Backup Preference",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.textSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BackupScheduleFrequency.entries.forEach { freq ->
                                    FilterChip(
                                        selected = uiState.backupScheduleFrequency == freq,
                                        onClick = { onSetSchedule(freq) },
                                        label = { Text(freq.label) }
                                    )
                                }
                            }
                        }
                    }

                    // Restore & Preview Card
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Restore & Preview",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedTextField(
                                value = restorePassword,
                                onValueChange = { restorePassword = it },
                                label = { Text("Decryption Password") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = { pickBackupFileLauncher.launch(arrayOf("application/zip", "*/*")) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Select Backup ZIP File to Preview")
                            }

                            val preview = uiState.restorePreview
                            if (preview != null) {
                                Surface(
                                    color = palette.surfaceSubtle,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (preview.isValid) palette.success else palette.danger
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (!preview.isValid) {
                                            Text(
                                                text = preview.errorMessage ?: "Invalid backup",
                                                color = palette.danger,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        } else {
                                            val man = preview.manifest!!
                                            Text(
                                                text = "Verified Backup (Schema v${man.schemaVersion} • App v${man.appVersionName})",
                                                color = palette.success,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Counts: ${man.itemCountsSummary.entries.joinToString(", ") { "${it.key}=${it.value}" }}",
                                                color = palette.textPrimary,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                man.sections.forEach { sec ->
                                                    val inc = sec in restoreSectionsSelected
                                                    FilterChip(
                                                        selected = inc,
                                                        onClick = {
                                                            restoreSectionsSelected = if (inc) {
                                                                restoreSectionsSelected - sec
                                                            } else {
                                                                restoreSectionsSelected + sec
                                                            }
                                                        },
                                                        label = { Text(sec.label) }
                                                    )
                                                }
                                            }
                                            Button(
                                                onClick = { onExecuteRestore(restoreSectionsSelected) },
                                                enabled = restoreSectionsSelected.isNotEmpty() && !uiState.isBackupBusy,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text("Restore Selected Sections (Rollback Protected)")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Backup History Card
                    if (uiState.backupHistory.isNotEmpty()) {
                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Backup History (${uiState.backupHistory.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                uiState.backupHistory.forEach { entry ->
                                    val dt = SimpleDateFormat("dd MMM, HH:mm", Locale.US).format(Date(entry.createdAtMs))
                                    Surface(
                                        color = palette.surfaceSubtle,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, palette.border)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = entry.fileName,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "$dt • ${BuildStudioStorageUsage.formatBytes(entry.sizeBytes)} • ${entry.sections.size} sections",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = palette.textSecondary
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedButton(onClick = {
                                                    onPreviewHistoryFile(entry.fileName, restorePassword)
                                                }) { Text("Preview / Restore") }
                                                OutlinedButton(onClick = {
                                                    onGetBackupBytes(entry.fileName)?.let { b ->
                                                        onExportDownloads(entry.fileName, b)
                                                    }
                                                }) { Text("Download") }
                                                OutlinedButton(onClick = {
                                                    onGetBackupBytes(entry.fileName)?.let { b ->
                                                        try {
                                                            context.startActivity(onCreateShareIntent(entry.fileName, b))
                                                        } catch (_: Exception) {}
                                                    }
                                                }) { Text("Share") }
                                                OutlinedButton(onClick = { onDeleteBackup(entry.id) }) {
                                                    Text("Delete", color = palette.danger)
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
    }
}
