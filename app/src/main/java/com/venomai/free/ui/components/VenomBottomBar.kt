package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.ui.theme.VenomDimens

@Composable
fun VenomBottomBar(
    connectionState: LiveConnectionState,
    isMuted: Boolean,
    hasChatMessages: Boolean,
    onToggleMute: () -> Unit,
    onStartStopClick: () -> Unit,
    onClearChatClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLive = connectionState == LiveConnectionState.CONNECTING ||
        connectionState == LiveConnectionState.LISTENING ||
        connectionState == LiveConnectionState.THINKING ||
        connectionState == LiveConnectionState.SPEAKING

    val infinite = rememberInfiniteTransition(label = "startGlow")
    val glowScale by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowScale"
    )

    val centerColor by animateColorAsState(
        targetValue = if (isLive) VenomColors.CrimsonAccent else VenomColors.CyanAccent,
        animationSpec = tween(300),
        label = "centerColor"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 36.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Circular Mute / Unmute Button
        CircularHudButton(
            iconRes = if (isMuted) R.drawable.ic_mic_off else R.drawable.ic_mic,
            contentDescription = if (isMuted) "Unmute microphone" else "Mute microphone",
            size = 52.dp,
            tint = if (isMuted) VenomColors.AmberAccent else VenomColors.TextPrimary,
            borderColor = if (isMuted) VenomColors.AmberAccent else VenomColors.GlassBorderSubtle,
            fillColor = if (isMuted) VenomColors.AmberAccent.copy(alpha = 0.18f) else VenomColors.GlassFill,
            onClick = onToggleMute
        )

        // Center: Large Glowing Start / Stop Button
        Box(contentAlignment = Alignment.Center) {
            if (isLive) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .scale(glowScale)
                        .clip(CircleShape)
                        .background(VenomColors.CyanAccent.copy(alpha = 0.24f))
                )
            }
            val pressInteraction = remember { MutableInteractionSource() }
            val pressed by pressInteraction.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.90f else 1f,
                animationSpec = spring(stiffness = 500f),
                label = "startScale"
            )
            Box(
                modifier = Modifier
                    .size(VenomDimens.CenterActionButtonSize)
                    .scale(scale)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            if (isLive) {
                                listOf(VenomColors.CrimsonAccent, Color(0xFF991B1B))
                            } else {
                                listOf(VenomColors.CyanAccent, VenomColors.VioletAccent)
                            }
                        )
                    )
                    .border(
                        width = 1.8.dp,
                        color = if (isLive) Color.White.copy(alpha = 0.65f) else centerColor.copy(alpha = 0.85f),
                        shape = CircleShape
                    )
                    .clickable(
                        interactionSource = pressInteraction,
                        indication = null,
                        onClick = onStartStopClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = if (isLive) R.drawable.ic_close else R.drawable.ic_bolt),
                    contentDescription = if (isLive) "Stop session" else "Start session",
                    tint = if (isLive) Color.White else Color(0xFF041318),
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        // Right: Circular Clear Chat Button
        CircularHudButton(
            iconRes = R.drawable.ic_trash,
            contentDescription = "Clear chat",
            size = 52.dp,
            tint = if (hasChatMessages) VenomColors.TextPrimary else VenomColors.TextMuted,
            borderColor = VenomColors.GlassBorderSubtle,
            fillColor = VenomColors.GlassFill,
            onClick = { if (hasChatMessages) onClearChatClick() }
        )
    }
}

@Composable
private fun CircularHudButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    size: Dp,
    tint: Color,
    borderColor: Color,
    fillColor: Color,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "btnScale"
    )

    Box(
        modifier = Modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(fillColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}
