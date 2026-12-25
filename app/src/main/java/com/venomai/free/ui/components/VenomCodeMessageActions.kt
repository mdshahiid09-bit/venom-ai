package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.theme.VenomColors

/**
 * Compact, theme-native action row under chat messages.
 * Every button executes a real action (Copy, Regenerate, Edit, Share, Delete).
 */
@Composable
fun VenomCodeMessageActionBar(
    isUser: Boolean,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionPill(R.drawable.ic_copy, "Copy", VenomColors.TextMuted, onCopy)
        ActionPill(R.drawable.ic_refresh, if (isUser) "Retry" else "Regenerate", VenomColors.TextMuted, onRegenerate)
        ActionPill(R.drawable.ic_document, "Edit", VenomColors.TextMuted, onEdit)
        ActionPill(R.drawable.ic_share, "Share", VenomColors.TextMuted, onShare)
        ActionPill(R.drawable.ic_trash, "Delete", VenomColors.CrimsonAccent.copy(alpha = 0.85f), onDelete)
    }
}

@Composable
private fun ActionPill(
    @DrawableRes iconRes: Int,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(VenomColors.GlassFill.copy(alpha = 0.55f))
            .border(0.6.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = tint,
            fontWeight = FontWeight.Medium,
            maxLines = 1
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
