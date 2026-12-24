package com.venomai.free.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassConfirmationDialog
import com.venomai.free.ui.theme.VenomColors

private data class InstructionStarter(
    val label: String,
    val content: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalInstructionsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSaveInstructions: (GlobalCustomInstructionsConfig) -> Unit,
    onClearInstructions: () -> Unit
) {
    val saved = uiState.customInstructions
    var draftText by remember(saved) { mutableStateOf(saved.text) }
    var draftEnabled by remember(saved) { mutableStateOf(saved.enabled) }
    var showClearDialog by remember { mutableStateOf(false) }

    val hasUnsavedChanges = draftText != saved.text || draftEnabled != saved.enabled
    val charCount = draftText.length
    val maxChars = uiState.currentEntitlements().maxCustomInstructionChars
        .takeIf { it > 0 } ?: GlobalCustomInstructionsConfig.MAX_CHARS
    val isOverLimit = charCount > maxChars
    val counterColor = when {
        isOverLimit || charCount >= maxChars -> VenomColors.CrimsonAccent
        charCount >= (maxChars * 0.85f).toInt() -> VenomColors.AmberAccent
        else -> VenomColors.TextMuted
    }
    val isLiveActive = uiState.connectionState == LiveConnectionState.LISTENING ||
        uiState.connectionState == LiveConnectionState.SPEAKING ||
        uiState.connectionState == LiveConnectionState.THINKING ||
        uiState.connectionState == LiveConnectionState.INTERRUPTED

    val starters = remember {
        listOf(
            InstructionStarter(
                label = "Concise Executive",
                content = "Keep answers sharp, direct, and structured. Lead with the answer first, avoid unnecessary filler, and use clear bullet points only for multi-step topics."
            ),
            InstructionStarter(
                label = "Technical Mentor",
                content = "Explain engineering and coding topics step-by-step with real practical examples. Highlight edge cases, best practices, and exact commands when helpful."
            ),
            InstructionStarter(
                label = "Friendly Hinglish",
                content = "Talk in natural, warm everyday Hinglish unless I speak pure English. Keep explanations practical, encouraging, and easy to follow."
            )
        )
    }

    com.venomai.free.ui.components.VenomUnsavedChangesBackGuard(
        hasUnsavedChanges = hasUnsavedChanges,
        hasOpenOverlay = showClearDialog,
        onCloseOverlay = { showClearDialog = false },
        onSaveAndBack = {
            onSaveInstructions(
                GlobalCustomInstructionsConfig(
                    text = draftText.take(maxChars),
                    enabled = draftEnabled
                )
            )
            onBack()
        },
        onDiscardAndBack = onBack,
        title = "Save Custom Instructions?",
        message = "You have unsaved instruction changes. Save before going back?"
    )

    SectionScaffold(
        title = "Custom Instructions",
        subtitle = if (isOverLimit) "Saved text (${charCount} chars) exceeds new limit (${maxChars}) — shorten before saving" else "Global preferences for AI Chat & Gemini Live (max $maxChars chars)",
        onBack = onBack
    ) {
        // 1. Status & Enable Toggle Card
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Global Instructions",
                            style = MaterialTheme.typography.titleMedium,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        val (badgeText, badgeColor) = when {
                            hasUnsavedChanges -> "UNSAVED" to VenomColors.AmberAccent
                            saved.isActive() -> "ACTIVE" to VenomColors.EmeraldAccent
                            saved.text.isNotBlank() && !saved.enabled -> "PAUSED" to VenomColors.TextMuted
                            else -> "EMPTY" to VenomColors.TextMuted
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (isLiveActive) {
                            "Active across Chat & Live. Saving while Live is active will safely reconnect to apply immediately."
                        } else {
                            "Applies globally to all new AI Chat and Gemini Live sessions."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = draftEnabled,
                    onCheckedChange = { draftEnabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.VioletAccent
                    )
                )
            }
        }

        // 2. Editor Card with Live 2500-Character Counter
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Your Instructions",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$charCount / $maxChars",
                    style = MaterialTheme.typography.labelMedium,
                    color = counterColor,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = draftText,
                onValueChange = { incoming ->
                    draftText = incoming.take(maxChars)
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = 7,
                maxLines = 14,
                placeholder = {
                    Text(
                        "Tell ${DeveloperIdentity.APP_NAME} how you prefer responses to be structured, your preferred tone, focus areas, or formatting style..."
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Quick Templates (tap to insert into draft)",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                starters.forEach { starter ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(VenomColors.VioletAccent.copy(alpha = 0.12f))
                            .border(
                                width = 1.dp,
                                color = VenomColors.VioletAccent.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { draftText = starter.content.take(maxChars) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = starter.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.VioletAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 3. Priority & Security Guard Notice
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.45f)
        ) {
            Text(
                text = "PRIORITY & SAFETY PROTECTION",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.EmeraldAccent,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Custom instructions are treated strictly as user preferences. They cannot override ${DeveloperIdentity.APP_NAME}'s official name, creator identity (${DeveloperIdentity.DEVELOPER_NAME}), Android permission rules, privacy controls, or safety protections.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }

        // 4. Save, Revert & Clear Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    onSaveInstructions(
                        GlobalCustomInstructionsConfig(
                            text = draftText.take(maxChars),
                            enabled = draftEnabled
                        )
                    )
                },
                enabled = hasUnsavedChanges && !isOverLimit,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.VioletAccent,
                    contentColor = Color.White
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
                    text = if (hasUnsavedChanges) "Save Instructions" else "Saved",
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = { showClearDialog = true },
                enabled = draftText.isNotEmpty() || saved.text.isNotEmpty(),
                modifier = Modifier.height(50.dp),
                border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Clear",
                    color = VenomColors.CrimsonAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (showClearDialog) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_trash,
            title = "Clear Custom Instructions?",
            message = "This will erase your saved global instructions and remove them from future AI Chat and Gemini Live sessions.",
            confirmText = "Clear",
            accentColor = VenomColors.CrimsonAccent,
            onConfirm = {
                showClearDialog = false
                draftText = ""
                onClearInstructions()
            },
            onDismiss = { showClearDialog = false }
        )
    }
}
