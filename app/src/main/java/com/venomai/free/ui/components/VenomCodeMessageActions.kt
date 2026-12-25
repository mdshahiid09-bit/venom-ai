package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.ui.haptics.HapticStyle
import com.venomai.free.ui.haptics.VenomHaptics
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay

/**
 * Subtle mini Copy button with smooth 5-second emerald green checkmark confirmation.
 */
@Composable
fun VenomCodeMiniCopyButton(
    onCopy: () -> Unit,
    contentDescription: String = "Copy message",
    iconSize: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(5000L)
            copied = false
        }
    }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable {
                VenomHaptics.perform(view, HapticStyle.TICK)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCopy()
                copied = true
            }
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = copied,
            animationSpec = tween(durationMillis = 200),
            label = "miniCopyTick"
        ) { isCopied ->
            Icon(
                painter = painterResource(id = if (isCopied) R.drawable.ic_check else R.drawable.ic_copy),
                contentDescription = if (isCopied) "Copied" else contentDescription,
                tint = if (isCopied) VenomColors.EmeraldAccent else VenomColors.TextMuted,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Sleek rounded ModalBottomSheet shown on tap-and-hold (long-press) of both User and AI messages.
 * ZERO triangle shapes, crisp vector icons, large tap targets, and exact 5 real actions:
 * Copy, Regenerate, Edit, Share, Delete (red accent).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VenomCodeMessageActionsSheet(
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val triggerAction: (() -> Unit) -> Unit = { action ->
        VenomHaptics.perform(view, HapticStyle.TICK)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onDismiss()
        action()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VenomColors.MidnightSurface,
        contentColor = VenomColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(VenomColors.GlassBorderSubtle)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val snippet = messagePreview.trim().replace("\n", " ").take(84)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isUser) VenomColors.CyanAccent else VenomColors.VioletAccent)
                )
                Text(
                    text = snippet.ifBlank { if (isUser) "Your message" else "Venom Code reply" },
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            SheetActionRow(
                iconRes = R.drawable.ic_copy,
                label = "Copy",
                tint = VenomColors.TextPrimary,
                accent = VenomColors.CyanAccent,
                onClick = { triggerAction(onCopy) }
            )
            SheetActionRow(
                iconRes = R.drawable.ic_refresh,
                label = "Regenerate",
                tint = VenomColors.TextPrimary,
                accent = VenomColors.VioletAccent,
                onClick = { triggerAction(onRegenerate) }
            )
            SheetActionRow(
                iconRes = R.drawable.ic_document,
                label = "Edit",
                tint = VenomColors.TextPrimary,
                accent = VenomColors.EmeraldAccent,
                onClick = { triggerAction(onEdit) }
            )
            SheetActionRow(
                iconRes = R.drawable.ic_share,
                label = "Share",
                tint = VenomColors.TextPrimary,
                accent = VenomColors.CyanAccent,
                onClick = { triggerAction(onShare) }
            )

            HorizontalDivider(
                color = VenomColors.GlassBorderSubtle,
                modifier = Modifier.padding(vertical = 2.dp)
            )

            SheetActionRow(
                iconRes = R.drawable.ic_trash,
                label = "Delete",
                tint = VenomColors.CrimsonAccent,
                accent = VenomColors.CrimsonAccent,
                onClick = { triggerAction(onDelete) }
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SheetActionRow(
    @DrawableRes iconRes: Int,
    label: String,
    tint: Color,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(VenomColors.GlassFillStrong)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(17.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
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
