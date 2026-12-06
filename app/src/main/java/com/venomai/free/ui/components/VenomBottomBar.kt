package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.MainTab
import com.venomai.free.ui.theme.VenomColors

@Composable
fun VenomBottomBar(
    activeTab: MainTab,
    connectionState: LiveConnectionState,
    onSelectTab: (MainTab) -> Unit,
    onMicClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLive = connectionState == LiveConnectionState.CONNECTING ||
        connectionState == LiveConnectionState.LISTENING ||
        connectionState == LiveConnectionState.SPEAKING

    val infinite = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100),
            repeatMode = RepeatMode.Reverse
        ),
        label = "micPulseScale"
    )

    val micPrimary by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.LISTENING -> VenomColors.EmeraldAccent
            LiveConnectionState.SPEAKING -> VenomColors.VioletAccent
            LiveConnectionState.CONNECTING -> VenomColors.AmberAccent
            else -> VenomColors.CyanAccent
        },
        animationSpec = tween(350),
        label = "micPrimary"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Glass dock container
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0x2EFFFFFF), Color(0xCC0A1020))
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(VenomColors.GlassBorder, VenomColors.GlassBorderSubtle)
                    ),
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BottomNavItem(
                iconRes = R.drawable.ic_home,
                label = "Home",
                selected = activeTab == MainTab.HOME,
                onClick = { onSelectTab(MainTab.HOME) }
            )

            Spacer(modifier = Modifier.size(72.dp))

            BottomNavItem(
                iconRes = R.drawable.ic_chat,
                label = "Chat",
                selected = activeTab == MainTab.CHAT,
                onClick = { onSelectTab(MainTab.CHAT) }
            )
        }

        // Elevated Center Mic Start/Stop Orb Button
        Box(
            modifier = Modifier.padding(bottom = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isLive) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(micPrimary.copy(alpha = 0.24f))
                )
            }
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = if (isLive) {
                                listOf(VenomColors.CrimsonAccent, Color(0xFFB91C1C))
                            } else {
                                listOf(VenomColors.CyanAccent, VenomColors.VioletAccent)
                            }
                        )
                    )
                    .border(
                        width = 1.8.dp,
                        color = Color.White.copy(alpha = 0.55f),
                        shape = CircleShape
                    )
                    .clickable(onClick = onMicClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        id = if (isLive) R.drawable.ic_mic_off else R.drawable.ic_mic
                    ),
                    contentDescription = if (isLive) "Stop microphone" else "Start microphone",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    @DrawableRes iconRes: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tint = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(23.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
