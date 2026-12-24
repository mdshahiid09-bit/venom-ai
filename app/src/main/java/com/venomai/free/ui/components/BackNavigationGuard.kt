package com.venomai.free.ui.components

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.ui.theme.VenomColors

/**
 * Pure-Kotlin helper deciding whether a Home-root Back press should exit or warn again.
 */
object DoubleBackExitPolicy {
    const val WINDOW_MS: Long = 2_000L

    fun shouldExit(lastBackPressMs: Long, nowMs: Long, windowMs: Long = WINDOW_MS): Boolean {
        return lastBackPressMs > 0L && (nowMs - lastBackPressMs) in 0L..windowMs
    }
}

/**
 * Layered back action priority for any screen:
 * 1) Close open overlay / bottom sheet / search bar first
 * 2) Show Save / Discard prompt if unsaved edits exist
 * 3) Navigate 1 step back
 */
enum class BackResolutionAction {
    CLOSE_OVERLAY,
    CONFIRM_UNSAVED,
    NAVIGATE_BACK
}

object BackNavigationResolver {
    fun resolve(hasOpenOverlay: Boolean, hasUnsavedChanges: Boolean): BackResolutionAction = when {
        hasOpenOverlay -> BackResolutionAction.CLOSE_OVERLAY
        hasUnsavedChanges -> BackResolutionAction.CONFIRM_UNSAVED
        else -> BackResolutionAction.NAVIGATE_BACK
    }
}

/**
 * Returns a callback implementing 2-second double-tap Back exit on Home root.
 */
@Composable
fun rememberDoubleBackExit(
    onExit: () -> Unit,
    toastMessage: String = "Press back again to exit",
    windowMs: Long = DoubleBackExitPolicy.WINDOW_MS
): () -> Unit {
    val context = LocalContext.current
    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    return {
        val now = System.currentTimeMillis()
        if (DoubleBackExitPolicy.shouldExit(lastBackPressMs, now, windowMs)) {
            onExit()
        } else {
            lastBackPressMs = now
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Reusable BackHandler that prioritizes open overlays/dialogs/search bars before navigating back.
 */
@Composable
fun VenomLayeredBackHandler(
    enabled: Boolean = true,
    hasOpenOverlay: Boolean,
    onCloseOverlay: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(enabled = enabled) {
        if (hasOpenOverlay) {
            onCloseOverlay()
        } else {
            onBack()
        }
    }
}

/**
 * Reusable BackHandler + compact Save/Discard dialog for editor screens
 * (Custom Instructions, Personal Info, Venom Rules, Persona Prompt, etc.).
 */
@Composable
fun VenomUnsavedChangesBackGuard(
    hasUnsavedChanges: Boolean,
    hasOpenOverlay: Boolean = false,
    onCloseOverlay: () -> Unit = {},
    onSaveAndBack: () -> Unit,
    onDiscardAndBack: () -> Unit,
    title: String = "Unsaved Changes",
    message: String = "You have unsaved changes. Save before going back?"
) {
    var showConfirmDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        when (BackNavigationResolver.resolve(hasOpenOverlay, hasUnsavedChanges)) {
            BackResolutionAction.CLOSE_OVERLAY -> onCloseOverlay()
            BackResolutionAction.CONFIRM_UNSAVED -> showConfirmDialog = true
            BackResolutionAction.NAVIGATE_BACK -> onDiscardAndBack()
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            containerColor = Color(0xFF0E1420),
            title = {
                Text(
                    text = title,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = message,
                    color = VenomColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            showConfirmDialog = false
                            onDiscardAndBack()
                        },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Discard", color = VenomColors.CrimsonAccent)
                    }
                    Button(
                        onClick = {
                            showConfirmDialog = false
                            onSaveAndBack()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save", color = Color(0xFF041018), fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { showConfirmDialog = false }) {
                        Text("Keep Editing", color = VenomColors.TextSecondary)
                    }
                }
            }
        )
    }
}