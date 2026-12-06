package com.venomai.free.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.ErrorGlassBanner
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.VenomOrb
import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.ui.theme.VenomDimens

@Composable
fun HomeScreen(
    uiState: VenomUiState,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onOrbTap: () -> Unit,
    onToggleMute: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val orbDp = (screenWidthDp * 0.64f).coerceIn(220f, 290f).dp
    val assistantTitle = uiState.settings.assistantName.trim().ifEmpty { "Venom Ai" }.uppercase()

    val isLive = uiState.connectionState == LiveConnectionState.CONNECTING ||
        uiState.connectionState == LiveConnectionState.LISTENING ||
        uiState.connectionState == LiveConnectionState.THINKING ||
        uiState.connectionState == LiveConnectionState.SPEAKING

    val statusColor = when (uiState.connectionState) {
        LiveConnectionState.LISTENING -> VenomColors.CyanAccent
        LiveConnectionState.THINKING, LiveConnectionState.CONNECTING -> VenomColors.VioletAccent
        LiveConnectionState.SPEAKING -> VenomColors.EmeraldAccent
        LiveConnectionState.ERROR -> VenomColors.CrimsonAccent
        LiveConnectionState.IDLE -> VenomColors.TextSecondary
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = VenomDimens.ScreenHorizontalPadding)
            .padding(top = 12.dp, bottom = 112.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Slim HUD Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassFill)
                        .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                        .clickable(onClick = onOpenMenu),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_menu),
                        contentDescription = "Command Modules",
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column {
                    Text(
                        text = assistantTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.TextPrimary,
                        letterSpacing = 5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = uiState.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(VenomColors.GlassFill)
                    .border(1.dp, VenomColors.GlassBorder, CircleShape)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_settings),
                    contentDescription = "Settings",
                    tint = VenomColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = uiState.errorBanner != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            uiState.errorBanner?.let { err ->
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    ErrorGlassBanner(
                        message = err,
                        onDismiss = onDismissError,
                        actionLabel = if (!uiState.settings.hasApiKey) "Configure Key" else null,
                        onAction = if (!uiState.settings.hasApiKey) onOpenSettings else null
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Pure Centered Reactive JARVIS ORB
        VenomOrb(
            connectionState = uiState.connectionState,
            inputAmplitude = uiState.inputAmplitude,
            outputAmplitude = uiState.outputAmplitude,
            onTap = onOrbTap,
            orbSize = orbDp
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = when (uiState.connectionState) {
                LiveConnectionState.IDLE -> "Tap the orb or mic to begin"
                LiveConnectionState.CONNECTING -> "Establishing Gemini Live channel..."
                LiveConnectionState.LISTENING -> if (uiState.isMuted) "Microphone Muted" else "Listening..."
                LiveConnectionState.THINKING -> "Executing command..."
                LiveConnectionState.SPEAKING -> "$assistantTitle is speaking"
                LiveConnectionState.ERROR -> "Connection interrupted"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = VenomColors.TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Compact Mute Toggle Pill (visible when live)
        AnimatedVisibility(visible = isLive) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (uiState.isMuted) VenomColors.AmberAccent.copy(alpha = 0.2f)
                        else VenomColors.GlassFill
                    )
                    .border(
                        1.dp,
                        if (uiState.isMuted) VenomColors.AmberAccent else VenomColors.GlassBorderSubtle,
                        CircleShape
                    )
                    .clickable(onClick = onToggleMute)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(
                        id = if (uiState.isMuted) R.drawable.ic_mic_off else R.drawable.ic_mic
                    ),
                    contentDescription = "Mute toggle",
                    tint = if (uiState.isMuted) VenomColors.AmberAccent else VenomColors.CyanAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (uiState.isMuted) "UNMUTE MIC" else "MUTE MIC",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (!uiState.settings.hasApiKey && uiState.errorBanner == null) {
            Spacer(modifier = Modifier.height(18.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                borderAccent = VenomColors.AmberAccent.copy(alpha = 0.65f),
                padding = 14.dp,
                onClick = onOpenSettings
            ) {
                Text(
                    text = "Gemini API Key Required",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.AmberAccent
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap to open Settings and configure your free Google AI Studio key.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}
