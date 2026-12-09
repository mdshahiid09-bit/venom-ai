package com.venomai.free.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.VenomOrb
import com.venomai.free.ui.theme.VenomColors

private data class PreviewStateOption(
    val label: String,
    val state: LiveConnectionState,
    val inputAmp: Float,
    val outputAmp: Float
)

@Composable
fun CustomizationScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit,
    onOpenPlansLicense: () -> Unit = {}
) {
    val entitlements = uiState.currentEntitlements()
    var lockedOrbPrompt by remember { mutableStateOf<OrbStyle?>(null) }
    val savedStyle = OrbStyle.fromId(uiState.settings.orbStyleId)
    var selectedStyle by remember(savedStyle) { mutableStateOf(savedStyle) }
    var previewIndex by remember { mutableStateOf(1) } // Start on Listening preview

    val previewOptions = remember {
        listOf(
            PreviewStateOption("Idle", LiveConnectionState.IDLE, 0f, 0f),
            PreviewStateOption("Listening", LiveConnectionState.LISTENING, 0.34f, 0f),
            PreviewStateOption("Thinking", LiveConnectionState.THINKING, 0f, 0f),
            PreviewStateOption("Speaking", LiveConnectionState.SPEAKING, 0f, 0.48f)
        )
    }
    val activePreview = previewOptions[previewIndex]
    val hasUnsavedChanges = selectedStyle != savedStyle

    Box(modifier = Modifier.fillMaxSize()) {
    SectionScaffold(
        title = "Customization",
        subtitle = "Choose your live Venom AI ORB visual style",
        onBack = onBack
    ) {
        // 1. Live Interactive ORB Preview Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedStyle.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = selectedStyle.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (hasUnsavedChanges) VenomColors.AmberAccent.copy(alpha = 0.16f)
                            else VenomColors.EmeraldAccent.copy(alpha = 0.16f)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (hasUnsavedChanges) "PREVIEW" else "ACTIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasUnsavedChanges) VenomColors.AmberAccent else VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                VenomOrb(
                    connectionState = activePreview.state,
                    inputAmplitude = activePreview.inputAmp,
                    outputAmplitude = activePreview.outputAmp,
                    onTap = { previewIndex = (previewIndex + 1) % previewOptions.size },
                    orbSize = 166.dp,
                    orbStyle = selectedStyle,
                    isPreview = false
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Interactive state selector chips so user can test Idle / Listening / Thinking / Speaking live
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                previewOptions.forEachIndexed { idx, opt ->
                    val isCurrent = idx == previewIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isCurrent) VenomColors.VioletAccent.copy(alpha = 0.18f)
                                else Color(0x12475569)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isCurrent) VenomColors.VioletAccent else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { previewIndex = idx }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = opt.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCurrent) VenomColors.VioletAccent else VenomColors.TextSecondary,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Apply / Save & Reset buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (!entitlements.isOrbAllowed(selectedStyle.id)) {
                            lockedOrbPrompt = selectedStyle
                        } else {
                            onUpdateSettings("ORB style set to ${selectedStyle.displayName}.") {
                                it.copy(orbStyleId = selectedStyle.id)
                            }
                        }
                    },
                    enabled = hasUnsavedChanges,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasUnsavedChanges) "Apply Style" else "Applied",
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = {
                        selectedStyle = OrbStyle.DEFAULT
                        if (savedStyle != OrbStyle.DEFAULT) {
                            onUpdateSettings("ORB style reset to ${OrbStyle.DEFAULT.displayName}.") {
                                it.copy(orbStyleId = OrbStyle.DEFAULT.id)
                            }
                        }
                    },
                    enabled = selectedStyle != OrbStyle.DEFAULT || savedStyle != OrbStyle.DEFAULT,
                    modifier = Modifier.height(48.dp),
                    border = BorderStroke(1.dp, VenomColors.GlassBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "Reset",
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 2. Free ORB Gallery (8 Styles — Unlocked on All Plans)
        Text(
            text = "FREE ORBS (${OrbStyle.freeOrbs.size} STYLES • ALL PLANS)",
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.EmeraldAccent,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        val freePairs = remember { OrbStyle.freeOrbs.chunked(2) }
        freePairs.forEach { rowStyles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowStyles.forEach { style ->
                    OrbStyleGalleryCard(
                        style = style,
                        isSelected = style == selectedStyle,
                        isApplied = style == savedStyle,
                        isLocked = !entitlements.isOrbAllowed(style.id),
                        onSelect = { selectedStyle = style },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowStyles.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 3. Next-Gen Paid PRO ORB Gallery (22 AGSL/Canvas Styles)
        Text(
            text = "NEXT-GEN PRO ORBS (${OrbStyle.premiumOrbs.size} STYLES • PRO / MAX)",
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.AmberAccent,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        val proPairs = remember { OrbStyle.premiumOrbs.chunked(2) }
        proPairs.forEach { rowStyles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowStyles.forEach { style ->
                    val locked = !entitlements.isOrbAllowed(style.id)
                    OrbStyleGalleryCard(
                        style = style,
                        isSelected = style == selectedStyle,
                        isApplied = style == savedStyle,
                        isLocked = locked,
                        onSelect = {
                            if (locked) {
                                lockedOrbPrompt = style
                            } else {
                                selectedStyle = style
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowStyles.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }

        if (hasUnsavedChanges) {
            Spacer(modifier = Modifier.height(88.dp))
        }
    }

    AnimatedVisibility(
        visible = hasUnsavedChanges,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Surface(
            color = Color(0xEE0F172A),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.2.dp, VenomColors.VioletAccent.copy(alpha = 0.75f)),
            shadowElevation = 14.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VenomOrb(
                    connectionState = LiveConnectionState.LISTENING,
                    inputAmplitude = 0.24f,
                    outputAmplitude = 0f,
                    onTap = {},
                    orbSize = 42.dp,
                    orbStyle = selectedStyle,
                    isPreview = true
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedStyle.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Tap Apply to activate live on Home",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFCBD5E1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = {
                        if (!entitlements.isOrbAllowed(selectedStyle.id)) {
                            lockedOrbPrompt = selectedStyle
                        } else {
                            onUpdateSettings("ORB style set to ${selectedStyle.displayName}.") {
                                it.copy(orbStyleId = selectedStyle.id)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Apply", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    }

    lockedOrbPrompt?.let { lockedOrb ->
        AlertDialog(
            onDismissRequest = { lockedOrbPrompt = null },
            title = {
                Text(
                    text = "${lockedOrb.displayName} (PRO)",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "${lockedOrb.subtitle}. Upgrade to Venom PRO or MAX to unlock all ${OrbStyle.premiumOrbs.size} Next-Gen AGSL/Canvas Orbs."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        lockedOrbPrompt = null
                        onOpenPlansLicense()
                    }
                ) {
                    Text("Upgrade Plan")
                }
            },
            dismissButton = {
                TextButton(onClick = { lockedOrbPrompt = null }) {
                    Text("Not Now")
                }
            }
        )
    }
}

@Composable
private fun OrbStyleGalleryCard(
    style: OrbStyle,
    isSelected: Boolean,
    isApplied: Boolean,
    isLocked: Boolean = false,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        borderAccent = when {
            isSelected -> VenomColors.VioletAccent
            isApplied -> VenomColors.EmeraldAccent.copy(alpha = 0.7f)
            else -> VenomColors.GlassBorderSubtle
        },
        onClick = onSelect
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isLocked) "LOCKED • PRO" else style.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLocked) VenomColors.AmberAccent else VenomColors.TextMuted,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSelected || isApplied) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isApplied) VenomColors.EmeraldAccent.copy(alpha = 0.16f)
                                else VenomColors.VioletAccent.copy(alpha = 0.16f)
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (isApplied) "SAVED" else "SELECTED",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isApplied) VenomColors.EmeraldAccent else VenomColors.VioletAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            VenomOrb(
                connectionState = LiveConnectionState.LISTENING,
                inputAmplitude = 0.20f,
                outputAmplitude = 0f,
                onTap = onSelect,
                orbSize = 86.dp,
                orbStyle = style,
                isPreview = true
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = style.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = style.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
