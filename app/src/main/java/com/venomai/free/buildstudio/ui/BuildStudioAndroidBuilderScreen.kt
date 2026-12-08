package com.venomai.free.buildstudio.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.buildstudio.androidbuilder.AndroidBuildStage
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme

@Composable
fun BuildStudioAndroidBuilderScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onStartGeneration: (String, String) -> Unit,
    onCancelGeneration: () -> Unit,
    onRetryGeneration: (String) -> Unit,
    onExportDownloads: (String, ByteArray) -> Unit,
    onExportSafUri: (Uri, ByteArray) -> Unit,
    onCreateShareIntent: (String, ByteArray) -> Intent,
    onResolveFallbackPrompt: (Boolean) -> Unit,
    onOpenPlansLicense: () -> Unit,
    onOpenBuyPlan: () -> Unit
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val context = LocalContext.current
        val entitlements = uiState.currentEntitlements()
        val isUnlocked = entitlements.buildStudioAndroidZipBuilderAllowed

        val activeOutcome = uiState.androidLastOutcome
        var appNameDraft by remember(activeOutcome?.appName) {
            mutableStateOf(activeOutcome?.appName?.ifBlank { "My Compose App" } ?: "My Compose App")
        }
        var masterPromptDraft by remember { mutableStateOf("") }

        val safZipLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/zip")
        ) { uri ->
            val zipBytes = activeOutcome?.zipBytes
            if (uri != null && zipBytes != null && zipBytes.isNotEmpty()) {
                onExportSafUri(uri, zipBytes)
            }
        }

        val isBuilding = uiState.androidBuildStage in setOf(
            AndroidBuildStage.PREPARING,
            AndroidBuildStage.CALLING_AI,
            AndroidBuildStage.PACKAGING_ZIP,
            AndroidBuildStage.VERIFYING_ZIP,
            AndroidBuildStage.SAVING
        )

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
                            text = "Android App ZIP Builder",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Kotlin + Jetpack Compose + Material 3 + Gradle Kotlin DSL",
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
                                text = "Android Studio ZIP generation is locked on the Free plan. Activate a PRO or MAX license key to unlock.",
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
                    Surface(
                        color = palette.primary.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "Outputs a complete Android Studio ZIP with verified official Gradle 8.9 wrapper binary (no direct on-phone APK compile claims; Gradle build/tests must run in a supported environment).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(14.dp)
                        )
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
                                    text = "Building ZIP: ${uiState.androidBuildStage.label}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                OutlinedButton(onClick = onCancelGeneration) {
                                    Text("Cancel Generation")
                                }
                            }
                        }
                    }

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
                                value = appNameDraft,
                                onValueChange = { appNameDraft = it },
                                label = { Text("App / Project Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = masterPromptDraft,
                                onValueChange = { masterPromptDraft = it },
                                label = { Text("Android App Master Prompt") },
                                minLines = 4,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { onStartGeneration(appNameDraft, masterPromptDraft) },
                                    enabled = !isBuilding,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                                ) {
                                    Text("Generate Android ZIP")
                                }
                                if (uiState.androidBuildStage == AndroidBuildStage.FAILED ||
                                    uiState.androidBuildStage == AndroidBuildStage.CANCELLED
                                ) {
                                    OutlinedButton(onClick = { onRetryGeneration(appNameDraft) }) {
                                        Text("Retry")
                                    }
                                }
                            }
                            uiState.androidBuildError?.let { err ->
                                Text(err, style = MaterialTheme.typography.bodyMedium, color = palette.danger)
                            }
                        }
                    }

                    if (activeOutcome != null && activeOutcome.success && activeOutcome.zipBytes.isNotEmpty()) {
                        val integrity = activeOutcome.integrity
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
                                        text = activeOutcome.appName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        color = palette.warning.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = activeOutcome.verificationStatus.label.uppercase(),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = palette.warning,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = "Package: ${activeOutcome.packageName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary
                                )
                                if (integrity != null) {
                                    Text(
                                        text = "Archive: ${activeOutcome.zipFileName} • ${BuildStudioStorageUsage.formatBytes(integrity.sizeBytes)} • ${integrity.entryCount} entries",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = "Official gradle-wrapper.jar: ${if (integrity.hasWrapperJar) "Included" else "Missing"} • SHA-256: ${integrity.sha256.take(16)}...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.success
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { onExportDownloads(activeOutcome.zipFileName, activeOutcome.zipBytes) },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.success, contentColor = Color.White)
                                    ) {
                                        Text("Download ZIP")
                                    }
                                    OutlinedButton(onClick = { safZipLauncher.launch(activeOutcome.zipFileName) }) {
                                        Text("Save to Folder (SAF)")
                                    }
                                    OutlinedButton(onClick = {
                                        try {
                                            context.startActivity(onCreateShareIntent(activeOutcome.zipFileName, activeOutcome.zipBytes))
                                        } catch (_: Exception) {}
                                    }) {
                                        Text("Share ZIP")
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }

            val pendingPrompt = uiState.pendingFallbackSwitchPrompt
            if (pendingPrompt != null) {
                AlertDialog(
                    onDismissRequest = { onResolveFallbackPrompt(false) },
                    title = { Text("Confirm Fallback Provider Switch") },
                    text = {
                        Text("${pendingPrompt.fromProvider.displayName} failed (${pendingPrompt.failureReason}). Switch to ${pendingPrompt.toProvider.displayName}?")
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
