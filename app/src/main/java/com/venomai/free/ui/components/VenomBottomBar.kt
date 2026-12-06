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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        connectionState == LiveConnectionState.THINKING ||
        connectionState == LiveConnectionState.SPEAKING

    val infinite = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1050),
            repeatMode = RepeatMode.Reverse
        ),
        label = "micPulseScale"
    )

    val liveGlow by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.LISTENING -> VenomColors.CyanAccent
            LiveConnectionState.THINKING, LiveConnectionState.CONNECTING -> VenomColors.VioletAccent
            LiveConnectionState.SPEAKING -> VenomColors.EmeraldAccent
            else -> VenomColors.CyanAccent
        },
        animationSpec = tween(350),
        label = "liveGlow"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // 5-Slot Frosted Glass Dock (Home | Chat | [Mic Space] | Memories | Modules)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x28FFFFFF), Color(0xDC080E1C))
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(VenomColors.GlassBorder, VenomColors.GlassBorderSubtle)
                    ),
                    shape = RoundedCornerShape(26.dp)
                )
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            NavTabItem(
                iconRes = R.drawable.ic_home,
                label = "Home",
                selected = activeTab == MainTab.HOME,
                onClick = { onSelectTab(MainTab.HOME) },
                modifier = Modifier.weight(1f)
            )

            NavTabItem(
                iconRes = R.drawable.ic_chat,
                label = "Chat",
                selected = activeTab == MainTab.CHAT,
                onClick = { onSelectTab(MainTab.CHAT) },
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(68.dp))

            NavTabItem(
                iconRes = R.drawable.ic_spark,
                label = "Memory",
                selected = activeTab == MainTab.MEMORIES,
                onClick = { onSelectTab(MainTab.MEMORIES) },
                modifier = Modifier.weight(1f)
            )

            NavTabItem(
                iconRes = R.drawable.ic_layers,
                label = "Modules",
                selected = activeTab == MainTab.MODULES,
                onClick = { onSelectTab(MainTab.MODULES) },
                modifier = Modifier.weight(1f)
            )
        }

        // Item 3 (Center): Elevated Glowing Live Mic Start/Stop Button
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
                        .background(liveGlow.copy(alpha = 0.25f))
                )
            }
            val pressInteraction = remember { MutableInteractionSource() }
            val pressed by pressInteraction.collectIsPressedAsState()
            val btnScale by animateFloatAsState(
                targetValue = if (pressed) 0.90f else 1f,
                animationSpec = spring(stiffness = 500f),
                label = "micScale"
            )
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .scale(btnScale)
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
                        color = Color.White.copy(alpha = 0.6f),
                        shape = CircleShape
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
                    tint = if (isLive) Color.White else Color(0xFF041318),
                    modifier = Modifier.size(27.dp)
                )
            }
        }
    }
}

@Composable
private fun NavTabItem(
    @DrawableRes iconRes: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "tabScale"
    )

    Column(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = tint,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
