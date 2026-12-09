package com.venomai.free.buildstudio.ui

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.buildstudio.deploy.HostingProviderOption
import com.venomai.free.buildstudio.deploy.WebsiteDeploymentAssistant
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme

private enum class GuidePlatformMode(val label: String) {
    MOBILE("Mobile"),
    DESKTOP("Desktop"),
    TERMUX_FIREBASE("Termux Firebase")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildStudioDeployScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSelectProvider: (HostingProviderOption) -> Unit,
    onSaveAndVerifyUrl: (String, HostingProviderOption, String, String) -> Unit
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val webProjects = remember(uiState.buildStudioProjects) {
            uiState.buildStudioProjects.filter { it.type == BuildProjectType.WEBSITE }
        }
        var selectedProjectId by remember(webProjects, uiState.activeWebsiteProjectId) {
            mutableStateOf(
                uiState.activeWebsiteProjectId?.takeIf { id -> webProjects.any { it.id == id } }
                    ?: webProjects.firstOrNull()?.id
            )
        }
        val selectedProject = webProjects.firstOrNull { it.id == selectedProjectId }
        val projectFiles = remember(selectedProject?.id, uiState.activeWebsiteHtml) {
            val snapshot = selectedProject?.currentVersion()?.filesSnapshot.orEmpty()
            if (snapshot.isNotEmpty()) snapshot
            else if (uiState.activeWebsiteHtml.isNotBlank()) mapOf("index.html" to uiState.activeWebsiteHtml)
            else emptyMap()
        }

        val guide = remember(uiState.selectedDeployProvider, selectedProject?.id, projectFiles) {
            WebsiteDeploymentAssistant.generateGuide(
                provider = uiState.selectedDeployProvider,
                project = selectedProject,
                files = projectFiles
            )
        }

        var platformTab by remember { mutableStateOf(GuidePlatformMode.MOBILE) }
        var siteUrlDraft by remember(selectedProject?.id) {
            mutableStateOf(selectedProject?.hosting?.siteUrl.orEmpty())
        }
        var customDomainDraft by remember(selectedProject?.id) {
            mutableStateOf(selectedProject?.hosting?.customDomain.orEmpty())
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
                            text = "Website Deployment Assistant",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Project-aware guides, quotas & live URL verification",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }

                if (webProjects.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        webProjects.forEach { p ->
                            FilterChip(
                                selected = selectedProjectId == p.id,
                                onClick = { selectedProjectId = p.id },
                                label = { Text(p.name) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HostingProviderOption.entries.forEach { prov ->
                        FilterChip(
                            selected = uiState.selectedDeployProvider == prov,
                            onClick = { onSelectProvider(prov) },
                            label = { Text(prov.displayName) }
                        )
                    }
                }

                // Official Free Limits & Paid Requirements Card
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${guide.provider.displayName} — Quotas & Plan Rules",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Target Project: ${guide.projectName} (${guide.detectedEntryFile})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.primary
                        )
                        Text(
                            text = "Free Tier: ${guide.quotaInfo.freeTierLimits}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Paid Requirement: ${guide.quotaInfo.paidRequirements}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    GuidePlatformMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = platformTab == mode,
                            onClick = { platformTab = mode },
                            shape = SegmentedButtonDefaults.itemShape(idx, GuidePlatformMode.entries.size)
                        ) {
                            Text(mode.label, maxLines = 1)
                        }
                    }
                }

                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val steps = when (platformTab) {
                            GuidePlatformMode.MOBILE -> guide.mobileSteps
                            GuidePlatformMode.DESKTOP -> guide.desktopSteps
                            GuidePlatformMode.TERMUX_FIREBASE -> guide.termuxFirebaseSteps
                        }
                        Text(
                            text = "${platformTab.label} Instructions",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        steps.forEach { step ->
                            Surface(
                                color = palette.surfaceSubtle,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                Text(
                                    text = step,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = palette.textPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Common Deployment Errors & Fixes",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.warning,
                            fontWeight = FontWeight.Bold
                        )
                        guide.commonErrors.forEach { err ->
                            Text(
                                text = "• $err",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }

                // Save & Real Verify Live URL Card
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Save & Verify Live Hosting URL",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = siteUrlDraft,
                            onValueChange = { siteUrlDraft = it },
                            label = { Text("Deployed URL (https://...)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = customDomainDraft,
                            onValueChange = { customDomainDraft = it },
                            label = { Text("Custom Domain (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (uiState.isVerifyingLiveUrl) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Button(
                            onClick = {
                                val pid = selectedProject?.id ?: return@Button
                                onSaveAndVerifyUrl(pid, uiState.selectedDeployProvider, siteUrlDraft, customDomainDraft)
                            },
                            enabled = selectedProject != null && !uiState.isVerifyingLiveUrl,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                        ) {
                            Text(if (selectedProject == null) "Create/Save a Website Project First" else "Verify Live HTTP 200 & Save")
                        }

                        uiState.liveUrlVerificationResult?.let { res ->
                            Text(
                                text = res.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (res.isLive) palette.success else palette.danger
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}
