package com.venomai.free.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.ConnectionStatusPill
import com.venomai.free.ui.components.ErrorGlassBanner
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassIconButton
import com.venomai.free.ui.components.VenomOrb
import com.venomai.free.ui.theme.VenomColors

@Composable
fun HomeScreen(
    uiState: VenomUiState,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onOrbTap: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 112.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header: Top-Left Menu Card Button | Center Status Pill | Top-Right Settings Icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            GlassIconButton(
                iconRes = R.drawable.ic_menu,
                contentDescription = "Open Modules Menu",
                onClick = onOpenMenu,
                tint = VenomColors.CyanAccent
            )

            ConnectionStatusPill(
                connectionState = uiState.connectionState,
                hasApiKey = uiState.settings.hasApiKey
            )

            GlassIconButton(
                iconRes = R.drawable.ic_settings,
                contentDescription = "Open Settings",
                onClick = onOpenSettings,
                tint = VenomColors.TextPrimary
            )
        }

        AnimatedVisibility(
            visible = uiState.errorBanner != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            uiState.errorBanner?.let { err ->
                Column {
                    Spacer(modifier = Modifier.height(14.dp))
                    ErrorGlassBanner(
                        message = err,
                        onDismiss = onDismissError,
                        actionLabel = if (!uiState.settings.hasApiKey) "Configure API Key" else null,
                        onAction = if (!uiState.settings.hasApiKey) onOpenSettings else null
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Center Premium Reactive ORB
        VenomOrb(
            connectionState = uiState.connectionState,
            inputAmplitude = uiState.inputAmplitude,
            outputAmplitude = uiState.outputAmplitude,
            onTap = onOrbTap,
            orbSize = 264.dp
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "Venom Ai",
            style = MaterialTheme.typography.headlineMedium,
            color = VenomColors.TextPrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = uiState.statusMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = VenomColors.TextSecondary,
            textAlign = TextAlign.Center
        )

        // Real-time live subtitle card while speaking/listening
        val livePreview = when {
            uiState.liveOutputPreview.isNotBlank() -> "Venom: ${uiState.liveOutputPreview}"
            uiState.liveInputPreview.isNotBlank() -> "You: ${uiState.liveInputPreview}"
            else -> ""
        }

        AnimatedVisibility(visible = livePreview.isNotBlank()) {
            Column {
                Spacer(modifier = Modifier.height(16.dp))
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    padding = 14.dp
                ) {
                    Text(
                        text = livePreview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (!uiState.settings.hasApiKey && uiState.errorBanner == null) {
            Spacer(modifier = Modifier.height(18.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                borderAccent = VenomColors.AmberAccent.copy(alpha = 0.6f),
                padding = 14.dp,
                onClick = onOpenSettings
            ) {
                Text(
                    text = "Gemini API Key Required",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.AmberAccent,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap here to open Settings and configure your free Google AI Studio API key.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}
