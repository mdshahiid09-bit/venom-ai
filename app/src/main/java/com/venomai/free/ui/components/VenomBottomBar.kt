package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.MainTab

@Composable
fun VenomBottomBar(
    activeTab: MainTab,
    connectionState: LiveConnectionState,
    onSelectTab: (MainTab) -> Unit,
    onMicClick: () -> Unit,
    isLiveCameraEnabled: Boolean = false,
    onCameraClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isLive = connectionState == LiveConnectionState.CONNECTING ||
        connectionState == LiveConnectionState.RECONNECTING ||
        connectionState == LiveConnectionState.LISTENING ||
        connectionState == LiveConnectionState.INTERRUPTED ||
        connectionState == LiveConnectionState.THINKING ||
        connectionState == LiveConnectionState.SPEAKING

    val pulseScale = if (ThermalOrbFpsPolicy.shouldAnimateBottomMicGlow(isLive)) {
        val infinite = rememberInfiniteTransition(label = "clayMicGlow")
        val animated by infinite.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(
                animation = tween(1050),
                repeatMode = RepeatMode.Reverse
            ),
            label = "clayPulse"
        )
        animated
    } else {
        1.0f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Puffy 3D Clay 5-Slot Dock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .claySurface(
                    color = ClayColors.SurfaceWhite,
                    cornerRadius = 32.dp,
                    depth = 9.dp
                )
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ClayNavTab(
                iconRes = R.drawable.ic_home,
                label = "Home",
                selected = activeTab == MainTab.HOME,
                onClick = { onSelectTab(MainTab.HOME) },
                modifier = Modifier.weight(1f)
            )

            ClayNavTab(
                iconRes = R.drawable.ic_chat,
                label = "Chat",
                selected = activeTab == MainTab.CHAT,
                onClick = { onSelectTab(MainTab.CHAT) },
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(72.dp))

            ClayNavTab(
                iconRes = R.drawable.ic_spark,
                label = "Memory",
                selected = activeTab == MainTab.MEMORIES,
                onClick = { onSelectTab(MainTab.MEMORIES) },
                modifier = Modifier.weight(1f)
            )

            ClayNavTab(
                iconRes = R.drawable.ic_camera,
                label = "Vision",
                selected = isLiveCameraEnabled,
                onClick = onCameraClick,
                modifier = Modifier.weight(1f)
            )
        }

        // Center Large Puffy Clay Start/Stop Button (sinks inward on press, soft cyan glow when active)
        Box(
            modifier = Modifier.padding(bottom = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isLive) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(ClayColors.AccentCyan.copy(alpha = 0.34f))
                )
            }

            val pressInteraction = remember { MutableInteractionSource() }
            val pressed by pressInteraction.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.92f else 1f,
                animationSpec = spring(stiffness = 480f),
                label = "clayCenterScale"
            )

            Box(
                modifier = Modifier
                    .size(66.dp)
                    .scale(scale)
                    .claySurface(
                        color = if (isLive) Color(0xFFFF8BA7) else ClayColors.AccentCyan,
                        cornerRadius = 34.dp,
                        depth = 10.dp,
                        isPressed = pressed
                    )
                    .clickable(
                        interactionSource = pressInteraction,
                        indication = null,
                        onClick = onMicClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        id = if (isLive) R.drawable.ic_mic_off else R.drawable.ic_mic
                    ),
                    contentDescription = if (isLive) "Stop live voice" else "Start live voice",
                    tint = if (isLive) Color.White else ClayColors.TextDark,
                    modifier = Modifier.size(27.dp)
                )
            }
        }
    }
}

@Composable
private fun ClayNavTab(
    @DrawableRes iconRes: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "clayTabScale"
    )
    val tint = if (selected) ClayColors.AccentBlue else ClayColors.TextMuted

    Column(
        modifier = modifier
            .scale(scale)
            .padding(horizontal = 3.dp, vertical = 6.dp)
            .let { mod ->
                if (selected || pressed) {
                    mod.claySurface(
                        color = ClayColors.UserBubbleSky,
                        cornerRadius = 28.dp,
                        depth = 5.dp,
                        isPressed = pressed
                    )
                } else {
                    mod
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = tint,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
