package com.venomai.free.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.VenomOrb
import com.venomai.free.ui.components.claySurface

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
    val orbDp = (screenWidthDp * 0.66f).coerceIn(220f, 295f).dp
    val assistantTitle = uiState.settings.assistantName.trim().ifEmpty { "Venom Ai" }.uppercase()

    val isLive = uiState.connectionState == LiveConnectionState.CONNECTING ||
        uiState.connectionState == LiveConnectionState.LISTENING ||
        uiState.connectionState == LiveConnectionState.THINKING ||
        uiState.connectionState == LiveConnectionState.SPEAKING

    val statusDotColor = when (uiState.connectionState) {
        LiveConnectionState.LISTENING -> Color(0xFF10B981)
        LiveConnectionState.THINKING, LiveConnectionState.CONNECTING -> ClayColors.AccentBlue
        LiveConnectionState.SPEAKING -> Color(0xFFEC4899)
        LiveConnectionState.ERROR -> Color(0xFFE11D48)
        LiveConnectionState.IDLE -> ClayColors.TextMuted
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 114.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Slim Clay Header: Deep slate title & status + puffy circular clay buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ClayCircleIconButton(
                    iconRes = R.drawable.ic_menu,
                    contentDescription = "Command Modules",
                    tint = ClayColors.TextDark,
                    onClick = onOpenMenu
                )

                Column {
                    Text(
                        text = assistantTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = ClayColors.TextDark,
                        letterSpacing = 4.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = uiState.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextMuted,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            ClayCircleIconButton(
                iconRes = R.drawable.ic_settings,
                contentDescription = "Settings",
                tint = ClayColors.TextDark,
                onClick = onOpenSettings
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .claySurface(color = ClayColors.ChipErrorPink, cornerRadius = 28.dp, depth = 7.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_error),
                            contentDescription = "Error",
                            tint = Color(0xFFBE123C),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ClayColors.TextDark,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Dismiss",
                            tint = ClayColors.TextMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable(onClick = onDismissError)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Pure Centered 3D Clay Ball Orb
        VenomOrb(
            connectionState = uiState.connectionState,
            inputAmplitude = uiState.inputAmplitude,
            outputAmplitude = uiState.outputAmplitude,
            onTap = onOrbTap,
            orbSize = orbDp
        )

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = when (uiState.connectionState) {
                LiveConnectionState.IDLE -> "Tap the clay orb or mic to begin"
                LiveConnectionState.CONNECTING -> "Connecting to Gemini Live..."
                LiveConnectionState.LISTENING -> if (uiState.isMuted) "Microphone Muted" else "Listening..."
                LiveConnectionState.THINKING -> "Thinking..."
                LiveConnectionState.SPEAKING -> "$assistantTitle is speaking"
                LiveConnectionState.ERROR -> "Connection interrupted"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = ClayColors.TextMuted,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Tactile Clay Mute Toggle Pill when live
        AnimatedVisibility(visible = isLive) {
            val muteInteraction = remember { MutableInteractionSource() }
            val mutePressed by muteInteraction.collectIsPressedAsState()
            Row(
                modifier = Modifier
                    .claySurface(
                        color = if (uiState.isMuted) ClayColors.ChipRunningYellow else ClayColors.SurfaceWhite,
                        cornerRadius = 28.dp,
                        depth = 7.dp,
                        isPressed = mutePressed
                    )
                    .clickable(
                        interactionSource = muteInteraction,
                        indication = null,
                        onClick = onToggleMute
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(
                        id = if (uiState.isMuted) R.drawable.ic_mic_off else R.drawable.ic_mic
                    ),
                    contentDescription = "Mute toggle",
                    tint = ClayColors.TextDark,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (uiState.isMuted) "UNMUTE MIC" else "MUTE MIC",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (!uiState.settings.hasApiKey && uiState.errorBanner == null) {
            Spacer(modifier = Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 28.dp, depth = 8.dp)
                    .clickable(onClick = onOpenSettings)
                    .padding(18.dp)
            ) {
                Text(
                    text = "Gemini API Key Required",
                    style = MaterialTheme.typography.titleMedium,
                    color = ClayColors.AccentBlue,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap here to open Settings and configure your free Google AI Studio key.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ClayColors.TextMuted
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun ClayCircleIconButton(
    iconRes: Int,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    color: Color = ClayColors.SurfaceWhite
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .size(46.dp)
            .claySurface(
                color = color,
                cornerRadius = 28.dp,
                depth = 7.dp,
                isPressed = pressed
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}
