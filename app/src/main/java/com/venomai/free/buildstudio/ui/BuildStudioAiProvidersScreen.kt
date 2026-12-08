package com.venomai.free.buildstudio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.CustomAuthType
import com.venomai.free.buildstudio.providers.ProviderHealthStatus
import com.venomai.free.buildstudio.providers.ProviderSlotConfig
import com.venomai.free.buildstudio.providers.TargetAiPipelineSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildStudioAiProvidersScreen(
    uiState: VenomUiState,
    loadSecrets: (BuildTargetType, BuildProviderType) -> Pair<String, String>,
    onBack: () -> Unit,
    onSelectTarget: (BuildTargetType) -> Unit,
    onSelectProvider: (BuildProviderType) -> Unit,
    onSaveConfig: (ProviderSlotConfig, String, String, Boolean) -> Boolean,
    onFetchModels: (ProviderSlotConfig, String, String) -> Unit,
    onTestConnection: (ProviderSlotConfig, String, String) -> Unit,
    onApplyModel: (BuildTargetType, BuildProviderType, String, String) -> Unit,
    onSetPrimary: (BuildTargetType, BuildProviderType) -> Unit,
    onUpdateTargetSettings: (BuildTargetType, String, (TargetAiPipelineSettings) -> TargetAiPipelineSettings) -> Unit,
    onMovePriority: (BuildTargetType, BuildProviderType, Boolean) -> Unit,
    onRunInferenceTest: (BuildTargetType, String) -> Unit,
    onResolveFallbackPrompt: (Boolean) -> Unit
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val activeTarget = uiState.buildStudioSelectedTarget
        val activeProvider = uiState.buildStudioEditingProvider
        val targetSettings = uiState.buildStudioAiConfig.settingsFor(activeTarget)
        val savedSlot = uiState.buildStudioAiConfig.slotFor(activeTarget, activeProvider)
        val secretPreview = uiState.buildStudioSecretPreviews[activeTarget to activeProvider]

        val (initialKey, initialHeaders) = remember(activeTarget, activeProvider) {
            loadSecrets(activeTarget, activeProvider)
        }

        var enabledDraft by remember(activeTarget, activeProvider, savedSlot.enabled) {
            mutableStateOf(savedSlot.enabled)
        }
        var apiKeyDraft by remember(activeTarget, activeProvider) { mutableStateOf(initialKey) }
        var showApiKey by remember(activeTarget, activeProvider) { mutableStateOf(false) }
        var baseUrlDraft by remember(activeTarget, activeProvider, savedSlot.baseUrl) {
            mutableStateOf(savedSlot.baseUrl)
        }
        var customEndpointDraft by remember(activeTarget, activeProvider, savedSlot.customInferenceEndpoint) {
            mutableStateOf(savedSlot.customInferenceEndpoint)
        }
        var modelIdDraft by remember(activeTarget, activeProvider, savedSlot.modelId) {
            mutableStateOf(savedSlot.modelId)
        }
        var customModelNameDraft by remember(activeTarget, activeProvider, savedSlot.customModelName) {
            mutableStateOf(savedSlot.customModelName)
        }
        var customAuthTypeDraft by remember(activeTarget, activeProvider, savedSlot.customAuthType) {
            mutableStateOf(savedSlot.customAuthType)
        }
        var customAuthHeaderDraft by remember(activeTarget, activeProvider, savedSlot.customAuthHeaderName) {
            mutableStateOf(savedSlot.customAuthHeaderName)
        }
        var customHeadersDraft by remember(activeTarget, activeProvider) {
            mutableStateOf(initialHeaders)
        }
        var inferencePromptDraft by remember(activeTarget) {
            mutableStateOf("Reply strictly with READY and the active model ID.")
        }

        fun buildCurrentDraftSlot(): ProviderSlotConfig {
            return savedSlot.copy(
                target = activeTarget,
                provider = activeProvider,
                enabled = enabledDraft,
                baseUrl = baseUrlDraft,
                modelId = modelIdDraft,
                customModelName = customModelNameDraft,
                customAuthType = customAuthTypeDraft,
                customAuthHeaderName = customAuthHeaderDraft,
                customInferenceEndpoint = customEndpointDraft
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)))
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                val isWide = maxWidth >= 600.dp
                val hPad = if (isWide) 28.dp else 18.dp

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = hPad, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header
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
                                text = "AI Providers & Fallback",
                                style = MaterialTheme.typography.headlineSmall,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Isolated coding keys for Website & Android pipelines",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                        }
                    }

                    // Strict Isolation Notice
                    Surface(
                        color = palette.primary.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shield),
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Strict key isolation: Gemini Live voice API key is never reused here. Configure dedicated keys independently for Website and Android.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary
                            )
                        }
                    }

                    // Target Selector (Website vs Android — completely separate configs)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val targets = BuildTargetType.entries
                        targets.forEachIndexed { idx, t ->
                            SegmentedButton(
                                selected = activeTarget == t,
                                onClick = { onSelectTarget(t) },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = targets.size),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = palette.primary.copy(alpha = 0.22f),
                                    activeContentColor = palette.primary,
                                    inactiveContainerColor = palette.surface,
                                    inactiveContentColor = palette.textSecondary,
                                    activeBorderColor = palette.primary,
                                    inactiveBorderColor = palette.border
                                )
                            ) {
                                Text(
                                    text = t.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Provider Tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BuildProviderType.entries.forEach { prov ->
                            val slot = uiState.buildStudioAiConfig.slotFor(activeTarget, prov)
                            val isPrimary = targetSettings.primaryProvider == prov
                            val badgeSuffix = when {
                                isPrimary -> " • Primary"
                                slot.status == ProviderHealthStatus.VERIFIED -> " • OK"
                                else -> ""
                            }
                            FilterChip(
                                selected = activeProvider == prov,
                                onClick = { onSelectProvider(prov) },
                                label = {
                                    Text(
                                        text = "${prov.displayName}$badgeSuffix",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = palette.primary,
                                    containerColor = palette.surface,
                                    labelColor = palette.textSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = activeProvider == prov,
                                    borderColor = palette.border,
                                    selectedBorderColor = palette.primary
                                )
                            )
                        }
                    }

                    AnimatedVisibility(visible = uiState.isBuildStudioProviderBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = palette.primary
                        )
                    }

                    // Provider Configuration Card
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = palette.surface,
                            contentColor = palette.textPrimary
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${activeProvider.displayName} (${activeTarget.shortLabel})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val statusColor = statusColorFor(savedSlot.status, palette)
                                    Text(
                                        text = "${savedSlot.status.label}: ${savedSlot.statusMessage}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = statusColor
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (enabledDraft) "Enabled" else "Off",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = palette.textSecondary
                                    )
                                    Switch(
                                        checked = enabledDraft,
                                        onCheckedChange = { enabledDraft = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = palette.primary
                                        )
                                    )
                                }
                            }

                            val keyLabel = when {
                                secretPreview?.hasApiKey == true && apiKeyDraft.trim().isNotEmpty() ->
                                    "Coding API Key (Saved ${secretPreview.maskedPreview})"
                                else -> "Dedicated Coding API Key"
                            }

                            val fieldColors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                focusedBorderColor = palette.primary,
                                unfocusedBorderColor = palette.border,
                                focusedLabelColor = palette.primary,
                                unfocusedLabelColor = palette.textSecondary
                            )

                            OutlinedTextField(
                                value = apiKeyDraft,
                                onValueChange = { apiKeyDraft = it },
                                label = { Text(keyLabel) },
                                singleLine = true,
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showApiKey = !showApiKey }) {
                                        Icon(
                                            painter = painterResource(if (showApiKey) R.drawable.ic_eye_off else R.drawable.ic_eye),
                                            contentDescription = "Toggle key visibility",
                                            tint = palette.textSecondary
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = fieldColors
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = baseUrlDraft,
                                    onValueChange = { baseUrlDraft = it },
                                    label = { Text("Base URL") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = fieldColors
                                )
                                if (activeProvider.defaultBaseUrl.isNotEmpty()) {
                                    TextButton(onClick = { baseUrlDraft = activeProvider.defaultBaseUrl }) {
                                        Text("Default", color = palette.primary)
                                    }
                                }
                            }

                            if (activeProvider == BuildProviderType.CUSTOM) {
                                OutlinedTextField(
                                    value = customEndpointDraft,
                                    onValueChange = { customEndpointDraft = it },
                                    label = { Text("Custom Inference Endpoint (optional path or full URL)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = fieldColors
                                )

                                Text(
                                    text = "Custom Authentication Mode",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.textSecondary
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CustomAuthType.entries.forEach { auth ->
                                        FilterChip(
                                            selected = customAuthTypeDraft == auth,
                                            onClick = { customAuthTypeDraft = auth },
                                            label = { Text(auth.label) }
                                        )
                                    }
                                }

                                if (customAuthTypeDraft == CustomAuthType.CUSTOM_HEADER) {
                                    OutlinedTextField(
                                        value = customAuthHeaderDraft,
                                        onValueChange = { customAuthHeaderDraft = it },
                                        label = { Text("Auth Header Name (e.g. X-API-Key)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = fieldColors
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = customHeadersDraft,
                                onValueChange = { customHeadersDraft = it },
                                label = { Text("Custom Headers (optional, 'Name: Value' per line)") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                                colors = fieldColors
                            )

                            OutlinedTextField(
                                value = modelIdDraft,
                                onValueChange = { modelIdDraft = it },
                                label = { Text("Model ID (manual or fetched)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = fieldColors
                            )

                            OutlinedTextField(
                                value = customModelNameDraft,
                                onValueChange = { customModelNameDraft = it },
                                label = { Text("Optional Custom Model Display Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = fieldColors
                            )

                            // Fetch Models & Apply Model Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onFetchModels(buildCurrentDraftSlot(), apiKeyDraft, customHeadersDraft)
                                    },
                                    enabled = !uiState.isBuildStudioProviderBusy,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Fetch Models", color = palette.primary)
                                }
                                FilledTonalButton(
                                    onClick = {
                                        onApplyModel(activeTarget, activeProvider, modelIdDraft, customModelNameDraft)
                                    },
                                    enabled = modelIdDraft.trim().isNotEmpty(),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Apply Model")
                                }
                            }

                            if (savedSlot.fetchedModels.isNotEmpty()) {
                                Text(
                                    text = "Fetched Models (${savedSlot.fetchedModels.size}) — tap to select:",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.textSecondary
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    savedSlot.fetchedModels.take(30).forEach { fetchedId ->
                                        FilterChip(
                                            selected = modelIdDraft.trim() == fetchedId,
                                            onClick = { modelIdDraft = fetchedId },
                                            label = { Text(fetchedId, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        )
                                    }
                                }
                            }

                            // Save / Test / Set Primary Actions
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        onSaveConfig(buildCurrentDraftSlot(), apiKeyDraft, customHeadersDraft, false)
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primary,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Text("Save Config")
                                }
                                OutlinedButton(
                                    onClick = {
                                        onTestConnection(buildCurrentDraftSlot(), apiKeyDraft, customHeadersDraft)
                                    },
                                    enabled = !uiState.isBuildStudioProviderBusy,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Test Connection", color = palette.secondary)
                                }
                            }

                            if (targetSettings.primaryProvider != activeProvider) {
                                OutlinedButton(
                                    onClick = {
                                        onSaveConfig(buildCurrentDraftSlot(), apiKeyDraft, customHeadersDraft, true)
                                        onSetPrimary(activeTarget, activeProvider)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, palette.success)
                                ) {
                                    Text(
                                        "Set ${activeProvider.displayName} as Primary for ${activeTarget.shortLabel}",
                                        color = palette.success
                                    )
                                }
                            }
                        }
                    }

                    // Fallback, Retry & Priority Card
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = palette.surface,
                            contentColor = palette.textPrimary
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "${activeTarget.shortLabel} Fallback & Priority",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )

                            SettingSwitchRow(
                                title = "Automatic Fallback",
                                subtitle = "Try next priority provider if active provider fails",
                                checked = targetSettings.automaticFallbackEnabled,
                                onCheckedChange = { checked ->
                                    onUpdateTargetSettings(activeTarget, "Automatic fallback ${if (checked) "ON" else "OFF"}.") {
                                        it.copy(automaticFallbackEnabled = checked)
                                    }
                                }
                            )

                            HorizontalDivider(color = palette.border)

                            SettingSwitchRow(
                                title = "Retry on Temporary Failure",
                                subtitle = "Retry same provider first on HTTP 429/5xx or timeout",
                                checked = targetSettings.retryBeforeFallback,
                                onCheckedChange = { checked ->
                                    onUpdateTargetSettings(activeTarget, "Same-provider retry ${if (checked) "ON" else "OFF"}.") {
                                        it.copy(retryBeforeFallback = checked)
                                    }
                                }
                            )

                            HorizontalDivider(color = palette.border)

                            SettingSwitchRow(
                                title = "Confirm Before Fallback Switch",
                                subtitle = "Ask user confirmation before switching providers",
                                checked = targetSettings.confirmBeforeFallbackSwitch,
                                onCheckedChange = { checked ->
                                    onUpdateTargetSettings(activeTarget, "Fallback confirmation ${if (checked) "ON" else "OFF"}.") {
                                        it.copy(confirmBeforeFallbackSwitch = checked)
                                    }
                                }
                            )

                            HorizontalDivider(color = palette.border)

                            Text(
                                text = "Fallback Priority Order (${activeTarget.shortLabel})",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.textSecondary
                            )

                            targetSettings.priorityOrder.forEachIndexed { index, prov ->
                                val slot = uiState.buildStudioAiConfig.slotFor(activeTarget, prov)
                                Surface(
                                    color = palette.surfaceSubtle,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, palette.border)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            val primaryTag = if (targetSettings.primaryProvider == prov) " (Primary)" else ""
                                            Text(
                                                text = "${index + 1}. ${prov.displayName}$primaryTag",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "${if (slot.enabled) "Enabled" else "Disabled"} • ${slot.effectiveModelLabel()}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = palette.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            OutlinedButton(
                                                onClick = { onMovePriority(activeTarget, prov, true) },
                                                enabled = index > 0,
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("Up")
                                            }
                                            OutlinedButton(
                                                onClick = { onMovePriority(activeTarget, prov, false) },
                                                enabled = index < targetSettings.priorityOrder.lastIndex,
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("Down")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live Inference Test Card
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = palette.surface,
                            contentColor = palette.textPrimary
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Live Inference Test (${activeTarget.shortLabel} Pipeline)",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Executes real completion using ${targetSettings.primaryProvider.displayName} first, then retry/fallback rules.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                            OutlinedTextField(
                                value = inferencePromptDraft,
                                onValueChange = { inferencePromptDraft = it },
                                label = { Text("Inference Test Prompt") },
                                minLines = 2,
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onRunInferenceTest(activeTarget, inferencePromptDraft) },
                                enabled = !uiState.isBuildStudioProviderBusy,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.secondary,
                                    contentColor = Color.White
                                )
                            ) {
                                Text("Run Real Inference Test")
                            }

                            if (uiState.buildStudioInferenceStatus.isNotBlank()) {
                                Text(
                                    text = uiState.buildStudioInferenceStatus,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.primary
                                )
                            }
                            if (uiState.buildStudioInferenceOutput.isNotBlank()) {
                                Surface(
                                    color = palette.surfaceSubtle,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, palette.border)
                                ) {
                                    Text(
                                        text = uiState.buildStudioInferenceOutput,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textPrimary,
                                        modifier = Modifier.padding(12.dp)
                                    )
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
                            "${pendingPrompt.fromProvider.displayName} failed on ${pendingPrompt.target.shortLabel} (${pendingPrompt.failureReason}).\n\nSwitch to fallback provider ${pendingPrompt.toProvider.displayName}?"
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
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.primary
            )
        )
    }
}

private fun statusColorFor(
    status: ProviderHealthStatus,
    palette: com.venomai.free.ui.theme.BuildStudioPalette
): Color {
    return when (status) {
        ProviderHealthStatus.VERIFIED -> palette.success
        ProviderHealthStatus.READY -> palette.secondary
        ProviderHealthStatus.TESTING -> palette.primary
        ProviderHealthStatus.DEGRADED -> palette.warning
        ProviderHealthStatus.ERROR -> palette.danger
        ProviderHealthStatus.UNCONFIGURED -> palette.textSecondary
    }
}
