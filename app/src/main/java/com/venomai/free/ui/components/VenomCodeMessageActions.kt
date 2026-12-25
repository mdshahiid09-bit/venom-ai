package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.R
import com.venomai.free.ui.haptics.HapticStyle
import com.venomai.free.ui.haptics.VenomHaptics
import com.venomai.free.ui.theme.VenomColors

/**
 * Sleek floating theme-matching glass popup shown on tap-and-hold (long-press)
 * of both User and AI messages. ZERO triangle shapes, crisp vector icons, subtle
 * dimmed backdrop, and exact 5 real actions: Copy, Regenerate, Edit, Share, Delete.
 */
@Composable
fun VenomCodeFloatingMessageMenuDialog(
    messagePreview: String,
    isUser: Boolean,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "floatingMsgMenuScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "floatingMsgMenuAlpha"
    )

    val triggerAction: (() -> Unit) -> Unit = { action ->
        VenomHaptics.perform(view, HapticStyle.TICK)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onDismiss()
        action()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = (if (VenomColors.isDarkMode) 0.56f else 0.34f) * alpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 310.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .clip(RoundedCornerShape(24.dp))
                    .background(VenomColors.MidnightSurface.copy(alpha = 0.96f))
                    .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(24.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(vertical = 10.dp)
            ) {
                // Optional subtle message snippet header for clear visual anchoring
                val snippet = messagePreview.trim().replace("\n", " ").take(72)
                if (snippet.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isUser) VenomColors.CyanAccent else VenomColors.VioletAccent)
                        )
                        Text(
                            text = snippet,
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    HorizontalDivider(
                        color = VenomColors.GlassBorderSubtle,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                FloatingMenuOptionRow(
                    iconRes = R.drawable.ic_copy,
                    label = "Copy",
                    tint = VenomColors.TextPrimary,
                    iconBg = VenomColors.CyanAccent.copy(alpha = 0.14f),
                    iconTint = VenomColors.CyanAccent,
                    onClick = { triggerAction(onCopy) }
                )
                FloatingMenuOptionRow(
                    iconRes = R.drawable.ic_refresh,
                    label = "Regenerate",
                    tint = VenomColors.TextPrimary,
                    iconBg = VenomColors.VioletAccent.copy(alpha = 0.14f),
                    iconTint = VenomColors.VioletAccent,
                    onClick = { triggerAction(onRegenerate) }
                )
                FloatingMenuOptionRow(
                    iconRes = R.drawable.ic_document,
                    label = "Edit",
                    tint = VenomColors.TextPrimary,
                    iconBg = VenomColors.EmeraldAccent.copy(alpha = 0.14f),
                    iconTint = VenomColors.EmeraldAccent,
                    onClick = { triggerAction(onEdit) }
                )
                FloatingMenuOptionRow(
                    iconRes = R.drawable.ic_share,
                    label = "Share",
                    tint = VenomColors.TextPrimary,
                    iconBg = VenomColors.CyanAccent.copy(alpha = 0.12f),
                    iconTint = VenomColors.CyanAccent,
                    onClick = { triggerAction(onShare) }
                )
                HorizontalDivider(
                    color = VenomColors.GlassBorderSubtle,
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 14.dp)
                )
                FloatingMenuOptionRow(
                    iconRes = R.drawable.ic_trash,
                    label = "Delete",
                    tint = VenomColors.CrimsonAccent,
                    iconBg = VenomColors.CrimsonAccent.copy(alpha = 0.14f),
                    iconTint = VenomColors.CrimsonAccent,
                    onClick = { triggerAction(onDelete) }
                )
            }
        }
    }
}

@Composable
private fun FloatingMenuOptionRow(
    @DrawableRes iconRes: Int,
    label: String,
    tint: Color,
    iconBg: Color,
    iconTint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.size(2.dp))
    }
}

@Composable
fun VenomCodeEditMessageDialog(
    draftText: String,
    isUserMessage: Boolean,
    onDraftChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onSaveAndResend: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VenomColors.MidnightSurface,
        title = {
            Text(
                text = if (isUserMessage) "Edit Message" else "Edit Note / Reply",
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            OutlinedTextField(
                value = draftText,
                onValueChange = onDraftChange,
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = VenomColors.GlassFillStrong,
                    unfocusedContainerColor = VenomColors.GlassFillStrong,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary,
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    cursorColor = VenomColors.CyanAccent
                )
            )
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onSave, enabled = draftText.isNotBlank()) {
                    Text("Save", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
                if (isUserMessage) {
                    Button(
                        onClick = onSaveAndResend,
                        enabled = draftText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.CyanAccent,
                            contentColor = VenomColors.onAccent(VenomColors.CyanAccent)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Resend", fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = VenomColors.TextSecondary)
            }
        }
    )
}

@Composable
fun VenomCodeDeleteMessageDialog(
    previewText: String,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VenomColors.MidnightSurface,
        title = {
            Text(
                text = "Delete message?",
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = previewText.trim().take(120).ifBlank { "Remove this message from the conversation." },
                color = VenomColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmDelete) {
                Text("Delete", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = VenomColors.TextSecondary)
            }
        }
    )
}
