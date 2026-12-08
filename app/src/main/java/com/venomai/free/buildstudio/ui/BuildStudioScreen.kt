package com.venomai.free.buildstudio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.buildstudio.BuildStudioAccessResolver
import com.venomai.free.buildstudio.BuildStudioAccessSummary
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme

@Composable
fun BuildStudioScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSelectThemeMode: (BuildStudioThemeMode) -> Unit,
    onOpenPlansLicense: () -> Unit,
    onOpenBuyPlan: () -> Unit,
    onOpenApiKey: () -> Unit,
    onOpenAiProviders: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenWebsiteBuilder: () -> Unit,
    onOpenAndroidBuilder: () -> Unit
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val entitlements = uiState.currentEntitlements()
        val access = remember(uiState.licenseState, entitlements) {
            BuildStudioAccessResolver.resolve(uiState.licenseState, entitlements)
        }
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.bgTop, palette.bgBottom)
                    )
                )
        ) {
            AnimatedVisibility(
                visible = entered,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    val isWide = maxWidth >= 600.dp
                    val horizontalPad = if (isWide) 28.dp else 18.dp

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = horizontalPad, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        BuildStudioHeader(
                            access = access,
                            onBack = onBack
                        )

                        if (isWide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    ThemeAppearanceCard(
                                        selectedMode = uiState.settings.buildStudioThemeMode,
                                        onSelectMode = onSelectThemeMode
                                    )
                                    StudioNavigationCard(
                                        iconRes = R.drawable.ic_spark,
                                        title = "Website Builder",
                                        subtitle = if (access.websiteBuilderUnlocked) "Single-file HTML/CSS/JS + AI Patch Editor" else "Locked on Free plan (PRO / MAX)",
                                        badge = if (access.websiteBuilderUnlocked) "PAID" else "LOCKED",
                                        badgeAccent = if (access.websiteBuilderUnlocked) palette.success else palette.warning,
                                        onClick = onOpenWebsiteBuilder
                                    )
                                    StudioNavigationCard(
                                        iconRes = R.drawable.ic_layers,
                                        title = "Android App Builder (ZIP)",
                                        subtitle = if (access.androidZipBuilderUnlocked) "Kotlin + Compose + Official Gradle Wrapper ZIP" else "Locked on Free plan (PRO / MAX)",
                                        badge = if (access.androidZipBuilderUnlocked) "PAID" else "LOCKED",
                                        badgeAccent = if (access.androidZipBuilderUnlocked) palette.success else palette.warning,
                                        onClick = onOpenAndroidBuilder
                                    )
                                    StudioNavigationCard(
                                        iconRes = R.drawable.ic_update,
                                        title = "My Projects & Storage",
                                        subtitle = "${uiState.buildStudioProjects.size} local project(s) • SAF & All Files Access",
                                        badge = "${uiState.buildStudioProjects.size}",
                                        badgeAccent = palette.primary,
                                        onClick = onOpenProjects
                                    )
                                    AiProvidersHubCard(
                                        uiState = uiState,
                                        onOpenAiProviders = onOpenAiProviders
                                    )
                                    EnvironmentStatusCard(
                                        uiState = uiState,
                                        access = access,
                                        onOpenApiKey = onOpenApiKey
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    BuilderEntitlementCard(
                                        access = access,
                                        onOpenPlansLicense = onOpenPlansLicense,
                                        onOpenBuyPlan = onOpenBuyPlan
                                    )
                                    BuildStudioShellScopeCard()
                                }
                            }
                        } else {
                            ThemeAppearanceCard(
                                selectedMode = uiState.settings.buildStudioThemeMode,
                                onSelectMode = onSelectThemeMode
                            )
                            StudioNavigationCard(
                                iconRes = R.drawable.ic_spark,
                                title = "Website Builder",
                                subtitle = if (access.websiteBuilderUnlocked) "Single-file HTML/CSS/JS + AI Patch Editor" else "Locked on Free plan (PRO / MAX)",
                                badge = if (access.websiteBuilderUnlocked) "PAID" else "LOCKED",
                                badgeAccent = if (access.websiteBuilderUnlocked) palette.success else palette.warning,
                                onClick = onOpenWebsiteBuilder
                            )
                            StudioNavigationCard(
                                iconRes = R.drawable.ic_layers,
                                title = "Android App Builder (ZIP)",
                                subtitle = if (access.androidZipBuilderUnlocked) "Kotlin + Compose + Official Gradle Wrapper ZIP" else "Locked on Free plan (PRO / MAX)",
                                badge = if (access.androidZipBuilderUnlocked) "PAID" else "LOCKED",
                                badgeAccent = if (access.androidZipBuilderUnlocked) palette.success else palette.warning,
                                onClick = onOpenAndroidBuilder
                            )
                            StudioNavigationCard(
                                iconRes = R.drawable.ic_update,
                                title = "My Projects & Storage",
                                subtitle = "${uiState.buildStudioProjects.size} local project(s) • SAF & All Files Access",
                                badge = "${uiState.buildStudioProjects.size}",
                                badgeAccent = palette.primary,
                                onClick = onOpenProjects
                            )
                            AiProvidersHubCard(
                                uiState = uiState,
                                onOpenAiProviders = onOpenAiProviders
                            )
                            BuilderEntitlementCard(
                                access = access,
                                onOpenPlansLicense = onOpenPlansLicense,
                                onOpenBuyPlan = onOpenBuyPlan
                            )
                            EnvironmentStatusCard(
                                uiState = uiState,
                                access = access,
                                onOpenApiKey = onOpenApiKey
                            )
                            BuildStudioShellScopeCard()
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BuildStudioHeader(
    access: BuildStudioAccessSummary,
    onBack: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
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
                text = "Venom Build Studio",
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Workspace Shell & Subscription Access",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
        }

        val badgeColor = if (access.hasAnyBuilderAccess) palette.success else palette.warning
        Surface(
            color = badgeColor.copy(alpha = 0.16f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
        ) {
            Text(
                text = access.effectivePlan.name,
                style = MaterialTheme.typography.labelLarge,
                color = badgeColor,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeAppearanceCard(
    selectedMode: BuildStudioThemeMode,
    onSelectMode: (BuildStudioThemeMode) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = palette.surface,
            contentColor = palette.textPrimary
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_spark),
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Studio Theme",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Material 3 Light, Dark & System modes",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = BuildStudioThemeMode.entries
                modes.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = selectedMode == mode,
                        onClick = { onSelectMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = modes.size
                        ),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = palette.primary.copy(alpha = 0.2f),
                            activeContentColor = palette.primary,
                            inactiveContainerColor = palette.surfaceSubtle,
                            inactiveContentColor = palette.textSecondary,
                            activeBorderColor = palette.primary,
                            inactiveBorderColor = palette.border
                        )
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = selectedMode to palette.isDark,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "themeModeHint"
            ) { (mode, isDark) ->
                val hint = when (mode) {
                    BuildStudioThemeMode.SYSTEM ->
                        "Following system theme (${if (isDark) "Dark" else "Light"} currently active)."
                    BuildStudioThemeMode.LIGHT ->
                        "High-clarity Material 3 Light workspace active."
                    BuildStudioThemeMode.DARK ->
                        "Low-glare Material 3 Dark workspace active."
                }
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
private fun BuilderEntitlementCard(
    access: BuildStudioAccessSummary,
    onOpenPlansLicense: () -> Unit,
    onOpenBuyPlan: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val accent = if (access.hasAnyBuilderAccess) palette.success else palette.warning

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = palette.surface,
            contentColor = palette.textPrimary
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            if (access.hasAnyBuilderAccess) R.drawable.ic_check else R.drawable.ic_shield
                        ),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Paid Builder Entitlements",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Active tier: ${access.planTitle} (${access.statusLabel})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
            }

            AccessStatusRow(
                label = "Website Builder",
                unlocked = access.websiteBuilderUnlocked
            )
            AccessStatusRow(
                label = "Android ZIP Builder",
                unlocked = access.androidZipBuilderUnlocked
            )

            AnimatedVisibility(visible = access.lockReason != null) {
                Surface(
                    color = palette.warning.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = access.lockReason.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!access.hasAnyBuilderAccess) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenPlansLicense,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        )
                    ) {
                        Text("Activate Key")
                    }
                    OutlinedButton(
                        onClick = onOpenBuyPlan,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.primary)
                    ) {
                        Text("View Plans", color = palette.primary)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onOpenPlansLicense,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Text("Manage License & Plan", color = palette.textPrimary)
                }
            }
        }
    }
}

