package com.venomai.free.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors

/**
 * Non-intrusive Antigravity CLI Update Popup with version-specific Skip & safe auto-rollback alert.
 */
@Composable
fun AgyCliUpdateDialog(
    currentVersion: String,
    latestVersion: String,
    isUpdating: Boolean,
    statusText: String?,
    rolledBack: Boolean,
    onUpdateNow: () -> Unit,
    onSkipVersion: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isUpdating) onDismiss() },
        containerColor = ClayColors.SurfaceWhite,
        title = {
            Text(
                text = if (rolledBack) "Update Rolled Back" else "Antigravity CLI Update",
                color = if (rolledBack) VenomColors.AmberAccent else VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$currentVersion → $latestVersion",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = statusText ?: "Your current binary is backed up automatically. If the post-update smoke test fails, Venom rolls back safely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (rolledBack) VenomColors.AmberAccent else VenomColors.TextSecondary
                )
                if (isUpdating) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                        color = VenomColors.CyanAccent,
                        trackColor = ClayColors.SurfaceSoft
                    )
                }
            }
        },
        confirmButton = {
            if (rolledBack) {
                TextButton(onClick = onDismiss) {
                    Text("OK", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onUpdateNow,
                    enabled = !isUpdating,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    )
                ) {
                    Text(if (isUpdating) "Updating..." else "Update Now", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            if (!isUpdating && !rolledBack) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onSkipVersion) {
                        Text("Skip $latestVersion", color = VenomColors.TextSecondary)
                    }
                }
            }
        }
    )
}