@Composable
private fun AccessStatusRow(
    label: String,
    unlocked: Boolean
) {
    val palette = LocalBuildStudioPalette.current
    val statusColor = if (unlocked) palette.success else palette.danger
    Surface(
        color = palette.surfaceSubtle,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary,
                fontWeight = FontWeight.Medium
            )
            Surface(
                color = statusColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = if (unlocked) "UNLOCKED" else "LOCKED",
                    style = MaterialTheme.typography.labelLarge,
                    color = statusColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun EnvironmentStatusCard(
    uiState: VenomUiState,
    access: BuildStudioAccessSummary,
    onOpenApiKey: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val keyConfigured = uiState.settings.hasApiKey
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = palette.surface,
            contentColor = palette.textPrimary
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Workspace Readiness",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                fontWeight = FontWeight.SemiBold
            )
            ReadinessLine(
                title = "License Engine",
                value = "${access.effectivePlan.label} • Verified"
            )
            HorizontalDivider(color = palette.border)
            ReadinessLine(
                title = "Theme Engine",
                value = "${uiState.settings.buildStudioThemeMode.label} (${if (palette.isDark) "Dark" else "Light"})"
            )
            HorizontalDivider(color = palette.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenApiKey)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gemini BYOK Key",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                    Text(
                        text = if (keyConfigured) {
                            "Configured (••••${uiState.settings.apiKey.takeLast(4)})"
                        } else {
                            "Not configured — tap to open API Key Vault"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (keyConfigured) palette.success else palette.warning,
                        fontWeight = FontWeight.Medium
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = "Open API Key Vault",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ReadinessLine(
    title: String,
    value: String
) {
    val palette = LocalBuildStudioPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun AiProvidersHubCard(
    uiState: VenomUiState,
    onOpenAiProviders: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val webPrimary = uiState.buildStudioAiConfig.settingsFor(BuildTargetType.WEBSITE).primaryProvider
    val androidPrimary = uiState.buildStudioAiConfig.settingsFor(BuildTargetType.ANDROID).primaryProvider
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenAiProviders)
            .animateContentSize(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = palette.surface,
            contentColor = palette.textPrimary
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.secondary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_bolt),
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AI Providers & Fallback",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Website: ${webPrimary.displayName} • Android: ${androidPrimary.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = "Open AI Providers",
                tint = palette.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun StudioNavigationCard(
    @androidx.annotation.DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    badge: String,
    badgeAccent: Color,
    onClick: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .animateContentSize(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = palette.surface,
            contentColor = palette.textPrimary
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(badgeAccent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = badgeAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
            Surface(
                color = badgeAccent.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelLarge,
                    color = badgeAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun BuildStudioShellScopeCard() {
    val palette = LocalBuildStudioPalette.current
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = palette.surface,
            contentColor = palette.textPrimary
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Module Rollout (Parts 1–6 of 10 Active)",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Studio Shell, AI Providers & Fallback, Local Storage & My Projects, Website Builder & AI Patch Editor, and Android ZIP Builder are active. Upcoming parts will unlock Voice Builder, Hosting/Deploy, and Backup & Restore.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
        }
    }
}
